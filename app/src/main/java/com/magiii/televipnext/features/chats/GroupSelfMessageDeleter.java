package com.magiii.televipnext.features.chats;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.features.chats.export.ChatHistoryExporter;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Deletes all messages sent by the current account in a basic group or supergroup by paginating
 * {@code TL_messages_search} ({@code from_id = self}) and invoking {@code TL_channels_deleteMessages}
 * or {@code TL_messages_deleteMessages(revoke=true)} in batches of up to 100 IDs, followed by
 * local SQLite and {@code NotificationCenter} synchronization.
 */
public final class GroupSelfMessageDeleter {

    static final int SEARCH_PAGE_SIZE = 100;
    static final int DELETE_BATCH_SIZE = 100;
    private static final long BATCH_PACING_MS = 400L;
    private static final long RPC_TIMEOUT_MS = 30_000L;
    private static final int MAX_FLOOD_WAIT_AUTO_RETRY_SEC = 15;
    private static final int MAX_FLOOD_WAIT_RETRIES = 3;
    private static final long SHOW_DELETED_ALLOW_TTL_MS = 15_000L;

    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);

    public static final class MessageCandidate {
        public final int msgId;
        public final long senderUserId;
        public final boolean isServiceMessage;

        public MessageCandidate(int msgId, long senderUserId, boolean isServiceMessage) {
            this.msgId = msgId;
            this.senderUserId = senderUserId;
            this.isServiceMessage = isServiceMessage;
        }
    }

    public static final class PageFilterResult {
        public final List<Integer> deletableIds;
        public final int nextOffsetId;
        public final int rawCount;

        public PageFilterResult(List<Integer> deletableIds, int nextOffsetId, int rawCount) {
            this.deletableIds = Collections.unmodifiableList(deletableIds);
            this.nextOffsetId = nextOffsetId;
            this.rawCount = rawCount;
        }
    }

    private GroupSelfMessageDeleter() {}

    // -------------------------------------------------------------------------
    // Pure-Java testable helpers
    // -------------------------------------------------------------------------

    /**
     * Hides this option on clients that already ship a native "Delete all from self" group action.
     */
    public static boolean isSupportedClient(ClientManager.Client client) {
        if (client == null) return true;
        return !ClientManager.isForkgramFamily(client)
                && client != ClientManager.Client.Nekogram
                && client != ClientManager.Client.Nagram
                && client != ClientManager.Client.NagramXF
                && client != ClientManager.Client.NagramXTurbo
                && client != ClientManager.Client.Momogram
                && client != ClientManager.Client.ExteraGram
                && client != ClientManager.Client.AyuGram
                && client != ClientManager.Client.Cherrygram;
    }

    public static boolean isSupportedOnCurrentClient() {
        return isSupportedClient(ClientManager.getCurrent());
    }

    /**
     * Allows basic groups and supergroups the user has not left/been kicked from; excludes DMs,
     * Saved Messages, bots, and broadcast-only channels.
     */
    public static boolean isEligibleGroup(
            long dialogId,
            boolean hasChat,
            boolean isBroadcast,
            boolean isMegagroup,
            boolean isLeft,
            boolean isKicked) {
        if (dialogId >= 0L || !hasChat) return false;
        if (isBroadcast && !isMegagroup) return false;
        return !isLeft && !isKicked;
    }

    /**
     * Filters a raw {@code TL_messages_search} page strictly to non-service messages authored by
     * {@code selfUserId}, and computes a strictly decreasing {@code nextOffsetId} cursor (or {@code 0}
     * to stop pagination if the server returned no strictly older message ID).
     */
    public static PageFilterResult filterOwnDeletableMessages(
            List<MessageCandidate> candidates, long selfUserId, int previousOffsetId) {
        if (candidates == null || candidates.isEmpty() || selfUserId <= 0L) {
            return new PageFilterResult(Collections.emptyList(), 0, 0);
        }
        Set<Integer> seen = new LinkedHashSet<>();
        List<Integer> deletable = new ArrayList<>();
        int minRawId = Integer.MAX_VALUE;
        int validRawCount = 0;

        for (MessageCandidate c : candidates) {
            if (c == null || c.msgId <= 0) continue;
            validRawCount++;
            if (c.msgId < minRawId) {
                minRawId = c.msgId;
            }
            if (!c.isServiceMessage && c.senderUserId == selfUserId && seen.add(c.msgId)) {
                deletable.add(c.msgId);
            }
        }

        int nextOffset = 0;
        if (validRawCount > 0 && minRawId < Integer.MAX_VALUE
                && (previousOffsetId <= 0 || minRawId < previousOffsetId)) {
            nextOffset = minRawId;
        }
        return new PageFilterResult(deletable, nextOffset, validRawCount);
    }

    /**
     * Splits message IDs into fixed-size batches suitable for {@code channels.deleteMessages} /
     * {@code messages.deleteMessages}.
     */
    public static List<ArrayList<Integer>> chunkMessageIds(List<Integer> ids, int maxBatchSize) {
        if (ids == null || ids.isEmpty()) return Collections.emptyList();
        int step = Math.max(1, maxBatchSize);
        List<ArrayList<Integer>> batches = new ArrayList<>((ids.size() + step - 1) / step);
        for (int i = 0; i < ids.size(); i += step) {
            int end = Math.min(ids.size(), i + step);
            batches.add(new ArrayList<>(ids.subList(i, end)));
        }
        return batches;
    }

    /**
     * Extracts wait seconds from Telegram's {@code FLOOD_WAIT_<N>} error text, or returns {@code -1}.
     */
    public static int parseFloodWaitSeconds(String errorText) {
        if (errorText == null) return -1;
        String upper = errorText.trim().toUpperCase(Locale.ROOT);
        String prefix = "FLOOD_WAIT_";
        int idx = upper.indexOf(prefix);
        if (idx < 0) return -1;
        String tail = upper.substring(idx + prefix.length());
        int end = 0;
        while (end < tail.length() && Character.isDigit(tail.charAt(end))) {
            end++;
        }
        if (end == 0) return -1;
        try {
            return Integer.parseInt(tail.substring(0, end));
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    // -------------------------------------------------------------------------
    // Menu availability & UI confirmation flow
    // -------------------------------------------------------------------------

    public static boolean isAvailableForChat(int account, long dialogId) {
        if (dialogId >= 0L || !isSupportedOnCurrentClient()) return false;
        try {
            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null) return false;
            Object chat = mc.getChat(-dialogId);
            if (chat == null) return false;
            boolean broadcast = MappedReflect.getBoolean(chat, "TLRPC$Chat", "broadcast", false);
            boolean megagroup = MappedReflect.getBoolean(chat, "TLRPC$Chat", "megagroup", false);
            boolean left = MappedReflect.getBoolean(chat, "TLRPC$Chat", "left", false);
            boolean kicked = MappedReflect.getBoolean(chat, "TLRPC$Chat", "kicked", false);
            return isEligibleGroup(dialogId, true, broadcast, megagroup, left, kicked);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void promptDeleteAllFromSelf(Object chatActivityObj, int account, long dialogId) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing() || dialogId >= 0L) return;

        if (PrivacyShieldHooks.isReceiveOnlyActive()) {
            showToast(Translator.get(Keys.PrivacyShieldReceiveOnlyToast));
            return;
        }
        if (RUNNING.get()) return;

        long topicId = chatActivityObj != null ? new ChatActivity(chatActivityObj).getTopicId() : 0L;
        String chatTitle = ChatHistoryExporter.resolveDialogTitle(account, dialogId);
        if (TextUtils.isEmpty(chatTitle)) {
            chatTitle = String.valueOf(dialogId);
        }

        String body = topicId > 0L
                ? Translator.get(Keys.DeleteAllFromSelfConfirmBodyTopic, chatTitle)
                : Translator.get(Keys.DeleteAllFromSelfConfirmBody, chatTitle);

        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.DeleteAllFromSelfConfirmTitle))
                .setMessage(body)
                .setPositiveButton(Translator.get(Keys.DeleteAllFromSelfConfirmBtn),
                        () -> startBulkDelete(account, dialogId, topicId))
                .setPositiveDestructive(true)
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    // -------------------------------------------------------------------------
    // Sequential MTProto search + batch delete execution
    // -------------------------------------------------------------------------

    private static final class DeleteSession {
        final int account;
        final long dialogId;
        final long topicId;
        final long selfUserId;
        final boolean isChannelGroup;
        final long storageChannelId;
        final MessagesController mc;
        final ConnectionsManager cm;
        final Object peerInput;
        final Object fromInput;
        final Object inputChannel;
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final AtomicBoolean finished = new AtomicBoolean(false);
        final AtomicInteger deletedCount = new AtomicInteger(0);
        int floodWaitRetries = 0;
        Dialog progressDialog;
        TextView statusView;
        Runnable activeTimeout;
        Runnable activeScheduledStep;

        DeleteSession(
                int account,
                long dialogId,
                long topicId,
                long selfUserId,
                boolean isChannelGroup,
                MessagesController mc,
                ConnectionsManager cm,
                Object peerInput,
                Object fromInput,
                Object inputChannel) {
            this.account = account;
            this.dialogId = dialogId;
            this.topicId = topicId;
            this.selfUserId = selfUserId;
            this.isChannelGroup = isChannelGroup;
            this.storageChannelId = isChannelGroup ? -dialogId : 0L;
            this.mc = mc;
            this.cm = cm;
            this.peerInput = peerInput;
            this.fromInput = fromInput;
            this.inputChannel = inputChannel;
        }

        void cancelPendingTimers() {
            Runnable t = activeTimeout;
            if (t != null) {
                MainThread.removeCallbacks(t);
                activeTimeout = null;
            }
            Runnable s = activeScheduledStep;
            if (s != null) {
                MainThread.removeCallbacks(s);
                activeScheduledStep = null;
            }
        }

        void updateStatus(String text) {
            MainThread.runOrPost(() -> {
                if (statusView != null && !finished.get()) {
                    statusView.setText(text);
                }
            });
        }

        void finish(String toastMessage) {
            if (!finished.compareAndSet(false, true)) return;
            cancelPendingTimers();
            RUNNING.set(false);
            MainThread.runOrPost(() -> {
                try {
                    if (progressDialog != null && progressDialog.isShowing()) {
                        progressDialog.dismiss();
                    }
                } catch (Throwable ignored) {}
                progressDialog = null;
                statusView = null;
                if (!TextUtils.isEmpty(toastMessage)) {
                    showToast(toastMessage);
                }
            });
        }
    }

    private static void startBulkDelete(int account, long dialogId, long topicId) {
        if (!RUNNING.compareAndSet(false, true)) return;

        try {
            if (PrivacyShieldHooks.isReceiveOnlyActive()) {
                RUNNING.set(false);
                showToast(Translator.get(Keys.PrivacyShieldReceiveOnlyToast));
                return;
            }
            MessagesController mc = MessagesController.getInstance(account);
            ConnectionsManager cm = ConnectionsManager.getInstance(account);
            UserConfig uc = UserConfig.getInstance(account);
            long selfUserId = uc != null ? uc.getClientUserId() : 0L;
            Object chat = mc != null ? mc.getChat(-dialogId) : null;
            if (mc == null || cm == null || selfUserId <= 0L || chat == null) {
                RUNNING.set(false);
                showToast(Translator.get(Keys.DeleteAllFromSelfFailed, "unavailable"));
                return;
            }

            Object peerInput = mc.getInputPeer(dialogId);
            Object fromInput = mc.getInputPeer(selfUserId);
            if (peerInput == null || fromInput == null) {
                RUNNING.set(false);
                showToast(Translator.get(Keys.DeleteAllFromSelfFailed, "peer"));
                return;
            }

            boolean isMegagroup = MappedReflect.getBoolean(chat, "TLRPC$Chat", "megagroup", false);
            boolean isBroadcast = MappedReflect.getBoolean(chat, "TLRPC$Chat", "broadcast", false);
            long accessHash = MappedReflect.getLong(chat, "TLRPC$Chat", "access_hash", 0L);
            boolean isChannelGroup = isMegagroup || isBroadcast || accessHash != 0L;
            Object inputChannel = isChannelGroup
                    ? MessagesController.getInputChannel(new TLRPC.InputPeer(peerInput))
                    : null;
            if (isChannelGroup && inputChannel == null) {
                RUNNING.set(false);
                showToast(Translator.get(Keys.DeleteAllFromSelfFailed, "channel"));
                return;
            }

            DeleteSession session = new DeleteSession(
                    account, dialogId, topicId, selfUserId, isChannelGroup,
                    mc, cm, peerInput, fromInput, inputChannel);

            showProgressDialog(session);
            searchNextPage(session, 0);
        } catch (Throwable t) {
            RUNNING.set(false);
            Logger.e(t);
            showToast(Translator.get(Keys.DeleteAllFromSelfFailed, t.getClass().getSimpleName()));
        }
    }

    private static void showProgressDialog(DeleteSession session) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        boolean rtl = Translator.isRtl();

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setGravity(Gravity.CENTER_VERTICAL);
        body.setPadding(
                AndroidHelpers.dp(activity, 2),
                AndroidHelpers.dp(activity, 6),
                AndroidHelpers.dp(activity, 2),
                AndroidHelpers.dp(activity, 6));

        ProgressBar spinner = new ProgressBar(activity);
        spinner.setIndeterminate(true);
        int spinnerSize = AndroidHelpers.dp(activity, 24);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(spinnerSize, spinnerSize);

        TextView statusTv = new TextView(activity);
        statusTv.setText(Translator.get(Keys.DeleteAllFromSelfSearching));
        statusTv.setTextColor(p.textPrimary);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        statusTv.setTypeface(mediumTf);
        statusTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        statusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        int gap = AndroidHelpers.dp(activity, 14);
        if (rtl) {
            spLp.leftMargin = gap;
            body.addView(statusTv, tvLp);
            body.addView(spinner, spLp);
        } else {
            spLp.rightMargin = gap;
            body.addView(spinner, spLp);
            body.addView(statusTv, tvLp);
        }

        session.statusView = statusTv;
        session.progressDialog = new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.DeleteAllFromSelf))
                .setView(body)
                .setCancelable(false)
                .setNegativeButton(Translator.get(Keys.Cancel), () -> {
                    session.cancelled.set(true);
                    int deleted = session.deletedCount.get();
                    session.finish(Translator.get(Keys.DeleteAllFromSelfCancelled, deleted));
                })
                .show();
    }

    private static void armTimeout(DeleteSession session, AtomicBoolean handled) {
        session.cancelPendingTimers();
        Runnable guard = () -> {
            if (handled.compareAndSet(false, true) && !session.finished.get()) {
                session.cancelled.set(true);
                session.finish(Translator.get(Keys.DeleteAllFromSelfFailed, "timeout"));
            }
        };
        session.activeTimeout = guard;
        MainThread.postDelayed(guard, RPC_TIMEOUT_MS);
    }

    private static void searchNextPage(DeleteSession session, int offsetId) {
        if (session.cancelled.get() || session.finished.get()) return;

        Object req = buildSearchRequest(session, offsetId);
        if (req == null) {
            session.finish(Translator.get(Keys.DeleteAllFromSelfFailed, "search_req"));
            return;
        }

        final AtomicBoolean handled = new AtomicBoolean(false);
        armTimeout(session, handled);

        int reqId = session.cm.sendRequestWithId(req, RequestDelegate.run((res, err) -> {
            if (!handled.compareAndSet(false, true)) return;
            MainThread.post(() -> {
                session.cancelPendingTimers();
                if (session.cancelled.get() || session.finished.get()) return;

                if (err != null || res == null) {
                    String errText = extractErrorText(err);
                    int waitSec = parseFloodWaitSeconds(errText);
                    if (waitSec >= 0) {
                        handleFloodWait(session, waitSec, () -> searchNextPage(session, offsetId));
                        return;
                    }
                    Logger.w("GroupSelfMessageDeleter: search failed (" + errText + ")");
                    session.finish(Translator.get(Keys.DeleteAllFromSelfFailed, errText));
                    return;
                }

                ArrayList<Object> rawMsgs = new TLRPC.messages_Messages(res).getMessages();
                if (rawMsgs == null || rawMsgs.isEmpty()) {
                    completeSession(session);
                    return;
                }

                List<MessageCandidate> candidates = extractCandidates(rawMsgs);
                PageFilterResult page = filterOwnDeletableMessages(candidates, session.selfUserId, offsetId);
                if (page.rawCount == 0) {
                    completeSession(session);
                    return;
                }

                if (page.deletableIds.isEmpty()) {
                    if (page.nextOffsetId > 0) {
                        scheduleStep(session, BATCH_PACING_MS, () -> searchNextPage(session, page.nextOffsetId));
                    } else {
                        completeSession(session);
                    }
                    return;
                }

                List<ArrayList<Integer>> batches = chunkMessageIds(page.deletableIds, DELETE_BATCH_SIZE);
                deleteBatchAt(session, batches, 0, page.nextOffsetId);
            });
        }));

        if (reqId < 0 && handled.compareAndSet(false, true)) {
            session.finish(Translator.get(Keys.DeleteAllFromSelfFailed, "dispatch"));
        }
    }

    private static void deleteBatchAt(
            DeleteSession session,
            List<ArrayList<Integer>> batches,
            int batchIndex,
            int nextOffsetId) {
        if (session.cancelled.get() || session.finished.get()) return;
        if (batchIndex >= batches.size()) {
            if (nextOffsetId > 0) {
                scheduleStep(session, BATCH_PACING_MS, () -> searchNextPage(session, nextOffsetId));
            } else {
                completeSession(session);
            }
            return;
        }

        final ArrayList<Integer> batchIds = batches.get(batchIndex);
        Object req = buildDeleteRequest(session, batchIds);
        if (req == null) {
            session.finish(Translator.get(Keys.DeleteAllFromSelfFailed, "delete_req"));
            return;
        }

        session.updateStatus(Translator.get(Keys.DeleteAllFromSelfDeleting, session.deletedCount.get()));

        final AtomicBoolean handled = new AtomicBoolean(false);
        armTimeout(session, handled);

        int reqId = session.cm.sendRequestWithId(req, RequestDelegate.run((res, err) -> {
            if (!handled.compareAndSet(false, true)) return;
            MainThread.post(() -> {
                session.cancelPendingTimers();
                if (session.cancelled.get() || session.finished.get()) return;

                if (err != null) {
                    String errText = extractErrorText(err);
                    int waitSec = parseFloodWaitSeconds(errText);
                    if (waitSec >= 0) {
                        handleFloodWait(session, waitSec,
                                () -> deleteBatchAt(session, batches, batchIndex, nextOffsetId));
                        return;
                    }
                    Logger.w("GroupSelfMessageDeleter: delete failed (" + errText + ")");
                    session.finish(Translator.get(Keys.DeleteAllFromSelfFailed, errText));
                    return;
                }

                int ptsCount = res != null ? new TLRPC.TL_messages_affectedMessages(res).getPtsCount() : 0;
                int batchDeleted = ptsCount > 0 ? Math.min(ptsCount, batchIds.size()) : batchIds.size();
                int totalDeleted = session.deletedCount.addAndGet(batchDeleted);
                session.updateStatus(Translator.get(Keys.DeleteAllFromSelfDeleting, totalDeleted));

                syncLocalDeletion(session, batchIds);
                scheduleStep(session, BATCH_PACING_MS,
                        () -> deleteBatchAt(session, batches, batchIndex + 1, nextOffsetId));
            });
        }));

        if (reqId < 0 && handled.compareAndSet(false, true)) {
            session.finish(Translator.get(Keys.DeleteAllFromSelfFailed, "dispatch"));
        }
    }

    private static void handleFloodWait(DeleteSession session, int waitSec, Runnable retryAction) {
        if (waitSec <= MAX_FLOOD_WAIT_AUTO_RETRY_SEC && session.floodWaitRetries < MAX_FLOOD_WAIT_RETRIES) {
            session.floodWaitRetries++;
            int sleepSec = Math.max(1, waitSec + 1);
            session.updateStatus(Translator.get(Keys.DeleteAllFromSelfWaiting, sleepSec));
            scheduleStep(session, sleepSec * 1000L, retryAction);
        } else {
            session.finish(Translator.get(Keys.DeleteAllFromSelfRateLimited, session.deletedCount.get()));
        }
    }

    private static void scheduleStep(DeleteSession session, long delayMs, Runnable step) {
        if (session.cancelled.get() || session.finished.get()) return;
        Runnable wrapped = () -> {
            session.activeScheduledStep = null;
            if (!session.cancelled.get() && !session.finished.get()) {
                step.run();
            }
        };
        session.activeScheduledStep = wrapped;
        MainThread.postDelayed(wrapped, delayMs);
    }

    private static void completeSession(DeleteSession session) {
        int total = session.deletedCount.get();
        if (total <= 0) {
            session.finish(Translator.get(Keys.DeleteAllFromSelfNoneFound));
        } else {
            session.finish(Translator.get(Keys.DeleteAllFromSelfDone, total));
        }
    }

    private static void syncLocalDeletion(DeleteSession session, ArrayList<Integer> batchIds) {
        if (batchIds == null || batchIds.isEmpty()) return;
        try {
            ShowDeletedMessages.allowLocalDeleteIds(
                    session.account, session.storageChannelId, batchIds, SHOW_DELETED_ALLOW_TTL_MS);
            MessagesStorage ms = session.mc.getMessagesStorage();
            if (ms != null) {
                ShowDeletedMessages.replayNativeMarkMessagesAsDeleted(ms, session.storageChannelId, batchIds);
            }
            NotificationCenter.postMessagesDeleted(session.account, batchIds, session.storageChannelId);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // TL builders & extractors
    // -------------------------------------------------------------------------

    private static Object buildSearchRequest(DeleteSession session, int offsetId) {
        Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_SEARCH);
        Object filterObj = ClassLoad.newTlInstance(ClassNames.TL_INPUT_MESSAGES_FILTER_EMPTY);
        if (req == null || filterObj == null) return null;

        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "peer", session.peerInput);
        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "from_id", session.fromInput);
        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "filter", filterObj);
        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "q", "");
        MappedReflect.setObjectOptional(req, "TLRPC$TL_messages_search", "saved_reaction", null);
        MappedReflect.setInt(req, "TLRPC$TL_messages_search", "limit", SEARCH_PAGE_SIZE);
        MappedReflect.setInt(req, "TLRPC$TL_messages_search", "offset_id", offsetId);
        MappedReflect.setInt(req, "TLRPC$TL_messages_search", "flags",
                ChatSenderSearchHelper.computeSearchFlags(session.topicId));
        if (session.topicId > 0L) {
            MappedReflect.setInt(req, "TLRPC$TL_messages_search", "top_msg_id", (int) session.topicId);
        }
        return req;
    }

    private static Object buildDeleteRequest(DeleteSession session, ArrayList<Integer> batchIds) {
        if (session.isChannelGroup) {
            Object req = ClassLoad.newTlInstance(ClassNames.TL_CHANNELS_DELETE_MESSAGES);
            if (req == null) return null;
            MappedReflect.setObject(req, "TLRPC$TL_channels_deleteMessages", "channel", session.inputChannel);
            MappedReflect.setObject(req, "TLRPC$TL_channels_deleteMessages", "id", new ArrayList<>(batchIds));
            return req;
        }
        Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_DELETE_MESSAGES);
        if (req == null) return null;
        MappedReflect.setInt(req, "TLRPC$TL_messages_deleteMessages", "flags", 1);
        MappedReflect.setBoolean(req, "TLRPC$TL_messages_deleteMessages", "revoke", true);
        MappedReflect.setObject(req, "TLRPC$TL_messages_deleteMessages", "id", new ArrayList<>(batchIds));
        return req;
    }

    private static List<MessageCandidate> extractCandidates(ArrayList<Object> rawMsgs) {
        List<MessageCandidate> out = new ArrayList<>(rawMsgs.size());
        for (Object rawMsg : rawMsgs) {
            if (rawMsg == null) continue;
            TLRPC.Message msg = new TLRPC.Message(rawMsg);
            int msgId = msg.getId();
            if (msgId <= 0) continue;
            TLRPC.Peer fromPeer = msg.getFrom_id();
            long senderUserId = fromPeer != null ? fromPeer.getUser_id() : 0L;
            boolean isService = MappedReflect.getObject(rawMsg, "TLRPC$Message", "action") != null
                    || rawMsg.getClass().getSimpleName().contains("messageService");
            out.add(new MessageCandidate(msgId, senderUserId, isService));
        }
        return out;
    }

    private static String extractErrorText(Object err) {
        if (err == null) return "null_response";
        String text = MappedReflect.getString(err, "TL_error", "text");
        if (!TextUtils.isEmpty(text)) return text;
        int code = MappedReflect.getInt(err, "TL_error", "code", 0);
        return code != 0 ? ("HTTP_" + code) : "unknown";
    }

    private static void showToast(String message) {
        if (TextUtils.isEmpty(message)) return;
        MainThread.runOrPost(() -> {
            Context ctx = Utils.getCurrentActivity();
            if (ctx != null) {
                Toast.makeText(ctx, message, Toast.LENGTH_LONG).show();
            }
        });
    }
}
