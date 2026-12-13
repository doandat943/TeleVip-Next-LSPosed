package com.magiii.televipnext.features.connections;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.FileUploadOperation;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Method;

/**
 * Boosts upload throughput by increasing standard upload chunk size and parallel connections
 * right before total parts count and the read buffer are initialized.
 */
public class UploadSpeed {

    private static final int BOOST_MIN_CHUNK_BYTES = 256 * 1024;
    private static final int DEFAULT_MIN_CHUNK_BYTES = 64 * 1024;
    private static final int MAX_BUFFER_KBYTES = 8192;

    public static volatile boolean isEnable = false;

    public static synchronized void init() {
        if (isEnable) return;
        try {
            Class<?> uploadOpClass = ClassLoad.getClass(ClassNames.FILE_UPLOAD_OPERATION);
            if (uploadOpClass == null) return;

            String mapped = Obfuscate.getMethodName("FileUploadOperation", "calcTotalPartsCount");
            Method target = (mapped != null && !mapped.isEmpty())
                    ? ReflectHelper.findMethodExactIfExists(uploadOpClass, mapped)
                    : null;
            if (target == null && !"calcTotalPartsCount".equals(mapped)) {
                target = ReflectHelper.findMethodExactIfExists(uploadOpClass, "calcTotalPartsCount");
            }
            if (target == null) return;

            XposedCompat.hookMethod(
                    target,
                    new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (param.thisObject == null) return;
                            if (ConfigManager.uploadSpeed == null || !ConfigManager.uploadSpeed.isEnable()) {
                                return;
                            }
                            FileUploadOperation op = new FileUploadOperation(param.thisObject);
                            // Never mutate uploadChunkSize after readBuffer has already been allocated.
                            if (op.getReadBuffer() != null) {
                                return;
                            }

                            int chunkBytes = op.getUploadChunkSize();
                            if (chunkBytes >= DEFAULT_MIN_CHUNK_BYTES && chunkBytes < BOOST_MIN_CHUNK_BYTES) {
                                op.setUploadChunkSize(BOOST_MIN_CHUNK_BYTES);
                                int oldMaxReq = op.getMaxRequestsCount();
                                int targetMaxReq = Math.max(1, MAX_BUFFER_KBYTES / (BOOST_MIN_CHUNK_BYTES / 1024));
                                // Clamp downward only so encrypted uploads' freeRequestIvs never underflows.
                                op.setMaxRequestsCount(oldMaxReq > 0 ? Math.min(oldMaxReq, targetMaxReq) : targetMaxReq);
                            }

                            int[] reqPerConn = op.getUploadRequestsPerConnection();
                            int maxConn = (reqPerConn != null && reqPerConn.length > 0) ? Math.min(8, reqPerConn.length) : 4;
                            if (op.getUploadConnectionsCount() < maxConn) {
                                op.setUploadConnectionsCount(maxConn);
                            }
                        }
                    }
            );
            isEnable = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
