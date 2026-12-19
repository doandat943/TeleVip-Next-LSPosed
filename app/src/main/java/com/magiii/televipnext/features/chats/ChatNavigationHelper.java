package com.magiii.televipnext.features.chats;

import android.app.Activity;
import android.text.InputType;
import android.widget.EditText;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;

/**
 * Chat navigation helpers ("Go to first message", "To the message", "Go to Linked Channel")
 * exposed for {@link ChatMenuHubHooks}.
 */
public class ChatNavigationHelper {

    // 1970-01-02 UTC: strictly > 0 even after UTC-12 offset, earlier than any Telegram or imported chat message.
    private static final int FIRST_MESSAGE_DATE = 86400;

    public static boolean isNavigationSupported() {
        return !ClientManager.isNagramFamily(ClientManager.getCurrent())
                && !ClientManager.is(ClientManager.Client.TelegramPlus)
                && !ClientManager.is(ClientManager.Client.EntinyGram)
                && !ClientManager.is(ClientManager.Client.Telegraph);
    }

    public static boolean isToBeginningSupported() {
        return isNavigationSupported()
                && !ClientManager.is(ClientManager.Client.Cherrygram)
                && !ClientManager.is(ClientManager.Client.iMe)
                && !ClientManager.is(ClientManager.Client.iMeWeb)
                && !ClientManager.is(ClientManager.Client.XPlus)
                && !ClientManager.isForkgramFamily(ClientManager.getCurrent());
    }

    public static boolean isLinkedChannelSupported() {
        return !ClientManager.is(ClientManager.Client.Momogram);
    }

    public static void jumpToBeginning(Object chatActivityObj) {
        if (chatActivityObj == null) return;
        ChatActivity chat = new ChatActivity(chatActivityObj);
        if (!chat.jumpToDate(FIRST_MESSAGE_DATE)) {
            chat.scrollToMessageId(1, 0, true, 0, true, 0);
        }
    }

    public static void promptJumpToMessage(Object chatActivityObj) {
        if (chatActivityObj == null) return;
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        ChatActivity chat = new ChatActivity(chatActivityObj);
        EditText input = UiDialog.createEditText(
                activity,
                Translator.get(Keys.InputMessageId),
                InputType.TYPE_CLASS_NUMBER);

        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.InputMessageId))
                .setView(input)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    String text = input.getText().toString().trim();
                    if (!text.isEmpty()) {
                        try {
                            int msgId = Integer.parseInt(text);
                            if (msgId > 0) {
                                chat.scrollToMessageId(msgId, 0, true, 0, true, 0);
                            }
                        } catch (NumberFormatException ignored) {}
                    }
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    public static void openLinkedChannel(Object chatActivityObj) {
        if (chatActivityObj == null) return;
        ChatActivity chat = new ChatActivity(chatActivityObj);
        long linkedId = resolveLinkedChatId(chatActivityObj, chat.getCurrentAccount(), chat.getDialogId());
        if (linkedId != 0L) {
            Activity activity = Utils.getCurrentActivity();
            if (activity != null && !activity.isFinishing()) {
                NativeFeatureNavigator.openChat(activity, -Math.abs(linkedId));
            }
        }
    }

    public static long resolveLinkedChatId(Object chatActivity, int account, long dialogId) {
        try {
            Object chatFull = MappedReflect.getObject(chatActivity, "ChatActivity", "currentChatInfo");
            if (chatFull == null && dialogId < 0L) {
                MessagesController mc = MessagesController.getInstance(account);
                if (mc != null) {
                    chatFull = mc.getChatFull(-dialogId);
                }
            }
            if (chatFull != null) {
                return MappedReflect.getLong(chatFull, "TLRPC$ChatFull", "linked_chat_id", 0L);
            }
        } catch (Throwable ignored) {}
        return 0L;
    }
}
