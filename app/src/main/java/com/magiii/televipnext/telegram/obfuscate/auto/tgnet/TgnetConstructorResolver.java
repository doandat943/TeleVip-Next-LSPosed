package com.magiii.televipnext.telegram.obfuscate.auto.tgnet;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves obfuscated TL constructor IDs, media/story/dialog-sync fields, and copy-forward TL structures.
 */
public final class TgnetConstructorResolver {

    private TgnetConstructorResolver() {}

    public static String resolveObfuscatedTgnetConstructors(MappingContext ctx, DexScanner scanner, String tlObjectDesc) {
        if (tlObjectDesc == null) return null;
        Map<Integer, String> ctorTargets = new HashMap<>();
        ctorTargets.put(0xa20db0e5, ClassNames.TL_UPDATE_DELETE_MESSAGES);
        ctorTargets.put(0xc32d5b12, ClassNames.TL_UPDATE_DELETE_CHANNEL_MESSAGES);
        ctorTargets.put(0x6628562c, ClassNames.TL_ACCOUNT_UPDATE_STATUS);
        ctorTargets.put(0x0e306d3a, ClassNames.TL_MESSAGES_READ_HISTORY);
        ctorTargets.put(0xcc104937, ClassNames.TL_CHANNELS_READ_HISTORY);
        ctorTargets.put(0x84d19185, ClassNames.TL_MESSAGES_AFFECTED);
        ctorTargets.put(0xb45c69d1, ClassNames.TL_MESSAGES_AFFECTED_HISTORY);
        ctorTargets.put(0x27bcbbfc, ClassNames.TL_INPUT_PEER_CHANNEL);
        ctorTargets.put(0x7f4b690a, ClassNames.TL_MESSAGES_READ_ENCRYPTED_HISTORY);
        ctorTargets.put(0xf731a9f4, ClassNames.TL_MESSAGES_READ_DISCUSSION);
        ctorTargets.put(0x36a73f77, ClassNames.TL_MESSAGES_READ_MESSAGE_CONTENTS);
        ctorTargets.put(0xeab5dc38, ClassNames.TL_CHANNELS_READ_MESSAGE_CONTENTS);
        ctorTargets.put(0x36e5bf4d, ClassNames.TL_MESSAGES_READ_MENTIONS);
        ctorTargets.put(0x9ec44f93, ClassNames.TL_MESSAGES_READ_REACTIONS);
        ctorTargets.put(0x1720b4d8, ClassNames.TL_MESSAGES_READ_POLL_VOTES);
        ctorTargets.put(0xba4a3b5b, ClassNames.TL_MESSAGES_READ_SAVED_HISTORY);
        ctorTargets.put(0x58943ee2, ClassNames.TL_MESSAGES_SET_TYPING);
        ctorTargets.put(0x791451ed, ClassNames.TL_MESSAGES_SET_ENCRYPTED_TYPING);
        ctorTargets.put(0x16bf744e, ClassNames.TL_SEND_MESSAGE_TYPING_ACTION);
        ctorTargets.put(0xfd5ec8f5, ClassNames.TL_SEND_MESSAGE_CANCEL_ACTION);
        ctorTargets.put(0xd52f73f7, ClassNames.TL_SEND_MESSAGE_RECORD_AUDIO_ACTION);
        ctorTargets.put(0xa187d66f, ClassNames.TL_SEND_MESSAGE_RECORD_VIDEO_ACTION);
        ctorTargets.put(0x88f27fbc, ClassNames.TL_SEND_MESSAGE_RECORD_ROUND_ACTION);
        ctorTargets.put(0xf141b5e1, ClassNames.TL_INPUT_ENCRYPTED_CHAT);
        ctorTargets.put(0x44fa7a15, ClassNames.TL_MESSAGES_SEND_ENCRYPTED);
        ctorTargets.put(0x5559481d, ClassNames.TL_MESSAGES_SEND_ENCRYPTED_FILE);
        ctorTargets.put(0xedb93949, ClassNames.TL_USER_STATUS_ONLINE);
        ctorTargets.put(0x008c703f, ClassNames.TL_USER_STATUS_OFFLINE);
        ctorTargets.put(0x61f0d4c7, "_TL_encryptedChat");
        ctorTargets.put(0xa556dac8, ClassNames.TL_STORIES_READ_STORIES);
        ctorTargets.put(0xb2028afb, ClassNames.TL_STORIES_INCREMENT_STORY_VIEWS);
        ctorTargets.put(0x8f9e6898, ClassNames.TL_STORIES_SEND_STORY);
        ctorTargets.put(0x3d6ce850, ClassNames.TL_MESSAGES_GET_SPONSORED_MESSAGES);
        ctorTargets.put(0xb6c8c393, ClassNames.TL_CONTACTS_GET_SPONSORED_PEERS);
        ctorTargets.put(0xea32b4b1, ClassNames.TL_CONTACTS_SPONSORED_PEERS_EMPTY);
        ctorTargets.put(0x1839490f, ClassNames.TL_MESSAGES_SPONSORED_MESSAGES_EMPTY);
        ctorTargets.put(0xb3134d9d, ClassNames.TL_CONTACTS_FOUND);
        ctorTargets.put(0x1d73e7ea, ClassNames.TL_MESSAGES_MESSAGES_CONCRETE);
        ctorTargets.put(0x29ee847a, ClassNames.TL_MESSAGES_SEARCH);
        ctorTargets.put(0x57e2f66c, ClassNames.TL_INPUT_MESSAGES_FILTER_EMPTY);
        ctorTargets.put(0x56e9f0e4, ClassNames.TL_INPUT_MESSAGES_FILTER_PHOTO_VIDEO);
        ctorTargets.put(0x9eddf188, ClassNames.TL_INPUT_MESSAGES_FILTER_DOCUMENT);
        ctorTargets.put(0x7ef0dd87, ClassNames.TL_INPUT_MESSAGES_FILTER_URL);
        ctorTargets.put(0x3751b49e, ClassNames.TL_INPUT_MESSAGES_FILTER_MUSIC);
        ctorTargets.put(0x7a7c17a4, ClassNames.TL_INPUT_MESSAGES_FILTER_ROUND_VOICE);
        ctorTargets.put(0xffc86587, ClassNames.TL_INPUT_MESSAGES_FILTER_GIF);
        ctorTargets.put(0xb106e66c, ClassNames.TL_MESSAGES_EDIT_MESSAGE);
        ctorTargets.put(0x56a3cbbd, ClassNames.TL_MESSAGES_EDIT_MESSAGE);
        ctorTargets.put(0x6f02f748, ClassNames.TL_HELP_SAVE_APP_LOG);
        ctorTargets.put(0x522d5a7d, ClassNames.TL_HELP_GET_APP_UPDATE);
        ctorTargets.put(0x277add7e, ClassNames.TL_PHONE_SAVE_CALL_DEBUG);
        ctorTargets.put(0x41248786, ClassNames.TL_PHONE_SAVE_CALL_LOG);
        ctorTargets.put(0xa1405817, ClassNames.TL_MESSAGES_SEND_SCREENSHOT_NOTIFICATION);
        ctorTargets.put(0x8ac1f475, ClassNames.TL_DECRYPTED_MESSAGE_ACTION_SCREENSHOT_MESSAGES);
        ctorTargets.put(0xad0fa15c, ClassNames.TL_MESSAGES_SAVE_DRAFT);
        ctorTargets.put(0x570d6f6f, ClassNames.TL_ACCOUNT_GET_WEB_PAGE_PREVIEW);
        ctorTargets.put(0x05f58d0f, ClassNames.TL_CONTACTS_SEARCH);
        ctorTargets.put(0x2c800be5, ClassNames.TL_CONTACTS_IMPORT_CONTACTS);
        ctorTargets.put(0x2e2e8734, "org.telegram.tgnet.TLRPC$TL_contacts_block");
        ctorTargets.put(0x68cc1411, "org.telegram.tgnet.TLRPC$TL_contacts_block");
        ctorTargets.put(0x74cf44fe, "org.telegram.tgnet.TLRPC$TL_contacts_block");
        ctorTargets.put(0x6126a43c, ClassNames.TL_MESSAGES_SEARCH_GLOBAL);
        ctorTargets.put(0xf2c4f24d, ClassNames.TL_CHANNELS_SEARCH_POSTS);
        ctorTargets.put(0xa677244f, ClassNames.TL_AUTH_SEND_CODE);
        ctorTargets.put(0xb7e085fe, ClassNames.TL_AUTH_EXPORT_LOGIN_TOKEN);
        ctorTargets.put(0x95ac5ce4, ClassNames.TL_AUTH_IMPORT_LOGIN_TOKEN);
        ctorTargets.put(0x629f1980, ClassNames.TL_AUTH_LOGIN_TOKEN);
        ctorTargets.put(0x068e9916, ClassNames.TL_AUTH_LOGIN_TOKEN_MIGRATE_TO);
        ctorTargets.put(0x390d5c5e, ClassNames.TL_AUTH_LOGIN_TOKEN_SUCCESS);
        ctorTargets.put(0x2ea2c0d4, ClassNames.TL_AUTH_AUTHORIZATION);
        ctorTargets.put(0xf8827ebf, ClassNames.TL_AUTH_SENT_CODE_PAYMENT_REQUIRED);
        ctorTargets.put(0x548a30f5, ClassNames.TL_ACCOUNT_GET_PASSWORD);
        ctorTargets.put(0x564fe691, ClassNames.TL_UPDATE_LOGIN_TOKEN);
        ctorTargets.put(0x894cc99c, ClassNames.TL_MESSAGES_REQUEST_URL_AUTH);
        ctorTargets.put(0x18dd4e92, ClassNames.TL_MESSAGES_ACCEPT_URL_AUTH);
        ctorTargets.put(0x3dbc0415, ClassNames.TL_MESSAGES_ACCEPT_ENCRYPTION);
        ctorTargets.put(0x48f1d94c, ClassNames.TL_ENCRYPTED_CHAT_REQUESTED);
        ctorTargets.put(0xc0977421, ClassNames.TL_HELP_GET_PROMO_DATA);
        ctorTargets.put(0x98f6ac75, ClassNames.TL_HELP_PROMO_DATA_EMPTY);
        ctorTargets.put(0x25a71742, ClassNames.TL_CHANNELS_GET_CHANNEL_RECOMMENDATIONS);
        ctorTargets.put(0xa1b70815, ClassNames.TL_BOTS_GET_BOT_RECOMMENDATIONS);
        ctorTargets.put(0xc2510192, ClassNames.TL_BOTS_GET_POPULAR_APP_BOTS);
        ctorTargets.put(0x64ff9fd5, ClassNames.TL_MESSAGES_CHATS);
        ctorTargets.put(0x1991b13b, ClassNames.TL_BOTS_POPULAR_APP_BOTS);
        ctorTargets.put(0x13704a7c, ClassNames.TL_MESSAGES_FORWARD_MESSAGES);
        ctorTargets.put(0xc0cf7646, ClassNames.TL_MESSAGES_SEND_INLINE_BOT_RESULT);
        ctorTargets.put(0xe58e95d2, ClassNames.TL_MESSAGES_DELETE_MESSAGES);
        ctorTargets.put(0x84c1fd4e, ClassNames.TL_CHANNELS_DELETE_MESSAGES);
        ctorTargets.put(0x367544db, ClassNames.TL_CHANNELS_DELETE_PARTICIPANT_HISTORY);
        ctorTargets.put(0x5fb224d5, ClassNames.TL_CHAT_ADMIN_RIGHTS);
        ctorTargets.put(0xe40370a3, ClassNames.TL_UPDATE_EDIT_MESSAGE);
        ctorTargets.put(0x1b3f4df7, ClassNames.TL_UPDATE_EDIT_CHANNEL_MESSAGE);
        ctorTargets.put(0x4e90bfd6, ClassNames.TL_UPDATE_MESSAGE_ID);
        ctorTargets.put(0x1f2b0afd, ClassNames.TL_UPDATE_NEW_MESSAGE);
        ctorTargets.put(0x62ba04d9, ClassNames.TL_UPDATE_NEW_CHANNEL_MESSAGE);
        ctorTargets.put(0x39a51dfb, ClassNames.TL_UPDATE_NEW_SCHEDULED_MESSAGE);
        ctorTargets.put(0xe5bdf8de, ClassNames.TL_UPDATE_USER_STATUS);
        ctorTargets.put(0x2a17bf5c, ClassNames.TL_UPDATE_USER_TYPING);
        ctorTargets.put(0x83487af0, ClassNames.TL_UPDATE_CHAT_USER_TYPING);
        ctorTargets.put(0x8c88c923, ClassNames.TL_UPDATE_CHANNEL_USER_TYPING);
        ctorTargets.put(0xfef48f62, ClassNames.TL_MESSAGES_SEND_MESSAGE);
        ctorTargets.put(0x0330e77f, ClassNames.TL_MESSAGES_SEND_MEDIA);
        ctorTargets.put(0x57af76ca, ClassNames.TL_MESSAGES_SEND_MEDIA);
        ctorTargets.put(0xd30d78d4, ClassNames.TL_MESSAGES_SEND_REACTION);
        ctorTargets.put(0x58bbcb50, ClassNames.TL_MESSAGES_SEND_PAID_REACTION);
        ctorTargets.put(0x1bf89d74, ClassNames.TL_MESSAGES_SEND_MULTI_MEDIA);
        ctorTargets.put(0x725afbbc, ClassNames.TL_CONTACTS_RESOLVE_USERNAME);
        ctorTargets.put(0x7f077ad9, ClassNames.TL_CONTACTS_RESOLVED_PEER);
        ctorTargets.put(0x4423e6c5, ClassNames.TL_MESSAGES_GET_HISTORY);
        ctorTargets.put(0x22ddd30c, ClassNames.TL_MESSAGES_GET_REPLIES);
        ctorTargets.put(0x416cb50c, ClassNames.TL_CHANNELS_JOIN_CHANNEL);
        ctorTargets.put(0x7f6a1e22, ClassNames.TL_CHANNELS_JOIN_CHANNEL);
        ctorTargets.put(0xf35aec28, ClassNames.TL_INPUT_CHANNEL);
        ctorTargets.put(0xa5eec345, ClassNames.TL_MESSAGES_TRANSLATE_TEXT);
        ctorTargets.put(0xf635d2ef, ClassNames.TL_MESSAGES_TRANSLATE_TEXT);
        ctorTargets.put(0x33db32f8, ClassNames.TL_MESSAGES_TRANSLATE_RESULT);
        ctorTargets.put(0x1a542004, ClassNames.TL_MESSAGES_TRANSLATE_RICH_MESSAGE);
        ctorTargets.put(0x0fa72139, ClassNames.TL_MESSAGES_TRANSLATE_RICH_MESSAGE);
        ctorTargets.put(0xabbbd346, ClassNames.TL_MESSAGES_SUMMARIZE_TEXT);
        ctorTargets.put(0xdaecc589, ClassNames.TL_MESSAGES_COMPOSE_MESSAGE_WITH_AI);
        ctorTargets.put(0x90d7adfa, ClassNames.TL_COMPOSED_MESSAGE_WITH_AI);
        ctorTargets.put(0x269e9a49, ClassNames.TL_MESSAGES_TRANSCRIBE_AUDIO);
        ctorTargets.put(0x4203998f, ClassNames.TL_MESSAGES_TRANSLATED_RICH_MESSAGE);
        ctorTargets.put(0x751f3146, ClassNames.TL_TEXT_WITH_ENTITIES);
        ctorTargets.put(0xc4b9f9bb, ClassNames.TL_ERROR);
        ctorTargets.put(0xa731e257, ClassNames.TL_MESSAGES_TOGGLE_DIALOG_PIN);
        ctorTargets.put(0x3b1adf37, ClassNames.TL_MESSAGES_REORDER_PINNED_DIALOGS);
        ctorTargets.put(0xa0f4cb4f, ClassNames.TL_MESSAGES_GET_DIALOGS);
        ctorTargets.put(0xd6b94df2, ClassNames.TL_MESSAGES_GET_PINNED_DIALOGS);
        ctorTargets.put(0xe470bcfd, ClassNames.TL_MESSAGES_GET_PEER_DIALOGS);
        ctorTargets.put(0x3371c354, ClassNames.TL_MESSAGES_PEER_DIALOGS);
        ctorTargets.put(0xa749f3e5, ClassNames.TL_MESSAGES_PEER_DIALOGS);
        ctorTargets.put(0x03173d78, ClassNames.TL_UPDATES_GET_CHANNEL_DIFFERENCE);
        ctorTargets.put(0xa4bcc6fe, ClassNames.TL_UPDATES_CHANNEL_DIFFERENCE_TOO_LONG);
        ctorTargets.put(0x15b37781, ClassNames.TL_UPDATES_CHANNEL_DIFFERENCE_TOO_LONG);
        ctorTargets.put(0x08736a09, ClassNames.TL_CHANNELS_GET_FULL_CHANNEL);
        ctorTargets.put(0xe5d7d19c, ClassNames.TL_MESSAGES_CHAT_FULL);
        ctorTargets.put(0x9e84bc99, ClassNames.TL_UPDATE_READ_HISTORY_INBOX);
        ctorTargets.put(0x922e6e10, ClassNames.TL_UPDATE_READ_CHANNEL_INBOX);
        ctorTargets.put(0x2f2f21bf, ClassNames.TL_UPDATE_READ_HISTORY_OUTBOX);
        ctorTargets.put(0xb75f99a9, ClassNames.TL_UPDATE_READ_CHANNEL_OUTBOX);
        ctorTargets.put(0x38fe25b7, ClassNames.TL_UPDATE_ENCRYPTED_MESSAGES_READ);
        ctorTargets.put(0x8c4bfe5d, ClassNames.TL_MESSAGES_GET_OUTBOX_READ_DATE);
        ctorTargets.put(0x3bb842ac, ClassNames.TL_OUTBOX_READ_DATE);
        ctorTargets.put(0xb08f922a, ClassNames.TL_MESSAGES_DELETE_HISTORY);
        ctorTargets.put(0xf836aa95, ClassNames.TL_CHANNELS_LEAVE_CHANNEL);
        ctorTargets.put(0x71bd134c, ClassNames.TLRPC_TL_DIALOG_FOLDER);
        ctorTargets.put(0xefd48c89, ClassNames.TL_MESSAGES_GET_DIALOG_FILTERS);
        ctorTargets.put(0xc563c1e4, ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTERS_ORDER);
        ctorTargets.put(0xa5d72105, ClassNames.TL_UPDATE_DIALOG_FILTER_ORDER);
        ctorTargets.put(0x2ad93719, ClassNames.TL_MESSAGES_DIALOG_FILTERS);
        ctorTargets.put(0x363293ae, ClassNames.TL_DIALOG_FILTER_DEFAULT);
        ctorTargets.put(0xfd2dda49, ClassNames.TL_MESSAGES_TOGGLE_DIALOG_FILTER_TAGS);
        ctorTargets.put(0x1ad4a04a, ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTER);
        ctorTargets.put(0xaa472651, ClassNames.TL_DIALOG_FILTER);
        ctorTargets.put(0x96537bd7, ClassNames.TL_DIALOG_FILTER_CHATLIST);
        ctorTargets.put(0x26ffde7d, ClassNames.TL_UPDATE_DIALOG_FILTER);
        ctorTargets.put(0x698a9b1a, ClassNames.TL_MESSAGES_SET_SHARE_THEME);
        ctorTargets.put(0x0388a3b5, ClassNames.TL_PHOTOS_UPLOAD_PROFILE_PHOTO);
        ctorTargets.put(0xbdcdaec0, ClassNames.TL_INPUT_CHAT_UPLOADED_PHOTO);
        ctorTargets.put(0x997275b5, ClassNames.TL_BOOL_TRUE);

        // Personal server-only Premium RPCs (LocalPremiumServerGuard, Full mode)
        ctorTargets.put(0xfbd3de6b, "org.telegram.tgnet.tl.TL_account$updateEmojiStatus");
        ctorTargets.put(0x684d214e, "org.telegram.tgnet.tl.TL_account$updateColor");
        ctorTargets.put(0xd94305e0, "org.telegram.tgnet.tl.TL_account$updatePersonalChannel");
        ctorTargets.put(0x4b00e066, "org.telegram.tgnet.tl.TL_account$updateBusinessWorkHours");
        ctorTargets.put(0x9e6b131a, "org.telegram.tgnet.tl.TL_account$updateBusinessLocation");
        ctorTargets.put(0x66cdafc4, "org.telegram.tgnet.tl.TL_account$updateBusinessGreetingMessage");
        ctorTargets.put(0xa26a7fa5, "org.telegram.tgnet.tl.TL_account$updateBusinessAwayMessage");
        ctorTargets.put(0xa614d034, "org.telegram.tgnet.tl.TL_account$updateBusinessIntro");
        ctorTargets.put(0x646e1097, "org.telegram.tgnet.tl.TL_account$toggleConnectedBotPaused");
        ctorTargets.put(0x66a08c7e, "org.telegram.tgnet.tl.TL_account$updateConnectedBot");
        ctorTargets.put(0xfcaafeb7, ClassNames.TL_INPUT_DIALOG_PEER);
        ctorTargets.put(0x1e91fc99, ClassNames.TL_MESSAGES_GET_SAVED_DIALOGS);
        ctorTargets.put(0xd63d94e0, ClassNames.TL_MESSAGES_GET_PINNED_SAVED_DIALOGS);
        ctorTargets.put(0x8b716587, ClassNames.TL_MESSAGES_REORDER_PINNED_SAVED_DIALOGS);
        ctorTargets.put(0xf83ae221, ClassNames.TL_MESSAGES_SAVED_DIALOGS);
        ctorTargets.put(0x44ba9dd9, ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE);
        ctorTargets.put(0xbd87cb6c, ClassNames.TL_SAVED_DIALOG);
        ctorTargets.put(0xb9ffc55b, ClassNames.TL_MESSAGES_FAVE_STICKER);
        ctorTargets.put(0x04f1aaa9, ClassNames.TL_MESSAGES_GET_FAVED_STICKERS);
        ctorTargets.put(0x2cb51097, ClassNames.TL_MESSAGES_FAVED_STICKERS);
        ctorTargets.put(0x327a30cb, ClassNames.TL_MESSAGES_SAVE_GIF);
        ctorTargets.put(0x1abfb575, ClassNames.TL_INPUT_DOCUMENT);
        ctorTargets.put(0xb2b15770, ClassNames.TLRPC_TL_REPLY_INLINE_MARKUP);
        ctorTargets.put(0x48a30254, "_TL_replyInlineMarkup_legacy");
        ctorTargets.put(0x19420af6, "_TL_keyboardInlineButtonRow");
        ctorTargets.put(0x77608b83, "_TL_keyboardButtonRow_legacy");
        ctorTargets.put(0x35bbdb6b, "_TL_keyboardButtonCallback");
        ctorTargets.put(0x258aff05, "_TL_keyboardButtonUrl");
        ctorTargets.put(0x8c5006f8, ClassNames.TL_MESSAGES_MARK_DIALOG_UNREAD);
        ctorTargets.put(0xc286d98f, ClassNames.TL_MESSAGES_MARK_DIALOG_UNREAD);
        ctorTargets.put(0xd2aaf7ec, ClassNames.TL_MESSAGES_UPDATE_PINNED_MESSAGE);
        ctorTargets.put(0x7fd736b2, ClassNames.TL_STORIES_SEND_REACTION);
        ctorTargets.put(0x42ff96ed, ClassNames.TL_PHONE_REQUEST_CALL);
        ctorTargets.put(0x3bd2b4a0, ClassNames.TL_PHONE_ACCEPT_CALL);
        ctorTargets.put(0x2efe1722, ClassNames.TL_PHONE_CONFIRM_CALL);
        ctorTargets.put(0x0034a818, ClassNames.TL_MESSAGES_CREATE_CHAT);
        ctorTargets.put(0x92ceddd4, ClassNames.TL_MESSAGES_CREATE_CHAT);
        ctorTargets.put(0x91006707, ClassNames.TL_CHANNELS_CREATE_CHANNEL);
        ctorTargets.put(0x3d5fb10f, ClassNames.TL_CHANNELS_CREATE_CHANNEL);
        ctorTargets.put(0xe894ad4d, ClassNames.TL_AUTH_ACCEPT_LOGIN_TOKEN);
        ctorTargets.put(0x3e72ba19, ClassNames.TL_AUTH_LOG_OUT);
        ctorTargets.put(0x32d439a4, ClassNames.TL_MESSAGES_SEND_ENCRYPTED_SERVICE);
        ctorTargets.put(0x6c750de1, ClassNames.TL_MESSAGES_SEND_QUICK_REPLY_MESSAGES);
        ctorTargets.put(0xbd38850a, ClassNames.TL_MESSAGES_SEND_SCHEDULED_MESSAGES);
        ctorTargets.put(0x10ea6184, ClassNames.TL_MESSAGES_SEND_VOTE);
        ctorTargets.put(0x418d4e0b, ClassNames.TL_ACCOUNT_DELETE_ACCOUNT);
        ctorTargets.put(0xdf77f3bc, ClassNames.TL_ACCOUNT_RESET_AUTHORIZATION);
        ctorTargets.put(0x77ced9d0, ClassNames.TL_CHANNELS_GET_PARTICIPANTS);

        // Peer, InputPeer, Dialog, Document, UserFull, Photo, ReplyHeader, InputUser & Entity concrete subtypes
        final String PEER_USER_KEY = "_TL_peerUser";
        final String PEER_CHAT_KEY = "_TL_peerChat";
        final String PEER_CHANNEL_KEY = "_TL_peerChannel";
        final String INPUT_PEER_USER_KEY = "_TL_inputPeerUser";
        final String INPUT_PEER_CHAT_KEY = "_TL_inputPeerChat";
        final String TL_DIALOG_KEY = "_TL_dialog";
        final String TL_MESSAGES_DIALOGS_KEY = "_TL_messages_dialogs";
        final String TL_CHANNEL_FULL_KEY = "_TL_channelFull";
        final String TL_USER_FULL_134_KEY = "_TL_userFull_134";
        final String TL_USER_FULL_132_KEY = "_TL_userFull_132";
        final String TL_PHOTO_KEY = "_TL_photo";
        final String TL_REPLY_HEADER_KEY = "_TL_messageReplyHeader";
        final String TL_INPUT_USER_KEY = "_TL_inputUser";
        final String TL_PEER_SETTINGS_NEW_KEY = "_TL_peerSettings_new";
        final String TL_PEER_SETTINGS_200_KEY = "_TL_peerSettings_200";
        ctorTargets.put(0x2441c84b, TL_PEER_SETTINGS_NEW_KEY);
        ctorTargets.put(0xf47741f7, TL_PEER_SETTINGS_200_KEY);
        ctorTargets.put(0x59511722, PEER_USER_KEY);
        ctorTargets.put(0x36c6019a, PEER_CHAT_KEY);
        ctorTargets.put(0xa2a5371e, PEER_CHANNEL_KEY);
        ctorTargets.put(0xdde8a54c, INPUT_PEER_USER_KEY);
        ctorTargets.put(0x35a95cb9, INPUT_PEER_CHAT_KEY);
        ctorTargets.put(0xfc89f7f3, TL_DIALOG_KEY);
        ctorTargets.put(0x15ba6c40, TL_MESSAGES_DIALOGS_KEY);
        ctorTargets.put(0x2dfdd993, TL_MESSAGES_DIALOGS_KEY);
        ctorTargets.put(0x71e094f3, TL_MESSAGES_DIALOGS_KEY);
        ctorTargets.put(0xd1747044, TL_MESSAGES_DIALOGS_KEY);
        ctorTargets.put(0xc4c4dd40, TL_CHANNEL_FULL_KEY);
        ctorTargets.put(0x8fd4c4d8, ClassNames.TLRPC_TL_DOCUMENT);
        ctorTargets.put(0x12c774ad, TL_USER_FULL_134_KEY);
        ctorTargets.put(0xb90c2afd, TL_USER_FULL_132_KEY);
        ctorTargets.put(0xfb197a65, TL_PHOTO_KEY);
        ctorTargets.put(0x75c78e60, ClassNames.TLRPC_TL_PHOTO_SIZE);
        ctorTargets.put(0xfa3efb95, ClassNames.TLRPC_TL_PHOTO_SIZE_PROGRESSIVE);
        ctorTargets.put(0xb4073647, ClassNames.TLRPC_TL_USERNAME);
        ctorTargets.put(0xddb5ab75, TL_REPLY_HEADER_KEY);
        ctorTargets.put(0xf21158c6, TL_INPUT_USER_KEY);
        ctorTargets.put(0xf7c1b13f, ClassNames.TLRPC_TL_INPUT_USER_SELF);
        ctorTargets.put(0x826f8b60, ClassNames.TLRPC_TL_MESSAGE_ENTITY_ITALIC);
        ctorTargets.put(0xbd610bc9, ClassNames.TLRPC_TL_MESSAGE_ENTITY_BOLD);
        ctorTargets.put(0xf1ccaaac, ClassNames.TLRPC_TL_MESSAGE_ENTITY_BLOCKQUOTE);
        ctorTargets.put(0x76a6d327, ClassNames.TLRPC_TL_MESSAGE_ENTITY_TEXT_URL);
        ctorTargets.put(0x9c4e7e8b, ClassNames.TLRPC_TL_MESSAGE_ENTITY_UNDERLINE);
        ctorTargets.put(0xbf0693d4, ClassNames.TLRPC_TL_MESSAGE_ENTITY_STRIKE);
        ctorTargets.put(0x32ca960f, ClassNames.TLRPC_TL_MESSAGE_ENTITY_SPOILER);
        ctorTargets.put(0x28a20571, ClassNames.TLRPC_TL_MESSAGE_ENTITY_CODE);
        ctorTargets.put(0x73924be0, ClassNames.TLRPC_TL_MESSAGE_ENTITY_PRE);
        ctorTargets.put(0xc8cf05f8, ClassNames.TLRPC_TL_MESSAGE_ENTITY_CUSTOM_EMOJI);
        ctorTargets.put(0x208e68c9, ClassNames.TLRPC_TL_INPUT_MESSAGE_ENTITY_MENTION_NAME);
        ctorTargets.put(0xcab35e18, ClassNames.TLRPC_TL_USER_CONTACT_OLD2);
        ctorTargets.put(0x43c57c48, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO);
        ctorTargets.put(0x34b22519, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO);
        ctorTargets.put(0xccbbce30, ClassNames.TL_HELP_APP_UPDATE);
        ctorTargets.put(0x7da07ec9, "org.telegram.tgnet.TLRPC$TL_inputPeerSelf");
        ctorTargets.put(0xbaf39d8b, ClassNames.TL_IV_RICH_MESSAGE);
        ctorTargets.put(0x9852f9c6, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO);
        ctorTargets.put(0x11b58939, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_ANIMATED);
        ctorTargets.put(0x6319d612, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_STICKER);
        ctorTargets.put(0xfd149899, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_CUSTOM_EMOJI);
        ctorTargets.put(0x15590068, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_FILENAME);

        final String TL_UPDATES_KEY = "_TL_updates";
        final String TL_UPDATES_COMBINED_KEY = "_TL_updatesCombined";
        final String TL_UPDATE_SHORT_KEY = "_TL_updateShort";
        ctorTargets.put(0x74ae4240, TL_UPDATES_KEY);
        ctorTargets.put(0x725b04c3, TL_UPDATES_COMBINED_KEY);
        ctorTargets.put(0x78d4dec1, TL_UPDATE_SHORT_KEY);

        Map<String, String> found = new HashMap<>();
        Map<String, Integer> targetMatchedCtor = new HashMap<>();
        Map<String, List<String>> descToTargets = new HashMap<>();
        scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (!scanner.isSubclassOf(desc, tlObjectDesc)) return false;
            boolean hasNamedSerialize = false;
            for (DexScanner.MethodInfo m : methods) {
                if (m.codeOff != 0 && !m.isStatic && "V".equals(m.returnDesc)
                        && m.paramDescs.length == 1 && "serializeToStream".equals(m.name)) {
                    hasNamedSerialize = true;
                    break;
                }
            }
            for (DexScanner.MethodInfo m : methods) {
                if (m.codeOff == 0 || m.isStatic || !"V".equals(m.returnDesc)
                        || m.paramDescs.length != 1 || m.name.startsWith("<")) {
                    continue;
                }
                if (hasNamedSerialize && !"serializeToStream".equals(m.name)) {
                    continue;
                }
                m.forEachConstInt(val -> {
                    String target = ctorTargets.get(val);
                    if (target != null) {
                        found.putIfAbsent(target, desc);
                        targetMatchedCtor.putIfAbsent(target, val);
                        List<String> list = descToTargets.computeIfAbsent(desc, k -> new ArrayList<>());
                        if (!list.contains(target)) {
                            list.add(target);
                        }
                    }
                });
            }
            return false;
        });

        // Resolve R8 horizontal class merges: attach discriminator when switched, or fail-closed otherwise
        Map<String, TlMergeProbe> probeCache = new HashMap<>();
        for (Map.Entry<String, String> e : found.entrySet()) {
            String key = e.getKey();
            if (key.startsWith("_")) continue;
            String desc = e.getValue();
            Integer matchedCtor = targetMatchedCtor.get(key);

            TlMergeProbe probe = probeCache.get(desc);
            if (probe == null && !probeCache.containsKey(desc)) {
                probe = probeTlMerge(scanner, desc, matchedCtor);
                probeCache.put(desc, probe);
            }

            List<String> targets = descToTargets.get(desc);
            boolean hasMultipleTargets = targets != null && targets.size() > 1;
            boolean isMerged = (probe != null && (probe.switchInfo != null || probe.distinctCtors > 1))
                    || hasMultipleTargets;
            if (isMerged && probe != null && probe.switchInfo == null
                    && !hasMultipleTargets && hasSingleConstGetName(scanner, desc)) {
                isMerged = false;
            }

            if (!isMerged) {
                ctx.addClass(key, desc);
            } else if (probe != null && probe.switchInfo != null && matchedCtor != null) {
                Integer discVal = probe.switchInfo.ctorToDisc.get(matchedCtor);
                if (discVal != null) {
                    ctx.addClass(key, desc);
                    ctx.addTlDiscriminator(key, probe.switchInfo.discriminatorField, discVal);
                }
            }
        }
        resolveTlgenMethodClasses(ctx, scanner, ctorTargets.values());
        resolveTlEnumConstructors(ctx, scanner, ctorTargets);

        // Resolve TLRPC$Updates base class and fields (updates, update)
        String rawUpdatesDesc = DexScanner.javaToDesc(ClassNames.TLRPC_UPDATES);
        String updatesBaseDesc = null;
        if (MappingContext.hasClass(scanner, rawUpdatesDesc)) {
            ctx.addClass(ClassNames.TLRPC_UPDATES, rawUpdatesDesc);
            updatesBaseDesc = rawUpdatesDesc;
        } else {
            String updatesSub = found.get(TL_UPDATES_KEY);
            if (updatesSub == null) updatesSub = found.get(TL_UPDATES_COMBINED_KEY);
            if (updatesSub == null) updatesSub = found.get(TL_UPDATE_SHORT_KEY);
            if (updatesSub != null) {
                updatesBaseDesc = findTlBaseClass(scanner, updatesSub, tlObjectDesc);
                if (updatesBaseDesc != null) {
                    ctx.addClass(ClassNames.TLRPC_UPDATES, updatesBaseDesc);
                }
            }
        }
        if (updatesBaseDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, updatesBaseDesc, "updates")) {
                String tlUpdatesDesc = found.get(TL_UPDATES_KEY);
                if (tlUpdatesDesc == null) tlUpdatesDesc = found.get(TL_UPDATES_COMBINED_KEY);
                List<String> lists = collectDistinctReadFieldsInSerialize(
                        scanner, tlUpdatesDesc, updatesBaseDesc, "Ljava/util/ArrayList;");
                if (!lists.isEmpty()) {
                    ctx.addField("TLRPC$Updates", "updates", lists.get(0));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, updatesBaseDesc, "update")) {
                String tlShortDesc = found.get(TL_UPDATE_SHORT_KEY);
                DexScanner.MethodInfo ser = tlShortDesc != null ? findLargestSerializeMethod(scanner, tlShortDesc) : null;
                if (ser != null) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            tlShortDesc, ser.name, ser.paramDescs, updatesBaseDesc)) {
                        if (rf.typeDesc != null && rf.typeDesc.startsWith("L")
                                && !"Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                            ctx.addField("TLRPC$Updates", "update", rf.name);
                            break;
                        }
                    }
                }
            }
        }

        // Resolve TL_updateMessageID fields (id, random_id)
        String updMsgIdDesc = found.get(ClassNames.TL_UPDATE_MESSAGE_ID);
        if (updMsgIdDesc != null && MappingContext.hasClass(scanner, updMsgIdDesc)) {
            if (!MappingContext.hasFieldNamed(scanner, updMsgIdDesc, "id")) {
                String idFld = scanner.findSingleField(updMsgIdDesc, false, "I");
                if (idFld != null) ctx.addField("TLRPC$TL_updateMessageID", "id", idFld);
            }
            if (!MappingContext.hasFieldNamed(scanner, updMsgIdDesc, "random_id")) {
                String rndFld = scanner.findSingleField(updMsgIdDesc, false, "J");
                if (rndFld != null) ctx.addField("TLRPC$TL_updateMessageID", "random_id", rndFld);
            }
        }

        // Resolve TLRPC$Peer (user_id, chat_id, channel_id) via serializeToStream on TL_peer* subclasses
        String peerDesc = ctx.classMap.containsKey("org.telegram.tgnet.TLRPC$Peer")
                ? DexScanner.javaToDesc(ctx.classMap.get("org.telegram.tgnet.TLRPC$Peer"))
                : (found.get(PEER_USER_KEY) != null ? scanner.getSuperClass(found.get(PEER_USER_KEY)) : null);
        if (peerDesc != null) {
            if (!ctx.classMap.containsKey("org.telegram.tgnet.TLRPC$Peer")) {
                ctx.addClass("org.telegram.tgnet.TLRPC$Peer", peerDesc);
            }
            ctx.addField("TLRPC$Peer", "user_id", MappingContext.findFirstReadLongField(scanner, found.get(PEER_USER_KEY), peerDesc));
            ctx.addField("TLRPC$Peer", "chat_id", MappingContext.findFirstReadLongField(scanner, found.get(PEER_CHAT_KEY), peerDesc));
            ctx.addField("TLRPC$Peer", "channel_id", MappingContext.findFirstReadLongField(scanner, found.get(PEER_CHANNEL_KEY), peerDesc));
        }

        // Resolve TLRPC$InputPeer (user_id, chat_id, channel_id, access_hash) via serializeToStream on TL_inputPeer* subclasses
        String inputPeerChannelDesc = found.get(ClassNames.TL_INPUT_PEER_CHANNEL);
        String inputPeerDesc = inputPeerChannelDesc != null
                ? scanner.getSuperClass(inputPeerChannelDesc)
                : (found.get(INPUT_PEER_USER_KEY) != null ? scanner.getSuperClass(found.get(INPUT_PEER_USER_KEY)) : null);
        if (inputPeerDesc != null) {
            ctx.addClass("org.telegram.tgnet.TLRPC$InputPeer", inputPeerDesc);
            ctx.addField("TLRPC$InputPeer", "user_id", MappingContext.findFirstReadLongField(scanner, found.get(INPUT_PEER_USER_KEY), inputPeerDesc));
            ctx.addField("TLRPC$InputPeer", "chat_id", MappingContext.findFirstReadLongField(scanner, found.get(INPUT_PEER_CHAT_KEY), inputPeerDesc));
            ctx.addField("TLRPC$InputPeer", "channel_id", MappingContext.findFirstReadLongField(scanner, inputPeerChannelDesc, inputPeerDesc));
            String accessHashField = MappingContext.hasFieldNamed(scanner, inputPeerDesc, "access_hash")
                    ? "access_hash"
                    : findNthReadFieldInSerialize(scanner, inputPeerChannelDesc, inputPeerDesc, "J", 1);
            if (accessHashField != null) {
                ctx.addField("TLRPC$InputPeer", "access_hash", accessHashField);
            }
        }

        // Resolve TL_stories_sendStory (flags, peer, period) via serializeToStream wire order
        String sendStoryDesc = ctx.classMap.containsKey(ClassNames.TL_STORIES_SEND_STORY)
                ? found.get(ClassNames.TL_STORIES_SEND_STORY) : null;
        if (sendStoryDesc != null) {
            resolveSendStoryFields(ctx, scanner, sendStoryDesc, inputPeerDesc);
        }

        // Resolve TL_contacts_resolveUsername, TL_contacts_resolvedPeer, TL_messages_getHistory fields
        String resolveUserDesc = ctx.classMap.containsKey(ClassNames.TL_CONTACTS_RESOLVE_USERNAME)
                ? found.get(ClassNames.TL_CONTACTS_RESOLVE_USERNAME) : null;
        if (resolveUserDesc != null) {
            String userField = MappingContext.hasFieldNamed(scanner, resolveUserDesc, "username")
                    ? "username"
                    : findNthReadFieldInSerialize(scanner, resolveUserDesc, resolveUserDesc, "Ljava/lang/String;", 0);
            if (userField != null) {
                ctx.addField("TL_contacts_resolveUsername", "username", userField);
            }
        }
        String resolvedPeerDesc = ctx.classMap.containsKey(ClassNames.TL_CONTACTS_RESOLVED_PEER)
                ? found.get(ClassNames.TL_CONTACTS_RESOLVED_PEER) : null;
        if (resolvedPeerDesc != null) {
            List<String> lists = collectDistinctReadFieldsInSerialize(
                    scanner, resolvedPeerDesc, resolvedPeerDesc, "Ljava/util/ArrayList;");
            String chatsField = MappingContext.hasFieldNamed(scanner, resolvedPeerDesc, "chats")
                    ? "chats"
                    : (!lists.isEmpty() ? lists.get(0) : null);
            if (chatsField != null) {
                ctx.addField("TL_contacts_resolvedPeer", "chats", chatsField);
            }
            String usersField = MappingContext.hasFieldNamed(scanner, resolvedPeerDesc, "users")
                    ? "users"
                    : (lists.size() >= 2 ? lists.get(1) : null);
            if (usersField != null) {
                ctx.addField("TL_contacts_resolvedPeer", "users", usersField);
            }
        }
        String getHistoryDesc = resolveMappedTlDesc(ctx, found, ClassNames.TL_MESSAGES_GET_HISTORY);
        if (getHistoryDesc != null) {
            if (inputPeerDesc != null) {
                String peerField = MappingContext.hasFieldNamed(scanner, getHistoryDesc, "peer")
                        ? "peer"
                        : scanner.findSingleField(getHistoryDesc, false, inputPeerDesc);
                if (peerField != null) {
                    ctx.addField("TL_messages_getHistory", "peer", peerField);
                }
            }
            List<String> histInts = collectDistinctReadFieldsInSerialize(scanner, getHistoryDesc, getHistoryDesc, "I");
            String[] histNames = {"offset_id", "offset_date", "add_offset", "limit"};
            for (int i = 0; i < histNames.length; i++) {
                String fld = MappingContext.hasFieldNamed(scanner, getHistoryDesc, histNames[i])
                        ? histNames[i]
                        : (histInts.size() > i ? histInts.get(i) : null);
                if (fld != null) {
                    ctx.addField("TL_messages_getHistory", histNames[i], fld);
                }
            }
        }
        String getRepliesDesc = resolveMappedTlDesc(ctx, found, ClassNames.TL_MESSAGES_GET_REPLIES);
        if (getRepliesDesc != null) {
            if (inputPeerDesc != null) {
                String peerField = MappingContext.hasFieldNamed(scanner, getRepliesDesc, "peer")
                        ? "peer"
                        : scanner.findSingleField(getRepliesDesc, false, inputPeerDesc);
                if (peerField != null) {
                    ctx.addField("TL_messages_getReplies", "peer", peerField);
                }
            }
            List<String> replyInts = collectDistinctReadFieldsInSerialize(scanner, getRepliesDesc, getRepliesDesc, "I");
            String[] replyNames = {"msg_id", "offset_id", "offset_date", "add_offset", "limit"};
            for (int i = 0; i < replyNames.length; i++) {
                String fld = MappingContext.hasFieldNamed(scanner, getRepliesDesc, replyNames[i])
                        ? replyNames[i]
                        : (replyInts.size() > i ? replyInts.get(i) : null);
                if (fld != null) {
                    ctx.addField("TL_messages_getReplies", replyNames[i], fld);
                }
            }
        }
        String inputChannelDesc = ctx.classMap.containsKey(ClassNames.TL_INPUT_CHANNEL)
                ? found.get(ClassNames.TL_INPUT_CHANNEL) : null;
        String inputChannelBaseDesc = findTlBaseClass(scanner, inputChannelDesc, tlObjectDesc);
        if (inputChannelDesc != null && inputChannelBaseDesc != null) {
            ctx.addClass("org.telegram.tgnet.TLRPC$InputChannel", inputChannelBaseDesc);
            String cidField = MappingContext.hasFieldNamed(scanner, inputChannelBaseDesc, "channel_id")
                    ? "channel_id"
                    : findNthReadFieldInSerialize(scanner, inputChannelDesc, inputChannelBaseDesc, "J", 0);
            if (cidField != null) {
                ctx.addField("TLRPC$InputChannel", "channel_id", cidField);
            }
            String ahField = MappingContext.hasFieldNamed(scanner, inputChannelBaseDesc, "access_hash")
                    ? "access_hash"
                    : findNthReadFieldInSerialize(scanner, inputChannelDesc, inputChannelBaseDesc, "J", 1);
            if (ahField != null) {
                ctx.addField("TLRPC$InputChannel", "access_hash", ahField);
            }
        }
        String joinChannelDesc = ctx.classMap.containsKey(ClassNames.TL_CHANNELS_JOIN_CHANNEL)
                ? found.get(ClassNames.TL_CHANNELS_JOIN_CHANNEL) : null;
        if (joinChannelDesc != null && inputChannelBaseDesc != null) {
            String chField = MappingContext.hasFieldNamed(scanner, joinChannelDesc, "channel")
                    ? "channel"
                    : scanner.findSingleField(joinChannelDesc, false, inputChannelBaseDesc);
            if (chField != null) {
                ctx.addField("TL_channels_joinChannel", "channel", chField);
            }
        }

        String delMsgDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATE_DELETE_MESSAGES)
                ? found.get(ClassNames.TL_UPDATE_DELETE_MESSAGES) : null;
        if (delMsgDesc != null) {
            ctx.addField("TL_update$TL_updateDeleteMessages", "messages",
                    scanner.findSingleField(delMsgDesc, false, "Ljava/util/ArrayList;"));
        }
        String delChDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATE_DELETE_CHANNEL_MESSAGES)
                ? found.get(ClassNames.TL_UPDATE_DELETE_CHANNEL_MESSAGES) : null;
        if (delChDesc != null) {
            ctx.addField("TL_update$TL_updateDeleteChannelMessages", "channel_id",
                    scanner.findSingleField(delChDesc, false, "J"));
            ctx.addField("TL_update$TL_updateDeleteChannelMessages", "messages",
                    scanner.findSingleField(delChDesc, false, "Ljava/util/ArrayList;"));
        }
        String rmcDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_READ_MESSAGE_CONTENTS)
                ? found.get(ClassNames.TL_MESSAGES_READ_MESSAGE_CONTENTS) : null;
        if (rmcDesc != null) {
            String rmcId = MappingContext.hasFieldNamed(scanner, rmcDesc, "id")
                    ? "id"
                    : scanner.findSingleField(rmcDesc, false, "Ljava/util/ArrayList;");
            if (rmcId != null) {
                ctx.addField("TLRPC$TL_messages_readMessageContents", "id", rmcId);
            }
        }
        String statusDesc = ctx.classMap.containsKey(ClassNames.TL_ACCOUNT_UPDATE_STATUS)
                ? found.get(ClassNames.TL_ACCOUNT_UPDATE_STATUS) : null;
        if (statusDesc != null) {
            ctx.addField("TL_account$updateStatus", "offline",
                    scanner.findSingleField(statusDesc, false, "Z"));
        }
        String readHistDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_READ_HISTORY)
                ? found.get(ClassNames.TL_MESSAGES_READ_HISTORY) : null;
        if (readHistDesc != null) {
            ctx.addField("TLRPC$TL_messages_readHistory", "max_id",
                    scanner.findSingleField(readHistDesc, false, "I"));
            for (DexScanner.FieldInfo f : scanner.getFields(readHistDesc)) {
                if (!f.isStatic && f.typeDesc.startsWith("L")
                        && !f.typeDesc.startsWith("Ljava/") && !f.typeDesc.startsWith("Landroid/")) {
                    ctx.addField("TLRPC$TL_messages_readHistory", "peer", f.name);
                    if (!ctx.classMap.containsKey("org.telegram.tgnet.TLRPC$InputPeer")) {
                        ctx.addClass("org.telegram.tgnet.TLRPC$InputPeer", f.typeDesc);
                    }
                    break;
                }
            }
        }
        String chReadHistDesc = ctx.classMap.containsKey(ClassNames.TL_CHANNELS_READ_HISTORY)
                ? found.get(ClassNames.TL_CHANNELS_READ_HISTORY) : null;
        if (chReadHistDesc != null) {
            ctx.addField("TLRPC$TL_channels_readHistory", "max_id",
                    scanner.findSingleField(chReadHistDesc, false, "I"));
            for (DexScanner.FieldInfo f : scanner.getFields(chReadHistDesc)) {
                if (!f.isStatic && f.typeDesc.startsWith("L")
                        && !f.typeDesc.startsWith("Ljava/") && !f.typeDesc.startsWith("Landroid/")) {
                    ctx.addField("TLRPC$TL_channels_readHistory", "channel", f.name);
                    break;
                }
            }
        }
        if (ctx.classMap.containsKey(ClassNames.TL_MESSAGES_READ_DISCUSSION)) {
            String readDiscDesc = found.get(ClassNames.TL_MESSAGES_READ_DISCUSSION);
            resolveReadPeerField(ctx, scanner, readDiscDesc, "TLRPC$TL_messages_readDiscussion");
            resolveReadDiscussionIntFields(ctx, scanner, readDiscDesc, 0xf731a9f4);
        }
        if (ctx.classMap.containsKey(ClassNames.TL_MESSAGES_READ_MENTIONS)) {
            resolveReadPeerField(ctx, scanner, found.get(ClassNames.TL_MESSAGES_READ_MENTIONS), "TLRPC$TL_messages_readMentions");
        }
        if (ctx.classMap.containsKey(ClassNames.TL_MESSAGES_READ_REACTIONS)) {
            resolveReadPeerField(ctx, scanner, found.get(ClassNames.TL_MESSAGES_READ_REACTIONS), "TLRPC$TL_messages_readReactions");
        }
        if (ctx.classMap.containsKey(ClassNames.TL_MESSAGES_READ_POLL_VOTES)) {
            resolveReadPeerField(ctx, scanner, found.get(ClassNames.TL_MESSAGES_READ_POLL_VOTES), "TLRPC$TL_messages_readPollVotes");
        }
        if (ctx.classMap.containsKey(ClassNames.TL_MESSAGES_READ_SAVED_HISTORY)) {
            resolveReadSavedHistoryPeers(ctx, scanner, found.get(ClassNames.TL_MESSAGES_READ_SAVED_HISTORY), 0xba4a3b5b);
        }

        // Ghost Mode: setTyping, encrypted typing/read/send, channel readMessageContents, stories, UserStatus
        String setTypingDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_SET_TYPING)
                ? found.get(ClassNames.TL_MESSAGES_SET_TYPING) : null;
        if (setTypingDesc != null) {
            resolveReadPeerField(ctx, scanner, setTypingDesc, "TLRPC$TL_messages_setTyping");
            if (!MappingContext.hasFieldNamed(scanner, setTypingDesc, "action")) {
                String resolvedIp = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
                for (DexScanner.FieldInfo f : scanner.getFields(setTypingDesc)) {
                    if (!f.isStatic && f.typeDesc.startsWith("L")
                            && !resolvedIp.equals(f.typeDesc)
                            && !f.typeDesc.startsWith("Ljava/lang/String;")) {
                        ctx.addField("TLRPC$TL_messages_setTyping", "action", f.name);
                        break;
                    }
                }
            }
        }
        String inputEncChatDesc = ctx.classMap.containsKey(ClassNames.TL_INPUT_ENCRYPTED_CHAT)
                ? found.get(ClassNames.TL_INPUT_ENCRYPTED_CHAT) : null;
        if (inputEncChatDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, inputEncChatDesc, "chat_id")) {
                ctx.addField("TLRPC$TL_inputEncryptedChat", "chat_id",
                        scanner.findSingleField(inputEncChatDesc, false, "I"));
            }
            if (!MappingContext.hasFieldNamed(scanner, inputEncChatDesc, "access_hash")) {
                ctx.addField("TLRPC$TL_inputEncryptedChat", "access_hash",
                        scanner.findSingleField(inputEncChatDesc, false, "J"));
            }
        }
        String tlEncChatSubDesc = found.get("_TL_encryptedChat");
        if (tlEncChatSubDesc != null) {
            String encBaseDesc = findTlBaseClass(scanner, tlEncChatSubDesc, tlObjectDesc);
            if (encBaseDesc != null) {
                ctx.addClass(ClassNames.TLRPC_ENCRYPTED_CHAT, encBaseDesc);
                if (!MappingContext.hasFieldNamed(scanner, encBaseDesc, "id")) {
                    String idFld = findNthReadFieldInSerialize(scanner, tlEncChatSubDesc, encBaseDesc, "I", 0);
                    if (idFld != null) ctx.addField("TLRPC$EncryptedChat", "id", idFld);
                }
                if (!MappingContext.hasFieldNamed(scanner, encBaseDesc, "access_hash")) {
                    String ahFld = findNthReadFieldInSerialize(scanner, tlEncChatSubDesc, encBaseDesc, "J", 0);
                    if (ahFld != null) ctx.addField("TLRPC$EncryptedChat", "access_hash", ahFld);
                }
            }
        }
        resolveSingleNonPrimitivePeerField(ctx, scanner,
                ctx.classMap.containsKey(ClassNames.TL_MESSAGES_SET_ENCRYPTED_TYPING) ? found.get(ClassNames.TL_MESSAGES_SET_ENCRYPTED_TYPING) : null,
                "TLRPC$TL_messages_setEncryptedTyping", inputEncChatDesc, tlObjectDesc);
        String readEncHistDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_READ_ENCRYPTED_HISTORY)
                ? found.get(ClassNames.TL_MESSAGES_READ_ENCRYPTED_HISTORY) : null;
        if (readEncHistDesc != null) {
            resolveSingleNonPrimitivePeerField(ctx, scanner, readEncHistDesc,
                    "TLRPC$TL_messages_readEncryptedHistory", inputEncChatDesc, tlObjectDesc);
            if (!MappingContext.hasFieldNamed(scanner, readEncHistDesc, "max_date")) {
                ctx.addField("TLRPC$TL_messages_readEncryptedHistory", "max_date",
                        scanner.findSingleField(readEncHistDesc, false, "I"));
            }
        }
        resolveSingleNonPrimitivePeerField(ctx, scanner,
                ctx.classMap.containsKey(ClassNames.TL_MESSAGES_SEND_ENCRYPTED) ? found.get(ClassNames.TL_MESSAGES_SEND_ENCRYPTED) : null,
                "TLRPC$TL_messages_sendEncrypted", inputEncChatDesc, tlObjectDesc);
        resolveSingleNonPrimitivePeerField(ctx, scanner,
                ctx.classMap.containsKey(ClassNames.TL_MESSAGES_SEND_ENCRYPTED_FILE) ? found.get(ClassNames.TL_MESSAGES_SEND_ENCRYPTED_FILE) : null,
                "TLRPC$TL_messages_sendEncryptedFile", inputEncChatDesc, tlObjectDesc);

        String chRmcDesc = ctx.classMap.containsKey(ClassNames.TL_CHANNELS_READ_MESSAGE_CONTENTS)
                ? found.get(ClassNames.TL_CHANNELS_READ_MESSAGE_CONTENTS) : null;
        if (chRmcDesc != null && inputChannelBaseDesc != null && !MappingContext.hasFieldNamed(scanner, chRmcDesc, "channel")) {
            ctx.addField("TLRPC$TL_channels_readMessageContents", "channel",
                    scanner.findSingleField(chRmcDesc, false, inputChannelBaseDesc));
        }
        if (chRmcDesc != null && !MappingContext.hasFieldNamed(scanner, chRmcDesc, "id")) {
            String chRmcId = resolveFirstSerializeFieldByType(
                    scanner, chRmcDesc, targetMatchedCtor.get(ClassNames.TL_CHANNELS_READ_MESSAGE_CONTENTS),
                    ctx.tlDiscriminatorMap.containsKey(ClassNames.TL_CHANNELS_READ_MESSAGE_CONTENTS),
                    "Ljava/util/ArrayList;");
            if (chRmcId != null) {
                ctx.addField("TLRPC$TL_channels_readMessageContents", "id", chRmcId);
            }
        }
        if (ctx.classMap.containsKey(ClassNames.TL_STORIES_READ_STORIES)) {
            resolveReadPeerField(ctx, scanner, found.get(ClassNames.TL_STORIES_READ_STORIES), "TL_stories$TL_stories_readStories");
        }
        if (ctx.classMap.containsKey(ClassNames.TL_STORIES_INCREMENT_STORY_VIEWS)) {
            resolveReadPeerField(ctx, scanner, found.get(ClassNames.TL_STORIES_INCREMENT_STORY_VIEWS), "TL_stories$TL_stories_incrementStoryViews");
        }
        String userStatusBase = null;
        String statusOnlineDesc = ctx.classMap.containsKey(ClassNames.TL_USER_STATUS_ONLINE)
                ? found.get(ClassNames.TL_USER_STATUS_ONLINE) : null;
        if (statusOnlineDesc != null) {
            userStatusBase = findTlBaseClass(scanner, statusOnlineDesc, tlObjectDesc);
            if (userStatusBase != null) {
                ctx.addClass(ClassNames.TLRPC_USER_STATUS, userStatusBase);
                if (!MappingContext.hasFieldNamed(scanner, userStatusBase, "expires")) {
                    String expFld = findNthReadFieldInSerialize(scanner, statusOnlineDesc, userStatusBase, "I", 0);
                    if (expFld != null) {
                        ctx.addField("TLRPC$UserStatus", "expires", expFld);
                    }
                }
            }
        }
        String updStatusDesc = found.get(ClassNames.TL_UPDATE_USER_STATUS);
        if (updStatusDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, updStatusDesc, "user_id")) {
                String uidFld = scanner.findSingleField(updStatusDesc, false, "J");
                if (uidFld != null) ctx.addField("TL_updateUserStatus", "user_id", uidFld);
            }
            if (userStatusBase != null && !MappingContext.hasFieldNamed(scanner, updStatusDesc, "status")) {
                String stFld = scanner.findSingleField(updStatusDesc, false, userStatusBase);
                if (stFld != null) ctx.addField("TL_updateUserStatus", "status", stFld);
            }
        }
        String updTypingDesc = found.get(ClassNames.TL_UPDATE_USER_TYPING);
        if (updTypingDesc != null && !MappingContext.hasFieldNamed(scanner, updTypingDesc, "user_id")) {
            String uidFld = scanner.findSingleField(updTypingDesc, false, "J");
            if (uidFld != null) ctx.addField("TL_updateUserTyping", "user_id", uidFld);
        }
        if (peerDesc != null) {
            String updChatTypDesc = found.get(ClassNames.TL_UPDATE_CHAT_USER_TYPING);
            if (updChatTypDesc != null && !MappingContext.hasFieldNamed(scanner, updChatTypDesc, "from_id")) {
                String fromFld = scanner.findSingleField(updChatTypDesc, false, peerDesc);
                if (fromFld != null) ctx.addField("TL_updateChatUserTyping", "from_id", fromFld);
            }
            String updChanTypDesc = found.get(ClassNames.TL_UPDATE_CHANNEL_USER_TYPING);
            if (updChanTypDesc != null && !MappingContext.hasFieldNamed(scanner, updChanTypDesc, "from_id")) {
                String fromFld = scanner.findSingleField(updChanTypDesc, false, peerDesc);
                if (fromFld != null) ctx.addField("TL_updateChannelUserTyping", "from_id", fromFld);
            }
        }
        String affectedDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_AFFECTED)
                ? found.get(ClassNames.TL_MESSAGES_AFFECTED) : null;
        if (affectedDesc != null) {
            List<String> intFields = new ArrayList<>();
            for (DexScanner.FieldInfo f : scanner.getFields(affectedDesc)) {
                if (!f.isStatic && "I".equals(f.typeDesc)) {
                    intFields.add(f.name);
                }
            }
            if (intFields.size() >= 2) {
                ctx.addField("TLRPC$TL_messages_affectedMessages", "pts", intFields.get(0));
                ctx.addField("TLRPC$TL_messages_affectedMessages", "pts_count", intFields.get(1));
            }
        }
        String affectedHistDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_AFFECTED_HISTORY)
                ? found.get(ClassNames.TL_MESSAGES_AFFECTED_HISTORY) : null;
        if (affectedHistDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, affectedHistDesc, "pts")) {
                List<String> intFields = new ArrayList<>();
                for (DexScanner.FieldInfo f : scanner.getFields(affectedHistDesc)) {
                    if (!f.isStatic && "I".equals(f.typeDesc)) {
                        intFields.add(f.name);
                    }
                }
                if (intFields.size() >= 3) {
                    ctx.addField("TLRPC$TL_messages_affectedHistory", "pts", intFields.get(0));
                    ctx.addField("TLRPC$TL_messages_affectedHistory", "pts_count", intFields.get(1));
                    ctx.addField("TLRPC$TL_messages_affectedHistory", "offset", intFields.get(2));
                }
            }
        }

        String tlEditDesc = ctx.classMap.containsKey("org.telegram.tgnet.TLRPC$TL_messages_editMessage")
                ? DexScanner.javaToDesc(ctx.classMap.get("org.telegram.tgnet.TLRPC$TL_messages_editMessage"))
                : "Lorg/telegram/tgnet/TLRPC$TL_messages_editMessage;";
        if (MappingContext.hasClass(scanner, tlEditDesc)) {
            resolveEditMessageFields(ctx, scanner, tlEditDesc, inputPeerDesc);
        }

        String tlForwardDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_FORWARD_MESSAGES)
                ? DexScanner.javaToDesc(ctx.classMap.get(ClassNames.TL_MESSAGES_FORWARD_MESSAGES))
                : DexScanner.javaToDesc(ClassNames.TL_MESSAGES_FORWARD_MESSAGES);
        if (MappingContext.hasClass(scanner, tlForwardDesc)) {
            resolveForwardMessagesFields(ctx, scanner, tlForwardDesc, inputPeerDesc);
        }

        String msgDescResolved = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);

        // Resolve TLRPC$messages_Messages base class + messages field (for R8-tgnet search/history responses)
        String tlMsgsConcreteDesc = found.get(ClassNames.TL_MESSAGES_MESSAGES_CONCRETE);
        if (tlMsgsConcreteDesc != null) {
            String msgsBase = findTlBaseClass(scanner, tlMsgsConcreteDesc, tlObjectDesc);
            if (msgsBase != null) {
                ctx.addClass(ClassNames.TL_MESSAGES_MESSAGES, msgsBase);
                if (!MappingContext.hasFieldNamed(scanner, msgsBase, "messages")) {
                    List<String> lists = collectDistinctReadFieldsInSerialize(
                            scanner, tlMsgsConcreteDesc, msgsBase, "Ljava/util/ArrayList;");
                    if (!lists.isEmpty()) {
                        ctx.addField("TLRPC$messages_Messages", "messages", lists.get(0));
                    }
                }
            }
        }

        // Resolve TLRPC$TL_messages_search fields (for R8-tgnet Shared Media by Sender)
        String tlSearchDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_SEARCH)
                ? found.get(ClassNames.TL_MESSAGES_SEARCH) : null;
        if (tlSearchDesc != null) {
            String resolvedIpDesc = inputPeerDesc != null
                    ? inputPeerDesc
                    : ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
            if (!MappingContext.hasFieldNamed(scanner, tlSearchDesc, "q")) {
                String qFld = scanner.findSingleField(tlSearchDesc, false, "Ljava/lang/String;");
                if (qFld != null) ctx.addField("TLRPC$TL_messages_search", "q", qFld);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlSearchDesc, "saved_reaction")) {
                String srFld = scanner.findSingleField(tlSearchDesc, false, "Ljava/util/ArrayList;");
                if (srFld != null) ctx.addField("TLRPC$TL_messages_search", "saved_reaction", srFld);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlSearchDesc, "filter")) {
                String filterFld = null;
                for (DexScanner.FieldInfo f : scanner.getFields(tlSearchDesc)) {
                    if (f.isStatic || !f.typeDesc.startsWith("L")) continue;
                    if ("Ljava/lang/String;".equals(f.typeDesc)
                            || "Ljava/util/ArrayList;".equals(f.typeDesc)
                            || (resolvedIpDesc != null && resolvedIpDesc.equals(f.typeDesc))) {
                        continue;
                    }
                    if (filterFld != null) {
                        filterFld = null;
                        break;
                    }
                    filterFld = f.name;
                }
                if (filterFld != null) ctx.addField("TLRPC$TL_messages_search", "filter", filterFld);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlSearchDesc, "flags")
                    || !MappingContext.hasFieldNamed(scanner, tlSearchDesc, "limit")
                    || !MappingContext.hasFieldNamed(scanner, tlSearchDesc, "offset_id")
                    || !MappingContext.hasFieldNamed(scanner, tlSearchDesc, "min_date")
                    || !MappingContext.hasFieldNamed(scanner, tlSearchDesc, "max_date")
                    || !MappingContext.hasFieldNamed(scanner, tlSearchDesc, "top_msg_id")) {
                // Wire order in TL_messages_search.serializeToStream:
                // [0]=flags, [1]=top_msg_id, [2]=min_date, [3]=max_date,
                // [4]=offset_id, [5]=add_offset, [6]=limit, [7]=max_id, [8]=min_id
                List<String> ints = collectDistinctReadFieldsInSerialize(scanner, tlSearchDesc, tlSearchDesc, "I");
                if (ints.size() >= 7) {
                    ctx.addField("TLRPC$TL_messages_search", "flags", ints.get(0));
                    ctx.addField("TLRPC$TL_messages_search", "top_msg_id", ints.get(1));
                    ctx.addField("TLRPC$TL_messages_search", "min_date", ints.get(2));
                    ctx.addField("TLRPC$TL_messages_search", "max_date", ints.get(3));
                    ctx.addField("TLRPC$TL_messages_search", "offset_id", ints.get(4));
                    ctx.addField("TLRPC$TL_messages_search", "limit", ints.get(6));
                }
            }
            if (resolvedIpDesc != null
                    && (!MappingContext.hasFieldNamed(scanner, tlSearchDesc, "peer")
                    || !MappingContext.hasFieldNamed(scanner, tlSearchDesc, "from_id"))) {
                // In modern TL_messages_search.serializeToStream, TLObject.setFlag checks
                // from_id (flag 1) and saved_peer_id (flag 4) first, then serializes peer
                // immediately before q (String). Find the InputPeer read immediately before q!
                String peerFld = null;
                String fromIdFld = null;
                String qName = ctx.fieldMap.getOrDefault("TLRPC$TL_messages_search#q", "q");
                DexScanner.MethodInfo serM = findLargestSerializeMethod(scanner, tlSearchDesc);
                if (serM != null) {
                    List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(
                            tlSearchDesc, serM.name, serM.paramDescs, tlSearchDesc);
                    String lastIpBeforeQ = null;
                    String firstIp = null;
                    String firstIpAfterQ = null;
                    boolean seenQ = false;
                    for (DexScanner.FieldInfo rf : reads) {
                        if (qName.equals(rf.name) && "Ljava/lang/String;".equals(rf.typeDesc)) {
                            seenQ = true;
                        } else if (resolvedIpDesc.equals(rf.typeDesc)) {
                            if (firstIp == null) firstIp = rf.name;
                            if (!seenQ) {
                                lastIpBeforeQ = rf.name;
                            } else if (firstIpAfterQ == null) {
                                firstIpAfterQ = rf.name;
                            }
                        }
                    }
                    peerFld = lastIpBeforeQ != null ? lastIpBeforeQ : firstIp;
                    if (firstIpAfterQ != null && !firstIpAfterQ.equals(peerFld)) {
                        fromIdFld = firstIpAfterQ;
                    } else if (firstIp != null && !firstIp.equals(peerFld)) {
                        fromIdFld = firstIp;
                    }
                }
                if (peerFld != null) ctx.addField("TLRPC$TL_messages_search", "peer", peerFld);
                if (fromIdFld != null) ctx.addField("TLRPC$TL_messages_search", "from_id", fromIdFld);
            }
        }

        String editMsgUpdDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATE_EDIT_MESSAGE)
                ? found.get(ClassNames.TL_UPDATE_EDIT_MESSAGE) : null;
        if (editMsgUpdDesc != null) {
            ctx.addField("TL_update$TL_updateEditMessage", "message",
                    scanner.findSingleField(editMsgUpdDesc, false, msgDescResolved));
        }
        String editChUpdDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATE_EDIT_CHANNEL_MESSAGE)
                ? found.get(ClassNames.TL_UPDATE_EDIT_CHANNEL_MESSAGE) : null;
        if (editChUpdDesc != null) {
            ctx.addField("TL_update$TL_updateEditChannelMessage", "message",
                    scanner.findSingleField(editChUpdDesc, false, msgDescResolved));
        }
        String newMsgUpdDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATE_NEW_MESSAGE)
                ? found.get(ClassNames.TL_UPDATE_NEW_MESSAGE) : null;
        if (newMsgUpdDesc != null) {
            ctx.addField("TL_update$TL_updateNewMessage", "message",
                    scanner.findSingleField(newMsgUpdDesc, false, msgDescResolved));
        }
        String newChUpdDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATE_NEW_CHANNEL_MESSAGE)
                ? found.get(ClassNames.TL_UPDATE_NEW_CHANNEL_MESSAGE) : null;
        if (newChUpdDesc != null) {
            ctx.addField("TL_update$TL_updateNewChannelMessage", "message",
                    scanner.findSingleField(newChUpdDesc, false, msgDescResolved));
        }

        String resolvedInputPeerForSend = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
        String[][] sendPeerTargets = {
                {ClassNames.TL_MESSAGES_SEND_MESSAGE, "TLRPC$TL_messages_sendMessage"},
                {ClassNames.TL_MESSAGES_SEND_MEDIA, "TLRPC$TL_messages_sendMedia"},
                {ClassNames.TL_MESSAGES_SEND_REACTION, "TLRPC$TL_messages_sendReaction"},
                {ClassNames.TL_MESSAGES_SEND_PAID_REACTION, "TLRPC$TL_messages_sendPaidReaction"},
                {ClassNames.TL_MESSAGES_SEND_MULTI_MEDIA, "TLRPC$TL_messages_sendMultiMedia"}
        };
        for (String[] pair : sendPeerTargets) {
            if (!ctx.classMap.containsKey(pair[0])) continue;
            String sendDesc = found.get(pair[0]);
            if (sendDesc == null || MappingContext.hasFieldNamed(scanner, sendDesc, "peer")) continue;
            String peerField = resolveFirstSerializeFieldByType(
                    scanner, sendDesc, targetMatchedCtor.get(pair[0]),
                    ctx.tlDiscriminatorMap.containsKey(pair[0]), resolvedInputPeerForSend);
            if (peerField != null) {
                ctx.addField(pair[1], "peer", peerField);
            }
        }
        if (ctx.classMap.containsKey(ClassNames.TL_MESSAGES_SEND_PAID_REACTION)) {
            String paidDesc = found.get(ClassNames.TL_MESSAGES_SEND_PAID_REACTION);
            if (paidDesc != null) {
                if (!MappingContext.hasFieldNamed(scanner, paidDesc, "msg_id")) {
                    String msgIdField = findNthReadFieldInSerialize(scanner, paidDesc, paidDesc, "I", 1);
                    if (msgIdField != null) {
                        ctx.addField("TLRPC$TL_messages_sendPaidReaction", "msg_id", msgIdField);
                    }
                }
                if (!MappingContext.hasFieldNamed(scanner, paidDesc, "count")) {
                    String countField = findNthReadFieldInSerialize(scanner, paidDesc, paidDesc, "I", 2);
                    if (countField != null) {
                        ctx.addField("TLRPC$TL_messages_sendPaidReaction", "count", countField);
                    }
                }
            }
        }
        String[][] folderListTargets = {
                {ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTERS_ORDER, "TLRPC$TL_messages_updateDialogFiltersOrder", "order"},
                {ClassNames.TL_UPDATE_DIALOG_FILTER_ORDER, "TLRPC$TL_updateDialogFilterOrder", "order"},
                {ClassNames.TL_MESSAGES_DIALOG_FILTERS, "TLRPC$TL_messages_dialogFilters", "filters"}
        };
        for (String[] pair : folderListTargets) {
            if (!ctx.classMap.containsKey(pair[0])) continue;
            String folderDesc = found.get(pair[0]);
            if (folderDesc == null || MappingContext.hasFieldNamed(scanner, folderDesc, pair[2])) continue;
            String listField = resolveFirstSerializeFieldByType(
                    scanner, folderDesc, targetMatchedCtor.get(pair[0]),
                    ctx.tlDiscriminatorMap.containsKey(pair[0]), "Ljava/util/ArrayList;");
            if (listField != null) {
                ctx.addField(pair[1], pair[2], listField);
            }
        }
        resolveFolderTagsAndAvatarTlFields(ctx, scanner, tlObjectDesc, found, targetMatchedCtor);
        resolveSavedDialogTlFields(ctx, scanner, tlObjectDesc, peerDesc, inputPeerDesc, found, targetMatchedCtor);
        // Resolve TLRPC$Dialog and TLRPC$Document base classes from concrete TL subtypes
        String dialogSubDesc = found.get(TL_DIALOG_KEY);
        String dialogBase = findTlBaseClass(scanner, dialogSubDesc, tlObjectDesc);
        if (dialogBase != null) {
            ctx.addClass("org.telegram.tgnet.TLRPC$Dialog", dialogBase);
            if (MappingContext.hasFieldNamed(scanner, dialogBase, MappingKeys.FIELD_ID)) {
                ctx.addField(MappingKeys.OWNER_TLRPC_DIALOG, MappingKeys.FIELD_ID, MappingKeys.FIELD_ID);
            } else {
                String dialogIdField = scanner.findSingleField(dialogBase, false, "J");
                if (dialogIdField != null) {
                    ctx.addField(MappingKeys.OWNER_TLRPC_DIALOG, MappingKeys.FIELD_ID, dialogIdField);
                }
            }
            if (peerDesc != null && !MappingContext.hasFieldNamed(scanner, dialogBase, "peer")) {
                String dialogPeer = scanner.findSingleField(dialogBase, false, peerDesc);
                if (dialogPeer != null) {
                    ctx.addField("TLRPC$Dialog", "peer", dialogPeer);
                }
            }
            TgnetFieldResolver.resolveDialogSyncFields(ctx, scanner, dialogSubDesc, dialogBase);
        }
        TgnetFieldResolver.resolveDialogSyncContainersAndUpdates(
                ctx, scanner, tlObjectDesc, found, peerDesc,
                resolvedInputPeerForSend, inputChannelBaseDesc, dialogBase,
                TL_MESSAGES_DIALOGS_KEY, TL_CHANNEL_FULL_KEY);
        String tlDocSubDesc = found.get(ClassNames.TLRPC_TL_DOCUMENT);
        String docBase = findTlBaseClass(scanner, tlDocSubDesc, tlObjectDesc);
        if (docBase != null) {
            ctx.addClass(ClassNames.TLRPC_DOCUMENT, docBase);
        }
        resolveTlBinaryCodecSymbols(ctx, scanner, tlObjectDesc, inputPeerDesc, found);

        String userFullSubDesc = found.get(TL_USER_FULL_134_KEY);
        if (userFullSubDesc == null) userFullSubDesc = found.get(TL_USER_FULL_132_KEY);
        String replyHeaderSubDesc = found.get(TL_REPLY_HEADER_KEY);
        String peerSettingsSubDesc = found.get(TL_PEER_SETTINGS_NEW_KEY);
        if (peerSettingsSubDesc == null) peerSettingsSubDesc = found.get(TL_PEER_SETTINGS_200_KEY);
        TgnetFieldResolver.resolveCopyForwardTlFields(
                ctx, scanner, tlObjectDesc, found,
                userFullSubDesc, found.get(TL_PHOTO_KEY), tlDocSubDesc, docBase,
                replyHeaderSubDesc, found.get(TL_INPUT_USER_KEY), peerSettingsSubDesc);

        TgnetFieldResolver.resolveObfuscatedMediaFields(ctx, scanner, tlObjectDesc);
        resolveSaveGifTlFields(ctx, scanner, tlObjectDesc, found);
        resolveReplyInlineMarkupFields(ctx, scanner, tlObjectDesc, msgDescResolved, found);
        resolveObfuscatedWebPage(ctx, scanner);

        return found.get(ClassNames.TL_MESSAGES_GET_SPONSORED_MESSAGES);
    }

    private static void resolveReplyInlineMarkupFields(
            MappingContext ctx,
            DexScanner scanner,
            String tlObjectDesc,
            String msgDesc,
            Map<String, String> found) {
        String inlineMarkupDesc = resolveMappedTlDesc(ctx, found, ClassNames.TLRPC_TL_REPLY_INLINE_MARKUP);
        if (inlineMarkupDesc == null) {
            String legacyDesc = found.get("_TL_replyInlineMarkup_legacy");
            if (legacyDesc != null) {
                String sup = scanner.getSuperClass(legacyDesc);
                String supSup = sup != null ? scanner.getSuperClass(sup) : null;
                if (sup != null && supSup != null
                        && !supSup.equals(tlObjectDesc)
                        && !"Ljava/lang/Object;".equals(supSup)) {
                    inlineMarkupDesc = sup;
                } else {
                    inlineMarkupDesc = legacyDesc;
                }
                ctx.addClass(ClassNames.TLRPC_TL_REPLY_INLINE_MARKUP, inlineMarkupDesc);
            }
        }
        if (inlineMarkupDesc != null) {
            String replyMarkupBaseDesc = findTlBaseClass(scanner, inlineMarkupDesc, tlObjectDesc);
            if (msgDesc != null) {
                String rmField = null;
                if (MappingContext.hasFieldNamed(scanner, msgDesc, "reply_markup")) {
                    rmField = "reply_markup";
                } else if (replyMarkupBaseDesc != null) {
                    rmField = scanner.findSingleField(msgDesc, false, replyMarkupBaseDesc);
                }
                if (rmField == null) {
                    String directSup = scanner.getSuperClass(inlineMarkupDesc);
                    if (directSup != null && !directSup.equals(replyMarkupBaseDesc)) {
                        rmField = scanner.findSingleField(msgDesc, false, directSup);
                    }
                }
                if (rmField != null) {
                    ctx.addField(MappingKeys.OWNER_TLRPC_MESSAGE, "reply_markup", rmField);
                }
            }

            String rowsField = findNamedOrUniqueFieldInHierarchy(
                    scanner, inlineMarkupDesc, tlObjectDesc, "rows", "Ljava/util/ArrayList;");
            if (rowsField != null) {
                ctx.addField("TLRPC$TL_replyInlineMarkup", "rows", rowsField);
            }
        }

        String rowDesc = found.get("_TL_keyboardInlineButtonRow");
        if (rowDesc == null) {
            rowDesc = found.get("_TL_keyboardButtonRow_legacy");
        }
        if (rowDesc != null) {
            String rowBase = findTlBaseClass(scanner, rowDesc, tlObjectDesc);
            String rowOwner = rowBase != null ? rowBase : rowDesc;
            ctx.addClass(ClassNames.TL_KEYBOARD_INLINE_BUTTON_ROW, rowOwner);
            String buttonsField = findNamedOrUniqueFieldInHierarchy(
                    scanner, rowDesc, tlObjectDesc, "buttons", "Ljava/util/ArrayList;");
            if (buttonsField != null) {
                ctx.addField("TL_keyboard$KeyboardInlineButtonRow", "buttons", buttonsField);
            }
        }

        String btnSubDesc = found.get("_TL_keyboardButtonCallback");
        if (btnSubDesc == null) {
            btnSubDesc = found.get("_TL_keyboardButtonUrl");
        }
        if (btnSubDesc != null) {
            String btnBase = findTlBaseClass(scanner, btnSubDesc, tlObjectDesc);
            if (btnBase == null) {
                btnBase = btnSubDesc;
            }
            ctx.addClass(ClassNames.TL_KEYBOARD_INLINE_BUTTON, btnBase);
            String textField = findNamedOrUniqueFieldInHierarchy(
                    scanner, btnBase, tlObjectDesc, "text", "Ljava/lang/String;");
            if (textField != null) {
                ctx.addField("TL_keyboard$KeyboardInlineButton", "text", textField);
            }
        }
    }

    private static String findNamedOrUniqueFieldInHierarchy(
            DexScanner scanner,
            String startDesc,
            String stopDesc,
            String exactName,
            String typeDesc) {
        String cur = startDesc;
        int hop = 0;
        while (cur != null && !cur.equals(stopDesc) && !"Ljava/lang/Object;".equals(cur) && hop++ < 8) {
            for (DexScanner.FieldInfo f : scanner.getFields(cur)) {
                if (!f.isStatic && exactName.equals(f.name) && typeDesc.equals(f.typeDesc)) {
                    return f.name;
                }
            }
            cur = scanner.getSuperClass(cur);
        }
        cur = startDesc;
        hop = 0;
        String uniqueName = null;
        int count = 0;
        while (cur != null && !cur.equals(stopDesc) && !"Ljava/lang/Object;".equals(cur) && hop++ < 8) {
            for (DexScanner.FieldInfo f : scanner.getFields(cur)) {
                if (!f.isStatic && typeDesc.equals(f.typeDesc)) {
                    uniqueName = f.name;
                    count++;
                }
            }
            cur = scanner.getSuperClass(cur);
        }
        return count == 1 ? uniqueName : null;
    }

    private static void resolveSaveGifTlFields(
            MappingContext ctx,
            DexScanner scanner,
            String tlObjectDesc,
            Map<String, String> found) {
        String saveGifDesc = resolveMappedTlDesc(ctx, found, ClassNames.TL_MESSAGES_SAVE_GIF);
        if (saveGifDesc != null) {
            if (MappingContext.hasFieldNamed(scanner, saveGifDesc, "id")) {
                ctx.addField("TLRPC$TL_messages_saveGif", "id", "id");
            } else {
                String objCandidate = null;
                int objCount = 0;
                for (DexScanner.FieldInfo f : scanner.getFields(saveGifDesc)) {
                    if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")) continue;
                    if ("Ljava/lang/String;".equals(f.typeDesc)) continue;
                    objCandidate = f.name;
                    objCount++;
                }
                if (objCount == 1 && objCandidate != null) {
                    ctx.addField("TLRPC$TL_messages_saveGif", "id", objCandidate);
                }
            }
            if (MappingContext.hasFieldNamed(scanner, saveGifDesc, "unsave")) {
                ctx.addField("TLRPC$TL_messages_saveGif", "unsave", "unsave");
            } else {
                String unsaveFld = scanner.findSingleField(saveGifDesc, false, "Z");
                if (unsaveFld != null) {
                    ctx.addField("TLRPC$TL_messages_saveGif", "unsave", unsaveFld);
                }
            }
        }

        String inputDocDesc = resolveMappedTlDesc(ctx, found, ClassNames.TL_INPUT_DOCUMENT);
        if (inputDocDesc != null) {
            String fieldOwner = findTlBaseClass(scanner, inputDocDesc, tlObjectDesc);
            if (fieldOwner == null) fieldOwner = inputDocDesc;

            List<String> longs = collectDistinctReadFieldsInSerialize(scanner, inputDocDesc, fieldOwner, "J");
            String idFld = MappingContext.hasFieldNamed(scanner, fieldOwner, "id")
                    ? "id" : (!longs.isEmpty() ? longs.get(0) : null);
            String accessHashFld = MappingContext.hasFieldNamed(scanner, fieldOwner, "access_hash")
                    ? "access_hash" : (longs.size() >= 2 ? longs.get(1) : null);
            String fileRefFld = MappingContext.hasFieldNamed(scanner, fieldOwner, "file_reference")
                    ? "file_reference" : scanner.findSingleField(fieldOwner, false, "[B");
            if (fileRefFld == null) {
                List<String> bytes = collectDistinctReadFieldsInSerialize(scanner, inputDocDesc, fieldOwner, "[B");
                if (!bytes.isEmpty()) fileRefFld = bytes.get(0);
            }
            if (idFld != null) ctx.addField("TLRPC$TL_inputDocument", "id", idFld);
            if (accessHashFld != null) ctx.addField("TLRPC$TL_inputDocument", "access_hash", accessHashFld);
            if (fileRefFld != null) ctx.addField("TLRPC$TL_inputDocument", "file_reference", fileRefFld);
        }
    }


    public static void resolveEditMessageFields(
            MappingContext ctx, DexScanner scanner, String tlEditDesc, String inputPeerDesc) {
        String resolvedIpDesc = inputPeerDesc != null
                ? inputPeerDesc
                : ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
        if (!MappingContext.hasFieldNamed(scanner, tlEditDesc, "message")) {
            String msgStr = scanner.findSingleField(tlEditDesc, false, "Ljava/lang/String;");
            if (msgStr != null) ctx.addField("TLRPC$TL_messages_editMessage", "message", msgStr);
        }
        if (!MappingContext.hasFieldNamed(scanner, tlEditDesc, "entities")) {
            String entsFld = scanner.findSingleField(tlEditDesc, false, "Ljava/util/ArrayList;");
            if (entsFld != null) ctx.addField("TLRPC$TL_messages_editMessage", "entities", entsFld);
        }
        DexScanner.MethodInfo ser = findLargestSerializeMethod(scanner, tlEditDesc);
        if (ser == null) return;
        List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(
                tlEditDesc, ser.name, ser.paramDescs, tlEditDesc);
        String flagsFld = null;
        String peerFld = null;
        boolean seenPeer = false;
        List<String> intsAfterPeer = new ArrayList<>();
        for (DexScanner.FieldInfo rf : reads) {
            if (flagsFld == null && "I".equals(rf.typeDesc)) {
                flagsFld = rf.name;
            }
            if (!seenPeer && resolvedIpDesc != null && resolvedIpDesc.equals(rf.typeDesc)) {
                seenPeer = true;
                peerFld = rf.name;
            } else if (seenPeer && "I".equals(rf.typeDesc) && !rf.name.equals(flagsFld)
                    && !intsAfterPeer.contains(rf.name)) {
                intsAfterPeer.add(rf.name);
            }
        }
        if (flagsFld != null && !MappingContext.hasFieldNamed(scanner, tlEditDesc, "flags")) {
            ctx.addField("TLRPC$TL_messages_editMessage", "flags", flagsFld);
        }
        if (peerFld != null && !MappingContext.hasFieldNamed(scanner, tlEditDesc, "peer")) {
            ctx.addField("TLRPC$TL_messages_editMessage", "peer", peerFld);
        }
        if (!intsAfterPeer.isEmpty() && !MappingContext.hasFieldNamed(scanner, tlEditDesc, "id")) {
            ctx.addField("TLRPC$TL_messages_editMessage", "id", intsAfterPeer.get(0));
        }
        if (intsAfterPeer.size() >= 2 && !MappingContext.hasFieldNamed(scanner, tlEditDesc, "schedule_date")) {
            ctx.addField("TLRPC$TL_messages_editMessage", "schedule_date", intsAfterPeer.get(1));
        }
        if (intsAfterPeer.size() >= 4 && !MappingContext.hasFieldNamed(scanner, tlEditDesc, "schedule_repeat_period")) {
            ctx.addField("TLRPC$TL_messages_editMessage", "schedule_repeat_period", intsAfterPeer.get(2));
        }
    }

    public static void resolveForwardMessagesFields(
            MappingContext ctx, DexScanner scanner, String tlForwardDesc, String inputPeerDesc) {
        String resolvedIpDesc = inputPeerDesc != null
                ? inputPeerDesc
                : ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
        DexScanner.MethodInfo ser = findLargestSerializeMethod(scanner, tlForwardDesc);
        if (ser == null) return;
        List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(
                tlForwardDesc, ser.name, ser.paramDescs, tlForwardDesc);
        String flagsFld = null;
        List<String> bools = new ArrayList<>();
        int firstListIdx = -1;
        int secondListIdx = -1;
        String idFld = null;
        String randomIdFld = null;
        for (int i = 0; i < reads.size(); i++) {
            DexScanner.FieldInfo rf = reads.get(i);
            if (flagsFld == null && "I".equals(rf.typeDesc)) {
                flagsFld = rf.name;
            }
            if ("Z".equals(rf.typeDesc) && !bools.contains(rf.name)) {
                bools.add(rf.name);
            }
            if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                if (firstListIdx < 0) {
                    firstListIdx = i;
                    idFld = rf.name;
                } else if (secondListIdx < 0 && !rf.name.equals(idFld)) {
                    secondListIdx = i;
                    randomIdFld = rf.name;
                }
            }
        }
        String fromPeerFld = null;
        if (firstListIdx > 0 && resolvedIpDesc != null) {
            for (int i = firstListIdx - 1; i >= 0; i--) {
                if (resolvedIpDesc.equals(reads.get(i).typeDesc)) {
                    fromPeerFld = reads.get(i).name;
                    break;
                }
            }
        }
        String toPeerFld = null;
        int toPeerIdx = -1;
        if (secondListIdx >= 0 && resolvedIpDesc != null) {
            for (int i = secondListIdx + 1; i < reads.size(); i++) {
                if (resolvedIpDesc.equals(reads.get(i).typeDesc)) {
                    toPeerFld = reads.get(i).name;
                    toPeerIdx = i;
                    break;
                }
            }
        }
        List<String> intsAfterToPeer = new ArrayList<>();
        if (toPeerIdx >= 0) {
            for (int i = toPeerIdx + 1; i < reads.size(); i++) {
                DexScanner.FieldInfo rf = reads.get(i);
                if ("I".equals(rf.typeDesc) && !rf.name.equals(flagsFld) && !intsAfterToPeer.contains(rf.name)) {
                    intsAfterToPeer.add(rf.name);
                }
            }
        }
        if (flagsFld != null && !MappingContext.hasFieldNamed(scanner, tlForwardDesc, "flags")) {
            ctx.addField("TLRPC$TL_messages_forwardMessages", "flags", flagsFld);
        }
        if (bools.size() >= 5) {
            if (!MappingContext.hasFieldNamed(scanner, tlForwardDesc, "silent")) {
                ctx.addField("TLRPC$TL_messages_forwardMessages", "silent", bools.get(0));
            }
            if (!MappingContext.hasFieldNamed(scanner, tlForwardDesc, "drop_author")) {
                ctx.addField("TLRPC$TL_messages_forwardMessages", "drop_author", bools.get(3));
            }
            if (!MappingContext.hasFieldNamed(scanner, tlForwardDesc, "drop_media_captions")) {
                ctx.addField("TLRPC$TL_messages_forwardMessages", "drop_media_captions", bools.get(4));
            }
        }
        if (fromPeerFld != null && !MappingContext.hasFieldNamed(scanner, tlForwardDesc, "from_peer")) {
            ctx.addField("TLRPC$TL_messages_forwardMessages", "from_peer", fromPeerFld);
        }
        if (idFld != null && !MappingContext.hasFieldNamed(scanner, tlForwardDesc, "id")) {
            ctx.addField("TLRPC$TL_messages_forwardMessages", "id", idFld);
        }
        if (randomIdFld != null && !MappingContext.hasFieldNamed(scanner, tlForwardDesc, "random_id")) {
            ctx.addField("TLRPC$TL_messages_forwardMessages", "random_id", randomIdFld);
        }
        if (toPeerFld != null && !MappingContext.hasFieldNamed(scanner, tlForwardDesc, "to_peer")) {
            ctx.addField("TLRPC$TL_messages_forwardMessages", "to_peer", toPeerFld);
        }
        if (!intsAfterToPeer.isEmpty() && !MappingContext.hasFieldNamed(scanner, tlForwardDesc, "top_msg_id")) {
            ctx.addField("TLRPC$TL_messages_forwardMessages", "top_msg_id", intsAfterToPeer.get(0));
        }
        if (intsAfterToPeer.size() >= 2 && !MappingContext.hasFieldNamed(scanner, tlForwardDesc, "schedule_date")) {
            ctx.addField("TLRPC$TL_messages_forwardMessages", "schedule_date", intsAfterToPeer.get(1));
        }
        if (intsAfterToPeer.size() >= 4 && !MappingContext.hasFieldNamed(scanner, tlForwardDesc, "schedule_repeat_period")) {
            ctx.addField("TLRPC$TL_messages_forwardMessages", "schedule_repeat_period", intsAfterToPeer.get(2));
        }
    }

    public static DexScanner.MethodInfo findLargestSerializeMethod(DexScanner scanner, String classDesc) {
        DexScanner.MethodInfo fallback = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (m.codeOff == 0 || m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || m.name.startsWith("<")) {
                continue;
            }
            if ("serializeToStream".equals(m.name)) {
                return m;
            }
            if (fallback == null || m.getInsnsSize() > fallback.getInsnsSize()) {
                fallback = m;
            }
        }
        return fallback;
    }

    public static List<String> collectDistinctReadFieldsInSerialize(
            DexScanner scanner, String subDesc, String ownerDesc, String targetTypeDesc) {
        List<String> out = new ArrayList<>();
        if (subDesc == null || ownerDesc == null) return out;
        DexScanner.MethodInfo ser = findLargestSerializeMethod(scanner, subDesc);
        if (ser == null) return out;
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                subDesc, ser.name, ser.paramDescs, ownerDesc)) {
            if (targetTypeDesc.equals(rf.typeDesc) && !out.contains(rf.name)) {
                out.add(rf.name);
            }
        }
        return out;
    }

    public static String findFirstFieldAfterTypeInSerialize(
            DexScanner scanner, String subDesc, String ownerDesc, String anchorTypeDesc, String targetTypeDesc) {
        if (subDesc == null || ownerDesc == null) return null;
        DexScanner.MethodInfo ser = findLargestSerializeMethod(scanner, subDesc);
        if (ser == null) return null;
        boolean seenAnchor = false;
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                subDesc, ser.name, ser.paramDescs, ownerDesc)) {
            if (!seenAnchor && anchorTypeDesc.equals(rf.typeDesc)) {
                seenAnchor = true;
            } else if (seenAnchor && targetTypeDesc.equals(rf.typeDesc)) {
                return rf.name;
            }
        }
        return null;
    }

    public static String findTlBaseClass(DexScanner scanner, String subDesc, String tlObjectDesc) {
        if (subDesc == null || tlObjectDesc == null) return null;
        String cur = scanner.getSuperClass(subDesc);
        if (cur == null || tlObjectDesc.equals(cur) || "Ljava/lang/Object;".equals(cur)) {
            return null;
        }
        for (int hop = 0; hop < 4; hop++) {
            String sup = scanner.getSuperClass(cur);
            if (sup == null || tlObjectDesc.equals(sup) || "Ljava/lang/Object;".equals(sup)) {
                return cur;
            }
            cur = sup;
        }
        return cur;
    }

    private static final class TlMergeProbe {
        final DexScanner.TlSwitchInfo switchInfo;
        final int distinctCtors;

        TlMergeProbe(DexScanner.TlSwitchInfo switchInfo, int distinctCtors) {
            this.switchInfo = switchInfo;
            this.distinctCtors = distinctCtors;
        }
    }

    private static boolean hasSingleConstGetName(DexScanner scanner, String desc) {
        for (DexScanner.MethodInfo m : scanner.getMethods(desc)) {
            if (!m.isStatic && "getName".equals(m.name)
                    && m.paramDescs.length == 0
                    && "Ljava/lang/String;".equals(m.returnDesc)
                    && m.codeOff != 0 && m.getInsnsSize() > 0 && m.getInsnsSize() <= 4) {
                return true;
            }
        }
        return false;
    }

    private static void resolveObfuscatedWebPage(MappingContext ctx, DexScanner scanner) {
        if (ctx.classMap.containsKey("org.telegram.tgnet.TLRPC$WebPage")
                || MappingContext.hasClass(scanner, "Lorg/telegram/tgnet/TLRPC$WebPage;")) {
            return;
        }
        String mmDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_MESSAGE_MEDIA);
        if (!MappingContext.hasClass(scanner, mmDesc)) {
            mmDesc = "Lorg/telegram/tgnet/TLRPC$MessageMedia;";
        }
        if (!MappingContext.hasClass(scanner, mmDesc)) return;
        for (DexScanner.FieldInfo f : scanner.getFields(mmDesc)) {
            if (!f.isStatic && "webpage".equals(f.name) && f.typeDesc != null
                    && f.typeDesc.startsWith("L")
                    && !f.typeDesc.startsWith("Ljava/")
                    && !f.typeDesc.startsWith("Landroid/")) {
                ctx.addClass("org.telegram.tgnet.TLRPC$WebPage", f.typeDesc);
                if (MappingContext.hasFieldNamed(scanner, f.typeDesc, "url")) {
                    ctx.addField("TLRPC$WebPage", "url", "url");
                }
                return;
            }
        }
    }

    private static TlMergeProbe probeTlMerge(DexScanner scanner, String desc, Integer matchedCtor) {
        DexScanner.MethodInfo serMethod = findSerializeMethodForConstructor(scanner, desc, matchedCtor);
        if (serMethod == null) return null;
        return new TlMergeProbe(serMethod.extractTlSwitchInfo(), serMethod.countDistinctTlConstructors());
    }

    private static DexScanner.MethodInfo findSerializeMethodForConstructor(
            DexScanner scanner, String desc, Integer matchedCtor) {
        DexScanner.MethodInfo fallback = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(desc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                    || m.name.startsWith("<")) continue;
            if ("serializeToStream".equals(m.name)) {
                return m;
            }
            if (fallback == null && matchedCtor != null && m.containsConstInt(matchedCtor)) {
                fallback = m;
            }
        }
        return fallback;
    }

    private static void resolveSingleNonPrimitivePeerField(
            MappingContext ctx,
            DexScanner scanner,
            String reqDesc,
            String keyPrefix,
            String preferredTypeDesc,
            String tlObjectDesc) {
        if (reqDesc == null || MappingContext.hasFieldNamed(scanner, reqDesc, "peer")) return;
        if (preferredTypeDesc != null) {
            String direct = scanner.findSingleField(reqDesc, false, preferredTypeDesc);
            if (direct != null) {
                ctx.addField(keyPrefix, "peer", direct);
                return;
            }
        }
        if (tlObjectDesc != null) {
            for (DexScanner.FieldInfo f : scanner.getFields(reqDesc)) {
                if (!f.isStatic && f.typeDesc.startsWith("L")
                        && !f.typeDesc.startsWith("Ljava/")
                        && !f.typeDesc.contains("NativeByteBuffer")
                        && scanner.isSubclassOf(f.typeDesc, tlObjectDesc)) {
                    ctx.addField(keyPrefix, "peer", f.name);
                    return;
                }
            }
        }
        for (DexScanner.FieldInfo f : scanner.getFields(reqDesc)) {
            if (!f.isStatic && "Ljava/lang/Object;".equals(f.typeDesc)) {
                ctx.addField(keyPrefix, "peer", f.name);
                return;
            }
        }
    }

    private static void resolveReadPeerField(
            MappingContext ctx, DexScanner scanner, String readDesc, String keyPrefix) {
        if (readDesc == null || MappingContext.hasFieldNamed(scanner, readDesc, "peer")) return;
        String resolvedInputPeerDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
        for (DexScanner.FieldInfo f : scanner.getFields(readDesc)) {
            if (f.isStatic) continue;
            if (resolvedInputPeerDesc.equals(f.typeDesc)) {
                ctx.addField(keyPrefix, "peer", f.name);
                return;
            }
        }
    }

    private static void resolveReadSavedHistoryPeers(
            MappingContext ctx, DexScanner scanner, String savedHistDesc, int ctorId) {
        if (savedHistDesc == null) return;
        if (MappingContext.hasFieldNamed(scanner, savedHistDesc, "parent_peer")
                && MappingContext.hasFieldNamed(scanner, savedHistDesc, "peer")) {
            return;
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(savedHistDesc)) {
            if (m.codeOff == 0 || m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || m.name.startsWith("<")) {
                continue;
            }
            if (!m.containsConstInt(ctorId)) continue;
            List<String> fields = scanner.getReadObjectFieldsAfterConstInt(
                    savedHistDesc, m.name, m.paramDescs, savedHistDesc, ctorId, 2);
            if (fields.size() >= 2) {
                ctx.addField("TLRPC$TL_messages_readSavedHistory", "parent_peer", fields.get(0));
                ctx.addField("TLRPC$TL_messages_readSavedHistory", "peer", fields.get(1));
                return;
            }
        }
    }

    private static void resolveSendStoryFields(
            MappingContext ctx, DexScanner scanner, String sendStoryDesc, String inputPeerDesc) {
        if (sendStoryDesc == null) return;
        DexScanner.MethodInfo serMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(sendStoryDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                    && m.containsConstInt(0x8f9e6898)) {
                serMethod = m;
                break;
            }
        }
        if (serMethod == null) return;

        String flagsField = MappingContext.hasFieldNamed(scanner, sendStoryDesc, "flags") ? "flags" : null;
        if (flagsField == null) {
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    sendStoryDesc, serMethod.name, serMethod.paramDescs, sendStoryDesc)) {
                if ("I".equals(wf.typeDesc)) {
                    flagsField = wf.name;
                    break;
                }
            }
        }
        String peerField = MappingContext.hasFieldNamed(scanner, sendStoryDesc, "peer") ? "peer" : null;
        String periodField = MappingContext.hasFieldNamed(scanner, sendStoryDesc, "period") ? "period" : null;
        if (peerField == null || periodField == null) {
            boolean seenLong = false;
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    sendStoryDesc, serMethod.name, serMethod.paramDescs, sendStoryDesc)) {
                if (peerField == null && inputPeerDesc != null && inputPeerDesc.equals(rf.typeDesc)) {
                    peerField = rf.name;
                }
                if ("J".equals(rf.typeDesc)) {
                    seenLong = true;
                } else if (seenLong && periodField == null && "I".equals(rf.typeDesc)
                        && !rf.name.equals(flagsField)) {
                    periodField = rf.name;
                }
            }
        }
        if (flagsField != null) {
            ctx.addField("TL_stories$TL_stories_sendStory", "flags", flagsField);
        }
        if (peerField != null) {
            ctx.addField("TL_stories$TL_stories_sendStory", "peer", peerField);
        }
        if (periodField != null) {
            ctx.addField("TL_stories$TL_stories_sendStory", "period", periodField);
        }
    }

    private static String resolveFirstSerializeFieldByType(
            DexScanner scanner,
            String classDesc,
            Integer ctorId,
            boolean isMerged,
            String targetTypeDesc) {
        if (scanner == null || classDesc == null || targetTypeDesc == null) return null;
        DexScanner.MethodInfo serMethod = findSerializeToStreamMethod(scanner, classDesc, ctorId);
        if (serMethod != null) {
            if (isMerged && ctorId != null) {
                Map<String, String> fieldTypes = new HashMap<>();
                for (DexScanner.FieldInfo f : scanner.getFields(classDesc)) {
                    if (!f.isStatic) {
                        fieldTypes.put(f.name, f.typeDesc);
                    }
                }
                for (String fname : scanner.getReadObjectFieldsAfterConstInt(
                        classDesc, serMethod.name, serMethod.paramDescs, classDesc, ctorId, 6)) {
                    if (targetTypeDesc.equals(fieldTypes.get(fname))) {
                        return fname;
                    }
                }
            } else {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        classDesc, serMethod.name, serMethod.paramDescs, classDesc)) {
                    if (targetTypeDesc.equals(rf.typeDesc)) {
                        return rf.name;
                    }
                }
            }
        }
        return scanner.findSingleField(classDesc, false, targetTypeDesc);
    }

    private static void resolveReadDiscussionIntFields(
            MappingContext ctx, DexScanner scanner, String desc, int ctorId) {
        if (desc == null) return;
        if (MappingContext.hasFieldNamed(scanner, desc, "msg_id")
                && MappingContext.hasFieldNamed(scanner, desc, "read_max_id")) {
            return;
        }
        DexScanner.MethodInfo ser = findSerializeToStreamMethod(scanner, desc, ctorId);
        if (ser == null) return;
        List<String> ints = scanner.getReadIntFieldsAfterConstInt(
                desc, ser.name, ser.paramDescs, desc, ctorId, 4);
        if (ints.size() < 2) {
            ints = collectDistinctReadFieldsInSerialize(scanner, desc, desc, "I");
        }
        if (ints.size() >= 2) {
            ctx.addField("TLRPC$TL_messages_readDiscussion", "msg_id", ints.get(0));
            ctx.addField("TLRPC$TL_messages_readDiscussion", "read_max_id", ints.get(1));
        }
    }

    static DexScanner.MethodInfo findSerializeToStreamMethod(
            DexScanner scanner, String classDesc, Integer ctorId) {
        DexScanner.MethodInfo named = null;
        DexScanner.MethodInfo byCtor = null;
        DexScanner.MethodInfo uniqueOneArg = null;
        int oneArgCount = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (m.codeOff == 0 || m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || m.name.startsWith("<")) {
                continue;
            }
            if ("serializeToStream".equals(m.name)) {
                named = m;
                if (ctorId == null || m.containsConstInt(ctorId)) {
                    return m;
                }
            }
            if (byCtor == null && ctorId != null && m.containsConstInt(ctorId)) {
                byCtor = m;
            }
            if (oneArgCount == 0) uniqueOneArg = m;
            oneArgCount++;
        }
        if (byCtor != null) return byCtor;
        if (named != null) return named;
        if (oneArgCount == 1) return uniqueOneArg;
        return null;
    }

    private static void resolveFolderTagsAndAvatarTlFields(
            MappingContext ctx,
            DexScanner scanner,
            String tlObjectDesc,
            Map<String, String> found,
            Map<String, Integer> targetMatchedCtor) {
        String dialogFiltersDesc = found.get(ClassNames.TL_MESSAGES_DIALOG_FILTERS);
        if (dialogFiltersDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, dialogFiltersDesc, "tags_enabled")) {
                String tagsField = resolveFirstSerializeFieldByType(
                        scanner, dialogFiltersDesc, targetMatchedCtor.get(ClassNames.TL_MESSAGES_DIALOG_FILTERS),
                        ctx.tlDiscriminatorMap.containsKey(ClassNames.TL_MESSAGES_DIALOG_FILTERS), "Z");
                if (tagsField != null) {
                    ctx.addField("TLRPC$TL_messages_dialogFilters", "tags_enabled", tagsField);
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, dialogFiltersDesc, "flags")) {
                String flagsField = resolveFirstSerializeFieldByType(
                        scanner, dialogFiltersDesc, targetMatchedCtor.get(ClassNames.TL_MESSAGES_DIALOG_FILTERS),
                        ctx.tlDiscriminatorMap.containsKey(ClassNames.TL_MESSAGES_DIALOG_FILTERS), "I");
                if (flagsField != null) {
                    ctx.addField("TLRPC$TL_messages_dialogFilters", "flags", flagsField);
                }
            }
        }

        String toggleTagsDesc = found.get(ClassNames.TL_MESSAGES_TOGGLE_DIALOG_FILTER_TAGS);
        if (toggleTagsDesc != null && !MappingContext.hasFieldNamed(scanner, toggleTagsDesc, "enabled")) {
            String enabledField = resolveFirstSerializeFieldByType(
                    scanner, toggleTagsDesc, targetMatchedCtor.get(ClassNames.TL_MESSAGES_TOGGLE_DIALOG_FILTER_TAGS),
                    ctx.tlDiscriminatorMap.containsKey(ClassNames.TL_MESSAGES_TOGGLE_DIALOG_FILTER_TAGS), "Z");
            if (enabledField != null) {
                ctx.addField("TLRPC$TL_messages_toggleDialogFilterTags", "enabled", enabledField);
            }
        }

        String tlFilterDesc = found.get(ClassNames.TL_DIALOG_FILTER);
        String filterBase = findTlBaseClass(scanner, tlFilterDesc, tlObjectDesc);
        if (filterBase == null) filterBase = tlFilterDesc;
        if (filterBase != null) {
            ctx.addClass(ClassNames.TL_DIALOG_FILTER_BASE, filterBase);
            if (!MappingContext.hasFieldNamed(scanner, filterBase, "color")
                    || !MappingContext.hasFieldNamed(scanner, filterBase, "flags")
                    || !MappingContext.hasFieldNamed(scanner, filterBase, "id")) {
                List<String> ints = collectDistinctReadFieldsInSerialize(scanner, tlFilterDesc, filterBase, "I");
                if (ints.size() >= 3) {
                    ctx.addField("TLRPC$DialogFilter", "flags", ints.get(0));
                    ctx.addField("TLRPC$DialogFilter", "id", ints.get(1));
                    ctx.addField("TLRPC$DialogFilter", "color", ints.get(2));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, filterBase, "pinned_peers")
                    || !MappingContext.hasFieldNamed(scanner, filterBase, "include_peers")
                    || !MappingContext.hasFieldNamed(scanner, filterBase, "exclude_peers")) {
                List<String> lists = collectDistinctReadFieldsInSerialize(
                        scanner, tlFilterDesc, filterBase, "Ljava/util/ArrayList;");
                if (lists.size() >= 3) {
                    ctx.addField("TLRPC$DialogFilter", "pinned_peers", lists.get(0));
                    ctx.addField("TLRPC$DialogFilter", "include_peers", lists.get(1));
                    ctx.addField("TLRPC$DialogFilter", "exclude_peers", lists.get(2));
                }
            }
            String tweDesc = found.get(ClassNames.TL_TEXT_WITH_ENTITIES);
            if (tweDesc == null) {
                tweDesc = ctx.resolvedDescOrRaw(ClassNames.TL_TEXT_WITH_ENTITIES);
            }
            String titleField = MappingContext.hasFieldNamed(scanner, filterBase, "title") ? "title" : null;
            if (titleField == null && tweDesc != null) {
                titleField = scanner.findSingleField(filterBase, false, tweDesc);
            }
            if (titleField != null) {
                ctx.addField("TLRPC$DialogFilter", "title", titleField);
            }
            String[] tlFilterBoolKeys = {
                    "contacts", "non_contacts", "groups", "broadcasts",
                    "bots", "exclude_muted", "exclude_read", "exclude_archived"
            };
            boolean allBoolsNamed = true;
            for (String k : tlFilterBoolKeys) {
                if (!MappingContext.hasFieldNamed(scanner, filterBase, k)) {
                    allBoolsNamed = false;
                    break;
                }
            }
            if (allBoolsNamed) {
                for (String k : tlFilterBoolKeys) {
                    ctx.addField("TLRPC$DialogFilter", k, k);
                }
            } else {
                List<String> bools = collectDistinctReadFieldsInSerialize(
                        scanner, tlFilterDesc, filterBase, "Z");
                if (bools.size() >= tlFilterBoolKeys.length) {
                    for (int i = 0; i < tlFilterBoolKeys.length; i++) {
                        ctx.addField("TLRPC$DialogFilter", tlFilterBoolKeys[i], bools.get(i));
                    }
                }
            }
            String dfDeser = findTlDeserializeMethod(scanner, filterBase);
            if (dfDeser != null) {
                ctx.addMethod("TLRPC$DialogFilter", "TLdeserialize", dfDeser);
            }
        }

        String[][] filterCarrierTargets = {
                {ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTER, "TLRPC$TL_messages_updateDialogFilter"},
                {ClassNames.TL_UPDATE_DIALOG_FILTER, "TLRPC$TL_updateDialogFilter"}
        };
        for (String[] pair : filterCarrierTargets) {
            String carrierDesc = found.get(pair[0]);
            if (carrierDesc == null) continue;
            if (!MappingContext.hasFieldNamed(scanner, carrierDesc, "flags")
                    || !MappingContext.hasFieldNamed(scanner, carrierDesc, "id")) {
                List<String> ints = collectDistinctReadFieldsInSerialize(scanner, carrierDesc, carrierDesc, "I");
                if (ints.size() >= 2) {
                    ctx.addField(pair[1], "flags", ints.get(0));
                    ctx.addField(pair[1], "id", ints.get(1));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, carrierDesc, "filter")) {
                String filterField = null;
                if (tlFilterDesc != null) {
                    filterField = resolveFirstSerializeFieldByType(
                            scanner, carrierDesc, targetMatchedCtor.get(pair[0]),
                            ctx.tlDiscriminatorMap.containsKey(pair[0]), tlFilterDesc);
                }
                if (filterField == null && filterBase != null) {
                    filterField = resolveFirstSerializeFieldByType(
                            scanner, carrierDesc, targetMatchedCtor.get(pair[0]),
                            ctx.tlDiscriminatorMap.containsKey(pair[0]), filterBase);
                }
                if (filterField == null && tlObjectDesc != null) {
                    filterField = resolveFirstSerializeFieldByType(
                            scanner, carrierDesc, targetMatchedCtor.get(pair[0]),
                            ctx.tlDiscriminatorMap.containsKey(pair[0]), tlObjectDesc);
                }
                if (filterField != null) {
                    ctx.addField(pair[1], "filter", filterField);
                }
            }
        }

        String[][] photoMarkupTargets = {
                {ClassNames.TL_PHOTOS_UPLOAD_PROFILE_PHOTO, "TLRPC$TL_photos_uploadProfilePhoto"},
                {ClassNames.TL_INPUT_CHAT_UPLOADED_PHOTO, "TLRPC$TL_inputChatUploadedPhoto"}
        };
        for (String[] pair : photoMarkupTargets) {
            String photoDesc = found.get(pair[0]);
            if (photoDesc == null) continue;
            if (!MappingContext.hasFieldNamed(scanner, photoDesc, "flags")) {
                String flagsField = resolveFirstSerializeFieldByType(
                        scanner, photoDesc, targetMatchedCtor.get(pair[0]),
                        ctx.tlDiscriminatorMap.containsKey(pair[0]), "I");
                if (flagsField != null) {
                    ctx.addField(pair[1], "flags", flagsField);
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, photoDesc, "video_emoji_markup")) {
                DexScanner.MethodInfo ser = findSerializeToStreamMethod(
                        scanner, photoDesc, targetMatchedCtor.get(pair[0]));
                if (ser != null) {
                    String lastObjField = null;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            photoDesc, ser.name, ser.paramDescs, photoDesc)) {
                        if (rf.typeDesc != null && rf.typeDesc.startsWith("L")) {
                            lastObjField = rf.name;
                        }
                    }
                    if (lastObjField != null) {
                        ctx.addField(pair[1], "video_emoji_markup", lastObjField);
                    }
                }
            }
        }
    }

    private static void resolveSavedDialogTlFields(
            MappingContext ctx,
            DexScanner scanner,
            String tlObjectDesc,
            String peerDesc,
            String inputPeerDesc,
            Map<String, String> found,
            Map<String, Integer> targetMatchedCtor) {
        String idpDesc = found.get(ClassNames.TL_INPUT_DIALOG_PEER);
        if (idpDesc != null && !MappingContext.hasFieldNamed(scanner, idpDesc, "peer")) {
            String pFld = inputPeerDesc != null
                    ? resolveFirstSerializeFieldByType(
                            scanner, idpDesc, targetMatchedCtor.get(ClassNames.TL_INPUT_DIALOG_PEER),
                            ctx.tlDiscriminatorMap.containsKey(ClassNames.TL_INPUT_DIALOG_PEER), inputPeerDesc)
                    : null;
            if (pFld == null && tlObjectDesc != null) {
                pFld = resolveFirstSerializeFieldByType(
                        scanner, idpDesc, targetMatchedCtor.get(ClassNames.TL_INPUT_DIALOG_PEER),
                        ctx.tlDiscriminatorMap.containsKey(ClassNames.TL_INPUT_DIALOG_PEER), tlObjectDesc);
            }
            if (pFld != null) {
                ctx.addField("TLRPC$TL_inputDialogPeer", "peer", pFld);
            }
        }

        String reorderSavedDesc = found.get(ClassNames.TL_MESSAGES_REORDER_PINNED_SAVED_DIALOGS);
        if (reorderSavedDesc != null && !MappingContext.hasFieldNamed(scanner, reorderSavedDesc, "order")) {
            String orderFld = resolveFirstSerializeFieldByType(
                    scanner, reorderSavedDesc, targetMatchedCtor.get(ClassNames.TL_MESSAGES_REORDER_PINNED_SAVED_DIALOGS),
                    ctx.tlDiscriminatorMap.containsKey(ClassNames.TL_MESSAGES_REORDER_PINNED_SAVED_DIALOGS),
                    "Ljava/util/ArrayList;");
            if (orderFld != null) {
                ctx.addField("TLRPC$TL_messages_reorderPinnedSavedDialogs", "order", orderFld);
            }
        }

        String getSavedDesc = found.get(ClassNames.TL_MESSAGES_GET_SAVED_DIALOGS);
        if (getSavedDesc != null && !MappingContext.hasFieldNamed(scanner, getSavedDesc, "offset_id")) {
            List<String> ints = collectDistinctReadFieldsInSerialize(scanner, getSavedDesc, getSavedDesc, "I");
            if (ints.size() >= 3) {
                ctx.addField("TLRPC$TL_messages_getSavedDialogs", "offset_id", ints.get(2));
            }
        }

        if (found.get(ClassNames.TL_MESSAGES_SAVED_DIALOGS) == null
                || found.get(ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE) == null) {
            String rawSd = DexScanner.javaToDesc(ClassNames.TL_MESSAGES_SAVED_DIALOGS);
            if (found.get(ClassNames.TL_MESSAGES_SAVED_DIALOGS) == null && MappingContext.hasClass(scanner, rawSd)) {
                found.put(ClassNames.TL_MESSAGES_SAVED_DIALOGS, rawSd);
                ctx.addClass(ClassNames.TL_MESSAGES_SAVED_DIALOGS, rawSd);
            }
            String rawSlice = DexScanner.javaToDesc(ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE);
            if (found.get(ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE) == null && MappingContext.hasClass(scanner, rawSlice)) {
                found.put(ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE, rawSlice);
                ctx.addClass(ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE, rawSlice);
            }
        }
        if (found.get(ClassNames.TL_MESSAGES_SAVED_DIALOGS) == null
                || found.get(ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE) == null) {
            String savedBaseDesc = scanner.findClassByPredicate(null, tlObjectDesc, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic || m.paramDescs.length != 3
                            || !"I".equals(m.paramDescs[1]) || !"Z".equals(m.paramDescs[2])
                            || !desc.equals(m.returnDesc)) {
                        continue;
                    }
                    if (m.containsConstInt(0xf83ae221) && m.containsConstInt(0x44ba9dd9)) {
                        return true;
                    }
                }
                return false;
            });
            if (savedBaseDesc != null) {
                scanner.findClassByPredicate(null, savedBaseDesc, (subDesc, fields, methods) -> {
                    if (!savedBaseDesc.equals(scanner.getSuperClass(subDesc))) return false;
                    int listCount = 0;
                    int intCount = 0;
                    for (DexScanner.FieldInfo fi : fields) {
                        if (fi.isStatic) continue;
                        if ("Ljava/util/ArrayList;".equals(fi.typeDesc)) listCount++;
                        else if ("I".equals(fi.typeDesc)) intCount++;
                    }
                    if (listCount == 4 && intCount == 0 && found.get(ClassNames.TL_MESSAGES_SAVED_DIALOGS) == null) {
                        found.put(ClassNames.TL_MESSAGES_SAVED_DIALOGS, subDesc);
                        ctx.addClass(ClassNames.TL_MESSAGES_SAVED_DIALOGS, subDesc);
                    } else if (listCount == 4 && intCount == 1 && found.get(ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE) == null) {
                        found.put(ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE, subDesc);
                        ctx.addClass(ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE, subDesc);
                    }
                    return false;
                });
            }
        }

        String[][] savedDialogsTargets = {
                {ClassNames.TL_MESSAGES_SAVED_DIALOGS, "TLRPC$TL_messages_savedDialogs"},
                {ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE, "TLRPC$TL_messages_savedDialogsSlice"}
        };
        for (String[] pair : savedDialogsTargets) {
            String sdListDesc = found.get(pair[0]);
            if (sdListDesc != null && !MappingContext.hasFieldNamed(scanner, sdListDesc, "dialogs")) {
                String dlgsFld = resolveFirstSerializeFieldByType(
                        scanner, sdListDesc, targetMatchedCtor.get(pair[0]),
                        ctx.tlDiscriminatorMap.containsKey(pair[0]), "Ljava/util/ArrayList;");
                if (dlgsFld == null) {
                    for (DexScanner.MethodInfo m : scanner.getMethods(sdListDesc)) {
                        if (m.isStatic || !"V".equals(m.returnDesc)
                                || m.paramDescs.length != 2 || !"Z".equals(m.paramDescs[1])) {
                            continue;
                        }
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                sdListDesc, m.name, m.paramDescs, sdListDesc)) {
                            if ("Ljava/util/ArrayList;".equals(wf.typeDesc)) {
                                dlgsFld = wf.name;
                                break;
                            }
                        }
                        if (dlgsFld != null) break;
                    }
                }
                if (dlgsFld != null) {
                    ctx.addField(pair[1], "dialogs", dlgsFld);
                }
            }
        }

        String savedDlgDesc = found.get(ClassNames.TL_SAVED_DIALOG);
        String savedDlgBase = findTlBaseClass(scanner, savedDlgDesc, tlObjectDesc);
        if (savedDlgBase == null) savedDlgBase = savedDlgDesc;
        if (savedDlgBase != null) {
            ctx.addClass(ClassNames.TL_SAVED_DIALOG_BASE, savedDlgBase);
            if (MappingContext.hasFieldNamed(scanner, savedDlgBase, "flags")
                    || (savedDlgDesc != null && MappingContext.hasFieldNamed(scanner, savedDlgDesc, "flags"))) {
                ctx.addField("TLRPC$savedDialog", "flags", "flags");
            } else {
                String fFld = findNthReadFieldInSerialize(scanner, savedDlgDesc, savedDlgBase, "I", 0);
                if (fFld != null) ctx.addField("TLRPC$savedDialog", "flags", fFld);
            }
            if (!MappingContext.hasFieldNamed(scanner, savedDlgBase, "pinned")) {
                String pFld = findNthReadFieldInSerialize(scanner, savedDlgDesc, savedDlgBase, "Z", 0);
                if (pFld != null) ctx.addField("TLRPC$savedDialog", "pinned", pFld);
            }
            if (!MappingContext.hasFieldNamed(scanner, savedDlgBase, "peer")) {
                String peerFld = peerDesc != null
                        ? findNthReadFieldInSerialize(scanner, savedDlgDesc, savedDlgBase, peerDesc, 0)
                        : null;
                if (peerFld == null && tlObjectDesc != null) {
                    peerFld = findNthReadFieldInSerialize(scanner, savedDlgDesc, savedDlgBase, tlObjectDesc, 0);
                }
                if (peerFld != null) ctx.addField("TLRPC$savedDialog", "peer", peerFld);
            }
        }

        String getFavedDesc = found.get(ClassNames.TL_MESSAGES_GET_FAVED_STICKERS);
        if (getFavedDesc != null && !MappingContext.hasFieldNamed(scanner, getFavedDesc, "hash")) {
            String hashFld = resolveFirstSerializeFieldByType(
                    scanner, getFavedDesc, targetMatchedCtor.get(ClassNames.TL_MESSAGES_GET_FAVED_STICKERS),
                    ctx.tlDiscriminatorMap.containsKey(ClassNames.TL_MESSAGES_GET_FAVED_STICKERS), "J");
            if (hashFld != null) {
                ctx.addField("TLRPC$TL_messages_getFavedStickers", "hash", hashFld);
            }
        }

        String favedDesc = found.get(ClassNames.TL_MESSAGES_FAVED_STICKERS);
        String favedBase = findTlBaseClass(scanner, favedDesc, tlObjectDesc);
        if (favedBase == null) favedBase = favedDesc;
        if (favedBase != null) {
            ctx.addClass(ClassNames.TL_MESSAGES_FAVED_STICKERS_BASE, favedBase);
            if (MappingContext.hasFieldNamed(scanner, favedBase, "stickers")
                    || (favedDesc != null && MappingContext.hasFieldNamed(scanner, favedDesc, "stickers"))) {
                ctx.addField("TLRPC$messages_FavedStickers", "stickers", "stickers");
            } else {
                String stickersFld = findNthReadFieldInSerialize(
                        scanner, favedDesc, favedBase, "Ljava/util/ArrayList;", 1);
                if (stickersFld == null && favedDesc != null && !favedDesc.equals(favedBase)) {
                    stickersFld = findNthReadFieldInSerialize(
                            scanner, favedDesc, favedDesc, "Ljava/util/ArrayList;", 1);
                }
                if (stickersFld != null) {
                    ctx.addField("TLRPC$messages_FavedStickers", "stickers", stickersFld);
                }
            }
        }

        resolveForumTopicSymbols(ctx, scanner, tlObjectDesc);
    }

    private static void resolveForumTopicSymbols(
            MappingContext ctx, DexScanner scanner, String tlObjectDesc) {
        if (scanner == null) return;
        String rawFt = DexScanner.javaToDesc(ClassNames.TL_FORUM_TOPIC);
        String ftDesc = MappingContext.hasClass(scanner, rawFt) ? rawFt : null;
        if (ftDesc == null && tlObjectDesc != null) {
            final int[] ftCtors = {0xfcdad815, 0x71701da9, 0xcdff0eca, 0x023f109b};
            ftDesc = scanner.findClassByPredicate(null, tlObjectDesc, (d, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1) continue;
                    for (int c : ftCtors) {
                        if (m.containsConstInt(c)) return true;
                    }
                }
                return false;
            });
        }
        if (ftDesc == null) return;
        ctx.addClass(ClassNames.TL_FORUM_TOPIC, ftDesc);

        String sup = scanner.getSuperClass(ftDesc);
        if (sup != null && !sup.equals(tlObjectDesc) && !"Ljava/lang/Object;".equals(sup)) {
            ctx.addClass(ClassNames.TL_FORUM_TOPIC_BASE, sup);
            String deserM = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(sup)) {
                if (!m.isStatic || m.paramDescs.length != 3) continue;
                if (!"I".equals(m.paramDescs[1]) || !"Z".equals(m.paramDescs[2])) continue;
                if (sup.equals(m.returnDesc) || ftDesc.equals(m.returnDesc)) {
                    if ("TLdeserialize".equals(m.name)) {
                        deserM = m.name;
                        break;
                    }
                    if (deserM == null) deserM = m.name;
                }
            }
            if (deserM != null) {
                ctx.addMethod("TLRPC$ForumTopic", "TLdeserialize", deserM);
            }
        }

        boolean hasId = MappingContext.hasFieldNamed(scanner, ftDesc, "id");
        boolean hasTitle = MappingContext.hasFieldNamed(scanner, ftDesc, "title");
        if (!hasId || !hasTitle) {
            String idFld = null;
            String titleFld = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(ftDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1) continue;
                List<String> ints = new ArrayList<>();
                List<String> strs = new ArrayList<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(ftDesc, m.name, m.paramDescs, ftDesc)) {
                    if ("I".equals(rf.typeDesc) && !ints.contains(rf.name)) ints.add(rf.name);
                    if ("Ljava/lang/String;".equals(rf.typeDesc) && !strs.contains(rf.name)) strs.add(rf.name);
                }
                if (ints.size() >= 2 && !strs.isEmpty()) {
                    idFld = ints.get(1);
                    titleFld = strs.get(0);
                    break;
                }
            }
            if (idFld == null || titleFld == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(ftDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2
                            || !"Z".equals(m.paramDescs[1])) {
                        continue;
                    }
                    List<String> ints = new ArrayList<>();
                    List<String> strs = new ArrayList<>();
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(ftDesc, m.name, m.paramDescs, ftDesc)) {
                        if ("I".equals(wf.typeDesc) && !ints.contains(wf.name)) ints.add(wf.name);
                        if ("Ljava/lang/String;".equals(wf.typeDesc) && !strs.contains(wf.name)) strs.add(wf.name);
                    }
                    if (idFld == null && ints.size() >= 2) idFld = ints.get(1);
                    if (titleFld == null && !strs.isEmpty()) titleFld = strs.get(0);
                    if (idFld != null && titleFld != null) break;
                }
            }
            if (!hasId && idFld != null) {
                ctx.addField("TLRPC$TL_forumTopic", "id", idFld);
            }
            if (!hasTitle && titleFld != null) {
                ctx.addField("TLRPC$TL_forumTopic", "title", titleFld);
            }
        }
    }

    private static void resolveTlgenMethodClasses(
            MappingContext ctx, DexScanner scanner, java.util.Collection<String> keys) {
        if (keys == null || keys.isEmpty()) return;
        for (String key : keys) {
            if (key == null || key.startsWith("_") || ctx.classMap.containsKey(key)) continue;
            if (MappingContext.hasClass(scanner, DexScanner.javaToDesc(key))) continue;
            String cand = toTlgenMethodDesc(key);
            if (cand != null && MappingContext.hasClass(scanner, cand)) {
                ctx.addClass(key, cand);
            }
        }
    }

    private static void resolveTlEnumConstructors(
            MappingContext ctx, DexScanner scanner, Map<Integer, String> ctorTargets) {
        if (ctorTargets == null || ctorTargets.isEmpty()) return;
        Map<Integer, String> unresolved = new HashMap<>();
        for (Map.Entry<Integer, String> e : ctorTargets.entrySet()) {
            String key = e.getValue();
            if (key == null || key.startsWith("_") || ctx.classMap.containsKey(key)) continue;
            if (MappingContext.hasClass(scanner, DexScanner.javaToDesc(key))) continue;
            unresolved.put(e.getKey(), key);
        }
        if (unresolved.isEmpty()) return;

        scanner.findClassByPredicate(null, "Ljava/lang/Enum;", (desc, fields, methods) -> {
            List<String> ifaces = scanner.getInterfaces(desc);
            if (!ifaces.contains("Lorg/telegram/tgnet/TLEnum;")) return false;
            DexScanner.MethodInfo clinit = null;
            for (DexScanner.MethodInfo m : methods) {
                if ("<clinit>".equals(m.name) && m.codeOff != 0) {
                    clinit = m;
                    break;
                }
            }
            if (clinit == null) return false;
            String ctorField = MappingContext.hasFieldNamed(scanner, desc, "constructor")
                    ? "constructor"
                    : scanner.findSingleField(desc, false, "I");
            if (ctorField == null) return false;
            clinit.forEachConstInt(val -> {
                String key = unresolved.get(val);
                if (key != null && !ctx.classMap.containsKey(key)) {
                    ctx.addClass(key, desc);
                    ctx.addTlDiscriminator(key, ctorField, val);
                }
            });
            return false;
        });
    }

    /**
     * Derives the Telegram 13.5+ {@code org.telegram.tlgen.TLMethod_<ns>_<name>} descriptor for a
     * legacy {@code TLRPC$TL_<ns>_<name>} or {@code tl.TL_<ns>$<name>} RPC class name.
     */
    static String toTlgenMethodDesc(String logicalClassName) {
        if (logicalClassName == null) return null;
        String suffix = null;
        if (logicalClassName.startsWith("org.telegram.tgnet.TLRPC$TL_")) {
            suffix = logicalClassName.substring("org.telegram.tgnet.TLRPC$TL_".length());
        } else if (logicalClassName.startsWith("org.telegram.tgnet.tl.TL_")) {
            String rest = logicalClassName.substring("org.telegram.tgnet.tl.TL_".length());
            int dol = rest.indexOf('$');
            if (dol > 0 && dol + 1 < rest.length()) {
                String ns = rest.substring(0, dol);
                String name = rest.substring(dol + 1);
                suffix = name.startsWith("TL_") ? name.substring(3) : (ns + "_" + name);
            }
        }
        if (suffix == null || suffix.isEmpty()) return null;
        return "Lorg/telegram/tlgen/TLMethod_" + suffix + ";";
    }

    private static void resolveTlBinaryCodecSymbols(
            MappingContext ctx,
            DexScanner scanner,
            String tlObjectDesc,
            String inputPeerDesc,
            Map<String, String> found) {
        if (tlObjectDesc == null) return;
        String inDesc = null;
        String outDesc = null;
        String readParamsName = null;
        String serializeName = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(tlObjectDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length == 2 && "Z".equals(m.paramDescs[1]) && m.paramDescs[0].startsWith("L")) {
                if ("readParams".equals(m.name) || inDesc == null) {
                    inDesc = m.paramDescs[0];
                    readParamsName = m.name;
                }
            } else if (m.paramDescs.length == 1 && m.paramDescs[0].startsWith("L")) {
                if ("serializeToStream".equals(m.name) || outDesc == null) {
                    outDesc = m.paramDescs[0];
                    serializeName = m.name;
                }
            }
        }
        if (readParamsName != null) {
            ctx.addMethod("TLObject", "readParams", readParamsName);
        }
        if (serializeName != null) {
            ctx.addMethod("TLObject", "serializeToStream", serializeName);
        }

        final String targetIn = inDesc;
        final String targetOut = outDesc;
        String rawSd = DexScanner.javaToDesc(ClassNames.SERIALIZED_DATA);
        String sdDesc = MappingContext.hasClass(scanner, rawSd) ? rawSd : scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (targetIn != null && !scanner.isAssignableTo(desc, targetIn)) return false;
            if (targetOut != null && !scanner.isAssignableTo(desc, targetOut)) return false;
            boolean hasBaos = false;
            boolean hasBais = false;
            for (DexScanner.FieldInfo f : fields) {
                if ("Ljava/io/ByteArrayOutputStream;".equals(f.typeDesc)) hasBaos = true;
                if ("Ljava/io/ByteArrayInputStream;".equals(f.typeDesc)) hasBais = true;
            }
            return hasBaos && hasBais;
        });
        if (sdDesc != null) {
            ctx.addClass(ClassNames.SERIALIZED_DATA, sdDesc);
            for (DexScanner.FieldInfo f : scanner.getFields(sdDesc)) {
                if (!f.isStatic && "Ljava/io/ByteArrayOutputStream;".equals(f.typeDesc)) {
                    ctx.addField("SerializedData", "outbuf", f.name);
                    break;
                }
            }
            String readInt32 = null;
            String writeInt32 = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(sdDesc)) {
                if (m.isStatic) continue;
                if ("[B".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    ctx.addMethod("SerializedData", "toByteArray", m.name);
                } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 0 && "cleanup".equals(m.name)) {
                    ctx.addMethod("SerializedData", "cleanup", m.name);
                } else if ("I".equals(m.returnDesc) && m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])) {
                    if ("readInt32".equals(m.name) || (readInt32 == null && m.usesString("read int32 error"))) {
                        readInt32 = m.name;
                    }
                } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                    if ("writeInt32".equals(m.name) || (writeInt32 == null && m.usesString("write int32 error"))) {
                        writeInt32 = m.name;
                    }
                }
            }
            if (readInt32 != null) ctx.addMethod("SerializedData", "readInt32", readInt32);
            if (writeInt32 != null) ctx.addMethod("SerializedData", "writeInt32", writeInt32);
        }

        String resolvedIp = inputPeerDesc != null
                ? inputPeerDesc
                : ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
        if (resolvedIp != null) {
            String ipDeser = findTlDeserializeMethod(scanner, resolvedIp);
            if (ipDeser != null) {
                ctx.addMethod("TLRPC$InputPeer", "TLdeserialize", ipDeser);
            }
        }
        String docDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_DOCUMENT);
        if (docDesc != null) {
            String docDeser = findTlDeserializeMethod(scanner, docDesc);
            if (docDeser != null) {
                ctx.addMethod("TLRPC$Document", "TLdeserialize", docDeser);
            }
        }
    }

    private static String findTlDeserializeMethod(DexScanner scanner, String classDesc) {
        if (classDesc == null) return null;
        String fallback = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (!m.isStatic || m.paramDescs.length != 3) continue;
            if (!"I".equals(m.paramDescs[1]) || !"Z".equals(m.paramDescs[2])) continue;
            if (!classDesc.equals(m.returnDesc)) continue;
            if ("TLdeserialize".equals(m.name)) return m.name;
            if (fallback == null) fallback = m.name;
        }
        return fallback;
    }

    private static String resolveMappedTlDesc(MappingContext ctx, Map<String, String> found, String className) {
        if (!ctx.classMap.containsKey(className)) return null;
        String desc = found.get(className);
        if (desc != null) return desc;
        return DexScanner.javaToDesc(ctx.classMap.get(className));
    }

    public static String findNthReadFieldInSerialize(
            DexScanner scanner, String subDesc, String ownerDesc, String typeDesc, int targetIndex) {
        if (subDesc == null || ownerDesc == null || typeDesc == null || targetIndex < 0) return null;
        for (DexScanner.MethodInfo m : scanner.getMethods(subDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1) continue;
            List<String> seen = new ArrayList<>();
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    subDesc, m.name, m.paramDescs, ownerDesc)) {
                if (typeDesc.equals(rf.typeDesc) && !seen.contains(rf.name)) {
                    seen.add(rf.name);
                    if (seen.size() - 1 == targetIndex) {
                        return rf.name;
                    }
                }
            }
        }
        return null;
    }
}
