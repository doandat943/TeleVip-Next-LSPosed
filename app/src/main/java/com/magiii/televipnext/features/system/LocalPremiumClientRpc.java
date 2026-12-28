package com.magiii.televipnext.features.system;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class LocalPremiumClientRpc {

    static final int FLAG_PROFILE_PHOTO_FILE_OR_VIDEO = 0x03;
    static final int FLAG_PROFILE_PHOTO_EMOJI_MARKUP = 0x10;
    static final int FLAG_CHAT_PHOTO_FILE_OR_VIDEO = 0x03;
    static final int FLAG_CHAT_PHOTO_EMOJI_MARKUP = 0x08;

    private static final Field[] NO_PHOTO_FIELDS = new Field[0];
    private static final ConcurrentHashMap<Class<?>, Field[]> CHAT_PHOTO_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final Map<Object, Boolean> SUPPRESS_PREMIUM_GUARD_REQS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile boolean initialized = false;

    private LocalPremiumClientRpc() {}

    static boolean consumeSuppressPremiumGuard(Object req) {
        return req != null && SUPPRESS_PREMIUM_GUARD_REQS.remove(req) != null;
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            OutgoingRpcPipeline.register(
                    "local_premium_client_rpc",
                    OutgoingRpcPipeline.PRIORITY_LOCAL_PREMIUM + 1,
                    ctx -> {
                        try {
                            if (!TelePremium.isLocalPremiumEnabled()) {
                                return;
                            }
                            Object req = ctx.request;
                            Object origDelegate = ctx.getDelegate();
                            if (req == null || origDelegate == null) return;

                            if (LocalFolderTags.matchesTl(req, ClassNames.TL_MESSAGES_SET_SHARE_THEME)) {
                                if (TelePremium.isRealServerPremium(ctx.account)) return;
                                Object wrapped = wrapShareThemeDelegate(origDelegate, ctx.account);
                                if (wrapped != null) {
                                    if (TelePremium.isFullMode()) {
                                        SUPPRESS_PREMIUM_GUARD_REQS.put(req, Boolean.TRUE);
                                    }
                                    ctx.setDelegate(wrapped);
                                }
                                return;
                            }

                            if (LocalFolderTags.matchesTl(req, ClassNames.TL_PHOTOS_UPLOAD_PROFILE_PHOTO)) {
                                if (TelePremium.isRealServerPremium(ctx.account)) return;
                                wrapAvatarMarkupFallbackIfNeeded(
                                        ctx, origDelegate, req,
                                        "TLRPC$TL_photos_uploadProfilePhoto",
                                        FLAG_PROFILE_PHOTO_FILE_OR_VIDEO,
                                        FLAG_PROFILE_PHOTO_EMOJI_MARKUP);
                                return;
                            }

                            Object chatPhoto = extractEmbeddedChatUploadedPhoto(req);
                            if (chatPhoto != null && !TelePremium.isRealServerPremium(ctx.account)) {
                                wrapAvatarMarkupFallbackIfNeeded(
                                        ctx, origDelegate, chatPhoto,
                                        "TLRPC$TL_inputChatUploadedPhoto",
                                        FLAG_CHAT_PHOTO_FILE_OR_VIDEO,
                                        FLAG_CHAT_PHOTO_EMOJI_MARKUP);
                            }
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    });
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    private static Object wrapShareThemeDelegate(Object origDelegate, int account) {
        Class<?> delegateIface = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
        if (delegateIface == null || !delegateIface.isInterface() || !delegateIface.isInstance(origDelegate)) {
            return null;
        }
        String runMethodName = Obfuscate.getMethodName("RequestDelegate", "run");
        return Proxy.newProxyInstance(
                delegateIface.getClassLoader(),
                new Class<?>[]{delegateIface},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return method.invoke(origDelegate, args);
                    }
                    if (args != null && args.length == 2
                            && (runMethodName == null || runMethodName.equals(method.getName()))) {
                        Object err = args[1];
                        if (err != null
                                && TelePremium.isLocalPremiumEnabled()
                                && !TelePremium.isRealServerPremium(account)) {
                            int errCode = MappedReflect.getInt(err, "TL_error", "code", 0);
                            String errText = MappedReflect.getString(err, "TL_error", "text");
                            if (shouldSynthesizeShareThemeSuccess(errCode, errText)) {
                                Object boolTrue = ClassLoad.newTlInstance(ClassNames.TL_BOOL_TRUE);
                                if (boolTrue != null) {
                                    args[0] = boolTrue;
                                    args[1] = null;
                                }
                            }
                        }
                    }
                    return method.invoke(origDelegate, args);
                });
    }

    private static void wrapAvatarMarkupFallbackIfNeeded(
            OutgoingRpcPipeline.RpcContext ctx,
            Object origDelegate,
            Object photoTarget,
            String fieldOwnerKey,
            int mediaFlagsMask,
            int markupFlagBit) {
        if (ctx.connectionsManager == null || ctx.targetMethod == null || ctx.args == null) return;
        Object markup = MappedReflect.getObjectOptional(photoTarget, fieldOwnerKey, "video_emoji_markup");
        if (markup == null) return;

        int flags = MappedReflect.getInt(photoTarget, fieldOwnerKey, "flags", 0);
        if (!hasUploadedMediaPayload(flags, mediaFlagsMask)) return;

        Class<?> delegateIface = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
        if (delegateIface == null || !delegateIface.isInterface() || !delegateIface.isInstance(origDelegate)) {
            return;
        }

        final Object[] replayArgs = ctx.args.clone();
        if (ctx.delegateArgIndex >= 0 && ctx.delegateArgIndex < replayArgs.length) {
            replayArgs[ctx.delegateArgIndex] = origDelegate;
        }
        final AtomicBoolean replayed = new AtomicBoolean(false);
        final String runMethodName = Obfuscate.getMethodName("RequestDelegate", "run");

        Object wrapped = Proxy.newProxyInstance(
                delegateIface.getClassLoader(),
                new Class<?>[]{delegateIface},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return method.invoke(origDelegate, args);
                    }
                    if (args != null && args.length == 2
                            && (runMethodName == null || runMethodName.equals(method.getName()))) {
                        Object err = args[1];
                        if (err != null
                                && TelePremium.isLocalPremiumEnabled()
                                && !TelePremium.isRealServerPremium(ctx.account)) {
                            int errCode = MappedReflect.getInt(err, "TL_error", "code", 0);
                            String errText = MappedReflect.getString(err, "TL_error", "text");
                            if (shouldRetryAvatarWithoutEmojiMarkup(errCode, errText)
                                    && replayed.compareAndSet(false, true)) {
                                int curFlags = MappedReflect.getInt(photoTarget, fieldOwnerKey, "flags", 0);
                                MappedReflect.setObjectOptional(photoTarget, fieldOwnerKey, "video_emoji_markup", null);
                                MappedReflect.setInt(
                                        photoTarget, fieldOwnerKey, "flags",
                                        stripMarkupFlag(curFlags, markupFlagBit));
                                try {
                                    ctx.targetMethod.setAccessible(true);
                                    ctx.targetMethod.invoke(ctx.connectionsManager, replayArgs);
                                    return null;
                                } catch (Throwable t) {
                                    Logger.e(t);
                                }
                            }
                        }
                    }
                    return method.invoke(origDelegate, args);
                });
        if (TelePremium.isFullMode() && ctx.request != null) {
            SUPPRESS_PREMIUM_GUARD_REQS.put(ctx.request, Boolean.TRUE);
        }
        ctx.setDelegate(wrapped);
    }

    private static Object extractEmbeddedChatUploadedPhoto(Object req) {
        Class<?> reqCls = req.getClass();
        Field[] fields = CHAT_PHOTO_FIELD_CACHE.get(reqCls);
        if (fields == null) {
            Class<?> chatPhotoCls = ClassLoad.getClass(ClassNames.TL_INPUT_CHAT_UPLOADED_PHOTO, Utils.classLoader, false);
            if (chatPhotoCls == null) return null;
            fields = findCandidatePhotoFields(reqCls, chatPhotoCls);
            CHAT_PHOTO_FIELD_CACHE.putIfAbsent(reqCls, fields);
        }
        if (fields.length == 0) return null;

        for (Field f : fields) {
            try {
                Object value = f.get(req);
                if (LocalFolderTags.matchesTl(value, ClassNames.TL_INPUT_CHAT_UPLOADED_PHOTO)) {
                    return value;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Field[] findCandidatePhotoFields(Class<?> reqCls, Class<?> chatPhotoCls) {
        List<Field> matches = null;
        for (Class<?> c = reqCls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> ft = f.getType();
                if (ft == Object.class || ft.isPrimitive() || ft.isArray()) continue;
                if (ft.isAssignableFrom(chatPhotoCls)) {
                    f.setAccessible(true);
                    if (matches == null) matches = new ArrayList<>(2);
                    matches.add(f);
                }
            }
        }
        return matches == null ? NO_PHOTO_FIELDS : matches.toArray(new Field[0]);
    }

    static boolean hasUploadedMediaPayload(int flags, int mediaFlagsMask) {
        return (flags & mediaFlagsMask) != 0;
    }

    static int stripMarkupFlag(int flags, int markupFlagBit) {
        return flags & ~markupFlagBit;
    }

    static boolean shouldSynthesizeShareThemeSuccess(int errCode, String errText) {
        if (errCode <= 0 || errCode == 420) return false;
        String upper = errText != null ? errText.toUpperCase(Locale.ROOT) : "";
        if (upper.contains("FLOOD")) return false;
        if (upper.contains("PREMIUM")
                || upper.contains("THEME")
                || upper.contains("GIFT")
                || upper.contains("EMOJI")
                || upper.contains("STARS")
                || upper.contains("FORBIDDEN")) {
            return true;
        }
        return errCode == 400 || errCode == 403;
    }

    static boolean shouldRetryAvatarWithoutEmojiMarkup(int errCode, String errText) {
        if (errCode <= 0 || errCode == 420) return false;
        if (errText == null || errText.isEmpty()) return false;
        String upper = errText.toUpperCase(Locale.ROOT);
        if (upper.contains("FLOOD")) return false;
        return upper.contains("PREMIUM")
                || upper.contains("EMOJI")
                || upper.contains("MARKUP")
                || upper.contains("STICKER");
    }
}
