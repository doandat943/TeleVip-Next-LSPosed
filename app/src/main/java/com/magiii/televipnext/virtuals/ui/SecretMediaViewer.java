package com.magiii.televipnext.virtuals.ui;

import android.app.Activity;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.media.SecretMediaMarkViewed;
import com.magiii.televipnext.features.media.SecretMediaSave;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.MessageObject;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.XposedCompat;

public class SecretMediaViewer {

    private static boolean isEnable = false;

    public static void openMedia() {
        try {
            if (!isEnable) {
                isEnable = true;

                Class<?> secretViewerClass = ClassLoad.getClass(ClassNames.SECRET_MEDIA_VIEWER);
                if (secretViewerClass == null) return;

                String openMediaMethod = Obfuscate.getMethodName("SecretMediaViewer", "openMedia");
                XposedCompat.hookAllMethods(secretViewerClass, openMediaMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length < 2 || param.args[0] == null) return;

                        boolean secretMediaSave = ConfigManager.secretMediaSave != null && ConfigManager.secretMediaSave.isEnable();
                        boolean preventMedia = ConfigManager.preventMedia != null && ConfigManager.preventMedia.isEnable();
                        if (preventMedia && !secretMediaSave) {
                            if (param.args.length >= 3) param.args[2] = null;
                            if (param.args.length >= 4) param.args[3] = null;

                            MessageObject messageObject = new MessageObject(param.args[0]);
                            if (messageObject.getMessageObject() != null) {
                                TLRPC.Message messageOwner = messageObject.getMessageOwner();
                                if (messageOwner != null && messageOwner.get_Message() != null) {
                                    Object rawMsg = messageOwner.get_Message();
                                    int account = UserConfig.getSelectedAccount();
                                    SecretMediaSave.rememberCachedFile(account, rawMsg);
                                    if (SecretMediaSave.hasSecretTtl(rawMsg)) {
                                        SecretMediaMarkViewed.trackSecretMedia(account, messageObject.getDialogId(), messageOwner.getId());
                                    }
                                    SecretMediaSave.clearSecretTtl(rawMsg, true, true);
                                }
                            }
                        }

                        if (secretMediaSave && param.args[1] != null) {
                            MessageObject messageObject = new MessageObject(param.args[0]);
                            TLRPC.Message messageOwner = messageObject.getMessageOwner();
                            if (messageOwner != null && messageOwner.get_Message() != null) {
                                Object rawMsg = messageOwner.get_Message();
                                int account = UserConfig.getSelectedAccount();
                                SecretMediaSave.rememberCachedFile(account, rawMsg);
                                if (SecretMediaSave.hasSecretTtl(rawMsg)) {
                                    SecretMediaMarkViewed.trackSecretMedia(account, messageObject.getDialogId(), messageOwner.getId());
                                }
                                SecretMediaSave.clearSecretTtl(rawMsg, true, true);
                            }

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
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

}
