package com.magiii.televipnext.features.connections;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.FileLoadOperation;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;

import java.lang.reflect.Method;

public class DownloadSpeed {

    public static final int MODE_OFF = 0;
    public static final int MODE_FAST = 1;
    public static final int MODE_ULTRA = 2;
    static final long MAX_FILE_SIZE_BYTES = 1024L * 1024L * 4000L;
    static final int FLAG_BYTE_BUDGET = 262144;
    static final int CONNECTION_TYPE_DOWNLOAD = 2;
    static final int BOOST_CONNECTIONS_COUNT = 8;
    private static final int LARGE_CHUNK_THRESHOLD = 128 * 1024;

    public static volatile boolean isEnable = false;

    static int chunkSizeForMode(int mode) {
        return mode == MODE_ULTRA ? (1024 * 1024) : (1024 * 512);
    }

    static int maxRequestsForMode(int mode) {
        return mode == MODE_ULTRA ? 12 : 8;
    }

    static int computeMaxCdnParts(int downloadChunkSizeBig) {
        if (downloadChunkSizeBig <= 0) return 0;
        return (int) (MAX_FILE_SIZE_BYTES / downloadChunkSizeBig);
    }

    static int stripByteBudgetFlag(int flags, int connectionType, int mode) {
        if (mode <= MODE_OFF) return flags;
        if ((connectionType & 0xFFFF) != CONNECTION_TYPE_DOWNLOAD) return flags;
        return flags & ~FLAG_BYTE_BUDGET;
    }

    /**
     * Returns the selected download boost mode (0=Off, 1=Fast, 2=Ultra).
     */
    public static int getMode() {
        if (ConfigManager.downloadSpeed == null) {
            return MODE_OFF;
        }
        int mode = ConfigPreferences.getInt(Keys.DownloadSpeed + "Int");
        if (mode < MODE_OFF) return MODE_OFF;
        if (mode > MODE_ULTRA) return MODE_ULTRA;
        return mode;
    }

    private static void applyParamsPolicy(FileLoadOperation op, int mode) {
        if (mode <= MODE_OFF || op.isStory() || op.isForceSmallChunk()) return;
        int chunk = chunkSizeForMode(mode);
        int maxRequests = maxRequestsForMode(mode);
        op.setDownloadChunkSizeBig(chunk);
        op.setMaxDownloadRequests(maxRequests);
        op.setMaxDownloadRequestsBig(maxRequests);
        op.setMaxCdnParts(computeMaxCdnParts(chunk));
        op.setDownloadConnectionsCount(BOOST_CONNECTIONS_COUNT);
        op.setCurrentMaxDownloadRequests(maxRequests);
        op.setUseDownloadByteBudget(false);
    }

    private static void applyBudgetPolicy(FileLoadOperation op, int mode) {
        if (mode <= MODE_OFF || op.isStory() || op.isForceSmallChunk()) return;
        int maxRequests = maxRequestsForMode(mode);
        op.setUseDownloadByteBudget(false);
        int chunk = op.getCurrentDownloadChunkSize();
        if (chunk == 0 || chunk >= LARGE_CHUNK_THRESHOLD) {
            op.setDownloadConnectionsCount(BOOST_CONNECTIONS_COUNT);
        }
        if (chunk == 0 || op.getCurrentMaxDownloadRequests() < maxRequests) {
            op.setCurrentMaxDownloadRequests(maxRequests);
        }
    }

    private static Method resolveZeroArgMethod(Class<?> opCls, String mappedKey, String fallbackName) {
        String mapped = Obfuscate.getMethodName("FileLoadOperation", mappedKey);
        Method target = (mapped != null && !mapped.isEmpty())
                ? ReflectHelper.findMethodExactIfExists(opCls, mapped)
                : null;
        if (target == null && !fallbackName.equals(mapped)) {
            target = ReflectHelper.findMethodExactIfExists(opCls, fallbackName);
        }
        return target;
    }

    public static synchronized void init() {
        if (isEnable) return;
        try {
            Class<?> opCls = ClassLoad.getClass(ClassNames.FILE_LOAD_OPERATION);
            if (opCls == null) return;

            Method updateParams = resolveZeroArgMethod(opCls, "updateParams", "updateParams");
            if (updateParams == null) return;

            XposedCompat.hookMethod(updateParams, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    int mode = getMode();
                    if (mode <= MODE_OFF) return;
                    applyParamsPolicy(new FileLoadOperation(param.thisObject), mode);
                }
            });

            Method updateBudget = resolveZeroArgMethod(opCls, "updateDownloadByteBudget", "updateDownloadByteBudget");
            if (updateBudget != null) {
                XposedCompat.hookMethod(updateBudget, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (param.thisObject == null) return;
                        int mode = getMode();
                        if (mode <= MODE_OFF) return;
                        applyBudgetPolicy(new FileLoadOperation(param.thisObject), mode);
                    }
                });
            }

            OutgoingRpcPipeline.register("DownloadSpeed", OutgoingRpcPipeline.PRIORITY_DOWNLOAD_SPEED, ctx -> {
                int mode = getMode();
                if (mode <= MODE_OFF || ctx.args == null || ctx.args.length < 8) return;
                Object flagsObj = ctx.args[5];
                Object connObj = ctx.args[7];
                if (!(flagsObj instanceof Integer) || !(connObj instanceof Integer)) return;
                int origFlags = (Integer) flagsObj;
                int stripped = stripByteBudgetFlag(origFlags, (Integer) connObj, mode);
                if (stripped != origFlags) {
                    ctx.args[5] = stripped;
                }
            });

            isEnable = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

}
