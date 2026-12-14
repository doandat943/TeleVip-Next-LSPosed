package com.magiii.televipnext.telegram.obfuscate;

/**
 * Canonical owner and member keys shared by auto-mapping resolvers and runtime hooks
 * to prevent R8 owner-key mismatches.
 */
public final class MappingKeys {

    public static final String OWNER_BASE_FRAGMENT = "BaseFragment";
    public static final String OWNER_BASE_CONTROLLER = "BaseController";
    public static final String OWNER_CONNECTIONS_MANAGER = "ConnectionsManager";
    public static final String OWNER_NOTIFICATIONS_CONTROLLER = "NotificationsController";
    public static final String OWNER_MESSAGE_OBJECT = "MessageObject";
    public static final String OWNER_TLRPC_MESSAGE = "TLRPC$Message";
    public static final String OWNER_TLRPC_DIALOG = "TLRPC$Dialog";
    public static final String OWNER_TLRPC_DOCUMENT_ATTRIBUTE = "TLRPC$DocumentAttribute";

    public static final String METHOD_ON_RESUME = "onResume";
    public static final String METHOD_CREATE_VIEW = "createView";
    public static final String METHOD_GET_INSTANCE = "getInstance";

    public static final String FIELD_DIALOG_ID = "dialog_id";
    public static final String FIELD_CURRENT_ACCOUNT = "currentAccount";
    public static final String FIELD_ID = "id";
    public static final String FIELD_PEER = "peer";
    public static final String FIELD_VOICE = "voice";
    public static final String FIELD_ROUND_MESSAGE = "round_message";
    public static final String FIELD_FILE_NAME = "file_name";

    private MappingKeys() {}

    public static String memberKey(String owner, String member) {
        return owner + "#" + member;
    }
}
