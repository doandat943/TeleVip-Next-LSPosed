package com.magiii.televipnext.features.ghost;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.application.AndroidUtilities;
import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.ArgsResolver;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiDialog;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.messenger.MessageObject;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tracks exact local read timestamps for outgoing messages and surfaces them in two clean places:
 * <ol>
 *     <li><b>Native Telegram popup seamless injection</b>: intercepts {@code TL_messages_getOutboxReadDate}
 *     responses — harvesting genuine server timestamps permanently, and serving a synthetic
 *     {@code TL_outboxReadDate} whenever Telegram returns a privacy/Premium/7-day error while we
 *     have a locally recorded timestamp.</li>
 *     <li><b>Message tap popup menu row</b>: adds a crisp {@code "Read HH:mm:ss"} row for any
 *     outgoing message with a recorded read timestamp across private chats, groups, and secret chats;
 *     tapping opens full Sent / Read / Read-after details with 1-tap Copy.</li>
 * </ol>
 * Independent of Hide Seen / Ghost Master Pause so read-time tracking keeps working even while
 * Ghost Mode is paused or turned off.
 */
public final class OutgoingReadTimeHook {

    private static final int OPTION_OUTGOING_READ_TIME = 8353903;
    private static final int MAX_VALID_CLOUD_ID = Integer.MAX_VALUE - 1000;

    private static volatile boolean initialized = false;
    private static volatile Method cachedLsaGetMethod;
    private static volatile Class<?> cachedLsaClass;

    // Context carried from fillMessageMenu -> processSelectedOption
    private static volatile long lastMenuSentAtSec = 0L;
    private static volatile OutgoingReadTimeStore.ReadRecord lastMenuRecord = null;

    private OutgoingReadTimeHook() {}

    public static boolean isEnabled() {
        if (ConfigManager.showOutgoingReadTime != null) {
            return ConfigManager.showOutgoingReadTime.isEnable();
        }
        return ConfigPreferences.isInitialized() && ConfigPreferences.getBoolean(Keys.ShowOutgoingReadTime);
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookProcessUpdateArray();
            hookGetOutboxReadDateRpc();
            hookChatBaselineAndMenu();
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // 1. Live capture of outbox read updates (private, group, supergroup, secret)
    // -------------------------------------------------------------------------

    private static void hookProcessUpdateArray() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null) return;
        String methodName = Obfuscate.getMethodName("MessagesController", "processUpdateArray");
        if (methodName == null) return;

        HMethod.hookMethod(
                mcCls,
                methodName,
                ArgsResolver.merge("processUpdateArray",
                        new Class[]{ArrayList.class, ArrayList.class, ArrayList.class, boolean.class, int.class},
                        new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                if (!isEnabled() || param.args == null || param.args.length == 0) {
                                    return;
                                }
                                Object updatesObj = param.args[0];
                                if (!(updatesObj instanceof List<?>)) return;
                                List<?> updates = (List<?>) updatesObj;
                                if (updates.isEmpty()) return;
                                try {
                                    int acc = MessagesStorage.resolveAccountFromController(param.thisObject);
                                    int account = acc >= 0 ? acc : UserConfig.getSelectedAccount();
                                    captureOutboxUpdates(account, param.thisObject, updates);
                                } catch (Throwable t) {
                                    Logger.e(t);
                                }
                            }
                        }));
    }

    private static void captureOutboxUpdates(int account, Object mcObj, List<?> updates) {
        long nowSec = System.currentTimeMillis() / 1000L;
        long selfId = resolveSelfUserId(account);

        for (Object u : updates) {
            if (u == null) continue;
            if (ClassLoad.isTlInstance(u, ClassNames.TL_UPDATE_READ_HISTORY_OUTBOX, "TL_updateReadHistoryOutbox")) {
                Object peer = GhostPeerResolver.readMappedObject(u, "TL_update$TL_updateReadHistoryOutbox", "peer");
                long did = GhostPeerResolver.dialogIdFromPeer(peer);
                int maxId = GhostPeerResolver.readMappedInt(u, "TL_update$TL_updateReadHistoryOutbox", "max_id");
                if (did == 0L || (selfId > 0L && did == selfId) || maxId <= 0 || maxId > MAX_VALID_CLOUD_ID) {
                    continue;
                }
                int oldMax = readDialogOutboxMaxId(mcObj, did);
                OutgoingReadTimeStore.recordLiveOutboxAdvance(
                        account, did, Math.max(0, oldMax), oldMax >= 0, maxId, nowSec);
            } else if (ClassLoad.isTlInstance(u, ClassNames.TL_UPDATE_READ_CHANNEL_OUTBOX, "TL_updateReadChannelOutbox")) {
                long chId = GhostPeerResolver.readMappedLong(u, "TL_update$TL_updateReadChannelOutbox", "channel_id");
                int maxId = GhostPeerResolver.readMappedInt(u, "TL_update$TL_updateReadChannelOutbox", "max_id");
                if (chId <= 0L || maxId <= 0 || maxId > MAX_VALID_CLOUD_ID) continue;
                long did = -chId;
                int oldMax = readDialogOutboxMaxId(mcObj, did);
                OutgoingReadTimeStore.recordLiveOutboxAdvance(
                        account, did, Math.max(0, oldMax), oldMax >= 0, maxId, nowSec);
            } else if (ClassLoad.isTlInstance(u, ClassNames.TL_UPDATE_ENCRYPTED_MESSAGES_READ, "TL_updateEncryptedMessagesRead")) {
                int chatId = GhostPeerResolver.readMappedInt(u, "TL_update$TL_updateEncryptedMessagesRead", "chat_id");
                int maxDate = GhostPeerResolver.readMappedInt(u, "TL_update$TL_updateEncryptedMessagesRead", "max_date");
                int readDate = GhostPeerResolver.readMappedInt(u, "TL_update$TL_updateEncryptedMessagesRead", "date");
                if (chatId == 0 || maxDate <= 0) continue;
                long did = GhostPeerResolver.makeEncryptedDialogId(chatId);
                long effectiveReadSec = readDate > 0 ? readDate : nowSec;
                OutgoingReadTimeStore.recordLiveOutboxAdvance(
                        account, did, 0, false, maxDate, effectiveReadSec);
            }
        }
    }

    // -------------------------------------------------------------------------
    // 2. Native TL_messages_getOutboxReadDate harvest & fallback injection
    // -------------------------------------------------------------------------

    private static void hookGetOutboxReadDateRpc() {
        Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
        if (cmCls == null) return;

        HMethod.hookMethod(
                cmCls,
                Obfuscate.getMethodName("ConnectionsManager", "sendRequestInternal"),
                ArgsResolver.merge("sendRequestInternal", new Class[]{
                        ClassLoad.getClass(ClassNames.TL_OBJECT),
                        ClassLoad.getClass(ClassNames.REQUEST_DELEGATE),
                        ClassLoad.getClass(ClassNames.REQUEST_DELEGATE_TIMESTAMP),
                        ClassLoad.getClass(ClassNames.QUICK_ACK_DELEGATE),
                        ClassLoad.getClass(ClassNames.WRITE_TO_SOCKET_DELEGATE),
                        int.class, int.class, int.class, boolean.class, int.class
                }, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!isEnabled() || param.args == null || param.args.length < 2) return;
                        Object req = param.args[0];
                        Object origDelegate = param.args[1];
                        if (req == null || origDelegate == null) return;
                        if (!ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_GET_OUTBOX_READ_DATE, "TL_messages_getOutboxReadDate")) {
                            return;
                        }
                        try {
                            int resolvedAcc = MessagesStorage.resolveAccountFromController(param.thisObject);
                            int account = resolvedAcc >= 0 ? resolvedAcc : UserConfig.getSelectedAccount();
                            Object peer = GhostPeerResolver.readMappedObject(req, "TLRPC$TL_messages_getOutboxReadDate", "peer");
                            long dialogId = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
                            int msgId = GhostPeerResolver.readMappedInt(req, "TLRPC$TL_messages_getOutboxReadDate", "msg_id");
                            if (dialogId == 0L || msgId <= 0) return;

                            Class<?> reqDelegateCls = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
                            if (reqDelegateCls == null || !reqDelegateCls.isInterface()) return;

                            param.args[1] = Proxy.newProxyInstance(
                                    reqDelegateCls.getClassLoader(),
                                    new Class<?>[]{reqDelegateCls},
                                    (proxy, method, args) -> {
                                        if (method.getDeclaringClass() == Object.class) {
                                            return method.invoke(origDelegate, args);
                                        }
                                        if (args != null && args.length >= 2) {
                                            Object resp = args[0];
                                            Object err = args[1];
                                            try {
                                                if (resp != null && err == null
                                                        && ClassLoad.isTlInstance(resp, ClassNames.TL_OUTBOX_READ_DATE, "TL_outboxReadDate")) {
                                                    int srvDate = GhostPeerResolver.readMappedInt(resp, "TLRPC$TL_outboxReadDate", "date");
                                                    if (srvDate > 0) {
                                                        OutgoingReadTimeStore.recordExactServerReadDate(account, dialogId, msgId, srvDate);
                                                    }
                                                } else if (resp == null || err != null) {
                                                    OutgoingReadTimeStore.ReadRecord local =
                                                            OutgoingReadTimeStore.lookup(account, dialogId, msgId, 0L);
                                                    if (local != null && local.readAtSec > 0L) {
                                                        Object synth = ClassLoad.newTlInstance(ClassNames.TL_OUTBOX_READ_DATE);
                                                        if (synth != null) {
                                                            GhostPeerResolver.setMappedInt(
                                                                    synth, "TLRPC$TL_outboxReadDate", "date", (int) local.readAtSec);
                                                            args[0] = synth;
                                                            args[1] = null;
                                                        }
                                                    }
                                                }
                                            } catch (Throwable t) {
                                                Logger.e(t);
                                            }
                                        }
                                        return method.invoke(origDelegate, args);
                                    });
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }
                }));
    }

    // -------------------------------------------------------------------------
    // 3. Chat baseline seeding + universal message tap menu row & details dialog
    // -------------------------------------------------------------------------

    private static void hookChatBaselineAndMenu() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        // Seed dialog read_outbox_max_id baseline whenever a chat opens so batch reads are captured accurately.
        String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
        Method createViewMethod = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
        if (createViewMethod != null) {
            HMethod.hookMethod(createViewMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isEnabled()) return;
                    try {
                        ChatActivity chat = new ChatActivity(param.thisObject);
                        long dialogId = chat.getDialogId();
                        int account = chat.getCurrentAccount();
                        if (dialogId == 0L || GhostPeerResolver.isEncryptedDialog(dialogId)) return;
                        MessagesController mc = MessagesController.getInstance(account);
                        if (mc == null || mc.getMessagesControllerObject() == null) return;
                        int outboxMax = readDialogOutboxMaxId(mc.getMessagesControllerObject(), dialogId);
                        if (outboxMax > 0 && outboxMax <= MAX_VALID_CLOUD_ID) {
                            OutgoingReadTimeStore.seedBaselineIfUnknown(account, dialogId, outboxMax);
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }

        // Inject exact "Read HH:mm:ss" row into message tap popup menu for outgoing messages we tracked.
        String fillMenuMethod = Obfuscate.getMethodName("ChatActivity", "fillMessageMenu");
        XposedCompat.hookAllMethods(chatCls, fillMenuMethod, new BaseMethodHook() {
            @Override
            @SuppressWarnings("unchecked")
            protected void afterMethod(MethodHookParam param) {
                if (!isEnabled()) return;
                try {
                    Object rawMsgObj = extractSelectedMessageObject(param);
                    if (rawMsgObj == null) return;

                    MessageObject msgObj = new MessageObject(rawMsgObj);
                    TLRPC.Message owner = msgObj.getMessageOwner();
                    if (owner == null || owner.get_Message() == null) return;
                    if (!isOutgoingMessage(owner.get_Message(), owner)) return;

                    ChatActivity chat = new ChatActivity(param.thisObject);
                    int account = chat.getCurrentAccount();
                    long dialogId = chat.getDialogId();
                    if (dialogId == 0L) {
                        dialogId = msgObj.getDialogId();
                    }
                    if (dialogId == 0L) return;
                    long selfId = resolveSelfUserId(account);
                    if (selfId > 0L && dialogId == selfId) return;

                    long sentAtSec = owner.getDate();
                    int lookupKey = GhostPeerResolver.isEncryptedDialog(dialogId)
                            ? (int) sentAtSec
                            : owner.getId();
                    if (lookupKey <= 0) return;

                    OutgoingReadTimeStore.ReadRecord rec =
                            OutgoingReadTimeStore.lookup(account, dialogId, lookupKey, sentAtSec);
                    if (rec == null || rec.readAtSec <= 0L) return;

                    List<ArrayList<?>> allLists = new ArrayList<>();
                    if (param.args != null) {
                        for (Object arg : param.args) {
                            if (arg instanceof ArrayList) {
                                allLists.add((ArrayList<?>) arg);
                            }
                        }
                    }
                    if (allLists.size() < 2) return;

                    ArrayList<CharSequence> items = null;
                    ArrayList<Integer> icons = null;
                    ArrayList<Integer> options = null;
                    List<ArrayList<Integer>> intLists = new ArrayList<>();

                    for (ArrayList<?> list : allLists) {
                        Object first = firstNonNull(list);
                        if (first instanceof CharSequence) {
                            if (items == null) items = (ArrayList<CharSequence>) list;
                        } else if (first instanceof Integer) {
                            intLists.add((ArrayList<Integer>) list);
                        }
                    }
                    if (items == null) return;

                    for (ArrayList<Integer> intList : intLists) {
                        if (hasResourceId(intList)) {
                            icons = intList;
                        } else if (options == null) {
                            options = intList;
                        }
                    }
                    if (options == null) {
                        for (ArrayList<Integer> intList : intLists) {
                            if (intList != icons) {
                                options = intList;
                                break;
                            }
                        }
                    }
                    if (options == null || options.contains(OPTION_OUTGOING_READ_TIME)) return;

                    lastMenuSentAtSec = sentAtSec;
                    lastMenuRecord = rec;

                    String compact = OutgoingReadTimeStore.formatCompactReadTime(
                            rec.readAtSec, System.currentTimeMillis());
                    String label = String.format(Locale.getDefault(), Translator.get(Keys.OutgoingReadAt), compact);
                    items.add(label);
                    options.add(OPTION_OUTGOING_READ_TIME);
                    if (icons != null) {
                        int iconRes = SettingsIconResolver.resolveDrawableId("msg_seen", "msg_markread", "msg_info");
                        if (iconRes == 0) {
                            iconRes = fallbackIconFromList(icons);
                        }
                        icons.add(iconRes);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });

        String processOptionMethod = Obfuscate.getMethodName("ChatActivity", "processSelectedOption");
        XposedCompat.hookAllMethods(chatCls, processOptionMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isEnabled()) return;
                try {
                    if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) {
                        return;
                    }
                    if ((Integer) param.args[0] != OPTION_OUTGOING_READ_TIME) return;
                    param.setResult(null);

                    long sentAtSec = lastMenuSentAtSec;
                    OutgoingReadTimeStore.ReadRecord rec = lastMenuRecord;
                    try {
                        ChatActivity chat = new ChatActivity(param.thisObject);
                        MessageObject selected = chat.getSelectedObject();
                        if (selected != null && selected.getMessageObject() != null) {
                            TLRPC.Message owner = selected.getMessageOwner();
                            if (owner != null && owner.get_Message() != null) {
                                long did = chat.getDialogId();
                                if (did == 0L) did = selected.getDialogId();
                                long sSec = owner.getDate();
                                int key = GhostPeerResolver.isEncryptedDialog(did) ? (int) sSec : owner.getId();
                                OutgoingReadTimeStore.ReadRecord fresh =
                                        OutgoingReadTimeStore.lookup(chat.getCurrentAccount(), did, key, sSec);
                                if (fresh != null) {
                                    rec = fresh;
                                    sentAtSec = sSec;
                                }
                            }
                        }
                    } catch (Throwable ignored) {}

                    if (rec != null && rec.readAtSec > 0L) {
                        showReadDetailsDialog(sentAtSec, rec);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void showReadDetailsDialog(long sentAtSec, OutgoingReadTimeStore.ReadRecord rec) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        boolean rtl = Translator.isRtl();
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        float d = activity.getResources().getDisplayMetrics().density;

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(p.accentSoft);
        cardBg.setCornerRadius(Math.round(12 * d));
        card.setBackground(cardBg);
        card.setPadding(Math.round(14 * d), Math.round(10 * d), Math.round(14 * d), Math.round(10 * d));

        String sentFmt = OutgoingReadTimeStore.formatFullTimestamp(sentAtSec);
        String readFmt = OutgoingReadTimeStore.formatFullTimestamp(rec.readAtSec);
        String delta = OutgoingReadTimeStore.formatReadDelta(sentAtSec, rec.readAtSec);
        String sourceLabel = Translator.get(rec.source == OutgoingReadTimeStore.SOURCE_SERVER
                ? Keys.OutgoingReadSourceServer
                : Keys.OutgoingReadSourceLive);

        StringBuilder copyBuf = new StringBuilder();
        boolean first = true;
        if (!sentFmt.isEmpty()) {
            addDetailRow(activity, card, p, mediumTf, rtl, d,
                    Translator.get(Keys.OutgoingReadSentLabel), sentFmt, false, !first);
            copyBuf.append(Translator.get(Keys.OutgoingReadSentLabel)).append(": ").append(sentFmt).append('\n');
            first = false;
        }
        addDetailRow(activity, card, p, mediumTf, rtl, d,
                Translator.get(Keys.OutgoingReadTimeLabel), readFmt, true, !first);
        copyBuf.append(Translator.get(Keys.OutgoingReadTimeLabel)).append(": ").append(readFmt);
        first = false;

        if (!delta.isEmpty()) {
            addDetailRow(activity, card, p, mediumTf, rtl, d,
                    Translator.get(Keys.OutgoingReadAfterLabel), delta, false, !first);
            copyBuf.append('\n').append(Translator.get(Keys.OutgoingReadAfterLabel)).append(": ").append(delta);
        }

        TextView srcTv = new TextView(activity);
        srcTv.setText(rec.source == OutgoingReadTimeStore.SOURCE_LIVE
                ? (sourceLabel + " · " + Translator.get(Keys.OutgoingReadApproxHint))
                : sourceLabel);
        srcTv.setTextColor(p.textSecondary);
        srcTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        srcTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        srcTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Math.round(10 * d);
        card.addView(srcTv, slp);

        final String copyPayload = copyBuf.toString();
        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.OutgoingReadDetailsTitle))
                .setView(card)
                .setPositiveButton(Translator.get(Keys.CopyAction), () -> copyToClipboard(activity, copyPayload))
                .setNegativeButton(Translator.get(Keys.Done), null)
                .show();
    }

    private static void addDetailRow(
            Context ctx,
            LinearLayout parent,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            float d,
            String label,
            String value,
            boolean accent,
            boolean addDivider) {
        if (addDivider) {
            View div = new View(ctx);
            div.setBackgroundColor(p.divider);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(0.6f * d)));
            dlp.topMargin = Math.round(7 * d);
            dlp.bottomMargin = Math.round(7 * d);
            parent.addView(div, dlp);
        }
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView lbl = new TextView(ctx);
        lbl.setText(label);
        lbl.setTextColor(p.textSecondary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        lbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        TextView val = new TextView(ctx);
        val.setText(value);
        val.setTextColor(accent ? p.accentBlue : p.textPrimary);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        val.setTypeface(mediumTf);
        val.setGravity(rtl ? Gravity.LEFT : Gravity.RIGHT);
        val.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        LinearLayout.LayoutParams lpLbl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams lpVal = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            lpVal.rightMargin = Math.round(10 * d);
            row.addView(val, lpVal);
            row.addView(lbl, lpLbl);
        } else {
            lpLbl.rightMargin = Math.round(10 * d);
            row.addView(lbl, lpLbl);
            row.addView(val, lpVal);
        }
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static void copyToClipboard(Context ctx, String text) {
        if (ctx == null || TextUtils.isEmpty(text)) return;
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("ReadTime", text));
                AndroidUtilities.runOnUIThread(() -> {
                    Context c = Utils.getCurrentActivity();
                    if (c == null) c = ApplicationLoaderHook.getApplicationContext();
                    if (c != null) Toast.makeText(c, Translator.get(Keys.Copied), Toast.LENGTH_SHORT).show();
                });
            }
        } catch (Throwable ignored) {}
    }

    // -------------------------------------------------------------------------
    // Reflection helpers
    // -------------------------------------------------------------------------

    private static boolean isOutgoingMessage(Object rawMsg, TLRPC.Message owner) {
        if (rawMsg == null || owner == null) return false;
        if (GhostPeerResolver.readMappedBoolean(rawMsg, "TLRPC$Message", "out")) return true;
        return (owner.getFlags() & 2) != 0;
    }

    /**
     * Reads {@code dialog.read_outbox_max_id} from {@code MessagesController#dialogs_dict}.
     * Returns {@code -1} if the dialog is not currently cached in memory.
     */
    private static int readDialogOutboxMaxId(Object mcObj, long dialogId) {
        if (mcObj == null || dialogId == 0L) return -1;
        try {
            String dictField = Obfuscate.getFieldName("MessagesController", "dialogs_dict");
            Field f = ReflectHelper.findFieldIfExists(mcObj.getClass(), dictField);
            if (f == null && !"dialogs_dict".equals(dictField)) {
                f = ReflectHelper.findFieldIfExists(mcObj.getClass(), "dialogs_dict");
            }
            if (f == null) return -1;
            f.setAccessible(true);
            Object dict = f.get(mcObj);
            if (dict == null) return -1;
            Method getM = findLsaGetMethod(dict.getClass());
            if (getM == null) return -1;
            Object dlg = getM.invoke(dict, dialogId);
            if (dlg == null) return -1;
            return GhostPeerResolver.readMappedInt(dlg, "TLRPC$Dialog", "read_outbox_max_id");
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static Method findLsaGetMethod(Class<?> cls) {
        if (cls == null) return null;
        if (cachedLsaClass == cls && cachedLsaGetMethod != null) {
            return cachedLsaGetMethod;
        }
        String mapped = Obfuscate.getMethodName("LongSparseArray", "get");
        Method m = ReflectHelper.findMethodExactIfExists(cls, mapped, long.class);
        if (m == null && !"get".equals(mapped)) {
            m = ReflectHelper.findMethodExactIfExists(cls, "get", long.class);
        }
        if (m != null) {
            m.setAccessible(true);
            cachedLsaClass = cls;
            cachedLsaGetMethod = m;
        }
        return m;
    }

    private static long resolveSelfUserId(int account) {
        try {
            UserConfig uc = UserConfig.getInstance(account);
            if (uc != null && uc.get_UserConfig() != null) {
                return uc.getClientUserId();
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static Object extractSelectedMessageObject(BaseMethodHook.MethodHookParam param) {
        if (param.args != null && param.args.length > 0 && param.args[0] != null) {
            Class<?> moClass = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
            if (moClass == null || moClass.isInstance(param.args[0])) {
                return param.args[0];
            }
        }
        try {
            MessageObject selected = new ChatActivity(param.thisObject).getSelectedObject();
            return selected != null ? selected.getMessageObject() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object firstNonNull(ArrayList<?> list) {
        for (Object item : list) {
            if (item != null) return item;
        }
        return null;
    }

    private static boolean hasResourceId(ArrayList<Integer> list) {
        for (Integer val : list) {
            if (val != null && val >= 0x01000000) return true;
        }
        return false;
    }

    private static int fallbackIconFromList(ArrayList<Integer> existingIcons) {
        if (existingIcons != null) {
            for (Integer iconId : existingIcons) {
                if (iconId != null && iconId >= 0x01000000) return iconId;
            }
        }
        return SettingsIconResolver.getIconSettings();
    }
}
