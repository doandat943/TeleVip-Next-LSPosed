package com.magiii.televipnext.features.messages;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ghost.GhostPolicy;
import com.magiii.televipnext.features.menus.MenuHubConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.settings.ui.MessageBookmarksSheet;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiChatPickerPage;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Provides pack availability checks, execution handlers, and chat bookmarks for
 * {@link com.magiii.televipnext.features.menus.MessageMenuHubHooks} and
 * {@link com.magiii.televipnext.features.menus.ChatMenuHubHooks}:
 * <ul>
 *     <li>Forward / Save to Saved Messages (1-tap)</li>
 *     <li>Forward without Quote / No Caption</li>
 *     <li>Repeat Message (+1)</li>
 *     <li>Copy Part / Plain Text / Caption Only</li>
 *     <li>Reply in Private (DM sender from group)</li>
 *     <li>Delete Local Media from Cache</li>
 *     <li>Bookmark / Jump to Bookmarks (FR-125)</li>
 *     <li>Native Message Menu Customizer</li>
 * </ul>
 */
public final class MessageMenuHooks {

    public static final int OPTION_SAVE_TO_SAVED = 8353910;
    public static final int OPTION_FORWARD_NO_QUOTE = 8353911;
    public static final int OPTION_REPEAT_MESSAGE = 8353912;
    public static final int OPTION_COPY_PART = 8353913;
    public static final int OPTION_REPLY_IN_PRIVATE = 8353914;
    public static final int OPTION_DELETE_FROM_CACHE = 8353915;
    public static final int OPTION_BOOKMARK_MESSAGE = 8353916;
    public static final int OPTION_MESSAGE_DETAILS = 8353917;
    public static final int OPTION_FORWARD_PLAIN_TEXT = 8353918;
    public static final int OPTION_SAVE_COVER_ART = 8353919;
    public static final int OPTION_HIDE_FOR_ME = 8353920;
    public static final int OPTION_SEND_READ_HERE = 8353921;

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    private static final ExecutorService MENU_IO_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TeleVipNext-MsgMenuIO");
        t.setDaemon(true);
        return t;
    });

    private MessageMenuHooks() {}

    public static boolean isPackActionAvailable(
            String actionId,
            int account,
            long dialogId,
            int msgId,
            boolean hasText,
            boolean hasMedia,
            boolean hasAudioOrVideo,
            boolean isOutgoing,
            long senderUserId) {
        if (actionId == null) return false;
        switch (actionId) {
            case MenuHubConfig.MSG_SAVE_TO_SAVED: {
                long selfId = UserConfig.getInstance(account).getClientUserId();
                return selfId != 0L && dialogId != selfId;
            }
            case MenuHubConfig.MSG_FORWARD_NO_QUOTE:
                return true;
            case MenuHubConfig.MSG_REPEAT:
                return dialogId != 0L;
            case MenuHubConfig.MSG_COPY_PART:
            case MenuHubConfig.MSG_FORWARD_PLAIN_TEXT:
                return hasText;
            case MenuHubConfig.MSG_REPLY_IN_PRIVATE:
                return dialogId < 0L && senderUserId > 0L;
            case MenuHubConfig.MSG_DELETE_FROM_CACHE:
                return hasMedia;
            case MenuHubConfig.MSG_BOOKMARK:
            case MenuHubConfig.MSG_HIDE_FOR_ME:
                return dialogId != 0L && msgId > 0;
            case MenuHubConfig.MSG_DETAILS:
                return msgId > 0;
            case MenuHubConfig.MSG_SAVE_COVER_ART:
                return hasAudioOrVideo;
            case MenuHubConfig.MSG_SEND_READ_HERE:
                return dialogId != 0L && msgId > 0 && !isOutgoing
                        && GhostPolicy.shouldHideRead(account, dialogId);
            default:
                return false;
        }
    }

    public static void executePackOption(
            int opt, Object chatFrag, Object rawMsgObj, int account, long dialogId) {
        handleOption(opt, chatFrag, rawMsgObj, account, dialogId);
    }

    public static void openBookmarksForChat(Object chatFrag) {
        if (chatFrag == null) return;
        ChatActivity chat = new ChatActivity(chatFrag);
        int account = chat.getCurrentAccount();
        long dialogId = chat.getDialogId();
        Activity act = Utils.getCurrentActivity();
        if (act == null || act.isFinishing()) return;
        MainHandlerHolder.INSTANCE.post(() -> MessageBookmarksSheet.show(act, account, dialogId,
                entry -> {
                    if (entry.dialogId == dialogId) {
                        chat.scrollToMessageId(entry.messageId, 0, true, 0, true, 0);
                    } else {
                        openChatAtMessage(chatFrag, entry.dialogId, entry.messageId);
                    }
                }));
    }

    private static void handleOption(int opt, Object chatFrag, Object rawMsgObj, int account, long dialogId) {
        Activity act = Utils.getCurrentActivity();
        switch (opt) {
            case OPTION_SAVE_TO_SAVED: {
                long selfId = UserConfig.getInstance(account).getClientUserId();
                if (selfId == 0L) return;
                boolean ok = ForwardAsCopyHelper.copyMessageToPeer(account, rawMsgObj, selfId, false);
                showToast(act, Translator.get(ok ? Keys.MsgMenuSavedToSavedToast : Keys.MsgMenuActionFailed));
                break;
            }
            case OPTION_FORWARD_NO_QUOTE: {
                if (act != null && !act.isFinishing()) {
                    showForwardNoQuotePicker(act, account, rawMsgObj);
                }
                break;
            }
            case OPTION_REPEAT_MESSAGE: {
                if (dialogId == 0L) return;
                boolean ok = ForwardAsCopyHelper.copyMessageToPeer(account, rawMsgObj, dialogId, false);
                if (!ok) showToast(act, Translator.get(Keys.MsgMenuActionFailed));
                break;
            }
            case OPTION_COPY_PART: {
                if (act != null && !act.isFinishing()) {
                    showCopyPartSheet(act, rawMsgObj);
                }
                break;
            }
            case OPTION_REPLY_IN_PRIVATE: {
                long senderUid = resolveSenderUserId(rawMsgObj);
                if (senderUid <= 0L) {
                    showToast(act, Translator.get(Keys.MsgMenuActionFailed));
                    return;
                }
                String text = extractMessageText(rawMsgObj);
                if (!TextUtils.isEmpty(text) && act != null) {
                    String quote = "> " + (text.length() > 300 ? text.substring(0, 300) + "…" : text) + "\n";
                    copyToClipboard(act, quote);
                }
                openChatAtMessage(chatFrag, senderUid, 0);
                if (!TextUtils.isEmpty(text)) {
                    showToast(act, Translator.get(Keys.MsgMenuReplyInPrivateCopied));
                }
                break;
            }
            case OPTION_DELETE_FROM_CACHE: {
                final WeakReference<Activity> actRef = new WeakReference<>(act);
                MENU_IO_EXECUTOR.execute(() -> {
                    File f = ForwardAsCopyHelper.resolveLocalMediaFile(account, rawMsgObj);
                    final String toastMsg;
                    if (f != null && f.exists()) {
                        long bytes = f.length();
                        toastMsg = f.delete()
                                ? String.format(Locale.getDefault(),
                                        Translator.get(Keys.MsgMenuDeletedCacheToast), formatSize(bytes))
                                : Translator.get(Keys.MsgMenuActionFailed);
                    } else {
                        toastMsg = Translator.get(Keys.MsgMenuNoCachedFile);
                    }
                    MainHandlerHolder.INSTANCE.post(() -> showToast(actRef.get(), toastMsg));
                });
                break;
            }
            case OPTION_BOOKMARK_MESSAGE: {
                int msgId = resolveMessageId(rawMsgObj);
                if (dialogId == 0L || msgId <= 0) return;
                String chatTitle = resolveDialogTitle(account, dialogId);
                String text = extractMessageText(rawMsgObj);
                String snippet = !TextUtils.isEmpty(text)
                        ? (text.length() > 140 ? text.substring(0, 140) + "…" : text)
                        : ("[Media #" + msgId + "]");
                MessageBookmarksStore.BookmarkEntry entry = new MessageBookmarksStore.BookmarkEntry(
                        account, dialogId, msgId, chatTitle, "", snippet, System.currentTimeMillis());
                boolean added = MessageBookmarksStore.toggle(entry);
                showToast(act, Translator.get(added ? Keys.MsgMenuBookmarkedToast : Keys.MsgMenuBookmarkRemovedToast));
                break;
            }
            case OPTION_MESSAGE_DETAILS: {
                if (act != null && !act.isFinishing()) {
                    MessageInspector.showInspectorSheet(act, account, rawMsgObj, dialogId);
                }
                break;
            }
            case OPTION_FORWARD_PLAIN_TEXT: {
                if (act != null && !act.isFinishing()) {
                    String plain = extractMessageText(rawMsgObj);
                    if (!TextUtils.isEmpty(plain)) {
                        showForwardPlainTextPicker(act, account, plain);
                    }
                }
                break;
            }
            case OPTION_SAVE_COVER_ART: {
                final Context appCtx = act != null ? act.getApplicationContext() : null;
                final WeakReference<Activity> actRef = new WeakReference<>(act);
                MENU_IO_EXECUTOR.execute(() -> {
                    File f = ForwardAsCopyHelper.resolveLocalMediaFile(account, rawMsgObj);
                    boolean saved = appCtx != null && f != null && f.exists() && extractAndSaveCoverArt(appCtx, f);
                    String toastMsg = Translator.get(saved ? Keys.MsgMenuCoverSavedToast : Keys.MsgMenuCoverNotFoundToast);
                    MainHandlerHolder.INSTANCE.post(() -> showToast(actRef.get(), toastMsg));
                });
                break;
            }
            case OPTION_HIDE_FOR_ME: {
                int msgId = resolveMessageId(rawMsgObj);
                if (dialogId != 0L && msgId > 0) {
                    LocalHiddenMessagesStore.hide(account, dialogId, msgId);
                    com.magiii.televipnext.features.filters.MessageFilterHooks.init();
                    com.magiii.televipnext.features.filters.MessageFilterHooks.refreshVisibleViews();
                    showToast(act, Translator.get(Keys.MsgMenuHiddenForMeToast));
                }
                break;
            }
            case OPTION_SEND_READ_HERE: {
                int msgId = resolveMessageId(rawMsgObj);
                if (dialogId != 0L && msgId > 0) {
                    com.magiii.televipnext.features.ghost.GhostActions.markDialogReadUpTo(
                            account, dialogId, msgId,
                            () -> showToast(act, Translator.get(Keys.MsgMenuReadSentToast)),
                            () -> showToast(act, Translator.get(Keys.MsgMenuActionFailed)));
                }
                break;
            }
            default:
                break;
        }
    }

    public static boolean isOutgoingMessage(Object rawMsgObj) {
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        return owner != null && MappedReflect.getBoolean(owner, "TLRPC$Message", "out", false);
    }

    private static void showForwardPlainTextPicker(Activity activity, int account, String plainText) {
        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        android.graphics.Typeface mediumTf = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL);
        boolean rtl = Translator.isRtl();
        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf, Translator.get(Keys.MsgMenuForwardPlainText), 0.78f, 580).setFixedHeight(true);
        sheet.enableKeyboardInsets();
        final Map<Long, String> chosen = new LinkedHashMap<>();
        UiChatPickerPage.SelectionAdapter adapter = UiChatPickerPage.forMap(chosen);
        UiChatPickerPage.open(activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.MsgMenuForwardPlainText), adapter, () -> {
                    if (!chosen.isEmpty()) {
                        int sent = 0;
                        for (Long targetId : chosen.keySet()) {
                            if (targetId != null && targetId != 0L && sendPlainTextMessage(account, targetId, plainText)) {
                                sent++;
                            }
                        }
                        showToast(activity, Translator.get(sent > 0 ? Keys.MsgMenuForwardedToast : Keys.MsgMenuActionFailed));
                    }
                    sheet.dismiss();
                });
        sheet.present(p.light);
    }

    private static boolean sendPlainTextMessage(int account, long peerId, String text) {
        try {
            Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
            if (smhCls == null || paramsCls == null) return false;
            String getInst = Obfuscate.getMethodName("SendMessagesHelper", "getInstance");
            Object smh = ReflectHelper.callStaticMethod(smhCls, getInst, account);
            if (smh == null) return false;
            String ofName = Obfuscate.getMethodName("SendMessageParams", "ofText");
            Object params = null;
            for (Method m : paramsCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())) continue;
                if (!ofName.equals(m.getName()) && !"of".equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length >= 2 && pt[0] == String.class && pt[1] == long.class) {
                    Object[] args = new Object[pt.length];
                    args[0] = text;
                    args[1] = peerId;
                    for (int i = 2; i < pt.length; i++) {
                        if (pt[i] == boolean.class) args[i] = false;
                        else if (pt[i] == int.class) args[i] = 0;
                        else if (pt[i] == long.class) args[i] = 0L;
                    }
                    m.setAccessible(true);
                    params = m.invoke(null, args);
                    if (params != null) break;
                }
            }
            if (params == null) return false;
            String sendM = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageParams");
            Method sm = ReflectHelper.findMethodExactIfExists(smhCls, sendM, paramsCls);
            if (sm == null && !"sendMessage".equals(sendM)) {
                sm = ReflectHelper.findMethodExactIfExists(smhCls, "sendMessage", paramsCls);
            }
            if (sm == null) return false;
            sm.setAccessible(true);
            sm.invoke(smh, params);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static boolean extractAndSaveCoverArt(Context ctx, File mediaFile) {
        android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
        try {
            mmr.setDataSource(mediaFile.getAbsolutePath());
            byte[] jpegBytes = mmr.getEmbeddedPicture();
            if (jpegBytes == null || jpegBytes.length == 0) {
                android.graphics.Bitmap frame = mmr.getFrameAtTime(0L);
                if (frame != null) {
                    java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                    frame.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, baos);
                    frame.recycle();
                    jpegBytes = baos.toByteArray();
                }
            }
            if (jpegBytes == null || jpegBytes.length == 0) return false;

            String name = "TeleVipNext_Cover_" + System.currentTimeMillis() + ".jpg";
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name);
            cv.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            if (Build.VERSION.SDK_INT >= 29) {
                cv.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_PICTURES + "/Telegram");
            }
            android.net.Uri uri = ctx.getContentResolver().insert(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return false;
            try (java.io.OutputStream os = ctx.getContentResolver().openOutputStream(uri)) {
                if (os == null) return false;
                os.write(jpegBytes);
                os.flush();
                return true;
            }
        } catch (Throwable ignored) {
            return false;
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
    }

    private static void showCopyPartSheet(Activity activity, Object rawMsgObj) {
        String fullText = extractMessageText(rawMsgObj);
        if (TextUtils.isEmpty(fullText)) return;

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        android.graphics.Typeface mediumTf = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL);
        boolean rtl = Translator.isRtl();
        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf,
                Translator.get(Keys.MsgMenuCopyPart),
                Translator.get(Keys.MsgMenuCopyPartHint),
                0.82f, 640);

        LinearLayout textCard = UiSheetComponents.createCard(activity, p);
        int pad = dp(activity, 14);
        textCard.setPadding(pad, pad, pad, pad);
        TextView selectable = new TextView(activity);
        selectable.setText(fullText);
        selectable.setTextColor(p.textPrimary);
        selectable.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        selectable.setLineSpacing(dp(activity, 3f), 1f);
        selectable.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        selectable.setTextAlignment(android.view.View.TEXT_ALIGNMENT_GRAVITY);
        selectable.setTextIsSelectable(true);
        textCard.addView(selectable);
        LinearLayout.LayoutParams clp = UiSheetComponents.matchWrap();
        clp.bottomMargin = dp(activity, 12);
        sheet.content.addView(textCard, clp);

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView copyAll = UiSheetComponents.createActionButton(activity, p, mediumTf,
                Translator.get(Keys.MsgMenuCopyAll), UiSheetComponents.BUTTON_PRIMARY);
        copyAll.setOnClickListener(v -> {
            copyToClipboard(activity, fullText);
            showToast(activity, Translator.get(Keys.MsgMenuCopiedToast));
            sheet.dismiss();
        });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, dp(activity, 44), 1f);
        b1.setMarginEnd(dp(activity, 8));
        btnRow.addView(copyAll, b1);

        TextView copyNoLinks = UiSheetComponents.createActionButton(activity, p, mediumTf,
                Translator.get(Keys.MsgMenuCopyNoLinks), UiSheetComponents.BUTTON_SECONDARY);
        copyNoLinks.setOnClickListener(v -> {
            copyToClipboard(activity, MessageMenuConfig.stripUrls(fullText));
            showToast(activity, Translator.get(Keys.MsgMenuCopiedToast));
            sheet.dismiss();
        });
        btnRow.addView(copyNoLinks, new LinearLayout.LayoutParams(0, dp(activity, 44), 1f));
        sheet.content.addView(btnRow, UiSheetComponents.matchWrap());

        sheet.present(p.light);
    }

    private static void showForwardNoQuotePicker(Activity activity, int account, Object rawMsgObj) {
        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        android.graphics.Typeface mediumTf = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL);
        boolean rtl = Translator.isRtl();

        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf,
                Translator.get(Keys.MsgMenuForwardNoQuote),
                null, 0.88f, 700).setFixedHeight(true);
        sheet.enableKeyboardInsets();

        final boolean[] removeQuote = {true};
        final boolean[] stripCaption = {false};
        final boolean[] sendSilently = {false};
        LinearLayout optCard = UiSheetComponents.createCard(activity, p);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, optCard,
                Translator.get(Keys.MsgMenuRemoveQuote),
                Translator.get(Keys.MsgMenuRemoveQuoteDesc),
                () -> removeQuote[0],
                v -> removeQuote[0] = v,
                null, false);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, optCard,
                Translator.get(Keys.MsgMenuStripCaption),
                Translator.get(Keys.MsgMenuStripCaptionDesc),
                () -> stripCaption[0],
                v -> stripCaption[0] = v,
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, optCard,
                Translator.get(Keys.MsgMenuSendSilently),
                Translator.get(Keys.MsgMenuSendSilentlyDesc),
                () -> sendSilently[0],
                v -> sendSilently[0] = v,
                null, true);
        LinearLayout.LayoutParams olp = UiSheetComponents.matchWrap();
        olp.bottomMargin = dp(activity, 10);
        sheet.content.addView(optCard, olp);

        final Map<Long, String> chosen = new LinkedHashMap<>();
        UiChatPickerPage.SelectionAdapter adapter = UiChatPickerPage.forMap(chosen);
        LinearLayout actionCard = UiSheetComponents.createCard(activity, p);
        int pad = dp(activity, 14);
        actionCard.setPadding(pad, pad, pad, pad);

        TextView pickBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                Translator.get(Keys.MsgMenuPickTargetChat), UiSheetComponents.BUTTON_PRIMARY);
        pickBtn.setOnClickListener(v -> UiChatPickerPage.open(
                activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.MsgMenuForwardNoQuote),
                adapter,
                () -> {
                    if (chosen.isEmpty()) return;
                    int okCount = 0;
                    for (Long targetId : chosen.keySet()) {
                        if (targetId != null && targetId != 0L
                                && ForwardAsCopyHelper.copyMessageToPeer(
                                        account, rawMsgObj, targetId,
                                        removeQuote[0], stripCaption[0], sendSilently[0])) {
                            okCount++;
                        }
                    }
                    chosen.clear();
                    showToast(activity, Translator.get(okCount > 0 ? Keys.MsgMenuForwardedToast : Keys.MsgMenuActionFailed));
                    sheet.dismiss();
                }));
        actionCard.addView(pickBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 44)));
        sheet.content.addView(actionCard, UiSheetComponents.matchWrap());
        sheet.present(p.light);
    }

    private static void openChatAtMessage(Object currentFragment, long dialogId, int messageId) {
        if (dialogId == 0L) return;
        try {
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) return;
            Bundle args = new Bundle();
            if (dialogId > 0L) {
                args.putLong("user_id", dialogId);
            } else {
                args.putLong("chat_id", -dialogId);
            }
            if (messageId > 0) {
                args.putInt("message_id", messageId);
            }
            Object chatFrag = ReflectHelper.newInstance(chatCls, args);
            if (chatFrag != null) {
                NativeFeatureNavigator.presentFragment(Utils.getCurrentActivity(), chatFrag, false, false);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Resolves the fragment's account slot without conflating valid Account {@code 0} with a missing
     * account ({@code < 0}).
     */
    public static int resolveAccountSafe(int fragmentAccount, int fallbackAccount) {
        if (fragmentAccount >= 0) return fragmentAccount;
        return Math.max(0, fallbackAccount);
    }

    public static boolean hasDownloadableMediaInMemory(Object rawMsgObj) {
        if (rawMsgObj == null) return false;
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (owner == null) return false;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return false;
        return !ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_EMPTY, "TL_messageMediaEmpty")
                && !ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_WEBPAGE, "TL_messageMediaWebPage");
    }

    public static boolean hasAudioOrVideoDocumentInMemory(Object rawMsgObj) {
        if (rawMsgObj == null) return false;
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (owner == null) return false;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return false;
        Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (doc == null) return false;
        String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
        if (mime != null && (mime.startsWith("audio/") || mime.startsWith("video/"))) {
            return true;
        }
        Object attrs = MappedReflect.getObject(doc, "TLRPC$Document", "attributes");
        if (attrs instanceof List<?>) {
            for (Object attr : (List<?>) attrs) {
                if (attr == null) continue;
                if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, "TL_documentAttributeAudio")
                        || ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, "TL_documentAttributeVideo")) {
                    return true;
                }
            }
        }
        return false;
    }

    public static String extractMessageText(Object rawMsgObj) {
        if (rawMsgObj == null) return "";
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (owner != null) {
            String s = MappedReflect.getString(owner, "TLRPC$Message", "message");
            if (!TextUtils.isEmpty(s)) return s;
        }
        Object cap = MappedReflect.getObject(rawMsgObj, "MessageObject", "caption");
        if (cap instanceof CharSequence && ((CharSequence) cap).length() > 0) return cap.toString();
        Object txt = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageText");
        if (txt instanceof CharSequence && ((CharSequence) txt).length() > 0) return txt.toString();
        return "";
    }

    public static int resolveMessageId(Object rawMsgObj) {
        if (rawMsgObj == null) return 0;
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        return owner != null ? MappedReflect.getInt(owner, "TLRPC$Message", "id", 0) : 0;
    }

    public static long resolveSenderUserId(Object rawMsgObj) {
        if (rawMsgObj == null) return 0L;
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (owner == null) return 0L;
        Object fromId = MappedReflect.getObject(owner, "TLRPC$Message", "from_id");
        if (fromId != null) {
            long uid = MappedReflect.getLong(fromId, "TLRPC$Peer", "user_id", 0L);
            if (uid > 0L) return uid;
        }
        return 0L;
    }

    private static String resolveDialogTitle(int account, long dialogId) {
        try {
            String title = LocalDialogCatalog.resolvePeerTitle(dialogId);
            if (!TextUtils.isEmpty(title)) return title;
        } catch (Throwable ignored) {}
        return "Chat " + dialogId;
    }

    private static void copyToClipboard(Context ctx, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("TeleVip Next", text));
            }
        } catch (Throwable ignored) {}
    }

    private static void showToast(Context ctx, String msg) {
        if (ctx == null || TextUtils.isEmpty(msg)) return;
        MainHandlerHolder.INSTANCE.post(() -> {
            try {
                Toast.makeText(ctx.getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {}
        });
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static int dp(Context ctx, float v) {
        float d = ctx != null ? ctx.getResources().getDisplayMetrics().density : 2f;
        return Math.round(v * d);
    }
}
