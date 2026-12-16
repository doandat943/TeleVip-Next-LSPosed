package com.magiii.televipnext.features.media;

import android.app.Activity;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.telegram.virtuals.ui.PhotoViewer;

import java.io.File;

public class SecretMediaViewerHooks {

    private static volatile boolean isEnable = false;
    private static final Object INIT_LOCK = new Object();

    public static void openMedia() {
        if (isEnable) return;
        synchronized (INIT_LOCK) {
            if (isEnable) return;
            try {
                Class<?> secretViewerClass = ClassLoad.getClass(ClassNames.SECRET_MEDIA_VIEWER);
                if (secretViewerClass == null) return;

                String openMediaMethod = Obfuscate.getMethodName("SecretMediaViewer", "openMedia");
                if (openMediaMethod == null || openMediaMethod.isEmpty()) return;
                XposedCompat.hookAllMethods(secretViewerClass, openMediaMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length < 2 || param.args[0] == null) return;

                        boolean secretMediaSave = ConfigManager.secretMediaSave != null && ConfigManager.secretMediaSave.isEnable();
                        boolean preventMedia = KeepDisappearingMedia.shouldBlockLocalDestruction(
                                KeepDisappearingMedia.isPreventMediaEnabled(),
                                KeepDisappearingMedia.isReportViewedKeepLocalEnabled());
                        if (preventMedia && !secretMediaSave) {
                            if (param.args.length >= 3) param.args[2] = null;
                            if (param.args.length >= 4) param.args[3] = null;

                            prepareSecretMediaForViewing(new MessageObject(param.args[0]), false);
                        }

                        if (secretMediaSave && param.args[1] != null) {
                            MessageObject messageObject = new MessageObject(param.args[0]);
                            prepareSecretMediaForViewing(messageObject, true);

                            PhotoViewer.PhotoViewerProvider provider = new PhotoViewer.PhotoViewerProvider(param.args[1]);
                            PhotoViewer pv = PhotoViewer.getInstance();
                            Activity act = Utils.getCurrentActivity();
                            if (act != null) {
                                try {
                                    pv.setParentActivity(act);
                                } catch (Throwable ignored) {}
                            }
                            pv.openPhoto(messageObject, messageObject.getDialogId(), 0L, 0L, provider, false);
                            param.setResult(null);
                        }
                    }
                });
                isEnable = true;
            } catch (Throwable e) {
                Logger.e(e);
            }
        }
    }

    private static void prepareSecretMediaForViewing(MessageObject messageObject, boolean clearTtlNow) {
        if (messageObject == null || messageObject.getMessageObject() == null) return;
        TLRPC.Message messageOwner = messageObject.getMessageOwner();
        if (messageOwner == null || messageOwner.get_Message() == null) return;
        Object rawMsg = messageOwner.get_Message();
        int account = UserConfig.getSelectedAccount();
        File known = SecretMediaSave.rememberCachedFile(account, rawMsg);
        if (SecretMediaSave.hasSecretTtl(rawMsg)) {
            long dialogId = messageObject.getDialogId();
            int ttlSec = SecretMediaSave.extractSecretTtlSeconds(rawMsg);
            SecretMediaMarkViewed.trackSecretMedia(account, dialogId, messageOwner.getId());
            SecretMediaSave.archiveSecretMediaToVaultAsync(account, dialogId, rawMsg, known, ttlSec);
        }
        if (clearTtlNow) {
            SecretMediaSave.clearSecretTtl(rawMsg, true, true);
        }
    }

}
