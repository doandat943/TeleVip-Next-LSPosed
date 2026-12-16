package com.magiii.televipnext.features.media;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.features.messages.deleted.DeletedMessageStorage;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultMediaHooks;
import com.magiii.televipnext.features.vault.VaultMediaStore;
import com.magiii.televipnext.features.vault.VaultModels;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.FileLoader;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.telegram.virtuals.ui.cells.ChatMessageCell;
import com.magiii.televipnext.telegram.virtuals.ui.PhotoViewer;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SecretMediaSave {

    public static final int VIEW_ONCE_TTL = 0x7FFFFFFF;
    private static final int MAX_CACHED_PATHS = 64;

    public static volatile boolean isEnable = false;
    private static final Object INIT_LOCK = new Object();

    private static final Map<String, File> cachedSecretPaths = Collections.synchronizedMap(
            new LinkedHashMap<String, File>(MAX_CACHED_PATHS, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, File> eldest) {
                    return size() > MAX_CACHED_PATHS;
                }
            });

    private static final ThreadLocal<Boolean> resolvingSecretPath = new ThreadLocal<>();

    public static void init() {
        try {
            boolean justInitialized = false;
            if (!isEnable) {
                synchronized (INIT_LOCK) {
                    if (!isEnable) {
                        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT);
                        Class<?> delegateCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL_DELEGATE);
                        if (msgObjCls == null && delegateCls == null) {
                            return;
                        }
                        if (msgObjCls != null) {
                            BaseMethodHook secretFalseHook = new BaseMethodHook() {
                                @Override
                                protected void beforeMethod(MethodHookParam param) {
                                    if (ConfigManager.secretMediaSave != null && ConfigManager.secretMediaSave.isEnable()) {
                                        param.setResult(false);
                                    }
                                }
                            };
                            List<Method> secretMethods = findSecretZeroArgMethods(
                                    msgObjCls,
                                    Obfuscate.getMethodName("MessageObject", "isSecret"),
                                    Obfuscate.getMethodName("MessageObject", "isSecretMedia"));
                            for (Method m : secretMethods) {
                                HMethod.hookMethod(m, secretFalseHook);
                            }
                        }

                        if (delegateCls != null) {
                            String didPressName = Obfuscate.getMethodName("ChatActivity$ChatMessageCellDelegate", "didPressImage");
                            if (didPressName != null && !didPressName.isEmpty()) {
                                XposedCompat.hookAllMethods(delegateCls, didPressName, new BaseMethodHook() {
                                    @Override
                                    protected void beforeMethod(MethodHookParam param) {
                                        try {
                                            if (param.args == null || param.args.length < 3 || param.args[0] == null) return;
                                            boolean saveOn = ConfigManager.secretMediaSave != null && ConfigManager.secretMediaSave.isEnable();
                                            boolean preventOn = KeepDisappearingMedia.shouldBlockLocalDestruction(
                                                    KeepDisappearingMedia.isPreventMediaEnabled(),
                                                    KeepDisappearingMedia.isReportViewedKeepLocalEnabled());
                                            if (!saveOn && !preventOn) return;

                                            ChatMessageCell messageCell = new ChatMessageCell(param.args[0]);
                                            if (messageCell.getChatMessageCell() != null) {
                                                MessageObject messageObject = messageCell.getMessageObject();
                                                if (messageObject.getMessageObject() != null) {
                                                    TLRPC.Message message = messageObject.getMessageOwner();
                                                    if (message != null && message.get_Message() != null) {
                                                        Object rawMsg = message.get_Message();
                                                        if (hasSecretTtl(rawMsg)) {
                                                            int account = UserConfig.getSelectedAccount();
                                                            int ttlSec = extractSecretTtlSeconds(rawMsg);
                                                            File known = rememberCachedFile(account, rawMsg);
                                                            long dialogId = messageObject.getDialogId();
                                                            SecretMediaMarkViewed.trackSecretMedia(account, dialogId, message.getId());
                                                            archiveSecretMediaToVaultAsync(account, dialogId, rawMsg, known, ttlSec);
                                                        }
                                                        clearSecretTtl(rawMsg, saveOn, shouldClearViewOnceTtlBeforeOpen(saveOn, preventOn));
                                                    }
                                                }
                                                if (saveOn) {
                                                    bindPhotoViewerToActivity(messageCell);
                                                }
                                            }
                                        } catch (Throwable e) {
                                            Logger.e(e);
                                        }
                                    }
                                });
                            }
                        }

                        hookFileLoaderPathMethods();
                        isEnable = true;
                        justInitialized = true;
                    }
                }
            }
            if (justInitialized) {
                // Cross-class hooks run outside INIT_LOCK to prevent lock ordering deadlocks.
                AlwaysSaveMedia.init();
                SecretMediaViewerHooks.openMedia();
                SecretMediaMarkViewed.init();
                VaultMediaHooks.init();
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    private static void hookFileLoaderPathMethods() {
        Class<?> fileLoaderCls = ClassLoad.getClass(ClassNames.FILE_LOADER);
        Class<?> msgCls = ClassLoad.getClass(ClassNames.MESSAGE);
        if (fileLoaderCls == null || msgCls == null) return;

        BaseMethodHook pathFallbackHook = new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                try {
                    if (Boolean.TRUE.equals(resolvingSecretPath.get())) return;
                    boolean saveOn = ConfigManager.secretMediaSave != null && ConfigManager.secretMediaSave.isEnable();
                    boolean preventOn = KeepDisappearingMedia.shouldBlockLocalDestruction(
                            KeepDisappearingMedia.isPreventMediaEnabled(),
                            KeepDisappearingMedia.isReportViewedKeepLocalEnabled());
                    if (!saveOn && !preventOn) return;
                    if (param.args == null || param.args.length == 0 || param.args[0] == null) return;

                    Object result = param.getResult();
                    if (result instanceof File && ((File) result).exists()) return;

                    int msgId = new TLRPC.Message(param.args[0]).getId();
                    if (msgId == 0) return;

                    int account = MessagesStorage.resolveAccountFromController(param.thisObject);
                    if (account < 0) account = UserConfig.getSelectedAccount();

                    File cached = getCachedSecretPath(account, msgId);
                    if (cached != null && cached.exists()) {
                        param.setResult(cached);
                    }
                } catch (Throwable e) {
                    Logger.e(e);
                }
            }
        };

        Set<Method> targets = new LinkedHashSet<>();
        for (Method m : fileLoaderCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != File.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length >= 1 && pt.length <= 3 && pt[0] == msgCls) {
                boolean allTailBool = true;
                for (int i = 1; i < pt.length; i++) {
                    if (pt[i] != boolean.class) {
                        allTailBool = false;
                        break;
                    }
                }
                if (allTailBool) {
                    targets.add(m);
                }
            }
        }
        for (Method m : targets) {
            HMethod.hookMethod(m, pathFallbackHook);
        }
    }

    /**
     * Resolves and caches the on-disk file path for a secret/view-once message BEFORE its
     * {@code ttl} / {@code ttl_seconds} fields are cleared (Telegram stores TTL media in
     * {@code MEDIA_DIR_CACHE}, whereas non-TTL lookups check {@code MEDIA_DIR_IMAGE}/{@code VIDEO}).
     */
    public static File rememberCachedFile(int account, Object rawMessageOwner) {
        if (rawMessageOwner == null) return null;
        try {
            int msgId = new TLRPC.Message(rawMessageOwner).getId();
            if (msgId == 0) return null;

            File existing = getCachedSecretPath(account, msgId);
            if (existing != null && existing.exists() && existing.length() > 0) {
                return existing;
            }

            File resolved = resolveSecretMediaFile(account, rawMessageOwner);
            if (resolved != null && resolved.exists() && resolved.length() > 0) {
                putCachedSecretPath(account, msgId, resolved);
                return resolved;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /**
     * Resolves the local file for a secret/view-once message, checking both our remembered
     * cache path and Telegram's {@code FileLoader#getPathToMessage} overloads (including
     * {@code forceCache = true}).
     */
    public static File resolveSecretMediaFile(int account, Object rawMessageOwner) {
        if (rawMessageOwner == null) return null;
        try {
            int msgId = new TLRPC.Message(rawMessageOwner).getId();
            if (msgId != 0) {
                File remembered = getCachedSecretPath(account, msgId);
                if (remembered != null && remembered.exists() && remembered.length() > 0) {
                    return remembered;
                }
            }
            if (Boolean.TRUE.equals(resolvingSecretPath.get())) return null;
            resolvingSecretPath.set(Boolean.TRUE);
            try {
                FileLoader fl = FileLoader.getInstance(account);
                if (fl == null || fl.getFileLoaderObject() == null) return null;

                File f = fl.getPathToMessage(rawMessageOwner);
                if (f != null && f.exists() && f.length() > 0) {
                    return f;
                }

                Object rawFl = fl.getFileLoaderObject();
                Class<?> msgCls = ClassLoad.getClass(ClassNames.MESSAGE);
                if (msgCls != null) {
                    for (Method m : rawFl.getClass().getDeclaredMethods()) {
                        if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != File.class) continue;
                        Class<?>[] pt = m.getParameterTypes();
                        try {
                            if (pt.length == 3 && pt[0] == msgCls && pt[1] == boolean.class && pt[2] == boolean.class) {
                                m.setAccessible(true);
                                Object r1 = m.invoke(rawFl, rawMessageOwner, Boolean.TRUE, Boolean.TRUE);
                                if (r1 instanceof File && ((File) r1).exists() && ((File) r1).length() > 0) {
                                    return (File) r1;
                                }
                                Object r2 = m.invoke(rawFl, rawMessageOwner, Boolean.TRUE, Boolean.FALSE);
                                if (r2 instanceof File && ((File) r2).exists() && ((File) r2).length() > 0) {
                                    return (File) r2;
                                }
                            } else if (pt.length == 2 && pt[0] == msgCls && pt[1] == boolean.class) {
                                m.setAccessible(true);
                                Object r = m.invoke(rawFl, rawMessageOwner, Boolean.TRUE);
                                if (r instanceof File && ((File) r).exists() && ((File) r).length() > 0) {
                                    return (File) r;
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            } finally {
                resolvingSecretPath.remove();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    static void putCachedSecretPath(int account, int msgId, File file) {
        if (msgId == 0 || file == null) return;
        cachedSecretPaths.put(account + ":" + msgId, file);
    }

    static File getCachedSecretPath(int account, int msgId) {
        if (msgId == 0) return null;
        return cachedSecretPaths.get(account + ":" + msgId);
    }

    static boolean shouldClearViewOnceTtlBeforeOpen(boolean saveOn, boolean preventOn) {
        return saveOn;
    }

    static void clearCachedSecretPathsForTest() {
        cachedSecretPaths.clear();
    }

    /**
     * Reads the secret/self-destruct TTL seconds from {@code TLRPC$Message.ttl} or
     * {@code TLRPC$MessageMedia.ttl_seconds} before it is cleared locally.
     */
    public static int extractSecretTtlSeconds(Object rawMessageOwner) {
        if (rawMessageOwner == null) return 0;
        String ttlField = resolveFieldName("TLRPC$Message", "ttl");
        String mediaField = resolveFieldName("TLRPC$Message", "media");
        String ttlSecField = resolveFieldName("TLRPC$MessageMedia", "ttl_seconds");
        try {
            Field mediaF = findObjectField(rawMessageOwner.getClass(), mediaField, "media");
            if (mediaF != null) {
                Object media = mediaF.get(rawMessageOwner);
                if (media != null) {
                    Field ttlSecF = findIntField(media.getClass(), ttlSecField, "ttl_seconds");
                    if (ttlSecF != null) {
                        int sec = ttlSecF.getInt(media);
                        if (sec > 0) return sec;
                    }
                }
            }
            Field ttlF = findIntField(rawMessageOwner.getClass(), ttlField, "ttl");
            if (ttlF != null) {
                int ttl = ttlF.getInt(rawMessageOwner);
                if (ttl > 0) return ttl;
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    /**
     * Automatically archives secret / view-once media metadata and file bytes into Vault
     * (with delayed retry if the file is still downloading when tapped).
     */
    public static void archiveSecretMediaToVaultAsync(
            final int account,
            final long dialogId,
            final Object rawMsg,
            final File knownFile,
            final int ttlSeconds) {
        if (rawMsg == null || dialogId == 0L) return;
        try {
            final TLRPC.Message wrap = new TLRPC.Message(rawMsg);
            final int msgId = wrap.getId();
            if (msgId <= 0) return;

            long resolvedSenderId = TLRPC.Peer.toDialogId(MappedReflect.getObject(rawMsg, "TLRPC$Message", "from_id"));
            if (resolvedSenderId == 0L) {
                int flags = wrap.getFlags();
                resolvedSenderId = (flags & 2) != 0
                        ? UserConfig.getInstance(account).getClientUserId()
                        : (dialogId > 0L ? dialogId : 0L);
            }
            final long senderId = resolvedSenderId;
            final String senderName = DeletedMessageStorage.resolvePeerTitleForAccount(account, senderId);
            final String dialogTitle = DeletedMessageStorage.resolvePeerTitleForAccount(account, dialogId);
            String rawText = wrap.getMessage();
            final String caption = rawText != null ? rawText.trim() : "";
            final String mediaSummary = DeletedMessageStorage.describeMessageMedia(rawMsg);
            final int sentSec = wrap.getDate();
            final long savedAtMs = System.currentTimeMillis();

            archiveSecretAttempt(
                    account, dialogId, msgId, senderId, senderName, dialogTitle,
                    caption, mediaSummary, Math.max(0, ttlSeconds), sentSec, savedAtMs,
                    rawMsg, knownFile, 0);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void archiveSecretAttempt(
            final int account,
            final long dialogId,
            final int msgId,
            final long senderId,
            final String senderName,
            final String dialogTitle,
            final String caption,
            final String mediaSummary,
            final int ttlSeconds,
            final long sentAtSec,
            final long savedAtMs,
            final Object rawMsg,
            final File knownFile,
            final int attempt) {
        ModuleStorage.getStorage().post(() -> {
            try {
                File src = (knownFile != null && knownFile.isFile() && knownFile.length() > 0L)
                        ? knownFile : resolveSecretMediaFile(account, rawMsg);
                if (src == null || !src.isFile() || src.length() <= 0L) {
                    src = VaultMediaStore.resolveLocalMediaFile(account, rawMsg);
                }
                String savedPath = (src != null && src.isFile() && src.length() > 0L)
                        ? VaultMediaStore.backupSecretMediaFile(account, dialogId, msgId, src)
                        : "";
                if (!savedPath.isEmpty()) {
                    putCachedSecretPath(account, msgId, new File(savedPath));
                }
                VaultDatabase vaultDb = VaultDatabase.getInstance();
                if (vaultDb != null && (attempt == 0 || !savedPath.isEmpty())) {
                    vaultDb.saveSecretMediaSync(new VaultModels.SecretMediaEntry(
                            account, dialogId, msgId, senderId, senderName, dialogTitle,
                            caption, mediaSummary, ttlSeconds, sentAtSec, savedAtMs, savedPath));
                }
                if (savedPath.isEmpty() && attempt < 2) {
                    long delayMs = (attempt == 0) ? 1800L : 2700L;
                    MainThread.postDelayed(() -> archiveSecretAttempt(
                            account, dialogId, msgId, senderId, senderName, dialogTitle,
                            caption, mediaSummary, ttlSeconds, sentAtSec, savedAtMs,
                            rawMsg, null, attempt + 1), delayMs);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    public static boolean hasSecretTtl(Object rawMessageOwner) {
        if (rawMessageOwner == null) return false;
        String ttlField = resolveFieldName("TLRPC$Message", "ttl");
        String mediaField = resolveFieldName("TLRPC$Message", "media");
        String ttlSecField = resolveFieldName("TLRPC$MessageMedia", "ttl_seconds");
        return hasSecretTtlWithNames(rawMessageOwner, ttlField, mediaField, ttlSecField);
    }

    static boolean hasSecretTtlWithNames(
            Object rawMessageOwner,
            String ttlFieldName,
            String mediaFieldName,
            String ttlSecondsFieldName) {
        if (rawMessageOwner == null) return false;
        try {
            Field ttlF = findIntField(rawMessageOwner.getClass(), ttlFieldName, "ttl");
            if (ttlF != null && ttlF.getInt(rawMessageOwner) > 0) {
                return true;
            }
        } catch (Throwable ignored) {}
        try {
            Field mediaF = findObjectField(rawMessageOwner.getClass(), mediaFieldName, "media");
            if (mediaF != null) {
                Object media = mediaF.get(rawMessageOwner);
                if (media != null) {
                    Field ttlSecF = findIntField(media.getClass(), ttlSecondsFieldName, "ttl_seconds");
                    if (ttlSecF != null && ttlSecF.getInt(media) > 0) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /**
     * Clears both legacy {@code TLRPC$Message.ttl} and modern {@code TLRPC$MessageMedia.ttl_seconds}
     * according to active feature toggles.
     */
    public static boolean clearSecretTtl(Object rawMessageOwner, boolean clearAllTimed, boolean clearViewOnce) {
        if (rawMessageOwner == null || (!clearAllTimed && !clearViewOnce)) return false;
        String ttlField = resolveFieldName("TLRPC$Message", "ttl");
        String mediaField = resolveFieldName("TLRPC$Message", "media");
        String ttlSecField = resolveFieldName("TLRPC$MessageMedia", "ttl_seconds");
        return clearSecretTtlWithNames(rawMessageOwner, ttlField, mediaField, ttlSecField, clearAllTimed, clearViewOnce);
    }

    static boolean clearSecretTtlWithNames(
            Object rawMessageOwner,
            String ttlFieldName,
            String mediaFieldName,
            String ttlSecondsFieldName,
            boolean clearAllTimed,
            boolean clearViewOnce) {
        if (rawMessageOwner == null || (!clearAllTimed && !clearViewOnce)) return false;
        boolean changed = false;
        try {
            Field ttlF = findIntField(rawMessageOwner.getClass(), ttlFieldName, "ttl");
            if (ttlF != null) {
                int ttl = ttlF.getInt(rawMessageOwner);
                if ((clearAllTimed && ttl > 0) || (clearViewOnce && ttl == VIEW_ONCE_TTL)) {
                    ttlF.setInt(rawMessageOwner, 0);
                    changed = true;
                }
            }
        } catch (Throwable ignored) {}

        try {
            Field mediaF = findObjectField(rawMessageOwner.getClass(), mediaFieldName, "media");
            if (mediaF != null) {
                Object media = mediaF.get(rawMessageOwner);
                if (media != null) {
                    Field ttlSecF = findIntField(media.getClass(), ttlSecondsFieldName, "ttl_seconds");
                    if (ttlSecF != null) {
                        int ttlSec = ttlSecF.getInt(media);
                        if ((clearAllTimed && ttlSec > 0) || (clearViewOnce && ttlSec == VIEW_ONCE_TTL)) {
                            ttlSecF.setInt(media, 0);
                            changed = true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return changed;
    }

    static List<Method> findSecretZeroArgMethods(Class<?> msgObjCls, String... methodNames) {
        List<Method> result = new ArrayList<>();
        if (msgObjCls == null || methodNames == null) return result;
        Set<Method> seen = new LinkedHashSet<>();
        for (String name : methodNames) {
            if (name == null || name.isEmpty()) continue;
            for (Class<?> cur = msgObjCls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                for (Method m : cur.getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers())
                            && name.equals(m.getName())
                            && m.getParameterCount() == 0
                            && m.getReturnType() == boolean.class) {
                        m.setAccessible(true);
                        if (seen.add(m)) {
                            result.add(m);
                        }
                        break;
                    }
                }
            }
        }
        return result;
    }

    private static String resolveFieldName(String owner, String field) {
        try {
            return Obfuscate.getFieldName(owner, field);
        } catch (Throwable ignored) {
            return field;
        }
    }

    private static Field findIntField(Class<?> cls, String preferred, String fallback) {
        Field f = preferred != null ? ReflectHelper.findFieldIfExists(cls, preferred) : null;
        if (f == null && fallback != null && !fallback.equals(preferred)) {
            f = ReflectHelper.findFieldIfExists(cls, fallback);
        }
        if (f != null && f.getType() == int.class) {
            f.setAccessible(true);
            return f;
        }
        return null;
    }

    private static Field findObjectField(Class<?> cls, String preferred, String fallback) {
        Field f = preferred != null ? ReflectHelper.findFieldIfExists(cls, preferred) : null;
        if (f == null && fallback != null && !fallback.equals(preferred)) {
            f = ReflectHelper.findFieldIfExists(cls, fallback);
        }
        if (f != null && !f.getType().isPrimitive()) {
            f.setAccessible(true);
            return f;
        }
        return null;
    }

    private static void bindPhotoViewerToActivity(ChatMessageCell cell) {
        try {
            if (!(cell.getChatMessageCell() instanceof View)) return;
            View view = (View) cell.getChatMessageCell();
            Context context = view.getContext();
            Activity activity = extractActivityFromContext(context);
            if (activity == null) return;

            PhotoViewer.getInstance().setParentActivity(activity);
        } catch (Throwable ignored) {}
    }

    private static Activity extractActivityFromContext(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }
}
