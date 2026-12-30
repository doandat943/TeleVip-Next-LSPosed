package com.magiii.televipnext.telegram.obfuscate.auto.tgnet;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Package-internal field resolvers for Copy/Forward, Dialog-Sync, UserFull, ChannelFull, and Media TL structures.
 */
final class TgnetFieldResolver {

    private TgnetFieldResolver() {}

    static void resolveCopyForwardTlFields(
            MappingContext ctx,
            DexScanner scanner,
            String tlObjectDesc,
            Map<String, String> found,
            String userFullSubDesc,
            String photoSubDesc,
            String tlDocSubDesc,
            String docBase,
            String replyHeaderSubDesc,
            String inputUserSubDesc,
            String peerSettingsSubDesc) {
        // 0. TLRPC$PeerSettings (flags, registration_month, phone_country, name_change_date, photo_change_date)
        String peerSettingsBase = TgnetConstructorResolver.findTlBaseClass(scanner, peerSettingsSubDesc, tlObjectDesc);
        if (peerSettingsBase == null && peerSettingsSubDesc != null) {
            peerSettingsBase = peerSettingsSubDesc;
        }
        if (peerSettingsBase != null) {
            ctx.addClass(ClassNames.TLRPC_PEER_SETTINGS, peerSettingsBase);
            if (!MappingContext.hasFieldNamed(scanner, peerSettingsBase, "phone_country")) {
                List<String> strs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                        scanner, peerSettingsSubDesc, peerSettingsBase, "Ljava/lang/String;");
                if (strs.size() >= 4) {
                    ctx.addField("TLRPC$PeerSettings", "registration_month", strs.get(2));
                    ctx.addField("TLRPC$PeerSettings", "phone_country", strs.get(3));
                }
                List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                        scanner, peerSettingsSubDesc, peerSettingsBase, "I");
                if (ints.size() >= 5) {
                    ctx.addField("TLRPC$PeerSettings", "flags", ints.get(0));
                    ctx.addField("TLRPC$PeerSettings", "name_change_date", ints.get(3));
                    ctx.addField("TLRPC$PeerSettings", "photo_change_date", ints.get(4));
                }
            }
        }

        // 1. TLRPC$UserFull + noforwards_my_enabled / noforwards_peer_enabled + settings
        String userFullBase = TgnetConstructorResolver.findTlBaseClass(scanner, userFullSubDesc, tlObjectDesc);
        if (userFullBase != null) {
            ctx.addClass(ClassNames.TLRPC_USER_FULL, userFullBase);
            if (!MappingContext.hasFieldNamed(scanner, userFullBase, "noforwards_peer_enabled")) {
                resolveUserFullNoForwardsFields(ctx, scanner, userFullSubDesc, userFullBase);
            }
            if (peerSettingsBase != null && !MappingContext.hasFieldNamed(scanner, userFullBase, "settings")) {
                String settingsField = scanner.findSingleField(userFullBase, false, peerSettingsBase);
                if (settingsField != null) {
                    ctx.addField("TLRPC$UserFull", "settings", settingsField);
                }
            }
        }

        // 2. TLRPC$Photo (id, access_hash, date, dc_id, sizes)
        String photoBase = TgnetConstructorResolver.findTlBaseClass(scanner, photoSubDesc, tlObjectDesc);
        if (photoBase != null) {
            ctx.addClass(ClassNames.TLRPC_PHOTO, photoBase);
            if (!MappingContext.hasFieldNamed(scanner, photoBase, "sizes")) {
                List<String> longs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, photoSubDesc, photoBase, "J");
                if (longs.size() >= 2) {
                    ctx.addField("TLRPC$Photo", "id", longs.get(0));
                    ctx.addField("TLRPC$Photo", "access_hash", longs.get(1));
                }
                List<String> lists = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, photoSubDesc, photoBase, "Ljava/util/ArrayList;");
                if (!lists.isEmpty()) {
                    ctx.addField("TLRPC$Photo", "sizes", lists.get(0));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, photoBase, "date")
                    || !MappingContext.hasFieldNamed(scanner, photoBase, "dc_id")) {
                List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, photoSubDesc, photoBase, "I");
                if (ints.size() >= 3) {
                    if (!MappingContext.hasFieldNamed(scanner, photoBase, "date")) {
                        ctx.addField("TLRPC$Photo", "date", ints.get(1));
                    }
                    if (!MappingContext.hasFieldNamed(scanner, photoBase, "dc_id")) {
                        ctx.addField("TLRPC$Photo", "dc_id", ints.get(ints.size() - 1));
                    }
                }
            }
            if (userFullBase != null && !MappingContext.hasFieldNamed(scanner, userFullBase, "profile_photo")) {
                List<String> ufPhotos = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                        scanner, userFullSubDesc, userFullBase, photoBase);
                if (ufPhotos.size() < 3 && userFullSubDesc != null) {
                    for (DexScanner.MethodInfo m : scanner.getMethods(userFullSubDesc)) {
                        if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2
                                || !"Z".equals(m.paramDescs[1]) || m.getInsnsSize() < 100) {
                            continue;
                        }
                        List<String> written = new ArrayList<>();
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                userFullSubDesc, m.name, m.paramDescs, userFullBase)) {
                            if (photoBase.equals(wf.typeDesc) && !written.contains(wf.name)) {
                                written.add(wf.name);
                            }
                        }
                        if (written.size() >= 3) {
                            ufPhotos = written;
                            break;
                        }
                    }
                }
                if (ufPhotos.size() >= 3) {
                    ctx.addField("TLRPC$UserFull", "personal_photo", ufPhotos.get(0));
                    ctx.addField("TLRPC$UserFull", "profile_photo", ufPhotos.get(1));
                    ctx.addField("TLRPC$UserFull", "fallback_photo", ufPhotos.get(2));
                }
            }
        }

        // 3. TLRPC$PhotoSize (w, h, size) & TL_photoSizeProgressive (sizes)
        String tlPhotoSizeDesc = found.get(ClassNames.TLRPC_TL_PHOTO_SIZE);
        String photoSizeBase = TgnetConstructorResolver.findTlBaseClass(scanner, tlPhotoSizeDesc, tlObjectDesc);
        if (photoSizeBase != null) {
            ctx.addClass(ClassNames.TLRPC_PHOTO_SIZE, photoSizeBase);
            if (!MappingContext.hasFieldNamed(scanner, photoSizeBase, "size")) {
                List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, tlPhotoSizeDesc, photoSizeBase, "I");
                if (ints.size() >= 3) {
                    ctx.addField("TLRPC$PhotoSize", "w", ints.get(0));
                    ctx.addField("TLRPC$PhotoSize", "h", ints.get(1));
                    ctx.addField("TLRPC$PhotoSize", "size", ints.get(2));
                }
            }
            String bytesField = MappingContext.hasFieldNamed(scanner, photoSizeBase, "bytes")
                    ? "bytes"
                    : scanner.findSingleField(photoSizeBase, false, "[B");
            if (bytesField != null) {
                ctx.addField("TLRPC$PhotoSize", "bytes", bytesField);
            }
        }
        String progDesc = found.get(ClassNames.TLRPC_TL_PHOTO_SIZE_PROGRESSIVE);
        if (progDesc != null && !MappingContext.hasFieldNamed(scanner, progDesc, "sizes")) {
            String progSizes = scanner.findSingleField(progDesc, false, "Ljava/util/ArrayList;");
            if (progSizes != null) {
                ctx.addField("TLRPC$TL_photoSizeProgressive", "sizes", progSizes);
            }
        }

        // 4. TLRPC$Document (id, access_hash, file_reference, date, size, dc_id)
        if (docBase != null && tlDocSubDesc != null && !MappingContext.hasFieldNamed(scanner, docBase, "size")) {
            List<String> longs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, tlDocSubDesc, docBase, "J");
            if (longs.size() >= 3) {
                ctx.addField("TLRPC$Document", "id", longs.get(0));
                ctx.addField("TLRPC$Document", "access_hash", longs.get(1));
                ctx.addField("TLRPC$Document", "size", longs.get(2));
            }
            List<String> bytesList = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, tlDocSubDesc, docBase, "[B");
            if (!bytesList.isEmpty()) {
                ctx.addField("TLRPC$Document", "file_reference", bytesList.get(0));
            }
            List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, tlDocSubDesc, docBase, "I");
            if (ints.size() >= 3) {
                ctx.addField("TLRPC$Document", "date", ints.get(1));
                ctx.addField("TLRPC$Document", "dc_id", ints.get(ints.size() - 1));
            }
        }

        // 5. TLRPC$TL_username (active, username)
        String usernameDesc = found.get(ClassNames.TLRPC_TL_USERNAME);
        if (usernameDesc != null && !MappingContext.hasFieldNamed(scanner, usernameDesc, "username")) {
            String uStr = scanner.findSingleField(usernameDesc, false, "Ljava/lang/String;");
            if (uStr != null) {
                ctx.addField("TLRPC$TL_username", "username", uStr);
            }
            List<String> bools = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, usernameDesc, usernameDesc, "Z");
            if (bools.size() >= 2) {
                ctx.addField("TLRPC$TL_username", "active", bools.get(1));
            }
        }

        // 6. TLRPC$MessageReplyHeader (forum_topic, reply_to_msg_id, reply_to_top_id) + TLRPC$Message#reply_to
        String replyHeaderBase = TgnetConstructorResolver.findTlBaseClass(scanner, replyHeaderSubDesc, tlObjectDesc);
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
        String inputUserBase = TgnetConstructorResolver.findTlBaseClass(scanner, inputUserSelfDesc, tlObjectDesc);
        if (inputUserBase == null) {
            inputUserBase = TgnetConstructorResolver.findTlBaseClass(scanner, inputUserSubDesc, tlObjectDesc);
        }
        if (inputUserBase != null) {
            ctx.addClass(ClassNames.TLRPC_INPUT_USER, inputUserBase);
            if (!MappingContext.hasFieldNamed(scanner, inputUserBase, "access_hash") && inputUserSubDesc != null) {
                List<String> longs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, inputUserSubDesc, inputUserBase, "J");
                if (longs.size() >= 2) {
                    ctx.addField("TLRPC$InputUser", "user_id", longs.get(0));
                    ctx.addField("TLRPC$InputUser", "access_hash", longs.get(1));
                }
            }
        }

        // 8. TLRPC$MessageEntity (offset, length, url, language) & TL_inputMessageEntityMentionName (user_id)
        String entityBoldDesc = found.get(ClassNames.TLRPC_TL_MESSAGE_ENTITY_BOLD);
        String entityTextUrlDesc = found.get(ClassNames.TLRPC_TL_MESSAGE_ENTITY_TEXT_URL);
        String entityPreDesc = found.get(ClassNames.TLRPC_TL_MESSAGE_ENTITY_PRE);
        String entityMentionDesc = found.get(ClassNames.TLRPC_TL_INPUT_MESSAGE_ENTITY_MENTION_NAME);
        String entityBase = TgnetConstructorResolver.findTlBaseClass(scanner, entityBoldDesc, tlObjectDesc);
        if (entityBase == null) entityBase = TgnetConstructorResolver.findTlBaseClass(scanner, entityTextUrlDesc, tlObjectDesc);
        if (entityBase == null) entityBase = TgnetConstructorResolver.findTlBaseClass(scanner, entityPreDesc, tlObjectDesc);
        if (entityBase != null) {
            ctx.addClass(ClassNames.TLRPC_MESSAGE_ENTITY, entityBase);
            if (!MappingContext.hasFieldNamed(scanner, entityBase, "offset")) {
                String probe = entityBoldDesc != null ? entityBoldDesc : entityTextUrlDesc;
                List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, probe, entityBase, "I");
                if (ints.size() >= 2) {
                    ctx.addField("TLRPC$MessageEntity", "offset", ints.get(0));
                    ctx.addField("TLRPC$MessageEntity", "length", ints.get(1));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, entityBase, "url") && entityTextUrlDesc != null) {
                List<String> strs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                        scanner, entityTextUrlDesc, entityBase, "Ljava/lang/String;");
                if (!strs.isEmpty()) {
                    ctx.addField("TLRPC$MessageEntity", "url", strs.get(0));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, entityBase, "language") && entityPreDesc != null) {
                List<String> strs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                        scanner, entityPreDesc, entityBase, "Ljava/lang/String;");
                if (!strs.isEmpty()) {
                    ctx.addField("TLRPC$MessageEntity", "language", strs.get(0));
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

        // 9. TLRPC$DocumentAttribute (flags, round_message, voice, duration, waveform)
        String attrVideoDesc = found.get(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO);
        String attrAudioDesc = found.get(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO);
        String attrBase = TgnetConstructorResolver.findTlBaseClass(scanner, attrVideoDesc, tlObjectDesc);
        if (attrBase == null) attrBase = TgnetConstructorResolver.findTlBaseClass(scanner, attrAudioDesc, tlObjectDesc);
        if (attrBase != null) {
            if (!MappingContext.hasFieldNamed(scanner, attrBase, "flags") && attrAudioDesc != null) {
                List<String> aInts = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, attrAudioDesc, attrBase, "I");
                if (!aInts.isEmpty()) {
                    ctx.addField("TLRPC$DocumentAttribute", "flags", aInts.get(0));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, attrBase, "round_message") && attrVideoDesc != null) {
                List<String> vBools = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, attrVideoDesc, attrBase, "Z");
                if (!vBools.isEmpty()) {
                    ctx.addField("TLRPC$DocumentAttribute", "round_message", vBools.get(0));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, attrBase, "voice") && attrAudioDesc != null) {
                List<String> aBools = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, attrAudioDesc, attrBase, "Z");
                if (!aBools.isEmpty()) {
                    ctx.addField("TLRPC$DocumentAttribute", "voice", aBools.get(0));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, attrBase, "duration")) {
                String durProbe = attrVideoDesc != null ? attrVideoDesc : attrAudioDesc;
                if (durProbe != null) {
                    List<String> durs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, durProbe, attrBase, "D");
                    if (durs.isEmpty() && attrAudioDesc != null && !attrAudioDesc.equals(durProbe)) {
                        durs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, attrAudioDesc, attrBase, "D");
                    }
                    if (!durs.isEmpty()) {
                        ctx.addField("TLRPC$DocumentAttribute", "duration", durs.get(0));
                    }
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, attrBase, "waveform") && attrAudioDesc != null) {
                List<String> waves = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, attrAudioDesc, attrBase, "[B");
                if (!waves.isEmpty()) {
                    ctx.addField("TLRPC$DocumentAttribute", "waveform", waves.get(0));
                }
            }
            String attrFilenameDesc = found.get(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_FILENAME);
            if (!MappingContext.hasFieldNamed(scanner, attrBase, "file_name") && attrFilenameDesc != null) {
                List<String> fNames = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, attrFilenameDesc, attrBase, "Ljava/lang/String;");
                if (!fNames.isEmpty()) {
                    ctx.addField("TLRPC$DocumentAttribute", "file_name", fNames.get(0));
                }
            }
        }

        // 10. Translate TL request/response & TL_error fields (for R8 tgnetObfuscated & horizontally-merged clients)
        String inputPeerBase = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
        String tlTranslateDesc = found.get(ClassNames.TL_MESSAGES_TRANSLATE_TEXT);
        if (tlTranslateDesc != null) {
            resolveTranslateRequestFields(
                    ctx, scanner, tlTranslateDesc, "TL_messages_translateText", 0xa5eec345, inputPeerBase);
        }

        String tlTranslateRichDesc = found.get(ClassNames.TL_MESSAGES_TRANSLATE_RICH_MESSAGE);
        if (tlTranslateRichDesc != null) {
            resolveTranslateRequestFields(
                    ctx, scanner, tlTranslateRichDesc, "TL_messages_translateRichMessage", 0x1a542004, inputPeerBase);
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
                List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, tlSumDesc, tlSumDesc, "I");
                if (ints.size() >= 2) ctx.addField("TL_messages_summarizeText", "id", ints.get(1));
                else if (ints.size() == 1) ctx.addField("TL_messages_summarizeText", "id", ints.get(0));
            }
            if (!MappingContext.hasFieldNamed(scanner, tlSumDesc, "to_lang")
                    || !MappingContext.hasFieldNamed(scanner, tlSumDesc, "tone")) {
                List<String> strs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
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
                List<String> bools = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, tlCompDesc, tlCompDesc, "Z");
                if (bools.size() >= 1 && !MappingContext.hasFieldNamed(scanner, tlCompDesc, "proofread")) {
                    ctx.addField("TL_messages_composeMessageWithAI", "proofread", bools.get(0));
                }
                if (bools.size() >= 2 && !MappingContext.hasFieldNamed(scanner, tlCompDesc, "emojify")) {
                    ctx.addField("TL_messages_composeMessageWithAI", "emojify", bools.get(1));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, tlCompDesc, "translate_to_lang")) {
                List<String> strs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                        scanner, tlCompDesc, tlCompDesc, "Ljava/lang/String;");
                if (!strs.isEmpty()) {
                    ctx.addField("TL_messages_composeMessageWithAI", "translate_to_lang", strs.get(0));
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, tlCompDesc, "tone")) {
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

        String tlCompedDesc = found.get(ClassNames.TL_COMPOSED_MESSAGE_WITH_AI);
        if (tlCompedDesc != null && tlTweDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, tlCompedDesc, "result_text")) {
                List<String> twes = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                        scanner, tlCompedDesc, tlCompedDesc, tlTweDesc);
                if (!twes.isEmpty()) {
                    ctx.addField("TL_composedMessageWithAI", "result_text", twes.get(0));
                } else {
                    String single = scanner.findSingleField(tlCompedDesc, false, tlTweDesc);
                    if (single != null) ctx.addField("TL_composedMessageWithAI", "result_text", single);
                }
            }
        }

        // 12. Voice Transcription TL request (TL_messages_transcribeAudio)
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
    }

    private static void resolveTranslateRequestFields(
            MappingContext ctx,
            DexScanner scanner,
            String desc,
            String ownerKey,
            int ctorId,
            String inputPeerBase) {
        DexScanner.MethodInfo ser = TgnetConstructorResolver.findSerializeToStreamMethod(scanner, desc, ctorId);
        if (!MappingContext.hasFieldNamed(scanner, desc, "flags")) {
            String flagsF = null;
            if (ser != null) {
                List<String> ints = scanner.getReadIntFieldsAfterConstInt(
                        desc, ser.name, ser.paramDescs, desc, ctorId, 1);
                if (!ints.isEmpty()) flagsF = ints.get(0);
            }
            if (flagsF == null) {
                flagsF = scanner.findSingleField(desc, false, "I");
            }
            if (flagsF != null) ctx.addField(ownerKey, "flags", flagsF);
        }
        // MTProto wire order after constructor ID in TL_messages_translateText / translateRichMessage:
        // [0]=peer, [1]=id, [2]=text, [3]=to_lang (handles R8 horizontal merges widening ArrayList -> Object)
        List<String> objs = ser != null
                ? scanner.getReadObjectFieldsAfterConstInt(desc, ser.name, ser.paramDescs, desc, ctorId, 5)
                : java.util.Collections.emptyList();
        if (objs.size() >= 4) {
            if (!MappingContext.hasFieldNamed(scanner, desc, "peer")) {
                ctx.addField(ownerKey, "peer", objs.get(0));
            }
            if (!MappingContext.hasFieldNamed(scanner, desc, "id")) {
                ctx.addField(ownerKey, "id", objs.get(1));
            }
            if (!MappingContext.hasFieldNamed(scanner, desc, "text")) {
                ctx.addField(ownerKey, "text", objs.get(2));
            }
            if (!MappingContext.hasFieldNamed(scanner, desc, "to_lang")) {
                ctx.addField(ownerKey, "to_lang", objs.get(3));
            }
            return;
        }
        if (inputPeerBase != null && !MappingContext.hasFieldNamed(scanner, desc, "peer")) {
            String peerF = scanner.findSingleField(desc, false, inputPeerBase);
            if (peerF != null) ctx.addField(ownerKey, "peer", peerF);
        }
        if (!MappingContext.hasFieldNamed(scanner, desc, "id")
                || !MappingContext.hasFieldNamed(scanner, desc, "text")) {
            List<String> lists = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                    scanner, desc, desc, "Ljava/util/ArrayList;");
            if (lists.size() >= 2) {
                if (!MappingContext.hasFieldNamed(scanner, desc, "id")) {
                    ctx.addField(ownerKey, "id", lists.get(0));
                }
                if (!MappingContext.hasFieldNamed(scanner, desc, "text")) {
                    ctx.addField(ownerKey, "text", lists.get(1));
                }
            }
        }
        if (!MappingContext.hasFieldNamed(scanner, desc, "to_lang")) {
            List<String> strs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                    scanner, desc, desc, "Ljava/lang/String;");
            if (!strs.isEmpty()) ctx.addField(ownerKey, "to_lang", strs.get(0));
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

    static void resolveDialogSyncFields(
            MappingContext ctx,
            DexScanner scanner,
            String dialogSubDesc,
            String dialogBase) {
        if (dialogSubDesc == null || dialogBase == null) return;
        if (!MappingContext.hasFieldNamed(scanner, dialogBase, "pinned")
                || !MappingContext.hasFieldNamed(scanner, dialogBase, "unread_mark")) {
            List<String> bools = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, dialogSubDesc, dialogBase, "Z");
            // MTProto TL_dialog wire order: [0]=pinned (flag 4), [1]=unread_mark (flag 8)
            if (bools.size() >= 2) {
                ctx.addField("TLRPC$Dialog", "pinned", bools.get(0));
                ctx.addField("TLRPC$Dialog", "unread_mark", bools.get(1));
            }
        }
        if (!MappingContext.hasFieldNamed(scanner, dialogBase, "id")) {
            String msgCtrlDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
            if (msgCtrlDesc != null && MappingContext.hasClass(scanner, msgCtrlDesc)) {
                Map<String, Integer> idReadCounts = new HashMap<>();
                for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                    if (m.codeOff == 0) continue;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            msgCtrlDesc, m.name, m.paramDescs, dialogBase)) {
                        if ("J".equals(rf.typeDesc)) {
                            idReadCounts.merge(rf.name, 1, Integer::sum);
                        }
                    }
                }
                String bestIdFld = null;
                int bestCount = 0;
                int secondBestCount = 0;
                for (Map.Entry<String, Integer> e : idReadCounts.entrySet()) {
                    int c = e.getValue();
                    if (c > bestCount) {
                        secondBestCount = bestCount;
                        bestCount = c;
                        bestIdFld = e.getKey();
                    } else if (c > secondBestCount) {
                        secondBestCount = c;
                    }
                }
                if (bestIdFld != null && bestCount >= 5 && bestCount >= secondBestCount * 3) {
                    ctx.addField("TLRPC$Dialog", "id", bestIdFld);
                }
            }
        }
        if (MappingContext.hasFieldNamed(scanner, dialogBase, "read_inbox_max_id")
                && MappingContext.hasFieldNamed(scanner, dialogBase, "read_outbox_max_id")
                && MappingContext.hasFieldNamed(scanner, dialogBase, "unread_count")
                && MappingContext.hasFieldNamed(scanner, dialogBase, "top_message")
                && MappingContext.hasFieldNamed(scanner, dialogBase, "folder_id")) {
            return;
        }
        List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(scanner, dialogSubDesc, dialogBase, "I");
        // MTProto TL_dialog wire order:
        // [0]=flags, [1]=top_message, [2]=read_inbox_max_id, [3]=read_outbox_max_id,
        // [4]=unread_count, [5]=unread_mentions_count, [6]=unread_reactions_count,
        // [7]=unread_poll_votes_count (layer 223+, ctor 0xfc89f7f3), ..., [n-2]=folder_id, [n-1]=ttl_period
        if (ints.size() >= 7) {
            ctx.addField("TLRPC$Dialog", "top_message", ints.get(1));
            ctx.addField("TLRPC$Dialog", "read_inbox_max_id", ints.get(2));
            ctx.addField("TLRPC$Dialog", "read_outbox_max_id", ints.get(3));
            ctx.addField("TLRPC$Dialog", "unread_count", ints.get(4));
            ctx.addField("TLRPC$Dialog", "unread_mentions_count", ints.get(5));
            ctx.addField("TLRPC$Dialog", "unread_reactions_count", ints.get(6));
            if (ints.size() >= 8) {
                ctx.addField("TLRPC$Dialog", "unread_poll_votes_count", ints.get(7));
            }
        }
        if (ints.size() >= 10 && !MappingContext.hasFieldNamed(scanner, dialogBase, "folder_id")) {
            ctx.addField("TLRPC$Dialog", "folder_id", ints.get(ints.size() - 2));
        }
    }

    static void resolveDialogSyncContainersAndUpdates(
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
        String dlgsBase = TgnetConstructorResolver.findTlBaseClass(scanner, dlgsSubDesc, tlObjectDesc);
        if (dlgsBase != null) {
            ctx.addClass(ClassNames.TL_MESSAGES_DIALOGS, dlgsBase);
            if (!MappingContext.hasFieldNamed(scanner, dlgsBase, "dialogs")
                    || !MappingContext.hasFieldNamed(scanner, dlgsBase, "messages")) {
                List<String> lists = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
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
            List<String> lists = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                    scanner, peerDlgsDesc, peerDlgsDesc, "Ljava/util/ArrayList;");
            if (lists.size() >= 2) {
                ctx.addField("TLRPC$TL_messages_peerDialogs", "dialogs", lists.get(0));
                ctx.addField("TLRPC$TL_messages_peerDialogs", "messages", lists.get(1));
            }
        }

        // 3. TLRPC$updates_ChannelDifference (dialog, messages) from TL_updates_channelDifferenceTooLong
        String chDiffSubDesc = ctx.classMap.containsKey(ClassNames.TL_UPDATES_CHANNEL_DIFFERENCE_TOO_LONG)
                ? found.get(ClassNames.TL_UPDATES_CHANNEL_DIFFERENCE_TOO_LONG) : null;
        String chDiffBase = TgnetConstructorResolver.findTlBaseClass(scanner, chDiffSubDesc, tlObjectDesc);
        if (chDiffSubDesc != null && chDiffBase != null && dialogBase != null) {
            if (!MappingContext.hasFieldNamed(scanner, chDiffBase, "dialog")) {
                String dlgField = scanner.findSingleField(chDiffBase, false, dialogBase);
                if (dlgField != null) {
                    ctx.addField("TLRPC$updates_ChannelDifference", "dialog", dlgField);
                }
            }
            if (!MappingContext.hasFieldNamed(scanner, chDiffBase, "messages")) {
                String msgListField = TgnetConstructorResolver.findFirstFieldAfterTypeInSerialize(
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
            chatFullBaseDesc = TgnetConstructorResolver.findTlBaseClass(scanner, channelFullSubDesc, tlObjectDesc);
        }
        if (chatFullBaseDesc != null) {
            ctx.addClass(ClassNames.TLRPC_CHAT_FULL, chatFullBaseDesc);
        }
        if (chatFullBaseDesc != null
                && (!MappingContext.hasFieldNamed(scanner, chatFullBaseDesc, "read_inbox_max_id")
                || !MappingContext.hasFieldNamed(scanner, chatFullBaseDesc, "unread_count")
                || !MappingContext.hasFieldNamed(scanner, chatFullBaseDesc, "id")
                || !MappingContext.hasFieldNamed(scanner, chatFullBaseDesc, "migrated_from_chat_id")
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
                List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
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
                List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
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

        // 7b. TL_channels_deleteMessages (channel, id) & TL_messages_deleteMessages (flags, id, revoke)
        String delChDesc = ctx.classMap.containsKey(ClassNames.TL_CHANNELS_DELETE_MESSAGES)
                ? found.get(ClassNames.TL_CHANNELS_DELETE_MESSAGES) : null;
        if (delChDesc != null) {
            if (inputChannelBaseDesc != null && !MappingContext.hasFieldNamed(scanner, delChDesc, "channel")) {
                String cf = scanner.findSingleField(delChDesc, false, inputChannelBaseDesc);
                if (cf != null) ctx.addField("TLRPC$TL_channels_deleteMessages", "channel", cf);
            }
            if (!MappingContext.hasFieldNamed(scanner, delChDesc, "id")) {
                String idf = scanner.findSingleField(delChDesc, false, "Ljava/util/ArrayList;");
                if (idf != null) ctx.addField("TLRPC$TL_channels_deleteMessages", "id", idf);
            }
        }
        String delMsgDesc = ctx.classMap.containsKey(ClassNames.TL_MESSAGES_DELETE_MESSAGES)
                ? found.get(ClassNames.TL_MESSAGES_DELETE_MESSAGES) : null;
        if (delMsgDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, delMsgDesc, "flags")) {
                String ff = scanner.findSingleField(delMsgDesc, false, "I");
                if (ff != null) ctx.addField("TLRPC$TL_messages_deleteMessages", "flags", ff);
            }
            if (!MappingContext.hasFieldNamed(scanner, delMsgDesc, "id")) {
                String idf = scanner.findSingleField(delMsgDesc, false, "Ljava/util/ArrayList;");
                if (idf != null) ctx.addField("TLRPC$TL_messages_deleteMessages", "id", idf);
            }
            if (!MappingContext.hasFieldNamed(scanner, delMsgDesc, "revoke")) {
                String rf = scanner.findSingleField(delMsgDesc, false, "Z");
                if (rf != null) ctx.addField("TLRPC$TL_messages_deleteMessages", "revoke", rf);
            }
        }

        // 7c. TL_channels_deleteParticipantHistory (channel, participant) & TL_chatAdminRights (delete_messages, anonymous)
        String delPartDesc = ctx.classMap.containsKey(ClassNames.TL_CHANNELS_DELETE_PARTICIPANT_HISTORY)
                ? found.get(ClassNames.TL_CHANNELS_DELETE_PARTICIPANT_HISTORY) : null;
        if (delPartDesc != null) {
            if (inputChannelBaseDesc != null && !MappingContext.hasFieldNamed(scanner, delPartDesc, "channel")) {
                String cf = scanner.findSingleField(delPartDesc, false, inputChannelBaseDesc);
                if (cf != null) ctx.addField("TLRPC$TL_channels_deleteParticipantHistory", "channel", cf);
            }
            if (inputPeerDesc != null && !MappingContext.hasFieldNamed(scanner, delPartDesc, "participant")) {
                String pf = scanner.findSingleField(delPartDesc, false, inputPeerDesc);
                if (pf != null) ctx.addField("TLRPC$TL_channels_deleteParticipantHistory", "participant", pf);
            }
        }
        String adminRightsDesc = ctx.classMap.containsKey(ClassNames.TL_CHAT_ADMIN_RIGHTS)
                ? found.get(ClassNames.TL_CHAT_ADMIN_RIGHTS) : null;
        if (adminRightsDesc != null) {
            if (!MappingContext.hasFieldNamed(scanner, adminRightsDesc, "delete_messages")
                    || !MappingContext.hasFieldNamed(scanner, adminRightsDesc, "anonymous")) {
                // MTProto TL_chatAdminRights serializeToStream Z order:
                // [0]=change_info, [1]=post_messages, [2]=edit_messages, [3]=delete_messages,
                // [4]=ban_users, [5]=invite_users, [6]=pin_messages, [7]=add_admins, [8]=anonymous
                List<String> bools = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                        scanner, adminRightsDesc, adminRightsDesc, "Z");
                if (bools.size() >= 4 && !MappingContext.hasFieldNamed(scanner, adminRightsDesc, "delete_messages")) {
                    ctx.addField("TLRPC$TL_chatAdminRights", "delete_messages", bools.get(3));
                }
                if (bools.size() >= 9 && !MappingContext.hasFieldNamed(scanner, adminRightsDesc, "anonymous")) {
                    ctx.addField("TLRPC$TL_chatAdminRights", "anonymous", bools.get(8));
                }
            }
            String chatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT);
            if (chatDesc != null && MappingContext.hasClass(scanner, chatDesc)
                    && !MappingContext.hasFieldNamed(scanner, chatDesc, "admin_rights")) {
                String arf = scanner.findSingleField(chatDesc, false, adminRightsDesc);
                if (arf != null) ctx.addField("TLRPC$Chat", "admin_rights", arf);
            }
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
                List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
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
            List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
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
                    pf = TgnetConstructorResolver.findNthReadFieldInSerialize(scanner, getReadDateDesc, getReadDateDesc, inputPeerDesc, 0);
                }
                if (pf != null) ctx.addField("TLRPC$TL_messages_getOutboxReadDate", "peer", pf);
            }
            if (!MappingContext.hasFieldNamed(scanner, getReadDateDesc, "msg_id")) {
                String mf = scanner.findSingleField(getReadDateDesc, false, "I");
                if (mf == null) {
                    mf = TgnetConstructorResolver.findNthReadFieldInSerialize(scanner, getReadDateDesc, getReadDateDesc, "I", 0);
                }
                if (mf != null) ctx.addField("TLRPC$TL_messages_getOutboxReadDate", "msg_id", mf);
            }
        }

        String outboxReadDateDesc = ctx.classMap.containsKey(ClassNames.TL_OUTBOX_READ_DATE)
                ? found.get(ClassNames.TL_OUTBOX_READ_DATE) : null;
        if (outboxReadDateDesc != null && !MappingContext.hasFieldNamed(scanner, outboxReadDateDesc, "date")) {
            String df = scanner.findSingleField(outboxReadDateDesc, false, "I");
            if (df == null) {
                df = TgnetConstructorResolver.findNthReadFieldInSerialize(scanner, outboxReadDateDesc, outboxReadDateDesc, "I", 0);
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
        DexScanner.MethodInfo ser = TgnetConstructorResolver.findLargestSerializeMethod(scanner, channelFullSubDesc);
        if (ser == null) return;
        List<String> longs = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                scanner, channelFullSubDesc, chatFullBaseDesc, "J");
        // MTProto TL_channelFull serializeToStream J order: [0]=id, [1]=migrated_from_chat_id, [2]=linked_chat_id
        if (MappingContext.hasFieldNamed(scanner, chatFullBaseDesc, "migrated_from_chat_id")) {
            ctx.addField("TLRPC$ChatFull", "migrated_from_chat_id", "migrated_from_chat_id");
        } else if (longs.size() >= 2) {
            ctx.addField("TLRPC$ChatFull", "migrated_from_chat_id", longs.get(1));
        }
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
                if ("I".equals(f.typeDesc) && !f.name.equals(flagsField) && !consecutiveInts.contains(f.name)) {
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
    static void resolveObfuscatedMediaFields(MappingContext ctx, DexScanner scanner, String tlObjectDesc) {
        if (tlObjectDesc == null) return;
        String mediaCls = ctx.classMap.get("org.telegram.tgnet.TLRPC$MessageMedia");
        String docCls = ctx.classMap.get("org.telegram.tgnet.TLRPC$Document");
        String mediaDesc = mediaCls != null ? DexScanner.javaToDesc(mediaCls) : null;
        String docDesc = docCls != null ? DexScanner.javaToDesc(docCls) : null;
        String peerCls = ctx.classMap.get("org.telegram.tgnet.TLRPC$Peer");
        String peerDesc = peerCls != null ? DexScanner.javaToDesc(peerCls) : null;

        // 1. TLRPC$Document#mime_type (unique String write in readParams), #thumbs & #attributes (first/last ArrayList in serializeToStream)
        if (docDesc != null) {
            if (MappingContext.hasFieldNamed(scanner, docDesc, "thumbs")) {
                ctx.addField("TLRPC$Document", "thumbs", "thumbs");
            }
            if (!MappingContext.hasFieldNamed(scanner, docDesc, "mime_type")) {
                final String docDescFinal = docDesc;
                scanner.findClassByPredicate(null, docDescFinal, (desc, fields, methods) -> {
                    boolean gotMime = ctx.fieldMap.containsKey("TLRPC$Document#mime_type");
                    boolean gotAttrs = ctx.fieldMap.containsKey("TLRPC$Document#attributes");
                    boolean gotThumbs = ctx.fieldMap.containsKey("TLRPC$Document#thumbs");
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
                        } else if ((!gotAttrs || !gotThumbs) && !m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                                && m.getInsnsSize() > 50) {
                            List<String> lists = new ArrayList<>();
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, docDescFinal)) {
                                if ("Ljava/util/ArrayList;".equals(rf.typeDesc) && !lists.contains(rf.name)) {
                                    lists.add(rf.name);
                                }
                            }
                            if (lists.size() >= 2) {
                                if (!gotThumbs) {
                                    ctx.addField("TLRPC$Document", "thumbs", lists.get(0));
                                    gotThumbs = true;
                                }
                                if (!gotAttrs) {
                                    ctx.addField("TLRPC$Document", "attributes", lists.get(lists.size() - 1));
                                    gotAttrs = true;
                                }
                            }
                        }
                    }
                    return gotMime && gotAttrs && gotThumbs;
                });
            }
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

}
