package com.magiii.televipnext.features.chats;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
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

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.TelegramMessageStore;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.features.chats.export.ChatHistoryExporter;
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
    private static final int CLIENT_FILTER_RAW_PAGE_SIZE = 50;
    private static final int CLIENT_FILTER_MAX_PAGES = 5;
    private static final int TL_SEARCH_FLAG_FROM_ID = 1;
    private static final int MAX_CLIENT_FILTER_DIALOG_CACHE = 128;
    private static final Map<String, Boolean> CLIENT_SIDE_FILTER_DIALOGS =
            Collections.synchronizedMap(new LinkedHashMap<String, Boolean>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                    return size() > MAX_CLIENT_FILTER_DIALOG_CACHE;
                }
            });
    private static final int TL_SEARCH_FLAG_TOP_MSG_ID = 1 << 1;
    // Strictly > Telegram's 200ms hint-hide deferral inside openSearchWithUser/openSearchWithChat.
    private static final long AUTO_LIST_VERIFY_DELAY_MS = 260L;

    static final class AutoListSession {
        int generation;
        boolean pendingVerify;
        boolean userToggledOff;
    }

    private static final Map<Object, AutoListSession> AUTO_LIST_SESSIONS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Boolean> IN_SYNTHETIC_SHOW_LIST = new ThreadLocal<>();
    private static volatile boolean searchListObserverHooked = false;

    public enum SenderMediaFilter {
        PHOTOS_VIDEOS(ClassNames.TL_INPUT_MESSAGES_FILTER_PHOTO_VIDEO, Keys.SearchMediaFilterPhotosVideos),
        FILES(ClassNames.TL_INPUT_MESSAGES_FILTER_DOCUMENT, Keys.SearchMediaFilterFiles),
        LINKS(ClassNames.TL_INPUT_MESSAGES_FILTER_URL, Keys.SearchMediaFilterLinks),
        MUSIC(ClassNames.TL_INPUT_MESSAGES_FILTER_MUSIC, Keys.SearchMediaFilterMusic),
        VOICE_ROUND(ClassNames.TL_INPUT_MESSAGES_FILTER_ROUND_VOICE, Keys.SearchMediaFilterVoice),
        GIFS(ClassNames.TL_INPUT_MESSAGES_FILTER_GIF, Keys.SearchMediaFilterGifs);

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

    public static List<TelegramMessageStore.SenderSummary> filterSendersByQuery(
            List<TelegramMessageStore.SenderSummary> senders, String query) {
        if (senders == null || senders.isEmpty()) return Collections.emptyList();
        String q = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        if (q.isEmpty()) return new ArrayList<>(senders);

        List<TelegramMessageStore.SenderSummary> out = new ArrayList<>();
        for (TelegramMessageStore.SenderSummary s : senders) {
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

    static int beginAutoListSession(AutoListSession session) {
        if (session == null) return 0;
        session.generation++;
        session.pendingVerify = true;
        session.userToggledOff = false;
        return session.generation;
    }

    static void recordObservedShowListCall(AutoListSession session, boolean show, boolean syntheticCall) {
        if (session == null || syntheticCall) return;
        if (!show) {
            session.userToggledOff = true;
            session.pendingVerify = false;
        }
    }

    static boolean consumeDeferredAutoListCheck(AutoListSession session, int expectedGeneration) {
        if (session == null
                || session.generation != expectedGeneration
                || !session.pendingVerify
                || session.userToggledOff) {
            return false;
        }
        session.pendingVerify = false;
        return true;
    }

    public static void ensureSearchListObserverHooked() {
        if (searchListObserverHooked) return;
        synchronized (ChatSenderSearchHelper.class) {
            if (searchListObserverHooked) return;
            Class<?> caCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (caCls == null) return;
            Method showListM = findShowMessagesSearchListViewMethod(caCls);
            if (showListM == null) return;
            searchListObserverHooked = true;
            try {
                HMethod.hookMethod(showListM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(IN_SYNTHETIC_SHOW_LIST.get())) return;
                        if (param.thisObject == null || param.args == null || param.args.length < 1
                                || !(param.args[0] instanceof Boolean)) {
                            return;
                        }
                        AutoListSession session = AUTO_LIST_SESSIONS.get(param.thisObject);
                        if (session != null) {
                            synchronized (session) {
                                recordObservedShowListCall(session, (Boolean) param.args[0], false);
                            }
                        }
                    }
                });
            } catch (Throwable t) {
                searchListObserverHooked = false;
                Logger.e(t);
            }
        }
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
            ensureSearchListObserverHooked();
            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null) return;

            Class<?> caCls = chatFrag.getClass();
            boolean opened = false;
            if (senderId > 0L) {
                Object user = mc.getUser(senderId);
                if (user != null) {
                    String mName = Obfuscate.getMethodName("ChatActivity", "openSearchWithUser");
                    opened = invokeSingleArgSearch(chatFrag, caCls, mName, "openSearchWithUser", user);
                }
            } else {
                Object chat = mc.getChat(-senderId);
                if (chat != null) {
                    String mName = Obfuscate.getMethodName("ChatActivity", "openSearchWithChat");
                    opened = invokeSingleArgSearch(chatFrag, caCls, mName, "openSearchWithChat", chat);
                }
            }

            if (opened) {
                activateFilteredListView(chatFrag);
                return;
            }

            MainThread.post(() -> {
                Context ctx = Utils.getCurrentActivity();
                if (ctx != null) {
                    Toast.makeText(ctx, Translator.get(Keys.SearchBySenderNotResolvedToast), Toast.LENGTH_SHORT).show();
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void activateFilteredListView(Object chatFrag) {
        if (chatFrag == null) return;
        AutoListSession session;
        synchronized (AUTO_LIST_SESSIONS) {
            session = AUTO_LIST_SESSIONS.get(chatFrag);
            if (session == null) {
                session = new AutoListSession();
                AUTO_LIST_SESSIONS.put(chatFrag, session);
            }
        }
        final int expectedGen;
        synchronized (session) {
            expectedGen = beginAutoListSession(session);
        }
        if (!invokeShowMessagesSearchListView(chatFrag, true)) {
            synchronized (session) {
                session.pendingVerify = false;
            }
            return;
        }
        final WeakReference<Object> fragRef = new WeakReference<>(chatFrag);
        final AutoListSession targetSession = session;
        MainThread.postDelayed(() -> {
            Object frag = fragRef.get();
            if (frag == null) return;
            synchronized (targetSession) {
                if (!consumeDeferredAutoListCheck(targetSession, expectedGen)) {
                    return;
                }
            }
            if (!isFragmentViewAttached(frag)) return;
            invokeShowMessagesSearchListView(frag, true);
        }, AUTO_LIST_VERIFY_DELAY_MS);
    }

    private static boolean isFragmentViewAttached(Object fragment) {
        if (fragment == null) return false;
        Object view = MappedReflect.getObject(fragment, "BaseFragment", "fragmentView");
        return view instanceof View;
    }

    static Method findShowMessagesSearchListViewMethod(Class<?> caCls) {
        if (caCls == null) return null;
        String mapped = Obfuscate.getMethodName("ChatActivity", "showMessagesSearchListView");
        for (String candidate : new String[]{mapped, "showMessagesSearchListView"}) {
            if (candidate == null || candidate.isEmpty()) continue;
            Method m = ReflectHelper.findMethodInHierarchy(caCls, candidate, boolean.class);
            if (m != null) return m;
        }
        return null;
    }

    static boolean invokeShowMessagesSearchListView(Object chatFrag, boolean show) {
        if (chatFrag == null) return false;
        Method m = findShowMessagesSearchListViewMethod(chatFrag.getClass());
        if (m == null) return false;
        IN_SYNTHETIC_SHOW_LIST.set(Boolean.TRUE);
        try {
            m.setAccessible(true);
            m.invoke(chatFrag, show);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        } finally {
            IN_SYNTHETIC_SHOW_LIST.remove();
        }
    }

    private static boolean invokeSingleArgSearch(
            Object chatFrag, Class<?> caCls, String mappedName, String rawName, Object peerObj) {
        if (peerObj == null) return false;
        for (String candidate : new String[]{mappedName, rawName}) {
            if (candidate == null || candidate.isEmpty()) continue;
            for (Class<?> cur = caCls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                for (Method m : cur.getDeclaredMethods()) {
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
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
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

            final List<TelegramMessageStore.SenderSummary> allSenders = new ArrayList<>();
            final Runnable[] rebindList = new Runnable[1];
            rebindList[0] = () -> {
                listCard.removeAllViews();
                String q = searchInput.getText() != null ? searchInput.getText().toString() : "";
                List<TelegramMessageStore.SenderSummary> filtered = filterSendersByQuery(allSenders, q);
                long numericId = parseNumericSenderId(q);
                boolean hasItems = false;

                if (numericId != 0L) {
                    boolean alreadyListed = false;
                    for (TelegramMessageStore.SenderSummary s : filtered) {
                        if (s.senderId == numericId) {
                            alreadyListed = true;
                            break;
                        }
                    }
                    if (!alreadyListed) {
                        TelegramMessageStore.SenderSummary custom = new TelegramMessageStore.SenderSummary(
                                numericId, ChatHistoryExporter.resolveDialogTitle(account, numericId), 0);
                        addSenderRow(activity, p, mediumTf, rtl, listCard, sheet, chatActivityObj,
                                account, dialogId, custom, false);
                        hasItems = true;
                    }
                }

                for (TelegramMessageStore.SenderSummary s : filtered) {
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

            ModuleStorage.getStorage().post(() -> {
                List<TelegramMessageStore.SenderSummary> loaded = buildSenderChoices(account, dialogId);
                MainThread.post(() -> {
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

    private static List<TelegramMessageStore.SenderSummary> buildSenderChoices(int account, long dialogId) {
        List<TelegramMessageStore.SenderSummary> out = new ArrayList<>();
        long selfId = UserConfig.getInstance(account).getClientUserId();
        List<TelegramMessageStore.SenderSummary> recent =
                TelegramMessageStore.collectRecentSenders(account, dialogId, 0L, 400, 24);
        TelegramMessageStore.SenderSummary selfEntry = null;
        List<TelegramMessageStore.SenderSummary> others = new ArrayList<>();
        for (TelegramMessageStore.SenderSummary s : recent) {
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
            out.add(new TelegramMessageStore.SenderSummary(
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
            TelegramMessageStore.SenderSummary sender,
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
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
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
            final int[] nextOffsetId = {0};
            final String dialogFilterKey = account + ":" + dialogId + ":" + topicId;
            final boolean[] useClientSideFilter = {
                    Boolean.TRUE.equals(CLIENT_SIDE_FILTER_DIALOGS.get(dialogFilterKey))
            };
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
                        nextOffsetId[0] = 0;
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
                        nextOffsetId[0] = 0;
                        hasMore[0] = false;
                        runQuery[0].run();
                    },
                    false);

            sheet.content.addView(filterCard, UiSheetComponents.matchWrap());
            sheet.content.addView(resultsCard, UiSheetComponents.topMarginLp(activity, 12));
            sheet.content.addView(loadMoreBtn, UiSheetComponents.topMarginLp(activity, 10));

            final SimpleDateFormat sdf = new SimpleDateFormat("MMM d, yyyy HH:mm", Translator.getCurrentLocale());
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
                final int offsetId = nextOffsetId[0];
                loading[0] = true;
                errorText[0] = null;
                rebindResults[0].run();

                querySenderMediaPage(
                        account, dialogId, topicId, senderId, chosenFilter, offsetId, useClientSideFilter[0],
                        (pageHits, newOffsetId, pageHasMore, usedFallback, errMsg) -> MainThread.post(() -> {
                            if (activity.isFinishing() || gen != filterGeneration[0]) return;
                            loading[0] = false;
                            if (usedFallback) {
                                useClientSideFilter[0] = true;
                                CLIENT_SIDE_FILTER_DIALOGS.put(dialogFilterKey, Boolean.TRUE);
                            }
                            if (errMsg != null) {
                                errorText[0] = errMsg;
                                hasMore[0] = false;
                            } else {
                                hits.addAll(pageHits);
                                nextOffsetId[0] = newOffsetId;
                                hasMore[0] = pageHasMore;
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
        void onResult(List<MediaHit> pageHits, int nextOffsetId, boolean hasMore, boolean usedClientFilter, String errorMessage);
    }

    static boolean matchesMediaSignals(
            SenderMediaFilter filter,
            boolean hasPhoto,
            boolean hasWebPage,
            boolean hasDoc,
            String docMime,
            boolean isVideo,
            boolean isGif,
            boolean isMusic,
            boolean isVoiceOrRound,
            boolean isSticker,
            boolean hasUrl) {
        if (filter == null) return false;
        switch (filter) {
            case PHOTOS_VIDEOS:
                return hasPhoto || (isVideo && !isGif && !isVoiceOrRound && !isSticker);
            case FILES:
                return hasDoc && !isSticker && !isGif && !isVideo && !isVoiceOrRound && !isMusic;
            case LINKS:
                return hasWebPage || hasUrl;
            case MUSIC:
                return isMusic;
            case VOICE_ROUND:
                return isVoiceOrRound;
            case GIFS:
                return isGif;
            default:
                return false;
        }
    }

    private static boolean matchesSenderMediaFilter(Object rawMsg, SenderMediaFilter filter) {
        if (rawMsg == null || filter == null) return false;
        Object media = MappedReflect.getObject(rawMsg, "TLRPC$Message", "media");
        boolean hasPhoto = false;
        boolean hasWebPage = false;
        boolean hasDoc = false;
        String docMime = "";
        boolean isVideo = false;
        boolean isGif = false;
        boolean isMusic = false;
        boolean isVoiceOrRound = false;
        boolean isSticker = false;

        if (media != null && !ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_EMPTY, "MessageMediaEmpty")) {
            Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
            if (photo != null && MappedReflect.getLong(photo, "TLRPC$Photo", "id", 0L) != 0L) {
                hasPhoto = true;
            }
            Object webpage = MappedReflect.getObject(media, "TLRPC$MessageMedia", "webpage");
            if (webpage != null && !webpage.getClass().getName().contains("WebPageEmpty")) {
                hasWebPage = true;
            }
            Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (doc != null && MappedReflect.getLong(doc, "TLRPC$Document", "id", 0L) != 0L) {
                hasDoc = true;
                String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
                docMime = mime != null ? mime.toLowerCase(Locale.ROOT) : "";
                boolean hasAnimatedAttr = false;
                boolean hasVideoAttr = false;
                boolean hasRoundVideo = false;
                boolean hasAudioAttr = false;
                boolean hasVoiceAttr = false;
                ArrayList<Object> attrs = MappedReflect.getList(doc, "TLRPC$Document", "attributes");
                if (attrs != null) {
                    for (Object attr : attrs) {
                        if (attr == null) continue;
                        if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_STICKER, "AttributeSticker")
                                || ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_CUSTOM_EMOJI, "AttributeCustomEmoji")) {
                            isSticker = true;
                        } else if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_ANIMATED, "AttributeAnimated")) {
                            hasAnimatedAttr = true;
                        } else if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, "AttributeVideo")) {
                            hasVideoAttr = true;
                            if (MappedReflect.getBoolean(attr, "TLRPC$DocumentAttribute", "round_message", false)) {
                                hasRoundVideo = true;
                            }
                        } else if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, "AttributeAudio")) {
                            hasAudioAttr = true;
                            if (MappedReflect.getBoolean(attr, "TLRPC$DocumentAttribute", "voice", false)) {
                                hasVoiceAttr = true;
                            }
                        }
                    }
                }
                isVoiceOrRound = hasVoiceAttr || hasRoundVideo;
                isGif = hasAnimatedAttr || "image/gif".equals(docMime);
                isVideo = (hasVideoAttr || docMime.startsWith("video/")) && !isGif && !isVoiceOrRound;
                isMusic = (hasAudioAttr && !hasVoiceAttr) || (docMime.startsWith("audio/") && !hasVoiceAttr);
            }
        }

        boolean hasUrl = false;
        if (filter == SenderMediaFilter.LINKS && !hasWebPage) {
            String text = MappedReflect.getString(rawMsg, "TLRPC$Message", "message");
            if (text != null && (text.contains("http://") || text.contains("https://") || text.contains("t.me/"))) {
                hasUrl = true;
            } else {
                ArrayList<Object> ents = MappedReflect.getList(rawMsg, "TLRPC$Message", "entities");
                if (ents != null) {
                    for (Object ent : ents) {
                        if (ent == null) continue;
                        String cn = ent.getClass().getName();
                        if (ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_TEXT_URL, "EntityTextUrl")
                                || cn.contains("EntityUrl")) {
                            hasUrl = true;
                            break;
                        }
                    }
                }
            }
        }
        return matchesMediaSignals(
                filter, hasPhoto, hasWebPage, hasDoc, docMime,
                isVideo, isGif, isMusic, isVoiceOrRound, isSticker, hasUrl);
    }

    private static Object buildSearchRequest(
            Object peerInput,
            Object fromInput,
            String filterClassKey,
            long topicId,
            int offsetId,
            int limit) {
        Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_SEARCH);
        Object filterObj = ClassLoad.newTlInstance(filterClassKey);
        if (req == null || filterObj == null) return null;

        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "peer", peerInput);
        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "from_id", fromInput);
        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "filter", filterObj);
        MappedReflect.setObject(req, "TLRPC$TL_messages_search", "q", "");
        // Clear default empty ArrayList so TL_messages_search.serializeToStream does not set saved_reaction flag bit 3
        MappedReflect.setObjectOptional(req, "TLRPC$TL_messages_search", "saved_reaction", null);
        MappedReflect.setInt(req, "TLRPC$TL_messages_search", "limit", limit);
        MappedReflect.setInt(req, "TLRPC$TL_messages_search", "offset_id", offsetId);
        MappedReflect.setInt(req, "TLRPC$TL_messages_search", "flags", computeSearchFlags(topicId));
        if (topicId > 0L) {
            MappedReflect.setInt(req, "TLRPC$TL_messages_search", "top_msg_id", (int) topicId);
        }
        return req;
    }

    private static void querySenderMediaPage(
            int account,
            long dialogId,
            long topicId,
            long senderId,
            SenderMediaFilter filter,
            int offsetId,
            boolean useClientSideFilter,
            MediaPageCallback callback) {
        try {
            MessagesController mc = MessagesController.getInstance(account);
            ConnectionsManager cm = ConnectionsManager.getInstance(account);
            if (mc == null || cm == null) {
                callback.onResult(Collections.emptyList(), offsetId, false, useClientSideFilter,
                        Translator.get(Keys.SearchMediaFailed));
                return;
            }
            Object peerInput = mc.getInputPeer(dialogId);
            Object fromInput = mc.getInputPeer(senderId);
            if (peerInput == null || fromInput == null) {
                callback.onResult(Collections.emptyList(), offsetId, false, useClientSideFilter,
                        Translator.get(Keys.SearchBySenderNotResolvedToast));
                return;
            }

            if (useClientSideFilter) {
                querySenderMediaClientFiltered(
                        cm, peerInput, fromInput, topicId, filter, offsetId,
                        new ArrayList<>(), 0, callback);
                return;
            }

            Object req = buildSearchRequest(
                    peerInput, fromInput, filter.tlFilterClassName, topicId, offsetId, MEDIA_PAGE_SIZE);
            if (req == null) {
                querySenderMediaClientFiltered(
                        cm, peerInput, fromInput, topicId, filter, offsetId,
                        new ArrayList<>(), 0, callback);
                return;
            }

            cm.sendRequest(req, RequestDelegate.run((res, err) -> {
                if (err != null || res == null) {
                    int errCode = err != null ? MappedReflect.getInt(err, "TL_error", "code", 0) : 0;
                    String errText = err != null ? MappedReflect.getString(err, "TL_error", "text") : "null_res";
                    if (errCode == 400 && "INPUT_FILTER_INVALID".equals(errText)) {
                        CLIENT_SIDE_FILTER_DIALOGS.put(dialogId == 0L ? "" : (account + ":" + dialogId + ":" + topicId), Boolean.TRUE);
                        Logger.l("ChatSenderSearch: filter " + filter.name()
                                + " unsupported (" + errCode + " " + errText + "), caching Empty filter fallback");
                    } else {
                        Logger.w("ChatSenderSearch: filter " + filter.name()
                                + " rejected (" + errCode + " " + errText + "), retrying with Empty filter");
                    }
                    querySenderMediaClientFiltered(
                            cm, peerInput, fromInput, topicId, filter, offsetId,
                            new ArrayList<>(), 0, callback);
                    return;
                }
                ArrayList<Object> rawMsgs = new TLRPC.messages_Messages(res).getMessages();
                List<MediaHit> parsed = new ArrayList<>();
                int lastRawId = offsetId;
                int rawCount = rawMsgs != null ? rawMsgs.size() : 0;
                if (rawMsgs != null) {
                    for (Object rawMsg : rawMsgs) {
                        if (rawMsg == null) continue;
                        TLRPC.Message msg = new TLRPC.Message(rawMsg);
                        int mid = msg.getId();
                        if (mid <= 0) continue;
                        lastRawId = mid;
                        parsed.add(new MediaHit(
                                mid,
                                msg.getDate(),
                                ChatHistoryExporter.extractMediaLabel(rawMsg),
                                msg.getMessage()));
                    }
                }
                callback.onResult(parsed, lastRawId, rawCount >= MEDIA_PAGE_SIZE, false, null);
            }));
        } catch (Throwable t) {
            Logger.e(t);
            callback.onResult(Collections.emptyList(), offsetId, false, useClientSideFilter,
                    Translator.get(Keys.SearchMediaFailed));
        }
    }

    private static void querySenderMediaClientFiltered(
            ConnectionsManager cm,
            Object peerInput,
            Object fromInput,
            long topicId,
            SenderMediaFilter filter,
            int offsetId,
            List<MediaHit> collected,
            int pagesScanned,
            MediaPageCallback callback) {
        Object req = buildSearchRequest(
                peerInput, fromInput, ClassNames.TL_INPUT_MESSAGES_FILTER_EMPTY,
                topicId, offsetId, CLIENT_FILTER_RAW_PAGE_SIZE);
        if (req == null) {
            callback.onResult(collected, offsetId, false, true,
                    collected.isEmpty() ? Translator.get(Keys.SearchMediaFailed) : null);
            return;
        }
        cm.sendRequest(req, RequestDelegate.run((res, err) -> {
            if (err != null || res == null) {
                int errCode = err != null ? MappedReflect.getInt(err, "TL_error", "code", 0) : 0;
                String errText = err != null ? MappedReflect.getString(err, "TL_error", "text") : "null_res";
                Logger.w("ChatSenderSearch: Empty filter query failed (" + errCode + " " + errText + ")");
                callback.onResult(collected, offsetId, false, true,
                        collected.isEmpty() ? Translator.get(Keys.SearchMediaFailed) : null);
                return;
            }
            ArrayList<Object> rawMsgs = new TLRPC.messages_Messages(res).getMessages();
            int rawCount = rawMsgs != null ? rawMsgs.size() : 0;
            int lastRawId = offsetId;
            if (rawMsgs != null) {
                for (Object rawMsg : rawMsgs) {
                    if (rawMsg == null) continue;
                    TLRPC.Message msg = new TLRPC.Message(rawMsg);
                    int mid = msg.getId();
                    if (mid <= 0) continue;
                    lastRawId = mid;
                    if (!matchesSenderMediaFilter(rawMsg, filter)) continue;
                    collected.add(new MediaHit(
                            mid,
                            msg.getDate(),
                            ChatHistoryExporter.extractMediaLabel(rawMsg),
                            msg.getMessage()));
                }
            }
            boolean serverHasMore = rawCount >= CLIENT_FILTER_RAW_PAGE_SIZE && lastRawId != offsetId && lastRawId > 0;
            if (collected.size() < MEDIA_PAGE_SIZE && serverHasMore && pagesScanned + 1 < CLIENT_FILTER_MAX_PAGES) {
                querySenderMediaClientFiltered(
                        cm, peerInput, fromInput, topicId, filter, lastRawId,
                        collected, pagesScanned + 1, callback);
            } else {
                callback.onResult(collected, lastRawId, serverHasMore, true, null);
            }
        }));
    }
}
