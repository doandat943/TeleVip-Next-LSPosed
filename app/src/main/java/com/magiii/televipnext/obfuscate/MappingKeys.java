package com.magiii.televipnext.obfuscate;

/**
 * Canonical owner and member keys shared by auto-mapping resolvers and runtime hooks
 * to prevent R8 owner-key mismatches.
 */
public final class MappingKeys {

    public static final String OWNER_BASE_FRAGMENT = "BaseFragment";
    public static final String OWNER_BASE_CONTROLLER = "BaseController";
    public static final String OWNER_CHAT_ACTIVITY = "ChatActivity";
    public static final String OWNER_DIALOGS_ACTIVITY = "DialogsActivity";
    public static final String OWNER_MAIN_TABS_ACTIVITY = "MainTabsActivity";
    public static final String OWNER_CONNECTIONS_MANAGER = "ConnectionsManager";
    public static final String OWNER_MESSAGES_CONTROLLER = "MessagesController";
    public static final String OWNER_NOTIFICATIONS_CONTROLLER = "NotificationsController";
    public static final String OWNER_SEND_MESSAGES_HELPER = "SendMessagesHelper";
    public static final String OWNER_MESSAGE_OBJECT = "MessageObject";
    public static final String OWNER_CHAT_MESSAGE_CELL = "ChatMessageCell";
    public static final String OWNER_USER_CONFIG = "UserConfig";
    public static final String OWNER_THEME = "Theme";
    public static final String OWNER_TLRPC_MESSAGE = "TLRPC$Message";
    public static final String OWNER_TLRPC_DIALOG = "TLRPC$Dialog";
    public static final String OWNER_TLRPC_DOCUMENT_ATTRIBUTE = "TLRPC$DocumentAttribute";
    public static final String OWNER_TLRPC_USER = "TLRPC$User";
    public static final String OWNER_TLRPC_CHAT = "TLRPC$Chat";

    public static final String METHOD_ON_RESUME = "onResume";
    public static final String METHOD_CREATE_VIEW = "createView";
    public static final String METHOD_GET_INSTANCE = "getInstance";
    public static final String METHOD_SEND_REQUEST_INTERNAL = "sendRequestInternal";
    public static final String METHOD_PROCESS_NEW_MESSAGES = "processNewMessages";

    public static final String FIELD_DIALOG_ID = "dialog_id";
    public static final String FIELD_CURRENT_ACCOUNT = "currentAccount";
    public static final String FIELD_ID = "id";
    public static final String FIELD_PEER = "peer";
    public static final String FIELD_VOICE = "voice";
    public static final String FIELD_ROUND_MESSAGE = "round_message";

    private MappingKeys() {}

    public static String memberKey(String owner, String member) {
        return owner + "#" + member;
    }
}
