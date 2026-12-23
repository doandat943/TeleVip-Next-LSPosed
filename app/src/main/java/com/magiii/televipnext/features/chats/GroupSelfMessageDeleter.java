package com.magiii.televipnext.features.chats;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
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
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiTimeRangePicker;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection.DurationUnit;
import com.magiii.televipnext.features.chats.export.ChatHistoryExporter;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.TelegramMessageStore;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Deletes all messages sent by the current account in a basic group or supergroup:
 * <ul>
 *     <li>Supports an optional server-side Admin fast-path ({@code TL_channels_deleteParticipantHistory})
 *     when the user has non-anonymous delete rights in a supergroup without topic/date filters.</li>
 *     <li>Otherwise paginates {@code TL_messages_search} ({@code from_id = self}, optional {@code max_date}
 *     and {@code top_msg_id}) and deletes in batches of 100 via {@code TL_channels_deleteMessages}
 *     or {@code TL_messages_deleteMessages(revoke=true)}.</li>
 *     <li>Also scans {@code migrated_from_chat_id} when a supergroup was upgraded from a basic group.</li>
 *     <li>Synchronizes local SQLite and {@code NotificationCenter} cleanly even when
 *     {@code ShowDeletedMessages} is enabled.</li>
 * </ul>
 */
public final class GroupSelfMessageDeleter {

    static final int SEARCH_PAGE_SIZE = 100;
    static final int DELETE_BATCH_SIZE = 100;
    static final int LOCAL_SYNC_CHUNK_SIZE = 500;
    public static final int PRESET_ALL = 0;
    public static final int PRESET_1_DAY = 1;
    public static final int PRESET_1_WEEK = 2;
    public static final int PRESET_1_MONTH = 3;

    private static final long BATCH_PACING_MS = 400L;
    private static final long RPC_TIMEOUT_MS = 30_000L;
    private static final long LOCAL_SCAN_TIMEOUT_MS = 8_000L;
    private static final int MAX_FLOOD_WAIT_AUTO_RETRY_SEC = 15;
    private static final int MAX_FLOOD_WAIT_RETRIES = 3;
    private static final long SHOW_DELETED_ALLOW_TTL_MS = 15_000L;

    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);

    public static final class MessageCandidate {
        public final int msgId;
        public final long senderUserId;
        public final int dateSec;
        public final boolean isServiceMessage;

        public MessageCandidate(int msgId, long senderUserId, int dateSec, boolean isServiceMessage) {
            this.msgId = msgId;
            this.senderUserId = senderUserId;
            this.dateSec = dateSec;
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
     * Hides this option only on clients verified to ship a native "Delete all from self" group action.
     * Official Telegram, exteraGram, AyuGram, Plus, Nicegram, Telegraph, etc. do not ship it natively.
     */
    public static boolean isSupportedClient(ClientManager.Client client) {
        if (client == null) return true;
        return !ClientManager.isForkgramFamily(client)
                && client != ClientManager.Client.Nekogram
                && client != ClientManager.Client.Nagram
                && client != ClientManager.Client.NagramXF
                && client != ClientManager.Client.NagramXTurbo
                && client != ClientManager.Client.Hihigram
                && client != ClientManager.Client.Nullgram
                && client != ClientManager.Client.Momogram
                && client != ClientManager.Client.Cherrygram
                && client != ClientManager.Client.iMe
                && client != ClientManager.Client.iMeWeb
                && client != ClientManager.Client.Turrit
                && client != ClientManager.Client.EntinyGram;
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
     * Determines whether server-side {@code TL_channels_deleteParticipantHistory} can be offered.
     * Restricted to whole-supergroup non-dated deletion by a non-anonymous admin with delete rights.
     */
    public static boolean canUseAdminFastPath(
            boolean isChannelGroup,
            long topicId,
            int beforeDateSec,
            boolean isCreator,
            boolean hasDeleteRights,
            boolean isAnonymousAdmin) {
        return isChannelGroup
                && topicId <= 0L
                && beforeDateSec <= 0
                && !isAnonymousAdmin
                && (isCreator || hasDeleteRights);
    }

    /**
     * Returns {@code true} when an admin participant-history delete error indicates missing/revoked
     * channel-admin rights and we should fall back seamlessly to paginated {@code TL_messages_search}.
     */
    public static boolean shouldFallbackFromAdminDeleteError(String errorText) {
        if (errorText == null) return false;
        String upper = errorText.trim().toUpperCase(Locale.ROOT);
        return upper.contains("CHAT_ADMIN_REQUIRED")
                || upper.contains("USER_ADMIN_INVALID")
                || upper.contains("RIGHT_FORBIDDEN")
                || upper.contains("CHANNEL_INVALID");
    }

    /**
     * Computes an epoch-second cutoff timestamp for a relative "Before..." preset.
     */
    public static int computeCutoffTimestampSec(int nowSec, int preset) {
        if (nowSec <= 0) return 0;
        switch (preset) {
            case PRESET_1_DAY:
                return Math.max(1, nowSec - 86_400);
            case PRESET_1_WEEK:
                return Math.max(1, nowSec - 7 * 86_400);
            case PRESET_1_MONTH:
                return Math.max(1, nowSec - 30 * 86_400);
            default:
                return 0;
        }
    }

    /**
     * Filters a raw {@code TL_messages_search} page strictly to non-service messages authored by
     * {@code selfUserId} (and strictly earlier than {@code beforeDateSec} when {@code > 0}),
     * computing a strictly decreasing {@code nextOffsetId} cursor (or {@code 0} to stop).
     */
    public static PageFilterResult filterOwnDeletableMessages(
            List<MessageCandidate> candidates, long selfUserId, int previousOffsetId, int beforeDateSec) {
        return filterOwnDeletableMessagesInRange(candidates, selfUserId, previousOffsetId, 0, beforeDateSec, false);
    }

    /**
     * Filters a raw {@code TL_messages_search} page strictly to non-service messages authored by
     * {@code selfUserId} within {@code [minDateSec, maxDateSec]} (when positive), computing a
     * strictly decreasing {@code nextOffsetId} cursor and terminating early once messages cross
     * below {@code minDateSec}.
     */
    public static PageFilterResult filterOwnDeletableMessagesInRange(
            List<MessageCandidate> candidates,
            long selfUserId,
            int previousOffsetId,
            int minDateSec,
            int maxDateSec,
            boolean maxDateInclusive) {
        if (candidates == null || candidates.isEmpty() || selfUserId <= 0L) {
            return new PageFilterResult(Collections.emptyList(), 0, 0);
        }
        Set<Integer> seen = new LinkedHashSet<>();
        List<Integer> deletable = new ArrayList<>();
        int minRawId = Integer.MAX_VALUE;
        int minRawDateSec = Integer.MAX_VALUE;
        boolean seenPositiveDate = false;
        int validRawCount = 0;

        for (MessageCandidate c : candidates) {
            if (c == null || c.msgId <= 0) continue;
            validRawCount++;
            if (c.msgId < minRawId) {
                minRawId = c.msgId;
            }
            if (c.dateSec > 0) {
                seenPositiveDate = true;
                if (c.dateSec < minRawDateSec) {
                    minRawDateSec = c.dateSec;
                }
            }
            if (c.isServiceMessage || c.senderUserId != selfUserId) continue;
            if (minDateSec > 0 && (c.dateSec <= 0 || c.dateSec < minDateSec)) continue;
            if (maxDateSec > 0) {
                if (c.dateSec <= 0) continue;
                if (maxDateInclusive ? (c.dateSec > maxDateSec) : (c.dateSec >= maxDateSec)) continue;
            }
            if (seen.add(c.msgId)) {
                deletable.add(c.msgId);
            }
        }

        int nextOffset = 0;
        boolean crossedLowerBound = minDateSec > 0 && seenPositiveDate && minRawDateSec < minDateSec;
        if (!crossedLowerBound
                && validRawCount > 0 && minRawId < Integer.MAX_VALUE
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

        MessagesController mc = MessagesController.getInstance(account);
        Object chat = mc != null ? mc.getChat(-dialogId) : null;
        boolean isChannelGroup = isChannelLikeGroup(chat);
        boolean adminRightsAvailable = canChatUseAdminFastPath(chat, isChannelGroup, topicId);
        long migratedFromChatId = isChannelGroup && topicId <= 0L
                ? resolveMigratedFromChatId(chatActivityObj, mc, dialogId)
                : 0L;

        showDeleteSelfSheet(
                activity, account, dialogId, topicId, chatTitle,
                adminRightsAvailable, migratedFromChatId);
    }

    private static void showDeleteSelfSheet(
            Activity activity,
            int account,
            long dialogId,
            long topicId,
            String chatTitle,
            boolean adminRightsAvailable,
            long migratedFromChatId) {
        if (activity == null || activity.isFinishing()) return;

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        boolean rtl = Translator.isRtl();
        int nowSec = resolveCurrentServerTimeSec(account);

        String subtitle = topicId > 0L ? (chatTitle + " \u00B7 #" + topicId) : chatTitle;
        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf,
                Translator.get(Keys.DeleteAllFromSelfConfirmTitle),
                subtitle, 0.86f, 680);
        sheet.enableKeyboardInsets();

        final boolean[] useAdminFastPath = {adminRightsAvailable};
        final UiTimeRangeSelection[] chosenWindow = {UiTimeRangeSelection.all()};

        // Card 1: Unified Time Range Picker (Quick relative presets + custom duration + iOS Wheels)
        LinearLayout rangeCard = UiSheetComponents.createCard(activity, p);
        rangeCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.ExportTimeRangeLabel),
                p.tokens.dangerRed, UiVectorIcons.ICON_MESSAGES));

        LinearLayout pickerHost = new LinearLayout(activity);
        pickerHost.setOrientation(LinearLayout.VERTICAL);
        pickerHost.setPadding(
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 6),
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 14));

        // Card 2: Dynamic destructive warning + optional admin fast-path toggle
        LinearLayout infoCard = UiSheetComponents.createCard(activity, p);
        TextView warningTv = new TextView(activity);
        warningTv.setTextColor(p.textSecondary);
        warningTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.4f);
        warningTv.setLineSpacing(AndroidHelpers.dp(activity, 2.5f), 1f);
        warningTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        warningTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        warningTv.setPadding(
                AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 13),
                AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 13));
        infoCard.addView(warningTv, UiSheetComponents.matchWrap());

        View adminToggleWrap = null;
        if (adminRightsAvailable) {
            LinearLayout toggleHolder = new LinearLayout(activity);
            toggleHolder.setOrientation(LinearLayout.VERTICAL);
            toggleHolder.addView(UiSheetComponents.createDivider(activity, p));
            View toggleRow = buildAdminFastPathToggle(activity, useAdminFastPath);
            LinearLayout.LayoutParams tlp = UiSheetComponents.matchWrap();
            tlp.setMargins(
                    AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10),
                    AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 12));
            toggleHolder.addView(toggleRow, tlp);
            infoCard.addView(toggleHolder, UiSheetComponents.matchWrap());
            adminToggleWrap = toggleHolder;
        }
        final View finalAdminToggleWrap = adminToggleWrap;

        Runnable syncWarningAndAdmin = () -> {
            UiTimeRangeSelection sel = chosenWindow[0];
            if (sel == null || sel.isAll()) {
                warningTv.setText(topicId > 0L
                        ? Translator.get(Keys.DeleteAllFromSelfConfirmBodyTopic, chatTitle)
                        : Translator.get(Keys.DeleteAllFromSelfConfirmBody, chatTitle));
                if (finalAdminToggleWrap != null) {
                    finalAdminToggleWrap.setVisibility(View.VISIBLE);
                }
                return;
            }
            int fromSec = sel.resolveMinDateSec(nowSec);
            int toSec = sel.resolveMaxDateSec();
            String fromLabel = formatCutoffDate(fromSec);
            String toLabel = formatCutoffDate(toSec > 0 ? toSec : nowSec);
            warningTv.setText(topicId > 0L
                    ? Translator.get(Keys.DeleteAllFromSelfConfirmBodyRangeTopic, fromLabel, toLabel, chatTitle)
                    : Translator.get(Keys.DeleteAllFromSelfConfirmBodyRange, fromLabel, toLabel, chatTitle));
            if (finalAdminToggleWrap != null) {
                finalAdminToggleWrap.setVisibility(View.GONE);
            }
        };

        UiTimeRangePicker.Config pickerCfg = UiTimeRangePicker.Config
                .builder(UiTimeRangePicker.Mode.TIME_RANGE)
                .nowSec(nowSec)
                .bounds(UiTimeRangeSelection.TELEGRAM_MIN_TIMESTAMP_SEC, nowSec)
                .initialSelection(UiTimeRangeSelection.all())
                .allSummaryLabel(Translator.get(Keys.DeleteAllFromSelfBeforeAll))
                .quickPresets(
                        new UiTimeRangePicker.Preset(
                                Translator.get(Keys.DeleteAllFromSelfBeforeAll),
                                UiTimeRangeSelection.all()),
                        new UiTimeRangePicker.Preset(
                                UiTimeRangePicker.formatDurationAmount(1, DurationUnit.HOURS),
                                UiTimeRangeSelection.relative(1, DurationUnit.HOURS)),
                        new UiTimeRangePicker.Preset(
                                UiTimeRangePicker.formatDurationAmount(24, DurationUnit.HOURS),
                                UiTimeRangeSelection.relative(24, DurationUnit.HOURS)),
                        new UiTimeRangePicker.Preset(
                                Translator.get(Keys.ExportTimeRangeDays, 7),
                                UiTimeRangeSelection.relative(7, DurationUnit.DAYS)),
                        new UiTimeRangePicker.Preset(
                                Translator.get(Keys.ExportTimeRangeDays, 30),
                                UiTimeRangeSelection.relative(30, DurationUnit.DAYS)))
                .onSelectionChanged(sel -> {
                    chosenWindow[0] = sel;
                    syncWarningAndAdmin.run();
                })
                .build();
        UiTimeRangePicker.Handle pickerHandle = UiTimeRangePicker.create(activity, p, mediumTf, rtl, pickerCfg);
        pickerHost.addView(pickerHandle.root, UiSheetComponents.matchWrap());
        rangeCard.addView(pickerHost, UiSheetComponents.matchWrap());
        syncWarningAndAdmin.run();

        sheet.content.addView(rangeCard, UiSheetComponents.matchWrap());
        sheet.content.addView(infoCard, UiSheetComponents.topMarginLp(activity, 10));

        // Pinned footer: Cancel + Destructive Delete CTA
        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(
                AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12));

        TextView cancelBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.Cancel), UiSheetComponents.BUTTON_SECONDARY);
        cancelBtn.setOnClickListener(v -> sheet.dismiss());

        TextView deleteBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf,
                Translator.get(Keys.DeleteAllFromSelfConfirmBtn),
                UiSheetComponents.BUTTON_DANGER);
        deleteBtn.setOnClickListener(v -> {
            UiTimeRangeSelection sel = pickerHandle.getSelection();
            int liveNowSec = resolveCurrentServerTimeSec(account);
            int resolvedMinSec = sel.resolveMinDateSec(liveNowSec);
            int rawMaxSec = sel.resolveMaxDateSec();
            // Include the full selected end minute (HH:mm:00..HH:mm:59) for wheel ranges
            int resolvedMaxSec = rawMaxSec > 0
                    ? Math.min(liveNowSec, rawMaxSec % 60 == 0 ? rawMaxSec + 59 : rawMaxSec)
                    : 0;
            boolean hasDateFilter = resolvedMinSec > 0 || resolvedMaxSec > 0;
            boolean allowAdmin = adminRightsAvailable && !hasDateFilter && useAdminFastPath[0];
            sheet.dismiss();
            startBulkDelete(
                    account, dialogId, topicId, resolvedMinSec, resolvedMaxSec,
                    allowAdmin, migratedFromChatId);
        });

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.setMarginEnd(AndroidHelpers.dp(activity, 8));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
        footer.addView(cancelBtn, cLp);
        footer.addView(deleteBtn, dLp);
        sheet.addPinnedFooter(footer, UiSheetComponents.matchWrap());

        sheet.present(p.light);
    }

    private static View buildAdminFastPathToggle(Activity activity, boolean[] checkedHolder) {
        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        boolean rtl = Translator.isRtl();

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        float radius = AndroidHelpers.dp(activity, 12f);
        row.setBackground(UiDesign.createPillDrawable(p, radius));
        row.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        row.setPadding(
                AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 10));

        int boxSize = AndroidHelpers.dp(activity, 22);
        ImageView checkBox = new ImageView(activity);
        checkBox.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int checkPad = AndroidHelpers.dp(activity, 4);
        checkBox.setPadding(checkPad, checkPad, checkPad, checkPad);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(boxSize, boxSize);

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(Keys.DeleteAllFromSelfAdminFast));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        texts.addView(titleTv, UiSheetComponents.matchWrap());

        TextView descTv = new TextView(activity);
        descTv.setText(Translator.get(Keys.DeleteAllFromSelfAdminFastDesc));
        descTv.setTextColor(p.textSecondary);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams dLp = UiSheetComponents.matchWrap();
        dLp.topMargin = AndroidHelpers.dp(activity, 2);
        texts.addView(descTv, dLp);

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        int gap = AndroidHelpers.dp(activity, 10);
        if (rtl) {
            cbLp.leftMargin = gap;
            row.addView(texts, tLp);
            row.addView(checkBox, cbLp);
        } else {
            cbLp.rightMargin = gap;
            row.addView(checkBox, cbLp);
            row.addView(texts, tLp);
        }

        Runnable syncVisual = () -> {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(AndroidHelpers.dp(activity, 6f));
            if (checkedHolder[0]) {
                bg.setColor(p.accentBlue);
                checkBox.setImageDrawable(UiVectorIcons.checkIcon(p.tokens.onAccentText));
            } else {
                bg.setColor(Color.TRANSPARENT);
                bg.setStroke(Math.max(1, AndroidHelpers.dp(activity, 1.5f)), p.textSecondary);
                checkBox.setImageDrawable(null);
            }
            checkBox.setBackground(bg);
        };
        syncVisual.run();

        row.setOnClickListener(v -> {
            checkedHolder[0] = !checkedHolder[0];
            syncVisual.run();
        });
        return row;
    }

    // -------------------------------------------------------------------------
    // Sequential MTProto execution (Admin fast-path + Search/Batch + Migrated group)
    // -------------------------------------------------------------------------

    private static final class DeleteSession {
        final int account;
        final long selfUserId;
        final int minDateSec;
        final int maxDateSec;
        final MessagesController mc;
        final ConnectionsManager cm;
        final Object fromInput;
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final AtomicBoolean finished = new AtomicBoolean(false);
        final AtomicInteger deletedCount = new AtomicInteger(0);

        long activeDialogId;
        long activeTopicId;
        boolean activeIsChannelGroup;
        long activeStorageChannelId;
        Object activePeerInput;
        Object activeInputChannel;
        long pendingMigratedChatId;
        boolean inMigratedPhase = false;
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
                int minDateSec,
                int maxDateSec,
                boolean isChannelGroup,
                long migratedFromChatId,
                MessagesController mc,
                ConnectionsManager cm,
                Object peerInput,
                Object fromInput,
                Object inputChannel) {
            this.account = account;
            this.selfUserId = selfUserId;
            this.minDateSec = minDateSec;
            this.maxDateSec = maxDateSec;
            this.mc = mc;
            this.cm = cm;
            this.fromInput = fromInput;
            this.activeDialogId = dialogId;
            this.activeTopicId = topicId;
            this.activeIsChannelGroup = isChannelGroup;
            this.activeStorageChannelId = isChannelGroup ? -dialogId : 0L;
            this.activePeerInput = peerInput;
            this.activeInputChannel = inputChannel;
            this.pendingMigratedChatId = migratedFromChatId;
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
                dismissQuietly(progressDialog);
                progressDialog = null;
                statusView = null;
                if (!TextUtils.isEmpty(toastMessage)) {
                    showToast(toastMessage);
                }
            });
        }
    }

    private static void startBulkDelete(
            int account,
            long dialogId,
            long topicId,
            int minDateSec,
            int maxDateSec,
            boolean useAdminFastPath,
            long migratedFromChatId) {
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

            boolean isChannelGroup = isChannelLikeGroup(chat);
            Object inputChannel = isChannelGroup
                    ? MessagesController.getInputChannel(new TLRPC.InputPeer(peerInput))
                    : null;
            if (isChannelGroup && inputChannel == null) {
                RUNNING.set(false);
                showToast(Translator.get(Keys.DeleteAllFromSelfFailed, "channel"));
                return;
            }

            DeleteSession session = new DeleteSession(
                    account, dialogId, topicId, selfUserId, minDateSec, maxDateSec,
                    isChannelGroup, isChannelGroup && topicId <= 0L ? migratedFromChatId : 0L,
                    mc, cm, peerInput, fromInput, inputChannel);

            showProgressDialog(session);
            if (useAdminFastPath && isChannelGroup && topicId <= 0L && minDateSec <= 0 && maxDateSec <= 0) {
                session.updateStatus(Translator.get(Keys.DeleteAllFromSelfDeleting, 0));
                deleteParticipantHistoryStep(session);
            } else {
                searchNextPage(session, 0);
            }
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

    private static void deleteParticipantHistoryStep(DeleteSession session) {
        if (session.cancelled.get() || session.finished.get()) return;

        Object req = buildDeleteParticipantHistoryRequest(session);
        if (req == null) {
            searchNextPage(session, 0);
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
                        handleFloodWait(session, waitSec, () -> deleteParticipantHistoryStep(session));
                        return;
                    }
                    if (shouldFallbackFromAdminDeleteError(errText)) {
                        Logger.w("GroupSelfMessageDeleter: admin fast-path rejected (" + errText
                                + "), falling back to paginated search");
                        session.updateStatus(Translator.get(Keys.DeleteAllFromSelfSearching));
                        searchNextPage(session, 0);
                        return;
                    }
                    Logger.w("GroupSelfMessageDeleter: admin delete failed (" + errText + ")");
                    session.finish(Translator.get(Keys.DeleteAllFromSelfFailed, errText));
                    return;
                }

                int ptsCount = MappedReflect.getInt(res, "TLRPC$TL_messages_affectedHistory", "pts_count", 0);
                int offset = MappedReflect.getInt(res, "TLRPC$TL_messages_affectedHistory", "offset", 0);
                if (ptsCount > 0) {
                    int total = session.deletedCount.addAndGet(ptsCount);
                    session.updateStatus(Translator.get(Keys.DeleteAllFromSelfDeleting, total));
                }

                if (offset > 0) {
                    scheduleStep(session, BATCH_PACING_MS, () -> deleteParticipantHistoryStep(session));
                } else {
                    syncLocalAdminDeletionAsync(session, () -> transitionToMigratedOrComplete(session));
                }
            });
        }));

        if (reqId < 0 && handled.compareAndSet(false, true)) {
            searchNextPage(session, 0);
        }
    }

    private static void syncLocalAdminDeletionAsync(DeleteSession session, Runnable onDone) {
        final long targetDialogId = session.activeDialogId;
        final long targetChannelId = session.activeStorageChannelId;
        final long selfUserId = session.selfUserId;
        final int account = session.account;

        new Thread(() -> {
            List<Integer> localIds = new ArrayList<>();
            try {
                TelegramMessageStore.runOnStorageQueue(account, LOCAL_SCAN_TIMEOUT_MS, db -> {
                    Set<Integer> seen = new LinkedHashSet<>();
                    for (String table : new String[]{"messages_v2", "messages_topics"}) {
                        SQLiteCursor cursor = null;
                        try {
                            cursor = db.queryFinalized(
                                    "SELECT data, mid FROM " + table + " WHERE uid = " + targetDialogId + ";",
                                    new Object[]{});
                            if (cursor == null) continue;
                            while (cursor.next()) {
                                int mid = cursor.intValue(1);
                                if (mid <= 1 || seen.contains(mid)) continue;
                                TLRPC.Message msg = TelegramMessageStore.deserializeCursorBlob(cursor, 0);
                                if (msg == null || msg.get_Message() == null) continue;
                                TLRPC.Peer fromPeer = msg.getFrom_id();
                                long senderId = fromPeer != null ? fromPeer.getUser_id() : 0L;
                                if (senderId != selfUserId) continue;
                                Object raw = msg.get_Message();
                                boolean isService = MappedReflect.getObject(raw, "TLRPC$Message", "action") != null
                                        || raw.getClass().getSimpleName().contains("messageService");
                                if (!isService && seen.add(mid)) {
                                    localIds.add(mid);
                                }
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            if (cursor != null) {
                                try {
                                    cursor.dispose();
                                } catch (Throwable ignored) {}
                            }
                        }
                    }
                });
            } catch (Throwable t) {
                Logger.e(t);
            }

            MainThread.post(() -> {
                if (!localIds.isEmpty()) {
                    if (session.deletedCount.get() == 0) {
                        session.deletedCount.set(localIds.size());
                    }
                    for (ArrayList<Integer> chunk : chunkMessageIds(localIds, LOCAL_SYNC_CHUNK_SIZE)) {
                        syncLocalDeletionForScope(session, targetChannelId, chunk);
                    }
                }
                if (!session.cancelled.get() && !session.finished.get()) {
                    onDone.run();
                }
            });
        }, "TeleVipNext-AdminSelfDeleteSync").start();
    }

    private static void searchNextPage(DeleteSession session, int offsetId) {
        if (session.cancelled.get() || session.finished.get()) return;

        Object req = buildSearchRequest(session, offsetId);
        if (req == null) {
            finishOrCompleteMigrated(session, "search_req");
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
                    finishOrCompleteMigrated(session, errText);
                    return;
                }

                ArrayList<Object> rawMsgs = new TLRPC.messages_Messages(res).getMessages();
                if (rawMsgs == null || rawMsgs.isEmpty()) {
                    transitionToMigratedOrComplete(session);
                    return;
                }

                List<MessageCandidate> candidates = extractCandidates(rawMsgs);
                PageFilterResult page = filterOwnDeletableMessagesInRange(
                        candidates, session.selfUserId, offsetId,
                        session.minDateSec, session.maxDateSec, true);
                if (page.rawCount == 0) {
                    transitionToMigratedOrComplete(session);
                    return;
                }

                if (page.deletableIds.isEmpty()) {
                    if (page.nextOffsetId > 0) {
                        scheduleStep(session, BATCH_PACING_MS, () -> searchNextPage(session, page.nextOffsetId));
                    } else {
                        transitionToMigratedOrComplete(session);
                    }
                    return;
                }

                List<ArrayList<Integer>> batches = chunkMessageIds(page.deletableIds, DELETE_BATCH_SIZE);
                deleteBatchAt(session, batches, 0, page.nextOffsetId);
            });
        }));

        if (reqId < 0 && handled.compareAndSet(false, true)) {
            finishOrCompleteMigrated(session, "dispatch");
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
                transitionToMigratedOrComplete(session);
            }
            return;
        }

        final ArrayList<Integer> batchIds = batches.get(batchIndex);
        Object req = buildDeleteRequest(session, batchIds);
        if (req == null) {
            finishOrCompleteMigrated(session, "delete_req");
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
                    finishOrCompleteMigrated(session, errText);
                    return;
                }

                int ptsCount = res != null ? new TLRPC.TL_messages_affectedMessages(res).getPtsCount() : 0;
                int batchDeleted = ptsCount > 0 ? Math.min(ptsCount, batchIds.size()) : batchIds.size();
                int totalDeleted = session.deletedCount.addAndGet(batchDeleted);
                session.updateStatus(Translator.get(Keys.DeleteAllFromSelfDeleting, totalDeleted));

                syncLocalDeletionForScope(session, session.activeStorageChannelId, batchIds);
                scheduleStep(session, BATCH_PACING_MS,
                        () -> deleteBatchAt(session, batches, batchIndex + 1, nextOffsetId));
            });
        }));

        if (reqId < 0 && handled.compareAndSet(false, true)) {
            finishOrCompleteMigrated(session, "dispatch");
        }
    }

    private static void transitionToMigratedOrComplete(DeleteSession session) {
        if (session.cancelled.get() || session.finished.get()) return;
        if (session.pendingMigratedChatId > 0L) {
            long oldChatId = session.pendingMigratedChatId;
            session.pendingMigratedChatId = 0L;
            Object oldPeer = session.mc.getInputPeer(-oldChatId);
            if (oldPeer != null) {
                session.activeDialogId = -oldChatId;
                session.activeTopicId = 0L;
                session.activeIsChannelGroup = false;
                session.activeStorageChannelId = 0L;
                session.activePeerInput = oldPeer;
                session.activeInputChannel = null;
                session.inMigratedPhase = true;
                scheduleStep(session, BATCH_PACING_MS, () -> searchNextPage(session, 0));
                return;
            }
        }
        completeSession(session);
    }

    private static void finishOrCompleteMigrated(DeleteSession session, String errText) {
        if (session.inMigratedPhase && session.deletedCount.get() > 0) {
            completeSession(session);
        } else {
            session.finish(Translator.get(Keys.DeleteAllFromSelfFailed, errText));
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

    private static void syncLocalDeletionForScope(
            DeleteSession session, long storageChannelId, ArrayList<Integer> batchIds) {
        if (batchIds == null || batchIds.isEmpty()) return;
        try {
            ShowDeletedMessages.allowLocalDeleteIds(
                    session.account, storageChannelId, batchIds, SHOW_DELETED_ALLOW_TTL_MS);
            MessagesStorage ms = session.mc.getMessagesStorage();
            if (ms != null) {
                ShowDeletedMessages.replayNativeMarkMessagesAsDeleted(ms, storageChannelId, batchIds);
            }
            NotificationCenter.postMessagesDeleted(session.account, batchIds, storageChannelId);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // Chat capability & TL builders
    // -------------------------------------------------------------------------

    private static boolean isChannelLikeGroup(Object chat) {
        if (chat == null) return false;
        boolean isMegagroup = MappedReflect.getBoolean(chat, "TLRPC$Chat", "megagroup", false);
        boolean isBroadcast = MappedReflect.getBoolean(chat, "TLRPC$Chat", "broadcast", false);
        long accessHash = MappedReflect.getLong(chat, "TLRPC$Chat", "access_hash", 0L);
        return isMegagroup || isBroadcast || accessHash != 0L;
    }

    private static boolean canChatUseAdminFastPath(Object chat, boolean isChannelGroup, long topicId) {
        if (chat == null || !isChannelGroup || topicId > 0L) return false;
        boolean creator = MappedReflect.getBoolean(chat, "TLRPC$Chat", "creator", false);
        Object adminRights = MappedReflect.getObject(chat, "TLRPC$Chat", "admin_rights");
        boolean deleteMessages = adminRights != null
                && MappedReflect.getBoolean(adminRights, "TLRPC$TL_chatAdminRights", "delete_messages", false);
        boolean anonymous = adminRights != null
                && MappedReflect.getBoolean(adminRights, "TLRPC$TL_chatAdminRights", "anonymous", false);
        return canUseAdminFastPath(true, topicId, 0, creator, deleteMessages, anonymous);
    }

    private static long resolveMigratedFromChatId(Object chatActivityObj, MessagesController mc, long dialogId) {
        try {
            Object chatFull = chatActivityObj != null
                    ? MappedReflect.getObject(chatActivityObj, "ChatActivity", "currentChatInfo")
                    : null;
            if (chatFull == null && mc != null && dialogId < 0L) {
                chatFull = mc.getChatFull(-dialogId);
            }
            if (chatFull != null) {
                long migrated = MappedReflect.getLong(chatFull, "TLRPC$ChatFull", "migrated_from_chat_id", 0L);
                return Math.max(0L, migrated);
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static Object buildDeleteParticipantHistoryRequest(DeleteSession session) {
        if (!session.activeIsChannelGroup || session.activeInputChannel == null) return null;
        Object req = ClassLoad.newTlInstance(ClassNames.TL_CHANNELS_DELETE_PARTICIPANT_HISTORY);
        if (req == null) return null;
        MappedReflect.setObject(req, "TLRPC$TL_channels_deleteParticipantHistory", "channel", session.activeInputChannel);
        MappedReflect.setObject(req, "TLRPC$TL_channels_deleteParticipantHistory", "participant", session.fromInput);
        return req;
    }

    private static Object buildSearchRequest(DeleteSession session, int offsetId) {
        Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_SEARCH);
        Object filterObj = ClassLoad.newTlInstance(ClassNames.TL_INPUT_MESSAGES_FILTER_EMPTY);
        if (req == null || filterObj == null) return null;

        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "peer", session.activePeerInput);
        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "from_id", session.fromInput);
        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "filter", filterObj);
        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "q", "");
        MappedReflect.setObjectOptional(req, "TLRPC$TL_messages_search", "saved_reaction", null);
        MappedReflect.setInt(req, "TLRPC$TL_messages_search", "limit", SEARCH_PAGE_SIZE);
        MappedReflect.setInt(req, "TLRPC$TL_messages_search", "offset_id", offsetId);
        if (session.minDateSec > 0) {
            MappedReflect.setInt(req, "TLRPC$TL_messages_search", "min_date", Math.max(1, session.minDateSec - 1));
        }
        if (session.maxDateSec > 0) {
            int wireMaxDate = session.maxDateSec < Integer.MAX_VALUE ? session.maxDateSec + 1 : Integer.MAX_VALUE;
            MappedReflect.setInt(req, "TLRPC$TL_messages_search", "max_date", wireMaxDate);
        }
        MappedReflect.setInt(req, "TLRPC$TL_messages_search", "flags",
                ChatSenderSearchHelper.computeSearchFlags(session.activeTopicId));
        if (session.activeTopicId > 0L) {
            MappedReflect.setInt(req, "TLRPC$TL_messages_search", "top_msg_id", (int) session.activeTopicId);
        }
        return req;
    }

    private static Object buildDeleteRequest(DeleteSession session, ArrayList<Integer> batchIds) {
        if (session.activeIsChannelGroup) {
            Object req = ClassLoad.newTlInstance(ClassNames.TL_CHANNELS_DELETE_MESSAGES);
            if (req == null) return null;
            MappedReflect.setObject(req, "TLRPC$TL_channels_deleteMessages", "channel", session.activeInputChannel);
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
            int dateSec = msg.getDate();
            boolean isService = MappedReflect.getObject(rawMsg, "TLRPC$Message", "action") != null
                    || rawMsg.getClass().getSimpleName().contains("messageService");
            out.add(new MessageCandidate(msgId, senderUserId, dateSec, isService));
        }
        return out;
    }

    private static int resolveCurrentServerTimeSec(int account) {
        try {
            ConnectionsManager cm = ConnectionsManager.getInstance(account);
            if (cm != null) {
                int serverTime = cm.getCurrentTime();
                if (serverTime > 1_500_000_000) return serverTime;
            }
        } catch (Throwable ignored) {}
        return (int) (System.currentTimeMillis() / 1000L);
    }

    private static String formatCutoffDate(int epochSec) {
        DateFormat fmt = DateFormat.getDateTimeInstance(
                DateFormat.MEDIUM, DateFormat.SHORT, Translator.getCurrentLocale());
        return fmt.format(new Date(epochSec * 1000L));
    }

    private static String extractErrorText(Object err) {
        if (err == null) return "null_response";
        String text = MappedReflect.getString(err, "TL_error", "text");
        if (!TextUtils.isEmpty(text)) return text;
        int code = MappedReflect.getInt(err, "TL_error", "code", 0);
        return code != 0 ? ("HTTP_" + code) : "unknown";
    }

    private static void dismissQuietly(Dialog dialog) {
        try {
            if (dialog != null && dialog.isShowing()) {
                dialog.dismiss();
            }
        } catch (Throwable ignored) {}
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
