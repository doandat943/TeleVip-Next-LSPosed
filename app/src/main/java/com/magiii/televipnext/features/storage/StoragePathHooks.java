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
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.features.ghost.GhostChatMenu;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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
    private static final int VIDEO_NAME_CACHE_SIZE = 256;
    private static final int PENDING_HINT_CACHE_SIZE = 64;
    private static final long PENDING_FILE_TTL_MS = 15_000L;
    private static final long PENDING_UI_TTL_MS = 10_000L;
    private static final String EXTRA_CR_GUARD = "televip_cr_guard";

    private static final Set<String> DOWNLOADS_ALLOWED_COLUMNS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "display_name", "_display_name", "mime_type", "relative_path", "is_pending",
            "date_added", "date_modified", "date_expires", "title", "_size",
            "download_uri", "referer_uri", "owner_package_name", "volume_name"
    )));

    private static final class PendingSaveEntry {
        final String chatName;
        final long expiryMs;

        PendingSaveEntry(String chatName, long expiryMs) {
            this.chatName = chatName != null ? chatName : "";
            this.expiryMs = expiryMs;
        }
    }

    private static final Object INIT_LOCK = new Object();
    private static volatile boolean initialized = false;

    private static final Map<String, Long> PATH_DIALOG_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, Long>(PATH_CACHE_SIZE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > PATH_CACHE_SIZE;
                }
            });

    private static final Map<String, PendingSaveEntry> PENDING_SAVE_CHAT_NAMES = Collections.synchronizedMap(
            new LinkedHashMap<String, PendingSaveEntry>(PENDING_HINT_CACHE_SIZE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, PendingSaveEntry> eldest) {
                    return size() > PENDING_HINT_CACHE_SIZE;
                }
            });
    private static volatile PendingSaveEntry lastUiSaveHint = null;

    private static final Map<String, String> PATH_ORIGINAL_VIDEO_NAMES = Collections.synchronizedMap(
            new LinkedHashMap<String, String>(VIDEO_NAME_CACHE_SIZE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > VIDEO_NAME_CACHE_SIZE;
                }
            });

    private static final Map<String, PendingSaveEntry> PENDING_SAVE_VIDEO_NAMES = Collections.synchronizedMap(
            new LinkedHashMap<String, PendingSaveEntry>(PENDING_HINT_CACHE_SIZE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, PendingSaveEntry> eldest) {
                    return size() > PENDING_HINT_CACHE_SIZE;
                }
            });
    private static volatile PendingSaveEntry lastUiVideoNameHint = null;

    private static final ThreadLocal<Integer> IN_MEDIA_SAVE = new ThreadLocal<>();
    private static final ThreadLocal<String> SAVE_CHAT_NAME = new ThreadLocal<>();
    private static final ThreadLocal<String> SAVE_ORIGINAL_VIDEO_NAME = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_CR_INSERT = new ThreadLocal<>();
    private static volatile Method cachedGetDocFileName = null;
    private static volatile boolean getDocFileNameResolved = false;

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
                        File origDir = dirs.valueAt(i);
                        String subName = SmartSavePathBuilder.resolveMediaSubdir(
                                key, origDir != null ? origDir.getName() : null);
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

    private static final String EXTRA_SAVE_DEPTH_PUSHED = "tv_storage_save_depth_pushed";

    private static boolean isSmartSaveActive() {
        StoragePathConfig.State cfg = StoragePathConfig.load();
        return cfg.enabled && cfg.smartSaveEnabled;
    }

    static boolean isKeepOriginalVideoNameEnabled() {
        return ConfigManager.keepOriginalVideoName != null
                && ConfigManager.keepOriginalVideoName.isEnable();
    }

    private static void installProvenanceAndMediaSaveHooks() {
        // 1. Track FileLoader#getPathToMessage* & getPathToAttach* -> dialogId & original video name LRUs
        Class<?> flCls = ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
        if (flCls != null) {
            BaseMethodHook pathToMsgHook = new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    StoragePathConfig.State cfg = StoragePathConfig.load();
                    boolean wantChat = cfg.enabled && cfg.smartSaveEnabled && cfg.organizeByChat;
                    boolean wantVidName = isKeepOriginalVideoNameEnabled();
                    if (!wantChat && !wantVidName) return;
                    Object res = param.getResult();
                    if (!(res instanceof File) || param.args == null || param.args.length == 0 || param.args[0] == null) {
                        return;
                    }
                    try {
                        File resolvedFile = (File) res;
                        if (wantChat) {
                            long did = extractDialogIdFromTlMessage(param.args[0]);
                            if (did != 0L) {
                                String path = resolvedFile.getAbsolutePath();
                                if (path != null && !path.isEmpty()) {
                                    PATH_DIALOG_CACHE.put(path, did);
                                }
                            }
                        }
                        if (wantVidName) {
                            Object doc = extractDocumentFromTlMessage(param.args[0]);
                            if (doc != null) {
                                cacheOriginalVideoNameForDocument(doc, resolvedFile);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            };
            String getPathMsgName = Obfuscate.getMethodName("FileLoader", "getPathToMessage");
            String getPathMsgCoreName = Obfuscate.getMethodName("FileLoader", "getPathToMessageCore");
            if (getPathMsgName != null && !getPathMsgName.isEmpty()) {
                XposedCompat.hookAllMethods(flCls, getPathMsgName, pathToMsgHook);
            }
            if (getPathMsgCoreName != null && !getPathMsgCoreName.isEmpty()
                    && !getPathMsgCoreName.equals(getPathMsgName)) {
                XposedCompat.hookAllMethods(flCls, getPathMsgCoreName, pathToMsgHook);
            }

            BaseMethodHook pathToAttachHook = new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isKeepOriginalVideoNameEnabled()) return;
                    Object res = param.getResult();
                    if (!(res instanceof File) || param.args == null || param.args.length == 0 || param.args[0] == null) {
                        return;
                    }
                    try {
                        Object attach = param.args[0];
                        if (ClassLoad.isTlInstance(attach, ClassNames.TLRPC_DOCUMENT, "Document")) {
                            cacheOriginalVideoNameForDocument(attach, (File) res);
                        }
                    } catch (Throwable ignored) {}
                }
            };
            String getPathAttachName = Obfuscate.getMethodName("FileLoader", "getPathToAttach");
            String getPathAttachCoreName = Obfuscate.getMethodName("FileLoader", "getPathToAttachCore");
            if (getPathAttachName != null && !getPathAttachName.isEmpty()) {
                XposedCompat.hookAllMethods(flCls, getPathAttachName, pathToAttachHook);
            }
            if (getPathAttachCoreName != null && !getPathAttachCoreName.isEmpty()
                    && !getPathAttachCoreName.equals(getPathAttachName)) {
                XposedCompat.hookAllMethods(flCls, getPathAttachCoreName, pathToAttachHook);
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
                    boolean smart = isSmartSaveActive();
                    boolean origVid = isKeepOriginalVideoNameEnabled();
                    if (!smart && !origVid) return;
                    pushSaveDepth();
                    param.setObjectExtra(EXTRA_SAVE_DEPTH_PUSHED, Boolean.TRUE);
                    long did = 0L;
                    if (param.args != null && param.args.length >= 3 && param.args[2] instanceof List<?>) {
                        List<?> list = (List<?>) param.args[2];
                        if (!list.isEmpty() && list.get(0) != null) {
                            if (smart) {
                                did = new MessageObject(list.get(0)).getDialogId();
                            }
                            if (origVid) {
                                for (Object item : list) {
                                    if (item == null) continue;
                                    try {
                                        com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC.Message owner =
                                                new MessageObject(item).getMessageOwner();
                                        if (owner != null && owner.get_Message() != null) {
                                            Object doc = extractDocumentFromTlMessage(owner.get_Message());
                                            if (doc != null) {
                                                cacheOriginalVideoNameForDocument(doc, null);
                                            }
                                        }
                                    } catch (Throwable ignored) {}
                                }
                            }
                        }
                    }
                    if (smart) {
                        setSaveChatNameIfUnset(did);
                        recordPendingSaveHint(null, SAVE_CHAT_NAME.get());
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_SAVE_DEPTH_PUSHED))) {
                        param.setObjectExtra(EXTRA_SAVE_DEPTH_PUSHED, null);
                        popSaveDepth();
                    }
                }
            });
        }

        String saveFileName = Obfuscate.getMethodName("MediaController", "saveFile");
        if (saveFileName != null && !saveFileName.isEmpty()) {
            XposedCompat.hookAllMethods(mcCls, saveFileName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    boolean smart = isSmartSaveActive();
                    boolean origVid = isKeepOriginalVideoNameEnabled();
                    if (!smart && !origVid) return;
                    pushSaveDepth();
                    param.setObjectExtra(EXTRA_SAVE_DEPTH_PUSHED, Boolean.TRUE);
                    String path = (param.args != null && param.args.length >= 1 && param.args[0] instanceof String)
                            ? (String) param.args[0]
                            : null;
                    if (smart) {
                        Long did = path != null ? PATH_DIALOG_CACHE.get(path) : null;
                        setSaveChatNameIfUnset(did != null ? did : 0L);
                        recordPendingSaveHint(path, SAVE_CHAT_NAME.get());
                    }
                    if (origVid && param.args != null && param.args.length >= 4 && path != null) {
                        int type = param.args[2] instanceof Integer ? (Integer) param.args[2] : -1;
                        String existingName = param.args[3] instanceof String ? (String) param.args[3] : null;
                        String mime = (param.args.length >= 5 && param.args[4] instanceof String)
                                ? (String) param.args[4]
                                : null;
                        if (type == 1 || (type == 2 && SmartSavePathBuilder.isVideoMimeOrExtension(mime, path))) {
                            String origName = lookupOriginalVideoFileName(path, mime);
                            if (origName != null) {
                                recordPendingVideoNameHint(path, origName);
                                if (SmartSavePathBuilder.shouldOverrideVideoSaveName(existingName, path)) {
                                    param.args[3] = origName;
                                }
                            }
                        }
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_SAVE_DEPTH_PUSHED))) {
                        param.setObjectExtra(EXTRA_SAVE_DEPTH_PUSHED, null);
                        popSaveDepth();
                    }
                }
            });
        }

        String saveInternalName = Obfuscate.getMethodName("MediaController", "saveFileInternal");
        if (saveInternalName != null && !saveInternalName.isEmpty()) {
            XposedCompat.hookAllMethods(mcCls, saveInternalName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    boolean smart = isSmartSaveActive();
                    boolean origVid = isKeepOriginalVideoNameEnabled();
                    if (!smart && !origVid) return;
                    pushSaveDepth();
                    param.setObjectExtra(EXTRA_SAVE_DEPTH_PUSHED, Boolean.TRUE);
                    long did = 0L;
                    String hintPath = null;
                    int type = -1;
                    File sourceFile = null;
                    int nameIdx = -1;
                    String nameArg = null;
                    if (param.args != null) {
                        Class<?> msgObjCls = smart
                                ? ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false)
                                : null;
                        for (int i = 0; i < param.args.length; i++) {
                            Object arg = param.args[i];
                            if (arg instanceof Integer && type < 0) {
                                type = (Integer) arg;
                            } else if (arg instanceof File) {
                                File f = (File) arg;
                                if (sourceFile == null) sourceFile = f;
                                String abs = f.getAbsolutePath();
                                if (hintPath == null) hintPath = abs;
                                if (smart) {
                                    Long cached = PATH_DIALOG_CACHE.get(abs);
                                    if (cached != null) did = cached;
                                }
                            } else if (arg instanceof String) {
                                if (nameIdx < 0) {
                                    nameIdx = i;
                                    nameArg = (String) arg;
                                }
                                if (hintPath == null) {
                                    hintPath = (String) arg;
                                    if (smart) {
                                        Long cached = PATH_DIALOG_CACHE.get(hintPath);
                                        if (cached != null) did = cached;
                                    }
                                }
                            } else if (smart && arg != null && msgObjCls != null && msgObjCls.isInstance(arg)) {
                                did = new MessageObject(arg).getDialogId();
                                break;
                            }
                        }
                    }
                    if (smart) {
                        setSaveChatNameIfUnset(did);
                        recordPendingSaveHint(hintPath, SAVE_CHAT_NAME.get());
                    }
                    if (origVid && sourceFile != null
                            && (type == 1 || (type == 2 && SmartSavePathBuilder.isVideoMimeOrExtension(null, sourceFile.getName())))) {
                        String origName = lookupOriginalVideoFileName(sourceFile.getAbsolutePath(), null);
                        if (origName == null) {
                            origName = peekPendingVideoNameHint(sourceFile.getAbsolutePath(), nameArg);
                        }
                        if (origName == null && type == 1 && nameArg != null
                                && !SmartSavePathBuilder.shouldOverrideVideoSaveName(nameArg, sourceFile.getName())) {
                            origName = SmartSavePathBuilder.resolveOriginalVideoFileName(
                                    nameArg, sourceFile.getName(), null);
                        }
                        if (origName != null) {
                            SAVE_ORIGINAL_VIDEO_NAME.set(origName);
                            if (type == 2 && nameIdx >= 0
                                    && SmartSavePathBuilder.shouldOverrideVideoSaveName(nameArg, sourceFile.getName())) {
                                param.args[nameIdx] = origName;
                            }
                        }
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_SAVE_DEPTH_PUSHED))) {
                        param.setObjectExtra(EXTRA_SAVE_DEPTH_PUSHED, null);
                        popSaveDepth();
                    }
                }
            });
        }
    }

    private static void installContentResolverInsertHook() {
        BaseMethodHook insertHook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(IN_CR_INSERT.get())) return;
                StoragePathConfig.State cfg = StoragePathConfig.load();
                boolean smart = cfg.enabled && cfg.smartSaveEnabled;
                boolean origVid = isKeepOriginalVideoNameEnabled();
                if (!smart && !origVid) return;
                if (param.args == null || param.args.length < 2
                        || !(param.args[0] instanceof Uri)
                        || !(param.args[1] instanceof ContentValues)) {
                    return;
                }
                Uri uri = (Uri) param.args[0];
                ContentValues cv = (ContentValues) param.args[1];
                String uriStr = uri.toString();
                if (!uriStr.startsWith("content://media/")) return;

                boolean inDepth = getSaveDepth() > 0;
                String dispName = cv.getAsString(MediaStore.MediaColumns.DISPLAY_NAME);
                String dataCol = cv.getAsString(MediaStore.MediaColumns.DATA);
                String cvMime = cv.getAsString(MediaStore.MediaColumns.MIME_TYPE);

                boolean applySmart = false;
                String crossThreadChat = null;
                if (smart) {
                    if (inDepth) {
                        applySmart = true;
                    } else {
                        crossThreadChat = consumePendingSaveHint(dispName, dataCol);
                        applySmart = crossThreadChat != null;
                    }
                }

                String finalVideoName = null;
                if (origVid && (uriStr.contains("/video/") || uriStr.contains("/downloads"))) {
                    String candidateName = inDepth ? SAVE_ORIGINAL_VIDEO_NAME.get() : null;
                    if (candidateName == null
                            && (uriStr.contains("/video/") || SmartSavePathBuilder.isVideoMimeOrExtension(cvMime, dispName))) {
                        candidateName = consumePendingVideoNameHint(dispName, dataCol);
                        if (candidateName == null) {
                            candidateName = lookupOriginalVideoFileName(
                                    dataCol != null ? dataCol : dispName, cvMime);
                        }
                    }
                    if (candidateName != null && SmartSavePathBuilder.shouldOverrideVideoSaveName(dispName, null)) {
                        finalVideoName = SmartSavePathBuilder.resolveOriginalVideoFileName(
                                candidateName, dispName, cvMime);
                    }
                }

                if (!applySmart && finalVideoName == null) {
                    return;
                }

                IN_CR_INSERT.set(Boolean.TRUE);
                param.setObjectExtra(EXTRA_CR_GUARD, Boolean.TRUE);
                try {
                    ContentValues patched = new ContentValues(cv);
                    if (applySmart) {
                        String chatName = inDepth ? SAVE_CHAT_NAME.get() : crossThreadChat;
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

                        if (cfg.saveAllToDownloads && !uriStr.contains("/downloads")) {
                            param.args[0] = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                            for (String col : new ArrayList<>(patched.keySet())) {
                                if (!isDownloadsAllowedColumn(col)) {
                                    patched.remove(col);
                                }
                            }
                        }
                        patched.put(MediaStore.MediaColumns.RELATIVE_PATH, newRel);
                    }
                    if (finalVideoName != null) {
                        patched.put(MediaStore.MediaColumns.DISPLAY_NAME, finalVideoName);
                    }
                    param.args[1] = patched;
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_CR_GUARD))) {
                    IN_CR_INSERT.remove();
                }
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
            long did = MappedReflect.getLong(tlMsg, "TLRPC$Message", "dialog_id", 0L);
            if (did != 0L) return did;
            Object peerObj = MappedReflect.getObject(tlMsg, "TLRPC$Message", "peer_id");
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
            return 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static long monotonicMs() {
        return System.nanoTime() / 1_000_000L;
    }

    static void recordPendingSaveHint(String filePathOrName, String chatName) {
        recordPendingSaveHint(filePathOrName, chatName, monotonicMs());
    }

    static void recordPendingSaveHint(String filePathOrName, String chatName, long nowMs) {
        String cleanChat = chatName != null ? chatName.trim() : "";
        PendingSaveEntry fileEntry = new PendingSaveEntry(cleanChat, nowMs + PENDING_FILE_TTL_MS);
        lastUiSaveHint = new PendingSaveEntry(cleanChat, nowMs + PENDING_UI_TTL_MS);
        if (filePathOrName == null || filePathOrName.trim().isEmpty()) {
            return;
        }
        String trimmed = filePathOrName.trim();
        PENDING_SAVE_CHAT_NAMES.put(trimmed, fileEntry);
        String base = extractBasenameLower(trimmed);
        if (!base.isEmpty()) {
            PENDING_SAVE_CHAT_NAMES.put("name:" + base, fileEntry);
        }
    }

    static String consumePendingSaveHint(String displayName, String dataPath) {
        return consumePendingSaveHint(displayName, dataPath, monotonicMs());
    }

    static String consumePendingSaveHint(String displayName, String dataPath, long nowMs) {
        if (dataPath != null && !dataPath.trim().isEmpty()) {
            PendingSaveEntry byPath = PENDING_SAVE_CHAT_NAMES.remove(dataPath.trim());
            if (byPath != null && byPath.expiryMs >= nowMs) {
                return byPath.chatName;
            }
            String base = extractBasenameLower(dataPath);
            if (!base.isEmpty()) {
                PendingSaveEntry byDataBase = PENDING_SAVE_CHAT_NAMES.remove("name:" + base);
                if (byDataBase != null && byDataBase.expiryMs >= nowMs) {
                    return byDataBase.chatName;
                }
            }
        }
        if (displayName != null && !displayName.trim().isEmpty()) {
            String base = extractBasenameLower(displayName);
            if (!base.isEmpty()) {
                PendingSaveEntry byName = PENDING_SAVE_CHAT_NAMES.remove("name:" + base);
                if (byName != null && byName.expiryMs >= nowMs) {
                    return byName.chatName;
                }
            }
        }
        PendingSaveEntry uiHint = lastUiSaveHint;
        if (uiHint != null && uiHint.expiryMs >= nowMs) {
            return uiHint.chatName;
        }
        return null;
    }

    static void clearPendingSaveHintsForTest() {
        PENDING_SAVE_CHAT_NAMES.clear();
        lastUiSaveHint = null;
    }

    private static Object extractDocumentFromTlMessage(Object tlMsg) {
        if (tlMsg == null) return null;
        try {
            Object media = MappedReflect.getObject(tlMsg, "TLRPC$Message", "media");
            if (media == null) return null;
            Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (doc != null && ClassLoad.isTlInstance(doc, ClassNames.TLRPC_DOCUMENT, "Document")) {
                return doc;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean isVideoDocument(Object doc) {
        if (doc == null) return false;
        String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
        boolean hasVideoAttr = false;
        List<?> attrs = MappedReflect.getList(doc, "TLRPC$Document", "attributes");
        if (attrs != null) {
            for (Object a : attrs) {
                if (a == null) continue;
                if (ClassLoad.isTlInstance(a, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_STICKER, "AttributeSticker")
                        || ClassLoad.isTlInstance(a, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_CUSTOM_EMOJI, "AttributeCustomEmoji")) {
                    return false;
                }
                if (ClassLoad.isTlInstance(a, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, "AttributeVideo")) {
                    hasVideoAttr = true;
                }
            }
        }
        return (mime != null && mime.trim().toLowerCase(Locale.ROOT).startsWith("video/")) || hasVideoAttr;
    }

    private static String extractDocumentOriginalFileName(Object doc) {
        if (doc == null) return null;
        Method gdf = resolveGetDocumentFileNameMethod();
        if (gdf != null) {
            try {
                Object r = gdf.invoke(null, doc);
                if (r instanceof String) {
                    String s = ((String) r).trim();
                    if (!s.isEmpty()) return s;
                }
            } catch (Throwable ignored) {}
        }
        String fixed = MappedReflect.getString(doc, "TLRPC$Document", "file_name_fixed");
        if (fixed != null && !fixed.trim().isEmpty()) {
            return fixed.trim();
        }
        List<?> attrs = MappedReflect.getList(doc, "TLRPC$Document", "attributes");
        if (attrs != null) {
            for (Object a : attrs) {
                if (ClassLoad.isTlInstance(a, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_FILENAME, "Filename")) {
                    String fn = MappedReflect.getString(a, "TLRPC$DocumentAttribute", "file_name");
                    if (fn != null && !fn.trim().isEmpty()) {
                        return fn.trim();
                    }
                }
            }
        }
        return null;
    }

    private static Method resolveGetDocumentFileNameMethod() {
        if (getDocFileNameResolved) return cachedGetDocFileName;
        getDocFileNameResolved = true;
        try {
            Class<?> flCls = ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
            Class<?> docCls = ClassLoad.getClass(ClassNames.TLRPC_DOCUMENT, Utils.classLoader, false);
            if (flCls == null || docCls == null) return null;
            String mapped = Obfuscate.getMethodName("FileLoader", "getDocumentFileName");
            for (String candidate : new String[]{mapped, "getDocumentFileName"}) {
                if (candidate == null || candidate.isEmpty()) continue;
                Method m = ReflectHelper.findMethodExactIfExists(flCls, candidate, docCls);
                if (m != null && m.getReturnType() == String.class) {
                    m.setAccessible(true);
                    cachedGetDocFileName = m;
                    return m;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void cacheOriginalVideoNameForDocument(Object doc, File resolvedFile) {
        if (!isVideoDocument(doc)) return;
        String rawName = extractDocumentOriginalFileName(doc);
        if (rawName == null || rawName.isEmpty()) return;
        String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
        String srcName = resolvedFile != null ? resolvedFile.getName() : null;
        String resolvedName = SmartSavePathBuilder.resolveOriginalVideoFileName(rawName, srcName, mime);
        if (resolvedName == null) return;

        int dcId = MappedReflect.getInt(doc, "TLRPC$Document", "dc_id", 0);
        long docId = MappedReflect.getLong(doc, "TLRPC$Document", "id", 0L);
        cacheOriginalVideoNameForPath(
                resolvedFile != null ? resolvedFile.getAbsolutePath() : null,
                dcId, docId, resolvedName);
    }

    static void cacheOriginalVideoNameForPath(String absPath, int dcId, long docId, String resolvedName) {
        if (resolvedName == null || resolvedName.isEmpty()) return;
        if (absPath != null && !absPath.trim().isEmpty()) {
            String trimmed = absPath.trim();
            PATH_ORIGINAL_VIDEO_NAMES.put(trimmed, resolvedName);
            String base = extractBasenameLower(trimmed);
            if (!base.isEmpty()) {
                PATH_ORIGINAL_VIDEO_NAMES.put("base:" + base, resolvedName);
            }
        }
        if (docId != 0L) {
            if (dcId > 0) {
                PATH_ORIGINAL_VIDEO_NAMES.put("doc:" + dcId + "_" + docId, resolvedName);
            }
            PATH_ORIGINAL_VIDEO_NAMES.put("docid:" + docId, resolvedName);
        }
    }

    static String lookupOriginalVideoFileName(String pathOrName, String mimeType) {
        if (pathOrName == null || pathOrName.trim().isEmpty()) return null;
        String trimmed = pathOrName.trim();
        String cached = PATH_ORIGINAL_VIDEO_NAMES.get(trimmed);
        if (cached == null) {
            String base = extractBasenameLower(trimmed);
            if (!base.isEmpty()) {
                cached = PATH_ORIGINAL_VIDEO_NAMES.get("base:" + base);
            }
        }
        if (cached == null) {
            String docKey = SmartSavePathBuilder.extractDocumentIdCacheKey(trimmed);
            if (docKey != null) {
                cached = PATH_ORIGINAL_VIDEO_NAMES.get("doc:" + docKey);
                if (cached == null) {
                    int underscore = docKey.indexOf('_');
                    if (underscore >= 0 && underscore + 1 < docKey.length()) {
                        cached = PATH_ORIGINAL_VIDEO_NAMES.get("docid:" + docKey.substring(underscore + 1));
                    }
                }
            }
        }
        if (cached == null) return null;
        return SmartSavePathBuilder.resolveOriginalVideoFileName(cached, trimmed, mimeType);
    }

    static void recordPendingVideoNameHint(String filePathOrName, String originalName) {
        recordPendingVideoNameHint(filePathOrName, originalName, monotonicMs());
    }

    static void recordPendingVideoNameHint(String filePathOrName, String originalName, long nowMs) {
        if (originalName == null || originalName.trim().isEmpty()) return;
        String cleanName = originalName.trim();
        PendingSaveEntry fileEntry = new PendingSaveEntry(cleanName, nowMs + PENDING_FILE_TTL_MS);
        lastUiVideoNameHint = new PendingSaveEntry(cleanName, nowMs + PENDING_UI_TTL_MS);
        if (filePathOrName == null || filePathOrName.trim().isEmpty()) return;
        String trimmed = filePathOrName.trim();
        PENDING_SAVE_VIDEO_NAMES.put(trimmed, fileEntry);
        String base = extractBasenameLower(trimmed);
        if (!base.isEmpty()) {
            PENDING_SAVE_VIDEO_NAMES.put("name:" + base, fileEntry);
        }
        String docKey = SmartSavePathBuilder.extractDocumentIdCacheKey(trimmed);
        if (docKey != null) {
            PENDING_SAVE_VIDEO_NAMES.put("doc:" + docKey, fileEntry);
        }
    }

    static String peekPendingVideoNameHint(String filePathOrName, String displayName) {
        return lookupPendingVideoNameHint(filePathOrName, displayName, monotonicMs(), false);
    }

    static String consumePendingVideoNameHint(String displayName, String dataPath) {
        return lookupPendingVideoNameHint(dataPath, displayName, monotonicMs(), true);
    }

    static String consumePendingVideoNameHint(String displayName, String dataPath, long nowMs) {
        return lookupPendingVideoNameHint(dataPath, displayName, nowMs, true);
    }

    private static String lookupPendingVideoNameHint(
            String dataPath, String displayName, long nowMs, boolean remove) {
        String[] candidates = {dataPath, displayName};
        for (String c : candidates) {
            if (c == null || c.trim().isEmpty()) continue;
            String trimmed = c.trim();
            String res = fetchPendingVideoEntry(trimmed, nowMs, remove);
            if (res != null) return res;
            String base = extractBasenameLower(trimmed);
            if (!base.isEmpty()) {
                res = fetchPendingVideoEntry("name:" + base, nowMs, remove);
                if (res != null) return res;
            }
            String docKey = SmartSavePathBuilder.extractDocumentIdCacheKey(trimmed);
            if (docKey != null) {
                res = fetchPendingVideoEntry("doc:" + docKey, nowMs, remove);
                if (res != null) return res;
            }
        }
        PendingSaveEntry uiHint = lastUiVideoNameHint;
        if (uiHint != null && uiHint.expiryMs >= nowMs && !uiHint.chatName.isEmpty()) {
            return uiHint.chatName;
        }
        return null;
    }

    private static String fetchPendingVideoEntry(String key, long nowMs, boolean remove) {
        PendingSaveEntry entry = remove
                ? PENDING_SAVE_VIDEO_NAMES.remove(key)
                : PENDING_SAVE_VIDEO_NAMES.get(key);
        if (entry != null && entry.expiryMs >= nowMs && !entry.chatName.isEmpty()) {
            return entry.chatName;
        }
        return null;
    }

    static void clearOriginalVideoNameCachesForTest() {
        PATH_ORIGINAL_VIDEO_NAMES.clear();
        PENDING_SAVE_VIDEO_NAMES.clear();
        lastUiVideoNameHint = null;
    }

    static boolean isDownloadsAllowedColumn(String key) {
        return key != null && DOWNLOADS_ALLOWED_COLUMNS.contains(key);
    }

    private static String extractBasenameLower(String pathOrName) {
        if (pathOrName == null) return "";
        String s = pathOrName.trim();
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0 && slash + 1 < s.length()) {
            s = s.substring(slash + 1);
        }
        return s.toLowerCase(Locale.ROOT);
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
            SAVE_ORIGINAL_VIDEO_NAME.remove();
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
