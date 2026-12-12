package com.magiii.televipnext.features.chats;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.application.AndroidUtilities;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ai.context.ChatContextCollector;
import com.magiii.televipnext.features.messages.MessageTimeConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Enables searching chat messages AND browsing Shared Media filtered by ANY sender in a chat.
 * <p>
 * Fixes Telegram 13.4+ R8 compatibility by invoking DEX-mapped {@code ChatActivity#openSearchWithUser}
 * / {@code openSearchWithChat} for inline chat message search, and queries {@code TL_messages_search}
 * with {@code from_id} + {@code TLRPC$MessagesFilter} for Shared Media filtering.
 */
public final class ChatSenderSearchHelper {

    public static final int OPTION_SEARCH_SENDER_MESSAGES = 8353923;
    public static final int OPTION_SEARCH_SENDER_MEDIA = 8353924;
    private static final int MEDIA_PAGE_SIZE = 30;
    private static final int TL_SEARCH_FLAG_FROM_ID = 1;
    private static final int TL_SEARCH_FLAG_TOP_MSG_ID = 1 << 1;

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    public enum SenderMediaFilter {
        PHOTOS_VIDEOS("org.telegram.tgnet.TLRPC$TL_inputMessagesFilterPhotoVideo", Keys.SearchMediaFilterPhotosVideos),
        FILES("org.telegram.tgnet.TLRPC$TL_inputMessagesFilterDocument", Keys.SearchMediaFilterFiles),
        LINKS("org.telegram.tgnet.TLRPC$TL_inputMessagesFilterUrl", Keys.SearchMediaFilterLinks),
        MUSIC("org.telegram.tgnet.TLRPC$TL_inputMessagesFilterMusic", Keys.SearchMediaFilterMusic),
        VOICE_ROUND("org.telegram.tgnet.TLRPC$TL_inputMessagesFilterRoundVoice", Keys.SearchMediaFilterVoice),
        GIFS("org.telegram.tgnet.TLRPC$TL_inputMessagesFilterGif", Keys.SearchMediaFilterGifs);

        public final String tlFilterClassName;
        public final String labelKey;

        SenderMediaFilter(String tlFilterClassName, String labelKey) {
            this.tlFilterClassName = tlFilterClassName;
            this.labelKey = labelKey;
        }
    }

    public static final class MediaHit {
        public final int msgId;
        public final int dateSec;
        public final String mediaLabel;
        public final String text;

        public MediaHit(int msgId, int dateSec, String mediaLabel, String text) {
            this.msgId = msgId;
            this.dateSec = dateSec;
            this.mediaLabel = mediaLabel != null ? mediaLabel : "";
            this.text = text != null ? text : "";
        }
    }

    private ChatSenderSearchHelper() {}

    // -------------------------------------------------------------------------
    // Pure-Java testable helpers
    // -------------------------------------------------------------------------

    public static long parseNumericSenderId(String rawQuery) {
        if (rawQuery == null) return 0L;
        String trimmed = rawQuery.trim();
        if (trimmed.isEmpty()) return 0L;
        try {
            long val = Long.parseLong(trimmed);
            return val != 0L ? val : 0L;
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    public static List<ChatContextCollector.SenderSummary> filterSendersByQuery(
            List<ChatContextCollector.SenderSummary> senders, String query) {
        if (senders == null || senders.isEmpty()) return Collections.emptyList();
        String q = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        if (q.isEmpty()) return new ArrayList<>(senders);

        List<ChatContextCollector.SenderSummary> out = new ArrayList<>();
        for (ChatContextCollector.SenderSummary s : senders) {
            if (s == null) continue;
            if (s.name.toLowerCase(Locale.ROOT).contains(q)
                    || String.valueOf(s.senderId).contains(q)) {
                out.add(s);
            }
        }
        return out;
    }

    public static String formatMediaItemSummary(String mediaLabel, String text, int msgId) {
        String lbl = mediaLabel != null ? mediaLabel.trim() : "";
        String body = text != null ? text.replace('\n', ' ').trim() : "";
        if (body.length() > 140) {
            body = body.substring(0, 140) + "\u2026";
        }
        if (!lbl.isEmpty() && !body.isEmpty()) {
            return lbl + " " + body;
        }
        if (!body.isEmpty()) return body;
        if (!lbl.isEmpty()) return lbl + " (#" + msgId + ")";
        return "#" + msgId;
    }

    public static int computeSearchFlags(long topicId) {
        return topicId > 0L ? (TL_SEARCH_FLAG_FROM_ID | TL_SEARCH_FLAG_TOP_MSG_ID) : TL_SEARCH_FLAG_FROM_ID;
    }

    // -------------------------------------------------------------------------
    // Sender resolution & in-chat search launch
    // -------------------------------------------------------------------------

    public static long resolveMessageSenderPeerId(Object rawMsgObj) {
        if (rawMsgObj == null) return 0L;
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (owner == null) return 0L;
        Object fromId = MappedReflect.getObject(owner, "TLRPC$Message", "from_id");
        if (fromId != null) {
            long uid = MappedReflect.getLong(fromId, "TLRPC$Peer", "user_id", 0L);
            if (uid > 0L) return uid;
            long cid = MappedReflect.getLong(fromId, "TLRPC$Peer", "channel_id", 0L);
            if (cid > 0L) return -cid;
            long gid = MappedReflect.getLong(fromId, "TLRPC$Peer", "chat_id", 0L);
            if (gid > 0L) return -gid;
        }
        return 0L;
    }

    public static void triggerSearchBySender(Object chatFrag, int account, long senderId) {
        if (chatFrag == null || senderId == 0L) return;
        try {
            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null) return;

            Class<?> caCls = chatFrag.getClass();
            if (senderId > 0L) {
                Object user = mc.getUser(senderId);
                if (user != null) {
                    String mName = Obfuscate.getMethodName("ChatActivity", "openSearchWithUser");
                    if (invokeSingleArgSearch(chatFrag, caCls, mName, "openSearchWithUser", user)) {
                        return;
                    }
                }
            } else {
                Object chat = mc.getChat(-senderId);
                if (chat != null) {
                    String mName = Obfuscate.getMethodName("ChatActivity", "openSearchWithChat");
                    if (invokeSingleArgSearch(chatFrag, caCls, mName, "openSearchWithChat", chat)) {
                        return;
                    }
                }
            }

            MainHandlerHolder.INSTANCE.post(() -> {
                Context ctx = Utils.getCurrentActivity();
                if (ctx != null) {
                    Toast.makeText(ctx, Translator.get(Keys.SearchBySenderNotResolvedToast), Toast.LENGTH_SHORT).show();
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static boolean invokeSingleArgSearch(
            Object chatFrag, Class<?> caCls, String mappedName, String rawName, Object peerObj) {
        if (peerObj == null) return false;
        for (String candidate : new String[]{mappedName, rawName}) {
            if (candidate == null || candidate.isEmpty()) continue;
            for (Method m : caCls.getDeclaredMethods()) {
                if (candidate.equals(m.getName())
                        && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isInstance(peerObj)) {
                    try {
                        m.setAccessible(true);
                        m.invoke(chatFrag, peerObj);
                        return true;
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Bottom sheet: Pick sender in chat
    // -------------------------------------------------------------------------

    public static void showSenderPickerSheet(Object chatActivityObj, int account, long dialogId) {
        final Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing() || dialogId >= 0L) return;

        try {
            final UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            final Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            final boolean rtl = Translator.isRtl();

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.SearchBySenderTitle),
                    ChatHistoryExporter.resolveDialogTitle(account, dialogId),
                    0.82f, 580);
            sheet.enableKeyboardInsets();

            EditText searchInput = UiSheetComponents.createInput(
                    activity, p, rtl, Translator.get(Keys.SearchBySenderHint));
            sheet.content.addView(searchInput, UiSheetComponents.matchWrap());

            final LinearLayout listCard = UiSheetComponents.createCard(activity, p);
            sheet.content.addView(listCard, UiSheetComponents.topMarginLp(activity, 12));

            final List<ChatContextCollector.SenderSummary> allSenders = new ArrayList<>();
            final Runnable[] rebindList = new Runnable[1];
            rebindList[0] = () -> {
                listCard.removeAllViews();
                String q = searchInput.getText() != null ? searchInput.getText().toString() : "";
                List<ChatContextCollector.SenderSummary> filtered = filterSendersByQuery(allSenders, q);
                long numericId = parseNumericSenderId(q);
                boolean hasItems = false;

                if (numericId != 0L) {
                    boolean alreadyListed = false;
                    for (ChatContextCollector.SenderSummary s : filtered) {
                        if (s.senderId == numericId) {
                            alreadyListed = true;
                            break;
                        }
                    }
                    if (!alreadyListed) {
                        ChatContextCollector.SenderSummary custom = new ChatContextCollector.SenderSummary(
                                numericId, ChatHistoryExporter.resolveDialogTitle(account, numericId), 0);
                        addSenderRow(activity, p, mediumTf, rtl, listCard, sheet, chatActivityObj,
                                account, dialogId, custom, false);
                        hasItems = true;
                    }
                }

                for (ChatContextCollector.SenderSummary s : filtered) {
                    addSenderRow(activity, p, mediumTf, rtl, listCard, sheet, chatActivityObj,
                            account, dialogId, s, hasItems);
                    hasItems = true;
                }

                if (!hasItems) {
                    TextView emptyTv = new TextView(activity);
                    emptyTv.setText(Translator.get(Keys.SearchBySenderEmpty));
                    emptyTv.setTextColor(p.textSecondary);
                    emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                    emptyTv.setGravity(Gravity.CENTER);
                    int pad = UiSheetComponents.dp(activity, 20);
                    emptyTv.setPadding(pad, pad, pad, pad);
                    listCard.addView(emptyTv, UiSheetComponents.matchWrap());
                }
            };

            searchInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    rebindList[0].run();
                }
            });

            sheet.present(p.light);

            MessageStorage.getStorage().post(() -> {
                List<ChatContextCollector.SenderSummary> loaded = buildSenderChoices(account, dialogId);
                AndroidUtilities.runOnUIThread(() -> {
                    if (activity.isFinishing()) return;
                    allSenders.clear();
                    allSenders.addAll(loaded);
                    rebindList[0].run();
                });
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static List<ChatContextCollector.SenderSummary> buildSenderChoices(int account, long dialogId) {
        List<ChatContextCollector.SenderSummary> out = new ArrayList<>();
        long selfId = UserConfig.getInstance(account).getClientUserId();
        List<ChatContextCollector.SenderSummary> recent =
                ChatContextCollector.collectRecentSenders(account, dialogId, 400, 24);
        ChatContextCollector.SenderSummary selfEntry = null;
        List<ChatContextCollector.SenderSummary> others = new ArrayList<>();
        for (ChatContextCollector.SenderSummary s : recent) {
            if (selfId > 0L && s.senderId == selfId) {
                selfEntry = s;
            } else {
                others.add(s);
            }
        }
        if (selfId > 0L) {
            String selfName = selfEntry != null
                    ? selfEntry.name
                    : ChatHistoryExporter.resolveDialogTitle(account, selfId);
            out.add(new ChatContextCollector.SenderSummary(
                    selfId, selfName, selfEntry != null ? selfEntry.messageCount : 0));
        }
        out.addAll(others);
        return out;
    }

    private static void addSenderRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            UiBottomSheet sheet,
            Object chatActivityObj,
            int account,
            long dialogId,
            ChatContextCollector.SenderSummary sender,
            boolean withDivider) {
        if (withDivider) {
            card.addView(UiSheetComponents.createDivider(activity, p));
        }
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int hPad = UiSheetComponents.dp(activity, 14);
        int vPad = UiSheetComponents.dp(activity, 10);
        row.setPadding(hPad, vPad, hPad, vPad);

        LinearLayout infoCol = new LinearLayout(activity);
        infoCol.setOrientation(LinearLayout.VERTICAL);

        TextView nameTv = new TextView(activity);
        nameTv.setText(sender.name);
        nameTv.setTextColor(p.textPrimary);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        nameTv.setTypeface(mediumTf);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        nameTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        infoCol.addView(nameTv, UiSheetComponents.matchWrap());

        TextView subTv = new TextView(activity);
        String meta = sender.messageCount > 0
                ? "ID " + sender.senderId + " \u00B7 " + sender.messageCount
                : "ID " + sender.senderId;
        subTv.setText(meta);
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subTv.setSingleLine(true);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        infoCol.addView(subTv, UiSheetComponents.matchWrap());

        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        infoLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        row.addView(infoCol, infoLp);

        TextView msgsBtn = createCompactActionChip(
                activity, p, mediumTf, Translator.get(Keys.SearchBySenderMessagesBtn));
        msgsBtn.setOnClickListener(v -> {
            sheet.dismiss();
            triggerSearchBySender(chatActivityObj, account, sender.senderId);
        });
        row.addView(msgsBtn, UiSheetComponents.wrapWrap());

        TextView mediaBtn = createCompactActionChip(
                activity, p, mediumTf, Translator.get(Keys.SearchBySenderMediaBtn));
        mediaBtn.setOnClickListener(v -> {
            sheet.dismiss();
            showSenderMediaSheet(chatActivityObj, account, dialogId, sender.senderId, sender.name);
        });
        LinearLayout.LayoutParams mediaLp = UiSheetComponents.wrapWrap();
        mediaLp.setMarginStart(UiSheetComponents.dp(activity, 6));
        row.addView(mediaBtn, mediaLp);

        row.setOnClickListener(v -> {
            sheet.dismiss();
            triggerSearchBySender(chatActivityObj, account, sender.senderId);
        });
        card.addView(row, UiSheetComponents.matchWrap());
    }

    private static TextView createCompactActionChip(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, String label) {
        TextView chip = new TextView(ctx);
        chip.setText(label);
        chip.setTextColor(p.tokens.accentText);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        chip.setTypeface(mediumTf);
        chip.setSingleLine(true);
        float radius = UiSheetComponents.dp(ctx, 10);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(radius);
        bg.setColor(p.accentSoft);
        chip.setBackground(bg);
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        UiDesign.attachPressScale(chip);
        chip.setPadding(
                UiSheetComponents.dp(ctx, 10), UiSheetComponents.dp(ctx, 6),
                UiSheetComponents.dp(ctx, 10), UiSheetComponents.dp(ctx, 6));
        return chip;
    }

    // -------------------------------------------------------------------------
    // Bottom sheet: Browse Shared Media filtered by specific sender
    // -------------------------------------------------------------------------

    public static void showSenderMediaSheet(
            Object chatActivityObj, int account, long dialogId, long senderId, String senderName) {
        final Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing() || dialogId == 0L || senderId == 0L) return;

        try {
            final UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            final Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            final boolean rtl = Translator.isRtl();
            final String resolvedSender = !TextUtils.isEmpty(senderName)
                    ? senderName
                    : ChatHistoryExporter.resolveDialogTitle(account, senderId);
            final long topicId = new ChatActivity(chatActivityObj).getTopicId();

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.SearchSenderMedia),
                    resolvedSender,
                    0.88f, 620);

            LinearLayout filterCard = UiSheetComponents.createCard(activity, p);
            final SenderMediaFilter[] activeFilter = {SenderMediaFilter.PHOTOS_VIDEOS};
            final int[] filterGeneration = {0};
            final List<MediaHit> hits = new ArrayList<>();
            final boolean[] hasMore = {false};
            final boolean[] loading = {true};
            final String[] errorText = {null};

            final LinearLayout resultsCard = UiSheetComponents.createCard(activity, p);
            final TextView loadMoreBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.DeletedLoadMore),
                    UiSheetComponents.BUTTON_SECONDARY);

            final Runnable[] runQuery = new Runnable[1];
            final Runnable[] rebindResults = new Runnable[1];

            SenderMediaFilter[] firstRow = {
                    SenderMediaFilter.PHOTOS_VIDEOS, SenderMediaFilter.FILES, SenderMediaFilter.LINKS
            };
            SenderMediaFilter[] secondRow = {
                    SenderMediaFilter.MUSIC, SenderMediaFilter.VOICE_ROUND, SenderMediaFilter.GIFS
            };
            final Runnable[] syncRow1 = new Runnable[1];
            final Runnable[] syncRow2 = new Runnable[1];

            syncRow1[0] = UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, filterCard, null,
                    new String[]{
                            Translator.get(firstRow[0].labelKey),
                            Translator.get(firstRow[1].labelKey),
                            Translator.get(firstRow[2].labelKey)
                    },
                    () -> indexInRow(activeFilter[0], firstRow),
                    idx -> {
                        activeFilter[0] = firstRow[idx];
                        if (syncRow2[0] != null) syncRow2[0].run();
                        hits.clear();
                        hasMore[0] = false;
                        runQuery[0].run();
                    },
                    false);

            syncRow2[0] = UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, filterCard, null,
                    new String[]{
                            Translator.get(secondRow[0].labelKey),
                            Translator.get(secondRow[1].labelKey),
                            Translator.get(secondRow[2].labelKey)
                    },
                    () -> indexInRow(activeFilter[0], secondRow),
                    idx -> {
                        activeFilter[0] = secondRow[idx];
                        if (syncRow1[0] != null) syncRow1[0].run();
                        hits.clear();
                        hasMore[0] = false;
                        runQuery[0].run();
                    },
                    false);

            sheet.content.addView(filterCard, UiSheetComponents.matchWrap());
            sheet.content.addView(resultsCard, UiSheetComponents.topMarginLp(activity, 12));
            sheet.content.addView(loadMoreBtn, UiSheetComponents.topMarginLp(activity, 10));

            final SimpleDateFormat sdf = new SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault());
            sdf.setTimeZone(MessageTimeConfig.resolveTimeZone());

            rebindResults[0] = () -> {
                resultsCard.removeAllViews();
                if (loading[0] && hits.isEmpty()) {
                    addStatusMessageRow(activity, p, Translator.get(Keys.SearchMediaLoading), resultsCard);
                    loadMoreBtn.setVisibility(View.GONE);
                    return;
                }
                if (errorText[0] != null && hits.isEmpty()) {
                    addStatusMessageRow(activity, p, errorText[0], resultsCard);
                    loadMoreBtn.setVisibility(View.GONE);
                    return;
                }
                if (hits.isEmpty()) {
                    addStatusMessageRow(activity, p, Translator.get(Keys.SearchMediaEmpty), resultsCard);
                    loadMoreBtn.setVisibility(View.GONE);
                    return;
                }

                for (int i = 0; i < hits.size(); i++) {
                    final MediaHit hit = hits.get(i);
                    if (i > 0) resultsCard.addView(UiSheetComponents.createDivider(activity, p));
                    LinearLayout item = new LinearLayout(activity);
                    item.setOrientation(LinearLayout.VERTICAL);
                    int hPad = UiSheetComponents.dp(activity, 16);
                    int vPad = UiSheetComponents.dp(activity, 11);
                    item.setPadding(hPad, vPad, hPad, vPad);

                    TextView titleTv = new TextView(activity);
                    titleTv.setText(formatMediaItemSummary(hit.mediaLabel, hit.text, hit.msgId));
                    titleTv.setTextColor(p.textPrimary);
                    titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                    titleTv.setTypeface(mediumTf);
                    titleTv.setMaxLines(2);
                    titleTv.setEllipsize(TextUtils.TruncateAt.END);
                    titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    item.addView(titleTv, UiSheetComponents.matchWrap());

                    TextView subTv = new TextView(activity);
                    String when = hit.dateSec > 0
                            ? sdf.format(new Date(hit.dateSec * 1000L))
                            : "";
                    subTv.setText(when + " \u00B7 #" + hit.msgId);
                    subTv.setTextColor(p.textSecondary);
                    subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                    subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    item.addView(subTv, UiSheetComponents.matchWrap());

                    item.setOnClickListener(v -> {
                        sheet.dismiss();
                        new ChatActivity(chatActivityObj).scrollToMessageId(hit.msgId, 0, true, 0, true, 0);
                    });
                    resultsCard.addView(item, UiSheetComponents.matchWrap());
                }

                loadMoreBtn.setVisibility(hasMore[0] && !loading[0] ? View.VISIBLE : View.GONE);
            };

            loadMoreBtn.setOnClickListener(v -> {
                if (!loading[0] && hasMore[0]) {
                    runQuery[0].run();
                }
            });

            runQuery[0] = () -> {
                final int gen = ++filterGeneration[0];
                final SenderMediaFilter chosenFilter = activeFilter[0];
                final int offsetId = hits.isEmpty() ? 0 : hits.get(hits.size() - 1).msgId;
                loading[0] = true;
                errorText[0] = null;
                rebindResults[0].run();

                querySenderMediaPage(
                        account, dialogId, topicId, senderId, chosenFilter, offsetId,
                        (pageHits, errMsg) -> AndroidUtilities.runOnUIThread(() -> {
                            if (activity.isFinishing() || gen != filterGeneration[0]) return;
                            loading[0] = false;
                            if (errMsg != null) {
                                errorText[0] = errMsg;
                                hasMore[0] = false;
                            } else {
                                hits.addAll(pageHits);
                                hasMore[0] = pageHits.size() >= MEDIA_PAGE_SIZE;
                            }
                            rebindResults[0].run();
                        }));
            };

            sheet.present(p.light);
            runQuery[0].run();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static int indexInRow(SenderMediaFilter active, SenderMediaFilter[] row) {
        for (int i = 0; i < row.length; i++) {
            if (row[i] == active) return i;
        }
        return -1;
    }

    private static void addStatusMessageRow(
            Context ctx, UiDesign.Palette p, String msg, LinearLayout card) {
        TextView tv = new TextView(ctx);
        tv.setText(msg);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setGravity(Gravity.CENTER);
        int pad = UiSheetComponents.dp(ctx, 20);
        tv.setPadding(pad, pad, pad, pad);
        card.addView(tv, UiSheetComponents.matchWrap());
    }

    private interface MediaPageCallback {
        void onResult(List<MediaHit> pageHits, String errorMessage);
    }

    private static void querySenderMediaPage(
            int account,
            long dialogId,
            long topicId,
            long senderId,
            SenderMediaFilter filter,
            int offsetId,
            MediaPageCallback callback) {
        try {
            MessagesController mc = MessagesController.getInstance(account);
            ConnectionsManager cm = ConnectionsManager.getInstance(account);
            Class<?> reqCls = ReflectHelper.findClassIfExists(ClassNames.TL_MESSAGES_SEARCH, Utils.classLoader);
            Class<?> filterCls = ReflectHelper.findClassIfExists(filter.tlFilterClassName, Utils.classLoader);
            if (mc == null || cm == null || reqCls == null || filterCls == null) {
                callback.onResult(Collections.emptyList(), Translator.get(Keys.SearchMediaFailed));
                return;
            }
            Object peerInput = mc.getInputPeer(dialogId);
            Object fromInput = mc.getInputPeer(senderId);
            if (peerInput == null || fromInput == null) {
                callback.onResult(Collections.emptyList(), Translator.get(Keys.SearchBySenderNotResolvedToast));
                return;
            }

            Object req = reqCls.newInstance();
            ReflectHelper.setObjectField(req, "peer", peerInput);
            ReflectHelper.setObjectField(req, "from_id", fromInput);
            ReflectHelper.setObjectField(req, "filter", filterCls.newInstance());
            ReflectHelper.setObjectField(req, "q", "");
            ReflectHelper.setIntField(req, "limit", MEDIA_PAGE_SIZE);
            ReflectHelper.setIntField(req, "offset_id", offsetId);
            ReflectHelper.setIntField(req, "flags", computeSearchFlags(topicId));
            if (topicId > 0L) {
                ReflectHelper.setIntField(req, "top_msg_id", (int) topicId);
            }

            cm.sendRequest(req, RequestDelegate.run((res, err) -> {
                if (err != null || res == null) {
                    callback.onResult(Collections.emptyList(), Translator.get(Keys.SearchMediaFailed));
                    return;
                }
                ArrayList<Object> rawMsgs = new TLRPC.messages_Messages(res).getMessages();
                List<MediaHit> parsed = new ArrayList<>();
                if (rawMsgs != null) {
                    for (Object rawMsg : rawMsgs) {
                        if (rawMsg == null) continue;
                        TLRPC.Message msg = new TLRPC.Message(rawMsg);
                        int mid = msg.getId();
                        if (mid <= 0) continue;
                        parsed.add(new MediaHit(
                                mid,
                                msg.getDate(),
                                ChatHistoryExporter.extractMediaLabel(rawMsg),
                                msg.getMessage()));
                    }
                }
                callback.onResult(parsed, null);
            }));
        } catch (Throwable t) {
            Logger.e(t);
            callback.onResult(Collections.emptyList(), Translator.get(Keys.SearchMediaFailed));
        }
    }
}
