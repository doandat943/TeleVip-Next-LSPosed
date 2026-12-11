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
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.CreditsSheet;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runtime hooks for Media Playback &amp; Data Saver enhancements and On-Demand Song Lyrics.
 */
public final class PlaybackHooks {

    public static final int OPTION_VIEW_LYRICS = 8353922;

    private static final String PREF_ORIG_COMPRESS_VIDEO2 = "televipnext_orig_compress_video2";

    private static volatile boolean initialized = false;
    private static volatile WeakReference<Object> lastAudioMsgObjRef;
    private static final ThreadLocal<List<Object>> SEQUENTIAL_DEFERRED_TAIL = new ThreadLocal<>();

    private static final ExecutorService LYRICS_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TeleVipNext-Lyrics");
        t.setDaemon(true);
        return t;
    });

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    private PlaybackHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookMediaController();
            hookPhotoViewer();
            hookDownloadController();
            hookLyricsMessageMenu();
            hookVolumeKeyKeepMuted();
            hookVoiceFullPlayer();
            hookBestQualityMediaDefault();
            hookSequentialDownloadQueue();
            syncBestQualityPref();
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    private static void hookMediaController() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MEDIA_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null) return;

        // 1. Play voice messages one at a time (stop auto-advancing)
        for (String key : new String[]{"playNextMessage", "playNextMessageWithoutOrder"}) {
            String mName = Obfuscate.getMethodName("MediaController", key);
            if (mName == null || mName.isEmpty()) continue;
            XposedCompat.hookAllMethods(mcCls, mName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    PlaybackConfig.State cfg = PlaybackConfig.load();
                    if (!cfg.enabled || !cfg.voicePlayOneAtATime) return;
                    if (isCurrentPlayingVoiceOrRoundVideo(param.thisObject)) {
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

        // 1. Start videos muted
        String openName = Obfuscate.getMethodName("PhotoViewer", "openPhoto");
        if (openName != null && !openName.isEmpty()) {
            XposedCompat.hookAllMethods(pvCls, openName, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    PlaybackConfig.State cfg = PlaybackConfig.load();
                    if (!cfg.enabled || !cfg.startVideosMuted || param.thisObject == null) return;
                    try {
                        String muteField = Obfuscate.getFieldName("PhotoViewer", "muteVideo");
                        Field f = ReflectHelper.findFieldIfExists(pvCls, muteField);
                        if (f == null) f = ReflectHelper.findFieldIfExists(pvCls, "muteVideo");
                        if (f != null && f.getType() == boolean.class) {
                            f.setAccessible(true);
                            f.setBoolean(param.thisObject, true);
                        }
                        String updMute = Obfuscate.getMethodName("PhotoViewer", "updateMuteButton");
                        Method um = ReflectHelper.findMethodExactIfExists(pvCls, updMute);
                        if (um == null) um = ReflectHelper.findMethodExactIfExists(pvCls, "updateMuteButton");
                        if (um != null) {
                            um.setAccessible(true);
                            um.invoke(param.thisObject);
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }

        // 2. Custom Video Double-Tap Skip Duration
        String seekName = Obfuscate.getMethodName("PhotoViewer", "seekVideoOrWebTo");
        Method seekM = ReflectHelper.findMethodExactIfExists(pvCls, seekName, long.class);
        if (seekM == null && !"seekVideoOrWebTo".equals(seekName)) {
            seekM = ReflectHelper.findMethodExactIfExists(pvCls, "seekVideoOrWebTo", long.class);
        }
        if (seekM != null) {
            HMethod.hookMethod(seekM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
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
                        PlaybackConfig.State cfg = PlaybackConfig.load();
                        if (cfg.enabled && cfg.holdAutoDownloadOnDataSaver && isDataSaverActiveOnMeteredNetwork()) {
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
                        PlaybackConfig.State cfg = PlaybackConfig.load();
                        if (cfg.enabled && cfg.holdAutoDownloadOnDataSaver && isDataSaverActiveOnMeteredNetwork()) {
                            param.setResult(0);
                        }
                    }
                });
            }
        }
    }

    private static void hookLyricsMessageMenu() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        String fillMenu = Obfuscate.getMethodName("ChatActivity", "fillMessageMenu");
        XposedCompat.hookAllMethods(chatCls, fillMenu, new BaseMethodHook() {
            @Override
            @SuppressWarnings("unchecked")
            protected void afterMethod(MethodHookParam param) {
                PlaybackConfig.State cfg = PlaybackConfig.load();
                if (!cfg.enabled || !cfg.enableLyricsLookup) return;
                try {
                    Object rawMsgObj = extractSelectedMsgObj(param);
                    if (rawMsgObj == null) return;
                    String[] trackMeta = extractAudioTitleAndArtist(rawMsgObj);
                    if (trackMeta == null) return;

                    List<ArrayList<?>> allLists = new ArrayList<>();
                    if (param.args != null) {
                        for (Object arg : param.args) {
                            if (arg instanceof ArrayList) allLists.add((ArrayList<?>) arg);
                        }
                    }
                    ArrayList<CharSequence> items = null;
                    ArrayList<Integer> icons = null;
                    ArrayList<Integer> options = null;
                    List<ArrayList<Integer>> intLists = new ArrayList<>();
                    for (ArrayList<?> list : allLists) {
                        Object first = list.isEmpty() ? null : list.get(0);
                        if (first instanceof CharSequence && items == null) {
                            items = (ArrayList<CharSequence>) list;
                        } else if (first instanceof Integer) {
                            intLists.add((ArrayList<Integer>) list);
                        }
                    }
                    if (items == null) return;
                    for (ArrayList<Integer> il : intLists) {
                        boolean looksRes = false;
                        for (Integer v : il) {
                            if (v != null && v > 0x01000000) { looksRes = true; break; }
                        }
                        if (looksRes) icons = il;
                        else if (options == null) options = il;
                    }
                    if (options == null || options.contains(OPTION_VIEW_LYRICS)) return;
                    lastAudioMsgObjRef = new WeakReference<>(rawMsgObj);
                    items.add(Translator.get(Keys.PlaybackViewLyrics));
                    options.add(OPTION_VIEW_LYRICS);
                    if (icons != null) {
                        icons.add(SettingsIconResolver.resolveDrawableId("msg_media", "msg_info"));
                    }
                } catch (Throwable ignored) {}
            }
        });

        String procOpt = Obfuscate.getMethodName("ChatActivity", "processSelectedOption");
        XposedCompat.hookAllMethods(chatCls, procOpt, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) return;
                if ((Integer) param.args[0] != OPTION_VIEW_LYRICS) return;
                param.setResult(null);
                Object msgObj = lastAudioMsgObjRef != null ? lastAudioMsgObjRef.get() : null;
                if (msgObj == null) return;
                String[] meta = extractAudioTitleAndArtist(msgObj);
                if (meta == null) return;
                Activity act = Utils.getCurrentActivity();
                if (act == null || act.isFinishing()) return;
                long msgDateSec = extractMessageDateSeconds(msgObj);
                MainHandlerHolder.INSTANCE.post(() -> openLyricsSheet(act, meta[0], meta[1], msgDateSec));
            }
        });
    }

    private static void openLyricsSheet(Activity activity, String title, String artist, long msgDateSec) {
        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        String baseSub = artist.isEmpty() ? title : (artist + " — " + title);
        if (msgDateSec > 0L) {
            String dateStr = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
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
        card.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, "lrclib.net",
                Color.rgb(255, 77, 126), UiDesign.ICON_MEDIA));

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
            MainHandlerHolder.INSTANCE.post(() -> {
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
                        Toast.makeText(activity, Translator.get(Keys.Copied, "Lyrics"), Toast.LENGTH_SHORT).show();
                    }
                });
            });
        });
    }

    private static Object extractSelectedMsgObj(BaseMethodHook.MethodHookParam param) {
        if (param.args != null) {
            Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
            for (Object a : param.args) {
                if (msgObjCls != null && msgObjCls.isInstance(a)) return a;
            }
        }
        return MappedReflect.getObject(param.thisObject, "ChatActivity", "selectedObject");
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
        if (msgObj == null) return false;
        Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
        if (owner == null) return false;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return false;
        Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (doc == null) return false;
        Object attrs = MappedReflect.getObject(doc, "TLRPC$Document", "attributes");
        if (!(attrs instanceof List<?>)) return false;
        for (Object attr : (List<?>) attrs) {
            if (attr == null) continue;
            if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, "TL_documentAttributeAudio")
                    && readBoolField(attr, "voice")) {
                return true;
            }
            if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, "TL_documentAttributeVideo")
                    && readBoolField(attr, "round_message")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDeviceLocked() {
        try {
            Context ctx = ApplicationLoaderHook.getApplicationContext();
            if (ctx == null) return false;
            KeyguardManager km = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isDataSaverActiveOnMeteredNetwork() {
        try {
            Context ctx = ApplicationLoaderHook.getApplicationContext();
            if (ctx == null) return false;
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            return cm.isActiveNetworkMetered()
                    && cm.getRestrictBackgroundStatus() == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static long readVideoPlayerCurrentPosition(Object photoViewer) {
        if (photoViewer == null) return -1L;
        try {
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
            Method m = ReflectHelper.findMethodExactIfExists(player.getClass(), "getCurrentPosition");
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == long.class) {
                Object r = m.invoke(player);
                if (r instanceof Number) return ((Number) r).longValue();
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

    /**
     * Reconciles Telegram's {@code mainconfig.compress_video2} preference with
     * {@link PlaybackConfig.State#sendBestQualityMedia}, restoring the user's saved original
     * value cleanly when toggled OFF.
     */
    public static void syncBestQualityPref() {
        try {
            Context ctx = ApplicationLoaderHook.getApplicationContext();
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
        } catch (Throwable ignored) {}
    }

    private static void hookBestQualityMediaDefault() {
        Class<?> pvCls = ClassLoad.getClass(ClassNames.PHOTO_VIEWER, Utils.classLoader, false);
        if (pvCls == null) return;
        String openName = Obfuscate.getMethodName("PhotoViewer", "openPhoto");
        if (openName != null && !openName.isEmpty()) {
            XposedCompat.hookAllMethods(pvCls, openName, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    PlaybackConfig.State cfg = PlaybackConfig.load();
                    if (!cfg.enabled || !cfg.sendBestQualityMedia || param.thisObject == null) return;
                    try {
                        String mappedHq = Obfuscate.getFieldName("PhotoViewer", "sendPhotoHighQuality");
                        Field hq = ReflectHelper.findFieldIfExists(pvCls, mappedHq);
                        if (hq == null) hq = ReflectHelper.findFieldIfExists(pvCls, "sendPhotoHighQuality");
                        if (hq != null && hq.getType() == boolean.class) {
                            hq.setAccessible(true);
                            hq.setBoolean(param.thisObject, true);
                        }
                        syncBestQualityPref();
                    } catch (Throwable ignored) {}
                }
            });
        }
    }

    /**
     * Wires {@link PlaybackConfig.State#sequentialDownloadQueue}:
     * limits {@code FileLoaderPriorityQueue#checkLoadingOperationInternal()} to start only the head
     * (oldest/highest-priority) download at a time while preserving the full queued list for UI &amp; cancel.
     */
    private static void hookSequentialDownloadQueue() {
        Class<?> queueCls = resolvePriorityQueueClass();
        if (queueCls == null) return;

        Field allOpsField = findQueueOperationsListField(queueCls);
        Method checkInternal = findCheckLoadingInternalMethod(queueCls);
        if (allOpsField == null || checkInternal == null) return;
        allOpsField.setAccessible(true);

        HMethod.hookMethod(checkInternal, new BaseMethodHook() {
            @Override
            @SuppressWarnings("unchecked")
            protected void beforeMethod(MethodHookParam param) {
                PlaybackConfig.State cfg = PlaybackConfig.load();
                if (!cfg.enabled || !cfg.sequentialDownloadQueue || param.thisObject == null) return;
                try {
                    Object raw = allOpsField.get(param.thisObject);
                    if (raw instanceof List<?>) {
                        List<Object> deferred = trimQueueToSingleHead((List<Object>) raw);
                        if (deferred != null) {
                            SEQUENTIAL_DEFERRED_TAIL.set(deferred);
                        }
                    }
                } catch (Throwable ignored) {}
            }

            @Override
            @SuppressWarnings("unchecked")
            protected void afterMethod(MethodHookParam param) {
                List<Object> deferred = SEQUENTIAL_DEFERRED_TAIL.get();
                if (deferred == null) return;
                SEQUENTIAL_DEFERRED_TAIL.remove();
                try {
                    Object raw = allOpsField.get(param.thisObject);
                    if (raw instanceof List<?>) {
                        restoreQueueTail((List<Object>) raw, deferred);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    static List<Object> trimQueueToSingleHead(List<Object> allOps) {
        if (allOps == null || allOps.size() <= 1) return null;
        List<Object> deferred = new ArrayList<>(allOps.subList(1, allOps.size()));
        allOps.subList(1, allOps.size()).clear();
        return deferred;
    }

    static void restoreQueueTail(List<Object> allOps, List<Object> deferred) {
        if (allOps == null || deferred == null || deferred.isEmpty()) return;
        allOps.addAll(deferred);
    }

    private static Class<?> resolvePriorityQueueClass() {
        Class<?> direct = ClassLoad.getClass("org.telegram.messenger.FileLoaderPriorityQueue", Utils.classLoader, false);
        if (direct != null) return direct;
        // R8 fallback: FileLoader holds FileLoaderPriorityQueue[] arrays (largeFilesQueue / smallFilesQueue)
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
        Field direct = ReflectHelper.findFieldIfExists(queueCls, "allOperations");
        if (direct != null && List.class.isAssignableFrom(direct.getType())) return direct;
        for (Field f : queueCls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && ArrayList.class.isAssignableFrom(f.getType())) {
                return f;
            }
        }
        return null;
    }

    private static Method findCheckLoadingInternalMethod(Class<?> queueCls) {
        Method direct = ReflectHelper.findMethodExactIfExists(queueCls, "checkLoadingOperationInternal");
        if (direct != null && !Modifier.isStatic(direct.getModifiers())) return direct;
        // In FileLoaderPriorityQueue, checkLoadingOperationInternal() is the unique private ()V method
        for (Method m : queueCls.getDeclaredMethods()) {
            if (Modifier.isPrivate(m.getModifiers()) && !Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 0 && m.getReturnType() == void.class) {
                return m;
            }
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
