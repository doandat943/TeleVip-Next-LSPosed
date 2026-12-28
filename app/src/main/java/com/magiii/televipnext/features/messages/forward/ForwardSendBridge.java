package com.magiii.televipnext.features.messages.forward;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingHooks;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Single reflection boundary for Telegram's {@code SendMessagesHelper}, {@code SendMessageParams},
 * {@code SendingMediaInfo}, and local copied {@code TLRPC$TL_document} construction.
 */
public final class ForwardSendBridge {

    private ForwardSendBridge() {}

    /**
     * Resolved album-grouping target on {@code SendMessagesHelper$SendMessageParams}.
     * Groups server-ref albums via the {@code params} {@link HashMap}
     * ({@code "groupId"} + {@code "final"}).
     */
    static final class AlbumGroupingBinding {
        final Field paramsMapField;

        AlbumGroupingBinding(Field paramsMapField) {
            this.paramsMapField = paramsMapField;
        }

        boolean hasParamsMap() {
            return paramsMapField != null;
        }
    }

    interface ParamTypePredicate {
        boolean test(Class<?>[] paramTypes);
    }

    static AlbumGroupingBinding resolveAlbumGroupingBinding(Class<?> paramsCls) {
        if (paramsCls == null) return null;
        return resolveAlbumGroupingBinding(
                paramsCls,
                Obfuscate.getFieldName("SendMessageParams", "params"));
    }

    static AlbumGroupingBinding resolveAlbumGroupingBinding(
            Class<?> paramsCls,
            String mappedParamsMap) {
        if (paramsCls == null) return null;

        Field paramsMapField = findMapField(paramsCls, mappedParamsMap, "params");
        if (paramsMapField == null) {
            paramsMapField = findUniqueHashMapField(paramsCls);
        }
        if (paramsMapField == null) {
            return null;
        }
        paramsMapField.setAccessible(true);
        return new AlbumGroupingBinding(paramsMapField);
    }

    @SuppressWarnings("unchecked")
    static boolean applyAlbumGrouping(
            AlbumGroupingBinding binding, Object params, long groupId, boolean isFinal) {
        if (binding == null || !binding.hasParamsMap() || params == null || groupId == 0L) return false;
        try {
            Object existing = binding.paramsMapField.get(params);
            HashMap<String, String> map;
            if (existing instanceof HashMap) {
                map = (HashMap<String, String>) existing;
            } else {
                map = new HashMap<>();
                binding.paramsMapField.set(params, map);
            }
            map.put("groupId", Long.toString(groupId));
            if (isFinal) {
                map.put("final", "1");
            } else {
                map.remove("final");
            }
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static boolean shouldAssignTopicReply(int msgObjIdx) {
        return msgObjIdx == 0 || msgObjIdx == 1;
    }

    static void applyMonoForumPeer(Object params, long monoForumPeer) {
        if (params == null || monoForumPeer == 0L) return;
        Field f = MappedReflect.resolveField(params.getClass(), "SendMessageParams", "monoForumPeer");
        if (f != null && f.getType() == long.class) {
            try {
                f.setAccessible(true);
                f.setLong(params, monoForumPeer);
            } catch (Throwable ignored) {}
        }
    }

    static void applyMediaSpoiler(Object params, boolean hasMediaSpoiler) {
        if (params == null || !hasMediaSpoiler) return;
        MappedReflect.setBoolean(params, "SendMessageParams", "hasMediaSpoilers", true);
    }

    static Object getSendMessagesHelperInstance(Class<?> smhClass, int account) {
        if (smhClass == null) return null;
        String getInst = Obfuscate.getMethodName("SendMessagesHelper", "getInstance");
        String methodName = ForwardAsCopyAttribution.isEmptyStr(getInst) ? "getInstance" : getInst;
        try {
            Method m = ReflectHelper.findMethodExactIfExists(smhClass, methodName, int.class);
            if (m == null && !"getInstance".equals(methodName)) {
                m = ReflectHelper.findMethodExactIfExists(smhClass, "getInstance", int.class);
            }
            if (m == null) {
                Method unique = null;
                for (Method cand : smhClass.getDeclaredMethods()) {
                    if (Modifier.isStatic(cand.getModifiers()) && cand.getReturnType() == smhClass
                            && !cand.isSynthetic() && !cand.isBridge()) {
                        Class<?>[] pt = cand.getParameterTypes();
                        if (pt.length == 1 && pt[0] == int.class) {
                            if (unique != null) {
                                unique = null;
                                break;
                            }
                            unique = cand;
                        }
                    }
                }
                m = unique;
            }
            if (m != null && Modifier.isStatic(m.getModifiers())) {
                m.setAccessible(true);
                return m.invoke(null, account);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return null;
    }

    static Object getAccountInstance(int account) {
        Class<?> accCls = ClassLoad.getClass(ClassNames.ACCOUNT_INSTANCE, Utils.classLoader, false);
        if (accCls == null) return null;
        String getInst = Obfuscate.getMethodName("AccountInstance", "getInstance");
        if (ForwardAsCopyAttribution.isEmptyStr(getInst)) getInst = "getInstance";
        try {
            return ReflectHelper.callStaticMethod(accCls, getInst, account);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    static boolean sendTextParams(
            Object smh, String text, long peer, Object replyToTopMsg, long monoForumPeer,
            Object webPage, ArrayList<Object> entities,
            boolean notify, int scheduleDate, int scheduleRepeat) {
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (paramsCls == null) return false;
        String ofText = resolveParamsFactoryName("ofText");

        Method best = findStaticParamsFactory(paramsCls, ofText, pt ->
                pt.length >= 12 && pt.length <= 16 && pt[0] == String.class && pt[1] == long.class);
        if (best == null) return false;

        Object[] args = buildCommonFactoryArgs(
                best.getParameterTypes(), text, peer, replyToTopMsg,
                webPage, entities, notify, scheduleDate, scheduleRepeat, true);
        Object params = invokeStatic(best, args);
        return invokeSendMessageParams(smh, params, monoForumPeer, false);
    }

    static boolean sendMediaParams(
            Object smh, Object media, long peer, Object replyToTopMsg, long monoForumPeer,
            boolean notify, int scheduleDate) {
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (paramsCls == null) return false;
        String ofMedia = resolveParamsFactoryName("ofMedia");

        Method best = findStaticParamsFactory(paramsCls, ofMedia, pt ->
                pt.length >= 8 && pt.length <= 10 && pt[0].isInstance(media) && pt[1] == long.class);
        if (best == null) return false;

        Object[] args = buildCommonFactoryArgs(
                best.getParameterTypes(), media, peer, replyToTopMsg,
                null, null, notify, scheduleDate, 0, false);
        Object params = invokeStatic(best, args);
        return invokeSendMessageParams(smh, params, monoForumPeer, false);
    }

    static boolean sendContactParams(
            Object smh, Object media, String phone, long peer,
            Object replyToTopMsg, long monoForumPeer, boolean notify, int scheduleDate, int scheduleRepeat) {
        try {
            Object user = ClassLoad.newTlInstance(ClassNames.TLRPC_TL_USER_CONTACT_OLD2);
            if (user == null) {
                Class<?> userOldCls = ReflectHelper.findClassIfExists(ClassNames.TLRPC_TL_USER_CONTACT_OLD2, Utils.classLoader);
                if (userOldCls == null) return false;
                user = newNoArgInstance(userOldCls);
                if (user == null) return false;
            }
            MappedReflect.setObject(user, "TLRPC$User", "phone", phone);
            MappedReflect.setObject(user, "TLRPC$User", "first_name", MappedReflect.getString(media, "TLRPC$MessageMedia", "first_name"));
            MappedReflect.setObject(user, "TLRPC$User", "last_name", MappedReflect.getString(media, "TLRPC$MessageMedia", "last_name"));
            MappedReflect.setLong(user, "TLRPC$User", "id", MappedReflect.getLong(media, "TLRPC$MessageMedia", "user_id", 0L));

            Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
            if (paramsCls == null) return false;
            String ofUser = resolveParamsFactoryName("ofUser");

            final Object contactUser = user;
            Method best = findStaticParamsFactory(paramsCls, ofUser, pt ->
                    pt.length >= 8 && pt.length <= 10 && pt[0].isInstance(contactUser) && pt[1] == long.class);
            if (best == null) return false;

            Object[] args = buildCommonFactoryArgs(
                    best.getParameterTypes(), contactUser, peer, replyToTopMsg,
                    null, null, notify, scheduleDate, scheduleRepeat, false);
            Object params = invokeStatic(best, args);
            return invokeSendMessageParams(smh, params, monoForumPeer, false);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static boolean sendStickerDocument(
            Object smh, Object document, long peer,
            Object replyToTopMsg, long monoForumPeer, boolean notify, int scheduleDate, int scheduleRepeat) {
        Object params = buildExistingDocumentParams(
                document, null, peer, replyToTopMsg, null, null, notify, scheduleDate, scheduleRepeat, null, false);
        return params != null && invokeSendMessageParams(smh, params, monoForumPeer, false);
    }

    static Object buildExistingPhotoParams(
            Object photo, File localFile, long peer, Object replyToTopMsg,
            String caption, ArrayList<Object> entities, boolean notify,
            int scheduleDate, int scheduleRepeat, Object parentObj, boolean hasMediaSpoiler) {
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (paramsCls == null) return null;

        Method best = null;
        for (Method m : paramsCls.getDeclaredMethods()) {
            Class<?>[] pt = m.getParameterTypes();
            if (!Modifier.isStatic(m.getModifiers()) || !paramsCls.isAssignableFrom(m.getReturnType())) continue;
            if (pt.length < 25 || pt[0] != String.class || pt[1] != String.class) continue;
            for (Class<?> t : pt) {
                if (t.isInstance(photo)) {
                    if (best == null || pt.length > best.getParameterTypes().length) {
                        best = m;
                    }
                    break;
                }
            }
        }
        if (best == null) return null;

        String localPath = (localFile != null && localFile.exists()) ? localFile.getAbsolutePath() : null;
        Object[] args = buildExistingPhotoArgs(best.getParameterTypes(), photo, peer, replyToTopMsg,
                caption, localPath, entities, parentObj, notify, scheduleDate, scheduleRepeat);
        Object params = invokeStatic(best, args);
        applyMediaSpoiler(params, hasMediaSpoiler);
        return params;
    }

    static Object[] buildExistingPhotoArgs(
            Class<?>[] pt, Object photo, long peer, Object replyToTopMsg,
            String caption, String localPath, ArrayList<Object> entities,
            Object parentObj, boolean notify, int scheduleDate, int scheduleRepeat) {
        Object[] args = new Object[pt.length];
        int totalBools = 0;
        for (Class<?> t : pt) {
            if (t == boolean.class) totalBools++;
        }
        int notifyBoolIdx = (totalBools > 4) ? (totalBools - 3) : 1;

        int strIdx = 0;
        int boolIdx = 0;
        int intIdx = 0;
        int longIdx = 0;
        int listIdx = 0;
        int msgObjIdx = 0;
        for (int i = 0; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (t == String.class) {
                if (strIdx == 1) args[i] = caption;
                else if (strIdx == 2) args[i] = localPath;
                strIdx++;
            } else if (photo != null && t != Object.class && t.isInstance(photo) && args[i] == null && i > 1 && i < 10) {
                args[i] = photo;
            } else if (t == long.class) {
                args[i] = (longIdx == 0) ? peer : 0L;
                longIdx++;
            } else if (t == boolean.class) {
                args[i] = (boolIdx == notifyBoolIdx) ? notify : Boolean.FALSE;
                boolIdx++;
            } else if (t == int.class) {
                args[i] = (intIdx == 0) ? scheduleDate : (intIdx == 1 ? scheduleRepeat : 0);
                intIdx++;
            } else if (t == ArrayList.class) {
                args[i] = (listIdx == 0) ? entities : null;
                listIdx++;
            } else if (t == Object.class) {
                args[i] = parentObj;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        return args;
    }

    static Object buildExistingDocumentParams(
            Object document, File localFile, long peer, Object replyToTopMsg,
            String caption, ArrayList<Object> entities, boolean notify,
            int scheduleDate, int scheduleRepeat, Object parentObj, boolean hasMediaSpoiler) {
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (paramsCls == null) return null;
        String ofDoc = resolveParamsFactoryName("ofDocument");

        Method best = findStaticParamsFactory(paramsCls, ofDoc, pt ->
                pt.length >= 15 && pt[0].isInstance(document));
        if (best == null) return null;

        String localPath = (localFile != null && localFile.exists()) ? localFile.getAbsolutePath() : null;
        Object[] args = buildExistingDocumentArgs(best.getParameterTypes(), document, peer, replyToTopMsg,
                caption, localPath, entities, parentObj, notify, scheduleDate, scheduleRepeat);
        Object params = invokeStatic(best, args);
        applyMediaSpoiler(params, hasMediaSpoiler);
        return params;
    }

    static Object[] buildExistingDocumentArgs(
            Class<?>[] pt, Object document, long peer, Object replyToTopMsg,
            String caption, String localPath, ArrayList<Object> entities,
            Object parentObj, boolean notify, int scheduleDate, int scheduleRepeat) {
        Object[] args = new Object[pt.length];
        args[0] = document;
        int strIdx = 0;
        int intIdx = 0;
        int boolIdx = 0;
        int longIdx = 0;
        int listIdx = 0;
        int msgObjIdx = 0;
        for (int i = 1; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (t == long.class) {
                args[i] = (longIdx == 0) ? peer : 0L;
                longIdx++;
            } else if (t == String.class) {
                if (strIdx == 0) args[i] = localPath;
                else if (strIdx == 1) args[i] = caption;
                strIdx++;
            } else if (t == ArrayList.class) {
                args[i] = (listIdx == 0) ? entities : null;
                listIdx++;
            } else if (t == boolean.class) {
                args[i] = (boolIdx == 0) ? notify : Boolean.FALSE;
                boolIdx++;
            } else if (t == int.class) {
                args[i] = (intIdx == 0) ? scheduleDate : (intIdx == 1 ? scheduleRepeat : 0);
                intIdx++;
            } else if (t == Object.class) {
                args[i] = parentObj;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        return args;
    }

    static boolean sendLocalDocumentAsCopy(
            Object smh, Object origDocument, File localFile, String fallbackMime,
            ArrayList<Object> attributes, ForwardOptions opts,
            String caption, ArrayList<Object> entities, boolean hasMediaSpoiler) {
        if (smh == null || localFile == null || !localFile.isFile()) return false;
        try {
            Object freshDoc = createFreshLocalDocument(origDocument, localFile, fallbackMime, attributes);
            if (freshDoc == null) return false;
            Object params = buildExistingDocumentParams(
                    freshDoc, localFile, opts.peer, opts.replyToTopMsg,
                    caption, entities, opts.notify, opts.scheduleDate, opts.scheduleRepeat,
                    null, hasMediaSpoiler);
            return params != null && invokeSendMessageParams(smh, params, opts.monoForumPeer, hasMediaSpoiler);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static Object createFreshLocalDocument(
            Object origDocument, File localFile, String fallbackMime, ArrayList<Object> attributes) {
        Class<?> tlDocCls = ClassLoad.getClass(ClassNames.TLRPC_TL_DOCUMENT, Utils.classLoader, false);
        if (tlDocCls == null) return null;
        Object freshDoc = ClassLoad.instantiateTlClass(
                tlDocCls, Obfuscate.getTlDiscriminator(ClassNames.TLRPC_TL_DOCUMENT));
        if (freshDoc == null) freshDoc = newNoArgInstance(tlDocCls);
        if (freshDoc == null) return null;

        MappedReflect.setLong(freshDoc, "TLRPC$Document", "id", 0L);
        MappedReflect.setLong(freshDoc, "TLRPC$Document", "access_hash", 0L);
        MappedReflect.setInt(freshDoc, "TLRPC$Document", "dc_id", 0);
        MappedReflect.setObject(freshDoc, "TLRPC$Document", "file_reference", new byte[0]);
        MappedReflect.setInt(freshDoc, "TLRPC$Document", "date", (int) (System.currentTimeMillis() / 1000L));
        MappedReflect.setLong(freshDoc, "TLRPC$Document", "size", localFile.length());
        String origMime = origDocument != null
                ? MappedReflect.getString(origDocument, "TLRPC$Document", "mime_type")
                : null;
        MappedReflect.setObject(freshDoc, "TLRPC$Document", "mime_type",
                !ForwardAsCopyAttribution.isEmptyStr(origMime) ? origMime : fallbackMime);
        MappedReflect.setObject(freshDoc, "TLRPC$Document", "attributes",
                attributes != null ? attributes : new ArrayList<>());
        MappedReflect.setObject(freshDoc, "TLRPC$Document", "thumbs", new ArrayList<>());
        return freshDoc;
    }

    static Object createFilenameAttribute(String fileName) {
        if (ForwardAsCopyAttribution.isEmptyStr(fileName)) return null;
        Object attr = ClassLoad.newTlInstance(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_FILENAME);
        if (attr == null) return null;
        if (!MappedReflect.setObject(attr, "TLRPC$DocumentAttribute", "file_name", fileName)) {
            return null;
        }
        return attr;
    }

    static boolean sendVoiceFileAsCopy(
            Object smh, Object origDocument, File localFile, ForwardOptions opts,
            String caption, ArrayList<Object> entities) {
        if (smh == null || localFile == null || !localFile.isFile()) return false;
        try {
            Object freshAttr = newTlOrNoArg(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO);
            if (freshAttr == null) return false;

            Object origAttr = ForwardAsCopyMediaResolver.findDocumentAttribute(
                    origDocument, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, "AttributeAudio");
            byte[] waveform = null;
            if (origAttr != null) {
                Object waveObj = MappedReflect.getObject(origAttr, "TLRPC$DocumentAttribute", "waveform");
                if (waveObj instanceof byte[]) {
                    waveform = (byte[]) waveObj;
                }
            }
            double durationSec = readAttrDurationSeconds(origAttr, localFile);

            MappedReflect.setBoolean(freshAttr, "TLRPC$DocumentAttribute", "voice", true);
            int attrFlags = 1024 | (waveform != null && waveform.length > 0 ? 4 : 0);
            MappedReflect.setInt(freshAttr, "TLRPC$DocumentAttribute", "flags", attrFlags);
            applyDurationToDocumentAttr(freshAttr, durationSec);
            if (waveform != null && waveform.length > 0) {
                MappedReflect.setObject(freshAttr, "TLRPC$DocumentAttribute", "waveform", waveform.clone());
            }

            ArrayList<Object> attrs = new ArrayList<>(1);
            attrs.add(freshAttr);
            return sendLocalDocumentAsCopy(smh, origDocument, localFile, "audio/ogg", attrs, opts, caption, entities, false);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static boolean sendRoundVideoFileAsCopy(
            Object smh, Object origDocument, File localFile, ForwardOptions opts,
            String caption, ArrayList<Object> entities) {
        if (smh == null || localFile == null || !localFile.isFile()) return false;
        try {
            Object freshAttr = newTlOrNoArg(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO);
            if (freshAttr == null) return false;

            Object origAttr = ForwardAsCopyMediaResolver.findDocumentAttribute(
                    origDocument, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, "AttributeVideo");
            double durationSec = readAttrDurationSeconds(origAttr, localFile);

            MappedReflect.setBoolean(freshAttr, "TLRPC$DocumentAttribute", "round_message", true);
            MappedReflect.setInt(freshAttr, "TLRPC$DocumentAttribute", "flags", 1 | 2);
            Field durField = applyDurationToDocumentAttr(freshAttr, durationSec);

            try {
                if (origAttr != null && origAttr.getClass() == freshAttr.getClass()) {
                    Field flagsField = MappedReflect.resolveField(freshAttr.getClass(), "TLRPC$DocumentAttribute", "flags");
                    for (Class<?> c = freshAttr.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                        for (Field fld : c.getDeclaredFields()) {
                            int mod = fld.getModifiers();
                            if (Modifier.isStatic(mod) || Modifier.isFinal(mod) || fld.getType() != int.class) continue;
                            if (fld.equals(flagsField) || fld.equals(durField)) continue;
                            fld.setAccessible(true);
                            int v = fld.getInt(origAttr);
                            if (v > 0) fld.setInt(freshAttr, v);
                        }
                    }
                }
                Field wField = ReflectHelper.findFieldIfExists(freshAttr.getClass(), "w");
                Field hField = ReflectHelper.findFieldIfExists(freshAttr.getClass(), "h");
                if (wField != null && wField.getType() == int.class && wField.getInt(freshAttr) <= 0) {
                    wField.setInt(freshAttr, 384);
                }
                if (hField != null && hField.getType() == int.class && hField.getInt(freshAttr) <= 0) {
                    hField.setInt(freshAttr, 384);
                }
            } catch (Throwable ignored) {}

            ArrayList<Object> attrs = new ArrayList<>(1);
            attrs.add(freshAttr);
            return sendLocalDocumentAsCopy(smh, origDocument, localFile, "video/mp4", attrs, opts, caption, entities, false);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static final class VideoMetadata {
        final int width;
        final int height;
        final double durationSec;
        final boolean nosound;
        final boolean isAnimated;

        VideoMetadata(int width, int height, double durationSec, boolean nosound, boolean isAnimated) {
            this.width = Math.max(0, width);
            this.height = Math.max(0, height);
            this.durationSec = durationSec > 0.0 ? durationSec : 0.0;
            this.nosound = nosound;
            this.isAnimated = isAnimated;
        }
    }

    static int[] normalizeVideoDimensions(int w, int h, int rotationDegrees) {
        int safeW = Math.max(0, w);
        int safeH = Math.max(0, h);
        int rot = ((rotationDegrees % 360) + 360) % 360;
        if (rot == 90 || rot == 270) {
            return new int[]{safeH, safeW};
        }
        return new int[]{safeW, safeH};
    }

    private static VideoMetadata probeVideoMetadata(Object origDocument, File localFile) {
        int w = 0;
        int h = 0;
        double durationSec = 0.0;
        boolean nosound = false;
        boolean isAnimated = false;

        if (origDocument != null) {
            Object origAttr = ForwardAsCopyMediaResolver.findDocumentAttribute(
                    origDocument, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, "AttributeVideo");
            if (origAttr != null) {
                w = readPositiveIntAttr(origAttr, "w");
                h = readPositiveIntAttr(origAttr, "h");
                Object durObj = MappedReflect.getObject(origAttr, "TLRPC$DocumentAttribute", "duration");
                if (durObj instanceof Number) {
                    durationSec = ((Number) durObj).doubleValue();
                }
                nosound = MappedReflect.getBoolean(origAttr, "TLRPC$DocumentAttribute", "nosound", false)
                        || ((MappedReflect.getInt(origAttr, "TLRPC$DocumentAttribute", "flags", 0) & 16) != 0);
            }
            isAnimated = ForwardAsCopyMediaResolver.findDocumentAttribute(
                    origDocument, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_ANIMATED, "AttributeAnimated") != null;
        }

        if ((w <= 0 || h <= 0 || durationSec <= 0.0) && localFile != null && localFile.isFile()) {
            MediaMetadataRetriever mmr = null;
            try {
                mmr = new MediaMetadataRetriever();
                mmr.setDataSource(localFile.getAbsolutePath());
                int pw = w;
                int ph = h;
                if (pw <= 0) pw = parsePositiveInt(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                if (ph <= 0) ph = parsePositiveInt(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                if (w <= 0 || h <= 0) {
                    int rot = parseIntOrZero(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
                    int[] norm = normalizeVideoDimensions(pw, ph, rot);
                    if (w <= 0) w = norm[0];
                    if (h <= 0) h = norm[1];
                }
                if (durationSec <= 0.0) {
                    long durMs = parseLongOrZero(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                    if (durMs > 0L) durationSec = durMs / 1000.0;
                }
            } catch (Throwable ignored) {
            } finally {
                if (mmr != null) {
                    try { mmr.release(); } catch (Throwable ignored) {}
                }
            }
        }
        return new VideoMetadata(w, h, durationSec, nosound, isAnimated);
    }

    static Method findScaleAndSaveImageMethod(Class<?> imageLoaderCls, Class<?> photoSizeCls) {
        if (imageLoaderCls == null || photoSizeCls == null) return null;
        Method fallback = null;
        for (Method m : imageLoaderCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.isSynthetic() || m.isBridge()) continue;
            if (!photoSizeCls.isAssignableFrom(m.getReturnType())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (isTenArgScaleAndSave(pt, photoSizeCls) || isElevenArgScaleAndSave(pt, photoSizeCls)) {
                if ("scaleAndSaveImage".equals(m.getName())) {
                    m.setAccessible(true);
                    return m;
                }
                if (fallback == null) fallback = m;
            }
        }
        if (fallback != null) fallback.setAccessible(true);
        return fallback;
    }

    private static boolean isTenArgScaleAndSave(Class<?>[] pt, Class<?> photoSizeCls) {
        return pt.length == 10
                && pt[0].isAssignableFrom(photoSizeCls)
                && pt[1] == Bitmap.class
                && pt[2] == Bitmap.CompressFormat.class
                && pt[3] == float.class
                && pt[4] == float.class
                && pt[5] == int.class
                && pt[6] == boolean.class
                && pt[7] == int.class
                && pt[8] == int.class
                && pt[9] == boolean.class;
    }

    private static boolean isElevenArgScaleAndSave(Class<?>[] pt, Class<?> photoSizeCls) {
        return pt.length == 11
                && pt[0].isAssignableFrom(photoSizeCls)
                && pt[1] == Bitmap.class
                && pt[2] == Bitmap.CompressFormat.class
                && pt[3] == boolean.class
                && pt[4] == float.class
                && pt[5] == float.class
                && pt[6] == int.class
                && pt[7] == boolean.class
                && pt[8] == int.class
                && pt[9] == int.class
                && pt[10] == boolean.class;
    }

    static Object[] buildScaleAndSaveImageArgs(Class<?>[] pt, Bitmap bmp, int maxSide) {
        if (pt == null) return null;
        int quality = maxSide > 90 ? 80 : 55;
        if (pt.length == 10) {
            return new Object[]{
                    null, bmp, Bitmap.CompressFormat.JPEG,
                    (float) maxSide, (float) maxSide, quality,
                    Boolean.FALSE, 0, 0, Boolean.FALSE
            };
        }
        if (pt.length == 11) {
            return new Object[]{
                    null, bmp, Bitmap.CompressFormat.JPEG, Boolean.FALSE,
                    (float) maxSide, (float) maxSide, quality,
                    Boolean.FALSE, 0, 0, Boolean.FALSE
            };
        }
        return null;
    }

    private static Object createVideoThumbnailPhotoSize(File videoFile) {
        if (videoFile == null || !videoFile.isFile()) return null;
        File thumbFile = MainThread.isMainThread()
                ? ForwardMediaDownloadQueue.getCachedVideoThumbnail(videoFile)
                : ForwardMediaDownloadQueue.ensureVideoThumbnail(videoFile);
        if (thumbFile == null || !thumbFile.isFile()) return null;
        Bitmap bmp = null;
        try {
            bmp = BitmapFactory.decodeFile(thumbFile.getAbsolutePath());
            if (bmp == null) return null;
            Class<?> ilCls = ClassLoad.getClass(ClassNames.IMAGE_LOADER, Utils.classLoader, false);
            Class<?> psCls = ClassLoad.getClass(ClassNames.TLRPC_PHOTO_SIZE, Utils.classLoader, false);
            Method scaleM = findScaleAndSaveImageMethod(ilCls, psCls);
            if (scaleM == null) return null;
            int maxSide = Math.max(90, Math.min(512, Math.max(bmp.getWidth(), bmp.getHeight())));
            Object[] args = buildScaleAndSaveImageArgs(scaleM.getParameterTypes(), bmp, maxSide);
            return args != null ? scaleM.invoke(null, args) : null;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        } finally {
            if (bmp != null && !bmp.isRecycled()) {
                bmp.recycle();
            }
        }
    }

    static Object buildFreshLocalVideoDocument(Object origDocument, File localFile) {
        if (localFile == null || !localFile.isFile()) return null;
        Object freshAttr = newTlOrNoArg(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO);
        if (freshAttr == null) return null;

        VideoMetadata meta = probeVideoMetadata(origDocument, localFile);
        int attrFlags = 2; // supports_streaming
        MappedReflect.setBoolean(freshAttr, "TLRPC$DocumentAttribute", "supports_streaming", true);
        if (meta.nosound) {
            MappedReflect.setBoolean(freshAttr, "TLRPC$DocumentAttribute", "nosound", true);
            attrFlags |= 16;
        }
        MappedReflect.setInt(freshAttr, "TLRPC$DocumentAttribute", "flags", attrFlags);
        if (meta.width > 0) {
            MappedReflect.setInt(freshAttr, "TLRPC$DocumentAttribute", "w", meta.width);
        }
        if (meta.height > 0) {
            MappedReflect.setInt(freshAttr, "TLRPC$DocumentAttribute", "h", meta.height);
        }
        try {
            applyDurationToDocumentAttr(freshAttr, meta.durationSec > 0.0 ? meta.durationSec : 1.0);
        } catch (Throwable ignored) {}

        ArrayList<Object> attrs = new ArrayList<>(3);
        attrs.add(freshAttr);
        if (meta.isAnimated) {
            Object animAttr = newTlOrNoArg(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_ANIMATED);
            if (animAttr != null) {
                attrs.add(animAttr);
            }
        }
        String fileName = ForwardAsCopyMediaResolver.extractOriginalDocumentFileName(origDocument);
        if (ForwardAsCopyAttribution.isEmptyStr(fileName)) {
            fileName = ForwardAsCopyMediaResolver.sanitizeFileName(localFile.getName());
        }
        if (ForwardAsCopyAttribution.isEmptyStr(fileName)) {
            fileName = "video.mp4";
        }
        Object nameAttr = createFilenameAttribute(fileName);
        if (nameAttr != null) {
            attrs.add(nameAttr);
        }

        Object freshDoc = createFreshLocalDocument(origDocument, localFile, "video/mp4", attrs);
        if (freshDoc == null) return null;

        Object thumbPs = createVideoThumbnailPhotoSize(localFile);
        if (thumbPs != null) {
            ArrayList<Object> thumbs = new ArrayList<>(1);
            thumbs.add(thumbPs);
            MappedReflect.setObject(freshDoc, "TLRPC$Document", "thumbs", thumbs);
            int docFlags = MappedReflect.getInt(freshDoc, "TLRPC$Document", "flags", 0);
            MappedReflect.setInt(freshDoc, "TLRPC$Document", "flags", docFlags | 1);
        }
        return freshDoc;
    }

    static Object buildLocalVideoParams(
            Object origDocument, File localFile, ForwardOptions opts,
            String caption, ArrayList<Object> entities, boolean hasMediaSpoiler) {
        if (opts == null || localFile == null || !localFile.isFile()) return null;
        try {
            Object freshDoc = buildFreshLocalVideoDocument(origDocument, localFile);
            if (freshDoc == null) return null;
            return buildExistingDocumentParams(
                    freshDoc, localFile, opts.peer, opts.replyToTopMsg,
                    caption, entities, opts.notify, opts.scheduleDate, opts.scheduleRepeat,
                    null, hasMediaSpoiler);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    static boolean sendVideoFileAsCopy(
            Object smh, Object origDocument, File localFile, ForwardOptions opts,
            String caption, ArrayList<Object> entities, boolean hasMediaSpoiler) {
        if (smh == null || opts == null || localFile == null || !localFile.isFile()) return false;
        try {
            Object params = buildLocalVideoParams(origDocument, localFile, opts, caption, entities, hasMediaSpoiler);
            return params != null && invokeSendMessageParams(smh, params, opts.monoForumPeer, hasMediaSpoiler);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static int readPositiveIntAttr(Object attr, String fieldName) {
        try {
            int mapped = MappedReflect.getInt(attr, "TLRPC$DocumentAttribute", fieldName, 0);
            if (mapped > 0) return mapped;
            Field f = ReflectHelper.findFieldIfExists(attr.getClass(), fieldName);
            if (f != null && f.getType() == int.class) {
                f.setAccessible(true);
                int raw = f.getInt(attr);
                return raw > 0 ? raw : 0;
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private static int parsePositiveInt(String raw) {
        int v = parseIntOrZero(raw);
        return v > 0 ? v : 0;
    }

    private static int parseIntOrZero(String raw) {
        if (ForwardAsCopyAttribution.isEmptyStr(raw)) return 0;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static long parseLongOrZero(String raw) {
        if (ForwardAsCopyAttribution.isEmptyStr(raw)) return 0L;
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    static boolean sendPhotoFile(
            int account, File file, long peer, Object replyToTopMsg, long monoForumPeer,
            String caption, ArrayList<Object> entities,
            boolean notify, int scheduleDate, int scheduleRepeat) {
        Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Object accInst = getAccountInstance(account);
        if (smhClass == null || accInst == null) return false;

        String methodName = Obfuscate.getMethodName("SendMessagesHelper", "prepareSendingPhoto");
        if (ForwardAsCopyAttribution.isEmptyStr(methodName)) methodName = "prepareSendingPhoto";

        Method best = findStaticHelperMethod(smhClass, methodName, pt ->
                pt.length >= 18 && pt[0].isInstance(accInst)
                        && pt[1] == String.class && pt[3] == Uri.class && pt[4] == long.class);
        if (best == null) return false;

        Object[] args = buildPrepareSendingPhotoArgs(
                best.getParameterTypes(), accInst, file.getAbsolutePath(), peer,
                replyToTopMsg, monoForumPeer, caption, entities, notify, scheduleDate, scheduleRepeat);
        try {
            best.setAccessible(true);
            best.invoke(null, args);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static Object[] buildPrepareSendingPhotoArgs(
            Class<?>[] pt,
            Object accInst,
            String absPath,
            long peer,
            Object replyToTopMsg,
            long monoForumPeer,
            String caption,
            ArrayList<Object> entities,
            boolean notify,
            int scheduleDate,
            int scheduleRepeat) {
        Object[] args = new Object[pt.length];
        args[0] = accInst;
        args[1] = absPath;
        if (pt.length > 2 && pt[2] == String.class) {
            args[2] = absPath;
        }
        int totalIntsAfter2 = 0;
        for (int i = 2; i < pt.length; i++) {
            if (pt[i] == int.class) totalIntsAfter2++;
        }
        int boolIdx = 0;
        int intIdx = 0;
        int listIdx = 0;
        int longIdx = 0;
        int msgObjIdx = 0;
        for (int i = 2; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (i == 2 && t == String.class) continue;
            if (t == long.class) {
                args[i] = (longIdx == 0) ? peer : (longIdx == 3 ? monoForumPeer : 0L);
                longIdx++;
            } else if (t == boolean.class) {
                args[i] = (boolIdx == 0) ? notify : Boolean.FALSE;
                boolIdx++;
            } else if (t == int.class) {
                if (intIdx == 1) args[i] = scheduleDate;
                else if (intIdx == 2 && totalIntsAfter2 >= 3) args[i] = scheduleRepeat;
                else args[i] = 0;
                intIdx++;
            } else if (t == CharSequence.class) {
                args[i] = caption;
            } else if (t == ArrayList.class) {
                args[i] = (listIdx == 0) ? entities : null;
                listIdx++;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        return args;
    }

    static Object buildSendingMediaInfo(
            Class<?> smiClass, File file, boolean isVideo, String caption,
            ArrayList<Object> entities, boolean hasMediaSpoiler) {
        if (smiClass == null || file == null) return null;
        Object smi = newNoArgInstance(smiClass);
        if (smi == null) return null;
        String absPath = file.getAbsolutePath();
        if (!MappedReflect.setObject(smi, "SendingMediaInfo", "path", absPath)) {
            return null;
        }
        MappedReflect.setBoolean(smi, "SendingMediaInfo", "isVideo", isVideo);
        if (hasMediaSpoiler) {
            MappedReflect.setBoolean(smi, "SendingMediaInfo", "hasMediaSpoilers", true);
        }
        if (isVideo) {
            File thumb = MainThread.isMainThread()
                    ? ForwardMediaDownloadQueue.getCachedVideoThumbnail(file)
                    : ForwardMediaDownloadQueue.ensureVideoThumbnail(file);
            if (thumb != null) {
                MappedReflect.setObject(smi, "SendingMediaInfo", "thumbPath", thumb.getAbsolutePath());
            }
        }
        if (!ForwardAsCopyAttribution.isEmptyStr(caption)) {
            MappedReflect.setObject(smi, "SendingMediaInfo", "caption", caption);
        }
        if (entities != null && !entities.isEmpty()) {
            MappedReflect.setObject(smi, "SendingMediaInfo", "entities", entities);
        }
        return smi;
    }

    static boolean sendSingleFileAsMedia(
            int account, File file, boolean isVideo, boolean forceDocument,
            long peer, Object replyToTopMsg, long monoForumPeer,
            String caption, ArrayList<Object> entities, boolean hasMediaSpoiler,
            boolean notify, int scheduleDate, int scheduleRepeat) {
        try {
            Class<?> smiClass = ClassLoad.getClass(ClassNames.SENDING_MEDIA_INFO, Utils.classLoader, false);
            if (smiClass == null) return false;
            Object smi = buildSendingMediaInfo(smiClass, file, isVideo, caption, entities, hasMediaSpoiler);
            if (smi == null) return false;
            ArrayList<Object> mediaList = new ArrayList<>(1);
            mediaList.add(smi);
            return invokePrepareSendingMedia(
                    account, mediaList, peer, replyToTopMsg, monoForumPeer,
                    forceDocument, false, notify, scheduleDate, scheduleRepeat);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static boolean invokePrepareSendingMedia(
            int account, ArrayList<Object> mediaList, long peer,
            Object replyToTopMsg, long monoForumPeer, boolean forceDocument,
            boolean groupMedia, boolean notify, int scheduleDate, int scheduleRepeat) {
        Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Object accInst = getAccountInstance(account);
        if (smhClass == null || accInst == null) return false;

        String methodName = Obfuscate.getMethodName("SendMessagesHelper", "prepareSendingMedia");
        if (ForwardAsCopyAttribution.isEmptyStr(methodName)) methodName = "prepareSendingMedia";

        Method best = findStaticHelperMethod(smhClass, methodName, pt ->
                pt.length >= 18 && pt[0].isInstance(accInst)
                        && pt[1] == ArrayList.class && pt[2] == long.class);
        if (best == null) return false;

        Class<?>[] pt = best.getParameterTypes();
        Object[] args = new Object[pt.length];
        args[0] = accInst;
        args[1] = mediaList;
        args[2] = peer;
        int boolIdx = 0;
        int intIdx = 0;
        int longIdx = 0;
        int msgObjIdx = 0;
        for (int i = 3; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (t == long.class) {
                args[i] = (longIdx == 2) ? monoForumPeer : 0L;
                longIdx++;
            } else if (t == boolean.class) {
                if (boolIdx == 0) args[i] = forceDocument;
                else if (boolIdx == 1) args[i] = groupMedia;
                else if (boolIdx == 2) args[i] = notify;
                else args[i] = Boolean.FALSE;
                boolIdx++;
            } else if (t == int.class) {
                args[i] = (intIdx == 0) ? scheduleDate : (intIdx == 1 ? scheduleRepeat : 0);
                intIdx++;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        try {
            best.setAccessible(true);
            best.invoke(null, args);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    public static boolean sendDocumentFile(
            int account, File file, String mime, long peer, String caption, boolean notify) {
        if (file == null || !file.isFile() || peer == 0L) return false;
        return sendDocumentFileFallback(account, file, mime, peer, null, caption, notify);
    }

    static boolean sendDocumentFileFallback(
            int account, File file, String mime, long peer, Object replyToTopMsg,
            String caption, boolean notify) {
        Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Object accInst = getAccountInstance(account);
        if (smhClass == null || accInst == null) return false;

        String methodName = Obfuscate.getMethodName("SendMessagesHelper", "prepareSendingDocument");
        if (ForwardAsCopyAttribution.isEmptyStr(methodName)) methodName = "prepareSendingDocument";

        Method best = findStaticHelperMethod(smhClass, methodName, pt ->
                pt.length >= 12 && pt[0].isInstance(accInst)
                        && pt[1] == String.class && pt[2] == String.class && pt[3] == Uri.class
                        && pt[4] == String.class && pt[5] == String.class && pt[6] == long.class);
        if (best == null) return false;

        Class<?>[] pt = best.getParameterTypes();
        Object[] args = new Object[pt.length];
        args[0] = accInst;
        args[1] = file.getAbsolutePath();
        args[2] = file.getAbsolutePath();
        args[4] = caption;
        args[5] = mime;
        args[6] = peer;
        int boolIdx = 0;
        int msgObjIdx = 0;
        for (int i = 7; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (t == boolean.class) {
                args[i] = (boolIdx == 0) ? notify : Boolean.FALSE;
                boolIdx++;
            } else if (t == int.class) {
                args[i] = 0;
            } else if (t == long.class) {
                args[i] = 0L;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        try {
            best.setAccessible(true);
            best.invoke(null, args);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static boolean invokeSendMessageParams(
            Object smh, Object params, long monoForumPeer, boolean hasMediaSpoiler) {
        if (smh == null || params == null) return false;
        applyMonoForumPeer(params, monoForumPeer);
        applyMediaSpoiler(params, hasMediaSpoiler);
        String sendParamsName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageParams");
        if (ForwardAsCopyAttribution.isEmptyStr(sendParamsName) || "sendMessageParams".equals(sendParamsName)) {
            sendParamsName = "sendMessage";
        }
        try {
            ConfirmSendingHooks.markBypass(params);
            Method m = resolveSendMessageParamsMethod(smh.getClass(), sendParamsName, params.getClass());
            if (m != null) {
                m.setAccessible(true);
                m.invoke(smh, params);
                return true;
            }
            ReflectHelper.callMethod(smh, sendParamsName, params);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static Object newNoArgInstance(Class<?> cls) {
        if (cls == null) return null;
        try {
            Constructor<?> ctor = cls.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (Throwable ignored) {
            // R8 removes SendingMediaInfo's no-arg constructor; fall back to super-ctor/Unsafe allocation.
            try {
                return ReflectHelper.allocateInstance(cls);
            } catch (Throwable t) {
                Logger.e(t);
                return null;
            }
        }
    }

    private static Object newTlOrNoArg(String className) {
        Class<?> cls = ClassLoad.getClass(className, Utils.classLoader, false);
        if (cls == null) return null;
        Object inst = ClassLoad.instantiateTlClass(cls, Obfuscate.getTlDiscriminator(className));
        return inst != null ? inst : newNoArgInstance(cls);
    }

    private static String resolveParamsFactoryName(String logicalName) {
        String mapped = Obfuscate.getMethodName("SendMessageParams", logicalName);
        return (ForwardAsCopyAttribution.isEmptyStr(mapped) || logicalName.equals(mapped)) ? "of" : mapped;
    }

    private static Object[] buildCommonFactoryArgs(
            Class<?>[] pt, Object firstArg, long peer, Object replyToTopMsg,
            Object webPage, ArrayList<Object> entities,
            boolean notify, int scheduleDate, int scheduleRepeat, boolean firstBoolIsSearchLinks) {
        Object[] args = new Object[pt.length];
        args[0] = firstArg;
        args[1] = peer;
        int boolIdx = 0;
        int intIdx = 0;
        int msgObjIdx = 0;
        for (int i = 2; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (t == boolean.class) {
                if (firstBoolIsSearchLinks) {
                    if (boolIdx == 0) args[i] = webPage != null;
                    else if (boolIdx == 1) args[i] = notify;
                    else args[i] = Boolean.FALSE;
                } else {
                    args[i] = (boolIdx == 0) ? notify : Boolean.FALSE;
                }
                boolIdx++;
            } else if (t == int.class) {
                args[i] = (intIdx == 0) ? scheduleDate : (intIdx == 1 ? scheduleRepeat : 0);
                intIdx++;
            } else if (t == long.class) {
                args[i] = 0L;
            } else if (t == ArrayList.class) {
                args[i] = entities;
            } else if (webPage != null && t.isInstance(webPage)) {
                args[i] = webPage;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        return args;
    }

    private static Object invokeStatic(Method m, Object[] args) {
        try {
            m.setAccessible(true);
            return m.invoke(null, args);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static Method findStaticParamsFactory(
            Class<?> paramsCls, String preferredName, ParamTypePredicate predicate) {
        Method preferredBest = null;
        Method fallbackBest = null;
        for (Method m : paramsCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || !paramsCls.isAssignableFrom(m.getReturnType())
                    || m.isSynthetic() || m.isBridge()) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (!predicate.test(pt)) continue;
            if (preferredName != null && m.getName().equals(preferredName)) {
                if (preferredBest == null || pt.length > preferredBest.getParameterTypes().length) {
                    preferredBest = m;
                }
            } else if (fallbackBest == null || pt.length > fallbackBest.getParameterTypes().length) {
                fallbackBest = m;
            }
        }
        return preferredBest != null ? preferredBest : fallbackBest;
    }

    private static Method findStaticHelperMethod(
            Class<?> smhClass, String preferredName, ParamTypePredicate predicate) {
        Method preferredBest = null;
        Method fallbackBest = null;
        for (Method m : smhClass.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class
                    || m.isSynthetic() || m.isBridge()) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (!predicate.test(pt)) continue;
            if (preferredName != null && m.getName().equals(preferredName)) {
                if (preferredBest == null || pt.length > preferredBest.getParameterTypes().length) {
                    preferredBest = m;
                }
            } else if (fallbackBest == null || pt.length > fallbackBest.getParameterTypes().length) {
                fallbackBest = m;
            }
        }
        return preferredBest != null ? preferredBest : fallbackBest;
    }

    private static Method resolveSendMessageParamsMethod(Class<?> smhClass, String preferredName, Class<?> paramsCls) {
        Method byName = ReflectHelper.findMethodExactIfExists(smhClass, preferredName, paramsCls);
        if (byName != null && !Modifier.isStatic(byName.getModifiers())) {
            return byName;
        }
        if (!"sendMessage".equals(preferredName)) {
            Method raw = ReflectHelper.findMethodExactIfExists(smhClass, "sendMessage", paramsCls);
            if (raw != null && !Modifier.isStatic(raw.getModifiers())) {
                return raw;
            }
        }
        Method unique = null;
        for (Method m : smhClass.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class
                    || m.isSynthetic() || m.isBridge()) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 1 && pt[0].isAssignableFrom(paramsCls)) {
                if (unique != null) return null;
                unique = m;
            }
        }
        return unique;
    }

    private static boolean isMessageObjectParam(Class<?> t, Object replyToTopMsg) {
        Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (moCls != null && t == moCls) return true;
        if (t.getName().contains("MessageObject")) return true;
        return replyToTopMsg != null && t.isInstance(replyToTopMsg);
    }

    private static Field findMapField(Class<?> cls, String mappedName, String rawName) {
        if (!ForwardAsCopyAttribution.isEmptyStr(mappedName)) {
            Field f = ReflectHelper.findFieldIfExists(cls, mappedName);
            if (f != null && !Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) {
                return f;
            }
        }
        if (!rawName.equals(mappedName)) {
            Field f = ReflectHelper.findFieldIfExists(cls, rawName);
            if (f != null && !Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) {
                return f;
            }
        }
        return null;
    }

    private static Field findUniqueHashMapField(Class<?> cls) {
        Field unique = null;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.isSynthetic()) continue;
                if (f.getType() == HashMap.class) {
                    if (unique != null) return null;
                    unique = f;
                }
            }
        }
        return unique;
    }

    private static double readAttrDurationSeconds(Object origAttr, File localFile) {
        double durationSec = 0.0;
        if (origAttr != null) {
            Object durObj = MappedReflect.getObject(origAttr, "TLRPC$DocumentAttribute", "duration");
            if (durObj instanceof Number) {
                durationSec = ((Number) durObj).doubleValue();
            }
        }
        if (durationSec <= 0.0) {
            durationSec = probeAudioDurationSeconds(localFile);
        }
        return durationSec > 0.0 ? durationSec : 1.0;
    }

    private static Field applyDurationToDocumentAttr(Object attr, double durationSec) throws IllegalAccessException {
        Field durField = MappedReflect.resolveField(attr.getClass(), "TLRPC$DocumentAttribute", "duration");
        if (durField != null) {
            durField.setAccessible(true);
            Class<?> dt = durField.getType();
            if (dt == double.class || dt == Double.class) {
                durField.set(attr, durationSec);
            } else if (dt == float.class || dt == Float.class) {
                durField.set(attr, (float) durationSec);
            } else if (dt == int.class || dt == Integer.class) {
                durField.set(attr, (int) Math.max(1L, Math.round(durationSec)));
            }
        }
        return durField;
    }

    private static double probeAudioDurationSeconds(File localFile) {
        if (localFile == null || !localFile.isFile()) return 0.0;
        MediaMetadataRetriever mmr = null;
        try {
            mmr = new MediaMetadataRetriever();
            mmr.setDataSource(localFile.getAbsolutePath());
            String durMsStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (!ForwardAsCopyAttribution.isEmptyStr(durMsStr)) {
                long ms = Long.parseLong(durMsStr.trim());
                if (ms > 0L) return ms / 1000.0;
            }
        } catch (Throwable ignored) {
        } finally {
            if (mmr != null) {
                try { mmr.release(); } catch (Throwable ignored) {}
            }
        }
        return 0.0;
    }
}
