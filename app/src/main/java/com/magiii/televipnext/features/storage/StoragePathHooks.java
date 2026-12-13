package com.magiii.televipnext.features.storage;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.SparseArray;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.features.ghost.GhostChatMenu;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
/**
 * Dual-mode storage hooks across all 21 Telegram clients:
 * <ol>
 *     <li><b>Mode A — Custom Media/Download Storage Path (FR-128)</b>:
 *         Hooks {@code ImageLoader#createMediaPaths() -> SparseArray<File>} (21/21, never R8-inlined)
 *         to redirect media bucket directories to {@code Android/media/<pkg>/<Folder>}, removable
 *         SD card, or a live-probed custom path (never touching {@code MEDIA_DIR_CACHE=4} or internal
 *         databases, with fail-safe fallback on EACCES).</li>
 *     <li><b>Mode B — Smart Save Folders (100% Android 10–15 zero-permission)</b>:
 *         Captures chat provenance via {@code FileLoader#getPathToMessage} (128-entry LRU),
 *         {@code MediaController#saveFilesFromMessages}, and {@code MediaController#saveFile*},
 *         then rewrites {@code relative_path} inside {@code ContentResolver#insert} while strictly
 *         enforcing MediaProvider primary-directory rules.</li>
 * </ol>
 */
public final class StoragePathHooks {

    private static final int PATH_CACHE_SIZE = 128;

    private static final Object INIT_LOCK = new Object();
    private static volatile boolean initialized = false;

    private static final Map<String, Long> PATH_DIALOG_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, Long>(PATH_CACHE_SIZE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > PATH_CACHE_SIZE;
                }
            });

    private static final ThreadLocal<Integer> IN_MEDIA_SAVE = new ThreadLocal<>();
    private static final ThreadLocal<String> SAVE_CHAT_NAME = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_CR_INSERT = new ThreadLocal<>();

    private StoragePathHooks() {}

    public static void init() {
        if (initialized) return;
        synchronized (INIT_LOCK) {
            if (initialized) return;
            initialized = true;
            try {
                installImageLoaderMediaPathsHook();
                installProvenanceAndMediaSaveHooks();
                installContentResolverInsertHook();

                // Apply Mode A once at startup if enabled (ImageLoader already ran before LaunchActivity.onCreate)
                StoragePathConfig.State cfg = StoragePathConfig.load();
                if (cfg.enabled && cfg.mediaMode != StoragePathConfig.MEDIA_MODE_DEFAULT) {
                    applyLiveMediaPathsRefresh(Utils.getCurrentActivity());
                }
            } catch (Throwable t) {
                initialized = false;
                Logger.e(t);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Mode A: ImageLoader#createMediaPaths() + Live Directory Probe
    // -------------------------------------------------------------------------

    private static void installImageLoaderMediaPathsHook() {
        Class<?> ilCls = ClassLoad.getClass(ClassNames.IMAGE_LOADER, Utils.classLoader, false);
        if (ilCls == null) return;
        String createName = Obfuscate.getMethodName("ImageLoader", "createMediaPaths");
        Method m = ReflectHelper.findMethodExactIfExists(ilCls, createName);
        if (m == null && !"createMediaPaths".equals(createName)) {
            m = ReflectHelper.findMethodExactIfExists(ilCls, "createMediaPaths");
        }
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                StoragePathConfig.State cfg = StoragePathConfig.load();
                if (!cfg.enabled || cfg.mediaMode == StoragePathConfig.MEDIA_MODE_DEFAULT) {
                    return;
                }
                Object res = param.getResult();
                if (!(res instanceof SparseArray<?>)) return;
                try {
                    @SuppressWarnings("unchecked")
                    SparseArray<File> dirs = (SparseArray<File>) res;
                    Context ctx = resolveAppContext();
                    File targetRoot = resolveModeATargetRoot(ctx, cfg);
                    if (targetRoot == null || !probeWritableDirectory(targetRoot)) {
                        Logger.w("StoragePathHooks: target root not writable, keeping Telegram defaults: " + targetRoot);
                        return;
                    }
                    syncNoMediaMarker(targetRoot, cfg.createNoMediaFile);

                    for (int i = 0; i < dirs.size(); i++) {
                        int key = dirs.keyAt(i);
                        String subName = SmartSavePathBuilder.mediaSubdirForKey(key);
                        if (subName == null) continue; // Keep cache (key 4) untouched!
                        File subDir = new File(targetRoot, subName);
                        if (!subDir.exists()) {
                            //noinspection ResultOfMethodCallIgnored
                            subDir.mkdirs();
                        }
                        if (subDir.isDirectory() && subDir.canWrite()) {
                            dirs.put(key, subDir);
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    public static void applyLiveMediaPathsRefresh(Context ctx) {
        ModuleStorage.getStorage().post(() -> {
            try {
                Class<?> ilCls = ClassLoad.getClass(ClassNames.IMAGE_LOADER, Utils.classLoader, false);
                Class<?> flCls = ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
                if (ilCls == null || flCls == null) return;

                String getInstName = Obfuscate.getMethodName("ImageLoader", "getInstance");
                String createName = Obfuscate.getMethodName("ImageLoader", "createMediaPaths");
                String mediaDirsName = Obfuscate.getFieldName("FileLoader", "mediaDirs");

                Method getInst = ReflectHelper.findMethodExactIfExists(ilCls, getInstName);
                Method createM = ReflectHelper.findMethodExactIfExists(ilCls, createName);
                Field mediaDirsField = ReflectHelper.findFieldIfExists(flCls, mediaDirsName);
                if (getInst == null || createM == null || mediaDirsField == null) return;

                getInst.setAccessible(true);
                createM.setAccessible(true);
                mediaDirsField.setAccessible(true);

                Object ilObj = getInst.invoke(null);
                if (ilObj == null) return;
                Object newDirs = createM.invoke(ilObj);
                if (newDirs instanceof SparseArray<?>) {
                    MainThread.post(() -> {
                        try {
                            mediaDirsField.set(null, newDirs);
                        } catch (Throwable ignored) {}
                    });
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    public static File resolveModeATargetRoot(Context ctx, StoragePathConfig.State cfg) {
        if (ctx == null || cfg == null) return null;
        String folder = SmartSavePathBuilder.sanitizeFolderSegment(
                cfg.saveBaseFolder, StoragePathConfig.DEFAULT_BASE_FOLDER);
        switch (cfg.mediaMode) {
            case StoragePathConfig.MEDIA_MODE_ACCESSIBLE: {
                File mediaBase = getPrimaryAccessibleMediaDir(ctx);
                return mediaBase != null ? new File(mediaBase, folder) : null;
            }
            case StoragePathConfig.MEDIA_MODE_SDCARD: {
                File sdBase = findRemovableSdCardMediaDir(ctx);
                return sdBase != null ? new File(sdBase, folder) : null;
            }
            case StoragePathConfig.MEDIA_MODE_CUSTOM: {
                String clean = SmartSavePathBuilder.normalizeCustomPath(cfg.customMediaPath);
                return !clean.isEmpty() ? new File(clean) : null;
            }
            default:
                return null;
        }
    }

    public static File getPrimaryAccessibleMediaDir(Context ctx) {
        if (ctx == null) return null;
        try {
            File[] mediaDirs = ctx.getExternalMediaDirs();
            if (mediaDirs != null && mediaDirs.length > 0 && mediaDirs[0] != null) {
                return mediaDirs[0];
            }
        } catch (Throwable ignored) {}
        File ext = Environment.getExternalStorageDirectory();
        if (ext != null) {
            return new File(ext, "Android/media/" + ctx.getPackageName());
        }
        return null;
    }

    public static File findRemovableSdCardMediaDir(Context ctx) {
        if (ctx == null) return null;
        try {
            File[] mediaDirs = ctx.getExternalMediaDirs();
            if (mediaDirs != null && mediaDirs.length > 1) {
                for (int i = 1; i < mediaDirs.length; i++) {
                    if (mediaDirs[i] != null && Environment.MEDIA_MOUNTED.equals(
                            Environment.getExternalStorageState(mediaDirs[i]))) {
                        return mediaDirs[i];
                    }
                }
            }
            File[] fileDirs = ctx.getExternalFilesDirs(null);
            if (fileDirs != null && fileDirs.length > 1) {
                for (int i = 1; i < fileDirs.length; i++) {
                    if (fileDirs[i] != null && Environment.MEDIA_MOUNTED.equals(
                            Environment.getExternalStorageState(fileDirs[i]))) {
                        return fileDirs[i];
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /**
     * Live storage probe: verifies {@code dir} can be created, written, and atomically renamed into
     * (matching Telegram's download finalize {@code File.renameTo} semantics).
     */
    public static boolean probeWritableDirectory(File dir) {
        if (dir == null) return false;
        try {
            if (!dir.exists() && !dir.mkdirs()) {
                return false;
            }
            if (!dir.isDirectory() || !dir.canWrite()) return false;
            long nonce = System.nanoTime();
            File tmp = new File(dir, ".televipnext_probe_" + nonce + ".tmp");
            File dst = new File(dir, ".televipnext_probe_" + nonce + ".ok");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(1);
                fos.flush();
            }
            boolean renamed = tmp.renameTo(dst);
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            //noinspection ResultOfMethodCallIgnored
            dst.delete();
            return renamed;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void syncNoMediaMarker(File rootDir, boolean shouldExist) {
        try {
            File marker = new File(rootDir, ".nomedia");
            if (shouldExist) {
                if (!marker.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    marker.createNewFile();
                }
            } else if (marker.exists()) {
                //noinspection ResultOfMethodCallIgnored
                marker.delete();
            }
        } catch (Throwable ignored) {}
    }

    // -------------------------------------------------------------------------
    // Mode B: Smart Save Folders (Chat Provenance + MediaStore ContentResolver)
    // -------------------------------------------------------------------------

    private static void installProvenanceAndMediaSaveHooks() {
        // 1. Track FileLoader#getPathToMessage(TLRPC$Message) -> path -> dialogId LRU
        Class<?> flCls = ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
        if (flCls != null) {
            String getPathName = Obfuscate.getMethodName("FileLoader", "getPathToMessage");
            if (getPathName != null && !getPathName.isEmpty()) {
                XposedCompat.hookAllMethods(flCls, getPathName, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        StoragePathConfig.State cfg = StoragePathConfig.load();
                        if (!cfg.enabled || !cfg.smartSaveEnabled || !cfg.organizeByChat) return;
                        Object res = param.getResult();
                        if (!(res instanceof File) || param.args == null || param.args.length == 0 || param.args[0] == null) {
                            return;
                        }
                        try {
                            long did = extractDialogIdFromTlMessage(param.args[0]);
                            if (did != 0L) {
                                String path = ((File) res).getAbsolutePath();
                                if (path != null && !path.isEmpty()) {
                                    PATH_DIALOG_CACHE.put(path, did);
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        }

        // 2. MediaController save hooks
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MEDIA_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null) return;

        String saveFromMsgsName = Obfuscate.getMethodName("MediaController", "saveFilesFromMessages");
        if (saveFromMsgsName != null && !saveFromMsgsName.isEmpty()) {
            XposedCompat.hookAllMethods(mcCls, saveFromMsgsName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    pushSaveDepth();
                    if (param.args != null && param.args.length >= 3 && param.args[2] instanceof List<?>) {
                        List<?> list = (List<?>) param.args[2];
                        if (!list.isEmpty() && list.get(0) != null) {
                            long did = new MessageObject(list.get(0)).getDialogId();
                            setSaveChatNameIfUnset(did);
                        }
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    popSaveDepth();
                }
            });
        }

        String saveFileName = Obfuscate.getMethodName("MediaController", "saveFile");
        if (saveFileName != null && !saveFileName.isEmpty()) {
            XposedCompat.hookAllMethods(mcCls, saveFileName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    pushSaveDepth();
                    if (param.args != null && param.args.length >= 1 && param.args[0] instanceof String) {
                        Long did = PATH_DIALOG_CACHE.get((String) param.args[0]);
                        setSaveChatNameIfUnset(did != null ? did : 0L);
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    popSaveDepth();
                }
            });
        }

        String saveInternalName = Obfuscate.getMethodName("MediaController", "saveFileInternal");
        if (saveInternalName != null && !saveInternalName.isEmpty()) {
            XposedCompat.hookAllMethods(mcCls, saveInternalName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    pushSaveDepth();
                    long did = 0L;
                    if (param.args != null) {
                        for (Object arg : param.args) {
                            if (arg instanceof File) {
                                Long cached = PATH_DIALOG_CACHE.get(((File) arg).getAbsolutePath());
                                if (cached != null) did = cached;
                            } else if (arg != null && ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false) != null
                                    && ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false).isInstance(arg)) {
                                did = new MessageObject(arg).getDialogId();
                                break;
                            }
                        }
                    }
                    setSaveChatNameIfUnset(did);
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    popSaveDepth();
                }
            });
        }
    }

    private static void installContentResolverInsertHook() {
        BaseMethodHook insertHook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (getSaveDepth() <= 0 || Boolean.TRUE.equals(IN_CR_INSERT.get())) return;
                StoragePathConfig.State cfg = StoragePathConfig.load();
                if (!cfg.enabled || !cfg.smartSaveEnabled) return;
                if (param.args == null || param.args.length < 2
                        || !(param.args[0] instanceof Uri)
                        || !(param.args[1] instanceof ContentValues)) {
                    return;
                }
                Uri uri = (Uri) param.args[0];
                ContentValues cv = (ContentValues) param.args[1];
                String uriStr = uri.toString();
                if (!uriStr.startsWith("content://media/")) return;

                IN_CR_INSERT.set(Boolean.TRUE);
                try {
                    String chatName = SAVE_CHAT_NAME.get();
                    if ((chatName == null || chatName.isEmpty()) && cfg.organizeByChat) {
                        int acc = UserConfig.getSelectedAccount();
                        long activeDid = GhostChatMenu.getActiveDialogId(acc);
                        if (activeDid != 0L
                                && !com.magiii.televipnext.core.privacy.PrivacyContext.isHiddenDialog(acc, activeDid)) {
                            chatName = LocalDialogCatalog.resolvePeerTitle(activeDid);
                        }
                    }
                    String existingRel = cv.getAsString(MediaStore.MediaColumns.RELATIVE_PATH);
                    String primaryDir = SmartSavePathBuilder.resolvePrimaryDir(
                            uriStr, existingRel, cfg.saveAllToDownloads);
                    String newRel = SmartSavePathBuilder.buildRelativePath(primaryDir, cfg, chatName);

                    ContentValues patched = new ContentValues(cv);
                    if (cfg.saveAllToDownloads && !uriStr.contains("/downloads")) {
                        // Redirect safely to MediaStore.Downloads & strip image/video/audio-only columns
                        param.args[0] = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                        patched.remove("datetaken");
                        patched.remove("orientation");
                        patched.remove("mini_thumb_magic");
                        patched.remove("is_music");
                        patched.remove("artist");
                        patched.remove("album");
                    }
                    patched.put(MediaStore.MediaColumns.RELATIVE_PATH, newRel);
                    param.args[1] = patched;
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                IN_CR_INSERT.remove();
            }
        };

        // On Android 11+ (API 30+), 2-arg insert(Uri, ContentValues) delegates to 3-arg insert(Uri, ContentValues, Bundle).
        // Hook ONLY the canonical overload for the current SDK to avoid double-hooking and redundant work.
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Method m3 = ContentResolver.class.getDeclaredMethod("insert", Uri.class, ContentValues.class, Bundle.class);
                HMethod.hookMethod(m3, insertHook);
                return;
            } catch (Throwable ignored) {}
        }
        try {
            Method m2 = ContentResolver.class.getDeclaredMethod("insert", Uri.class, ContentValues.class);
            HMethod.hookMethod(m2, insertHook);
        } catch (Throwable ignored) {}
    }

    private static long extractDialogIdFromTlMessage(Object tlMsg) {
        if (tlMsg == null) return 0L;
        try {
            String didField = Obfuscate.getFieldName("TLRPC$Message", "dialog_id");
            Field f = ReflectHelper.findFieldIfExists(tlMsg.getClass(), didField);
            if (f == null && !"dialog_id".equals(didField)) {
                f = ReflectHelper.findFieldIfExists(tlMsg.getClass(), "dialog_id");
            }
            if (f != null && f.getType() == long.class) {
                f.setAccessible(true);
                long did = f.getLong(tlMsg);
                if (did != 0L) return did;
            }
            String peerField = Obfuscate.getFieldName("TLRPC$Message", "peer_id");
            Field pf = ReflectHelper.findFieldIfExists(tlMsg.getClass(), peerField);
            if (pf == null && !"peer_id".equals(peerField)) {
                pf = ReflectHelper.findFieldIfExists(tlMsg.getClass(), "peer_id");
            }
            if (pf != null) {
                pf.setAccessible(true);
                Object peerObj = pf.get(tlMsg);
                if (peerObj != null) {
                    com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC.Peer peer =
                            new com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC.Peer(peerObj);
                    long uid = peer.getUser_id();
                    if (uid != 0L) return uid;
                    long cid = peer.getChat_id();
                    if (cid != 0L) return -Math.abs(cid);
                    long chid = peer.getChannel_id();
                    if (chid != 0L) return -Math.abs(chid);
                }
            }
            return 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static void setSaveChatNameIfUnset(long dialogId) {
        if (SAVE_CHAT_NAME.get() != null) return;
        int acc = UserConfig.getSelectedAccount();
        long targetDid = dialogId != 0L
                ? dialogId
                : GhostChatMenu.getActiveDialogId(acc);
        if (targetDid != 0L
                && !com.magiii.televipnext.core.privacy.PrivacyContext.isHiddenDialog(acc, targetDid)) {
            String title = LocalDialogCatalog.resolvePeerTitle(targetDid);
            if (title != null && !title.trim().isEmpty()) {
                SAVE_CHAT_NAME.set(title.trim());
            }
        }
    }

    private static int getSaveDepth() {
        Integer d = IN_MEDIA_SAVE.get();
        return d != null ? d : 0;
    }

    private static void pushSaveDepth() {
        IN_MEDIA_SAVE.set(getSaveDepth() + 1);
    }

    private static void popSaveDepth() {
        int next = getSaveDepth() - 1;
        if (next <= 0) {
            IN_MEDIA_SAVE.remove();
            SAVE_CHAT_NAME.remove();
        } else {
            IN_MEDIA_SAVE.set(next);
        }
    }

    private static Context resolveAppContext() {
        Context act = Utils.getCurrentActivity();
        if (act != null) return act.getApplicationContext();
        return com.magiii.televipnext.core.utils.HostApplicationContext.getApplicationContext();
    }
}
