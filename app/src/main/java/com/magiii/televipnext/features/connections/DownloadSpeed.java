package com.magiii.televipnext.features.connections;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.FileLoadOperation;

public class DownloadSpeed {

    public static final int MODE_OFF = 0;
    public static final int MODE_FAST = 1;
    public static final int MODE_ULTRA = 2;
    static final long MAX_FILE_SIZE_BYTES = 1024L * 1024L * 4000L;

    public static boolean isEnable = false;

    static int computeMaxCdnParts(int downloadChunkSizeBig) {
        if (downloadChunkSizeBig <= 0) return 0;
        return (int) (MAX_FILE_SIZE_BYTES / downloadChunkSizeBig);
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

    public static void init() {
        try {
            if (!isEnable) {
                isEnable = true;

                if (ClassLoad.getClass(ClassNames.FILE_LOAD_OPERATION) != null) {
                    HMethod.hookMethod(ClassLoad.getClass(ClassNames.FILE_LOAD_OPERATION), Obfuscate.getMethodName("FileLoadOperation", "updateParams"), new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            int mode = getMode();
                            if (mode <= MODE_OFF) return;

                            FileLoadOperation fileLoadOperation = new FileLoadOperation(param.thisObject);

                            int downloadChunkSizeBig = (mode == MODE_ULTRA) ? (1024 * 1024) : (1024 * 512);
                            int maxDownloadRequests = (mode == MODE_ULTRA) ? 12 : 8;
                            int maxCdnParts = computeMaxCdnParts(downloadChunkSizeBig);

                            fileLoadOperation.setDownloadChunkSizeBig(downloadChunkSizeBig);
                            fileLoadOperation.setMaxDownloadRequests(maxDownloadRequests);
                            fileLoadOperation.setMaxDownloadRequestsBig(maxDownloadRequests);
                            fileLoadOperation.setMaxCdnParts(maxCdnParts);
                        }
                    });
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

}
