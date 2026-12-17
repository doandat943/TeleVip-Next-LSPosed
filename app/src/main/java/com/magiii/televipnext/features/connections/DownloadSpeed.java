package com.magiii.televipnext.features.connections;

import com.magiii.televipnext.Class.ClassLoad;
import com.magiii.televipnext.Class.ClassNames;
import com.magiii.televipnext.Configs.ConfigManager;
import com.magiii.televipnext.Configs.ConfigPreferences;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.ArgsResolver;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.virtuals.messenger.FileLoadOperation;
import com.magiii.televipnext.xposed.ReflectHelper;

public class DownloadSpeed {

    public static final int MODE_OFF = 0;
    public static final int MODE_FAST = 1;
    public static final int MODE_ULTRA = 2;

    private static final int FLAG_BYTE_BUDGET = 262144;

    public static boolean isEnable = false;

    /**
     * Returns the selected download boost mode (0=Off, 1=Fast, 2=Ultra).
     */
    public static int getMode() {
        if (ConfigManager.downloadSpeed == null || ConfigManager.downloadSpeed.isNativeBuiltIn()) {
            return MODE_OFF;
        }
        int mode = ConfigPreferences.getInt(Keys.DownloadSpeed + "Int");
        if (mode < MODE_OFF) return MODE_OFF;
        if (mode > MODE_ULTRA) return MODE_ULTRA;
        return mode;
    }

    private static int chunkSizeForMode(int mode) {
        return mode == MODE_ULTRA ? (1024 * 1024) : (1024 * 512);
    }

    private static int maxRequestsForMode(int mode) {
        return mode == MODE_ULTRA ? 12 : 8;
    }

    private static void applyParamsPolicy(FileLoadOperation op, int mode) {
        if (mode <= MODE_OFF || op.isStory() || op.isForceSmallChunk()) return;
        int chunk = chunkSizeForMode(mode);
        int maxRequests = maxRequestsForMode(mode);
        int maxCdnParts = (int) ((1024L * 1024L * 2000L) / chunk);
        op.setDownloadChunkSizeBig(chunk);
        op.setMaxDownloadRequests(maxRequests);
        op.setMaxDownloadRequestsBig(maxRequests);
        op.setMaxCdnParts(maxCdnParts);
        op.setDownloadConnectionsCount(8);
        op.setCurrentMaxDownloadRequests(maxRequests);
        op.setUseDownloadByteBudget(false);
    }

    private static void applyBudgetPolicy(FileLoadOperation op, int mode) {
        if (mode <= MODE_OFF || op.isStory() || op.isForceSmallChunk()) return;
        int maxRequests = maxRequestsForMode(mode);
        op.setUseDownloadByteBudget(false);
        int chunk = op.getCurrentDownloadChunkSize();
        if (chunk == 0 || chunk >= 131072) {
            op.setDownloadConnectionsCount(8);
        }
        if (chunk == 0 || op.getCurrentMaxDownloadRequests() < maxRequests) {
            op.setCurrentMaxDownloadRequests(maxRequests);
        }
    }

    public static void init() {
        try {
            if (!isEnable) {
                isEnable = true;

                Class<?> fileLoadClass = ClassLoad.getClass(ClassNames.FILE_LOAD_OPERATION);
                if (fileLoadClass != null) {
                    HMethod.hookMethod(fileLoadClass, Obfuscate.getMethodName("FileLoadOperation", "updateParams"), new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            int mode = getMode();
                            if (mode <= MODE_OFF) return;
                            applyParamsPolicy(new FileLoadOperation(param.thisObject), mode);
                        }
                    });

                    String budgetMethod = Obfuscate.getMethodName("FileLoadOperation", "updateDownloadByteBudget");
                    if (ReflectHelper.findMethodExactIfExists(fileLoadClass, budgetMethod) != null) {
                        HMethod.hookMethod(fileLoadClass, budgetMethod, new BaseMethodHook() {
                            @Override
                            protected void afterMethod(MethodHookParam param) {
                                int mode = getMode();
                                if (mode <= MODE_OFF) return;
                                applyBudgetPolicy(new FileLoadOperation(param.thisObject), mode);
                            }
                        });
                    }
                }

                Class<?> cmClass = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER);
                Class<?> tlObjectClass = ClassLoad.getClass(ClassNames.TL_OBJECT);
                Class<?> requestDelegateClass = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE);
                Class<?> timestampClass = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE_TIMESTAMP);
                Class<?> quickAckClass = ClassLoad.getClass(ClassNames.QUICK_ACK_DELEGATE);
                Class<?> writeSocketClass = ClassLoad.getClass(ClassNames.WRITE_TO_SOCKET_DELEGATE);
                if (cmClass != null && tlObjectClass != null && requestDelegateClass != null) {
                    Class<?>[] expectedTypes = new Class[]{
                            tlObjectClass, requestDelegateClass, timestampClass, quickAckClass, writeSocketClass,
                            int.class, int.class, int.class, boolean.class, int.class
                    };
                    Object[] paramsAndHook = ArgsResolver.merge("sendRequestInternal", expectedTypes, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (getMode() <= MODE_OFF || param.args == null || param.args.length < 10) return;
                            Object connection = param.args[7];
                            Object flagsValue = param.args[5];
                            if (!(connection instanceof Integer) || !(flagsValue instanceof Integer)) return;
                            if ((((Integer) connection) & 0xFFFF) != 2) return;
                            param.args[5] = ((Integer) flagsValue) & ~FLAG_BYTE_BUDGET;
                        }
                    });
                    if (paramsAndHook != null) {
                        HMethod.hookMethod(
                                cmClass,
                                Obfuscate.getMethodName("ConnectionsManager", "sendRequestInternal"),
                                paramsAndHook
                        );
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

}
