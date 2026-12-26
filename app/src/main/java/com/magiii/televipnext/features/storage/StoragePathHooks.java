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
                    if (!isSmartSaveActive()) return;
                    pushSaveDepth();
                    param.setObjectExtra(EXTRA_SAVE_DEPTH_PUSHED, Boolean.TRUE);
                    long did = 0L;
                    if (param.args != null && param.args.length >= 3 && param.args[2] instanceof List<?>) {
                        List<?> list = (List<?>) param.args[2];
                        if (!list.isEmpty() && list.get(0) != null) {
                            did = new MessageObject(list.get(0)).getDialogId();
                        }
                    }
                    setSaveChatNameIfUnset(did);
                    recordPendingSaveHint(null, SAVE_CHAT_NAME.get());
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
                    if (!isSmartSaveActive()) return;
                    pushSaveDepth();
                    param.setObjectExtra(EXTRA_SAVE_DEPTH_PUSHED, Boolean.TRUE);
                    String path = (param.args != null && param.args.length >= 1 && param.args[0] instanceof String)
                            ? (String) param.args[0]
                            : null;
                    Long did = path != null ? PATH_DIALOG_CACHE.get(path) : null;
                    setSaveChatNameIfUnset(did != null ? did : 0L);
                    recordPendingSaveHint(path, SAVE_CHAT_NAME.get());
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
                    if (!isSmartSaveActive()) return;
                    pushSaveDepth();
                    param.setObjectExtra(EXTRA_SAVE_DEPTH_PUSHED, Boolean.TRUE);
                    long did = 0L;
                    String hintPath = null;
                    if (param.args != null) {
                        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
                        for (Object arg : param.args) {
                            if (arg instanceof File) {
                                String abs = ((File) arg).getAbsolutePath();
                                if (hintPath == null) hintPath = abs;
                                Long cached = PATH_DIALOG_CACHE.get(abs);
                                if (cached != null) did = cached;
                            } else if (arg instanceof String && hintPath == null) {
                                hintPath = (String) arg;
                                Long cached = PATH_DIALOG_CACHE.get(hintPath);
                                if (cached != null) did = cached;
                            } else if (arg != null && msgObjCls != null && msgObjCls.isInstance(arg)) {
                                did = new MessageObject(arg).getDialogId();
                                break;
                            }
                        }
                    }
                    setSaveChatNameIfUnset(did);
                    recordPendingSaveHint(hintPath, SAVE_CHAT_NAME.get());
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

                boolean inDepth = getSaveDepth() > 0;
                String crossThreadChat = null;
                if (!inDepth) {
                    String dispName = cv.getAsString(MediaStore.MediaColumns.DISPLAY_NAME);
                    String dataCol = cv.getAsString(MediaStore.MediaColumns.DATA);
                    crossThreadChat = consumePendingSaveHint(dispName, dataCol);
                    if (crossThreadChat == null) {
                        return;
                    }
                }

                IN_CR_INSERT.set(Boolean.TRUE);
                param.setObjectExtra(EXTRA_CR_GUARD, Boolean.TRUE);
                try {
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

                    ContentValues patched = new ContentValues(cv);
                    if (cfg.saveAllToDownloads && !uriStr.contains("/downloads")) {
                        param.args[0] = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                        for (String col : new ArrayList<>(patched.keySet())) {
                            if (!isDownloadsAllowedColumn(col)) {
                                patched.remove(col);
                            }
                        }
                    }
                    patched.put(MediaStore.MediaColumns.RELATIVE_PATH, newRel);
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
