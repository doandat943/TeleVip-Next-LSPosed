package com.magiii.televipnext.features.connections.callrecord;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.os.Build;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Installs VoIP call-recording hooks across both Telegram WebRTC generations (all 23 clients):
 * <ul>
 *     <li>Forces Java ADM ({@code CallAudioDevice.getMode -> 1} on 13.4+,
 *         {@code WebRtcAudioManager} OpenSL ES blacklist on &lt;=13.3.2) when enabled.</li>
 *     <li>Tracks VoIP-specific {@link AudioRecord} &amp; {@link AudioTrack} instances and captures
 *         PCM16LE frames cleanly via {@code AudioRecord#read} and {@code AudioTrack#write}.</li>
 *     <li>Connects {@code VoIPService} lifecycle, UI state listeners, and ongoing notification actions.</li>
 * </ul>
 */
public final class CallRecordingHooks {

    private static final String ACTION_TOGGLE_RECORD = "com.magiii.televipnext.ACTION_TOGGLE_CALL_RECORD";
    private static final String EXTRA_PRE_POS = "tv_cr_pre_pos";

    private static volatile boolean initialized = false;
    private static final ThreadLocal<Boolean> IN_VOIP_SHOW_NOTIFY = new ThreadLocal<>();
    private static final Map<Object, Boolean> PATCHED_NOTIFY_BUILDERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile WeakReference<Object> lastNotifyService = new WeakReference<>(null);
    private static volatile Method lastShowNotifyMethod = null;
    private static volatile Object[] lastShowNotifyArgs = null;

    private CallRecordingHooks() {}

    public static void init() {
        if (initialized) return;
        synchronized (CallRecordingHooks.class) {
            if (initialized) return;
            initialized = true;
        }
        try {
            hookJavaAudioDeviceSelection();
            hookWebRtcEngines();
            hookAndroidSdkAudioStreams();
            hookVoipServiceAndNotification();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Class<?> loadOptionalClass(String name) {
        return ClassLoad.getClass(name, Utils.classLoader, false);
    }

    private static Field findFieldByType(Class<?> cls, Class<?> fieldType) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && fieldType.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return null;
    }

    private static void hookJavaAudioDeviceSelection() {
        // Generation A (>= 13.3.10 / 13.4.x): CallAudioDevice.getMode(int account) -> MODE_JAVA (1)
        Class<?> cadCls = loadOptionalClass("org.telegram.messenger.voip.CallAudioDevice");
        if (cadCls != null) {
            Method getMode = ReflectHelper.findMethodExactIfExists(cadCls, "getMode", int.class);
            if (getMode != null) {
                HMethod.hookMethod(getMode, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (CallRecordConfig.isEnabled()) {
                            param.setResult(1); // MODE_JAVA
                        }
                    }
                });
            }
        }

        // Generation B (<= 13.3.2): org.webrtc.voiceengine.WebRtcAudioManager OpenSL ES blacklist
        Class<?> wamCls = loadOptionalClass("org.webrtc.voiceengine.WebRtcAudioManager");
        if (wamCls != null) {
            Method isBlacklisted = ReflectHelper.findMethodExactIfExists(wamCls, "isDeviceBlacklistedForOpenSLESUsage");
            if (isBlacklisted != null) {
                HMethod.hookMethod(isBlacklisted, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (CallRecordConfig.isEnabled()) {
                            param.setResult(Boolean.TRUE);
                        }
                    }
                });
            }
            Method setBlacklisted = ReflectHelper.findMethodExactIfExists(wamCls, "setBlacklistDeviceForOpenSLESUsage", boolean.class);
            if (setBlacklisted != null) {
                HMethod.hookMethod(setBlacklisted, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (CallRecordConfig.isEnabled() && param.args != null && param.args.length > 0) {
                            param.args[0] = Boolean.TRUE;
                        }
                    }
                });
            }
        }
    }

    private static void hookWebRtcEngines() {
        hookWebRtcRecordClass("org.webrtc.audio.WebRtcAudioRecord");
        hookWebRtcRecordClass("org.webrtc.voiceengine.WebRtcAudioRecord");
        hookWebRtcTrackClass("org.webrtc.audio.WebRtcAudioTrack");
        hookWebRtcTrackClass("org.webrtc.voiceengine.WebRtcAudioTrack");
    }

    private static void hookWebRtcRecordClass(String clsName) {
        Class<?> cls = loadOptionalClass(clsName);
        if (cls == null) return;
        Field f = ReflectHelper.findFieldIfExists(cls, "audioRecord");
        final Field arField = f != null ? f : findFieldByType(cls, AudioRecord.class);
        if (arField == null) return;
        arField.setAccessible(true);

        for (Method m : ReflectHelper.getDeclaredMethodsSafe(cls)) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            String name = m.getName();
            Class<?>[] params = m.getParameterTypes();
            if ("initRecording".equals(name)
                    && params.length >= 2 && params[0] == int.class && params[1] == int.class) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (param.thisObject == null || param.args == null || param.args.length < 2) return;
                        try {
                            Object ar = arField.get(param.thisObject);
                            if (ar instanceof AudioRecord) {
                                int sr = (Integer) param.args[0];
                                int ch = (Integer) param.args[1];
                                CallRecorderEngine.setActiveAudioRecord((AudioRecord) ar, sr, ch);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            } else if ("stopRecording".equals(name) && params.length == 0) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.thisObject == null) return;
                        try {
                            CallRecorderEngine.clearActiveAudioRecord(arField.get(param.thisObject));
                        } catch (Throwable ignored) {}
                    }
                });
            }
        }
    }

    private static void hookWebRtcTrackClass(String clsName) {
        Class<?> cls = loadOptionalClass(clsName);
        if (cls == null) return;
        Field f = ReflectHelper.findFieldIfExists(cls, "audioTrack");
        final Field atField = f != null ? f : findFieldByType(cls, AudioTrack.class);
        if (atField == null) return;
        atField.setAccessible(true);

        for (Method m : ReflectHelper.getDeclaredMethodsSafe(cls)) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            String name = m.getName();
            Class<?>[] params = m.getParameterTypes();
            if ("initPlayout".equals(name)
                    && params.length >= 2 && params[0] == int.class && params[1] == int.class) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (param.thisObject == null || param.args == null || param.args.length < 2) return;
                        try {
                            Object at = atField.get(param.thisObject);
                            if (at instanceof AudioTrack) {
                                int sr = (Integer) param.args[0];
                                int ch = (Integer) param.args[1];
                                CallRecorderEngine.setActiveAudioTrack((AudioTrack) at, sr, ch);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            } else if ("stopPlayout".equals(name) && params.length == 0) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.thisObject == null) return;
                        try {
                            CallRecorderEngine.clearActiveAudioTrack(atField.get(param.thisObject));
                        } catch (Throwable ignored) {}
                    }
                });
            }
        }
    }

    private static void hookAndroidSdkAudioStreams() {
        BaseMethodHook arReadHook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!CallRecorderEngine.isCapturing() || param.thisObject == null
                        || param.thisObject != CallRecorderEngine.getActiveAudioRecord()) {
                    return;
                }
                if (param.args != null && param.args.length > 0 && param.args[0] instanceof ByteBuffer) {
                    param.setObjectExtra(EXTRA_PRE_POS, ((ByteBuffer) param.args[0]).position());
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!CallRecorderEngine.isCapturing() || param.thisObject == null
                        || param.thisObject != CallRecorderEngine.getActiveAudioRecord()) {
                    return;
                }
                Object res = param.getResult();
                int bytesRead = res instanceof Integer ? (Integer) res : 0;
                if (bytesRead <= 0 || param.args == null || !(param.args[0] instanceof ByteBuffer)) return;

                ByteBuffer buf = (ByteBuffer) param.args[0];
                Object preObj = param.getObjectExtra(EXTRA_PRE_POS);
                int startPos = preObj instanceof Integer ? (Integer) preObj : 0;
                int avail = Math.min(bytesRead, Math.max(0, buf.capacity() - startPos));
                if (avail <= 0) return;

                byte[] copy = new byte[avail];
                boolean muteRespect = CallRecordConfig.load().respectMicMute && CallRecorderEngine.isCurrentMicMuted();
                if (!muteRespect) {
                    ByteBuffer dup = buf.duplicate();
                    dup.position(startPos);
                    dup.limit(startPos + avail);
                    dup.get(copy, 0, avail);
                }
                CallRecorderEngine.offerMicPcm(copy);
            }
        };

        Method read2 = ReflectHelper.findMethodExactIfExists(AudioRecord.class, "read", ByteBuffer.class, int.class);
        if (read2 != null) HMethod.hookMethod(read2, arReadHook);
        Method read3 = ReflectHelper.findMethodExactIfExists(AudioRecord.class, "read", ByteBuffer.class, int.class, int.class);
        if (read3 != null) HMethod.hookMethod(read3, arReadHook);

        Method write3 = ReflectHelper.findMethodExactIfExists(AudioTrack.class, "write", ByteBuffer.class, int.class, int.class);
        if (write3 != null) {
            HMethod.hookMethod(write3, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!CallRecorderEngine.isCapturing() || param.thisObject == null
                            || param.thisObject != CallRecorderEngine.getActiveAudioTrack()) {
                        return;
                    }
                    if (param.args == null || param.args.length < 2 || !(param.args[0] instanceof ByteBuffer)) {
                        return;
                    }
                    int sizeInBytes = (Integer) param.args[1];
                    if (sizeInBytes <= 0) return;
                    ByteBuffer buf = (ByteBuffer) param.args[0];
                    int avail = Math.min(sizeInBytes, buf.remaining());
                    if (avail <= 0) return;
                    byte[] copy = new byte[avail];
                    buf.duplicate().get(copy, 0, avail);
                    CallRecorderEngine.offerSpeakerPcm(copy);
                }
            });
        }
    }

    private static void hookVoipServiceAndNotification() {
        Class<?> voipCls = ClassLoad.getClass(ClassNames.VOIP_SERVICE, Utils.classLoader, false);
        if (voipCls == null) return;

        CallRecorderEngine.setNotificationRefresher(CallRecordingHooks::refreshCallNotification);

        Method dispatch = ReflectHelper.findMethodExactIfExists(voipCls, "dispatchStateChanged", int.class);
        if (dispatch != null) {
            HMethod.hookMethod(dispatch, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject != null && param.args != null && param.args.length > 0) {
                        CallRecorderEngine.onServiceStateChanged(param.thisObject, (Integer) param.args[0]);
                    }
                }
            });
        }

        for (Method m : findVoipEndMethods(voipCls)) {
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.thisObject != null) {
                        CallRecorderEngine.onServiceEnding(param.thisObject);
                    }
                }
            });
        }

        Method registerListener = findVoipRegisterStateListenerMethod(voipCls);
        if (registerListener != null) {
            HMethod.hookMethod(registerListener, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject != null && param.args != null && param.args.length > 0) {
                        CallRecordOverlayController.onStateListenerRegistered(param.thisObject, param.args[0]);
                    }
                }
            });
        }

        Method handleNotif = ReflectHelper.findMethodExactIfExists(voipCls, "handleNotificationAction", Intent.class);
        if (handleNotif != null) {
            HMethod.hookMethod(handleNotif, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Intent)) return;
                    Intent intent = (Intent) param.args[0];
                    if (ACTION_TOGGLE_RECORD.equals(intent.getAction())) {
                        CallRecorderEngine.toggleManualRecording();
                        param.setResult(null);
                    }
                }
            });
        }

        for (Method showM : findVoipShowNotificationMethods(voipCls)) {
            showM.setAccessible(true);
            HMethod.hookMethod(showM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    lastNotifyService = new WeakReference<>(param.thisObject);
                    lastShowNotifyMethod = showM;
                    lastShowNotifyArgs = param.args != null ? param.args.clone() : new Object[0];
                    IN_VOIP_SHOW_NOTIFY.set(Boolean.TRUE);
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    IN_VOIP_SHOW_NOTIFY.remove();
                }
            });
        }

        Method buildM = ReflectHelper.findMethodExactIfExists(Notification.Builder.class, "build");
        if (buildM != null) {
            HMethod.hookMethod(buildM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!Boolean.TRUE.equals(IN_VOIP_SHOW_NOTIFY.get())
                            || !CallRecordConfig.isEnabled()
                            || CallRecorderEngine.isCurrentCallRtmp()
                            || !(param.thisObject instanceof Notification.Builder)) {
                        return;
                    }
                    if (PATCHED_NOTIFY_BUILDERS.containsKey(param.thisObject)) return;
                    PATCHED_NOTIFY_BUILDERS.put(param.thisObject, Boolean.TRUE);
                    Context ctx = HostApplicationContext.getApplicationContext();
                    if (ctx == null) return;
                    Notification.Action action = buildNotificationAction(ctx);
                    if (action != null) {
                        ((Notification.Builder) param.thisObject).addAction(action);
                    }
                }
            });
        }
    }

    private static Notification.Action buildNotificationAction(Context ctx) {
        try {
            Intent intent = new Intent(ACTION_TOGGLE_RECORD);
            intent.setClassName(ctx.getPackageName(), "org.telegram.messenger.voip.VoIPActionsReceiver");
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent pi = PendingIntent.getBroadcast(ctx, 7902, intent, flags);
            boolean rec = CallRecorderEngine.isRecordingActive();
            String label = Translator.get(rec ? Keys.CallRecordNotifStop : Keys.CallRecordNotifStart);
            int iconRes = rec ? android.R.drawable.ic_media_pause : android.R.drawable.ic_btn_speak_now;
            //noinspection deprecation
            return new Notification.Action.Builder(iconRes, label, pi).build();
        } catch (Throwable ignored) {
            return null;
        }
    }

    static List<Method> findVoipEndMethods(Class<?> voipCls) {
        if (voipCls == null) return Collections.emptyList();
        Set<Method> found = new LinkedHashSet<>();
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "hangUp"));
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "hangUp", int.class));
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "hangUp", Runnable.class));
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "hangUp", int.class, Runnable.class));
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "callEnded"));
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "onDestroy"));
        if (found.isEmpty()) {
            for (Method m : ReflectHelper.getDeclaredMethodsSafe(voipCls)) {
                if (!Modifier.isStatic(m.getModifiers())) {
                    String name = m.getName();
                    if ("hangUp".equals(name) || "callEnded".equals(name) || "onDestroy".equals(name)) {
                        found.add(m);
                    }
                }
            }
        }
        return new ArrayList<>(found);
    }

    static Method findVoipRegisterStateListenerMethod(Class<?> voipCls) {
        if (voipCls == null) return null;
        ClassLoader cl = voipCls.getClassLoader();
        Class<?> listenerCls = ClassLoad.getClass(ClassNames.VOIP_SERVICE_STATE_LISTENER, cl, false);
        if (listenerCls == null) {
            listenerCls = ReflectHelper.findClassIfExists(ClassNames.VOIP_SERVICE_STATE_LISTENER, cl);
        }
        if (listenerCls != null) {
            Method exact = ReflectHelper.findMethodExactIfExists(voipCls, "registerStateListener", listenerCls);
            if (exact != null && !Modifier.isStatic(exact.getModifiers())) {
                return exact;
            }
        }
        for (Method m : ReflectHelper.getDeclaredMethodsSafe(voipCls)) {
            if (!Modifier.isStatic(m.getModifiers())
                    && "registerStateListener".equals(m.getName())
                    && m.getParameterTypes().length == 1) {
                return m;
            }
        }
        return null;
    }

    static List<Method> findVoipShowNotificationMethods(Class<?> voipCls) {
        if (voipCls == null) return Collections.emptyList();
        Set<Method> found = new LinkedHashSet<>();
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "showNotification"));
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(
                voipCls, "showNotification", String.class, Bitmap.class));
        if (found.isEmpty()) {
            for (Method m : ReflectHelper.getDeclaredMethodsSafe(voipCls)) {
                if (!Modifier.isStatic(m.getModifiers()) && "showNotification".equals(m.getName())) {
                    found.add(m);
                }
            }
        }
        return new ArrayList<>(found);
    }

    private static void addInstanceMethod(Set<Method> out, Method m) {
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            out.add(m);
        }
    }

    private static void refreshCallNotification() {
        Object svc = lastNotifyService.get();
        Method m = lastShowNotifyMethod;
        Object[] args = lastShowNotifyArgs;
        if (svc == null || m == null || args == null) return;
        try {
            m.invoke(svc, args);
        } catch (Throwable ignored) {}
    }
}
