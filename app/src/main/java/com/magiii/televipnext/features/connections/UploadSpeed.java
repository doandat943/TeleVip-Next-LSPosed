package com.magiii.televipnext.features.connections;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.FileUploadOperation;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Boosts Telegram upload throughput with Off / Fast / Ultra modes matching {@link DownloadSpeed}:
 * <ul>
 *     <li>{@link #MODE_FAST}: 512 KB chunks, 16 in-flight requests (8 MB window), 8 upload connections,
 *     2 concurrent small uploads, while preserving {@code slowNetwork} fallback on weak 2G/EDGE links.</li>
 *     <li>{@link #MODE_ULTRA}: 512 KB chunks, 30 in-flight requests (15 MB window matching {@code tgnet}
 *     {@code MAX_UPLOAD_REQUESTS}, topping up {@code freeRequestIvs} for Secret Chats), 8 upload connections,
 *     4 concurrent small uploads, and full {@code slowNetwork} bypass ({@code isConnectionSlow() -> false}).</li>
 * </ul>
 */
public class UploadSpeed {

    public static final int MODE_OFF = 0;
    public static final int MODE_FAST = 1;
    public static final int MODE_ULTRA = 2;

    static final int MAX_CHUNK_BYTES = 512 * 1024;
    static final int MIN_VALID_CHUNK_BYTES = 32 * 1024;
    static final int FAST_INFLIGHT_REQUESTS = 16;
    static final int ULTRA_INFLIGHT_REQUESTS = 30;
    static final int MAX_UPLOAD_CONNECTIONS = 8;
    static final int FALLBACK_UPLOAD_CONNECTIONS = 4;
    static final int FAST_CONCURRENT_SMALL_UPLOADS = 2;
    static final int ULTRA_CONCURRENT_SMALL_UPLOADS = 4;
    private static final int SECRET_CHAT_IV_BYTES = 32;

    public static volatile boolean isEnable = false;

    private static final Set<Object> trackedFileLoaders =
            Collections.newSetFromMap(new WeakHashMap<>());

    private static final class SmallQueueBindings {
        final Field fileLoaderQueueField;
        final String postMethodName;
        final Field smallQueueField;
        final Field smallCountField;
        final Method opStartMethod;

        SmallQueueBindings(
                Field fileLoaderQueueField,
                String postMethodName,
                Field smallQueueField,
                Field smallCountField,
                Method opStartMethod) {
            this.fileLoaderQueueField = fileLoaderQueueField;
            this.postMethodName = postMethodName;
            this.smallQueueField = smallQueueField;
            this.smallCountField = smallCountField;
            this.opStartMethod = opStartMethod;
        }
    }

    /**
     * Returns the selected upload boost mode (0=Off, 1=Fast, 2=Ultra).
     */
    public static int getMode() {
        if (ConfigManager.uploadSpeed == null) {
            return MODE_OFF;
        }
        int mode = ConfigManager.uploadSpeed.getIntValue();
        if (mode < MODE_OFF) return MODE_OFF;
        if (mode > MODE_ULTRA) return MODE_ULTRA;
        return mode;
    }

    static int maxRequestsForMode(int mode) {
        if (mode >= MODE_ULTRA) return ULTRA_INFLIGHT_REQUESTS;
        if (mode == MODE_FAST) return FAST_INFLIGHT_REQUESTS;
        return 0;
    }

    static int maxConcurrentSmallUploadsForMode(int mode) {
        if (mode >= MODE_ULTRA) return ULTRA_CONCURRENT_SMALL_UPLOADS;
        if (mode == MODE_FAST) return FAST_CONCURRENT_SMALL_UPLOADS;
        return 1;
    }

    static boolean shouldBypassSlowNetwork(int mode) {
        return mode >= MODE_ULTRA;
    }

    public static synchronized void init() {
        if (isEnable) return;
        try {
            Class<?> uploadOpClass = ClassLoad.getClass(ClassNames.FILE_UPLOAD_OPERATION);
            if (uploadOpClass == null) return;

            Method calcTarget = resolveZeroArgMethod(uploadOpClass, "FileUploadOperation", "calcTotalPartsCount");
            if (calcTarget == null) return;

            XposedCompat.hookMethod(
                    calcTarget,
                    new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (param.thisObject == null) return;
                            int mode = getMode();
                            if (mode <= MODE_OFF) return;
                            applyBoostToOperation(new FileUploadOperation(param.thisObject), mode);
                        }
                    }
            );

            hookSlowNetworkBypass();
            hookConcurrentSmallUploads(uploadOpClass);

            isEnable = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Method resolveZeroArgMethod(Class<?> owner, String classKey, String methodKey) {
        if (owner == null) return null;
        String mapped = Obfuscate.getMethodName(classKey, methodKey);
        Method target = (mapped != null && !mapped.isEmpty())
                ? ReflectHelper.findMethodExactIfExists(owner, mapped)
                : null;
        if (target == null && !methodKey.equals(mapped)) {
            target = ReflectHelper.findMethodExactIfExists(owner, methodKey);
        }
        return target;
    }

    private static Field resolveField(Class<?> owner, String classKey, String fieldKey) {
        if (owner == null) return null;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        Field f = (mapped != null && !mapped.isEmpty())
                ? ReflectHelper.findFieldIfExists(owner, mapped)
                : null;
        if (f == null && !fieldKey.equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(owner, fieldKey);
        }
        return f;
    }

    private static void hookSlowNetworkBypass() {
        try {
            Class<?> appLoaderClass = ClassLoad.getClass(ClassNames.APPLICATION_LOADER);
            Method isSlowMethod = resolveZeroArgMethod(appLoaderClass, "ApplicationLoader", "isConnectionSlow");
            if (isSlowMethod == null) return;

            XposedCompat.hookMethod(
                    isSlowMethod,
                    new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (shouldBypassSlowNetwork(getMode())) {
                                param.setResult(Boolean.FALSE);
                            }
                        }
                    }
            );
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookConcurrentSmallUploads(Class<?> uploadOpClass) {
        try {
            Class<?> fileLoaderClass = ClassLoad.getClass(ClassNames.FILE_LOADER);
            if (fileLoaderClass == null) return;

            String uploadFileName = Obfuscate.getMethodName("FileLoader", "uploadFile");
            Method uploadFileMethod = (uploadFileName != null && !uploadFileName.isEmpty())
                    ? ReflectHelper.findMethodExactIfExists(
                            fileLoaderClass, uploadFileName,
                            String.class, boolean.class, boolean.class, long.class, int.class, boolean.class)
                    : null;
            if (uploadFileMethod == null && !"uploadFile".equals(uploadFileName)) {
                uploadFileMethod = ReflectHelper.findMethodExactIfExists(
                        fileLoaderClass, "uploadFile",
                        String.class, boolean.class, boolean.class, long.class, int.class, boolean.class);
            }

            Field queueField = resolveField(fileLoaderClass, "FileLoader", "fileLoaderQueue");
            Field smallQueueField = resolveField(fileLoaderClass, "FileLoader", "uploadSmallOperationQueue");
            Field smallCountField = resolveField(fileLoaderClass, "FileLoader", "currentUploadSmallOperationsCount");
            Method opStartMethod = resolveZeroArgMethod(uploadOpClass, "FileUploadOperation", "start");
            Method opCleanupMethod = resolveZeroArgMethod(uploadOpClass, "FileUploadOperation", "cleanup");

            String postMethodName = Obfuscate.getMethodName("FileLoader", "postFileLoaderQueue");
            if (postMethodName == null || postMethodName.isEmpty()) {
                postMethodName = "postRunnable";
            }

            if (uploadFileMethod == null || queueField == null || smallQueueField == null
                    || smallCountField == null || opStartMethod == null || opCleanupMethod == null) {
                return;
            }

            final SmallQueueBindings bindings = new SmallQueueBindings(
                    queueField, postMethodName, smallQueueField, smallCountField, opStartMethod);

            XposedCompat.hookMethod(
                    uploadFileMethod,
                    new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            Object fileLoader = param.thisObject;
                            if (fileLoader == null) return;
                            synchronized (trackedFileLoaders) {
                                trackedFileLoaders.add(fileLoader);
                            }
                            if (getMode() <= MODE_OFF) return;
                            if (param.args == null || param.args.length < 3 || !Boolean.TRUE.equals(param.args[2])) {
                                return;
                            }
                            postOnFileLoaderQueue(bindings, () -> pumpSmallUploadQueue(fileLoader, bindings));
                        }
                    }
            );

            XposedCompat.hookMethod(
                    opCleanupMethod,
                    new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (getMode() <= MODE_OFF) return;
                            postOnFileLoaderQueue(bindings, () -> pumpAllTrackedSmallUploadQueues(bindings));
                        }
                    }
            );
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Method> POST_RUNNABLE_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static void postOnFileLoaderQueue(SmallQueueBindings bindings, Runnable task) {
        try {
            Object queue = bindings.fileLoaderQueueField.get(null);
            if (queue == null) return;
            Class<?> qCls = queue.getClass();
            Method postMethod = POST_RUNNABLE_CACHE.get(qCls);
            if (postMethod == null) {
                postMethod = ReflectHelper.findMethodExactIfExists(
                        qCls, bindings.postMethodName, Runnable.class);
                if (postMethod == null && !"postRunnable".equals(bindings.postMethodName)) {
                    postMethod = ReflectHelper.findMethodExactIfExists(
                            qCls, "postRunnable", Runnable.class);
                }
                if (postMethod != null) {
                    postMethod.setAccessible(true);
                    POST_RUNNABLE_CACHE.put(qCls, postMethod);
                }
            }
            if (postMethod != null) {
                postMethod.invoke(queue, task);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void pumpAllTrackedSmallUploadQueues(SmallQueueBindings bindings) {
        if (getMode() <= MODE_OFF) return;
        List<Object> snapshot;
        synchronized (trackedFileLoaders) {
            if (trackedFileLoaders.isEmpty()) return;
            snapshot = new ArrayList<>(trackedFileLoaders);
        }
        for (Object fileLoader : snapshot) {
            if (fileLoader != null) {
                pumpSmallUploadQueue(fileLoader, bindings);
            }
        }
    }

    private static void pumpSmallUploadQueue(Object fileLoader, SmallQueueBindings bindings) {
        int mode = getMode();
        if (mode <= MODE_OFF || fileLoader == null) return;
        int maxConcurrent = maxConcurrentSmallUploadsForMode(mode);
        try {
            Object rawQueue = bindings.smallQueueField.get(fileLoader);
            if (!(rawQueue instanceof LinkedList<?>)) return;
            @SuppressWarnings("unchecked")
            LinkedList<Object> queue = (LinkedList<Object>) rawQueue;
            int currentCount = bindings.smallCountField.getInt(fileLoader);
            int updatedCount = pumpSmallUploadQueueCore(
                    queue,
                    currentCount,
                    maxConcurrent,
                    newCount -> {
                        try {
                            bindings.smallCountField.setInt(fileLoader, newCount);
                        } catch (Throwable ignored) {
                        }
                    },
                    op -> {
                        try {
                            bindings.opStartMethod.invoke(op);
                            return true;
                        } catch (Throwable t) {
                            Logger.e(t);
                            return false;
                        }
                    });
            if (updatedCount != currentCount) {
                bindings.smallCountField.setInt(fileLoader, updatedCount);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    interface IntConsumer {
        void accept(int value);
    }

    interface OpStarter {
        boolean start(Object operation);
    }

    /**
     * Pure-Java queue pump executed on {@code FileLoader.fileLoaderQueue}. Polls pending small
     * upload operations up to {@code maxConcurrent}, updating the counter before each start and
     * rolling back if {@code start()} fails so no concurrency slot is ever leaked.
     */
    static int pumpSmallUploadQueueCore(
            LinkedList<Object> queue,
            int currentCount,
            int maxConcurrent,
            IntConsumer countWriter,
            OpStarter starter) {
        if (queue == null || maxConcurrent <= 0) {
            return currentCount;
        }
        int count = Math.max(0, currentCount);
        while (count < maxConcurrent && !queue.isEmpty()) {
            Object nextOp = queue.poll();
            if (nextOp == null) {
                break;
            }
            count++;
            if (countWriter != null) {
                countWriter.accept(count);
            }
            boolean started = starter != null && starter.start(nextOp);
            if (!started) {
                count--;
                if (countWriter != null) {
                    countWriter.accept(count);
                }
            }
        }
        return count;
    }

    static int resolveTargetChunkBytes(int currentChunkBytes) {
        if (currentChunkBytes >= MIN_VALID_CHUNK_BYTES && currentChunkBytes < MAX_CHUNK_BYTES) {
            return MAX_CHUNK_BYTES;
        }
        return currentChunkBytes;
    }

    static int resolveTargetConnections(int[] reqPerConn) {
        if (reqPerConn != null && reqPerConn.length > 0) {
            return Math.min(MAX_UPLOAD_CONNECTIONS, reqPerConn.length);
        }
        return FALLBACK_UPLOAD_CONNECTIONS;
    }

    /**
     * Computes target {@code maxRequestsCount} for {@code mode} and safely tops up
     * {@code freeRequestIvs} when handling encrypted Secret Chat uploads. Never exceeds
     * {@code oldMaxReq} if encrypted state is active or unknown without an accessible IV pool.
     */
    static int resolveTargetMaxRequests(
            int oldMaxReq,
            int mode,
            Boolean isEncrypted,
            ArrayList<byte[]> freeRequestIvs) {
        int desired = maxRequestsForMode(mode);
        if (desired <= 0) {
            return oldMaxReq;
        }
        if (freeRequestIvs != null) {
            while (freeRequestIvs.size() < desired) {
                freeRequestIvs.add(new byte[SECRET_CHAT_IV_BYTES]);
            }
            return desired;
        }
        if (Boolean.FALSE.equals(isEncrypted)) {
            return desired;
        }
        // Encrypted with unresolved IV pool, or unknown encryption flag: never risk IV pool underflow.
        return oldMaxReq > 0 ? Math.min(oldMaxReq, desired) : oldMaxReq;
    }

    static void applyBoostToOperation(FileUploadOperation op, int mode) {
        if (op == null || mode <= MODE_OFF) return;
        // Never mutate uploadChunkSize or maxRequestsCount after readBuffer has already been allocated.
        if (op.getReadBuffer() != null) {
            return;
        }

        if (shouldBypassSlowNetwork(mode)) {
            op.setSlowNetwork(false);
        } else if (Boolean.TRUE.equals(op.getSlowNetwork())) {
            // Fast mode respects genuine 2G/EDGE slowNetwork fallback to prevent timeout storms.
            return;
        }

        int chunkBytes = op.getUploadChunkSize();
        int targetChunkBytes = resolveTargetChunkBytes(chunkBytes);
        if (targetChunkBytes != chunkBytes) {
            op.setUploadChunkSize(targetChunkBytes);
        }

        int oldMaxReq = op.getMaxRequestsCount();
        int targetMaxReq = resolveTargetMaxRequests(oldMaxReq, mode, op.getIsEncrypted(), op.getFreeRequestIvs());
        if (targetMaxReq > 0 && targetMaxReq != oldMaxReq) {
            op.setMaxRequestsCount(targetMaxReq);
        }

        int maxConn = resolveTargetConnections(op.getUploadRequestsPerConnection());
        if (op.getUploadConnectionsCount() < maxConn) {
            op.setUploadConnectionsCount(maxConn);
        }
    }
}
