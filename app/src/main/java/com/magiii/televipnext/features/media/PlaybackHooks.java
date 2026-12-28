package com.magiii.televipnext.features.media;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import com.magiii.televipnext.core.utils.ModuleStorage;
import java.util.concurrent.ExecutorService;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Runtime hooks for Media Playback &amp; Data Saver enhancements and On-Demand Song Lyrics.
 */
public final class PlaybackHooks {

    public static final int OPTION_VIEW_LYRICS = 8353922;

    private static final String PREF_ORIG_COMPRESS_VIDEO2 = "televipnext_orig_compress_video2";
    private static final String PREF_ORIG_PHOTO_HD_DEFAULT = "televipnext_orig_photo_hd_default";
    private static final String EXTRA_SEQUENTIAL_FRAME = "televip_seq_frame";
    private static final String EXTRA_LAUNCH_PAUSE_INC = "televip_launch_pause_inc";
    private static final String EXTRA_ON_PHOTO_SHOW_INC = "televip_on_photo_show_inc";

    private static volatile boolean initialized = false;
    private static volatile boolean downloadControlsInitialized = false;
    private static volatile boolean nativeDoubleTapDurationHooked = false;
    private static final ThreadLocal<Set<Object>> ACTIVE_SEQUENTIAL_QUEUES =
            ThreadLocal.withInitial(() -> Collections.newSetFromMap(new IdentityHashMap<>()));
    private static final ThreadLocal<int[]> IN_LAUNCH_ON_PAUSE = ThreadLocal.withInitial(() -> new int[]{0});
    private static final ThreadLocal<int[]> IN_ON_PHOTO_SHOW = ThreadLocal.withInitial(() -> new int[]{0});
    private static final ThreadLocal<boolean[]> SPEED_APPLIED_IN_SHOW =
            ThreadLocal.withInitial(() -> new boolean[]{false});

    private static final class SequentialFrame {
        final Object queue;
        final List<Object> deferred;

        SequentialFrame(Object queue, List<Object> deferred) {
            this.queue = queue;
            this.deferred = deferred;
        }
    }

    static final class SequentialQueueBinding {
        final Class<?> queueClass;
        final Method hookMethod;
        final Field allOpsField;
        final Field runnableQueueField;
        final Field checkOpsRunnableField;

        SequentialQueueBinding(
                Class<?> queueClass,
                Method hookMethod,
                Field allOpsField,
                Field runnableQueueField,
                Field checkOpsRunnableField) {
            this.queueClass = queueClass;
            this.hookMethod = hookMethod;
            this.allOpsField = allOpsField;
            this.runnableQueueField = runnableQueueField;
            this.checkOpsRunnableField = checkOpsRunnableField;
        }

        Object extractActiveQueue(Object hookThis) {
            if (hookThis == null) return null;
            if (runnableQueueField == null) {
                return queueClass.isInstance(hookThis) ? hookThis : null;
            }
            try {
                Object queue = runnableQueueField.get(hookThis);
                if (queue == null || !queueClass.isInstance(queue)) return null;
                if (checkOpsRunnableField != null && checkOpsRunnableField.get(queue) != hookThis) {
                    return null;
                }
                return queue;
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    private static final ExecutorService LYRICS_EXECUTOR = ModuleStorage.ioPool();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Method> PAUSE_METHOD_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final Method MISSING_PAUSE_METHOD;
    private static volatile boolean networkCallbackRegistered = false;
    private static volatile boolean cachedDataSaverMetered = false;
    private static volatile long lastNetworkFallbackNs = 0L;
    private static final long NETWORK_FALLBACK_TTL_NS = 5_000_000_000L;

    static {
        Method mm = null;
        try {
            mm = PlaybackHooks.class.getDeclaredMethod("init");
        } catch (Throwable ignored) {}
        MISSING_PAUSE_METHOD = mm;
    }

    private PlaybackHooks() {}

    public static synchronized void init() {
        if (initialized) return;
        try {
            hookMediaController();
            hookPhotoViewer();
            hookDefaultVideoQuality();
            hookVolumeKeyKeepMuted();
            hookVoiceFullPlayer();
            hookBackgroundVideoPlayback();
            hookMediaEditStateHighQuality();
            syncBestQualityPref();
            initialized = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static synchronized void initDownloadControls() {
        if (downloadControlsInitialized) return;
        try {
            hookDownloadController();
            hookSequentialDownloadQueue();
            downloadControlsInitialized = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static boolean isDataSaverHoldEnabled() {
        return ConfigManager.dataSaverHold != null && ConfigManager.dataSaverHold.isEnable();
    }

    private static boolean isSequentialDownloadsEnabled() {
        return ConfigManager.sequentialDownloads != null && ConfigManager.sequentialDownloads.isEnable();
    }

    static boolean shouldSuppressVoiceAutoAdvanceCleanup(
            PlaybackConfig.State cfg, boolean byVoiceEnd, boolean playingVoiceOrRound) {
        return cfg != null && cfg.enabled && cfg.voicePlayOneAtATime && byVoiceEnd && playingVoiceOrRound;
    }

    private static void hookMediaController() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MEDIA_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null) return;

        // 1. Play voice messages one at a time (stop auto-advancing)
        String cleanupName = Obfuscate.getMethodName("MediaController", "cleanupPlayer");
        Method cleanupM = ReflectHelper.findMethodExactIfExists(
                mcCls, cleanupName, boolean.class, boolean.class, boolean.class, boolean.class);
        if (cleanupM == null && !"cleanupPlayer".equals(cleanupName)) {
            cleanupM = ReflectHelper.findMethodExactIfExists(
                    mcCls, "cleanupPlayer", boolean.class, boolean.class, boolean.class, boolean.class);
        }
        if (cleanupM != null && !Modifier.isStatic(cleanupM.getModifiers())
                && cleanupM.getReturnType() == void.class) {
            cleanupM.setAccessible(true);
        } else {
            cleanupM = null;
        }
        final Method cleanupMethod = cleanupM;

        if (cleanupMethod != null) {
            HMethod.hookMethod(cleanupMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 4 || !Boolean.TRUE.equals(param.args[2])) {
                        return;
                    }
                    PlaybackConfig.State cfg = PlaybackConfig.load();
                    if (shouldSuppressVoiceAutoAdvanceCleanup(
                            cfg, true, isCurrentPlayingVoiceOrRoundVideo(param.thisObject))) {
                        param.args[2] = Boolean.FALSE;
                        param.args[1] = Boolean.TRUE;
                    }
                }
            });
        }

        for (String key : new String[]{"playNextMessage", "playNextMessageWithoutOrder"}) {
            String mName = Obfuscate.getMethodName("MediaController", key);
            if (mName == null || mName.isEmpty()) continue;
            XposedCompat.hookAllMethods(mcCls, mName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    PlaybackConfig.State cfg = PlaybackConfig.load();
                    if (!cfg.enabled || !cfg.voicePlayOneAtATime) return;
                    if (isCurrentPlayingVoiceOrRoundVideo(param.thisObject)) {
                        if (param.args != null && param.args.length >= 1
                                && Boolean.TRUE.equals(param.args[0])
                                && cleanupMethod != null && param.thisObject != null) {
                            try {
                                cleanupMethod.invoke(param.thisObject,
                                        Boolean.TRUE, Boolean.TRUE, Boolean.FALSE, Boolean.FALSE);
                            } catch (Throwable ignored) {}
                        }
                        param.setResult(null);
                    }
                }
            });
        }

        // 2. Keep voice/round-video messages quiet while device is locked
        String playName = Obfuscate.getMethodName("MediaController", "playMessage");
        if (playName != null && !playName.isEmpty()) {
            XposedCompat.hookAllMethods(mcCls, playName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    PlaybackConfig.State cfg = PlaybackConfig.load();
                    if (!cfg.enabled || !cfg.keepVoiceQuietWhileLocked) return;
                    if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
                    if (isVoiceOrRoundVideoMessage(param.args[0]) && isDeviceLocked()) {
                        param.setResult(Boolean.FALSE);
                    }
                }
            });
        }
    }

    private static void hookPhotoViewer() {
        Class<?> pvCls = ClassLoad.getClass(ClassNames.PHOTO_VIEWER, Utils.classLoader, false);
        if (pvCls == null) return;

        String muteFieldName = Obfuscate.getFieldName("PhotoViewer", "muteVideo");
        Field muteF = ReflectHelper.findFieldIfExists(pvCls, muteFieldName);
        if (muteF == null && !"muteVideo".equals(muteFieldName)) {
            muteF = ReflectHelper.findFieldIfExists(pvCls, "muteVideo");
        }
        final Field muteVideoField = (muteF != null && muteF.getType() == boolean.class) ? muteF : null;
        if (muteVideoField != null) muteVideoField.setAccessible(true);

        String updMuteName = Obfuscate.getMethodName("PhotoViewer", "updateMuteButton");
        Method updMuteM = ReflectHelper.findMethodExactIfExists(pvCls, updMuteName);
        if (updMuteM == null && !"updateMuteButton".equals(updMuteName)) {
            updMuteM = ReflectHelper.findMethodExactIfExists(pvCls, "updateMuteButton");
        }
        final Method updateMuteMethod = updMuteM;
        if (updateMuteMethod != null) updateMuteMethod.setAccessible(true);

        // 1. Start videos muted & apply Best Quality Media default on PhotoViewer#openPhoto
        String openName = Obfuscate.getMethodName("PhotoViewer", "openPhoto");
        if (openName != null && !openName.isEmpty()) {
            XposedCompat.hookAllMethods(pvCls, openName, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    PlaybackConfig.State cfg = PlaybackConfig.load();
                    if (!cfg.enabled || param.thisObject == null) return;
                    if (cfg.startVideosMuted) {
                        try {
                            if (muteVideoField != null) {
                                muteVideoField.setBoolean(param.thisObject, true);
                            }
                            if (updateMuteMethod != null) {
                                updateMuteMethod.invoke(param.thisObject);
                            }
                        } catch (Throwable ignored) {}
                    }
                    if (cfg.sendBestQualityMedia || cfg.sendHdPhotos) {
                        syncBestQualityPref();
                    }
                }
            });
        }

        // 2. Custom Video Double-Tap Skip Duration
        hookNativeDoubleTapSeekDuration(pvCls);

        // 3. Default Video Playback Speed (applied inside PhotoViewer#onPhotoShow before setMenuItemIcon/preparePlayer)
        hookDefaultVideoSpeed(pvCls);

        String seekName = Obfuscate.getMethodName("PhotoViewer", "seekVideoOrWebTo");
        Method seekM = ReflectHelper.findMethodExactIfExists(pvCls, seekName, long.class);
        if (seekM == null && !"seekVideoOrWebTo".equals(seekName)) {
            seekM = ReflectHelper.findMethodExactIfExists(pvCls, "seekVideoOrWebTo", long.class);
        }
        if (seekM != null) {
            HMethod.hookMethod(seekM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (nativeDoubleTapDurationHooked) return;
                    PlaybackConfig.State cfg = PlaybackConfig.load();
                    if (!cfg.enabled || cfg.doubleTapSkipSeconds == PlaybackConfig.DEFAULT_SKIP_SECONDS) return;
                    if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Long)) return;
                    long curPos = readVideoPlayerCurrentPosition(param.thisObject);
                    if (curPos < 0L) return;
                    long target = (Long) param.args[0];
                    long adjusted = PlaybackConfig.adjustSeekTargetMs(curPos, target, cfg.doubleTapSkipSeconds);
                    if (adjusted != target) {
                        param.args[0] = adjusted;
                    }
                }
            });
        }

        if (!nativeDoubleTapDurationHooked) {
            Class<?> vfdCls = ClassLoad.getClass(
                    "org.telegram.ui.Components.VideoForwardDrawable", Utils.classLoader, false);
            Method addTimeM = vfdCls != null
                    ? ReflectHelper.findMethodExactIfExists(vfdCls, "addTime", long.class)
                    : null;
            if (addTimeM != null) {
                HMethod.hookMethod(addTimeM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Long)) {
                            return;
                        }
                        PlaybackConfig.State cfg = PlaybackConfig.load();
                        if (!shouldOverrideNativeDoubleTapDuration(cfg)) return;
                        long orig = (Long) param.args[0];
                        long adjusted = adjustForwardDrawableTimeMs(orig, cfg.doubleTapSkipSeconds);
                        if (adjusted != orig) {
                            param.args[0] = adjusted;
                        }
                    }
                });
            }
        }
    }

    static boolean isDefaultVideoQualityActive(PlaybackConfig.State cfg) {
        return cfg != null && cfg.enabled
                && PlaybackConfig.sanitizeVideoQuality(cfg.defaultVideoQuality)
                        != PlaybackConfig.VIDEO_QUALITY_AUTO;
    }

    static int selectDefaultQualityIndex(int mode, boolean[] originals, int[] widths, int[] heights) {
        int sanitized = PlaybackConfig.sanitizeVideoQuality(mode);
        if (sanitized == PlaybackConfig.VIDEO_QUALITY_AUTO) {
            return -1;
        }
        if (originals == null || widths == null || heights == null) {
            return -1;
        }
        int n = originals.length;
        if (n == 0 || widths.length != n || heights.length != n) {
            return -1;
        }
        if (sanitized == PlaybackConfig.VIDEO_QUALITY_ORIGINAL) {
            int bestOrigIdx = -1;
            long bestOrigArea = -1L;
            int bestAreaIdx = -1;
            long bestArea = -1L;
            for (int i = 0; i < n; i++) {
                long area = (long) Math.max(0, widths[i]) * Math.max(0, heights[i]);
                if (originals[i]) {
                    if (bestOrigIdx < 0 || area > bestOrigArea) {
                        bestOrigIdx = i;
                        bestOrigArea = area;
                    }
                }
                if (bestAreaIdx < 0 || area > bestArea) {
                    bestAreaIdx = i;
                    bestArea = area;
                }
            }
            return bestOrigIdx >= 0 ? bestOrigIdx : bestAreaIdx;
        }
        int bestIdx = -1;
        long bestArea = -1L;
        boolean bestOrig = false;
        for (int i = 0; i < n; i++) {
            long area = (long) Math.max(0, widths[i]) * Math.max(0, heights[i]);
            boolean isOrig = originals[i];
            if (bestIdx < 0 || area > bestArea || (area == bestArea && isOrig && !bestOrig)) {
                bestIdx = i;
                bestArea = area;
                bestOrig = isOrig;
            }
        }
        return bestIdx;
    }

    private static Field resolveQualityField(
            Class<?> qualityCls, String mappedKey, String fallbackName, Class<?> expectedType) {
        String mapped = Obfuscate.getFieldName("VideoPlayer$Quality", mappedKey);
        Field f = (mapped != null && !mapped.isEmpty())
                ? ReflectHelper.findFieldIfExists(qualityCls, mapped)
                : null;
        if (f == null && !fallbackName.equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(qualityCls, fallbackName);
        }
        if (f != null && !Modifier.isStatic(f.getModifiers()) && f.getType() == expectedType) {
            f.setAccessible(true);
            return f;
        }
        return null;
    }

    private static void hookDefaultVideoQuality() {
        Class<?> vpCls = ClassLoad.getClass(ClassNames.VIDEO_PLAYER, Utils.classLoader, false);
        Class<?> qualityCls = ClassLoad.getClass(ClassNames.VIDEO_PLAYER_QUALITY, Utils.classLoader, false);
        if (vpCls == null || qualityCls == null) return;

        String prepName = Obfuscate.getMethodName("VideoPlayer", "preparePlayerQuality");
        Method prepM = (prepName != null && !prepName.isEmpty())
                ? ReflectHelper.findMethodExactIfExists(vpCls, prepName, ArrayList.class, qualityCls)
                : null;
        if (prepM == null && !"preparePlayer".equals(prepName)) {
            prepM = ReflectHelper.findMethodExactIfExists(vpCls, "preparePlayer", ArrayList.class, qualityCls);
        }
        if (prepM == null || Modifier.isStatic(prepM.getModifiers()) || prepM.getReturnType() != void.class) {
            return;
        }

        final Field originalField = resolveQualityField(qualityCls, "original", "original", boolean.class);
        final Field widthField = resolveQualityField(qualityCls, "width", "width", int.class);
        final Field heightField = resolveQualityField(qualityCls, "height", "height", int.class);
        if (originalField == null && (widthField == null || heightField == null)) {
            return;
        }

        HMethod.hookMethod(prepM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                PlaybackConfig.State cfg = PlaybackConfig.load();
                if (!isDefaultVideoQualityActive(cfg)) return;
                if (param.args == null || param.args.length < 2 || param.args[1] != null
                        || !(param.args[0] instanceof List<?>)) {
                    return;
                }
                List<?> rawList = (List<?>) param.args[0];
                int rawSize = rawList.size();
                if (rawSize == 0) return;

                List<Object> validItems = new ArrayList<>(rawSize);
                for (int i = 0; i < rawSize; i++) {
                    Object item = rawList.get(i);
                    if (item != null && qualityCls.isInstance(item)) {
                        validItems.add(item);
                    }
                }
                int count = validItems.size();
                if (count == 0) return;

                boolean[] originals = new boolean[count];
                int[] widths = new int[count];
                int[] heights = new int[count];
                try {
                    for (int i = 0; i < count; i++) {
                        Object item = validItems.get(i);
                        originals[i] = originalField != null && originalField.getBoolean(item);
                        widths[i] = widthField != null ? widthField.getInt(item) : 0;
                        heights[i] = heightField != null ? heightField.getInt(item) : 0;
                    }
                } catch (Throwable ignored) {
                    return;
                }
                int bestIdx = selectDefaultQualityIndex(cfg.defaultVideoQuality, originals, widths, heights);
                if (bestIdx >= 0 && bestIdx < count) {
                    param.args[1] = validItems.get(bestIdx);
                }
            }
        });
    }

    static boolean isDefaultVideoSpeedActive(PlaybackConfig.State cfg) {
        return cfg != null && cfg.enabled
                && PlaybackConfig.sanitizeVideoSpeedPercent(cfg.defaultVideoSpeedPercent)
                        != PlaybackConfig.DEFAULT_VIDEO_SPEED_PERCENT;
    }

    static boolean shouldApplyDefaultVideoSpeed(PlaybackConfig.State cfg, float currentSpeed) {
        if (!isDefaultVideoSpeedActive(cfg)) return false;
        // Telegram only persists non-1.0x per-video overrides in SharedPreferences("playback_speed"),
        // deleting the key on 1.0x. So 1.0f here means no explicit per-video speed was saved.
        return Math.abs(currentSpeed - 1.0f) < 0.001f;
    }

    private static void hookDefaultVideoSpeed(Class<?> pvCls) {
        String speedFieldName = Obfuscate.getFieldName("PhotoViewer", "currentVideoSpeed");
        Field speedF = ReflectHelper.findFieldIfExists(pvCls, speedFieldName);
        if (speedF == null && !"currentVideoSpeed".equals(speedFieldName)) {
            speedF = ReflectHelper.findFieldIfExists(pvCls, "currentVideoSpeed");
        }
        final Field currentSpeedField = (speedF != null && !Modifier.isStatic(speedF.getModifiers())
                && speedF.getType() == float.class) ? speedF : null;
        if (currentSpeedField == null) return;
        currentSpeedField.setAccessible(true);

        String iconName = Obfuscate.getMethodName("PhotoViewer", "setMenuItemIcon");
        Method iconM = findPhotoViewerMenuIconMethod(pvCls, iconName);
        if (iconM == null && !"setMenuItemIcon".equals(iconName)) {
            iconM = findPhotoViewerMenuIconMethod(pvCls, "setMenuItemIcon");
        }
        final Method setMenuItemIconMethod = iconM;
        if (setMenuItemIconMethod != null) {
            setMenuItemIconMethod.setAccessible(true);
            HMethod.hookMethod(setMenuItemIconMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (IN_ON_PHOTO_SHOW.get()[0] <= 0 || param.thisObject == null) return;
                    PlaybackConfig.State cfg = PlaybackConfig.load();
                    if (!isDefaultVideoSpeedActive(cfg)) return;
                    try {
                        float cur = currentSpeedField.getFloat(param.thisObject);
                        if (shouldApplyDefaultVideoSpeed(cfg, cur)) {
                            currentSpeedField.setFloat(
                                    param.thisObject,
                                    PlaybackConfig.videoSpeedFactor(cfg.defaultVideoSpeedPercent));
                            SPEED_APPLIED_IN_SHOW.get()[0] = true;
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }

        Class<?> vpCls = ClassLoad.getClass(ClassNames.VIDEO_PLAYER, Utils.classLoader, false);
        Method vpSetSpeedM = null;
        if (vpCls != null) {
            String vpSpeedName = Obfuscate.getMethodName("VideoPlayer", "setPlaybackSpeed");
            vpSetSpeedM = ReflectHelper.findMethodExactIfExists(vpCls, vpSpeedName, float.class);
            if (vpSetSpeedM == null && !"setPlaybackSpeed".equals(vpSpeedName)) {
                vpSetSpeedM = ReflectHelper.findMethodExactIfExists(vpCls, "setPlaybackSpeed", float.class);
            }
            if (vpSetSpeedM != null && (Modifier.isStatic(vpSetSpeedM.getModifiers())
                    || vpSetSpeedM.getReturnType() != void.class)) {
                vpSetSpeedM = null;
            }
            if (vpSetSpeedM != null) vpSetSpeedM.setAccessible(true);
        }
        final Method vpSetPlaybackSpeedMethod = vpSetSpeedM;

        String onShowName = Obfuscate.getMethodName("PhotoViewer", "onPhotoShow");
        List<Method> onShowMethods = findPhotoViewerOnPhotoShowMethods(pvCls, onShowName);
        if (onShowMethods.isEmpty() && !"onPhotoShow".equals(onShowName)) {
            onShowMethods = findPhotoViewerOnPhotoShowMethods(pvCls, "onPhotoShow");
        }
        for (Method onShowM : onShowMethods) {
            HMethod.hookMethod(onShowM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isDefaultVideoSpeedActive(PlaybackConfig.load())) return;
                    int[] depth = IN_ON_PHOTO_SHOW.get();
                    if (depth[0] == 0) {
                        SPEED_APPLIED_IN_SHOW.get()[0] = false;
                    }
                    depth[0]++;
                    param.setObjectExtra(EXTRA_ON_PHOTO_SHOW_INC, Boolean.TRUE);
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!Boolean.TRUE.equals(param.getObjectExtra(EXTRA_ON_PHOTO_SHOW_INC))) {
                        return;
                    }
                    int[] depth = IN_ON_PHOTO_SHOW.get();
                    if (depth[0] > 0) depth[0]--;
                    if (depth[0] > 0 || SPEED_APPLIED_IN_SHOW.get()[0] || param.thisObject == null) {
                        return;
                    }
                    PlaybackConfig.State cfg = PlaybackConfig.load();
                    if (!isDefaultVideoSpeedActive(cfg)) return;
                    try {
                        float cur = currentSpeedField.getFloat(param.thisObject);
                        if (!shouldApplyDefaultVideoSpeed(cfg, cur)) return;
                        float target = PlaybackConfig.videoSpeedFactor(cfg.defaultVideoSpeedPercent);
                        currentSpeedField.setFloat(param.thisObject, target);
                        if (setMenuItemIconMethod != null) {
                            if (setMenuItemIconMethod.getParameterTypes().length == 2) {
                                setMenuItemIconMethod.invoke(param.thisObject, Boolean.FALSE, Boolean.TRUE);
                            } else if (setMenuItemIconMethod.getParameterTypes().length == 1) {
                                setMenuItemIconMethod.invoke(param.thisObject, Boolean.FALSE);
                            }
                        }
                        if (vpSetPlaybackSpeedMethod != null) {
                            Object vp = MappedReflect.getObject(param.thisObject, "PhotoViewer", "videoPlayer");
                            if (vp != null) {
                                vpSetPlaybackSpeedMethod.invoke(vp, target);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }
    }

    private static Method findPhotoViewerMenuIconMethod(Class<?> pvCls, String name) {
        if (pvCls == null || name == null || name.isEmpty()) return null;
        Method m = ReflectHelper.findMethodExactIfExists(pvCls, name, boolean.class, boolean.class);
        if (m == null) {
            m = ReflectHelper.findMethodExactIfExists(pvCls, name, boolean.class);
        }
        if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
            return m;
        }
        return null;
    }

    private static List<Method> findPhotoViewerOnPhotoShowMethods(Class<?> pvCls, String name) {
        List<Method> result = new ArrayList<>();
        if (pvCls == null || name == null || name.isEmpty()) return result;
        for (Method m : pvCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers())
                    && m.getName().equals(name)
                    && m.getReturnType() == void.class
                    && m.getParameterTypes().length >= 4) {
                result.add(m);
            }
        }
        return result;
    }

    static boolean shouldOverrideNativeDoubleTapDuration(PlaybackConfig.State cfg) {
        return cfg != null && cfg.enabled && cfg.doubleTapSkipSeconds != PlaybackConfig.DEFAULT_SKIP_SECONDS;
    }

    static int resolveNativeDoubleTapDurationMs(PlaybackConfig.State cfg) {
        return PlaybackConfig.sanitizeSkipSeconds(
                cfg != null ? cfg.doubleTapSkipSeconds : PlaybackConfig.DEFAULT_SKIP_SECONDS) * 1000;
    }

    static long adjustForwardDrawableTimeMs(long argMs, int configuredSkipSec) {
        int sec = PlaybackConfig.sanitizeSkipSeconds(configuredSkipSec);
        if (sec == PlaybackConfig.DEFAULT_SKIP_SECONDS) {
            return argMs;
        }
        if (argMs == 10_000L) {
            return sec * 1000L;
        }
        if (argMs == -10_000L) {
            return -(sec * 1000L);
        }
        return argMs;
    }

    private static void hookNativeDoubleTapSeekDuration(Class<?> pvCls) {
        BaseMethodHook hook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                PlaybackConfig.State cfg = PlaybackConfig.load();
                if (shouldOverrideNativeDoubleTapDuration(cfg)) {
                    param.setResult(resolveNativeDoubleTapDurationMs(cfg));
                }
            }
        };
        boolean hookedAny = false;
        String[][] staticGetters = {
                {"xyz.nextalone.nagram.NaConfig", "getDoubleTapSeekDurationMs"},
                {"com.exteragram.messenger.ExteraConfig", "getDoubleTapSeekDurationMillis"}
        };
        for (String[] spec : staticGetters) {
            Class<?> cls = ReflectHelper.findClassIfExists(spec[0], Utils.classLoader);
            if (cls == null) continue;
            Method m = ReflectHelper.findMethodExactIfExists(cls, spec[1]);
            if (m != null && Modifier.isStatic(m.getModifiers()) && m.getReturnType() == int.class) {
                HMethod.hookMethod(m, hook);
                hookedAny = true;
            }
        }
        if (pvCls != null) {
            String mapped = Obfuscate.getMethodName("PhotoViewer", "getDoubleTapDuration");
            Method pvDur = (mapped != null && !mapped.isEmpty())
                    ? ReflectHelper.findMethodExactIfExists(pvCls, mapped)
                    : null;
            if (pvDur == null && !"getDoubleTapDuration".equals(mapped)) {
                pvDur = ReflectHelper.findMethodExactIfExists(pvCls, "getDoubleTapDuration");
            }
            if (pvDur != null && !Modifier.isStatic(pvDur.getModifiers()) && pvDur.getReturnType() == int.class) {
                HMethod.hookMethod(pvDur, hook);
                hookedAny = true;
            }
        }
        if (hookedAny) {
            nativeDoubleTapDurationHooked = true;
        }
    }

    static boolean shouldKeepVideoPlayingInBackground(PlaybackConfig.State cfg) {
        return cfg != null && cfg.enabled && cfg.backgroundVideoPlayback;
    }

    static boolean shouldSkipPhotoViewerOnStop(
            PlaybackConfig.State cfg, boolean hasVideoPlayer, boolean hasLiveActivity) {
        return shouldKeepVideoPlayingInBackground(cfg) && hasVideoPlayer && hasLiveActivity;
    }

    private static boolean isLiveActivity(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    private static Activity resolvePhotoViewerActivity(Object photoViewer) {
        if (photoViewer != null) {
            Object parent = MappedReflect.getObject(photoViewer, "PhotoViewer", "parentActivity");
            if (parent instanceof Activity) {
                return (Activity) parent;
            }
        }
        return Utils.getCurrentActivity();
    }

    private static void hookBackgroundVideoPlayback() {
        Class<?> launchCls = ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY, Utils.classLoader, false);
        if (launchCls != null) {
            Method onPauseM = ReflectHelper.findMethodExactIfExists(launchCls, "onPause");
            if (onPauseM != null) {
                HMethod.hookMethod(onPauseM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.thisObject instanceof Activity && !isLiveActivity((Activity) param.thisObject)) {
                            return;
                        }
                        IN_LAUNCH_ON_PAUSE.get()[0]++;
                        param.setObjectExtra(EXTRA_LAUNCH_PAUSE_INC, Boolean.TRUE);
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!Boolean.TRUE.equals(param.getObjectExtra(EXTRA_LAUNCH_PAUSE_INC))) {
                            return;
                        }
                        int[] depth = IN_LAUNCH_ON_PAUSE.get();
                        if (depth[0] > 0) depth[0]--;
                    }
                });
            }
        }

        Class<?> vpCls = ClassLoad.getClass(ClassNames.VIDEO_PLAYER, Utils.classLoader, false);
        if (vpCls != null) {
            String setPlayName = Obfuscate.getMethodName("VideoPlayer", "setPlayWhenReady");
            Method setPlayM = ReflectHelper.findMethodExactIfExists(vpCls, setPlayName, boolean.class);
            if (setPlayM == null && !"setPlayWhenReady".equals(setPlayName)) {
                setPlayM = ReflectHelper.findMethodExactIfExists(vpCls, "setPlayWhenReady", boolean.class);
            }
            if (setPlayM != null) {
                HMethod.hookMethod(setPlayM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (IN_LAUNCH_ON_PAUSE.get()[0] <= 0) return;
                        if (param.args == null || param.args.length < 1 || !Boolean.FALSE.equals(param.args[0])) {
                            return;
                        }
                        if (shouldKeepVideoPlayingInBackground(PlaybackConfig.load())) {
                            param.setResult(null);
                        }
                    }
                });
            }
        }

        Class<?> pvCls = ClassLoad.getClass(ClassNames.PHOTO_VIEWER, Utils.classLoader, false);
        if (pvCls != null) {
            String onStopName = Obfuscate.getMethodName("PhotoViewer", "onStop");
            Method onStopM = ReflectHelper.findMethodExactIfExists(pvCls, onStopName);
            if (onStopM == null && !"onStop".equals(onStopName)) {
                onStopM = ReflectHelper.findMethodExactIfExists(pvCls, "onStop");
            }
            if (onStopM != null) {
                HMethod.hookMethod(onStopM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.thisObject == null) return;
                        PlaybackConfig.State cfg = PlaybackConfig.load();
                        if (!shouldKeepVideoPlayingInBackground(cfg)) return;
                        boolean hasPlayer = hasActiveVideoPlayer(param.thisObject);
                        boolean live = isLiveActivity(resolvePhotoViewerActivity(param.thisObject));
                        if (shouldSkipPhotoViewerOnStop(cfg, hasPlayer, live)) {
                            param.setResult(null);
                        }
                    }
                });
            }
        }
    }

    private static boolean hasActiveVideoPlayer(Object photoViewer) {
        try {
            return MappedReflect.getObject(photoViewer, "PhotoViewer", "videoPlayer") != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void hookDownloadController() {
        Class<?> dcCls = ClassLoad.getClass(ClassNames.DOWNLOAD_CONTROLLER, Utils.classLoader, false);
        if (dcCls == null) return;

        String canDlObj = Obfuscate.getMethodName("DownloadController", "canDownloadMediaObj");
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (canDlObj != null && msgObjCls != null) {
            Method m = ReflectHelper.findMethodExactIfExists(dcCls, canDlObj, msgObjCls);
            if (m != null && m.getReturnType() == boolean.class) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (isDataSaverHoldEnabled() && isDataSaverActiveOnMeteredNetwork()) {
                            param.setResult(Boolean.FALSE);
                        }
                    }
                });
            }
        }

        String canDlMsg = Obfuscate.getMethodName("DownloadController", "canDownloadMediaMsg");
        Class<?> tlMsgCls = ClassLoad.getClass(ClassNames.MESSAGE, Utils.classLoader, false);
        if (canDlMsg != null && tlMsgCls != null) {
            Method m = ReflectHelper.findMethodExactIfExists(dcCls, canDlMsg, tlMsgCls);
            if (m != null && m.getReturnType() == int.class) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (isDataSaverHoldEnabled() && isDataSaverActiveOnMeteredNetwork()) {
                            param.setResult(0);
                        }
                    }
                });
            }
        }
    }

    public static boolean isLyricsAvailable(Object rawMsgObj) {
        return rawMsgObj != null && extractAudioTitleAndArtist(rawMsgObj) != null;
    }

    public static void openLyricsForMessage(Object rawMsgObj) {
        if (rawMsgObj == null) return;
        String[] meta = extractAudioTitleAndArtist(rawMsgObj);
        if (meta == null) return;
        Activity act = Utils.getCurrentActivity();
        if (act == null || act.isFinishing()) return;
        long msgDateSec = extractMessageDateSeconds(rawMsgObj);
        MainThread.post(() -> openLyricsSheet(act, meta[0], meta[1], msgDateSec));
    }

    private static void openLyricsSheet(Activity activity, String title, String artist, long msgDateSec) {
        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        String baseSub = artist.isEmpty() ? title : (artist + " — " + title);
        if (msgDateSec > 0L) {
            String dateStr = new java.text.SimpleDateFormat("yyyy-MM-dd", Translator.getCurrentLocale())
                    .format(new java.util.Date(msgDateSec * 1000L));
            baseSub = baseSub + " · " + dateStr;
        }
        boolean rtl = Translator.isRtl();
        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf,
                Translator.get(Keys.PlaybackLyricsTitle),
                baseSub,
                0.85f, 640).setFixedHeight(true);
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, "lrclib.net",
                Color.rgb(255, 77, 126), UiVectorIcons.ICON_MEDIA));

        int pad = UiSheetComponents.dp(activity, 14);
        TextView bodyTv = new TextView(activity);
        bodyTv.setText(Translator.get(Keys.PlaybackLyricsLoading));
        bodyTv.setTextColor(p.textPrimary);
        bodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        bodyTv.setLineSpacing(UiSheetComponents.dp(activity, 3f), 1f);
        bodyTv.setGravity(rtl ? android.view.Gravity.RIGHT : android.view.Gravity.LEFT);
        bodyTv.setTextAlignment(android.view.View.TEXT_ALIGNMENT_GRAVITY);
        bodyTv.setTextIsSelectable(true);
        bodyTv.setPadding(pad, UiSheetComponents.dp(activity, 10), pad, UiSheetComponents.dp(activity, 14));
        card.addView(bodyTv, UiSheetComponents.matchWrap());

        TextView copyBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.PlaybackLyricsCopy), UiSheetComponents.BUTTON_SECONDARY);
        copyBtn.setVisibility(android.view.View.GONE);
        LinearLayout.LayoutParams btnLp = UiSheetComponents.matchWrap();
        btnLp.setMargins(pad, 0, pad, pad);
        card.addView(copyBtn, btnLp);

        sheet.content.addView(card, UiSheetComponents.matchWrap());
        sheet.present(p.light);

        LYRICS_EXECUTOR.execute(() -> {
            LrclibLyricsClient.LyricsResult res = LrclibLyricsClient.lookupBlocking(title, artist);
            MainThread.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (res == null || !res.hasLyrics()) {
                    bodyTv.setText(Translator.get(Keys.PlaybackLyricsNotFound));
                    return;
                }
                List<LrclibLyricsClient.LrcLine> synced = LrclibLyricsClient.parseSyncedLines(res.syncedLyrics);
                final String text;
                if (!synced.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < synced.size(); i++) {
                        LrclibLyricsClient.LrcLine line = synced.get(i);
                        long min = line.timeMs / 60_000L;
                        long sec = (line.timeMs % 60_000L) / 1_000L;
                        sb.append(String.format(java.util.Locale.US, "[%02d:%02d] %s", min, sec, line.text));
                        if (i + 1 < synced.size()) sb.append('\n');
                    }
                    text = sb.toString();
                } else {
                    text = res.getBestDisplayText();
                }
                bodyTv.setText(text);
                copyBtn.setVisibility(android.view.View.VISIBLE);
                copyBtn.setOnClickListener(v -> {
                    ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("lyrics", text));
                        Toast.makeText(activity,
                                Translator.get(Keys.Copied, Translator.get(Keys.PlaybackLyricsLabel)),
                                Toast.LENGTH_SHORT).show();
                    }
                });
            });
        });
    }

    private static String[] extractAudioTitleAndArtist(Object rawMsgObj) {
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (owner == null) return null;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return null;
        Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (doc == null) return null;
        Object attrs = MappedReflect.getObject(doc, "TLRPC$Document", "attributes");
        if (!(attrs instanceof List<?>)) return null;
        for (Object attr : (List<?>) attrs) {
            if (attr == null) continue;
            if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, "TL_documentAttributeAudio")) {
                boolean isVoice = readBoolField(attr, "voice");
                if (isVoice) return null;
                String title = readStrField(attr, "title");
                String performer = readStrField(attr, "performer");
                if (!title.isEmpty() || !performer.isEmpty()) {
                    return new String[]{title, performer};
                }
            }
        }
        return null;
    }

    private static boolean isCurrentPlayingVoiceOrRoundVideo(Object mediaController) {
        if (mediaController == null) return false;
        try {
            Object cur = MappedReflect.getObject(mediaController, "MediaController", "playingMessageObject");
            if (cur == null) {
                Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
                if (msgObjCls != null) {
                    for (Field f : mediaController.getClass().getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers()) || f.getType() != msgObjCls) continue;
                        f.setAccessible(true);
                        Object val = f.get(mediaController);
                        if (val != null && isVoiceOrRoundVideoMessage(val)) {
                            return true;
                        }
                    }
                }
            }
            return cur != null && isVoiceOrRoundVideoMessage(cur);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isVoiceOrRoundVideoMessage(Object msgObj) {
        return MessageObject.isVoiceOrRoundVideo(msgObj);
    }

    private static boolean isDeviceLocked() {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            if (ctx == null) return false;
            KeyguardManager km = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void ensureNetworkCallbackRegistered(Context ctx) {
        if (networkCallbackRegistered || ctx == null) return;
        synchronized (PlaybackHooks.class) {
            if (networkCallbackRegistered) return;
            try {
                ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm == null) return;
                cachedDataSaverMetered = cm.isActiveNetworkMetered()
                        && cm.getRestrictBackgroundStatus() == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED;
                cm.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(android.net.Network network) {
                        updateCachedDataSaverState(cm);
                    }

                    @Override
                    public void onLost(android.net.Network network) {
                        updateCachedDataSaverState(cm);
                    }

                    @Override
                    public void onCapabilitiesChanged(android.net.Network network, android.net.NetworkCapabilities caps) {
                        updateCachedDataSaverState(cm);
                    }
                });
                networkCallbackRegistered = true;
            } catch (Throwable ignored) {}
        }
    }

    private static void updateCachedDataSaverState(ConnectivityManager cm) {
        try {
            cachedDataSaverMetered = cm != null
                    && cm.isActiveNetworkMetered()
                    && cm.getRestrictBackgroundStatus() == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED;
        } catch (Throwable ignored) {}
    }

    private static boolean isDataSaverActiveOnMeteredNetwork() {
        if (networkCallbackRegistered) {
            return cachedDataSaverMetered;
        }
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            if (ctx == null) return false;
            ensureNetworkCallbackRegistered(ctx);
            if (networkCallbackRegistered) {
                return cachedDataSaverMetered;
            }
            long nowNs = System.nanoTime();
            if (lastNetworkFallbackNs != 0L && (nowNs - lastNetworkFallbackNs) < NETWORK_FALLBACK_TTL_NS) {
                return cachedDataSaverMetered;
            }
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            updateCachedDataSaverState(cm);
            lastNetworkFallbackNs = nowNs;
            return cachedDataSaverMetered;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static long readVideoPlayerCurrentPosition(Object photoViewer) {
        if (photoViewer == null) return -1L;
        try {
            String mappedPvPos = Obfuscate.getMethodName("PhotoViewer", "getCurrentVideoPosition");
            for (String candidate : new String[]{mappedPvPos, "getCurrentVideoPosition"}) {
                if (candidate == null || candidate.isEmpty()) continue;
                Method pm = ReflectHelper.findMethodExactIfExists(photoViewer.getClass(), candidate);
                if (pm != null && !Modifier.isStatic(pm.getModifiers()) && pm.getReturnType() == long.class) {
                    Object r = pm.invoke(photoViewer);
                    if (r instanceof Number) {
                        long pos = ((Number) r).longValue();
                        if (pos >= 0L) return pos;
                    }
                    break;
                }
            }
            Object vp = MappedReflect.getObject(photoViewer, "PhotoViewer", "videoPlayer");
            if (vp != null) {
                long pos = invokeGetCurrentPosition(vp);
                if (pos >= 0L) return pos;
            }
            // R8 fallback: scan PhotoViewer fields for a VideoPlayer instance exposing getCurrentPosition()J
            for (Field f : photoViewer.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                String tn = f.getType().getName();
                if (tn.startsWith("java.") || tn.startsWith("android.")) continue;
                f.setAccessible(true);
                Object cand = f.get(photoViewer);
                if (cand == null) continue;
                long pos = invokeGetCurrentPosition(cand);
                if (pos >= 0L) return pos;
            }
        } catch (Throwable ignored) {}
        return -1L;
    }

    private static long invokeGetCurrentPosition(Object player) {
        try {
            String mapped = Obfuscate.getMethodName("VideoPlayer", "getCurrentPosition");
            for (String candidate : new String[]{mapped, "getCurrentPosition"}) {
                if (candidate == null || candidate.isEmpty()) continue;
                Method m = ReflectHelper.findMethodExactIfExists(player.getClass(), candidate);
                if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == long.class) {
                    Object r = m.invoke(player);
                    if (r instanceof Number) return ((Number) r).longValue();
                }
            }
        } catch (Throwable ignored) {}
        return -1L;
    }

    private static boolean readBoolField(Object obj, String name) {
        try {
            Field f = obj.getClass().getField(name);
            return f.getBoolean(obj);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Pure-Java guard ensuring volume-key mute protection ONLY applies to media playback
     * (never during voice calls, VoIP calls, or ringtones).
     */
    static boolean shouldGuardVolumeKeyForMedia(
            boolean featureEnabled, int keyCode, int audioMode, boolean inVoiceCall) {
        if (!featureEnabled) return false;
        if (keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        if (inVoiceCall) return false;
        return audioMode == AudioManager.MODE_NORMAL;
    }

    private static boolean isInActiveVoiceCall() {
        try {
            Class<?> voipCls = ClassLoad.getClass(ClassNames.VOIP_SERVICE, Utils.classLoader, false);
            if (voipCls != null) {
                Method m = ReflectHelper.findMethodExactIfExists(voipCls, "getSharedInstance");
                if (m != null && Modifier.isStatic(m.getModifiers())) {
                    if (m.invoke(null) != null) return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void hookVolumeKeyKeepMuted() {
        Class<?> launchCls = ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY, Utils.classLoader, false);
        if (launchCls == null) return;
        Method onKeyDown = ReflectHelper.findMethodInHierarchy(launchCls, "onKeyDown", int.class, KeyEvent.class);
        if (onKeyDown == null) return;
        HMethod.hookMethod(onKeyDown, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                PlaybackConfig.State cfg = PlaybackConfig.load();
                if (!cfg.enabled || !cfg.keepVideosMutedOnVolumeKeys) return;
                if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) return;
                int keyCode = (Integer) param.args[0];
                if (!(param.thisObject instanceof Context)) return;
                try {
                    AudioManager am = (AudioManager) ((Context) param.thisObject).getSystemService(Context.AUDIO_SERVICE);
                    if (am == null) return;
                    if (!shouldGuardVolumeKeyForMedia(true, keyCode, am.getMode(), isInActiveVoiceCall())) {
                        return;
                    }
                    // Scope strictly to active media/video playback so call/ringer volume stays normal
                    if (!am.isMusicActive()) return;
                    int dir = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                            ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
                    param.setResult(Boolean.TRUE);
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void hookVoiceFullPlayer() {
        Class<?> fcvCls = ClassLoad.getClass("org.telegram.ui.Components.FragmentContextView", Utils.classLoader, false);
        if (fcvCls != null) {
            String mapped = Obfuscate.getMethodName("FragmentContextView", "isPlayingVoice");
            Method isVoice = ReflectHelper.findMethodExactIfExists(fcvCls, mapped);
            if (isVoice == null && !"isPlayingVoice".equals(mapped)) {
                isVoice = ReflectHelper.findMethodExactIfExists(fcvCls, "isPlayingVoice");
            }
            if (isVoice != null && isVoice.getReturnType() == boolean.class) {
                HMethod.hookMethod(isVoice, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        PlaybackConfig.State cfg = PlaybackConfig.load();
                        if (cfg.enabled && cfg.voiceInFullMusicPlayer) {
                            param.setResult(Boolean.FALSE);
                        }
                    }
                });
            }
        }
    }

    static boolean shouldForceHdPhoto(PlaybackConfig.State cfg, Object explicitHighQuality) {
        return cfg != null && cfg.enabled && cfg.sendHdPhotos && explicitHighQuality == null;
    }

    static boolean setSharedConfigPhotoHighQuality(Class<?> sharedConfigCls, String fieldName, boolean value) {
        if (sharedConfigCls == null || fieldName == null || fieldName.isEmpty()) return false;
        Field f = ReflectHelper.findFieldIfExists(sharedConfigCls, fieldName);
        if (f == null || f.getType() != boolean.class || !Modifier.isStatic(f.getModifiers())) {
            return false;
        }
        try {
            f.setAccessible(true);
            if (f.getBoolean(null) != value) {
                f.setBoolean(null, value);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void applySharedConfigPhotoHighQuality(boolean value) {
        Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
        if (scCls == null) return;
        String mapped = Obfuscate.getFieldName("SharedConfig", "photoHighQualityDefault");
        if (!setSharedConfigPhotoHighQuality(scCls, mapped, value) && !"photoHighQualityDefault".equals(mapped)) {
            setSharedConfigPhotoHighQuality(scCls, "photoHighQualityDefault", value);
        }
    }

    private static void hookMediaEditStateHighQuality() {
        Class<?> editStateCls = ClassLoad.getClass(ClassNames.MEDIA_EDIT_STATE, Utils.classLoader, false);
        if (editStateCls == null) return;
        String mappedMethod = Obfuscate.getMethodName("MediaController$MediaEditState", "isHighQuality");
        Method isHqMethod = ReflectHelper.findMethodExactIfExists(editStateCls, mappedMethod);
        if (isHqMethod == null && !"isHighQuality".equals(mappedMethod)) {
            isHqMethod = ReflectHelper.findMethodExactIfExists(editStateCls, "isHighQuality");
        }
        if (isHqMethod == null || isHqMethod.getReturnType() != boolean.class) return;

        String mappedField = Obfuscate.getFieldName("MediaController$MediaEditState", "highQuality");
        Field tmpHqField = ReflectHelper.findFieldIfExists(editStateCls, mappedField);
        if (tmpHqField == null && !"highQuality".equals(mappedField)) {
            tmpHqField = ReflectHelper.findFieldIfExists(editStateCls, "highQuality");
        }
        if (tmpHqField != null && tmpHqField.getType() == Boolean.class) {
            tmpHqField.setAccessible(true);
        } else {
            tmpHqField = null;
        }
        final Field hqField = tmpHqField;

        HMethod.hookMethod(isHqMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.thisObject == null || hqField == null) return;
                PlaybackConfig.State cfg = PlaybackConfig.load();
                if (!cfg.enabled || !cfg.sendHdPhotos) return;
                try {
                    Object explicit = hqField.get(param.thisObject);
                    if (shouldForceHdPhoto(cfg, explicit)) {
                        applySharedConfigPhotoHighQuality(true);
                        param.setResult(Boolean.TRUE);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    public static void syncBestQualityPref() {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            if (ctx == null) return;
            SharedPreferences sp = ctx.getSharedPreferences("mainconfig", Context.MODE_PRIVATE);
            PlaybackConfig.State cfg = PlaybackConfig.load();
            if (cfg.enabled && cfg.sendBestQualityMedia) {
                if (!sp.contains(PREF_ORIG_COMPRESS_VIDEO2)) {
                    int orig = sp.getInt("compress_video2", 1);
                    sp.edit()
                            .putInt(PREF_ORIG_COMPRESS_VIDEO2, orig)
                            .putInt("compress_video2", 0)
                            .apply();
                } else if (sp.getInt("compress_video2", 0) != 0) {
                    sp.edit().putInt("compress_video2", 0).apply();
                }
            } else if (sp.contains(PREF_ORIG_COMPRESS_VIDEO2)) {
                int orig = sp.getInt(PREF_ORIG_COMPRESS_VIDEO2, 1);
                sp.edit()
                        .putInt("compress_video2", orig)
                        .remove(PREF_ORIG_COMPRESS_VIDEO2)
                        .apply();
            }

            if (cfg.enabled && cfg.sendHdPhotos) {
                if (!sp.contains(PREF_ORIG_PHOTO_HD_DEFAULT)) {
                    boolean orig = sp.getBoolean("photoHighQualityDefault", false);
                    sp.edit()
                            .putBoolean(PREF_ORIG_PHOTO_HD_DEFAULT, orig)
                            .putBoolean("photoHighQualityDefault", true)
                            .apply();
                } else if (!sp.getBoolean("photoHighQualityDefault", false)) {
                    sp.edit().putBoolean("photoHighQualityDefault", true).apply();
                }
                applySharedConfigPhotoHighQuality(true);
            } else if (sp.contains(PREF_ORIG_PHOTO_HD_DEFAULT)) {
                boolean orig = sp.getBoolean(PREF_ORIG_PHOTO_HD_DEFAULT, false);
                sp.edit()
                        .putBoolean("photoHighQualityDefault", orig)
                        .remove(PREF_ORIG_PHOTO_HD_DEFAULT)
                        .apply();
                applySharedConfigPhotoHighQuality(orig);
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Wires {@link PlaybackConfig.State#sequentialDownloadQueue}:
     * limits {@code FileLoaderPriorityQueue#checkLoadingOperationInternal()} (or its R8-inlined
     * {@code checkOperationsRunnable.run()}) to start only the head (oldest/highest-priority)
     * download at a time while preserving the full queued list for UI &amp; cancel.
     */
    private static void hookSequentialDownloadQueue() {
        final SequentialQueueBinding binding = resolveSequentialQueueBinding();
        if (binding == null) return;

        HMethod.hookMethod(binding.hookMethod, new BaseMethodHook() {
            @Override
            @SuppressWarnings("unchecked")
            protected void beforeMethod(MethodHookParam param) {
                if (!isSequentialDownloadsEnabled()) return;
                Object queue = binding.extractActiveQueue(param.thisObject);
                if (queue == null) return;
                Set<Object> active = ACTIVE_SEQUENTIAL_QUEUES.get();
                if (active.contains(queue)) return;
                active.add(queue);
                try {
                    Object raw = binding.allOpsField.get(queue);
                    if (raw instanceof List<?>) {
                        List<Object> deferred = trimQueueToSingleHead((List<Object>) raw);
                        if (deferred != null) {
                            pauseDisplacedOperations(deferred);
                        }
                        param.setObjectExtra(EXTRA_SEQUENTIAL_FRAME, new SequentialFrame(queue, deferred));
                    } else {
                        active.remove(queue);
                    }
                } catch (Throwable ignored) {
                    active.remove(queue);
                }
            }

            @Override
            @SuppressWarnings("unchecked")
            protected void afterMethod(MethodHookParam param) {
                Object extra = param.getObjectExtra(EXTRA_SEQUENTIAL_FRAME);
                if (!(extra instanceof SequentialFrame)) {
                    return;
                }
                SequentialFrame frame = (SequentialFrame) extra;
                Object queue = frame.queue;
                boolean needRecheck = false;
                try {
                    List<Object> deferred = frame.deferred;
                    if (deferred != null && !deferred.isEmpty() && queue != null) {
                        Object raw = binding.allOpsField.get(queue);
                        if (raw instanceof List<?>) {
                            List<Object> allOps = (List<Object>) raw;
                            needRecheck = allOps.isEmpty();
                            restoreQueueTail(allOps, deferred);
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (queue != null) {
                        ACTIVE_SEQUENTIAL_QUEUES.get().remove(queue);
                    }
                }
                if (needRecheck && param.thisObject != null) {
                    try {
                        binding.hookMethod.invoke(param.thisObject);
                    } catch (Throwable ignored) {}
                }
            }
        });
    }

    static List<Object> trimQueueToSingleHead(List<Object> allOps) {
        if (allOps == null || allOps.size() <= 1) return null;
        List<Object> deferred = new ArrayList<>(allOps.subList(1, allOps.size()));
        allOps.subList(1, allOps.size()).clear();
        return deferred;
    }

    static void pauseDisplacedOperations(List<Object> deferred) {
        if (deferred == null || deferred.isEmpty()) return;
        String mappedPause = null;
        try {
            mappedPause = Obfuscate.getMethodName("FileLoadOperation", "pause");
        } catch (Throwable ignored) {}
        for (Object op : deferred) {
            if (op == null) continue;
            Method pauseMethod = findZeroArgPauseMethod(op.getClass(), mappedPause);
            if (pauseMethod != null) {
                try {
                    pauseMethod.setAccessible(true);
                    pauseMethod.invoke(op);
                } catch (Throwable ignored) {}
            }
        }
    }

    private static Method findZeroArgPauseMethod(Class<?> cls, String mappedPause) {
        if (cls == null) return null;
        Method cached = PAUSE_METHOD_CACHE.get(cls);
        if (cached != null) {
            return cached == MISSING_PAUSE_METHOD ? null : cached;
        }
        Method resolved = null;
        if (mappedPause != null && !mappedPause.isEmpty()) {
            Method m = ReflectHelper.findMethodExactIfExists(cls, mappedPause);
            if (m != null && !Modifier.isStatic(m.getModifiers())) resolved = m;
        }
        if (resolved == null && !"pause".equals(mappedPause)) {
            Method raw = ReflectHelper.findMethodExactIfExists(cls, "pause");
            if (raw != null && !Modifier.isStatic(raw.getModifiers())) resolved = raw;
        }
        if (resolved != null) {
            resolved.setAccessible(true);
            PAUSE_METHOD_CACHE.put(cls, resolved);
            return resolved;
        }
        if (MISSING_PAUSE_METHOD != null) {
            PAUSE_METHOD_CACHE.put(cls, MISSING_PAUSE_METHOD);
        }
        return null;
    }

    static void restoreQueueTail(List<Object> allOps, List<Object> deferred) {
        if (allOps == null || deferred == null || deferred.isEmpty()) return;
        for (Object op : deferred) {
            if (op == null) continue;
            boolean alreadyPresent = false;
            for (int i = 0, n = allOps.size(); i < n; i++) {
                if (allOps.get(i) == op) {
                    alreadyPresent = true;
                    break;
                }
            }
            if (!alreadyPresent) {
                allOps.add(op);
            }
        }
    }

    private static SequentialQueueBinding resolveSequentialQueueBinding() {
        Class<?> queueCls = resolvePriorityQueueClass();
        if (queueCls == null) return null;

        Field allOpsField = findQueueOperationsListField(queueCls);
        if (allOpsField == null) return null;
        allOpsField.setAccessible(true);

        Method checkInternal = findCheckLoadingInternalMethod(queueCls);
        if (checkInternal != null) {
            checkInternal.setAccessible(true);
            return new SequentialQueueBinding(queueCls, checkInternal, allOpsField, null, null);
        }

        Class<?> runnableCls = ClassLoad.getClass(
                ClassNames.FILE_LOADER_PRIORITY_QUEUE_RUNNABLE, Utils.classLoader, false);
        if (runnableCls == null) return null;
        Method runMethod = ReflectHelper.findMethodExactIfExists(runnableCls, "run");
        if (runMethod == null || Modifier.isStatic(runMethod.getModifiers())
                || runMethod.getReturnType() != void.class) {
            return null;
        }
        Field runnableQueueField = findRunnableQueueField(runnableCls, queueCls);
        if (runnableQueueField == null) return null;
        runnableQueueField.setAccessible(true);

        Field checkOpsRunnableField = findCheckOpsRunnableField(queueCls, runnableCls);
        if (checkOpsRunnableField != null) {
            checkOpsRunnableField.setAccessible(true);
        }
        runMethod.setAccessible(true);
        return new SequentialQueueBinding(
                queueCls, runMethod, allOpsField, runnableQueueField, checkOpsRunnableField);
    }

    private static Class<?> resolvePriorityQueueClass() {
        Class<?> mapped = ClassLoad.getClass(ClassNames.FILE_LOADER_PRIORITY_QUEUE, Utils.classLoader, false);
        if (mapped != null) return mapped;
        // Fallback when AutoMap didn't map the queue class: FileLoader holds FileLoaderPriorityQueue[] arrays
        Class<?> flCls = ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
        if (flCls == null) return null;
        for (Field f : flCls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || !f.getType().isArray()) continue;
            Class<?> comp = f.getType().getComponentType();
            if (comp == null || comp.isPrimitive()) continue;
            if (findQueueOperationsListField(comp) != null && findCheckLoadingInternalMethod(comp) != null) {
                return comp;
            }
        }
        return null;
    }

    private static Field findQueueOperationsListField(Class<?> queueCls) {
        String mapped = Obfuscate.getFieldName("FileLoaderPriorityQueue", "allOperations");
        if (mapped != null && !mapped.isEmpty()) {
            Field f = ReflectHelper.findFieldIfExists(queueCls, mapped);
            if (f != null && !Modifier.isStatic(f.getModifiers())
                    && (List.class.isAssignableFrom(f.getType()) || f.getType() == Object.class)) {
                return f;
            }
        }
        Field direct = ReflectHelper.findFieldIfExists(queueCls, "allOperations");
        if (direct != null && !Modifier.isStatic(direct.getModifiers())
                && (List.class.isAssignableFrom(direct.getType()) || direct.getType() == Object.class)) {
            return direct;
        }
        for (Field f : queueCls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && ArrayList.class.isAssignableFrom(f.getType())) {
                return f;
            }
        }
        return null;
    }

    private static Method findCheckLoadingInternalMethod(Class<?> queueCls) {
        String mapped = Obfuscate.getMethodName("FileLoaderPriorityQueue", "checkLoadingOperationInternal");
        if (mapped != null && !mapped.isEmpty()) {
            Method m = ReflectHelper.findMethodExactIfExists(queueCls, mapped);
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                return m;
            }
        }
        Method direct = ReflectHelper.findMethodExactIfExists(queueCls, "checkLoadingOperationInternal");
        if (direct != null && !Modifier.isStatic(direct.getModifiers()) && direct.getReturnType() == void.class) {
            return direct;
        }
        // In un-inlined FileLoaderPriorityQueue, checkLoadingOperationInternal() is the unique private ()V method
        for (Method m : queueCls.getDeclaredMethods()) {
            if (Modifier.isPrivate(m.getModifiers()) && !Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 0 && m.getReturnType() == void.class) {
                return m;
            }
        }
        return null;
    }

    private static Field findRunnableQueueField(Class<?> runnableCls, Class<?> queueCls) {
        String mapped = Obfuscate.getFieldName("FileLoaderPriorityQueue$CheckOperationsRunnable", "queue");
        if (mapped != null && !mapped.isEmpty()) {
            Field f = ReflectHelper.findFieldIfExists(runnableCls, mapped);
            if (f != null && !Modifier.isStatic(f.getModifiers())
                    && (f.getType().isAssignableFrom(queueCls) || f.getType() == Object.class)) {
                return f;
            }
        }
        for (Field f : runnableCls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == queueCls) {
                return f;
            }
        }
        return null;
    }

    private static Field findCheckOpsRunnableField(Class<?> queueCls, Class<?> runnableCls) {
        String mapped = Obfuscate.getFieldName("FileLoaderPriorityQueue", "checkOperationsRunnable");
        if (mapped != null && !mapped.isEmpty()) {
            Field f = ReflectHelper.findFieldIfExists(queueCls, mapped);
            if (f != null && !Modifier.isStatic(f.getModifiers())
                    && (f.getType().isAssignableFrom(runnableCls) || f.getType() == Object.class)) {
                return f;
            }
        }
        Field direct = ReflectHelper.findFieldIfExists(queueCls, "checkOperationsRunnable");
        if (direct != null && !Modifier.isStatic(direct.getModifiers())
                && (direct.getType().isAssignableFrom(runnableCls) || direct.getType() == Object.class)) {
            return direct;
        }
        return null;
    }

    private static long extractMessageDateSeconds(Object rawMsgObj) {
        try {
            Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
            if (owner != null) {
                return MappedReflect.getInt(owner, "TLRPC$Message", "date", 0);
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static String readStrField(Object obj, String name) {
        try {
            Field f = obj.getClass().getField(name);
            Object v = f.get(obj);
            return v instanceof String ? ((String) v).trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }
}
