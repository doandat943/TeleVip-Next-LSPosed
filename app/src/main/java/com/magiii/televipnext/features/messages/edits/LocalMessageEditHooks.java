package com.magiii.televipnext.features.messages.edits;

import android.app.Activity;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.EditText;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Client-side Local Message Edit hooks &amp; editor dialog.
 * <p>
 * Applies locally edited message text non-destructively in {@code MessageObject.<init>} (preserving
 * the untouched server text &amp; entities in memory for instant restore), never touches Telegram's
 * server or SQLite {@code messages_v2}, and pairs unconditionally with a visible "Local" badge in
 * {@link MessageTimeModifier}.
 */
public final class LocalMessageEditHooks {

    public static final int OPTION_LOCAL_EDIT = 8353926;

    private static final class OriginalSnapshot {
        final String message;
        final Object entities;

        OriginalSnapshot(String message, Object entities) {
            this.message = message != null ? message : "";
            this.entities = entities;
        }
    }

    private static volatile boolean initialized = false;
    private static final Map<Object, OriginalSnapshot> ORIGINAL_SNAPSHOTS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile Method cachedApplyNewText1;
    private static volatile Method cachedApplyNewText2;
    private static volatile Method cachedGenerateLayout;
    private static volatile Method cachedGenerateCaption;
    private static volatile boolean moMethodsScanned = false;

    private LocalMessageEditHooks() {}

    public static boolean isEnabled() {
        return ConfigManager.localMessageEdit != null && ConfigManager.localMessageEdit.isEnable();
    }

    public static void init() {
        if (initialized) return;
        synchronized (LocalMessageEditHooks.class) {
            if (initialized) return;
            try {
                Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
                Class<?> tlMsgCls = ClassLoad.getClass(ClassNames.MESSAGE, Utils.classLoader, false);
                if (msgObjCls == null || tlMsgCls == null) return;

                BaseMethodHook hook = new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!isEnabled() || !LocalMessageEditsStore.hasAny() || param.args == null) {
                            return;
                        }
                        Object tlMsg = null;
                        int account = -1;
                        for (Object arg : param.args) {
                            if (account < 0 && arg instanceof Integer) {
                                account = (Integer) arg;
                            } else if (tlMsg == null && arg != null && tlMsgCls.isInstance(arg)) {
                                tlMsg = arg;
                            }
                        }
                        if (tlMsg == null) return;
                        if (account < 0) {
                            try {
                                account = UserConfig.getSelectedAccount();
                            } catch (Throwable ignored) {
                                account = 0;
                            }
                        }
                        applyStoredEditToTlMessage(account, tlMsg);
                    }
                };

                Constructor<?>[] ctors = msgObjCls.getDeclaredConstructors();
                for (Constructor<?> ctor : ctors) {
                    HMethod.hookConstructor(ctor, hook);
                }
                if (ctors.length > 0) {
                    initialized = true;
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public static boolean isAvailableForMessage(Object rawMsgObj, int account, long dialogId, int msgId) {
        if (!isEnabled() || rawMsgObj == null || dialogId == 0L || msgId <= 0) {
            return false;
        }
        if (ShowDeletedMessages.isDeletedMessage(rawMsgObj)) {
            return false;
        }
        if (LocalMessageEditsStore.hasEdit(account, dialogId, msgId)) {
            return true;
        }
        String text = MessageObject.extractText(rawMsgObj);
        return !TextUtils.isEmpty(text);
    }

    public static void openLocalEditDialog(
            Object chatFrag, Object rawMsgObj, int account, long dialogId) {
        if (rawMsgObj == null || dialogId == 0L) return;
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        Object tlMsg = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (tlMsg == null) return;
        int msgId = MappedReflect.getInt(tlMsg, "TLRPC$Message", "id", 0);
        if (msgId <= 0) return;

        LocalMessageEditsStore.Entry existing = LocalMessageEditsStore.get(account, dialogId, msgId);
        String currentText = MessageObject.extractText(rawMsgObj);

        EditText input = UiDialog.createEditText(
                activity,
                Translator.get(Keys.LocalEditInputHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setSingleLine(false);
        input.setMinLines(2);
        input.setMaxLines(6);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(LocalMessageEditsStore.MAX_TEXT_LENGTH)});
        input.setText(currentText);
        input.setSelection(currentText.length());

        UiDialog.Builder builder = new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.LocalEditAction))
                .setMessage(Translator.get(Keys.LocalEditDialogNote))
                .setView(input)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    String editedRaw = input.getText() != null ? input.getText().toString() : "";
                    if (editedRaw.trim().isEmpty()) {
                        AndroidHelpers.showToast(activity, Translator.get(Keys.LocalEditEmptyToast));
                        return;
                    }
                    String edited = LocalMessageEditsStore.sanitizeText(editedRaw);
                    if (existing != null && edited.equals(existing.originalText)) {
                        LocalMessageEditsStore.removeEdit(account, dialogId, msgId);
                        OriginalSnapshot snap = ORIGINAL_SNAPSHOTS.remove(tlMsg);
                        Object restoredEntities = snap != null ? snap.entities : new ArrayList<>();
                        applyTextToLiveMessageObject(rawMsgObj, tlMsg, existing.originalText, restoredEntities);
                        MessageTimeModifier.refreshVisibleLocalEditCell(account, dialogId, msgId);
                        notifyDialogsReloadSafe(account);
                        AndroidHelpers.showToast(activity, Translator.get(Keys.LocalEditRestoredToast));
                        return;
                    }
                    captureOriginalSnapshotIfAbsent(tlMsg, existing != null ? existing.originalText : currentText);
                    LocalMessageEditsStore.Entry saved = LocalMessageEditsStore.putEdit(
                            account, dialogId, msgId, edited, currentText, System.currentTimeMillis());
                    if (saved != null) {
                        applyTextToLiveMessageObject(rawMsgObj, tlMsg, saved.editedText, new ArrayList<>());
                        MessageTimeModifier.refreshVisibleLocalEditCell(account, dialogId, msgId);
                        notifyDialogsReloadSafe(account);
                        AndroidHelpers.showToast(activity, Translator.get(Keys.LocalEditSavedToast));
                    }
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null);

        if (existing != null) {
            builder.setNeutralButton(Translator.get(Keys.LocalEditRestore), () -> {
                LocalMessageEditsStore.Entry removed = LocalMessageEditsStore.removeEdit(account, dialogId, msgId);
                OriginalSnapshot snap = ORIGINAL_SNAPSHOTS.remove(tlMsg);
                String restoredText = snap != null ? snap.message
                        : (removed != null ? removed.originalText : existing.originalText);
                Object restoredEntities = snap != null ? snap.entities : new ArrayList<>();
                applyTextToLiveMessageObject(rawMsgObj, tlMsg, restoredText, restoredEntities);
                MessageTimeModifier.refreshVisibleLocalEditCell(account, dialogId, msgId);
                notifyDialogsReloadSafe(account);
                AndroidHelpers.showToast(activity, Translator.get(Keys.LocalEditRestoredToast));
            });
        }
        builder.show();
    }

    /**
     * Re-applies or restores local edits on all currently attached visible chat bubbles when the
     * user toggles {@link Keys#LocalMessageEdit} live in Settings.
     */
    public static void refreshLiveViews() {
        final boolean enabled = isEnabled();
        MainThread.post(() -> {
            MessageTimeModifier.syncAllVisibleLocalEditCells(enabled);
            try {
                notifyDialogsReloadSafe(UserConfig.getSelectedAccount());
            } catch (Throwable ignored) {}
        });
    }

    /**
     * Called by {@link MessageTimeModifier} on each visible cell during live toggle refresh to
     * apply or restore the backing {@code MessageObject} text before rebinding.
     *
     * @return {@code true} if the message object was updated and needs cell rebind
     */
    public static boolean syncLiveMessageObjectForToggle(Object rawMsgObj, int account, boolean enabled) {
        if (rawMsgObj == null) return false;
        Object tlMsg = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (tlMsg == null) return false;
        int msgId = MappedReflect.getInt(tlMsg, "TLRPC$Message", "id", 0);
        if (msgId <= 0) return false;
        long dialogId = MessageObject.resolveDialogId(rawMsgObj, tlMsg);
        if (dialogId == 0L) return false;

        LocalMessageEditsStore.Entry entry = LocalMessageEditsStore.get(account, dialogId, msgId);
        if (entry == null) {
            return false;
        }
        if (enabled) {
            captureOriginalSnapshotIfAbsent(tlMsg, entry.originalText);
            applyTextToLiveMessageObject(rawMsgObj, tlMsg, entry.editedText, new ArrayList<>());
        } else {
            OriginalSnapshot snap = ORIGINAL_SNAPSHOTS.get(tlMsg);
            String origText = snap != null ? snap.message : entry.originalText;
            Object origEntities = snap != null ? snap.entities : new ArrayList<>();
            applyTextToLiveMessageObject(rawMsgObj, tlMsg, origText, origEntities);
        }
        return true;
    }

    private static void applyStoredEditToTlMessage(int account, Object tlMsg) {
        if (tlMsg == null) return;
        try {
            int msgId = MappedReflect.getInt(tlMsg, "TLRPC$Message", "id", 0);
            if (msgId <= 0) return;
            long dialogId = MessageObject.getDialogId(new TLRPC.Message(tlMsg));
            if (dialogId == 0L) {
                dialogId = MessageObject.resolveDialogId(null, tlMsg);
            }
            if (dialogId == 0L || !LocalMessageEditsStore.hasEditsInDialog(account, dialogId)) {
                return;
            }
            LocalMessageEditsStore.Entry entry = LocalMessageEditsStore.get(account, dialogId, msgId);
            if (entry == null) return;

            synchronized (tlMsg) {
                captureOriginalSnapshotIfAbsent(tlMsg, entry.originalText);
                MappedReflect.setObject(tlMsg, "TLRPC$Message", "message", entry.editedText);
                MappedReflect.setObject(tlMsg, "TLRPC$Message", "entities", new ArrayList<>());
            }
        } catch (Throwable ignored) {}
    }

    private static void captureOriginalSnapshotIfAbsent(Object tlMsg, String fallbackOriginal) {
        if (tlMsg == null) return;
        synchronized (ORIGINAL_SNAPSHOTS) {
            if (ORIGINAL_SNAPSHOTS.containsKey(tlMsg)) return;
            String curMsg = MappedReflect.getString(tlMsg, "TLRPC$Message", "message");
            Object curEntities = MappedReflect.getObject(tlMsg, "TLRPC$Message", "entities");
            Object entitiesCopy = (curEntities instanceof ArrayList<?>)
                    ? new ArrayList<>((ArrayList<?>) curEntities) : curEntities;
            ORIGINAL_SNAPSHOTS.put(tlMsg, new OriginalSnapshot(
                    curMsg != null ? curMsg : fallbackOriginal, entitiesCopy));
        }
    }

    static void applyTextToLiveMessageObject(
            Object rawMsgObj, Object tlMsg, String newText, Object newEntities) {
        if (rawMsgObj == null || tlMsg == null) return;
        String safeText = newText != null ? newText : "";
        try {
            synchronized (tlMsg) {
                MappedReflect.setObject(tlMsg, "TLRPC$Message", "message", safeText);
                if (newEntities != null) {
                    MappedReflect.setObject(tlMsg, "TLRPC$Message", "entities", newEntities);
                }
            }

            ensureMoMethodsScanned(rawMsgObj.getClass());
            Object existingCaption = MappedReflect.getObject(rawMsgObj, "MessageObject", "caption");
            boolean isCaptionMessage = existingCaption != null;

            if (isCaptionMessage) {
                MappedReflect.setObject(rawMsgObj, "MessageObject", "caption", null);
                if (cachedGenerateCaption != null) {
                    try {
                        cachedGenerateCaption.invoke(rawMsgObj);
                    } catch (Throwable ignored) {}
                }
                if (MappedReflect.getObject(rawMsgObj, "MessageObject", "caption") == null) {
                    MappedReflect.setObject(rawMsgObj, "MessageObject", "caption", new SpannableStringBuilder(safeText));
                }
            } else {
                boolean applied = false;
                if (cachedApplyNewText1 != null) {
                    try {
                        cachedApplyNewText1.invoke(rawMsgObj, safeText);
                        applied = true;
                    } catch (Throwable ignored) {}
                } else if (cachedApplyNewText2 != null) {
                    try {
                        cachedApplyNewText2.invoke(rawMsgObj, safeText, null);
                        applied = true;
                    } catch (Throwable ignored) {}
                }
                if (!applied) {
                    MappedReflect.setObject(rawMsgObj, "MessageObject", "messageText", new SpannableStringBuilder(safeText));
                    if (cachedGenerateLayout != null) {
                        try {
                            cachedGenerateLayout.invoke(rawMsgObj, new Object[]{null});
                        } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void ensureMoMethodsScanned(Class<?> moCls) {
        if (moMethodsScanned || moCls == null) return;
        synchronized (LocalMessageEditHooks.class) {
            if (moMethodsScanned) return;
            moMethodsScanned = true;

            String applyName = Obfuscate.getMethodName("MessageObject", "applyNewText");
            for (String candidate : new String[]{applyName, "applyNewText"}) {
                if (candidate == null || candidate.isEmpty()) continue;
                if (cachedApplyNewText1 == null) {
                    Method m1 = ReflectHelper.findMethodExactIfExists(moCls, candidate, CharSequence.class);
                    if (m1 != null && !Modifier.isStatic(m1.getModifiers())) {
                        m1.setAccessible(true);
                        cachedApplyNewText1 = m1;
                    }
                }
                if (cachedApplyNewText2 == null) {
                    Method m2 = ReflectHelper.findMethodExactIfExists(moCls, candidate, CharSequence.class, String.class);
                    if (m2 != null && !Modifier.isStatic(m2.getModifiers())) {
                        m2.setAccessible(true);
                        cachedApplyNewText2 = m2;
                    }
                }
            }

            String genName = Obfuscate.getMethodName("MessageObject", "generateLayout");
            Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
            if (userCls != null) {
                for (String candidate : new String[]{genName, "generateLayout"}) {
                    if (candidate == null || candidate.isEmpty()) continue;
                    Method mg = ReflectHelper.findMethodExactIfExists(moCls, candidate, userCls);
                    if (mg != null && !Modifier.isStatic(mg.getModifiers())) {
                        mg.setAccessible(true);
                        cachedGenerateLayout = mg;
                        break;
                    }
                }
            }

            Method capM = ReflectHelper.findMethodExactIfExists(moCls, "generateCaption");
            if (capM != null && !Modifier.isStatic(capM.getModifiers())) {
                capM.setAccessible(true);
                cachedGenerateCaption = capM;
            }
        }
    }

    private static void notifyDialogsReloadSafe(int account) {
        try {
            NotificationCenter.postDialogsNeedReload(account);
        } catch (Throwable ignored) {}
    }
}
