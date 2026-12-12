package com.magiii.televipnext.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.obfuscate.MappingKeys;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Resolves obfuscated TL constructor IDs, media/story/dialog-sync fields, and copy-forward TL structures.
 */
final class TgnetConstructorMappingResolver {

    private TgnetConstructorMappingResolver() {}

    static String resolveObfuscatedTgnetConstructors(MappingContext ctx, DexScanner scanner, String tlObjectDesc) {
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
        ctorTargets.put(0x9bd2f439, ClassNames.TL_MESSAGES_GET_SPONSORED_MESSAGES);
        ctorTargets.put(0xec210fbf, ClassNames.TL_MESSAGES_GET_SPONSORED_MESSAGES);
        ctorTargets.put(0xb6c8c393, ClassNames.TL_CONTACTS_GET_SPONSORED_PEERS);
        ctorTargets.put(0xdfd14005, ClassNames.TL_MESSAGES_EDIT_MESSAGE);
        ctorTargets.put(0xb106e66c, ClassNames.TL_MESSAGES_EDIT_MESSAGE);
        ctorTargets.put(0x6f02f748, ClassNames.TL_HELP_SAVE_APP_LOG);
        ctorTargets.put(0x277add7e, ClassNames.TL_PHONE_SAVE_CALL_DEBUG);
        ctorTargets.put(0x41248786, ClassNames.TL_PHONE_SAVE_CALL_LOG);
        ctorTargets.put(0xa1405817, ClassNames.TL_MESSAGES_SEND_SCREENSHOT_NOTIFICATION);
        ctorTargets.put(0x8ac1f475, ClassNames.TL_DECRYPTED_MESSAGE_ACTION_SCREENSHOT_MESSAGES);
        ctorTargets.put(0xad0fa15c, ClassNames.TL_MESSAGES_SAVE_DRAFT);
        ctorTargets.put(0x7ff3b806, ClassNames.TL_MESSAGES_SAVE_DRAFT);
        ctorTargets.put(0xbc39e14b, ClassNames.TL_MESSAGES_SAVE_DRAFT);
        ctorTargets.put(0x570d6f6f, ClassNames.TL_ACCOUNT_GET_WEB_PAGE_PREVIEW);
        ctorTargets.put(0x8b68b0cc, ClassNames.TL_ACCOUNT_GET_WEB_PAGE_PREVIEW);
        ctorTargets.put(0x25223e24, ClassNames.TL_ACCOUNT_GET_WEB_PAGE_PREVIEW);
        ctorTargets.put(0x8c9bdf80, ClassNames.TL_ACCOUNT_GET_WEB_PAGE_PREVIEW);
        ctorTargets.put(0x05f58d0f, ClassNames.TL_CONTACTS_SEARCH);
        ctorTargets.put(0x11f812d8, ClassNames.TL_CONTACTS_SEARCH);
        ctorTargets.put(0x2c800be5, ClassNames.TL_CONTACTS_IMPORT_CONTACTS);
        ctorTargets.put(0x6126a43c, ClassNames.TL_MESSAGES_SEARCH_GLOBAL);
        ctorTargets.put(0x4bc6589a, ClassNames.TL_MESSAGES_SEARCH_GLOBAL);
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
        ctorTargets.put(0xe33f5613, ClassNames.TL_MESSAGES_REQUEST_URL_AUTH);
        ctorTargets.put(0x18dd4e92, ClassNames.TL_MESSAGES_ACCEPT_URL_AUTH);
        ctorTargets.put(0xb12c7125, ClassNames.TL_MESSAGES_ACCEPT_URL_AUTH);
        ctorTargets.put(0x3dbc0415, ClassNames.TL_MESSAGES_ACCEPT_ENCRYPTION);
        ctorTargets.put(0x48f1d94c, ClassNames.TL_ENCRYPTED_CHAT_REQUESTED);
        ctorTargets.put(0x62718a82, ClassNames.TL_ENCRYPTED_CHAT_REQUESTED);
        ctorTargets.put(0xc878527e, ClassNames.TL_ENCRYPTED_CHAT_REQUESTED);
        ctorTargets.put(0xc0977421, ClassNames.TL_HELP_GET_PROMO_DATA);
        ctorTargets.put(0x98f6ac75, ClassNames.TL_HELP_PROMO_DATA_EMPTY);
        ctorTargets.put(0x25a71742, ClassNames.TL_CHANNELS_GET_CHANNEL_RECOMMENDATIONS);
        ctorTargets.put(0x83b70d97, ClassNames.TL_CHANNELS_GET_CHANNEL_RECOMMENDATIONS);
        ctorTargets.put(0xa1b70815, ClassNames.TL_BOTS_GET_BOT_RECOMMENDATIONS);
        ctorTargets.put(0xc2510192, ClassNames.TL_BOTS_GET_POPULAR_APP_BOTS);
        ctorTargets.put(0x64ff9fd5, ClassNames.TL_MESSAGES_CHATS);
        ctorTargets.put(0x1991b13b, ClassNames.TL_BOTS_POPULAR_APP_BOTS);
        ctorTargets.put(0x13704a7c, ClassNames.TL_MESSAGES_FORWARD_MESSAGES);
        ctorTargets.put(0x978928ca, ClassNames.TL_MESSAGES_FORWARD_MESSAGES);
        ctorTargets.put(0xd5039208, ClassNames.TL_MESSAGES_FORWARD_MESSAGES);
        ctorTargets.put(0xc0cf7646, ClassNames.TL_MESSAGES_SEND_INLINE_BOT_RESULT);
        ctorTargets.put(0x3ebee86a, ClassNames.TL_MESSAGES_SEND_INLINE_BOT_RESULT);
        ctorTargets.put(0xe58e95d2, ClassNames.TL_MESSAGES_DELETE_MESSAGES);
        ctorTargets.put(0x84c1fd4e, ClassNames.TL_CHANNELS_DELETE_MESSAGES);
        ctorTargets.put(0xe40370a3, ClassNames.TL_UPDATE_EDIT_MESSAGE);
        ctorTargets.put(0xe403abec, ClassNames.TL_UPDATE_EDIT_MESSAGE);
        ctorTargets.put(0x1b3f4df7, ClassNames.TL_UPDATE_EDIT_CHANNEL_MESSAGE);
        ctorTargets.put(0xfef48f62, ClassNames.TL_MESSAGES_SEND_MESSAGE);
        ctorTargets.put(0x545cd15a, ClassNames.TL_MESSAGES_SEND_MESSAGE);
        ctorTargets.put(0x983f9745, ClassNames.TL_MESSAGES_SEND_MESSAGE);
        ctorTargets.put(0xfe05dc9a, ClassNames.TL_MESSAGES_SEND_MESSAGE);
        ctorTargets.put(0x0330e77f, ClassNames.TL_MESSAGES_SEND_MEDIA);
        ctorTargets.put(0x7852834e, ClassNames.TL_MESSAGES_SEND_MEDIA);
        ctorTargets.put(0xac55d9c1, ClassNames.TL_MESSAGES_SEND_MEDIA);
        ctorTargets.put(0xd30d78d4, ClassNames.TL_MESSAGES_SEND_REACTION);
        ctorTargets.put(0x58bbcb50, ClassNames.TL_MESSAGES_SEND_PAID_REACTION);
        ctorTargets.put(0x1bf89d74, ClassNames.TL_MESSAGES_SEND_MULTI_MEDIA);
        ctorTargets.put(0x37b74355, ClassNames.TL_MESSAGES_SEND_MULTI_MEDIA);
        ctorTargets.put(0xcc0110cb, ClassNames.TL_MESSAGES_SEND_MULTI_MEDIA);
        ctorTargets.put(0x725afbbc, ClassNames.TL_CONTACTS_RESOLVE_USERNAME);
        ctorTargets.put(0xf93ccba3, ClassNames.TL_CONTACTS_RESOLVE_USERNAME);
        ctorTargets.put(0x7f077ad9, ClassNames.TL_CONTACTS_RESOLVED_PEER);
        ctorTargets.put(0x4423e6c5, ClassNames.TL_MESSAGES_GET_HISTORY);
        ctorTargets.put(0x416cbc0c, ClassNames.TL_CHANNELS_JOIN_CHANNEL);
        ctorTargets.put(0x24b524c5, ClassNames.TL_CHANNELS_JOIN_CHANNEL);
        ctorTargets.put(0xf35aec28, ClassNames.TL_INPUT_CHANNEL);
        ctorTargets.put(0xa5eec345, ClassNames.TL_MESSAGES_TRANSLATE_TEXT);
        ctorTargets.put(0x33db32f8, ClassNames.TL_MESSAGES_TRANSLATE_RESULT);
        ctorTargets.put(0x1a542004, ClassNames.TL_MESSAGES_TRANSLATE_RICH_MESSAGE);
        ctorTargets.put(0xabbbd346, ClassNames.TL_MESSAGES_SUMMARIZE_TEXT);
        ctorTargets.put(0xdaecc589, ClassNames.TL_MESSAGES_COMPOSE_MESSAGE_WITH_AI);
        ctorTargets.put(0x90d7adfa, ClassNames.TL_COMPOSED_MESSAGE_WITH_AI);
        ctorTargets.put(0x269e9a49, ClassNames.TL_MESSAGES_TRANSCRIBE_AUDIO);
        ctorTargets.put(0xcfb9d957, ClassNames.TL_MESSAGES_TRANSCRIBED_AUDIO);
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
        ctorTargets.put(0x9c974fdf, ClassNames.TL_UPDATE_READ_HISTORY_INBOX);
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
        ctorTargets.put(0x2ad93719, ClassNames.TL_MESSAGES_DIALOG_FILTERS);
        ctorTargets.put(0x363293ae, ClassNames.TL_DIALOG_FILTER_DEFAULT);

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
        final String TL_USER_FULL_OLD_KEY = "_TL_userFull_old";
        final String TL_PHOTO_KEY = "_TL_photo";
        final String TL_REPLY_HEADER_NEW_KEY = "_TL_messageReplyHeader_new";
        final String TL_REPLY_HEADER_OLD_KEY = "_TL_messageReplyHeader_old";
        final String TL_INPUT_USER_KEY = "_TL_inputUser";
        ctorTargets.put(0x59511722, PEER_USER_KEY);
        ctorTargets.put(0x36c6019a, PEER_CHAT_KEY);
        ctorTargets.put(0xa2a5371e, PEER_CHANNEL_KEY);
        ctorTargets.put(0xdde8a54c, INPUT_PEER_USER_KEY);
        ctorTargets.put(0x35a95cb9, INPUT_PEER_CHAT_KEY);
        ctorTargets.put(0xd58a08c6, TL_DIALOG_KEY);
        ctorTargets.put(0xfc89f7f3, TL_DIALOG_KEY);
        ctorTargets.put(0x15ba6c40, TL_MESSAGES_DIALOGS_KEY);
        ctorTargets.put(0x2dfdd993, TL_MESSAGES_DIALOGS_KEY);
        ctorTargets.put(0x71e094f3, TL_MESSAGES_DIALOGS_KEY);
        ctorTargets.put(0xd1747044, TL_MESSAGES_DIALOGS_KEY);
        ctorTargets.put(0xc4c4dd40, TL_CHANNEL_FULL_KEY);
        ctorTargets.put(0x8fd4c4d8, ClassNames.TLRPC_TL_DOCUMENT);
        ctorTargets.put(0x12c774ad, TL_USER_FULL_134_KEY);
        ctorTargets.put(0xb90c2afd, TL_USER_FULL_132_KEY);
        ctorTargets.put(0xa02bc13e, TL_USER_FULL_OLD_KEY);
        ctorTargets.put(0xcc997720, TL_USER_FULL_OLD_KEY);
        ctorTargets.put(0x262135a4, TL_USER_FULL_OLD_KEY);
        ctorTargets.put(0xfb197a65, TL_PHOTO_KEY);
        ctorTargets.put(0x75c78e60, ClassNames.TLRPC_TL_PHOTO_SIZE);
        ctorTargets.put(0xfa3efb95, ClassNames.TLRPC_TL_PHOTO_SIZE_PROGRESSIVE);
        ctorTargets.put(0xb4073647, ClassNames.TLRPC_TL_USERNAME);
        ctorTargets.put(0xddb5ab75, TL_REPLY_HEADER_NEW_KEY);
        ctorTargets.put(0xafbc09db, TL_REPLY_HEADER_OLD_KEY);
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
        ctorTargets.put(0x9852f9c6, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO);
        ctorTargets.put(0x11b58939, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_ANIMATED);
        ctorTargets.put(0x6319d612, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_STICKER);
        ctorTargets.put(0xfd149899, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_CUSTOM_EMOJI);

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
            String chatsField = MappingContext.hasFieldNamed(scanner, resolvedPeerDesc, "chats")
                    ? "chats"
                    : findNthReadFieldInSerialize(scanner, resolvedPeerDesc, resolvedPeerDesc, "Ljava/util/ArrayList;", 0);
            if (chatsField != null) {
                ctx.addField("TL_contacts_resolvedPeer", "chats", chatsField);
            }
        }
        String getHistoryDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_GET_HISTORY)
                ? found.get(ClassNames.TL_MESSAGES_GET_HISTORY) : null;
        if (getHistoryDesc != null) {
            if (inputPeerDesc != null) {
                String peerField = MappingContext.hasFieldNamed(scanner, getHistoryDesc, "peer")
                        ? "peer"
                        : scanner.findSingleField(getHistoryDesc, false, inputPeerDesc);
                if (peerField != null) {
                    ctx.addField("TL_messages_getHistory", "peer", peerField);
                }
            }
            String limitField = MappingContext.hasFieldNamed(scanner, getHistoryDesc, "limit")
                    ? "limit"
                    : findNthReadFieldInSerialize(scanner, getHistoryDesc, getHistoryDesc, "I", 3);
            if (limitField != null) {
                ctx.addField("TL_messages_getHistory", "limit", limitField);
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
            resolveReadPeerField(ctx, scanner, found.get(ClassNames.TL_MESSAGES_READ_DISCUSSION), "TLRPC$TL_messages_readDiscussion");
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
        if (ctx.classMap.containsKey(ClassNames.TL_STORIES_READ_STORIES)) {
            resolveReadPeerField(ctx, scanner, found.get(ClassNames.TL_STORIES_READ_STORIES), "TL_stories$TL_stories_readStories");
        }
        if (ctx.classMap.containsKey(ClassNames.TL_STORIES_INCREMENT_STORY_VIEWS)) {
            resolveReadPeerField(ctx, scanner, found.get(ClassNames.TL_STORIES_INCREMENT_STORY_VIEWS), "TL_stories$TL_stories_incrementStoryViews");
        }
        String statusOnlineDesc = ctx.classMap.containsKey(ClassNames.TL_USER_STATUS_ONLINE)
                ? found.get(ClassNames.TL_USER_STATUS_ONLINE) : null;
        if (statusOnlineDesc != null) {
            String userStatusBase = findTlBaseClass(scanner, statusOnlineDesc, tlObjectDesc);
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
            if (!MappingContext.hasFieldNamed(scanner, tlEditDesc, "message")) {
                String msgStr = scanner.findSingleField(tlEditDesc, false, "Ljava/lang/String;");
                if (msgStr != null) ctx.addField("TLRPC$TL_messages_editMessage", "message", msgStr);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlEditDesc, "peer") || !MappingContext.hasFieldNamed(scanner, tlEditDesc, "id")) {
                String resolvedInputPeerDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
                for (DexScanner.MethodInfo m : scanner.getMethods(tlEditDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && m.getInsnsSize() > 80) {
                        boolean seenPeer = false;
                        String peerFld = null;
                        String idFld = null;
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(tlEditDesc, m.name, m.paramDescs, tlEditDesc)) {
                            if (!seenPeer && resolvedInputPeerDesc.equals(rf.typeDesc)) {
                                seenPeer = true;
                                peerFld = rf.name;
                            } else if (seenPeer && idFld == null && "I".equals(rf.typeDesc)) {
                                idFld = rf.name;
                                break;
                            }
                        }
                        if (peerFld != null) ctx.addField("TLRPC$TL_messages_editMessage", "peer", peerFld);
                        if (idFld != null) ctx.addField("TLRPC$TL_messages_editMessage", "id", idFld);
                        break;
                    }
                }
            }
        }

        String msgDescResolved = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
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
            resolveDialogSyncFields(ctx, scanner, dialogSubDesc, dialogBase, targetMatchedCtor.get(TL_DIALOG_KEY));
        }
        resolveDialogSyncContainersAndUpdates(
                ctx, scanner, tlObjectDesc, found, peerDesc,
                resolvedInputPeerForSend, inputChannelBaseDesc, dialogBase,
                TL_MESSAGES_DIALOGS_KEY, TL_CHANNEL_FULL_KEY);
        String tlDocSubDesc = found.get(ClassNames.TLRPC_TL_DOCUMENT);
        String docBase = findTlBaseClass(scanner, tlDocSubDesc, tlObjectDesc);
        if (docBase != null) {
            ctx.addClass(ClassNames.TLRPC_DOCUMENT, docBase);
        }

        String userFullSubDesc = found.get(TL_USER_FULL_134_KEY);
        if (userFullSubDesc == null) userFullSubDesc = found.get(TL_USER_FULL_132_KEY);
        if (userFullSubDesc == null) userFullSubDesc = found.get(TL_USER_FULL_OLD_KEY);
        String replyHeaderSubDesc = found.get(TL_REPLY_HEADER_NEW_KEY);
        if (replyHeaderSubDesc == null) replyHeaderSubDesc = found.get(TL_REPLY_HEADER_OLD_KEY);
        resolveCopyForwardTlFields(
                ctx, scanner, tlObjectDesc, found,
                userFullSubDesc, found.get(TL_PHOTO_KEY), tlDocSubDesc, docBase,
                replyHeaderSubDesc, found.get(TL_INPUT_USER_KEY));

        resolveObfuscatedMediaFields(ctx, scanner, tlObjectDesc);

        return found.get(ClassNames.TL_MESSAGES_GET_SPONSORED_MESSAGES);
    }

    private static void resolveCopyForwardTlFields(
            MappingContext ctx,
            DexScanner scanner,
            String tlObjectDesc,
            Map<String, String> found,
            String userFullSubDesc,
            String photoSubDesc,
            String tlDocSubDesc,
            String docBase,
            String replyHeaderSubDesc,
            String inputUserSubDesc) {
        // 1. TLRPC$UserFull + noforwards_my_enabled / noforwards_peer_enabled
        String userFullBase = findTlBaseClass(scanner, userFullSubDesc, tlObjectDesc);
        if (userFullBase != null) {
            ctx.addClass(ClassNames.TLRPC_USER_FULL, userFullBase);
            if (!MappingContext.hasFieldNamed(scanner, userFullBase, "noforwards_peer_enabled")) {
                resolveUserFullNoForwardsFields(ctx, scanner, userFullSubDesc, userFullBase);
            }
        }

        // 2. TLRPC$Photo (id, access_hash, sizes)
        String photoBase = findTlBaseClass(scanner, photoSubDesc, tlObjectDesc);
        if (photoBase != null) {
            ctx.addClass(ClassNames.TLRPC_PHOTO, photoBase);
            if (!MappingContext.hasFieldNamed(scanner, photoBase, "sizes")) {
                List<String> longs = collectDistinctReadFieldsInSerialize(scanner, photoSubDesc, photoBase, "J");
                if (longs.size() >= 2) {
                    ctx.addField("TLRPC$Photo", "id", longs.get(0));
                    ctx.addField("TLRPC$Photo", "access_hash", longs.get(1));
                }
                List<String> lists = collectDistinctReadFieldsInSerialize(scanner, photoSubDesc, photoBase, "Ljava/util/ArrayList;");
                if (!lists.isEmpty()) {
                    ctx.addField("TLRPC$Photo", "sizes", lists.get(0));
                }
            }
        }

        // 3. TLRPC$PhotoSize (w, h, size) & TL_photoSizeProgressive (sizes)
        String tlPhotoSizeDesc = found.get(ClassNames.TLRPC_TL_PHOTO_SIZE);
        String photoSizeBase = findTlBaseClass(scanner, tlPhotoSizeDesc, tlObjectDesc);
        if (photoSizeBase != null) {
            ctx.addClass(ClassNames.TLRPC_PHOTO_SIZE, photoSizeBase);
            if (!MappingContext.hasFieldNamed(scanner, photoSizeBase, "size")) {
                List<String> ints = collectDistinctReadFieldsInSerialize(scanner, tlPhotoSizeDesc, photoSizeBase, "I");
                if (ints.size() >= 3) {
                    ctx.addField("TLRPC$PhotoSize", "w", ints.get(0));
                    ctx.addField("TLRPC$PhotoSize", "h", ints.get(1));
                    ctx.addField("TLRPC$PhotoSize", "size", ints.get(2));
                }
            }
        }
        String progDesc = found.get(ClassNames.TLRPC_TL_PHOTO_SIZE_PROGRESSIVE);
        if (progDesc != null && !MappingContext.hasFieldNamed(scanner, progDesc, "sizes")) {
            String progSizes = scanner.findSingleField(progDesc, false, "Ljava/util/ArrayList;");
            if (progSizes != null) {
                ctx.addField("TLRPC$TL_photoSizeProgressive", "sizes", progSizes);
            }
        }

        // 4. TLRPC$Document (id, access_hash, size)
        if (docBase != null && tlDocSubDesc != null && !MappingContext.hasFieldNamed(scanner, docBase, "size")) {
            List<String> longs = collectDistinctReadFieldsInSerialize(scanner, tlDocSubDesc, docBase, "J");
            if (longs.size() >= 3) {
                ctx.addField("TLRPC$Document", "id", longs.get(0));
                ctx.addField("TLRPC$Document", "access_hash", longs.get(1));
                ctx.addField("TLRPC$Document", "size", longs.get(2));
            }
        }

        // 5. TLRPC$TL_username (active, username)
        String usernameDesc = found.get(ClassNames.TLRPC_TL_USERNAME);
        if (usernameDesc != null && !MappingContext.hasFieldNamed(scanner, usernameDesc, "username")) {
            String uStr = scanner.findSingleField(usernameDesc, false, "Ljava/lang/String;");
            if (uStr != null) {
                ctx.addField("TLRPC$TL_username", "username", uStr);
            }
            List<String> bools = collectDistinctReadFieldsInSerialize(scanner, usernameDesc, usernameDesc, "Z");
            if (bools.size() >= 2) {
                ctx.addField("TLRPC$TL_username", "active", bools.get(1));
            }
        }

        // 6. TLRPC$MessageReplyHeader (forum_topic, reply_to_msg_id, reply_to_top_id) + TLRPC$Message#reply_to
        String replyHeaderBase = findTlBaseClass(scanner, replyHeaderSubDesc, tlObjectDesc);
        if (replyHeaderBase == null && replyHeaderSubDesc != null) {
            replyHeaderBase = replyHeaderSubDesc;
        }
        if (replyHeaderBase != null) {
            ctx.addClass(ClassNames.TLRPC_MESSAGE_REPLY_HEADER, replyHeaderBase);
            String msgDescResolved = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
            if (msgDescResolved != null && !MappingContext.hasFieldNamed(scanner, msgDescResolved, "reply_to")) {
                String replyToField = scanner.findSingleField(msgDescResolved, false, replyHeaderBase);
                if (replyToField != null) {
                    ctx.addField("TLRPC$Message", "reply_to", replyToField);
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, replyHeaderBase, "reply_to_msg_id")) {
                for (DexScanner.MethodInfo m : scanner.getMethods(replyHeaderSubDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && "Z".equals(m.paramDescs[1]) && m.getInsnsSize() > 30) {
                        List<String> bools = new ArrayList<>();
                        List<String> ints = new ArrayList<>();
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                replyHeaderSubDesc, m.name, m.paramDescs, replyHeaderBase)) {
                            if ("Z".equals(wf.typeDesc) && !bools.contains(wf.name)) {
                                bools.add(wf.name);
                            } else if ("I".equals(wf.typeDesc) && !ints.contains(wf.name)) {
                                ints.add(wf.name);
                            }
                        }
                        if (bools.size() >= 2) {
                            ctx.addField("TLRPC$MessageReplyHeader", "forum_topic", bools.get(1));
                        }
                        if (ints.size() >= 3) {
                            ctx.addField("TLRPC$MessageReplyHeader", "reply_to_msg_id", ints.get(1));
                            ctx.addField("TLRPC$MessageReplyHeader", "reply_to_top_id", ints.get(2));
                        }
                        break;
                    }
                }
            }
        }

        // 7. TLRPC$InputUser (user_id, access_hash)
        String inputUserSelfDesc = found.get(ClassNames.TLRPC_TL_INPUT_USER_SELF);
        String inputUserBase = findTlBaseClass(scanner, inputUserSelfDesc, tlObjectDesc);
        if (inputUserBase == null) {
            inputUserBase = findTlBaseClass(scanner, inputUserSubDesc, tlObjectDesc);
        }
        if (inputUserBase != null) {
            ctx.addClass(ClassNames.TLRPC_INPUT_USER, inputUserBase);
            if (!MappingContext.hasFieldNamed(scanner, inputUserBase, "access_hash") && inputUserSubDesc != null) {
                List<String> longs = collectDistinctReadFieldsInSerialize(scanner, inputUserSubDesc, inputUserBase, "J");
                if (longs.size() >= 2) {
                    ctx.addField("TLRPC$InputUser", "user_id", longs.get(0));
                    ctx.addField("TLRPC$InputUser", "access_hash", longs.get(1));
                }
            }
        }

        // 8. TLRPC$MessageEntity (offset, length, url) & TL_inputMessageEntityMentionName (user_id)
        String entityBoldDesc = found.get(ClassNames.TLRPC_TL_MESSAGE_ENTITY_BOLD);
        String entityTextUrlDesc = found.get(ClassNames.TLRPC_TL_MESSAGE_ENTITY_TEXT_URL);
        String entityMentionDesc = found.get(ClassNames.TLRPC_TL_INPUT_MESSAGE_ENTITY_MENTION_NAME);
        String entityBase = findTlBaseClass(scanner, entityBoldDesc, tlObjectDesc);
        if (entityBase == null) entityBase = findTlBaseClass(scanner, entityTextUrlDesc, tlObjectDesc);
        if (entityBase != null) {
            ctx.addClass(ClassNames.TLRPC_MESSAGE_ENTITY, entityBase);
            if (!MappingContext.hasFieldNamed(scanner, entityBase, "offset")) {
                String probe = entityBoldDesc != null ? entityBoldDesc : entityTextUrlDesc;
                List<String> ints = collectDistinctReadFieldsInSerialize(scanner, probe, entityBase, "I");
                if (ints.size() >= 2) {
                    ctx.addField("TLRPC$MessageEntity", "offset", ints.get(0));
                    ctx.addField("TLRPC$MessageEntity", "length", ints.get(1));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, entityBase, "url") && entityTextUrlDesc != null) {
                List<String> strs = collectDistinctReadFieldsInSerialize(
                        scanner, entityTextUrlDesc, entityBase, "Ljava/lang/String;");
                if (!strs.isEmpty()) {
                    ctx.addField("TLRPC$MessageEntity", "url", strs.get(0));
                }
            }
        }
        if (entityMentionDesc != null && inputUserBase != null
                && !MappingContext.hasFieldNamed(scanner, entityMentionDesc, "user_id")) {
            String uidField = scanner.findSingleField(entityMentionDesc, false, inputUserBase);
            if (uidField != null) {
                ctx.addField("TLRPC$TL_inputMessageEntityMentionName", "user_id", uidField);
            }
        }

        // 9. TLRPC$DocumentAttribute (round_message, voice)
        String attrVideoDesc = found.get(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO);
        String attrAudioDesc = found.get(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO);
        String attrBase = findTlBaseClass(scanner, attrVideoDesc, tlObjectDesc);
        if (attrBase == null) attrBase = findTlBaseClass(scanner, attrAudioDesc, tlObjectDesc);
        if (attrBase != null) {
            if (!MappingContext.hasFieldNamed(scanner, attrBase, "round_message") && attrVideoDesc != null) {
                List<String> vBools = collectDistinctReadFieldsInSerialize(scanner, attrVideoDesc, attrBase, "Z");
                if (!vBools.isEmpty()) {
                    ctx.addField("TLRPC$DocumentAttribute", "round_message", vBools.get(0));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, attrBase, "voice") && attrAudioDesc != null) {
                List<String> aBools = collectDistinctReadFieldsInSerialize(scanner, attrAudioDesc, attrBase, "Z");
                if (!aBools.isEmpty()) {
                    ctx.addField("TLRPC$DocumentAttribute", "voice", aBools.get(0));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, attrBase, "duration") && attrVideoDesc != null) {
                List<String> durs = collectDistinctReadFieldsInSerialize(scanner, attrVideoDesc, attrBase, "D");
                if (!durs.isEmpty()) {
                    ctx.addField("TLRPC$DocumentAttribute", "duration", durs.get(0));
                }
            }
        }

        // 10. Translate TL request/response & TL_error fields (for R8 tgnetObfuscated clients)
        String inputPeerBase = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
        String tlTranslateDesc = found.get(ClassNames.TL_MESSAGES_TRANSLATE_TEXT);
        if (tlTranslateDesc != null) {
            if (inputPeerBase != null && !MappingContext.hasFieldNamed(scanner, tlTranslateDesc, "peer")) {
                String peerF = scanner.findSingleField(tlTranslateDesc, false, inputPeerBase);
                if (peerF != null) ctx.addField("TL_messages_translateText", "peer", peerF);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlTranslateDesc, "id")
                    || !MappingContext.hasFieldNamed(scanner, tlTranslateDesc, "text")) {
                List<String> lists = collectDistinctReadFieldsInSerialize(
                        scanner, tlTranslateDesc, tlTranslateDesc, "Ljava/util/ArrayList;");
                if (lists.size() >= 2) {
                    if (!MappingContext.hasFieldNamed(scanner, tlTranslateDesc, "id")) {
                        ctx.addField("TL_messages_translateText", "id", lists.get(0));
                    }
                    if (!MappingContext.hasFieldNamed(scanner, tlTranslateDesc, "text")) {
                        ctx.addField("TL_messages_translateText", "text", lists.get(1));
                    }
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, tlTranslateDesc, "to_lang")) {
                List<String> strs = collectDistinctReadFieldsInSerialize(
                        scanner, tlTranslateDesc, tlTranslateDesc, "Ljava/lang/String;");
                if (!strs.isEmpty()) ctx.addField("TL_messages_translateText", "to_lang", strs.get(0));
            }
        }

        String tlTranslateRichDesc = found.get(ClassNames.TL_MESSAGES_TRANSLATE_RICH_MESSAGE);
        if (tlTranslateRichDesc != null) {
            if (inputPeerBase != null && !MappingContext.hasFieldNamed(scanner, tlTranslateRichDesc, "peer")) {
                String peerF = scanner.findSingleField(tlTranslateRichDesc, false, inputPeerBase);
                if (peerF != null) ctx.addField("TL_messages_translateRichMessage", "peer", peerF);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlTranslateRichDesc, "id")
                    || !MappingContext.hasFieldNamed(scanner, tlTranslateRichDesc, "text")) {
                List<String> lists = collectDistinctReadFieldsInSerialize(
                        scanner, tlTranslateRichDesc, tlTranslateRichDesc, "Ljava/util/ArrayList;");
                if (lists.size() >= 2) {
                    if (!MappingContext.hasFieldNamed(scanner, tlTranslateRichDesc, "id")) {
                        ctx.addField("TL_messages_translateRichMessage", "id", lists.get(0));
                    }
                    if (!MappingContext.hasFieldNamed(scanner, tlTranslateRichDesc, "text")) {
                        ctx.addField("TL_messages_translateRichMessage", "text", lists.get(1));
                    }
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, tlTranslateRichDesc, "to_lang")) {
                List<String> strs = collectDistinctReadFieldsInSerialize(
                        scanner, tlTranslateRichDesc, tlTranslateRichDesc, "Ljava/lang/String;");
                if (!strs.isEmpty()) ctx.addField("TL_messages_translateRichMessage", "to_lang", strs.get(0));
            }
        }

        String tlTweDesc = found.get(ClassNames.TL_TEXT_WITH_ENTITIES);
        if (tlTweDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, tlTweDesc, "text")) {
                String f = scanner.findSingleField(tlTweDesc, false, "Ljava/lang/String;");
                if (f != null) ctx.addField("TL_textWithEntities", "text", f);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlTweDesc, "entities")) {
                String f = scanner.findSingleField(tlTweDesc, false, "Ljava/util/ArrayList;");
                if (f != null) ctx.addField("TL_textWithEntities", "entities", f);
            }
        }

        String tlTrResDesc = found.get(ClassNames.TL_MESSAGES_TRANSLATE_RESULT);
        if (tlTrResDesc != null && !MappingContext.hasFieldNamed(scanner, tlTrResDesc, "result")) {
            String f = scanner.findSingleField(tlTrResDesc, false, "Ljava/util/ArrayList;");
            if (f != null) ctx.addField("TL_messages_translateResult", "result", f);
        }

        String tlErrDesc = found.get(ClassNames.TL_ERROR);
        if (tlErrDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, tlErrDesc, "code")) {
                String f = scanner.findSingleField(tlErrDesc, false, "I");
                if (f != null) ctx.addField("TL_error", "code", f);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlErrDesc, "text")) {
                String f = scanner.findSingleField(tlErrDesc, false, "Ljava/lang/String;");
                if (f != null) ctx.addField("TL_error", "text", f);
            }
        }

        // 11. Layer 225 Native AI TL classes (TL_messages_summarizeText & composeMessageWithAI)
        String tlSumDesc = found.get(ClassNames.TL_MESSAGES_SUMMARIZE_TEXT);
        if (tlSumDesc != null) {
            if (inputPeerBase != null && !MappingContext.hasFieldNamed(scanner, tlSumDesc, "peer")) {
                String f = scanner.findSingleField(tlSumDesc, false, inputPeerBase);
                if (f != null) ctx.addField("TL_messages_summarizeText", "peer", f);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlSumDesc, "id")) {
                List<String> ints = collectDistinctReadFieldsInSerialize(scanner, tlSumDesc, tlSumDesc, "I");
                if (ints.size() >= 2) ctx.addField("TL_messages_summarizeText", "id", ints.get(1));
                else if (ints.size() == 1) ctx.addField("TL_messages_summarizeText", "id", ints.get(0));
            }
            if (!MappingContext.hasFieldNamed(scanner, tlSumDesc, "to_lang")
                    || !MappingContext.hasFieldNamed(scanner, tlSumDesc, "tone")) {
                List<String> strs = collectDistinctReadFieldsInSerialize(
                        scanner, tlSumDesc, tlSumDesc, "Ljava/lang/String;");
                if (strs.size() >= 1 && !MappingContext.hasFieldNamed(scanner, tlSumDesc, "to_lang")) {
                    ctx.addField("TL_messages_summarizeText", "to_lang", strs.get(0));
                }
                if (strs.size() >= 2 && !MappingContext.hasFieldNamed(scanner, tlSumDesc, "tone")) {
                    ctx.addField("TL_messages_summarizeText", "tone", strs.get(1));
                }
            }
        }

        String tlCompDesc = found.get(ClassNames.TL_MESSAGES_COMPOSE_MESSAGE_WITH_AI);
        if (tlCompDesc != null) {
            if (tlTweDesc != null && !MappingContext.hasFieldNamed(scanner, tlCompDesc, "text")) {
                String f = scanner.findSingleField(tlCompDesc, false, tlTweDesc);
                if (f != null) ctx.addField("TL_messages_composeMessageWithAI", "text", f);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlCompDesc, "proofread")
                    || !MappingContext.hasFieldNamed(scanner, tlCompDesc, "emojify")) {
                List<String> bools = collectDistinctReadFieldsInSerialize(scanner, tlCompDesc, tlCompDesc, "Z");
                if (bools.size() >= 1 && !MappingContext.hasFieldNamed(scanner, tlCompDesc, "proofread")) {
                    ctx.addField("TL_messages_composeMessageWithAI", "proofread", bools.get(0));
                }
                if (bools.size() >= 2 && !MappingContext.hasFieldNamed(scanner, tlCompDesc, "emojify")) {
                    ctx.addField("TL_messages_composeMessageWithAI", "emojify", bools.get(1));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, tlCompDesc, "translate_to_lang")
                    || !MappingContext.hasFieldNamed(scanner, tlCompDesc, "tone")) {
                List<String> strs = collectDistinctReadFieldsInSerialize(
                        scanner, tlCompDesc, tlCompDesc, "Ljava/lang/String;");
                if (strs.size() >= 1 && !MappingContext.hasFieldNamed(scanner, tlCompDesc, "translate_to_lang")) {
                    ctx.addField("TL_messages_composeMessageWithAI", "translate_to_lang", strs.get(0));
                }
                if (strs.size() >= 2 && !MappingContext.hasFieldNamed(scanner, tlCompDesc, "tone")) {
                    ctx.addField("TL_messages_composeMessageWithAI", "tone", strs.get(1));
                } else if (!MappingContext.hasFieldNamed(scanner, tlCompDesc, "tone")) {
                    // Layer 225+ (Telegram 13.4.6+): tone is TL_aicompose$InputAiComposeTone object
                    String toneCandidate = null;
                    int objCount = 0;
                    for (DexScanner.FieldInfo fi : scanner.getFields(tlCompDesc)) {
                        if (fi.isStatic || fi.typeDesc == null || !fi.typeDesc.startsWith("L")) continue;
                        if ("Ljava/lang/String;".equals(fi.typeDesc)) continue;
                        if (tlTweDesc != null && tlTweDesc.equals(fi.typeDesc)) continue;
                        toneCandidate = fi.name;
                        objCount++;
                    }
                    if (objCount == 1 && toneCandidate != null) {
                        ctx.addField("TL_messages_composeMessageWithAI", "tone", toneCandidate);
                    }
                }
            }
        }

        String tlCompedDesc = found.get(ClassNames.TL_COMPOSED_MESSAGE_WITH_AI);
        if (tlCompedDesc != null && tlTweDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, tlCompedDesc, "result_text")) {
                List<String> twes = collectDistinctReadFieldsInSerialize(
                        scanner, tlCompedDesc, tlCompedDesc, tlTweDesc);
                if (!twes.isEmpty()) {
                    ctx.addField("TL_composedMessageWithAI", "result_text", twes.get(0));
                } else {
                    String single = scanner.findSingleField(tlCompedDesc, false, tlTweDesc);
                    if (single != null) ctx.addField("TL_composedMessageWithAI", "result_text", single);
                }
            }
        }

        // 12. Voice Transcription TL classes (TL_messages_transcribeAudio & transcribedAudio)
        String tlTransReqDesc = found.get(ClassNames.TL_MESSAGES_TRANSCRIBE_AUDIO);
        if (tlTransReqDesc != null) {
            if (inputPeerBase != null && !MappingContext.hasFieldNamed(scanner, tlTransReqDesc, "peer")) {
                String f = scanner.findSingleField(tlTransReqDesc, false, inputPeerBase);
                if (f != null) ctx.addField("TL_messages_transcribeAudio", "peer", f);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlTransReqDesc, "msg_id")) {
                String f = scanner.findSingleField(tlTransReqDesc, false, "I");
                if (f != null) ctx.addField("TL_messages_transcribeAudio", "msg_id", f);
            }
        }

        String tlTransRespDesc = found.get(ClassNames.TL_MESSAGES_TRANSCRIBED_AUDIO);
        if (tlTransRespDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, tlTransRespDesc, "flags")) {
                String f = scanner.findSingleField(tlTransRespDesc, false, "I");
                if (f != null) ctx.addField("TL_messages_transcribedAudio", "flags", f);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlTransRespDesc, "pending")) {
                String f = scanner.findSingleField(tlTransRespDesc, false, "Z");
                if (f != null) ctx.addField("TL_messages_transcribedAudio", "pending", f);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlTransRespDesc, "transcription_id")) {
                String f = scanner.findSingleField(tlTransRespDesc, false, "J");
                if (f != null) ctx.addField("TL_messages_transcribedAudio", "transcription_id", f);
            }
            if (!MappingContext.hasFieldNamed(scanner, tlTransRespDesc, "text")) {
                String f = scanner.findSingleField(tlTransRespDesc, false, "Ljava/lang/String;");
                if (f != null) ctx.addField("TL_messages_transcribedAudio", "text", f);
            }
        }
    }

    private static void resolveUserFullNoForwardsFields(
            MappingContext ctx, DexScanner scanner, String userFullSubDesc, String userFullBase) {
        if (userFullSubDesc == null || userFullBase == null) return;
        for (DexScanner.MethodInfo m : scanner.getMethods(userFullSubDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2
                    || !"Z".equals(m.paramDescs[1]) || m.getInsnsSize() < 150) {
                continue;
            }
            int intWritesSeen = 0;
            String firstIntName = null;
            List<String> boolsAfterFlags2 = new ArrayList<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    userFullSubDesc, m.name, m.paramDescs, userFullBase)) {
                if ("I".equals(wf.typeDesc)) {
                    if (firstIntName == null) {
                        firstIntName = wf.name;
                        intWritesSeen = 1;
                    } else if (!wf.name.equals(firstIntName) && intWritesSeen == 1) {
                        intWritesSeen = 2;
                    }
                } else if (intWritesSeen == 2 && "Z".equals(wf.typeDesc)
                        && !boolsAfterFlags2.contains(wf.name)) {
                    boolsAfterFlags2.add(wf.name);
                } else if (intWritesSeen == 2 && "J".equals(wf.typeDesc)) {
                    // id:J marks the end of the flags2 boolean block
                    break;
                }
            }
            // flags2 booleans in MTProto TL_userFull wire order:
            // [0]=sponsored_enabled, [1]=can_view_revenue, [2]=bot_can_manage_emoji_status,
            // [3]=display_gifts_button, [4]=noforwards_my_enabled, [5]=noforwards_peer_enabled
            if (boolsAfterFlags2.size() >= 6) {
                ctx.addField("TLRPC$UserFull", "noforwards_my_enabled", boolsAfterFlags2.get(4));
                ctx.addField("TLRPC$UserFull", "noforwards_peer_enabled", boolsAfterFlags2.get(5));
                return;
            }
        }
    }

    private static void resolveDialogSyncFields(
            MappingContext ctx,
            DexScanner scanner,
            String dialogSubDesc,
            String dialogBase,
            Integer matchedCtor) {
        if (dialogSubDesc == null || dialogBase == null) return;
        if (!MappingContext.hasFieldNamed(scanner, dialogBase, "pinned")
                || !MappingContext.hasFieldNamed(scanner, dialogBase, "unread_mark")) {
            List<String> bools = collectDistinctReadFieldsInSerialize(scanner, dialogSubDesc, dialogBase, "Z");
            // MTProto TL_dialog wire order: [0]=pinned (flag 4), [1]=unread_mark (flag 8)
            if (bools.size() >= 2) {
                ctx.addField("TLRPC$Dialog", "pinned", bools.get(0));
                ctx.addField("TLRPC$Dialog", "unread_mark", bools.get(1));
            }
        }
        if (MappingContext.hasFieldNamed(scanner, dialogBase, "read_inbox_max_id")
                && MappingContext.hasFieldNamed(scanner, dialogBase, "read_outbox_max_id")
                && MappingContext.hasFieldNamed(scanner, dialogBase, "unread_count")
                && MappingContext.hasFieldNamed(scanner, dialogBase, "top_message")) {
            return;
        }
        List<String> ints = collectDistinctReadFieldsInSerialize(scanner, dialogSubDesc, dialogBase, "I");
        // MTProto TL_dialog wire order:
        // [0]=flags, [1]=top_message, [2]=read_inbox_max_id, [3]=read_outbox_max_id,
        // [4]=unread_count, [5]=unread_mentions_count, [6]=unread_reactions_count,
        // [7]=unread_poll_votes_count (layer 223+, ctor 0xfc89f7f3)
        if (ints.size() >= 7) {
            ctx.addField("TLRPC$Dialog", "top_message", ints.get(1));
            ctx.addField("TLRPC$Dialog", "read_inbox_max_id", ints.get(2));
            ctx.addField("TLRPC$Dialog", "read_outbox_max_id", ints.get(3));
            ctx.addField("TLRPC$Dialog", "unread_count", ints.get(4));
            ctx.addField("TLRPC$Dialog", "unread_mentions_count", ints.get(5));
            ctx.addField("TLRPC$Dialog", "unread_reactions_count", ints.get(6));
            if (matchedCtor != null && matchedCtor == 0xfc89f7f3 && ints.size() >= 8) {
                ctx.addField("TLRPC$Dialog", "unread_poll_votes_count", ints.get(7));
            }
        }
    }

    private static void resolveDialogSyncContainersAndUpdates(
            MappingContext ctx,
            DexScanner scanner,
            String tlObjectDesc,
            Map<String, String> found,
            String peerDesc,
            String inputPeerDesc,
            String inputChannelBaseDesc,
            String dialogBase,
            String tlMessagesDialogsKey,
            String tlChannelFullKey) {
        // 1. TLRPC$messages_Dialogs (dialogs, messages)
        String dlgsSubDesc = found.get(tlMessagesDialogsKey);
        String dlgsBase = findTlBaseClass(scanner, dlgsSubDesc, tlObjectDesc);
        if (dlgsBase != null) {
            ctx.addClass(ClassNames.TL_MESSAGES_DIALOGS, dlgsBase);
            if (!MappingContext.hasFieldNamed(scanner, dlgsBase, "dialogs")
                    || !MappingContext.hasFieldNamed(scanner, dlgsBase, "messages")) {
                List<String> lists = collectDistinctReadFieldsInSerialize(
                        scanner, dlgsSubDesc, dlgsBase, "Ljava/util/ArrayList;");
                if (lists.size() >= 2) {
                    ctx.addField("TLRPC$messages_Dialogs", "dialogs", lists.get(0));
                    ctx.addField("TLRPC$messages_Dialogs", "messages", lists.get(1));
                }
            }
        }

        // 2. TLRPC$TL_messages_peerDialogs (dialogs, messages)
        String peerDlgsDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_PEER_DIALOGS)
                ? found.get(ClassNames.TL_MESSAGES_PEER_DIALOGS) : null;
        if (peerDlgsDesc != null && (!MappingContext.hasFieldNamed(scanner, peerDlgsDesc, "dialogs")
                || !MappingContext.hasFieldNamed(scanner, peerDlgsDesc, "messages"))) {
            List<String> lists = collectDistinctReadFieldsInSerialize(
                    scanner, peerDlgsDesc, peerDlgsDesc, "Ljava/util/ArrayList;");
            if (lists.size() >= 2) {
                ctx.addField("TLRPC$TL_messages_peerDialogs", "dialogs", lists.get(0));
                ctx.addField("TLRPC$TL_messages_peerDialogs", "messages", lists.get(1));
            }
        }

        // 3. TLRPC$updates_ChannelDifference (dialog, messages) from TL_updates_channelDifferenceTooLong
        String chDiffSubDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATES_CHANNEL_DIFFERENCE_TOO_LONG)
                ? found.get(ClassNames.TL_UPDATES_CHANNEL_DIFFERENCE_TOO_LONG) : null;
        String chDiffBase = findTlBaseClass(scanner, chDiffSubDesc, tlObjectDesc);
        if (chDiffSubDesc != null && chDiffBase != null && dialogBase != null) {
            if (!MappingContext.hasFieldNamed(scanner, chDiffBase, "dialog")) {
                String dlgField = scanner.findSingleField(chDiffBase, false, dialogBase);
                if (dlgField != null) {
                    ctx.addField("TLRPC$updates_ChannelDifference", "dialog", dlgField);
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, chDiffBase, "messages")) {
                String msgListField = findFirstFieldAfterTypeInSerialize(
                        scanner, chDiffSubDesc, chDiffBase, dialogBase, "Ljava/util/ArrayList;");
                if (msgListField != null) {
                    ctx.addField("TLRPC$updates_ChannelDifference", "messages", msgListField);
                }
            }
        }

        // 4. TLRPC$TL_messages_chatFull (full_chat) + TLRPC$ChatFull (id, read_inbox_max_id, unread_count)
        String chatFullWrapDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_CHAT_FULL)
                ? found.get(ClassNames.TL_MESSAGES_CHAT_FULL) : null;
        String chatFullBaseDesc = null;
        if (chatFullWrapDesc != null) {
            for (DexScanner.FieldInfo f : scanner.getFields(chatFullWrapDesc)) {
                if (!f.isStatic && f.typeDesc.startsWith("L")
                        && !"Ljava/util/ArrayList;".equals(f.typeDesc)
                        && !f.typeDesc.startsWith("Ljava/")) {
                    if (!MappingContext.hasFieldNamed(scanner, chatFullWrapDesc, "full_chat")) {
                        ctx.addField("TLRPC$TL_messages_chatFull", "full_chat", f.name);
                    }
                    chatFullBaseDesc = f.typeDesc;
                    break;
                }
            }
        }
        String channelFullSubDesc = found.get(tlChannelFullKey);
        if (chatFullBaseDesc == null && channelFullSubDesc != null) {
            chatFullBaseDesc = findTlBaseClass(scanner, channelFullSubDesc, tlObjectDesc);
        }
        if (chatFullBaseDesc != null) {
            ctx.addClass(ClassNames.TLRPC_CHAT_FULL, chatFullBaseDesc);
        }
        if (chatFullBaseDesc != null
                && (!MappingContext.hasFieldNamed(scanner, chatFullBaseDesc, "read_inbox_max_id")
                || !MappingContext.hasFieldNamed(scanner, chatFullBaseDesc, "unread_count")
                || !MappingContext.hasFieldNamed(scanner, chatFullBaseDesc, "id")
                || !MappingContext.hasFieldNamed(scanner, chatFullBaseDesc, "linked_chat_id"))) {
            resolveChannelFullReadFields(ctx, scanner, channelFullSubDesc, chatFullBaseDesc);
        }

        // 5. TL_updateReadHistoryInbox (peer, max_id, still_unread_count)
        String readHistUpdDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATE_READ_HISTORY_INBOX)
                ? found.get(ClassNames.TL_UPDATE_READ_HISTORY_INBOX) : null;
        if (readHistUpdDesc != null) {
            if (peerDesc != null && !MappingContext.hasFieldNamed(scanner, readHistUpdDesc, "peer")) {
                String pf = scanner.findSingleField(readHistUpdDesc, false, peerDesc);
                if (pf != null) ctx.addField("TL_update$TL_updateReadHistoryInbox", "peer", pf);
            }
            if (!MappingContext.hasFieldNamed(scanner, readHistUpdDesc, "max_id")
                    || !MappingContext.hasFieldNamed(scanner, readHistUpdDesc, "still_unread_count")) {
                List<String> ints = collectDistinctReadFieldsInSerialize(
                        scanner, readHistUpdDesc, readHistUpdDesc, "I");
                // Tail of wire order is always: ..., max_id, still_unread_count, pts, pts_count
                int n = ints.size();
                if (n >= 4) {
                    ctx.addField("TL_update$TL_updateReadHistoryInbox", "max_id", ints.get(n - 4));
                    ctx.addField("TL_update$TL_updateReadHistoryInbox", "still_unread_count", ints.get(n - 3));
                }
            }
        }

        // 6. TL_updateReadChannelInbox (channel_id, max_id, still_unread_count)
        String readChUpdDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATE_READ_CHANNEL_INBOX)
                ? found.get(ClassNames.TL_UPDATE_READ_CHANNEL_INBOX) : null;
        if (readChUpdDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, readChUpdDesc, "channel_id")) {
                String chIdF = scanner.findSingleField(readChUpdDesc, false, "J");
                if (chIdF != null) ctx.addField("TL_update$TL_updateReadChannelInbox", "channel_id", chIdF);
            }
            if (!MappingContext.hasFieldNamed(scanner, readChUpdDesc, "max_id")
                    || !MappingContext.hasFieldNamed(scanner, readChUpdDesc, "still_unread_count")) {
                List<String> ints = collectDistinctReadFieldsInSerialize(
                        scanner, readChUpdDesc, readChUpdDesc, "I");
                // Tail of wire order is always: ..., max_id, still_unread_count, pts
                int n = ints.size();
                if (n >= 3) {
                    ctx.addField("TL_update$TL_updateReadChannelInbox", "max_id", ints.get(n - 3));
                    ctx.addField("TL_update$TL_updateReadChannelInbox", "still_unread_count", ints.get(n - 2));
                }
            }
        }

        // 7. TL_messages_deleteHistory (peer) & TL_channels_leaveChannel (channel)
        String delHistDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_DELETE_HISTORY)
                ? found.get(ClassNames.TL_MESSAGES_DELETE_HISTORY) : null;
        if (delHistDesc != null && inputPeerDesc != null
                && !MappingContext.hasFieldNamed(scanner, delHistDesc, "peer")) {
            String pf = scanner.findSingleField(delHistDesc, false, inputPeerDesc);
            if (pf != null) ctx.addField("TLRPC$TL_messages_deleteHistory", "peer", pf);
        }
        String leaveChDesc = ctx.classMap.containsKey(ClassNames.TL_CHANNELS_LEAVE_CHANNEL)
                ? found.get(ClassNames.TL_CHANNELS_LEAVE_CHANNEL) : null;
        if (leaveChDesc != null && inputChannelBaseDesc != null
                && !MappingContext.hasFieldNamed(scanner, leaveChDesc, "channel")) {
            String cf = scanner.findSingleField(leaveChDesc, false, inputChannelBaseDesc);
            if (cf != null) ctx.addField("TLRPC$TL_channels_leaveChannel", "channel", cf);
        }

        // 8. Outgoing message read time tracking & display:
        //    TL_updateReadHistoryOutbox, TL_updateReadChannelOutbox, TL_updateEncryptedMessagesRead,
        //    TL_messages_getOutboxReadDate, TL_outboxReadDate
        String readHistOutDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATE_READ_HISTORY_OUTBOX)
                ? found.get(ClassNames.TL_UPDATE_READ_HISTORY_OUTBOX) : null;
        if (readHistOutDesc != null) {
            if (peerDesc != null && !MappingContext.hasFieldNamed(scanner, readHistOutDesc, "peer")) {
                String pf = scanner.findSingleField(readHistOutDesc, false, peerDesc);
                if (pf != null) ctx.addField("TL_update$TL_updateReadHistoryOutbox", "peer", pf);
            }
            if (!MappingContext.hasFieldNamed(scanner, readHistOutDesc, "max_id")) {
                List<String> ints = collectDistinctReadFieldsInSerialize(
                        scanner, readHistOutDesc, readHistOutDesc, "I");
                // Wire order: peer, max_id, pts, pts_count
                if (ints.size() >= 3) {
                    ctx.addField("TL_update$TL_updateReadHistoryOutbox", "max_id", ints.get(0));
                }
            }
        }

        String readChOutDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATE_READ_CHANNEL_OUTBOX)
                ? found.get(ClassNames.TL_UPDATE_READ_CHANNEL_OUTBOX) : null;
        if (readChOutDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, readChOutDesc, "channel_id")) {
                String cf = scanner.findSingleField(readChOutDesc, false, "J");
                if (cf != null) ctx.addField("TL_update$TL_updateReadChannelOutbox", "channel_id", cf);
            }
            if (!MappingContext.hasFieldNamed(scanner, readChOutDesc, "max_id")) {
                String mf = scanner.findSingleField(readChOutDesc, false, "I");
                if (mf != null) ctx.addField("TL_update$TL_updateReadChannelOutbox", "max_id", mf);
            }
        }

        String readEncUpdDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATE_ENCRYPTED_MESSAGES_READ)
                ? found.get(ClassNames.TL_UPDATE_ENCRYPTED_MESSAGES_READ) : null;
        if (readEncUpdDesc != null && (!MappingContext.hasFieldNamed(scanner, readEncUpdDesc, "chat_id")
                || !MappingContext.hasFieldNamed(scanner, readEncUpdDesc, "max_date")
                || !MappingContext.hasFieldNamed(scanner, readEncUpdDesc, "date"))) {
            List<String> ints = collectDistinctReadFieldsInSerialize(
                    scanner, readEncUpdDesc, readEncUpdDesc, "I");
            // Wire order: chat_id, max_date, date
            if (ints.size() >= 3) {
                ctx.addField("TL_update$TL_updateEncryptedMessagesRead", "chat_id", ints.get(0));
                ctx.addField("TL_update$TL_updateEncryptedMessagesRead", "max_date", ints.get(1));
                ctx.addField("TL_update$TL_updateEncryptedMessagesRead", "date", ints.get(2));
            }
        }

        String getReadDateDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_GET_OUTBOX_READ_DATE)
                ? found.get(ClassNames.TL_MESSAGES_GET_OUTBOX_READ_DATE) : null;
        if (getReadDateDesc != null) {
            if (inputPeerDesc != null && !MappingContext.hasFieldNamed(scanner, getReadDateDesc, "peer")) {
                String pf = scanner.findSingleField(getReadDateDesc, false, inputPeerDesc);
                if (pf == null) {
                    pf = findNthReadFieldInSerialize(scanner, getReadDateDesc, getReadDateDesc, inputPeerDesc, 0);
                }
                if (pf != null) ctx.addField("TLRPC$TL_messages_getOutboxReadDate", "peer", pf);
            }
            if (!MappingContext.hasFieldNamed(scanner, getReadDateDesc, "msg_id")) {
                String mf = scanner.findSingleField(getReadDateDesc, false, "I");
                if (mf == null) {
                    mf = findNthReadFieldInSerialize(scanner, getReadDateDesc, getReadDateDesc, "I", 0);
                }
                if (mf != null) ctx.addField("TLRPC$TL_messages_getOutboxReadDate", "msg_id", mf);
            }
        }

        String outboxReadDateDesc = ctx.classMap.containsKey(ClassNames.TL_OUTBOX_READ_DATE)
                ? found.get(ClassNames.TL_OUTBOX_READ_DATE) : null;
        if (outboxReadDateDesc != null && !MappingContext.hasFieldNamed(scanner, outboxReadDateDesc, "date")) {
            String df = scanner.findSingleField(outboxReadDateDesc, false, "I");
            if (df == null) {
                df = findNthReadFieldInSerialize(scanner, outboxReadDateDesc, outboxReadDateDesc, "I", 0);
            }
            if (df != null) ctx.addField("TLRPC$TL_outboxReadDate", "date", df);
        }
    }

    private static void resolveChannelFullReadFields(
            MappingContext ctx, DexScanner scanner, String channelFullSubDesc, String chatFullBaseDesc) {
        if (channelFullSubDesc == null) {
            // Fallback: locate the largest TL_channelFull subclass under ChatFull if constructor changed
            final String[] best = new String[1];
            final int[] bestInsns = {0};
            scanner.findClassByPredicate(null, chatFullBaseDesc, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && m.getInsnsSize() > bestInsns[0]) {
                        bestInsns[0] = m.getInsnsSize();
                        best[0] = desc;
                    }
                }
                return false;
            });
            channelFullSubDesc = best[0];
        }
        if (channelFullSubDesc == null) return;
        DexScanner.MethodInfo ser = findSerializeMethod(scanner, channelFullSubDesc);
        if (ser == null) return;
        List<String> longs = collectDistinctReadFieldsInSerialize(
                scanner, channelFullSubDesc, chatFullBaseDesc, "J");
        // MTProto TL_channelFull serializeToStream J order: [0]=id, [1]=migrated_from_chat_id, [2]=linked_chat_id
        if (MappingContext.hasFieldNamed(scanner, chatFullBaseDesc, "linked_chat_id")) {
            ctx.addField("TLRPC$ChatFull", "linked_chat_id", "linked_chat_id");
        } else if (longs.size() >= 3) {
            ctx.addField("TLRPC$ChatFull", "linked_chat_id", longs.get(2));
        }
        List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(
                channelFullSubDesc, ser.name, ser.paramDescs, chatFullBaseDesc);
        String flagsField = null;
        String idField = null;
        boolean seenAbout = false;
        List<String> consecutiveInts = new ArrayList<>();
        for (DexScanner.FieldInfo f : reads) {
            if (flagsField == null && "I".equals(f.typeDesc)) {
                flagsField = f.name;
            }
            if (idField == null && "J".equals(f.typeDesc)) {
                idField = f.name;
            }
            if (!seenAbout && "Ljava/lang/String;".equals(f.typeDesc)) {
                seenAbout = true;
                consecutiveInts.clear();
                continue;
            }
            if (seenAbout) {
                if ("I".equals(f.typeDesc) && !f.name.equals(flagsField)) {
                    consecutiveInts.add(f.name);
                } else {
                    if (consecutiveInts.size() >= 3) {
                        int sz = consecutiveInts.size();
                        if (idField != null) ctx.addField("TLRPC$ChatFull", "id", idField);
                        ctx.addField("TLRPC$ChatFull", "read_inbox_max_id", consecutiveInts.get(sz - 3));
                        ctx.addField("TLRPC$ChatFull", "unread_count", consecutiveInts.get(sz - 1));
                        return;
                    }
                    consecutiveInts.clear();
                }
            }
        }
        if (consecutiveInts.size() >= 3) {
            int sz = consecutiveInts.size();
            if (idField != null) ctx.addField("TLRPC$ChatFull", "id", idField);
            ctx.addField("TLRPC$ChatFull", "read_inbox_max_id", consecutiveInts.get(sz - 3));
            ctx.addField("TLRPC$ChatFull", "unread_count", consecutiveInts.get(sz - 1));
            return;
        }
        if (idField != null) {
            ctx.addField("TLRPC$ChatFull", "id", idField);
        }
    }

    private static DexScanner.MethodInfo findSerializeMethod(DexScanner scanner, String classDesc) {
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

    private static List<String> collectDistinctReadFieldsInSerialize(
            DexScanner scanner, String subDesc, String ownerDesc, String targetTypeDesc) {
        List<String> out = new ArrayList<>();
        if (subDesc == null || ownerDesc == null) return out;
        DexScanner.MethodInfo ser = findSerializeMethod(scanner, subDesc);
        if (ser == null) return out;
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                subDesc, ser.name, ser.paramDescs, ownerDesc)) {
            if (targetTypeDesc.equals(rf.typeDesc) && !out.contains(rf.name)) {
                out.add(rf.name);
            }
        }
        return out;
    }

    private static String findFirstFieldAfterTypeInSerialize(
            DexScanner scanner, String subDesc, String ownerDesc, String anchorTypeDesc, String targetTypeDesc) {
        if (subDesc == null || ownerDesc == null) return null;
        DexScanner.MethodInfo ser = findSerializeMethod(scanner, subDesc);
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

    private static void resolveObfuscatedMediaFields(MappingContext ctx, DexScanner scanner, String tlObjectDesc) {
        if (tlObjectDesc == null) return;
        String mediaCls = ctx.classMap.get("org.telegram.tgnet.TLRPC$MessageMedia");
        String docCls = ctx.classMap.get("org.telegram.tgnet.TLRPC$Document");
        String mediaDesc = mediaCls != null ? DexScanner.javaToDesc(mediaCls) : null;
        String docDesc = docCls != null ? DexScanner.javaToDesc(docCls) : null;
        String peerCls = ctx.classMap.get("org.telegram.tgnet.TLRPC$Peer");
        String peerDesc = peerCls != null ? DexScanner.javaToDesc(peerCls) : null;

        // 1. TLRPC$Document#mime_type (unique String write in readParams) and #attributes (last ArrayList in serializeToStream)
        if (docDesc != null && !MappingContext.hasFieldNamed(scanner, docDesc, "mime_type")) {
            final String docDescFinal = docDesc;
            scanner.findClassByPredicate(null, docDescFinal, (desc, fields, methods) -> {
                boolean gotMime = ctx.fieldMap.containsKey("TLRPC$Document#mime_type");
                boolean gotAttrs = ctx.fieldMap.containsKey("TLRPC$Document#attributes");
                for (DexScanner.MethodInfo m : methods) {
                    if (!gotMime && !m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && "Z".equals(m.paramDescs[1]) && m.getInsnsSize() > 50) {
                        List<String> strs = new ArrayList<>();
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(desc, m.name, m.paramDescs, docDescFinal)) {
                            if ("Ljava/lang/String;".equals(wf.typeDesc) && !strs.contains(wf.name)) {
                                strs.add(wf.name);
                            }
                        }
                        if (strs.size() == 1) {
                            ctx.addField("TLRPC$Document", "mime_type", strs.get(0));
                            gotMime = true;
                        }
                    } else if (!gotAttrs && !m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && m.getInsnsSize() > 50) {
                        List<String> lists = new ArrayList<>();
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, docDescFinal)) {
                            if ("Ljava/util/ArrayList;".equals(rf.typeDesc) && !lists.contains(rf.name)) {
                                lists.add(rf.name);
                            }
                        }
                        if (lists.size() >= 2) {
                            ctx.addField("TLRPC$Document", "attributes", lists.get(lists.size() - 1));
                            gotAttrs = true;
                        }
                    }
                }
                return gotMime && gotAttrs;
            });
        }

        if (mediaDesc == null || MappingContext.hasFieldNamed(scanner, mediaDesc, "document")) {
            return;
        }
        String docFieldTmp = docDesc != null ? scanner.findSingleField(mediaDesc, false, docDesc) : null;
        if (docFieldTmp != null) {
            ctx.addField("TLRPC$MessageMedia", "document", docFieldTmp);
        }

        // 2. First locate TL_messageMediaDocument to map video/round/voice booleans and learn TLRPC$Photo type
        final String mediaDescFinal = mediaDesc;
        final String docFieldFinal = docFieldTmp;
        final String[] photoTypeHolder = new String[1];
        if (docFieldFinal != null) {
            scanner.findClassByPredicate(null, mediaDescFinal, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && "Z".equals(m.paramDescs[1])) {
                        boolean writesDoc = false;
                        List<String> bools = new ArrayList<>();
                        String coverType = null;
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(desc, m.name, m.paramDescs, mediaDescFinal)) {
                            if (docFieldFinal.equals(wf.name)) {
                                writesDoc = true;
                            } else if ("Z".equals(wf.typeDesc) && !bools.contains(wf.name)) {
                                bools.add(wf.name);
                            } else if (coverType == null && scanner.isSubclassOf(wf.typeDesc, tlObjectDesc)) {
                                coverType = wf.typeDesc;
                            }
                        }
                        if (writesDoc && bools.size() >= 5) {
                            ctx.addField("TLRPC$MessageMedia", "video", bools.get(2));
                            ctx.addField("TLRPC$MessageMedia", "round", bools.get(3));
                            ctx.addField("TLRPC$MessageMedia", "voice", bools.get(4));
                            photoTypeHolder[0] = coverType;
                            return true;
                        }
                    }
                }
                return false;
            });
        }

        // 3. Single pass over TLRPC$MessageMedia subclasses to resolve Empty, Photo, Geo, WebPage, Contact, Story, Poll, Dice
        final String photoType = photoTypeHolder[0];
        scanner.findClassByPredicate(null, mediaDescFinal, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                        && m.getInsnsSize() <= 10 && m.containsConstInt(0x3ded6320)) {
                    ctx.addClass("org.telegram.tgnet.TLRPC$TL_messageMediaEmpty", desc);
                    continue;
                }
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && "Z".equals(m.paramDescs[1])) {
                    List<DexScanner.FieldInfo> mWrites = scanner.getWrittenFieldsInMethod(desc, m.name, m.paramDescs, mediaDescFinal);
                    List<DexScanner.FieldInfo> allWrites = scanner.getWrittenFieldsInMethod(desc, m.name, m.paramDescs, null);
                    List<DexScanner.FieldInfo> sWrites = new ArrayList<>();
                    for (DexScanner.FieldInfo wf : allWrites) {
                        if (!mediaDescFinal.equals(wf.ownerDesc)) sWrites.add(wf);
                    }

                    List<String> mBools = new ArrayList<>();
                    List<String> mStrs = new ArrayList<>();
                    List<String> mLongs = new ArrayList<>();
                    List<DexScanner.FieldInfo> mTls = new ArrayList<>();
                    for (DexScanner.FieldInfo wf : mWrites) {
                        if ("Z".equals(wf.typeDesc) && !mBools.contains(wf.name)) {
                            mBools.add(wf.name);
                        } else if ("Ljava/lang/String;".equals(wf.typeDesc) && !mStrs.contains(wf.name)) {
                            mStrs.add(wf.name);
                        } else if ("J".equals(wf.typeDesc) && !mLongs.contains(wf.name)) {
                            mLongs.add(wf.name);
                        } else if (scanner.isSubclassOf(wf.typeDesc, tlObjectDesc)) {
                            boolean dup = false;
                            for (DexScanner.FieldInfo x : mTls) {
                                if (x.name.equals(wf.name)) {
                                    dup = true;
                                    break;
                                }
                            }
                            if (!dup) mTls.add(wf);
                        }
                    }

                    // Photo (TL_messageMediaPhoto)
                    if (!ctx.fieldMap.containsKey("TLRPC$MessageMedia#photo")
                            && mBools.size() <= 3 && mStrs.isEmpty() && sWrites.isEmpty()) {
                        for (DexScanner.FieldInfo tf : mTls) {
                            if ((photoType != null && photoType.equals(tf.typeDesc))
                                    || (photoType == null && mTls.size() == 1
                                    && (docFieldFinal == null || !docFieldFinal.equals(tf.name))
                                    && scanner.getFields(tf.typeDesc).size() >= 10)) {
                                ctx.addField("TLRPC$MessageMedia", "photo", tf.name);
                                break;
                            }
                        }
                    }

                    // Geo (TL_messageMediaGeo: single GeoPoint TLObject field with 2 double fields lat/_long)
                    if (!ctx.fieldMap.containsKey("TLRPC$MessageMedia#geo")
                            && mWrites.size() == 1 && mTls.size() == 1 && sWrites.isEmpty()
                            && m.getInsnsSize() < 25) {
                        int doubles = 0;
                        for (DexScanner.FieldInfo gf : scanner.getFields(mTls.get(0).typeDesc)) {
                            if (!gf.isStatic && "D".equals(gf.typeDesc)) doubles++;
                        }
                        if (doubles == 2) {
                            ctx.addField("TLRPC$MessageMedia", "geo", mTls.get(0).name);
                        }
                    }

                    // WebPage (TL_messageMediaWebPage: 4 booleans + 1 TLObject webpage)
                    if (!ctx.fieldMap.containsKey("TLRPC$MessageMedia#webpage")
                            && mBools.size() == 4 && mTls.size() == 1 && mStrs.isEmpty() && sWrites.isEmpty()) {
                        ctx.addField("TLRPC$MessageMedia", "webpage", mTls.get(0).name);
                        ctx.addClass(ClassNames.TLRPC_MESSAGE_MEDIA_WEBPAGE, desc);
                        ctx.addClass(ClassNames.TLRPC_WEB_PAGE, mTls.get(0).typeDesc);
                    }

                    // Contact (TL_messageMediaContact: 4 strings + 1 long)
                    if (!ctx.fieldMap.containsKey("TLRPC$MessageMedia#phone_number")
                            && mStrs.size() == 4 && mLongs.size() == 1 && mBools.isEmpty()
                            && mTls.isEmpty() && sWrites.isEmpty()) {
                        ctx.addField("TLRPC$MessageMedia", "phone_number", mStrs.get(0));
                        ctx.addField("TLRPC$MessageMedia", "first_name", mStrs.get(1));
                        ctx.addField("TLRPC$MessageMedia", "last_name", mStrs.get(2));
                        ctx.addField("TLRPC$MessageMedia", "user_id", mLongs.get(0));
                    }

                    // Story (TL_messageMediaStory: 1 boolean + peer + storyItem)
                    if (!ctx.fieldMap.containsKey("TLRPC$MessageMedia#storyItem")
                            && peerDesc != null && mBools.size() == 1 && mTls.size() == 2 && sWrites.isEmpty()) {
                        boolean hasPeer = false;
                        String storyField = null;
                        for (DexScanner.FieldInfo tf : mTls) {
                            if (peerDesc.equals(tf.typeDesc)) hasPeer = true;
                            else storyField = tf.name;
                        }
                        if (hasPeer && storyField != null) {
                            ctx.addField("TLRPC$MessageMedia", "storyItem", storyField);
                        }
                    }

                    // Poll (TL_messageMediaPoll: own attached_media field of type TLRPC$MessageMedia)
                    if (!ctx.classMap.containsKey("org.telegram.tgnet.TLRPC$TL_messageMediaPoll")) {
                        for (DexScanner.FieldInfo sw : sWrites) {
                            if (mediaDescFinal.equals(sw.typeDesc)) {
                                ctx.addClass("org.telegram.tgnet.TLRPC$TL_messageMediaPoll", desc);
                                break;
                            }
                        }
                    }

                    // Dice (TL_messageMediaDice: flags on base + own int + own String emoticon)
                    if (!ctx.classMap.containsKey("org.telegram.tgnet.TLRPC$TL_messageMediaDice")
                            && mWrites.size() == 1 && "I".equals(mWrites.get(0).typeDesc)
                            && sWrites.size() >= 2 && sWrites.size() <= 3) {
                        boolean hasInt = false;
                        boolean hasStr = false;
                        for (DexScanner.FieldInfo sw : sWrites) {
                            if ("I".equals(sw.typeDesc)) hasInt = true;
                            if ("Ljava/lang/String;".equals(sw.typeDesc)) hasStr = true;
                        }
                        if (hasInt && hasStr) {
                            ctx.addClass("org.telegram.tgnet.TLRPC$TL_messageMediaDice", desc);
                        }
                    }
                }
            }
            return false;
        });
    }

    private static String findTlBaseClass(DexScanner scanner, String subDesc, String tlObjectDesc) {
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

    private static TlMergeProbe probeTlMerge(DexScanner scanner, String desc, Integer matchedCtor) {
        DexScanner.MethodInfo serMethod = findSerializeMethod(scanner, desc, matchedCtor);
        if (serMethod == null) return null;
        return new TlMergeProbe(serMethod.extractTlSwitchInfo(), serMethod.countDistinctTlConstructors());
    }

    private static DexScanner.MethodInfo findSerializeMethod(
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

    private static DexScanner.MethodInfo findSerializeToStreamMethod(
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
        return oneArgCount == 1 ? uniqueOneArg : null;
    }

    private static String findNthReadFieldInSerialize(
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
