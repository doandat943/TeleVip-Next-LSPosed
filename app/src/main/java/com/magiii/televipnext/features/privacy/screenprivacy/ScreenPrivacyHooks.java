package com.magiii.televipnext.features.privacy.screenprivacy;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.privacy.screenprivacy.ScreenPrivacyLayoutFactory.TextRole;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Lazy draw-time hooks for Screen Privacy Mode (RAM-only toggle from {@code Dialogs ⋮}).
 * Swaps {@code StaticLayout} / {@code Layout} fields and intercepts avatar/media draws
 * during {@code onDraw} and restores originals in {@code afterMethod} without mutating
 * any underlying Telegram data objects.
 */
public final class ScreenPrivacyHooks {

    private static final String EXTRA_FIELD_RESTORES = "tv_sp_restores";
    private static final String EXTRA_ARRAY_RESTORES = "tv_sp_arr_restores";
    private static final String EXTRA_ATOMIC_RESTORES = "tv_sp_atomic_restores";

    private static final class FieldRestore {
        final Object target;
        final Field field;
        final Object original;

        FieldRestore(Object target, Field field, Object original) {
            this.target = target;
            this.field = field;
            this.original = original;
        }
    }

    private static final class ArrayElementRestore {
        final StaticLayout[] array;
        final int index;
        final StaticLayout original;

        ArrayElementRestore(StaticLayout[] array, int index, StaticLayout original) {
            this.array = array;
            this.index = index;
            this.original = original;
        }
    }

    private static final class AtomicRefRestore {
        final AtomicReference<Object> ref;
        final Object original;

        AtomicRefRestore(AtomicReference<Object> ref, Object original) {
            this.ref = ref;
            this.original = original;
        }
    }

    private static final class AvatarTag {
        final long entityId;
        final boolean isGroup;
        final boolean isChannel;
        final boolean isBot;

        AvatarTag(long entityId, boolean isGroup, boolean isChannel, boolean isBot) {
            this.entityId = entityId;
            this.isGroup = isGroup;
            this.isChannel = isChannel;
            this.isBot = isBot;
        }
    }

    private static final class BlockMeta {
        final Field staticLayoutField;
        final Field atomicRefField;

        BlockMeta(Field staticLayoutField, Field atomicRefField) {
            this.staticLayoutField = staticLayoutField;
            this.atomicRefField = atomicRefField;
        }
    }

    private static volatile boolean hooksInstalled = false;
    private static volatile boolean drawMessageTextHooked = false;

    private static volatile Class<?> dialogCellClass;
    private static volatile Class<?> chatMessageCellClass;
    private static volatile Class<?> avatarDrawableClass;
    private static volatile Class<?> simpleTextViewClass;
    private static volatile Class<?> actionBarClass;
    private static volatile Class<?> textDetailCellClass;
    private static volatile Class<?> chatActionCellClass;
    private static volatile Class<?> aboutLinkCellClass;
    private static volatile Class<?> userCellClass;
    private static volatile Class<?> fragmentContextViewClass;
    private static volatile Class<?> chatEnterViewClass;
    private static volatile Class<?> stickerAttrClass;
    private static volatile Class<?> imageReceiverClass;

    private static volatile Field[] dialogCellLayoutFields = new Field[0];
    private static volatile Field[] dialogCellImageReceiverFields = new Field[0];
    private static volatile Method dialogCellGetIdMethod;
    private static volatile Field[] chatMsgCellLayoutFields = new Field[0];
    private static volatile Field[] chatMsgCellLayoutArrayFields = new Field[0];
    private static volatile Field[] chatActionCellLayoutFields = new Field[0];
    private static volatile Field[] aboutLinkCellLayoutFields = new Field[0];
    private static volatile Field[] aboutLinkCellLayoutArrayFields = new Field[0];
    private static volatile Field chatMsgCellForwardedNameField;
    private static volatile Method chatMsgCellGetAvatarMethod;
    private static volatile Method chatMsgCellGetMsgMethod;
    private static volatile Field[] simpleTvLayoutFields = new Field[0];
    private static volatile Method simpleTvGetTextMethod;
    private static volatile Field textDetailTextViewField;
    private static volatile Method profileNeedLayoutMethod;
    private static volatile Field[] imageReceiverDrawableFields = new Field[0];
    private static volatile Field[] imageReceiverBitmapFields = new Field[0];
    private static volatile Field irImageXField;
    private static volatile Field irImageYField;
    private static volatile Field irImageWField;
    private static volatile Field irImageHField;
    private static volatile Field irRoundRadiusField;
    private static volatile Field avatarDrawableLayoutField;

    private static final ConcurrentHashMap<Class<?>, Field> MSG_BLOCKS_LIST_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, BlockMeta> BLOCK_META_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Boolean> BACKUP_IMAGE_VIEW_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Method> VIEW_GET_TEXT_METHOD_CACHE =
            new ConcurrentHashMap<>();
    private static final Field MISSING_FIELD_SENTINEL = initMissingFieldSentinel();
    private static final Method MISSING_METHOD_SENTINEL = initMissingMethodSentinel();

    private static final Map<Object, AvatarTag> AVATAR_TAGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<View> EXPLICIT_ENTITY_NAME_VIEWS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<Object> ACTIVE_PROFILE_ACTIVITIES =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Map<View, Float> PROFILE_NAME_ORIG_TX =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Float> PROFILE_NAME_APPLIED_SHIFT =
            Collections.synchronizedMap(new WeakHashMap<>());

    private ScreenPrivacyHooks() {}

    private static Field initMissingFieldSentinel() {
        try {
            return ScreenPrivacyHooks.class.getDeclaredField("hooksInstalled");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method initMissingMethodSentinel() {
        try {
            return Object.class.getMethod("hashCode");
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void toggleFromMainMenu() {
        ensureHooksInstalled();
        boolean nowActive = ScreenPrivacyConfig.toggle();
        refreshLiveViews();
        MainThread.post(() -> {
            Context ctx = Utils.getCurrentActivity();
            if (ctx == null) return;
            String msg = nowActive
                    ? Translator.get(Keys.ScreenPrivacyEnabledToast, ScreenPrivacyConfig.getCurrentStyleLabel())
                    : Translator.get(Keys.ScreenPrivacyDisabledToast);
            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
        });
    }

    public static void setActiveFromSheet(boolean active) {
        ensureHooksInstalled();
        ScreenPrivacyConfig.setActive(active);
        refreshLiveViews();
    }

    public static void refreshLiveViews() {
        ScreenPrivacyConfig.bumpStyleGeneration();
        MainThread.post(() -> {
            List<Object> profiles;
            synchronized (ACTIVE_PROFILE_ACTIVITIES) {
                profiles = new ArrayList<>(ACTIVE_PROFILE_ACTIVITIES);
            }
            for (Object prof : profiles) {
                if (prof == null) continue;
                try {
                    if (profileNeedLayoutMethod != null) {
                        profileNeedLayoutMethod.invoke(prof, Boolean.FALSE);
                    }
                    adjustProfileHeaderCentering(prof);
                } catch (Throwable ignored) {}
            }
            Activity act = Utils.getCurrentActivity();
            if (act == null || act.isFinishing()) return;
            Window window = act.getWindow();
            View decor = window != null ? window.getDecorView() : null;
            if (decor != null) {
                invalidateRecursive(decor);
            }
        });
    }

    private static void invalidateRecursive(View view) {
        if (view == null) return;
        view.invalidate();
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                invalidateRecursive(vg.getChildAt(i));
            }
        }
    }

    public static void ensureHooksInstalled() {
        if (hooksInstalled) return;
        synchronized (ScreenPrivacyHooks.class) {
            if (hooksInstalled) return;
            hooksInstalled = true;
            try {
                dialogCellClass = ClassLoad.getClass(ClassNames.DIALOG_CELL, Utils.classLoader, false);
                chatMessageCellClass = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
                avatarDrawableClass = ClassLoad.getClass(ClassNames.AVATAR_DRAWABLE, Utils.classLoader, false);
                simpleTextViewClass = ClassLoad.getClass(ClassNames.SIMPLE_TEXT_VIEW, Utils.classLoader, false);
                actionBarClass = ClassLoad.getClass(ClassNames.ACTION_BAR, Utils.classLoader, false);
                chatActionCellClass = ClassLoad.getClass(ClassNames.CHAT_ACTION_CELL, Utils.classLoader, false);
                aboutLinkCellClass = ClassLoad.getClass(ClassNames.ABOUT_LINK_CELL, Utils.classLoader, false);
                userCellClass = ClassLoad.getClass(ClassNames.USER_CELL, Utils.classLoader, false);
                fragmentContextViewClass = ClassLoad.getClass(ClassNames.FRAGMENT_CONTEXT_VIEW, Utils.classLoader, false);
                imageReceiverClass = ClassLoad.getClass(ClassNames.IMAGE_RECEIVER, Utils.classLoader, false);
                stickerAttrClass = ClassLoad.getClass(
                        "org.telegram.tgnet.TLRPC$TL_documentAttributeSticker",
                        Utils.classLoader,
                        false);

                if (avatarDrawableClass != null) {
                    List<Field> adLayouts = collectNonStaticFieldsOfType(
                            avatarDrawableClass, StaticLayout.class, null);
                    if (adLayouts.size() == 1) {
                        avatarDrawableLayoutField = adLayouts.get(0);
                    }
                }

                hookDialogCell();
                hookChatMessageCell();
                hookChatActionCell();
                hookAboutLinkCell();
                hookImageReceiver();
                hookAvatarDrawable();
                hookSimpleTextView();
                hookProfileActivity();
                hookTextDetailCell();
                hookTargetedTextViews();
                hookChatActivityEnterView();
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Hook 1: DialogCell#onDraw(Canvas)
    // -------------------------------------------------------------------------

    private static void hookDialogCell() {
        if (dialogCellClass == null) return;
        Method onDraw = ReflectHelper.findMethodInHierarchy(
                dialogCellClass, "onDraw", false, Canvas.class);
        if (onDraw == null) return;

        List<Field> slFields = collectNonStaticFieldsOfType(dialogCellClass, StaticLayout.class, null);
        dialogCellLayoutFields = slFields.toArray(new Field[0]);
        Class<?> irCls = ClassLoad.getClass(ClassNames.IMAGE_RECEIVER, Utils.classLoader, false);
        if (irCls != null) {
            dialogCellImageReceiverFields = collectNonStaticFieldsOfType(dialogCellClass, irCls, null)
                    .toArray(new Field[0]);
        }
        dialogCellGetIdMethod = ReflectHelper.findMethodExactIfExists(dialogCellClass, "getDialogId");
        if (dialogCellGetIdMethod != null) {
            dialogCellGetIdMethod.setAccessible(true);
        }

        HMethod.hookMethod(onDraw, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!ScreenPrivacyConfig.isActive() || !(param.thisObject instanceof View)) return;
                ScreenPrivacyConfig.State state = ScreenPrivacyConfig.getState();
                if (!state.hideNames && !state.hideMessages) return;
                Field[] fields = dialogCellLayoutFields;
                if (fields.length == 0) return;

                long dialogId = readDialogId(param.thisObject);
                AvatarTag avatarTag = readDialogCellAvatarTag(param.thisObject);
                boolean isGroup = avatarTag != null ? avatarTag.isGroup : (dialogId < 0L);
                boolean isChannel = avatarTag != null && avatarTag.isChannel;
                boolean isBot = avatarTag != null && avatarTag.isBot;
                long seedId = avatarTag != null ? avatarTag.entityId : dialogId;
                int style = state.textStyle;

                // Pick the sensitive StaticLayout with the largest text size as ENTITY_NAME
                Field titleField = null;
                float bestSize = -1f;
                for (Field f : fields) {
                    StaticLayout sl = readStaticLayout(param.thisObject, f);
                    if (sl == null || ScreenPrivacyConfig.isNonSensitiveMetaText(sl.getText())) continue;
                    TextPaint tp = sl.getPaint();
                    float sz = tp != null ? tp.getTextSize() : 0f;
                    if (sz > bestSize) {
                        bestSize = sz;
                        titleField = f;
                    }
                }

                List<FieldRestore> restores = null;
                for (Field f : fields) {
                    boolean isTitle = (f == titleField);
                    if (isTitle ? !state.hideNames : !state.hideMessages) continue;
                    StaticLayout orig = readStaticLayout(param.thisObject, f);
                    if (orig == null || ScreenPrivacyConfig.isNonSensitiveMetaText(orig.getText())) continue;
                    TextRole role = isTitle ? TextRole.ENTITY_NAME : TextRole.PREVIEW_LINE;
                    long seed = isTitle ? seedId : (dialogId ^ (f.getName().hashCode() * 31L));
                    StaticLayout masked = ScreenPrivacyLayoutFactory.getOrBuildMaskedLayout(
                            orig, style, role, seed, isGroup, isChannel, isBot);
                    if (masked == null || masked == orig) continue;
                    if (writeField(param.thisObject, f, masked)) {
                        if (restores == null) restores = new ArrayList<>(4);
                        restores.add(new FieldRestore(param.thisObject, f, orig));
                    }
                }
                if (restores != null) {
                    param.setObjectExtra(EXTRA_FIELD_RESTORES, restores);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                restoreFields(param.getObjectExtra(EXTRA_FIELD_RESTORES));
            }
        });
    }

    // -------------------------------------------------------------------------
    // Hook 2: ChatMessageCell#onDraw(Canvas)
    // -------------------------------------------------------------------------

    private static void hookChatMessageCell() {
        if (chatMessageCellClass == null) return;
        Method onDraw = ReflectHelper.findMethodInHierarchy(
                chatMessageCellClass, "onDraw", false, Canvas.class);
        if (onDraw == null) return;

        Set<String> excluded = new HashSet<>();
        addIfNonEmpty(excluded, Obfuscate.getFieldName("ChatMessageCell", "durationLayout"));
        addIfNonEmpty(excluded, Obfuscate.getFieldName("ChatMessageCell", "videoInfoLayout"));
        addIfNonEmpty(excluded, Obfuscate.getFieldName("ChatMessageCell", "infoLayout"));
        addIfNonEmpty(excluded, Obfuscate.getFieldName("ChatMessageCell", "loadingProgressLayout"));
        addIfNonEmpty(excluded, Obfuscate.getFieldName("ChatMessageCell", "timeLayout"));

        List<Field> slFields = collectNonStaticFieldsOfType(chatMessageCellClass, StaticLayout.class, excluded);
        chatMsgCellLayoutFields = slFields.toArray(new Field[0]);
        List<Field> slArrFields = collectNonStaticFieldsOfType(chatMessageCellClass, StaticLayout[].class, excluded);
        chatMsgCellLayoutArrayFields = slArrFields.toArray(new Field[0]);

        String fwdName = Obfuscate.getFieldName("ChatMessageCell", "forwardedNameLayout");
        if (fwdName != null && !fwdName.isEmpty()) {
            chatMsgCellForwardedNameField = ReflectHelper.findFieldIfExists(chatMessageCellClass, fwdName);
            if (chatMsgCellForwardedNameField != null) {
                chatMsgCellForwardedNameField.setAccessible(true);
            }
        }
        String avatarMName = Obfuscate.getMethodName("ChatMessageCell", "getAvatarImage");
        if (avatarMName != null && !avatarMName.isEmpty()) {
            Method am = ReflectHelper.findMethodExactIfExists(chatMessageCellClass, avatarMName);
            if (am != null) {
                am.setAccessible(true);
                chatMsgCellGetAvatarMethod = am;
            }
        }
        String getMsgName = Obfuscate.getMethodName("ChatMessageCell", "getMessageObject");
        if (getMsgName != null && !getMsgName.isEmpty()) {
            Method gm = ReflectHelper.findMethodExactIfExists(chatMessageCellClass, getMsgName);
            if (gm != null) {
                gm.setAccessible(true);
                chatMsgCellGetMsgMethod = gm;
            }
        }
        if (chatMsgCellGetMsgMethod == null) {
            Method gm = ReflectHelper.findMethodExactIfExists(chatMessageCellClass, "getMessageObject");
            if (gm != null) {
                gm.setAccessible(true);
                chatMsgCellGetMsgMethod = gm;
            }
        }

        Method drawMsgTextMethod = findDrawMessageTextMethod(chatMessageCellClass);
        if (drawMsgTextMethod != null) {
            drawMessageTextHooked = true;
            HMethod.hookMethod(drawMsgTextMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!ScreenPrivacyConfig.isActive() || !(param.thisObject instanceof View)) return;
                    ScreenPrivacyConfig.State state = ScreenPrivacyConfig.getState();
                    if (!state.hideMessages) return;
                    List<?> blocks = findListArgument(param.args);
                    if (blocks == null || blocks.isEmpty()) return;
                    Object msgObj = readMessageObject(param.thisObject);
                    long seed = computeMessageSeed(msgObj);
                    maskTextLayoutBlocks(blocks, state.textStyle, seed, param);
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    restoreAtomicRefs(param.getObjectExtra(EXTRA_ATOMIC_RESTORES));
                    restoreFields(param.getObjectExtra(EXTRA_FIELD_RESTORES));
                }
            });
        }

        HMethod.hookMethod(onDraw, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!ScreenPrivacyConfig.isActive() || !(param.thisObject instanceof View)) return;
                ScreenPrivacyConfig.State state = ScreenPrivacyConfig.getState();
                if (!state.hideNames && !state.hideMessages) return;
                int style = state.textStyle;
                Object msgObj = readMessageObject(param.thisObject);
                long seed = computeMessageSeed(msgObj);
                List<FieldRestore> restores = null;

                // Fallback only if drawMessageText hook was not found
                if (!drawMessageTextHooked && state.hideMessages && msgObj != null) {
                    Field blocksFld = resolveTextLayoutBlocksField(msgObj);
                    if (blocksFld != null) {
                        Object rawList = readField(msgObj, blocksFld);
                        if (rawList instanceof List<?>) {
                            maskTextLayoutBlocks((List<?>) rawList, style, seed, param);
                            Object existing = param.getObjectExtra(EXTRA_FIELD_RESTORES);
                            if (existing instanceof List<?>) {
                                @SuppressWarnings("unchecked")
                                List<FieldRestore> cast = (List<FieldRestore>) existing;
                                restores = cast;
                            }
                        }
                    }
                }

                Object rawTime = MappedReflect.getObject(param.thisObject, "ChatMessageCell", "currentTimeString");
                String curTimeStr = rawTime != null ? rawTime.toString().trim() : null;

                // Mask ChatMessageCell StaticLayout fields (sender name, forwarded header, link previews, etc.)
                for (Field f : chatMsgCellLayoutFields) {
                    boolean isFwd = f == chatMsgCellForwardedNameField;
                    if (isFwd ? !state.hideNames : !state.hideMessages) continue;
                    StaticLayout orig = readStaticLayout(param.thisObject, f);
                    if (orig == null || shouldSkipBubbleLayoutText(orig.getText(), curTimeStr)) continue;
                    TextRole role = isFwd ? TextRole.ENTITY_NAME : TextRole.MESSAGE_BODY;
                    StaticLayout masked = ScreenPrivacyLayoutFactory.getOrBuildMaskedLayout(
                            orig, style, role, seed ^ f.getName().hashCode(), false, false, false);
                    if (masked == null || masked == orig) continue;
                    if (writeField(param.thisObject, f, masked)) {
                        if (restores == null) restores = new ArrayList<>(6);
                        restores.add(new FieldRestore(param.thisObject, f, orig));
                    }
                }

                // Mask ChatMessageCell StaticLayout[] fields (e.g. forwardedNameLayout)
                List<ArrayElementRestore> arrRestores = null;
                for (Field f : chatMsgCellLayoutArrayFields) {
                    boolean isFwd = f == chatMsgCellForwardedNameField;
                    if (isFwd ? !state.hideNames : !state.hideMessages) continue;
                    Object rawArr = readField(param.thisObject, f);
                    if (!(rawArr instanceof StaticLayout[])) continue;
                    StaticLayout[] arr = (StaticLayout[]) rawArr;
                    TextRole role = isFwd ? TextRole.ENTITY_NAME : TextRole.MESSAGE_BODY;
                    for (int i = 0; i < arr.length; i++) {
                        StaticLayout orig = arr[i];
                        if (orig == null || shouldSkipBubbleLayoutText(orig.getText(), curTimeStr)) continue;
                        StaticLayout masked = ScreenPrivacyLayoutFactory.getOrBuildMaskedLayout(
                                orig, style, role, seed ^ (f.getName().hashCode() + i * 31L), false, false, false);
                        if (masked == null || masked == orig) continue;
                        arr[i] = masked;
                        if (arrRestores == null) arrRestores = new ArrayList<>(4);
                        arrRestores.add(new ArrayElementRestore(arr, i, orig));
                    }
                }

                if (restores != null) {
                    param.setObjectExtra(EXTRA_FIELD_RESTORES, restores);
                }
                if (arrRestores != null) {
                    param.setObjectExtra(EXTRA_ARRAY_RESTORES, arrRestores);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                restoreAtomicRefs(param.getObjectExtra(EXTRA_ATOMIC_RESTORES));
                restoreArrayElements(param.getObjectExtra(EXTRA_ARRAY_RESTORES));
                restoreFields(param.getObjectExtra(EXTRA_FIELD_RESTORES));
            }
        });
    }

    // -------------------------------------------------------------------------
    // Hook 2B: ChatActionCell#onDraw(Canvas) (service messages, keeps dates)
    // -------------------------------------------------------------------------

    private static void hookChatActionCell() {
        if (chatActionCellClass == null) return;
        Method onDraw = ReflectHelper.findMethodInHierarchy(
                chatActionCellClass, "onDraw", false, Canvas.class);
        if (onDraw == null) return;

        chatActionCellLayoutFields = collectNonStaticFieldsOfType(
                chatActionCellClass, StaticLayout.class, null).toArray(new Field[0]);

        HMethod.hookMethod(onDraw, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!ScreenPrivacyConfig.isActive() || !(param.thisObject instanceof View)) return;
                ScreenPrivacyConfig.State state = ScreenPrivacyConfig.getState();
                if (!state.hideMessages) return;

                long seed = System.identityHashCode(param.thisObject);
                List<FieldRestore> restores = null;
                for (Field f : chatActionCellLayoutFields) {
                    StaticLayout orig = readStaticLayout(param.thisObject, f);
                    if (orig == null || ScreenPrivacyConfig.isNonSensitiveMetaText(orig.getText())) continue;
                    StaticLayout masked = ScreenPrivacyLayoutFactory.getOrBuildMaskedLayout(
                            orig, state.textStyle, TextRole.MESSAGE_BODY,
                            seed ^ f.getName().hashCode(), false, false, false);
                    if (masked == null || masked == orig) continue;
                    if (writeField(param.thisObject, f, masked)) {
                        if (restores == null) restores = new ArrayList<>(4);
                        restores.add(new FieldRestore(param.thisObject, f, orig));
                    }
                }
                if (restores != null) {
                    param.setObjectExtra(EXTRA_FIELD_RESTORES, restores);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                restoreFields(param.getObjectExtra(EXTRA_FIELD_RESTORES));
            }
        });
    }

    // -------------------------------------------------------------------------
    // Hook 2C: AboutLinkCell#draw(Canvas) (group description / user bio)
    // -------------------------------------------------------------------------

    private static void hookAboutLinkCell() {
        if (aboutLinkCellClass == null) return;
        Method drawMethod = ReflectHelper.findMethodInHierarchy(
                aboutLinkCellClass, "draw", false, Canvas.class);
        if (drawMethod == null) return;

        aboutLinkCellLayoutFields = collectNonStaticFieldsOfType(
                aboutLinkCellClass, StaticLayout.class, null).toArray(new Field[0]);
        aboutLinkCellLayoutArrayFields = collectNonStaticFieldsOfType(
                aboutLinkCellClass, StaticLayout[].class, null).toArray(new Field[0]);

        HMethod.hookMethod(drawMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!ScreenPrivacyConfig.isActive() || !(param.thisObject instanceof View)) return;
                ScreenPrivacyConfig.State state = ScreenPrivacyConfig.getState();
                if (!state.hideProfileDetails) return;

                long seed = System.identityHashCode(param.thisObject);
                List<FieldRestore> restores = null;
                for (Field f : aboutLinkCellLayoutFields) {
                    StaticLayout orig = readStaticLayout(param.thisObject, f);
                    if (orig == null || ScreenPrivacyConfig.isNonSensitiveMetaText(orig.getText())) continue;
                    StaticLayout masked = buildAboutLinkMaskedLayout(orig, state.textStyle, seed ^ f.getName().hashCode());
                    if (masked == null || masked == orig) continue;
                    if (writeField(param.thisObject, f, masked)) {
                        if (restores == null) restores = new ArrayList<>(4);
                        restores.add(new FieldRestore(param.thisObject, f, orig));
                    }
                }

                List<ArrayElementRestore> arrRestores = null;
                for (Field f : aboutLinkCellLayoutArrayFields) {
                    Object rawArr = readField(param.thisObject, f);
                    if (!(rawArr instanceof StaticLayout[])) continue;
                    StaticLayout[] arr = (StaticLayout[]) rawArr;
                    for (int i = 0; i < arr.length; i++) {
                        StaticLayout orig = arr[i];
                        if (orig == null || ScreenPrivacyConfig.isNonSensitiveMetaText(orig.getText())) continue;
                        StaticLayout masked = buildAboutLinkMaskedLayout(
                                orig, state.textStyle, seed ^ (f.getName().hashCode() + i * 31L));
                        if (masked == null || masked == orig) continue;
                        arr[i] = masked;
                        if (arrRestores == null) arrRestores = new ArrayList<>(4);
                        arrRestores.add(new ArrayElementRestore(arr, i, orig));
                    }
                }

                if (restores != null) {
                    param.setObjectExtra(EXTRA_FIELD_RESTORES, restores);
                }
                if (arrRestores != null) {
                    param.setObjectExtra(EXTRA_ARRAY_RESTORES, arrRestores);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                restoreArrayElements(param.getObjectExtra(EXTRA_ARRAY_RESTORES));
                restoreFields(param.getObjectExtra(EXTRA_FIELD_RESTORES));
            }
        });
    }

    private static StaticLayout buildAboutLinkMaskedLayout(StaticLayout orig, int textStyle, long seed) {
        if (textStyle == ScreenPrivacyConfig.STYLE_PLACEHOLDER) {
            CharSequence txt = orig.getText();
            String trimmed = txt != null ? txt.toString().trim() : "";
            if (trimmed.startsWith("@") || trimmed.contains("t.me/")
                    || trimmed.contains("http://") || trimmed.contains("https://")) {
                String replacement = ScreenPrivacyConfig.generatePlaceholderDetailValue(trimmed);
                TextPaint tp = orig.getPaint();
                if (tp != null) {
                    int w = Math.max(1, orig.getWidth());
                    return StaticLayout.Builder.obtain(replacement, 0, replacement.length(), tp, w)
                            .setAlignment(orig.getAlignment() != null ? orig.getAlignment() : Layout.Alignment.ALIGN_NORMAL)
                            .setIncludePad(false)
                            .setMaxLines(Math.max(1, orig.getLineCount()))
                            .setEllipsize(android.text.TextUtils.TruncateAt.END)
                            .build();
                }
            }
        }
        return ScreenPrivacyLayoutFactory.getOrBuildMaskedLayout(
                orig, textStyle, TextRole.MESSAGE_BODY, seed, false, false, false);
    }

    private static boolean shouldSkipBubbleLayoutText(CharSequence text, String curTimeStr) {
        if (ScreenPrivacyConfig.isNonSensitiveMetaText(text)) return true;
        if (curTimeStr != null && !curTimeStr.isEmpty() && text != null) {
            String t = text.toString().trim();
            if (t.equals(curTimeStr) || t.endsWith(curTimeStr)) {
                return true;
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Hook 3: ImageReceiver#draw(Canvas) & setForUserOrChat
    // -------------------------------------------------------------------------

    private static void hookImageReceiver() {
        Class<?> irClass = ClassLoad.getClass(ClassNames.IMAGE_RECEIVER, Utils.classLoader, false);
        if (irClass == null) return;

        List<Field> drawableFields = collectNonStaticFieldsOfType(irClass, Drawable.class, null);
        imageReceiverDrawableFields = drawableFields.toArray(new Field[0]);
        List<Field> bitmapFields = collectNonStaticFieldsOfType(irClass, Bitmap.class, null);
        imageReceiverBitmapFields = bitmapFields.toArray(new Field[0]);
        List<Field> intArrFields = collectNonStaticFieldsOfType(irClass, int[].class, null);
        if (intArrFields.size() == 1) {
            irRoundRadiusField = intArrFields.get(0);
        }
        irImageXField = MappedReflect.resolveField(irClass, "ImageReceiver", "imageX");
        irImageYField = MappedReflect.resolveField(irClass, "ImageReceiver", "imageY");
        irImageWField = MappedReflect.resolveField(irClass, "ImageReceiver", "imageW");
        irImageHField = MappedReflect.resolveField(irClass, "ImageReceiver", "imageH");

        String setForUserName = Obfuscate.getMethodName("ImageReceiver", "setForUserOrChat");
        for (Method m : irClass.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            Class<?>[] pt = m.getParameterTypes();
            boolean matchesName = setForUserName != null && setForUserName.equals(m.getName());
            boolean matchesSig = pt.length >= 2 && !pt[0].isPrimitive() && pt[0] != String.class
                    && pt[1] == Drawable.class;
            if ((matchesName || "setForUserOrChat".equals(m.getName())) && matchesSig) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (param.thisObject == null || param.args == null || param.args.length < 1) return;
                        Object entity = param.args[0];
                        if (entity == null) {
                            AVATAR_TAGS.remove(param.thisObject);
                            return;
                        }
                        AVATAR_TAGS.put(param.thisObject, buildAvatarTag(entity));
                    }
                });
            }
        }

        Method drawMethod = findImageReceiverDrawMethod(irClass);
        if (drawMethod == null) return;

        HMethod.hookMethod(drawMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!ScreenPrivacyConfig.isActive() || param.thisObject == null
                        || param.args == null || param.args.length < 1
                        || !(param.args[0] instanceof Canvas)) {
                    return;
                }
                ScreenPrivacyConfig.State state = ScreenPrivacyConfig.getState();
                if (!state.hideAvatars && !state.hideMedia) return;

                Object ir = param.thisObject;
                if (!MappedReflect.getBoolean(ir, "ImageReceiver", "isVisible", true)) return;

                float x = readFloatField(ir, irImageXField, 0f);
                float y = readFloatField(ir, irImageYField, 0f);
                float w = readFloatField(ir, irImageWField, 0f);
                float h = readFloatField(ir, irImageHField, 0f);
                if (w <= 0f || h <= 0f) return;

                Object parentObj = MappedReflect.getObject(ir, "ImageReceiver", "parentView");
                View parentView = parentObj instanceof View ? (View) parentObj : null;
                Context ctx = parentView != null ? parentView.getContext() : Utils.getCurrentActivity();
                if (ctx == null) return;

                if (isSystemAvatarOnly(ir)) return;

                Canvas canvas = (Canvas) param.args[0];
                boolean light = Theme.isLight();
                boolean isDialogCell = parentView != null && dialogCellClass != null && dialogCellClass.isInstance(parentView);
                boolean isChatMsgCell = parentView != null && chatMessageCellClass != null && chatMessageCellClass.isInstance(parentView);
                float tol = AndroidHelpers.dp(ctx, 4);
                boolean nearlySquare = Math.abs(w - h) <= tol;

                AvatarTag avatarTag = AVATAR_TAGS.get(ir);
                // Always resolve DialogCell avatar type from dialogId when lazy hook missed setForUserOrChat
                if (avatarTag == null && isDialogCell && nearlySquare && w >= AndroidHelpers.dp(ctx, 30)) {
                    long dId = readDialogId(parentView);
                    avatarTag = new AvatarTag(dId, dId < 0L, false, false);
                }

                boolean isAvatar = avatarTag != null || hasNonSystemAvatarDrawable(ir);
                if (!isAvatar && parentView != null) {
                    if (isDialogCell && nearlySquare && w >= AndroidHelpers.dp(ctx, 30)) {
                        long dId = readDialogId(parentView);
                        avatarTag = new AvatarTag(dId, dId < 0L, false, false);
                        isAvatar = true;
                    } else if (isChatMsgCell && isChatMessageAvatar(parentView, ir)) {
                        Object msgObj = readMessageObject(parentView);
                        long seed = computeMessageSeed(msgObj);
                        avatarTag = new AvatarTag(seed, false, false, false);
                        isAvatar = true;
                    } else if (!isChatMsgCell && nearlySquare && w >= AndroidHelpers.dp(ctx, 22)
                            && (isCircularImageReceiver(ir, w, h) || isInsideActionBar(parentView))) {
                        long seed = System.identityHashCode(ir);
                        avatarTag = new AvatarTag(seed, false, false, false);
                        isAvatar = true;
                    }
                }

                if (isAvatar) {
                    if (!state.hideAvatars) return;
                    long id = avatarTag != null ? avatarTag.entityId : System.identityHashCode(ir);
                    boolean isGroup = avatarTag != null && avatarTag.isGroup;
                    boolean isChannel = avatarTag != null && avatarTag.isChannel;
                    boolean isBot = avatarTag != null && avatarTag.isBot;
                    ScreenPrivacyLayoutFactory.drawMaskedAvatar(
                            canvas, x, y, w, h, state.avatarStyle, id, isGroup, isChannel, isBot, light);
                    param.setResult(Boolean.TRUE);
                    return;
                }

                if (!state.hideMedia || parentView == null) return;

                boolean isChatPhoto = isChatMsgCell
                        && !isChatMessageAvatar(parentView, ir)
                        && (ir == MappedReflect.getObject(parentView, "ChatMessageCell", "photoImage")
                            || w >= AndroidHelpers.dp(ctx, 48))
                        && w >= AndroidHelpers.dp(ctx, 40);
                boolean isDialogThumb = isDialogCell && w < AndroidHelpers.dp(ctx, 36);
                if (isChatPhoto) {
                    Object msgObj = readMessageObject(parentView);
                    if (!state.keepStickers || !isStickerMessage(msgObj)) {
                        ScreenPrivacyLayoutFactory.drawMaskedMedia(
                                canvas, x, y, w, h, AndroidHelpers.dp(ctx, 12), state.mediaStyle, light);
                        param.setResult(Boolean.TRUE);
                    }
                } else if (isDialogThumb) {
                    ScreenPrivacyLayoutFactory.drawMaskedMedia(
                            canvas, x, y, w, h, AndroidHelpers.dp(ctx, 4), state.mediaStyle, light);
                    param.setResult(Boolean.TRUE);
                } else if (!isDialogCell && !isChatMsgCell && !isInsideActionBar(parentView)
                        && w >= AndroidHelpers.dp(ctx, 60) && h >= AndroidHelpers.dp(ctx, 60)
                        && hasPhotoOrBitmapContent(ir)) {
                    int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
                    int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
                    if (w < screenW * 0.85f || h < screenH * 0.50f) {
                        ScreenPrivacyLayoutFactory.drawMaskedMedia(
                                canvas, x, y, w, h, AndroidHelpers.dp(ctx, 8), state.mediaStyle, light);
                        param.setResult(Boolean.TRUE);
                    }
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // Hook 3B: AvatarDrawable#draw(Canvas) (standalone initials avatars)
    // -------------------------------------------------------------------------

    private static void hookAvatarDrawable() {
        if (avatarDrawableClass == null) return;
        Method drawMethod = ReflectHelper.findMethodInHierarchy(
                avatarDrawableClass, "draw", false, Canvas.class);
        if (drawMethod == null) return;

        HMethod.hookMethod(drawMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!ScreenPrivacyConfig.isActive()
                        || !(param.thisObject instanceof Drawable)
                        || param.args == null || param.args.length < 1
                        || !(param.args[0] instanceof Canvas)) {
                    return;
                }
                ScreenPrivacyConfig.State state = ScreenPrivacyConfig.getState();
                if (!state.hideAvatars) return;
                if (avatarDrawableLayoutField != null
                        && readStaticLayout(param.thisObject, avatarDrawableLayoutField) == null) {
                    return;
                }
                Rect bounds = ((Drawable) param.thisObject).getBounds();
                if (bounds == null || bounds.width() <= 0 || bounds.height() <= 0) return;

                ScreenPrivacyLayoutFactory.drawMaskedAvatar(
                        (Canvas) param.args[0],
                        bounds.left,
                        bounds.top,
                        bounds.width(),
                        bounds.height(),
                        state.avatarStyle,
                        System.identityHashCode(param.thisObject),
                        false,
                        false,
                        false,
                        Theme.isLight());
                param.setResult(null);
            }
        });
    }

    // -------------------------------------------------------------------------
    // Hook 4: SimpleTextView#onDraw(Canvas)
    // -------------------------------------------------------------------------

    private static void hookSimpleTextView() {
        Class<?> stvCls = ClassLoad.getClass(ClassNames.SIMPLE_TEXT_VIEW, Utils.classLoader, false);
        if (stvCls == null) return;
        Method onDraw = ReflectHelper.findMethodInHierarchy(stvCls, "onDraw", false, Canvas.class);
        if (onDraw == null) return;

        List<Field> fields = new ArrayList<>();
        fields.addAll(collectNonStaticFieldsOfType(stvCls, StaticLayout.class, null));
        for (Field f : collectNonStaticFieldsOfType(stvCls, Layout.class, null)) {
            if (!fields.contains(f)) fields.add(f);
        }
        simpleTvLayoutFields = fields.toArray(new Field[0]);

        String getTextName = Obfuscate.getMethodName("SimpleTextView", "getText");
        if (getTextName != null && !getTextName.isEmpty()) {
            simpleTvGetTextMethod = ReflectHelper.findMethodExactIfExists(stvCls, getTextName);
        }
        if (simpleTvGetTextMethod == null) {
            simpleTvGetTextMethod = ReflectHelper.findMethodExactIfExists(stvCls, "getText");
        }
        if (simpleTvGetTextMethod != null) {
            simpleTvGetTextMethod.setAccessible(true);
        }

        HMethod.hookMethod(onDraw, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!ScreenPrivacyConfig.isActive() || !(param.thisObject instanceof View)) return;
                ScreenPrivacyConfig.State state = ScreenPrivacyConfig.getState();
                if (!state.hideNames && !state.hideMessages) return;
                View stv = (View) param.thisObject;
                TextRole role = classifySimpleTextView(stv);
                if (role == null) return;
                if (role == TextRole.ENTITY_NAME && !state.hideNames) return;
                if (role == TextRole.PREVIEW_LINE && !state.hideMessages) return;

                int style = state.textStyle;
                boolean isPreview = (role == TextRole.PREVIEW_LINE);
                long baseSeed = System.identityHashCode(stv.getParent() != null ? stv.getParent() : stv);
                boolean[] peerKind = isPreview ? null : inferHeaderPeerKind(stv);
                boolean isGroup = !isPreview && peerKind[0];
                boolean isChannel = !isPreview && peerKind[1];
                boolean isProfileHeaderName = !isPreview && EXPLICIT_ENTITY_NAME_VIEWS.contains(stv);
                int maxW = 0;
                if (isProfileHeaderName && stv.getParent() instanceof View) {
                    View p = (View) stv.getParent();
                    if (p.getWidth() > 0) {
                        maxW = Math.max(stv.getWidth(), p.getWidth() - AndroidHelpers.dp(stv.getContext(), 32));
                    }
                } else if (!isPreview && stv.getWidth() > 0) {
                    maxW = stv.getWidth();
                }

                List<FieldRestore> restores = null;
                for (Field f : simpleTvLayoutFields) {
                    Object raw = readField(stv, f);
                    if (!(raw instanceof Layout)) continue;
                    Layout orig = (Layout) raw;
                    if (ScreenPrivacyConfig.isNonSensitiveMetaText(orig.getText())) continue;
                    long seed = isPreview
                            ? (System.identityHashCode(stv) ^ (orig.getText() != null ? orig.getText().toString().hashCode() : 0L))
                            : baseSeed;
                    StaticLayout masked = ScreenPrivacyLayoutFactory.getOrBuildMaskedLayout(
                            orig, style, role, seed, isGroup, isChannel, false, maxW);
                    if (masked == null || masked == orig) continue;
                    if (writeField(stv, f, masked)) {
                        if (restores == null) restores = new ArrayList<>(2);
                        restores.add(new FieldRestore(stv, f, orig));
                    }
                }
                if (restores != null) {
                    param.setObjectExtra(EXTRA_FIELD_RESTORES, restores);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                restoreFields(param.getObjectExtra(EXTRA_FIELD_RESTORES));
            }
        });
    }

    // -------------------------------------------------------------------------
    // Hook 4B: ProfileActivity explicit nameTextView registration & centering
    // -------------------------------------------------------------------------

    private static void hookProfileActivity() {
        Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
        if (profileCls == null) return;

        BaseMethodHook registerHook = new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (param.thisObject == null) return;
                ACTIVE_PROFILE_ACTIVITIES.add(param.thisObject);
                Object raw = MappedReflect.getObject(param.thisObject, "ProfileActivity", "nameTextView");
                registerEntityNameView(raw);
            }
        };

        String updateDataName = Obfuscate.getMethodName("ProfileActivity", "updateProfileData");
        if (updateDataName != null && !updateDataName.isEmpty()) {
            Method m = ReflectHelper.findMethodExactIfExists(profileCls, updateDataName, boolean.class);
            if (m != null) HMethod.hookMethod(m, registerHook);
        }

        String createViewName = Obfuscate.getMethodName("ProfileActivity", "createView");
        if (createViewName != null && !createViewName.isEmpty()) {
            Method m = ReflectHelper.findMethodExactIfExists(profileCls, createViewName, Context.class);
            if (m != null) HMethod.hookMethod(m, registerHook);
        }

        String needLayoutName = Obfuscate.getMethodName("ProfileActivity", "needLayout");
        if (needLayoutName != null && !needLayoutName.isEmpty()) {
            Method m = ReflectHelper.findMethodExactIfExists(profileCls, needLayoutName, boolean.class);
            if (m != null) {
                m.setAccessible(true);
                profileNeedLayoutMethod = m;
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (param.thisObject == null) return;
                        ACTIVE_PROFILE_ACTIVITIES.add(param.thisObject);
                        if (!ScreenPrivacyConfig.isActive() && PROFILE_NAME_APPLIED_SHIFT.isEmpty()) {
                            return;
                        }
                        Object raw = MappedReflect.getObject(param.thisObject, "ProfileActivity", "nameTextView");
                        registerEntityNameView(raw);
                        adjustProfileHeaderCentering(param.thisObject);
                    }
                });
            }
        }
    }

    private static void adjustProfileHeaderCentering(Object profileActivity) {
        if (profileActivity == null) return;
        boolean shouldCenter = ScreenPrivacyConfig.isActive() && ScreenPrivacyConfig.getState().hideNames;
        if (!shouldCenter && PROFILE_NAME_APPLIED_SHIFT.isEmpty()) {
            return;
        }
        Object raw = MappedReflect.getObject(profileActivity, "ProfileActivity", "nameTextView");
        if (raw == null) return;
        int style = ScreenPrivacyConfig.getState().textStyle;
        if (raw instanceof View) {
            adjustSingleProfileNameView((View) raw, shouldCenter, style);
        } else if (raw instanceof View[]) {
            for (View v : (View[]) raw) {
                if (v != null) adjustSingleProfileNameView(v, shouldCenter, style);
            }
        }
    }

    private static void adjustSingleProfileNameView(View tv, boolean shouldCenter, int style) {
        if (tv == null) return;
        Float prevApplied = PROFILE_NAME_APPLIED_SHIFT.get(tv);
        float curTx = tv.getTranslationX();
        float baseTx = (prevApplied != null && Math.abs(curTx - (PROFILE_NAME_ORIG_TX.get(tv) + prevApplied)) < 0.5f)
                ? PROFILE_NAME_ORIG_TX.get(tv)
                : curTx;
        PROFILE_NAME_ORIG_TX.put(tv, baseTx);

        if (!shouldCenter) {
            if (prevApplied != null && Math.abs(prevApplied) > 0.1f) {
                tv.setTranslationX(baseTx);
            }
            PROFILE_NAME_APPLIED_SHIFT.remove(tv);
            return;
        }
        if (tv.getVisibility() != View.VISIBLE || !(tv.getParent() instanceof View)) return;
        View parent = (View) tv.getParent();
        if (parent.getWidth() <= 0) return;

        Layout orig = readFirstSimpleTvLayout(tv);
        if (orig == null || orig.getLineCount() <= 0
                || ScreenPrivacyConfig.isNonSensitiveMetaText(orig.getText())) {
            return;
        }

        int maxW = Math.max(orig.getWidth(), parent.getWidth() - AndroidHelpers.dp(tv.getContext(), 32));
        long seed = System.identityHashCode(parent);
        boolean[] peerKind = inferHeaderPeerKind(tv);
        StaticLayout masked = ScreenPrivacyLayoutFactory.getOrBuildMaskedLayout(
                orig, style, TextRole.ENTITY_NAME, seed, peerKind[0], peerKind[1], false, maxW);
        if (masked == null || masked.getLineCount() <= 0) return;

        float origW = orig.getLineWidth(0);
        float maskedW = masked.getLineWidth(0);
        float baseX = tv.getLeft() + baseTx;
        float centerDelta = Math.abs((baseX + origW * 0.5f) - parent.getWidth() * 0.5f);
        if (centerDelta <= AndroidHelpers.dp(tv.getContext(), 42)) {
            float shift = (origW - maskedW) * 0.5f;
            PROFILE_NAME_APPLIED_SHIFT.put(tv, shift);
            tv.setTranslationX(baseTx + shift);
        } else if (prevApplied != null) {
            PROFILE_NAME_APPLIED_SHIFT.remove(tv);
            tv.setTranslationX(baseTx);
        }
    }

    private static Layout readFirstSimpleTvLayout(View stv) {
        for (Field f : simpleTvLayoutFields) {
            Object raw = readField(stv, f);
            if (raw instanceof Layout) {
                return (Layout) raw;
            }
        }
        return null;
    }

    private static void registerEntityNameView(Object raw) {
        if (raw instanceof View) {
            EXPLICIT_ENTITY_NAME_VIEWS.add((View) raw);
        } else if (raw instanceof View[]) {
            for (View v : (View[]) raw) {
                if (v != null) EXPLICIT_ENTITY_NAME_VIEWS.add(v);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Hook 5: TextDetailCell textView#onDraw(Canvas) (local coords, no bleed)
    // -------------------------------------------------------------------------

    private static void hookTextDetailCell() {
        textDetailCellClass = ClassLoad.getClass(ClassNames.TEXT_DETAIL_CELL, Utils.classLoader, false);
        if (textDetailCellClass == null) return;
        textDetailTextViewField = MappedReflect.resolveField(textDetailCellClass, "TextDetailCell", "textView");
        if (textDetailTextViewField == null) return;

        Class<?> tvCls = textDetailTextViewField.getType();
        if (!TextView.class.isAssignableFrom(tvCls) || tvCls == TextView.class) return;
        Method onDraw = ReflectHelper.findMethodInHierarchy(tvCls, "onDraw", false, Canvas.class);
        if (onDraw == null) return;

        HMethod.hookMethod(onDraw, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!ScreenPrivacyConfig.isActive()) return;
                ScreenPrivacyConfig.State state = ScreenPrivacyConfig.getState();
                if (!state.hideProfileDetails) return;
                if (!(param.thisObject instanceof TextView)
                        || param.args == null || param.args.length < 1
                        || !(param.args[0] instanceof Canvas)) {
                    return;
                }
                TextView tv = (TextView) param.thisObject;
                ViewParent parent = tv.getParent();
                if (parent == null || !textDetailCellClass.isInstance(parent)) return;
                if (readField(parent, textDetailTextViewField) != tv) return;
                if (ScreenPrivacyConfig.isNonSensitiveMetaText(tv.getText())) return;

                ScreenPrivacyLayoutFactory.drawMaskedTextViewLocal(
                        (Canvas) param.args[0], tv, state.textStyle, Theme.isLight());
                param.setResult(null);
            }
        });
    }

    // -------------------------------------------------------------------------
    // Hook 5B: Targeted TextView#onDraw(Canvas) (rank tags, pinned bar, community)
    // -------------------------------------------------------------------------

    private static void hookTargetedTextViews() {
        Method onDraw = ReflectHelper.findMethodExactIfExists(TextView.class, "onDraw", Canvas.class);
        if (onDraw == null) return;

        HMethod.hookMethod(onDraw, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!ScreenPrivacyConfig.isActive()
                        || !(param.thisObject instanceof TextView)
                        || param.thisObject instanceof EditText
                        || param.args == null || param.args.length < 1
                        || !(param.args[0] instanceof Canvas)) {
                    return;
                }
                TextView tv = (TextView) param.thisObject;
                CharSequence raw = tv.getText();
                if (ScreenPrivacyConfig.isNonSensitiveMetaText(raw)) return;

                ScreenPrivacyConfig.State state = ScreenPrivacyConfig.getState();
                Canvas canvas = (Canvas) param.args[0];
                boolean light = Theme.isLight();
                ViewParent parent = tv.getParent();

                // Case A: UserCell custom admin/member rank tag pill
                if (state.hideNames && userCellClass != null && parent != null && userCellClass.isInstance(parent)) {
                    ScreenPrivacyLayoutFactory.drawMaskedTextViewWithText(
                            canvas, tv, state.textStyle, "Tag", light);
                    param.setResult(null);
                    return;
                }

                // Case B: FragmentContextView pinned message preview snippet
                if (state.hideMessages && isInsideFragmentContextView(tv)) {
                    String s = raw.toString();
                    String placeholder = ScreenPrivacyConfig.generatePlaceholderMessage(
                            Math.min(s.length(), 48), s.hashCode());
                    ScreenPrivacyLayoutFactory.drawMaskedTextViewWithText(
                            canvas, tv, state.textStyle, placeholder, light);
                    param.setResult(null);
                    return;
                }

                // Case C: Community row title (sibling says "Community with N chats")
                if (state.hideNames && hasCommunityMetaSibling(tv)) {
                    String placeholder = ScreenPrivacyConfig.generateEntityName(
                            System.identityHashCode(parent), true, false, false);
                    ScreenPrivacyLayoutFactory.drawMaskedTextViewWithText(
                            canvas, tv, state.textStyle, placeholder, light);
                    param.setResult(null);
                    return;
                }

                // Case D: TextDetailCell fallback when textView is plain TextView (not LinksTextView)
                if (state.hideProfileDetails && textDetailCellClass != null && textDetailTextViewField != null
                        && textDetailTextViewField.getType() == TextView.class
                        && parent != null && textDetailCellClass.isInstance(parent)
                        && readField(parent, textDetailTextViewField) == tv) {
                    ScreenPrivacyLayoutFactory.drawMaskedTextViewLocal(canvas, tv, state.textStyle, light);
                    param.setResult(null);
                    return;
                }

                // Case E: Settings header name (role 1) & phone/@username subtitle (role 2)
                int settingsRole = classifySettingsHeaderTextView(tv);
                if (settingsRole == 1 && state.hideNames) {
                    String placeholder = ScreenPrivacyConfig.generateEntityName(
                            System.identityHashCode(parent), false, false, false);
                    ScreenPrivacyLayoutFactory.drawMaskedTextViewWithText(
                            canvas, tv, state.textStyle, placeholder, light);
                    param.setResult(null);
                    return;
                }
                if (settingsRole == 2 && state.hideProfileDetails) {
                    ScreenPrivacyLayoutFactory.drawMaskedTextViewLocal(canvas, tv, state.textStyle, light);
                    param.setResult(null);
                }
            }
        });
    }

    private static int classifySettingsHeaderTextView(TextView tv) {
        ViewParent p = tv.getParent();
        if (!(p instanceof FrameLayout)) return 0;
        FrameLayout parent = (FrameLayout) p;
        if (isInsideActionBar(parent)) return 0;

        int largeAvatarPx = AndroidHelpers.dp(tv.getContext(), 64);
        int centeredMinPx = AndroidHelpers.dp(tv.getContext(), 72);
        int maxDiffPx = AndroidHelpers.dp(tv.getContext(), 12);
        int centerTolPx = AndroidHelpers.dp(tv.getContext(), 16);
        int innerMinPx = AndroidHelpers.dp(tv.getContext(), 48);
        View avatarChild = null;
        View centeredSquareChild = null;
        for (int i = 0, n = parent.getChildCount(); i < n; i++) {
            View child = parent.getChildAt(i);
            if (child == tv || child.getVisibility() != View.VISIBLE) continue;
            int cw = child.getWidth();
            int ch = child.getHeight();
            if (cw >= largeAvatarPx && ch >= largeAvatarPx && Math.abs(cw - ch) <= maxDiffPx) {
                if (isBackupImageView(child)
                        || (child instanceof ViewGroup && hasSquareAvatarView((ViewGroup) child, innerMinPx, 0))) {
                    avatarChild = child;
                    break;
                }
                if (centeredSquareChild == null && cw >= centeredMinPx && ch >= centeredMinPx
                        && parent.getWidth() > 0
                        && Math.abs((child.getX() + cw * 0.5f) - parent.getWidth() * 0.5f) <= centerTolPx) {
                    centeredSquareChild = child;
                }
            }
        }
        View box = avatarChild != null ? avatarChild : centeredSquareChild;
        if (box == null) return 0;
        float minY = box.getY() + box.getHeight() * 0.5f;
        float myY = tv.getY();
        if (myY < minY) return 0;

        if (avatarChild == null) {
            boolean hasAccountSubtitle = false;
            for (int i = 0, n = parent.getChildCount(); i < n; i++) {
                View child = parent.getChildAt(i);
                if (child == box || child.getVisibility() != View.VISIBLE) continue;
                if (child instanceof TextView && child.getY() >= minY
                        && ScreenPrivacyConfig.isSettingsAccountSubtitle(((TextView) child).getText())) {
                    hasAccountSubtitle = true;
                    break;
                }
            }
            if (!hasAccountSubtitle) return 0;
        }

        for (int i = 0, n = parent.getChildCount(); i < n; i++) {
            View child = parent.getChildAt(i);
            if (child == tv || child == box || child.getVisibility() != View.VISIBLE) continue;
            if (child instanceof TextView && child.getY() >= minY && child.getY() < myY) {
                return 2;
            }
        }
        return 1;
    }

    private static boolean isInsideFragmentContextView(View view) {
        if (fragmentContextViewClass == null || view == null) return false;
        ViewParent cur = view.getParent();
        for (int hop = 0; hop < 5 && cur != null; hop++) {
            if (fragmentContextViewClass.isInstance(cur)) return true;
            cur = cur.getParent();
        }
        return false;
    }

    private static boolean hasCommunityMetaSibling(TextView tv) {
        ViewParent p = tv.getParent();
        if (!(p instanceof ViewGroup)) return false;
        ViewGroup vg = (ViewGroup) p;
        for (int i = 0, n = vg.getChildCount(); i < n; i++) {
            View child = vg.getChildAt(i);
            if (child == tv || !(child instanceof TextView)) continue;
            if (ScreenPrivacyConfig.isCommunityMetaSubtitle(((TextView) child).getText())) {
                return true;
            }
        }
        return false;
    }

    private static boolean[] inferHeaderPeerKind(View view) {
        boolean isGroup = false;
        boolean isChannel = false;
        ViewParent p = view != null ? view.getParent() : null;
        if (p instanceof View) {
            CharSequence pDesc = ((View) p).getContentDescription();
            if (pDesc != null && pDesc.length() > 0) {
                String pLower = pDesc.toString().toLowerCase(java.util.Locale.ROOT);
                if (pLower.contains("subscriber") || pLower.contains("người đăng ký")) {
                    return new boolean[]{false, true};
                }
                if (pLower.contains("member") || pLower.contains("thành viên") || pLower.contains("community")) {
                    isGroup = true;
                }
            }
        }
        if (p instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) p;
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                View child = vg.getChildAt(i);
                if (child == view || child.getVisibility() != View.VISIBLE) continue;
                CharSequence cs = readGenericViewText(child);
                if (cs == null || cs.length() == 0) continue;
                String lower = cs.toString().toLowerCase(java.util.Locale.ROOT);
                if (lower.contains("subscriber") || lower.contains("người đăng ký")) {
                    isChannel = true;
                    isGroup = false;
                    break;
                }
                if (lower.contains("member") || lower.contains("thành viên") || lower.contains("community")) {
                    isGroup = true;
                }
            }
        }
        return new boolean[]{isGroup, isChannel};
    }

    private static CharSequence readGenericViewText(View child) {
        if (child == null) return null;
        if (child instanceof TextView) {
            return ((TextView) child).getText();
        }
        if (simpleTextViewClass != null && simpleTextViewClass.isInstance(child)) {
            return readSimpleTvText(child);
        }
        Class<?> cls = child.getClass();
        Method m = VIEW_GET_TEXT_METHOD_CACHE.get(cls);
        if (m == null) {
            Method found = ReflectHelper.findMethodInHierarchy(cls, "getText", false);
            if (found != null && found.getParameterTypes().length == 0
                    && CharSequence.class.isAssignableFrom(found.getReturnType())) {
                found.setAccessible(true);
                m = found;
            } else {
                m = MISSING_METHOD_SENTINEL;
            }
            VIEW_GET_TEXT_METHOD_CACHE.put(cls, m);
        }
        if (m != null && m != MISSING_METHOD_SENTINEL) {
            try {
                Object res = m.invoke(child);
                if (res instanceof CharSequence && ((CharSequence) res).length() > 0) {
                    return (CharSequence) res;
                }
            } catch (Throwable ignored) {}
        }
        return child.getContentDescription();
    }

    // -------------------------------------------------------------------------
    // Hook 6: ChatActivityEnterView EditText#onDraw(Canvas) (draft masking)
    // -------------------------------------------------------------------------

    private static void hookChatActivityEnterView() {
        chatEnterViewClass = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW, Utils.classLoader, false);
        if (chatEnterViewClass == null) return;

        Class<?> editCls = null;
        Method getEditField = ReflectHelper.findMethodExactIfExists(chatEnterViewClass, "getEditField");
        if (getEditField != null && EditText.class.isAssignableFrom(getEditField.getReturnType())) {
            editCls = getEditField.getReturnType();
        }
        if (editCls == null) {
            for (Field f : chatEnterViewClass.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && EditText.class.isAssignableFrom(f.getType())) {
                    editCls = f.getType();
                    break;
                }
            }
        }
        if (editCls == null) return;

        Method onDraw = ReflectHelper.findMethodInHierarchy(editCls, "onDraw", false, Canvas.class);
        if (onDraw == null) return;

        HMethod.hookMethod(onDraw, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!ScreenPrivacyConfig.isActive()) return;
                ScreenPrivacyConfig.State state = ScreenPrivacyConfig.getState();
                if (!state.hideMessages) return;
                if (!(param.thisObject instanceof EditText)
                        || param.args == null || param.args.length < 1
                        || !(param.args[0] instanceof Canvas)) {
                    return;
                }
                EditText et = (EditText) param.thisObject;
                if (!isInsideChatEnterView(et)) return;
                CharSequence text = et.getText();
                if (text == null || text.length() == 0) return;

                ScreenPrivacyLayoutFactory.drawMaskedTextViewLocal(
                        (Canvas) param.args[0], et, state.textStyle, Theme.isLight());
                param.setResult(null);
            }
        });
    }

    private static boolean isInsideChatEnterView(View view) {
        if (chatEnterViewClass == null || view == null) return false;
        ViewParent cur = view.getParent();
        for (int hop = 0; hop < 6 && cur != null; hop++) {
            if (chatEnterViewClass.isInstance(cur)) return true;
            cur = cur.getParent();
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Classification & reflection helpers
    // -------------------------------------------------------------------------

    private static TextRole classifySimpleTextView(View stv) {
        CharSequence text = readSimpleTvText(stv);
        if (ScreenPrivacyConfig.isNonSensitiveMetaText(text)) return null;
        if (EXPLICIT_ENTITY_NAME_VIEWS.contains(stv)) return TextRole.ENTITY_NAME;

        ViewParent p = stv.getParent();
        if (!(p instanceof FrameLayout)) return null;
        FrameLayout parent = (FrameLayout) p;

        boolean insideActionBar = isInsideActionBar(parent);

        int minAvatarPx = AndroidHelpers.dp(stv.getContext(), 28);
        int largeAvatarPx = AndroidHelpers.dp(stv.getContext(), 56);
        boolean hasSquareAvatarSibling = false;
        boolean hasLargeSquareAvatarSibling = false;
        boolean hasPinnedHeaderAbove = false;
        int simpleTvSiblings = 0;
        boolean isUppermostSimpleTv = true;
        float myY = stv.getY();
        Class<?> stvBase = simpleTextViewClass != null ? simpleTextViewClass : stv.getClass();

        for (int i = 0, n = parent.getChildCount(); i < n; i++) {
            View child = parent.getChildAt(i);
            if (child == stv) {
                simpleTvSiblings++;
                continue;
            }
            if (stvBase.isInstance(child)) {
                simpleTvSiblings++;
                if (child.getVisibility() == View.VISIBLE && child.getAlpha() > 0.01f && child.getY() < myY) {
                    isUppermostSimpleTv = false;
                    if (ScreenPrivacyConfig.isPinnedHeaderLabel(readSimpleTvText(child))) {
                        hasPinnedHeaderAbove = true;
                    }
                }
            } else if (child.getVisibility() == View.VISIBLE) {
                int cw = child.getWidth();
                int ch = child.getHeight();
                if (cw >= minAvatarPx && ch >= minAvatarPx && Math.abs(cw - ch) <= minAvatarPx / 4) {
                    hasSquareAvatarSibling = true;
                    if (cw >= largeAvatarPx && ch >= largeAvatarPx) {
                        hasLargeSquareAvatarSibling = true;
                    }
                }
            }
        }

        if (hasPinnedHeaderAbove) {
            return TextRole.PREVIEW_LINE;
        }
        if (insideActionBar && hasSquareAvatarSibling && isUppermostSimpleTv) {
            return TextRole.ENTITY_NAME;
        }
        if (insideActionBar && isUppermostSimpleTv && !isReservedNavTitle(text)
                && hasAvatarDescendantInActionBar(parent, minAvatarPx)) {
            return TextRole.ENTITY_NAME;
        }
        if (hasLargeSquareAvatarSibling && isUppermostSimpleTv) {
            return TextRole.ENTITY_NAME;
        }
        if (hasSquareAvatarSibling && simpleTvSiblings >= 2 && isUppermostSimpleTv) {
            return TextRole.ENTITY_NAME;
        }
        return null;
    }

    private static boolean isReservedNavTitle(CharSequence text) {
        if (text == null) return true;
        String s = text.toString().trim();
        return "Telegram".equalsIgnoreCase(s)
                || "Chats".equalsIgnoreCase(s)
                || "Contacts".equalsIgnoreCase(s)
                || "Settings".equalsIgnoreCase(s)
                || "TeleVip Next".equalsIgnoreCase(s)
                || "Search".equalsIgnoreCase(s);
    }

    private static boolean hasAvatarDescendantInActionBar(View start, int minAvatarPx) {
        View ab = (actionBarClass != null && actionBarClass.isInstance(start)) ? start : null;
        ViewParent cur = ab == null ? start.getParent() : null;
        for (int hop = 0; hop < 4 && cur != null; hop++) {
            if (actionBarClass != null && actionBarClass.isInstance(cur) && cur instanceof View) {
                ab = (View) cur;
                break;
            }
            cur = cur.getParent();
        }
        if (!(ab instanceof ViewGroup)) return false;
        return hasSquareAvatarView((ViewGroup) ab, minAvatarPx, 0);
    }

    private static boolean isBackupImageView(View view) {
        if (view == null) return false;
        Class<?> cls = view.getClass();
        Boolean cached = BACKUP_IMAGE_VIEW_CACHE.get(cls);
        if (cached != null) return cached;
        boolean hit = cls.getName().contains("BackupImageView");
        if (!hit && imageReceiverClass != null) {
            for (Class<?> c = cls; c != null && c != View.class && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && f.getType() == imageReceiverClass) {
                        hit = true;
                        break;
                    }
                }
                if (hit) break;
            }
        }
        BACKUP_IMAGE_VIEW_CACHE.put(cls, hit);
        return hit;
    }

    private static boolean hasSquareAvatarView(ViewGroup vg, int minAvatarPx, int depth) {
        if (vg == null || depth > 2) return false;
        for (int i = 0, n = vg.getChildCount(); i < n; i++) {
            View child = vg.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (isBackupImageView(child)) {
                int cw = child.getWidth();
                int ch = child.getHeight();
                if (cw >= minAvatarPx && ch >= minAvatarPx && Math.abs(cw - ch) <= minAvatarPx / 4) {
                    return true;
                }
            }
            if (child instanceof ViewGroup && hasSquareAvatarView((ViewGroup) child, minAvatarPx, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isInsideActionBar(View view) {
        if (actionBarClass == null || view == null) return false;
        if (actionBarClass.isInstance(view)) return true;
        ViewParent cur = view.getParent();
        for (int hop = 0; hop < 4 && cur != null; hop++) {
            if (actionBarClass.isInstance(cur)) return true;
            cur = cur.getParent();
        }
        return false;
    }

    private static boolean isCircularImageReceiver(Object ir, float w, float h) {
        Field rrField = irRoundRadiusField;
        if (rrField == null || ir == null) return false;
        Object raw = readField(ir, rrField);
        if (!(raw instanceof int[])) return false;
        int[] rr = (int[]) raw;
        return rr.length > 0 && rr[0] >= Math.min(w, h) * 0.40f;
    }

    private static boolean isSystemAvatarOnly(Object ir) {
        Class<?> adCls = avatarDrawableClass;
        if (adCls == null || avatarDrawableLayoutField == null || ir == null) return false;
        boolean foundSystemAvatar = false;
        for (Field f : imageReceiverDrawableFields) {
            Object val = readField(ir, f);
            if (val == null) continue;
            if (adCls.isInstance(val)) {
                if (readStaticLayout(val, avatarDrawableLayoutField) == null) {
                    foundSystemAvatar = true;
                } else {
                    return false;
                }
            } else {
                return false;
            }
        }
        if (!foundSystemAvatar) return false;
        for (Field f : imageReceiverBitmapFields) {
            if (readField(ir, f) != null) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasNonSystemAvatarDrawable(Object ir) {
        Class<?> adCls = avatarDrawableClass;
        if (adCls == null || ir == null) return false;
        for (Field f : imageReceiverDrawableFields) {
            Object val = readField(ir, f);
            if (val != null && adCls.isInstance(val)) {
                if (avatarDrawableLayoutField == null
                        || readStaticLayout(val, avatarDrawableLayoutField) != null) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Method findImageReceiverDrawMethod(Class<?> irClass) {
        String drawName = Obfuscate.getMethodName("ImageReceiver", "draw");
        Method bestNamed = null;
        Method bestLiteral = null;
        Method bestTwoArg = null;
        int twoArgCount = 0;
        Method bestOneArg = null;

        for (Method m : irClass.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            if (m.getReturnType() != boolean.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length < 1 || pt[0] != Canvas.class) continue;

            if (drawName != null && !drawName.isEmpty() && drawName.equals(m.getName())) {
                if (bestNamed == null || pt.length > bestNamed.getParameterTypes().length) {
                    bestNamed = m;
                }
            }
            if ("draw".equals(m.getName())) {
                if (bestLiteral == null || pt.length > bestLiteral.getParameterTypes().length) {
                    bestLiteral = m;
                }
            }
            if (pt.length == 2 && !pt[1].isPrimitive()) {
                twoArgCount++;
                bestTwoArg = m;
            } else if (pt.length == 1 && bestOneArg == null) {
                bestOneArg = m;
            }
        }
        if (bestNamed != null) return bestNamed;
        if (bestLiteral != null) return bestLiteral;
        if (twoArgCount == 1) return bestTwoArg;
        return bestOneArg;
    }

    private static Method findDrawMessageTextMethod(Class<?> cellClass) {
        String mapped = Obfuscate.getMethodName("ChatMessageCell", "drawMessageText");
        Method bestMapped = null;
        Method bestLiteral = null;
        for (Method m : cellClass.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            Class<?>[] pt = m.getParameterTypes();
            boolean hasCanvas = false;
            boolean hasArrayList = false;
            for (Class<?> p : pt) {
                if (p == Canvas.class) hasCanvas = true;
                else if (p == ArrayList.class) hasArrayList = true;
            }
            if (!hasCanvas || !hasArrayList) continue;

            if (mapped != null && !mapped.isEmpty() && mapped.equals(m.getName())) {
                if (bestMapped == null || pt.length > bestMapped.getParameterTypes().length) {
                    bestMapped = m;
                }
            }
            if ("drawMessageText".equals(m.getName())) {
                if (bestLiteral == null || pt.length > bestLiteral.getParameterTypes().length) {
                    bestLiteral = m;
                }
            }
        }
        return bestMapped != null ? bestMapped : bestLiteral;
    }

    private static List<?> findListArgument(Object[] args) {
        if (args == null) return null;
        for (Object arg : args) {
            if (arg instanceof List<?>) {
                return (List<?>) arg;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static void maskTextLayoutBlocks(
            List<?> blocks, int style, long seed, BaseMethodHook.MethodHookParam param) {
        List<FieldRestore> restores = null;
        List<AtomicRefRestore> atomicRestores = null;
        Object existingRestores = param.getObjectExtra(EXTRA_FIELD_RESTORES);
        if (existingRestores instanceof List<?>) {
            restores = (List<FieldRestore>) existingRestores;
        }
        Object existingAtomic = param.getObjectExtra(EXTRA_ATOMIC_RESTORES);
        if (existingAtomic instanceof List<?>) {
            atomicRestores = (List<AtomicRefRestore>) existingAtomic;
        }

        for (int i = 0, n = blocks.size(); i < n; i++) {
            Object block = blocks.get(i);
            if (block == null) continue;
            BlockMeta meta = resolveBlockMeta(block.getClass());
            if (meta == null || meta.staticLayoutField == null) continue;
            StaticLayout orig = readStaticLayout(block, meta.staticLayoutField);
            if (orig == null || isBlankText(orig.getText())) continue;

            StaticLayout masked = ScreenPrivacyLayoutFactory.getOrBuildMaskedLayout(
                    orig, style, TextRole.MESSAGE_BODY, seed + i, false, false, false);
            if (masked != null && masked != orig
                    && writeField(block, meta.staticLayoutField, masked)) {
                if (restores == null) restores = new ArrayList<>(6);
                restores.add(new FieldRestore(block, meta.staticLayoutField, orig));
            }
            if (meta.atomicRefField != null) {
                Object rawRef = readField(block, meta.atomicRefField);
                if (rawRef instanceof AtomicReference<?>) {
                    AtomicReference<Object> ref = (AtomicReference<Object>) rawRef;
                    Object prev = ref.get();
                    if (prev != null) {
                        ref.set(null);
                        if (atomicRestores == null) atomicRestores = new ArrayList<>(4);
                        atomicRestores.add(new AtomicRefRestore(ref, prev));
                    }
                }
            }
        }

        if (restores != null) {
            param.setObjectExtra(EXTRA_FIELD_RESTORES, restores);
        }
        if (atomicRestores != null) {
            param.setObjectExtra(EXTRA_ATOMIC_RESTORES, atomicRestores);
        }
    }

    private static boolean isBlankText(CharSequence cs) {
        if (cs == null || cs.length() == 0) return true;
        for (int i = 0, n = cs.length(); i < n; i++) {
            if (!Character.isWhitespace(cs.charAt(i))) return false;
        }
        return true;
    }

    private static Object readMessageObject(Object cell) {
        if (cell == null) return null;
        Method m = chatMsgCellGetMsgMethod;
        if (m != null) {
            try {
                Object res = m.invoke(cell);
                if (res != null) return res;
            } catch (Throwable ignored) {}
        }
        return MappedReflect.getObject(cell, "ChatMessageCell", "currentMessageObject");
    }

    private static boolean isChatMessageAvatar(View cell, Object ir) {
        Method m = chatMsgCellGetAvatarMethod;
        if (m == null) return false;
        try {
            return m.invoke(cell) == ir;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isStickerMessage(Object msgObj) {
        if (msgObj == null || stickerAttrClass == null) return false;
        try {
            Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
            if (owner == null) return false;
            Object media = readNamedObject(owner, "media");
            if (media == null) return false;
            Object doc = readNamedObject(media, "document");
            if (doc == null) return false;
            Object attrs = readNamedObject(doc, "attributes");
            if (attrs instanceof List<?>) {
                for (Object attr : (List<?>) attrs) {
                    if (attr != null && stickerAttrClass.isInstance(attr)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static AvatarTag buildAvatarTag(Object entity) {
        long id = 0L;
        boolean isGroup = false;
        boolean isChannel = false;
        boolean isBot = false;
        try {
            String clsName = entity.getClass().getName();
            if (clsName.contains("User")) {
                id = MappedReflect.getLong(entity, "TLRPC$User", "id", readNamedLong(entity, "id", 0L));
                isBot = MappedReflect.getBoolean(entity, "TLRPC$User", "bot", false);
            } else {
                id = MappedReflect.getLong(entity, "TLRPC$Chat", "id", readNamedLong(entity, "id", 0L));
                boolean megagroup = readNamedBoolean(entity, "megagroup", false);
                boolean broadcast = readNamedBoolean(entity, "broadcast", false);
                isChannel = broadcast && !megagroup;
                isGroup = !isChannel;
            }
        } catch (Throwable ignored) {}
        if (id == 0L) {
            id = System.identityHashCode(entity);
        }
        return new AvatarTag(id, isGroup, isChannel, isBot);
    }

    private static AvatarTag readDialogCellAvatarTag(Object dialogCell) {
        if (dialogCell == null) return null;
        for (Field f : dialogCellImageReceiverFields) {
            Object ir = readField(dialogCell, f);
            if (ir == null) continue;
            AvatarTag tag = AVATAR_TAGS.get(ir);
            if (tag != null) return tag;
        }
        return null;
    }

    private static boolean hasPhotoOrBitmapContent(Object ir) {
        if (ir == null) return false;
        for (Field f : imageReceiverBitmapFields) {
            if (readField(ir, f) != null) return true;
        }
        Class<?> adCls = avatarDrawableClass;
        for (Field f : imageReceiverDrawableFields) {
            Object d = readField(ir, f);
            if (d != null && (adCls == null || !adCls.isInstance(d))) {
                return true;
            }
        }
        return false;
    }

    private static Field resolveTextLayoutBlocksField(Object msgObj) {
        Class<?> cls = msgObj.getClass();
        Field cached = MSG_BLOCKS_LIST_CACHE.get(cls);
        if (cached != null) {
            return cached == MISSING_FIELD_SENTINEL ? null : cached;
        }
        for (Field f : cls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || !ArrayList.class.isAssignableFrom(f.getType())) {
                continue;
            }
            f.setAccessible(true);
            Object val = readField(msgObj, f);
            if (!(val instanceof List<?>) || ((List<?>) val).isEmpty()) continue;
            Object first = ((List<?>) val).get(0);
            if (first == null) continue;
            BlockMeta meta = resolveBlockMeta(first.getClass());
            if (meta != null && meta.staticLayoutField != null) {
                MSG_BLOCKS_LIST_CACHE.put(cls, f);
                return f;
            }
        }
        return null;
    }

    private static BlockMeta resolveBlockMeta(Class<?> blockCls) {
        BlockMeta cached = BLOCK_META_CACHE.get(blockCls);
        if (cached != null) {
            return cached.staticLayoutField != null ? cached : null;
        }
        int fieldCount = blockCls.getDeclaredFields().length;
        if (fieldCount < 5 || fieldCount > 60) {
            BLOCK_META_CACHE.put(blockCls, new BlockMeta(null, null));
            return null;
        }
        Field slField = null;
        Field refField = null;
        int slCount = 0;
        for (Field f : blockCls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            if (f.getType() == StaticLayout.class) {
                slCount++;
                if (slField == null) {
                    f.setAccessible(true);
                    slField = f;
                }
            } else if (f.getType() == AtomicReference.class && refField == null) {
                f.setAccessible(true);
                refField = f;
            }
        }
        BlockMeta meta = (slCount == 1) ? new BlockMeta(slField, refField) : new BlockMeta(null, null);
        BLOCK_META_CACHE.put(blockCls, meta);
        return meta.staticLayoutField != null ? meta : null;
    }

    private static long readDialogId(Object dialogCell) {
        Method m = dialogCellGetIdMethod;
        if (m == null || dialogCell == null) return 0L;
        try {
            Object res = m.invoke(dialogCell);
            return res instanceof Long ? (Long) res : 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static long computeMessageSeed(Object msgObj) {
        if (msgObj == null) return 0L;
        try {
            Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
            if (owner != null) {
                int id = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
                return id * 2654435761L;
            }
        } catch (Throwable ignored) {}
        return System.identityHashCode(msgObj);
    }

    private static CharSequence readSimpleTvText(View stv) {
        Method m = simpleTvGetTextMethod;
        if (m == null || stv == null) return null;
        try {
            Object res = m.invoke(stv);
            return res instanceof CharSequence ? (CharSequence) res : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static StaticLayout readStaticLayout(Object target, Field f) {
        Object val = readField(target, f);
        return val instanceof StaticLayout ? (StaticLayout) val : null;
    }

    private static Object readField(Object target, Field f) {
        if (target == null || f == null) return null;
        try {
            return f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean writeField(Object target, Field f, Object value) {
        if (target == null || f == null) return false;
        try {
            f.set(target, value);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static void restoreFields(Object extra) {
        if (!(extra instanceof List<?>)) return;
        List<FieldRestore> list = (List<FieldRestore>) extra;
        for (int i = list.size() - 1; i >= 0; i--) {
            FieldRestore r = list.get(i);
            writeField(r.target, r.field, r.original);
        }
    }

    @SuppressWarnings("unchecked")
    private static void restoreArrayElements(Object extra) {
        if (!(extra instanceof List<?>)) return;
        List<ArrayElementRestore> list = (List<ArrayElementRestore>) extra;
        for (int i = list.size() - 1; i >= 0; i--) {
            ArrayElementRestore r = list.get(i);
            r.array[r.index] = r.original;
        }
    }

    @SuppressWarnings("unchecked")
    private static void restoreAtomicRefs(Object extra) {
        if (!(extra instanceof List<?>)) return;
        List<AtomicRefRestore> list = (List<AtomicRefRestore>) extra;
        for (int i = list.size() - 1; i >= 0; i--) {
            AtomicRefRestore r = list.get(i);
            r.ref.set(r.original);
        }
    }

    private static List<Field> collectNonStaticFieldsOfType(
            Class<?> cls, Class<?> targetType, Set<String> excludedNames) {
        List<Field> out = new ArrayList<>();
        for (Class<?> c = cls; c != null && c != Object.class && c != View.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (f.getType() != targetType) continue;
                if (excludedNames != null && excludedNames.contains(f.getName())) continue;
                f.setAccessible(true);
                out.add(f);
            }
        }
        return out;
    }

    private static Object readNamedObject(Object target, String name) {
        Field f = ReflectHelper.findFieldIfExists(target.getClass(), name);
        if (f == null) return null;
        f.setAccessible(true);
        return readField(target, f);
    }

    private static long readNamedLong(Object target, String name, long def) {
        Field f = ReflectHelper.findFieldIfExists(target.getClass(), name);
        if (f == null || f.getType() != long.class) return def;
        try {
            f.setAccessible(true);
            return f.getLong(target);
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static float readFloatField(Object target, Field f, float def) {
        if (target == null || f == null) return def;
        try {
            return f.getFloat(target);
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static boolean readNamedBoolean(Object target, String name, boolean def) {
        Field f = ReflectHelper.findFieldIfExists(target.getClass(), name);
        if (f == null || f.getType() != boolean.class) return def;
        try {
            f.setAccessible(true);
            return f.getBoolean(target);
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static void addIfNonEmpty(Set<String> set, String value) {
        if (value != null && !value.isEmpty()) {
            set.add(value);
        }
    }
}
