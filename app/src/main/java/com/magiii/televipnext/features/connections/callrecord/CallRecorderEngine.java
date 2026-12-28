package com.magiii.televipnext.features.connections.callrecord;

import android.content.Context;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.os.Process;
import android.os.SystemClock;
import android.widget.Toast;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.messages.forward.ForwardSendBridge;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Coordinates VoIP audio capture, lock-free queuing, background mixing/encoding,
 * and call lifecycle transitions across both 1-on-1 and Group voice/video calls.
 */
public final class CallRecorderEngine {

    public static final int STATE_ESTABLISHED = 3;
    public static final int STATE_FAILED = 4;
    public static final int STATE_HANGING_UP = 10;
    public static final int STATE_ENDED = 11;
    public static final int STATE_BUSY = 17;

    private static final int QUEUE_CAPACITY = 512;
    private static final long IDLE_TIMEOUT_MS = 3_000L;
    private static final long MIN_RECORDING_FRAMES = CallAudioMixer.OUT_RATE; // >= 1s

    public interface StateListener {
        void onRecordingStateChanged();
    }

    static final class PeerMeta {
        final boolean isGroup;
        final long peerId;
        final String peerName;
        final boolean isRtmpStream;

        PeerMeta(boolean isGroup, long peerId, String peerName, boolean isRtmpStream) {
            this.isGroup = isGroup;
            this.peerId = peerId;
            this.peerName = peerName;
            this.isRtmpStream = isRtmpStream;
        }
    }

    private static final class AudioBlock {
        static final int KIND_MIC = 1;
        static final int KIND_SPEAKER = 2;
        static final int KIND_FLUSH = 3;

        final int kind;
        final byte[] pcm;
        final int rate;
        final int channels;
        final long atMs;
        final PeerMeta peerMeta;

        AudioBlock(int kind, byte[] pcm, int rate, int channels, long atMs, PeerMeta peerMeta) {
            this.kind = kind;
            this.pcm = pcm;
            this.rate = rate;
            this.channels = channels;
            this.atMs = atMs;
            this.peerMeta = peerMeta;
        }

        static AudioBlock flush(long atMs) {
            return new AudioBlock(KIND_FLUSH, null, 0, 0, atMs, null);
        }
    }

    private static final ArrayBlockingQueue<AudioBlock> QUEUE = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
    private static final CopyOnWriteArrayList<StateListener> STATE_LISTENERS = new CopyOnWriteArrayList<>();
    private static final AtomicBoolean WRITER_STARTED = new AtomicBoolean(false);

    private static volatile WeakReference<Object> activeVoipService = new WeakReference<>(null);
    private static volatile WeakReference<AudioRecord> activeAudioRecord = new WeakReference<>(null);
    private static volatile int micSampleRate = 48_000;
    private static volatile int micChannels = 1;

    private static volatile WeakReference<AudioTrack> activeAudioTrack = new WeakReference<>(null);
    private static volatile int spkSampleRate = 48_000;
    private static volatile int spkChannels = 1;

    private static volatile boolean callEstablished = false;
    private static volatile Boolean manualOverride = null;
    private static volatile boolean capturing = false;
    private static volatile boolean paused = false;
    private static volatile boolean currentRtmpStream = false;
    private static volatile PeerMeta activePeerMeta = new PeerMeta(false, 0L, null, false);
    private static volatile long writtenFrames = 0L;
    private static volatile long captureArmedAtMs = 0L;
    private static volatile long droppedBlocks = 0L;

    private static Runnable notificationRefresher = null;

    private CallRecorderEngine() {}

    public static void setNotificationRefresher(Runnable refresher) {
        notificationRefresher = refresher;
    }

    public static void addStateListener(StateListener l) {
        if (l != null) STATE_LISTENERS.addIfAbsent(l);
    }

    public static void removeStateListener(StateListener l) {
        if (l != null) STATE_LISTENERS.remove(l);
    }

    public static boolean isCapturing() {
        return capturing && !paused && !currentRtmpStream;
    }

    public static boolean isRecordingActive() {
        return capturing;
    }

    public static boolean isPaused() {
        return paused;
    }

    public static boolean isCurrentCallRtmp() {
        return currentRtmpStream;
    }

    public static long getElapsedMs() {
        if (!capturing) return 0L;
        long framesMs = writtenFrames * 1_000L / CallAudioMixer.OUT_RATE;
        if (framesMs > 0L) return framesMs;
        long armed = captureArmedAtMs;
        if (armed <= 0L || paused) return 0L;
        return Math.max(0L, SystemClock.elapsedRealtime() - armed);
    }

    public static AudioRecord getActiveAudioRecord() {
        return activeAudioRecord.get();
    }

    public static void setActiveAudioRecord(AudioRecord record, int sampleRate, int channels) {
        activeAudioRecord = new WeakReference<>(record);
        micSampleRate = sampleRate > 0 ? sampleRate : 48_000;
        micChannels = channels > 0 ? channels : 1;
    }

    public static void clearActiveAudioRecord(Object record) {
        AudioRecord cur = activeAudioRecord.get();
        if (cur == null || cur == record) {
            activeAudioRecord = new WeakReference<>(null);
        }
    }

    public static AudioTrack getActiveAudioTrack() {
        return activeAudioTrack.get();
    }

    public static void setActiveAudioTrack(AudioTrack track, int sampleRate, int channels) {
        activeAudioTrack = new WeakReference<>(track);
        spkSampleRate = sampleRate > 0 ? sampleRate : 48_000;
        spkChannels = channels > 0 ? channels : 1;
    }

    public static void clearActiveAudioTrack(Object track) {
        AudioTrack cur = activeAudioTrack.get();
        if (cur == null || cur == track) {
            activeAudioTrack = new WeakReference<>(null);
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Method> MIC_MUTE_METHOD_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final Method MISSING_METHOD_MARKER;

    static {
        Method mm = null;
        try {
            mm = CallRecorderEngine.class.getDeclaredMethod("isCurrentMicMuted");
        } catch (Throwable ignored) {}
        MISSING_METHOD_MARKER = mm;
    }

    public static boolean isCurrentMicMuted() {
        Object svc = activeVoipService.get();
        if (svc == null) return false;
        try {
            Class<?> cls = svc.getClass();
            Method m = MIC_MUTE_METHOD_CACHE.get(cls);
            if (m == null) {
                try {
                    m = cls.getMethod("isMicMute");
                } catch (Throwable ignored) {
                    m = MISSING_METHOD_MARKER;
                }
                if (m != null) MIC_MUTE_METHOD_CACHE.put(cls, m);
            }
            if (m == null || m == MISSING_METHOD_MARKER) return false;
            Object res = m.invoke(svc);
            return Boolean.TRUE.equals(res);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void onServiceStateChanged(Object voipService, int state) {
        if (voipService == null) return;
        activeVoipService = new WeakReference<>(voipService);
        PeerMeta meta = readPeerMetaFromService(voipService);
        activePeerMeta = meta;
        currentRtmpStream = meta.isRtmpStream;

        if (state == STATE_ESTABLISHED) {
            callEstablished = true;
            syncCaptureDecision();
        } else if (state == STATE_ENDED || state == STATE_FAILED
                || state == STATE_HANGING_UP || state == STATE_BUSY) {
            onServiceEnding(voipService);
        }
    }

    public static void onServiceEnding(Object voipService) {
        Object tracked = activeVoipService.get();
        if (tracked != null && voipService != null && tracked != voipService) {
            return;
        }
        boolean wasCapturing = capturing;
        callEstablished = false;
        manualOverride = null;
        paused = false;
        capturing = false;
        currentRtmpStream = false;
        captureArmedAtMs = 0L;
        if (wasCapturing) {
            offerFlushBlock();
        }
        notifyStateListeners();
    }

    public static boolean toggleManualRecording() {
        if (currentRtmpStream) return false;
        boolean next = !capturing;
        manualOverride = next;
        if (!next) paused = false;
        syncCaptureDecision();
        Context ctx = resolveAppContext();
        if (ctx != null) {
            MainThread.post(() -> Toast.makeText(
                    ctx,
                    Translator.get(next ? Keys.CallRecordStartedToast : Keys.CallRecordStoppedToast),
                    Toast.LENGTH_SHORT).show());
        }
        return capturing;
    }

    public static boolean togglePause() {
        if (!capturing) return false;
        paused = !paused;
        notifyStateListeners();
        return paused;
    }

    public static void offerMicPcm(byte[] data) {
        if (!isCapturing() || data == null || data.length == 0) return;
        ensureWriterRunning();
        AudioBlock block = new AudioBlock(
                AudioBlock.KIND_MIC, data, micSampleRate, micChannels,
                SystemClock.elapsedRealtime(), activePeerMeta);
        if (!QUEUE.offer(block)) {
            droppedBlocks++;
        }
    }

    public static void offerSpeakerPcm(byte[] data) {
        if (!isCapturing() || data == null || data.length == 0) return;
        ensureWriterRunning();
        AudioBlock block = new AudioBlock(
                AudioBlock.KIND_SPEAKER, data, spkSampleRate, spkChannels,
                SystemClock.elapsedRealtime(), activePeerMeta);
        if (!QUEUE.offer(block)) {
            droppedBlocks++;
        }
    }

    private static void syncCaptureDecision() {
        CallRecordConfig.State cfg = CallRecordConfig.load();
        boolean next;
        if (!cfg.enabled || currentRtmpStream) {
            next = false;
        } else if (manualOverride != null) {
            next = manualOverride;
        } else {
            next = callEstablished && cfg.shouldAutoRecord(activePeerMeta.isGroup);
        }
        boolean prev = capturing;
        capturing = next;
        if (next && !prev) {
            paused = false;
            writtenFrames = 0L;
            captureArmedAtMs = SystemClock.elapsedRealtime();
            ensureWriterRunning();
        } else if (!next && prev) {
            captureArmedAtMs = 0L;
            offerFlushBlock();
        }
        if (prev != next) {
            notifyStateListeners();
            if (notificationRefresher != null) {
                MainThread.post(notificationRefresher);
            }
        }
    }

    private static void offerFlushBlock() {
        if (WRITER_STARTED.get()) {
            if (!QUEUE.offer(AudioBlock.flush(SystemClock.elapsedRealtime()))) {
                QUEUE.clear();
                QUEUE.offer(AudioBlock.flush(SystemClock.elapsedRealtime()));
            }
        }
    }

    private static void ensureWriterRunning() {
        if (WRITER_STARTED.compareAndSet(false, true)) {
            Thread writer = new Thread(CallRecorderEngine::writerLoop, "TeleVipNext-CallRecorder");
            writer.setDaemon(true);
            writer.start();
        }
    }

    private static void writerLoop() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        } catch (Throwable ignored) {}

        SessionWriter session = null;
        while (true) {
            try {
                // Block indefinitely with zero wakeups while no recording session is open.
                AudioBlock block = (session == null)
                        ? QUEUE.take()
                        : QUEUE.poll(250L, TimeUnit.MILLISECONDS);
                long now = SystemClock.elapsedRealtime();

                if (block != null) {
                    if (block.kind == AudioBlock.KIND_FLUSH) {
                        if (session != null) {
                            session.finishAndSave();
                            session = null;
                        }
                        writtenFrames = 0L;
                        continue;
                    }
                    if (session == null) {
                        session = SessionWriter.open(block.peerMeta);
                        if (session == null) {
                            continue;
                        }
                    }
                    session.accept(block);
                    writtenFrames = session.mixer.getWrittenFrames();
                } else if (session != null && !paused && !capturing
                        && (now - session.lastAudioMs >= IDLE_TIMEOUT_MS)) {
                    session.finishAndSave();
                    session = null;
                    writtenFrames = 0L;
                } else if (session != null && !paused && capturing
                        && (now - session.lastAudioMs >= IDLE_TIMEOUT_MS * 2L)
                        && !callEstablished) {
                    session.finishAndSave();
                    session = null;
                    writtenFrames = 0L;
                }
            } catch (InterruptedException ie) {
                if (session != null) {
                    session.finishAndSave();
                    session = null;
                }
                Thread.currentThread().interrupt();
                return;
            } catch (Throwable t) {
                Logger.e(t);
                if (session != null) {
                    session.abandon();
                    session = null;
                    writtenFrames = 0L;
                }
            }
        }
    }

    private static final class SessionWriter {
        final CallAudioEncoder encoder;
        final CallAudioMixer mixer;
        final File tempFile;
        final String displayName;
        final String mimeType;
        final PeerMeta peerMeta;
        final int account;
        long lastAudioMs;

        private SessionWriter(
                CallAudioEncoder encoder,
                CallAudioMixer mixer,
                File tempFile,
                String displayName,
                String mimeType,
                PeerMeta peerMeta,
                int account) {
            this.encoder = encoder;
            this.mixer = mixer;
            this.tempFile = tempFile;
            this.displayName = displayName;
            this.mimeType = mimeType;
            this.peerMeta = peerMeta;
            this.account = account;
            this.lastAudioMs = SystemClock.elapsedRealtime();
        }

        static SessionWriter open(PeerMeta peerMeta) {
            Context ctx = resolveAppContext();
            if (ctx == null) return null;
            CallRecordConfig.State cfg = CallRecordConfig.load();
            int effFormat = CallAudioEncoder.resolveEffectiveFormat(cfg.format);
            int mixMode = CallRecordConfig.sanitizeMixMode(cfg.mixMode);
            int outChannels = mixMode == CallRecordConfig.MIX_STEREO_SPLIT ? 2 : 1;
            String ext = effFormat == CallRecordConfig.FORMAT_OPUS ? "ogg" : "m4a";
            String mime = effFormat == CallRecordConfig.FORMAT_OPUS ? "audio/ogg" : "audio/mp4";

            PeerMeta safePeer = peerMeta != null ? peerMeta : new PeerMeta(false, 0L, null, false);
            int resolvedAccount = resolveAccountFromService(activeVoipService.get());
            String filename = CallRecordingStorage.buildFilename(
                    safePeer.peerName, safePeer.peerId, safePeer.isGroup, System.currentTimeMillis(), ext);

            File cacheDir = new File(ctx.getCacheDir(), "televip_callrec");
            if (!cacheDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                cacheDir.mkdirs();
            }
            File tmp = new File(cacheDir, "tmp_" + SystemClock.elapsedRealtimeNanos() + "." + ext);
            try {
                CallAudioEncoder enc = new CallAudioEncoder(tmp, effFormat, outChannels);
                CallAudioMixer mix = new CallAudioMixer(enc, mixMode);
                return new SessionWriter(enc, mix, tmp, filename, mime, safePeer, resolvedAccount);
            } catch (Throwable t) {
                Logger.e(t);
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return null;
            }
        }

        void accept(AudioBlock block) throws Exception {
            lastAudioMs = block.atMs;
            if (block.kind == AudioBlock.KIND_MIC) {
                mixer.onMicPcm(block.pcm, block.pcm.length, block.rate, block.channels);
            } else if (block.kind == AudioBlock.KIND_SPEAKER) {
                mixer.onSpeakerPcm(block.pcm, block.pcm.length, block.rate, block.channels);
            }
        }

        void finishAndSave() {
            try {
                mixer.flush();
                long totalFrames = mixer.getWrittenFrames();
                if (totalFrames < MIN_RECORDING_FRAMES) {
                    encoder.abandon();
                    return;
                }
                File finished = encoder.finish();
                Context ctx = resolveAppContext();
                if (ctx != null && finished != null) {
                    CallRecordConfig.State cfg = CallRecordConfig.load();
                    File stagedFile = null;
                    if (cfg.saveToSavedMessages) {
                        try {
                            stagedFile = CallRecordingStorage.stageCopyForSavedMessages(ctx, finished, displayName);
                        } catch (Throwable stageErr) {
                            Logger.e(stageErr);
                        }
                    }
                    String savedLocation = CallRecordingStorage.saveRecording(ctx, finished, displayName, mimeType);
                    if (stagedFile != null) {
                        final File fileToSend = stagedFile;
                        long durationMs = totalFrames * 1_000L / CallAudioMixer.OUT_RATE;
                        final String caption = CallRecordingStorage.buildSavedMessagesCaption(
                                peerMeta.peerName, peerMeta.peerId, peerMeta.isGroup, durationMs);
                        long selfUserId = 0L;
                        try {
                            UserConfig uc = UserConfig.getInstance(account);
                            selfUserId = uc != null ? uc.getClientUserId() : 0L;
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                        if (selfUserId != 0L) {
                            final long targetPeer = selfUserId;
                            MainThread.post(() -> {
                                if (!ForwardSendBridge.sendDocumentFile(
                                        account, fileToSend, mimeType, targetPeer, caption, false)) {
                                    Logger.w("CallRecord: failed to upload recording to Saved Messages");
                                }
                            });
                        } else {
                            //noinspection ResultOfMethodCallIgnored
                            fileToSend.delete();
                        }
                    }
                    if (cfg.showSavedToast) {
                        final String msg = Translator.get(Keys.CallRecordSavedToast, savedLocation);
                        MainThread.post(() -> Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show());
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
                encoder.abandon();
            }
        }

        void abandon() {
            encoder.abandon();
        }
    }

    static int resolveAccountFromService(Object service) {
        if (service != null) {
            Object fromMethod = invokeNoArg(service, "getAccount");
            if (fromMethod instanceof Number) {
                int acc = ((Number) fromMethod).intValue();
                if (acc >= 0) return acc;
            }
            Object fromField = readObjField(service, "currentAccount");
            if (fromField instanceof Number) {
                int acc = ((Number) fromField).intValue();
                if (acc >= 0) return acc;
            }
        }
        return UserConfig.getSelectedAccount();
    }

    static PeerMeta readPeerMetaFromService(Object service) {
        if (service == null) return new PeerMeta(false, 0L, null, false);
        boolean isRtmp = readBooleanField(service, "isRtmpStream");
        Object chat = invokeNoArg(service, "getChat");
        if (chat == null) chat = readObjField(service, "chat");
        Object groupCall = invokeNoArg(service, "getGroupCall");
        if (groupCall == null) groupCall = readObjField(service, "groupCall");
        boolean isConf = Boolean.TRUE.equals(invokeNoArg(service, "isConference"));
        boolean isGroup = chat != null || groupCall != null || isConf || isRtmp;
        if (isGroup) {
            long cid = chat != null ? MappedReflect.getLong(chat, "TLRPC$Chat", "id", 0L) : 0L;
            String title = chat != null ? MappedReflect.getString(chat, "TLRPC$Chat", "title") : null;
            if ((title == null || title.trim().isEmpty())) {
                Object svcTitle = invokeNoArg(service, "getTitle");
                if (svcTitle instanceof String) title = (String) svcTitle;
            }
            return new PeerMeta(true, cid, title, isRtmp);
        }
        Object user = invokeNoArg(service, "getUser");
        if (user == null) user = readObjField(service, "user");
        if (user != null) {
            long uid = MappedReflect.getLong(user, "TLRPC$User", "id", 0L);
            String first = MappedReflect.getString(user, "TLRPC$User", "first_name");
            String last = MappedReflect.getString(user, "TLRPC$User", "last_name");
            String full = buildFullName(first, last);
            return new PeerMeta(false, uid, full, false);
        }
        return new PeerMeta(false, 0L, null, false);
    }

    private static String buildFullName(String first, String last) {
        String f = first != null ? first.trim() : "";
        String l = last != null ? last.trim() : "";
        if (f.isEmpty()) return l;
        if (l.isEmpty()) return f;
        return f + " " + l;
    }

    private static Object invokeNoArg(Object obj, String methodName) {
        if (obj == null) return null;
        try {
            Method m = obj.getClass().getMethod(methodName);
            m.setAccessible(true);
            return m.invoke(obj);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object readObjField(Object obj, String name) {
        for (Class<?> c = obj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(obj);
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static boolean readBooleanField(Object obj, String name) {
        Object val = readObjField(obj, name);
        return Boolean.TRUE.equals(val);
    }

    private static Context resolveAppContext() {
        Context app = HostApplicationContext.getApplicationContext();
        if (app != null) return app;
        return Utils.getCurrentActivity();
    }

    private static void notifyStateListeners() {
        MainThread.post(() -> {
            for (StateListener l : STATE_LISTENERS) {
                try {
                    l.onRecordingStateChanged();
                } catch (Throwable ignored) {}
            }
        });
    }
}
