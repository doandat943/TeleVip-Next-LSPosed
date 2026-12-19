package com.magiii.televipnext.features.messages.confirm;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.config.NativeConfigBinding;
import com.magiii.televipnext.core.config.NativeConfigController;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;
import com.magiii.televipnext.xposed.pipelines.SendMessagePipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * Intercepts outgoing stickers, GIFs, voice messages, round video messages, and 1-on-1 voice/video
 * calls to prompt for confirmation before executing.
 *
 * <p>Architecture:
 * <ul>
 *     <li><b>UI layer ({@code ChatActivityEnterView#onStickerSelected} &amp;
 *         {@code EmojiViewDelegate#onGifSelected})</b>: intercepts sticker and GIF taps BEFORE
 *         Telegram clears reply/quote state, clears input text, closes search, or bumps recent
 *         stickers/GIFs, so cancelling leaves the composer untouched.</li>
 *     <li><b>Transport layer ({@code SendMessagesHelper#sendMessage(SendMessageParams)})</b>:
 *         universal safety net covering voice messages (AudioRecorder V1/V2, view-once,
 *         raise-to-speak), round videos ({@code InstantCameraView}), empty-chat greeting stickers,
 *         inline {@code @gif}/{@code @sticker} bots, {@code StickersAlert}, third-party keyboards
 *         (Gboard/Samsung Keyboard), and Secret Chats, while excluding retries, gallery muted
 *         videos ({@code videoEditedInfo != null}), and {@code ForwardAsCopyHelper} copies.</li>
 *     <li><b>Call layer ({@code VoIPHelper#startCall(User, ...)})</b>: guards against active calls
 *         with the same user, frozen accounts, privacy-forbidden calls, airplane mode, flaky
 *         network auto-retries ({@code VoIPPendingCall}), permission-grant retries, and forks that
 *         already have their own native call confirmation turned on.</li>
 * </ul>
 */
public final class ConfirmSendingHooks {

    private static final long BYPASS_TTL_MS = 30_000L;
    private static final long UI_CONFIRM_KIND_TTL_MS = 5_000L;
    private static final long CALL_GRACE_TTL_MS = 45_000L;
    private static final int MAX_BYPASS_ENTRIES = 48;
    private static final int CONNECTION_STATE_CONNECTED = 3;

    private static final NativeConfigBinding NEKO_ASK_BEFORE_CALL =
            NativeConfigBinding.nekoConfigItem("tw.nekomimi.nekogram.NekoConfig", "AskBeforeCalling");
    private static final NativeConfigBinding MOMO_ASK_BEFORE_CALL =
            NativeConfigBinding.nekoConfigItem("moe.hx030.momogram.MomoConfig", "AskBeforeCalling");
    private static final NativeConfigBinding INU_CALL_CONFIRMATION =
            NativeConfigBinding.inuConfigItem("desu.inugram.InuConfig", "call_confirmation");

    private static final class BypassEntry {
        final WeakReference<Object> ref;
        final long expiresAt;

        BypassEntry(Object target, long expiresAt) {
            this.ref = new WeakReference<>(target);
            this.expiresAt = expiresAt;
        }
    }

    private static final class UiConfirmedSendSlot {
        final long peerId;
        final int kind;
        final long expiresAt;

        UiConfirmedSendSlot(long peerId, int kind, long expiresAt) {
            this.peerId = peerId;
            this.kind = kind;
            this.expiresAt = expiresAt;
        }
    }

    private static final class CallGraceToken {
        final long userKey;
        final boolean videoCall;
        final long expiresAt;

        CallGraceToken(long userKey, boolean videoCall, long expiresAt) {
            this.userKey = userKey;
            this.videoCall = videoCall;
            this.expiresAt = expiresAt;
        }
    }

    private static final Object INIT_LOCK = new Object();
    private static final Object DIALOG_LOCK = new Object();
    private static final List<BypassEntry> BYPASSED_OBJECTS = new ArrayList<>();
    private static final ThreadLocal<Boolean> UI_STICKER_BYPASS = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> UI_GIF_BYPASS = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> UI_BOT_COMMAND_BYPASS = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> CALL_BYPASS = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> MESSAGE_REACTION_BYPASS = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> STORY_REACTION_BYPASS = new ThreadLocal<>();

    private static volatile boolean initialized = false;
    private static volatile UiConfirmedSendSlot pendingUiConfirmedSlot = null;
    private static volatile CallGraceToken pendingCallGrace = null;
    private static WeakReference<Dialog> activeDialogRef = null;

    private static volatile Class<?> customEmojiAttrClass;
    private static volatile Class<?> stickerAttrClass;
    private static volatile Class<?> animatedAttrClass;
    private static volatile Class<?> audioAttrClass;
    private static volatile Class<?> videoAttrClass;
    private static volatile boolean attrClassesLoaded = false;

    private ConfirmSendingHooks() {}

    public static void init() {
        if (initialized) return;
        synchronized (INIT_LOCK) {
            if (initialized) return;
            initialized = true;
            installEnterViewStickerHook();
            installEnterViewGifHook();
            installEnterViewBotCommandHook();
            installSendMessageHook();
            installVoipCallHook();
            installMessageReactionHook();
            installStoryReactionHook();
            installPaidReactionHook();
        }
    }

    private static long monotonicMs() {
        return System.nanoTime() / 1_000_000L;
    }

    /**
     * Marks a {@code SendMessageParams} or {@code TLRPC$Document} instance as already approved so
     * {@code SendMessagesHelper#sendMessage(SendMessageParams)} lets it pass through without
     * prompting again (used by UI confirmation replays, paid-message retries, and
     * {@code ForwardAsCopyHelper}).
     */
    public static void markBypass(Object obj) {
        if (obj == null) return;
        long now = monotonicMs();
        long expires = now + BYPASS_TTL_MS;
        synchronized (BYPASSED_OBJECTS) {
            pruneBypassLocked(now);
            for (int i = 0; i < BYPASSED_OBJECTS.size(); i++) {
                if (BYPASSED_OBJECTS.get(i).ref.get() == obj) {
                    BYPASSED_OBJECTS.set(i, new BypassEntry(obj, expires));
                    return;
                }
            }
            if (BYPASSED_OBJECTS.size() >= MAX_BYPASS_ENTRIES) {
                BYPASSED_OBJECTS.remove(0);
            }
            BYPASSED_OBJECTS.add(new BypassEntry(obj, expires));
        }
    }

    static boolean consumeBypass(Object obj) {
        if (obj == null) return false;
        long now = monotonicMs();
        synchronized (BYPASSED_OBJECTS) {
            pruneBypassLocked(now);
            Iterator<BypassEntry> it = BYPASSED_OBJECTS.iterator();
            while (it.hasNext()) {
                BypassEntry entry = it.next();
                if (entry.ref.get() == obj) {
                    it.remove();
                    return true;
                }
            }
            return false;
        }
    }

    private static void pruneBypassLocked(long now) {
        Iterator<BypassEntry> it = BYPASSED_OBJECTS.iterator();
        while (it.hasNext()) {
            BypassEntry entry = it.next();
            if ((entry.expiresAt - now) <= 0L || entry.ref.get() == null) {
                it.remove();
            }
        }
    }

    private static void markUiConfirmedKind(long peerId, int kind) {
        pendingUiConfirmedSlot = new UiConfirmedSendSlot(
                peerId, kind, monotonicMs() + UI_CONFIRM_KIND_TTL_MS);
    }

    private static boolean consumeUiConfirmedKind(long peerId, int kind) {
        UiConfirmedSendSlot slot = pendingUiConfirmedSlot;
        if (slot == null) return false;
        long now = monotonicMs();
        if ((slot.expiresAt - now) <= 0L) {
            pendingUiConfirmedSlot = null;
            return false;
        }
        if (slot.kind == kind && (slot.peerId == 0L || peerId == 0L || slot.peerId == peerId)) {
            pendingUiConfirmedSlot = null;
            return true;
        }
        return false;
    }

    private static boolean isConfirmDialogShowing() {
        synchronized (DIALOG_LOCK) {
            Dialog d = activeDialogRef != null ? activeDialogRef.get() : null;
            if (d != null && d.isShowing()) {
                return true;
            }
            activeDialogRef = null;
            return false;
        }
    }

    private static void trackActiveDialog(Dialog dialog, Runnable onCancelledDismiss) {
        if (dialog == null) return;
        synchronized (DIALOG_LOCK) {
            activeDialogRef = new WeakReference<>(dialog);
        }
        dialog.setOnDismissListener(d -> {
            synchronized (DIALOG_LOCK) {
                if (activeDialogRef != null && activeDialogRef.get() == d) {
                    activeDialogRef = null;
                }
            }
            if (onCancelledDismiss != null) {
                onCancelledDismiss.run();
            }
        });
    }

    // =========================================================================
    // 1. UI-layer Sticker hook (ChatActivityEnterView#onStickerSelected)
    // =========================================================================

    private static void installEnterViewStickerHook() {
        try {
            Class<?> enterCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW, Utils.classLoader, false);
            if (enterCls == null) return;

            String methodName = Obfuscate.getMethodName("ChatActivityEnterView", "onStickerSelected");
            Method target = findOnStickerSelectedMethod(enterCls, methodName);
            if (target == null) return;

            XposedCompat.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(UI_STICKER_BYPASS.get())) return;
                    ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                    if (!cfg.enabled || !cfg.sticker) return;
                    if (param.args == null || param.args.length < 8) return;

                    Object doc = param.args[0];
                    if (doc == null) return;
                    if (classifyDocument(doc, false) != ConfirmSendingConfig.KIND_STICKER) return;

                    if (isConfirmDialogShowing()) {
                        param.setResult(null);
                        return;
                    }

                    Activity activity = AndroidHelpers.resolveActivityFromView(param.thisObject);
                    if (activity == null) return;

                    long dialogId = MappedReflect.getLong(param.thisObject, "ChatActivityEnterView", "dialog_id");
                    Object enterView = param.thisObject;
                    Object[] argsCopy = param.args.clone();
                    Method hookedMethod = param.method instanceof Method ? (Method) param.method : target;
                    param.setResult(null);

                    showUiConfirmedPrompt(
                            activity,
                            ConfirmSendingConfig.KIND_STICKER,
                            dialogId,
                            "",
                            () -> {
                                markBypass(doc);
                                markUiConfirmedKind(dialogId, ConfirmSendingConfig.KIND_STICKER);
                                UI_STICKER_BYPASS.set(Boolean.TRUE);
                                try {
                                    hookedMethod.setAccessible(true);
                                    hookedMethod.invoke(enterView, argsCopy);
                                } catch (Throwable t) {
                                    Logger.e(t);
                                } finally {
                                    UI_STICKER_BYPASS.remove();
                                }
                            },
                            null);
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Method findOnStickerSelectedMethod(Class<?> enterCls, String methodName) {
        Class<?> docCls = ClassLoad.getClass(ClassNames.TLRPC_DOCUMENT, Utils.classLoader, false);
        for (Method m : enterCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            if (!m.getName().equals(methodName)) continue;
            int len = m.getParameterCount();
            if (len != 8 && len != 9) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (docCls != null && pt[0] != docCls) continue;
            if (pt[1] == String.class && pt[2] == Object.class
                    && pt[4] == boolean.class && pt[5] == boolean.class
                    && pt[6] == int.class && pt[7] == int.class
                    && (len == 8 || pt[8] == boolean.class)) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    // =========================================================================
    // 2. UI-layer GIF hook (ChatActivityEnterView$EmojiViewDelegate#onGifSelected)
    // =========================================================================

    private static void installEnterViewGifHook() {
        try {
            Class<?> delCls = ClassLoad.getClass(
                    ClassNames.CHAT_ACTIVITY_ENTER_VIEW_EMOJI_DELEGATE, Utils.classLoader, false);
            if (delCls == null) return;

            String methodName = Obfuscate.getMethodName("ChatActivityEnterView$EmojiViewDelegate", "onGifSelected");
            Method target = findOnGifSelectedMethod(delCls, methodName);
            if (target == null) return;

            XposedCompat.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(UI_GIF_BYPASS.get())) return;
                    ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                    if (!cfg.enabled || !cfg.gif) return;
                    if (param.args == null || param.args.length < 7) return;

                    Object gifObj = param.args[1];
                    if (gifObj == null) return;

                    if (isConfirmDialogShowing()) {
                        param.setResult(null);
                        return;
                    }

                    Object outerEnterView = MappedReflect.getObject(
                            param.thisObject, "ChatActivityEnterView$EmojiViewDelegate", "outerEnterView");
                    Activity activity = AndroidHelpers.resolveActivityFromView(outerEnterView);
                    if (activity == null) {
                        activity = AndroidHelpers.resolveActivityFromView(param.args[0]);
                    }
                    if (activity == null) return;

                    long dialogId = MappedReflect.getLong(outerEnterView, "ChatActivityEnterView", "dialog_id");
                    Object delegateObj = param.thisObject;
                    Object[] argsCopy = param.args.clone();
                    Method hookedMethod = param.method instanceof Method ? (Method) param.method : target;
                    param.setResult(null);

                    showUiConfirmedPrompt(
                            activity,
                            ConfirmSendingConfig.KIND_GIF,
                            dialogId,
                            "",
                            () -> {
                                Object innerDoc = readBotResultDocument(gifObj);
                                markBypass(innerDoc != null ? innerDoc : gifObj);
                                markUiConfirmedKind(dialogId, ConfirmSendingConfig.KIND_GIF);
                                UI_GIF_BYPASS.set(Boolean.TRUE);
                                try {
                                    hookedMethod.setAccessible(true);
                                    hookedMethod.invoke(delegateObj, argsCopy);
                                } catch (Throwable t) {
                                    Logger.e(t);
                                } finally {
                                    UI_GIF_BYPASS.remove();
                                }
                            },
                            null);
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Method findOnGifSelectedMethod(Class<?> delCls, String methodName) {
        Method best = null;
        for (Method m : delCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            if (!m.getName().equals(methodName)) continue;
            int len = m.getParameterCount();
            if (len != 9 && len != 10) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt[0] == View.class && pt[1] == Object.class && pt[2] == String.class
                    && pt[3] == Object.class && pt[4] == boolean.class
                    && pt[5] == int.class && pt[6] == int.class) {
                if (best == null || len > best.getParameterCount()) {
                    best = m;
                }
            }
        }
        if (best != null) {
            best.setAccessible(true);
        }
        return best;
    }

    // =========================================================================
    // 2B. UI-layer Bot Command hook (ChatActivityEnterView#setCommand)
    // =========================================================================

    private static void installEnterViewBotCommandHook() {
        try {
            Class<?> enterCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW, Utils.classLoader, false);
            if (enterCls == null) return;

            String methodName = Obfuscate.getMethodName("ChatActivityEnterView", "setCommand");
            Method target = findSetCommandMethod(enterCls, methodName);
            if (target == null) return;

            XposedCompat.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(UI_BOT_COMMAND_BYPASS.get())) return;
                    ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                    if (!cfg.isKindEnabled(ConfirmSendingConfig.KIND_BOT_COMMAND)) return;
                    if (param.args == null || param.args.length != 4) return;
                    if (!(param.args[1] instanceof String) || !(param.args[2] instanceof Boolean)) return;
                    // Long-press only fills the composer input box and does not send a message.
                    if (Boolean.TRUE.equals(param.args[2])) return;

                    String rawCommand = ((String) param.args[1]).trim();
                    if (!ConfirmSendingConfig.isBotCommandMessage(rawCommand)) return;
                    if (param.thisObject instanceof View
                            && ((View) param.thisObject).getVisibility() != View.VISIBLE) {
                        return;
                    }

                    if (isConfirmDialogShowing()) {
                        param.setResult(null);
                        return;
                    }

                    Activity activity = AndroidHelpers.resolveActivityFromView(param.thisObject);
                    if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                        activity = Utils.getCurrentActivity();
                    }
                    if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

                    long dialogId = MappedReflect.getLong(param.thisObject, "ChatActivityEnterView", "dialog_id");
                    boolean includeUsername = Boolean.TRUE.equals(param.args[3]);
                    String displayCommand = resolveDisplayedBotCommand(
                            param.args[0], rawCommand, dialogId, includeUsername);
                    Object enterView = param.thisObject;
                    Object[] argsCopy = param.args.clone();
                    Method hookedMethod = param.method instanceof Method ? (Method) param.method : target;
                    param.setResult(null);

                    showUiConfirmedPrompt(
                            activity,
                            ConfirmSendingConfig.KIND_BOT_COMMAND,
                            dialogId,
                            displayCommand,
                            () -> {
                                markUiConfirmedKind(dialogId, ConfirmSendingConfig.KIND_BOT_COMMAND);
                                replayMethodWithBypass(UI_BOT_COMMAND_BYPASS, hookedMethod, enterView, argsCopy);
                            },
                            null);
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static Method findSetCommandMethod(Class<?> enterCls, String methodName) {
        if (enterCls == null) return null;
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        Method exact = null;
        Method fallback = null;
        for (Method m : enterCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            if (m.getParameterCount() != 4) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (msgObjCls != null ? pt[0] != msgObjCls : pt[0].isPrimitive()) continue;
            if (pt[1] != String.class || pt[2] != boolean.class || pt[3] != boolean.class) continue;
            if ((methodName != null && m.getName().equals(methodName)) || "setCommand".equals(m.getName())) {
                exact = m;
                break;
            }
            if (fallback == null) {
                fallback = m;
            }
        }
        Method chosen = exact != null ? exact : fallback;
        if (chosen != null) {
            chosen.setAccessible(true);
        }
        return chosen;
    }

    private static String resolveDisplayedBotCommand(
            Object messageObject, String rawCommand, long dialogId, boolean includeUsername) {
        if (rawCommand == null) return "";
        String cmd = rawCommand.trim();
        if (cmd.contains("@") || messageObject == null || dialogId >= 0L || !includeUsername) {
            return cmd;
        }
        try {
            Object owner = MappedReflect.getObject(messageObject, "MessageObject", "messageOwner");
            Object fromId = MappedReflect.getObject(owner, "TLRPC$Message", "from_id");
            long fromUserId = MappedReflect.getLong(fromId, "TLRPC$Peer", "user_id");
            if (fromUserId > 0L) {
                Object mcRaw = getMessagesControllerRaw(UserConfig.getSelectedAccount());
                if (mcRaw != null) {
                    Object user = new MessagesController(mcRaw).getUser(fromUserId);
                    if (user != null && MappedReflect.getBoolean(user, "TLRPC$User", "bot", false)) {
                        String botUsername = MappedReflect.getString(user, "TLRPC$User", "username");
                        if (botUsername != null && !botUsername.trim().isEmpty()) {
                            return cmd + "@" + botUsername.trim();
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return cmd;
    }

    // =========================================================================
    // 3. Transport-layer safety net (SendMessagesHelper#sendMessage(SendMessageParams))
    // =========================================================================

    private static void installSendMessageHook() {
        try {
            SendMessagePipeline.register("confirm_sending", SendMessagePipeline.PRIORITY_CONFIRM_SENDING, ctx -> {
                ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                if (!cfg.enabled) return;
                Object sendParams = ctx.sendParams;
                if (consumeBypass(sendParams)) return;

                // Skip failed-message retries so retrying an already-queued message never re-prompts.
                if (MappedReflect.getObject(sendParams, "SendMessageParams", "retryMessageObject") != null) {
                    return;
                }

                Object document = MappedReflect.getObject(sendParams, "SendMessageParams", "document");
                if (document == null) {
                    handleOneTapBotCommandSend(ctx, cfg, sendParams);
                    return;
                }

                boolean hasVideoEditedInfo =
                        MappedReflect.getObject(sendParams, "SendMessageParams", "videoEditedInfo") != null;
                int kind = classifyDocument(document, hasVideoEditedInfo);
                long peerId = MappedReflect.getLong(sendParams, "SendMessageParams", "peer");
                if (consumeBypass(document)) {
                    consumeUiConfirmedKind(peerId, kind);
                    return;
                }
                if (!cfg.isKindEnabled(kind)) return;

                if ((kind == ConfirmSendingConfig.KIND_STICKER || kind == ConfirmSendingConfig.KIND_GIF)
                        && consumeUiConfirmedKind(peerId, kind)) {
                    return;
                }

                String tempFilePath = (kind == ConfirmSendingConfig.KIND_VOICE
                        || kind == ConfirmSendingConfig.KIND_ROUND_VIDEO)
                        ? MappedReflect.getString(sendParams, "SendMessageParams", "path") : null;

                if (isConfirmDialogShowing()) {
                    ctx.cancel();
                    cleanupTempCacheFileIfSafe(Utils.getCurrentActivity(), tempFilePath);
                    return;
                }

                Activity activity = Utils.getCurrentActivity();
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                    // Fail-open when no live window can display the prompt.
                    return;
                }

                String durationText = (kind == ConfirmSendingConfig.KIND_VOICE
                        || kind == ConfirmSendingConfig.KIND_ROUND_VIDEO)
                        ? extractDocumentDurationText(document) : "";

                Object smhInstance = ctx.helper;
                Method hookedMethod = ctx.targetMethod != null ? ctx.targetMethod : SendMessagePipeline.getTargetMethod();
                ctx.cancel();

                Runnable showPrompt = () -> presentSendConfirmation(
                        kind, peerId, durationText, tempFilePath, smhInstance, hookedMethod, sendParams);
                if (MainThread.isMainThread()) {
                    showPrompt.run();
                } else {
                    MainThread.post(showPrompt);
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Transport safety net for one-tap bot command sends (Bot Commands Menu, '/' autocomplete
     * popup, and clients where {@code ChatActivityEnterView#setCommand} was not hooked).
     * Manual typing + Send button populates {@code sendAnimationData}, so manually typed commands
     * pass through without prompting.
     */
    private static void handleOneTapBotCommandSend(
            SendMessagePipeline.SendContext ctx,
            ConfirmSendingConfig.Config cfg,
            Object sendParams) {
        if (!cfg.isKindEnabled(ConfirmSendingConfig.KIND_BOT_COMMAND)) return;
        if (MappedReflect.getObject(sendParams, "SendMessageParams", "photo") != null
                || MappedReflect.getObject(sendParams, "SendMessageParams", "location") != null
                || MappedReflect.getObject(sendParams, "SendMessageParams", "user") != null) {
            return;
        }
        if (MappedReflect.getObject(sendParams, "SendMessageParams", "sendAnimationData") != null) {
            return;
        }
        String rawMsg = MappedReflect.getString(sendParams, "SendMessageParams", "message");
        if (!ConfirmSendingConfig.isBotCommandMessage(rawMsg)) return;

        long peerId = MappedReflect.getLong(sendParams, "SendMessageParams", "peer");
        if (consumeUiConfirmedKind(peerId, ConfirmSendingConfig.KIND_BOT_COMMAND)) {
            return;
        }
        if (isConfirmDialogShowing()) {
            ctx.cancel();
            return;
        }
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        String commandText = rawMsg.trim();
        Object smhInstance = ctx.helper;
        Method hookedMethod = ctx.targetMethod != null ? ctx.targetMethod : SendMessagePipeline.getTargetMethod();
        ctx.cancel();

        Runnable showPrompt = () -> presentSendConfirmation(
                ConfirmSendingConfig.KIND_BOT_COMMAND, peerId, commandText, null,
                smhInstance, hookedMethod, sendParams);
        if (MainThread.isMainThread()) {
            showPrompt.run();
        } else {
            MainThread.post(showPrompt);
        }
    }

    private static void presentSendConfirmation(
            int kind,
            long peerId,
            String durationText,
            String tempFilePath,
            Object smhInstance,
            Method sendMethod,
            Object sendParams) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            replaySendMessage(smhInstance, sendMethod, sendParams);
            return;
        }
        if (isConfirmDialogShowing()) {
            cleanupTempCacheFileIfSafe(activity, tempFilePath);
            return;
        }

        String previewAudioPath = (kind == ConfirmSendingConfig.KIND_VOICE) ? tempFilePath : null;
        Runnable cleanupOnCancel = () -> cleanupTempCacheFileIfSafe(activity, tempFilePath);
        showUiConfirmedPrompt(
                activity,
                kind,
                peerId,
                durationText,
                previewAudioPath,
                () -> replaySendMessage(smhInstance, sendMethod, sendParams),
                cleanupOnCancel);
    }

    private static void showUiConfirmedPrompt(
            Activity activity,
            int kind,
            long peerId,
            String durationText,
            Runnable onConfirm,
            Runnable onCancel) {
        showUiConfirmedPrompt(activity, kind, peerId, durationText, null, onConfirm, onCancel);
    }

    private static void showUiConfirmedPrompt(
            Activity activity,
            int kind,
            long peerId,
            String durationText,
            String previewAudioPath,
            Runnable onConfirm,
            Runnable onCancel) {
        String title = Translator.get(Keys.ConfirmSending);
        String recipientName = resolveRecipientDisplayName(peerId);
        String message = buildSendPromptMessage(kind, recipientName, durationText);

        VoicePreviewController voicePreview = (kind == ConfirmSendingConfig.KIND_VOICE
                && canPreviewAudioFile(previewAudioPath))
                ? VoicePreviewController.tryCreate(activity, previewAudioPath, durationText, message)
                : null;
        Runnable releaseVoice = voicePreview != null ? voicePreview::release : () -> {};

        AtomicBoolean confirmed = new AtomicBoolean(false);
        AtomicBoolean cancelled = new AtomicBoolean(false);
        Runnable runCancelOnce = () -> {
            releaseVoice.run();
            if (!confirmed.get() && cancelled.compareAndSet(false, true) && onCancel != null) {
                onCancel.run();
            }
        };

        UiDialog.Builder builder = new UiDialog.Builder(activity)
                .setTitle(title);
        if (voicePreview != null) {
            builder.setMessage(null).setView(voicePreview.rootView);
        } else {
            builder.setMessage(message);
        }
        Dialog dialog = builder
                .setNegativeButton(Translator.get(Keys.Cancel), runCancelOnce)
                .setPositiveButton(Translator.get(Keys.ConfirmSendAction), () -> {
                    if (confirmed.compareAndSet(false, true)) {
                        releaseVoice.run();
                        if (onConfirm != null) {
                            onConfirm.run();
                        }
                    }
                })
                .show();

        if (dialog != null) {
            // Post dismiss cleanup so positiveAction (which runs right after dialog.dismiss()
            // in UiDialog) always sets confirmed=true first, even on synchronous dismiss dispatch,
            // while releasing MediaPlayer synchronously before Send or file cleanup touches the file.
            Runnable dismissHook = () -> {
                releaseVoice.run();
                if (onCancel != null) {
                    MainThread.post(runCancelOnce);
                }
            };
            trackActiveDialog(dialog, dismissHook);
        } else {
            releaseVoice.run();
            if (kind == ConfirmSendingConfig.KIND_PAID_REACTION) {
                runCancelOnce.run();
            } else if (onConfirm != null) {
                // Fail-open if dialog construction failed on non-paid sends so the user's message is not dropped.
                onConfirm.run();
            }
        }
    }

    static boolean canPreviewAudioFile(String path) {
        if (path == null || path.trim().isEmpty()) return false;
        try {
            File f = new File(path);
            return f.isFile() && f.length() > 0L;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String formatPlaybackTimeMs(int ms) {
        int totalSec = Math.max(0, ms) / 1000;
        int minutes = totalSec / 60;
        int seconds = totalSec % 60;
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    private static final class VoicePreviewController {
        private static final int SEEK_SCALE = 1000;

        final View rootView;
        private final MediaPlayer mediaPlayer;
        private final TextView playBtn;
        private final UiDesign.UiSliderView seekSlider;
        private final TextView timeView;
        private final AtomicBoolean released = new AtomicBoolean(false);
        private boolean prepared;
        private boolean failed;
        private boolean playWhenPrepared;
        private int durationMs;
        private final String fallbackTotalText;

        private final Runnable progressTicker = new Runnable() {
            @Override
            public void run() {
                if (released.get() || failed || !prepared) return;
                try {
                    if (mediaPlayer.isPlaying()) {
                        int pos = Math.max(0, mediaPlayer.getCurrentPosition());
                        if (!seekSlider.isDragging()) {
                            seekSlider.setValue(msToProgress(pos));
                            updateTimeLabel(pos);
                        }
                        MainThread.postDelayed(this, 100L);
                    }
                } catch (Throwable ignored) {}
            }
        };

        private VoicePreviewController(
                View rootView,
                MediaPlayer mediaPlayer,
                TextView playBtn,
                UiDesign.UiSliderView seekSlider,
                TextView timeView,
                String fallbackTotalText) {
            this.rootView = rootView;
            this.mediaPlayer = mediaPlayer;
            this.playBtn = playBtn;
            this.seekSlider = seekSlider;
            this.timeView = timeView;
            this.fallbackTotalText = (fallbackTotalText != null && !fallbackTotalText.trim().isEmpty())
                    ? fallbackTotalText.trim()
                    : "0:00";
        }

        static VoicePreviewController tryCreate(
                Activity activity,
                String audioPath,
                String durationText,
                String promptMessage) {
            MediaPlayer mp = null;
            try {
                mp = new MediaPlayer();
                mp.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
                mp.setDataSource(audioPath);
            } catch (Throwable t) {
                if (mp != null) {
                    try { mp.release(); } catch (Throwable ignored) {}
                }
                Logger.w("Voice preview setup skipped: " + t.getMessage());
                return null;
            }

            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();

            LinearLayout container = new LinearLayout(activity);
            container.setOrientation(LinearLayout.VERTICAL);

            TextView msgTv = new TextView(activity);
            msgTv.setText(promptMessage);
            msgTv.setTextColor(p.textSecondary);
            msgTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            msgTv.setLineSpacing(UiSheetComponents.dp(activity, 3), 1.0f);
            msgTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            msgTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams msgLp = UiSheetComponents.matchWrap();
            msgLp.bottomMargin = UiSheetComponents.dp(activity, 12);
            container.addView(msgTv, msgLp);

            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(UiDesign.createInsetSurfaceDrawable(p, UiSheetComponents.dp(activity, 14)));
            int padH = UiSheetComponents.dp(activity, 12);
            int padV = UiSheetComponents.dp(activity, 10);
            card.setPadding(padH, padV, padH, padV);

            TextView header = new TextView(activity);
            header.setText(Translator.get(Keys.ConfirmSendVoicePreview));
            header.setTextColor(p.textMuted);
            header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            header.setTypeface(mediumTf);
            LinearLayout.LayoutParams hdrLp = UiSheetComponents.matchWrap();
            hdrLp.bottomMargin = UiSheetComponents.dp(activity, 6);
            card.addView(header, hdrLp);

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            row.setGravity(Gravity.CENTER_VERTICAL);

            TextView playBtn = new TextView(activity);
            playBtn.setText(Translator.get(Keys.DeletedMediaPlay));
            playBtn.setTextColor(p.tokens.onAccentText);
            playBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            playBtn.setTypeface(mediumTf);
            playBtn.setGravity(Gravity.CENTER);
            playBtn.setSingleLine(true);
            playBtn.setMinWidth(UiSheetComponents.dp(activity, 66));
            int btnPadH = UiSheetComponents.dp(activity, 12);
            playBtn.setPadding(btnPadH, 0, btnPadH, 0);
            float btnRadius = UiSheetComponents.dp(activity, 16);
            GradientDrawable playBg = new GradientDrawable();
            playBg.setColor(p.accentBlue);
            playBg.setCornerRadius(btnRadius);
            playBtn.setBackground(playBg);
            playBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, btnRadius));
            UiDesign.attachPressScale(playBtn);
            row.addView(playBtn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, UiSheetComponents.dp(activity, 32)));

            UiDesign.UiSliderView seekSlider = new UiDesign.UiSliderView(
                    activity, p, 0, SEEK_SCALE, 1, 0, false);
            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            sbLp.leftMargin = UiSheetComponents.dp(activity, 6);
            sbLp.rightMargin = UiSheetComponents.dp(activity, 6);
            row.addView(seekSlider, sbLp);

            TextView timeTv = new TextView(activity);
            String totalLabel = (durationText != null && !durationText.trim().isEmpty())
                    ? durationText.trim()
                    : "0:00";
            timeTv.setText("0:00 / " + totalLabel);
            timeTv.setTextColor(p.textSecondary);
            timeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            timeTv.setTypeface(mediumTf);
            timeTv.setSingleLine(true);
            row.addView(timeTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            card.addView(row, UiSheetComponents.matchWrap());
            container.addView(card, UiSheetComponents.matchWrap());

            VoicePreviewController ctrl = new VoicePreviewController(
                    container, mp, playBtn, seekSlider, timeTv, totalLabel);
            ctrl.bindListeners(card);
            try {
                mp.prepareAsync();
            } catch (Throwable t) {
                ctrl.release();
                return null;
            }
            return ctrl;
        }

        private void bindListeners(View previewCard) {
            mediaPlayer.setOnPreparedListener(mp -> {
                if (released.get() || failed) return;
                prepared = true;
                durationMs = Math.max(0, mp.getDuration());
                seekSlider.setValue(0);
                updateTimeLabel(0);
                if (playWhenPrepared) {
                    playWhenPrepared = false;
                    startPlayback();
                }
            });

            mediaPlayer.setOnCompletionListener(mp -> {
                if (released.get() || failed) return;
                MainThread.removeCallbacks(progressTicker);
                try {
                    mp.seekTo(0);
                } catch (Throwable ignored) {}
                seekSlider.setValue(0);
                updateTimeLabel(0);
                playBtn.setText(Translator.get(Keys.DeletedMediaPlay));
            });

            mediaPlayer.setOnErrorListener((mp, what, extra) -> {
                failed = true;
                MainThread.removeCallbacks(progressTicker);
                previewCard.setVisibility(View.GONE);
                return true;
            });

            playBtn.setOnClickListener(v -> togglePlayback());

            seekSlider.setOnValueChangeListener((progress, fromUser, finished) -> {
                if (!fromUser || !prepared || failed || released.get()) return;
                int targetMs = progressToMs(progress);
                updateTimeLabel(targetMs);
                if (finished) {
                    try {
                        mediaPlayer.seekTo(targetMs);
                    } catch (Throwable ignored) {}
                }
            });
        }

        private int msToProgress(int posMs) {
            if (durationMs <= 0) return 0;
            return Math.max(0, Math.min(SEEK_SCALE, Math.round((posMs * (float) SEEK_SCALE) / durationMs)));
        }

        private int progressToMs(int progress) {
            if (durationMs <= 0) return 0;
            return Math.max(0, Math.min(durationMs, Math.round((progress / (float) SEEK_SCALE) * durationMs)));
        }

        private void togglePlayback() {
            if (released.get() || failed) return;
            if (!prepared) {
                playWhenPrepared = !playWhenPrepared;
                playBtn.setText(Translator.get(
                        playWhenPrepared ? Keys.DeletedMediaPause : Keys.DeletedMediaPlay));
                return;
            }
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.pause();
                    MainThread.removeCallbacks(progressTicker);
                    playBtn.setText(Translator.get(Keys.DeletedMediaPlay));
                } else {
                    startPlayback();
                }
            } catch (Throwable ignored) {}
        }

        private void startPlayback() {
            if (released.get() || failed || !prepared) return;
            try {
                if (mediaPlayer.getCurrentPosition() >= Math.max(0, durationMs - 40)) {
                    mediaPlayer.seekTo(0);
                }
                mediaPlayer.start();
                playBtn.setText(Translator.get(Keys.DeletedMediaPause));
                MainThread.removeCallbacks(progressTicker);
                MainThread.post(progressTicker);
            } catch (Throwable ignored) {}
        }

        private void updateTimeLabel(int posMs) {
            String cur = formatPlaybackTimeMs(posMs);
            String total = durationMs > 0 ? formatPlaybackTimeMs(durationMs) : fallbackTotalText;
            timeView.setText(cur + " / " + total);
        }

        void release() {
            if (!released.compareAndSet(false, true)) return;
            MainThread.removeCallbacks(progressTicker);
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
            } catch (Throwable ignored) {}
            try {
                mediaPlayer.release();
            } catch (Throwable ignored) {}
        }
    }

    private static String buildSendPromptMessage(int kind, String recipientName, String durationText) {
        String templateTo;
        String fallback;
        switch (kind) {
            case ConfirmSendingConfig.KIND_STICKER:
                templateTo = Translator.get(Keys.ConfirmSendStickerPromptTo);
                fallback = Translator.get(Keys.ConfirmSendStickerPrompt);
                break;
            case ConfirmSendingConfig.KIND_GIF:
                templateTo = Translator.get(Keys.ConfirmSendGifPromptTo);
                fallback = Translator.get(Keys.ConfirmSendGifPrompt);
                break;
            case ConfirmSendingConfig.KIND_VOICE:
                templateTo = Translator.get(Keys.ConfirmSendVoicePromptTo);
                fallback = Translator.get(Keys.ConfirmSendVoicePrompt);
                break;
            case ConfirmSendingConfig.KIND_ROUND_VIDEO:
                templateTo = Translator.get(Keys.ConfirmSendRoundVideoPromptTo);
                fallback = Translator.get(Keys.ConfirmSendRoundVideoPrompt);
                break;
            case ConfirmSendingConfig.KIND_PAID_REACTION:
                int stars = 1;
                try {
                    if (durationText != null && !durationText.isEmpty()) {
                        stars = Math.max(1, Integer.parseInt(durationText));
                    }
                } catch (NumberFormatException ignored) {}
                return ConfirmSendingConfig.formatPaidReactionPromptMessage(
                        Translator.get(Keys.ConfirmSendPaidReactionMessage),
                        Translator.get(Keys.ConfirmSendPaidReactionMessageGeneric),
                        stars,
                        recipientName);
            case ConfirmSendingConfig.KIND_REACTION:
                return ConfirmSendingConfig.formatReactionPromptMessage(
                        Translator.get(Keys.ConfirmSendReactionPromptTo),
                        Translator.get(Keys.ConfirmSendReactionPrompt),
                        durationText,
                        recipientName);
            case ConfirmSendingConfig.KIND_BOT_COMMAND:
                return ConfirmSendingConfig.formatBotCommandPromptMessage(
                        Translator.get(Keys.ConfirmSendBotCommandPromptTo),
                        Translator.get(Keys.ConfirmSendBotCommandPrompt),
                        durationText,
                        recipientName);
            default:
                return Translator.get(Keys.ConfirmSending);
        }
        return ConfirmSendingConfig.formatSendPromptMessage(
                templateTo,
                fallback,
                recipientName,
                Translator.get(Keys.ConfirmSendDuration),
                durationText);
    }

    private static void replaySendMessage(Object smhInstance, Method sendMethod, Object sendParams) {
        if (smhInstance == null || sendMethod == null || sendParams == null) return;
        markBypass(sendParams);
        try {
            sendMethod.setAccessible(true);
            sendMethod.invoke(smhInstance, sendParams);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void cleanupTempCacheFileIfSafe(Context ctx, String path) {
        if (ctx == null || path == null || path.isEmpty()) return;
        try {
            File internalCache = ctx.getCacheDir();
            File externalCache = ctx.getExternalCacheDir();
            String intPath = internalCache != null ? internalCache.getCanonicalPath() : null;
            String extPath = externalCache != null ? externalCache.getCanonicalPath() : null;
            File target = new File(path);
            String canonicalTarget = target.getCanonicalPath();
            if (!ConfirmSendingConfig.isSafeCacheTempFile(canonicalTarget, intPath, extPath)) {
                return;
            }
            if (target.isFile()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
        } catch (Throwable ignored) {}
    }

    // =========================================================================
    // 4. Call layer (VoIPHelper#startCall(User, ...))
    // =========================================================================

    private static void installVoipCallHook() {
        try {
            Class<?> voipClass = ClassLoad.getClass(ClassNames.VOIP_HELPER, Utils.classLoader, false);
            if (voipClass == null) return;

            String startCallName = Obfuscate.getMethodName("VoIPHelper", "startCallUser");
            if (startCallName == null || "startCallUser".equals(startCallName)) {
                startCallName = "startCall";
            }

            Method target = findStartCallUserMethod(voipClass, startCallName);
            if (target == null) return;

            XposedCompat.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(CALL_BYPASS.get())) return;
                    ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                    if (!cfg.enabled || !cfg.call) return;
                    if (param.args == null || param.args.length != 6) return;

                    Object user = param.args[0];
                    if (user == null) return;
                    boolean videoCall = Boolean.TRUE.equals(param.args[1]);
                    Activity activity = param.args[3] instanceof Activity
                            ? (Activity) param.args[3]
                            : Utils.getCurrentActivity();
                    if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }

                    // Yield when the host fork already has its own built-in call confirmation ON
                    // so users never hit two confirmation dialogs back-to-back.
                    if (isForkNativeCallConfirmEnabled(activity)) {
                        return;
                    }

                    long userId = extractUserId(user);
                    long userKey = userId != 0L ? userId : System.identityHashCode(user);

                    // Already in an ongoing call with this same user -> open active call screen directly.
                    if (isAlreadyInCallWithUser(userId)) {
                        return;
                    }

                    // Let Telegram immediately show its native error dialog for frozen accounts,
                    // privacy-restricted calls, or airplane mode when offline.
                    Object userFull = param.args[4];
                    Object accountInstance = param.args[5];
                    if (isCallBlockedByPrecondition(activity, userFull, accountInstance)) {
                        return;
                    }

                    // Skip re-prompting on VoIPPendingCall reconnect retry or post-permission-grant retry.
                    if (consumeCallGrace(userKey, videoCall) || isCalledFromVoipPendingCall()) {
                        return;
                    }

                    if (isConfirmDialogShowing()) {
                        param.setResult(null);
                        return;
                    }

                    Object[] argsCopy = param.args.clone();
                    Method hookedMethod = param.method instanceof Method ? (Method) param.method : target;
                    param.setResult(null);

                    Runnable showPrompt = () -> presentCallConfirmation(
                            activity, user, userKey, videoCall, accountInstance, hookedMethod, argsCopy);
                    if (MainThread.isMainThread()) {
                        showPrompt.run();
                    } else {
                        MainThread.post(showPrompt);
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Method findStartCallUserMethod(Class<?> voipClass, String methodName) {
        Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
        Class<?> userFullCls = ClassLoad.getClass(ClassNames.TLRPC_USER_FULL, Utils.classLoader, false);
        Class<?> accInstCls = ClassLoad.getClass(ClassNames.ACCOUNT_INSTANCE, Utils.classLoader, false);

        for (Method m : voipClass.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers())
                    || m.getReturnType() != void.class
                    || m.getParameterCount() != 6
                    || !m.getName().equals(methodName)) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (pt[1] != boolean.class || pt[2] != boolean.class || pt[3] != Activity.class) {
                continue;
            }
            if (userCls != null && pt[0] != userCls) continue;
            if (userFullCls != null && pt[4] != userFullCls) continue;
            if (accInstCls != null && pt[5] != accInstCls) continue;

            m.setAccessible(true);
            return m;
        }
        return null;
    }

    private static void presentCallConfirmation(
            Activity preferredActivity,
            Object user,
            long userKey,
            boolean videoCall,
            Object accountInstance,
            Method startCallMethod,
            Object[] argsCopy) {
        Activity activity = (preferredActivity != null && !preferredActivity.isFinishing() && !preferredActivity.isDestroyed())
                ? preferredActivity
                : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (isConfirmDialogShowing()) {
            return;
        }

        String calleeName = extractCalleeName(user);
        String title = Translator.get(videoCall ? Keys.ConfirmSendVideoCallTitle : Keys.ConfirmSendVoiceCallTitle);
        String message = ConfirmSendingConfig.formatCallPromptMessage(
                Translator.get(videoCall ? Keys.ConfirmSendVideoCallPrompt : Keys.ConfirmSendVoiceCallPrompt),
                Translator.get(videoCall ? Keys.ConfirmSendVideoCallPromptFallback : Keys.ConfirmSendVoiceCallPromptFallback),
                calleeName);

        AtomicBoolean handled = new AtomicBoolean(false);
        Dialog dialog = new UiDialog.Builder(activity)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(Translator.get(Keys.Cancel), () -> handled.set(true))
                .setPositiveButton(Translator.get(Keys.ConfirmSendCallAction), () -> {
                    if (handled.compareAndSet(false, true)) {
                        if (isMissingCallPermission(activity, videoCall)
                                || !isAccountConnected(accountInstance)) {
                            pendingCallGrace = new CallGraceToken(
                                    userKey, videoCall, monotonicMs() + CALL_GRACE_TTL_MS);
                        }
                        replayStartCall(startCallMethod, argsCopy);
                    }
                })
                .show();

        if (dialog != null) {
            trackActiveDialog(dialog, null);
        }
    }

    private static void replayStartCall(Method startCallMethod, Object[] argsCopy) {
        if (startCallMethod == null || argsCopy == null) return;
        CALL_BYPASS.set(Boolean.TRUE);
        try {
            startCallMethod.setAccessible(true);
            startCallMethod.invoke(null, argsCopy);
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            CALL_BYPASS.remove();
        }
    }

    private static boolean isAlreadyInCallWithUser(long userId) {
        if (userId == 0L) return false;
        try {
            Class<?> voipSvcCls = ClassLoad.getClass(ClassNames.VOIP_SERVICE, Utils.classLoader, false);
            if (voipSvcCls == null) return false;
            Object shared = ReflectHelper.callStaticMethod(voipSvcCls, "getSharedInstance");
            if (shared == null) return false;
            Object callerIdObj = ReflectHelper.callMethod(shared, "getCallerId");
            if (callerIdObj instanceof Number) {
                return ((Number) callerIdObj).longValue() == userId;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean isCallBlockedByPrecondition(
            Activity activity, Object userFull, Object accountInstance) {
        try {
            // 1. Callee forbids incoming calls
            if (userFull != null && MappedReflect.getBoolean(userFull, "TLRPC$UserFull", "phone_calls_private")) {
                return true;
            }
            // 2. Current account is frozen
            int account = resolveAccountIndex(accountInstance);
            Object mc = getMessagesControllerRaw(account);
            if (mc != null) {
                String frozenName = Obfuscate.getMethodName("MessagesController", "isFrozen");
                Method m = ReflectHelper.findMethodExactIfExists(mc.getClass(), frozenName);
                if (m != null) {
                    Object res = m.invoke(mc);
                    if (Boolean.TRUE.equals(res)) return true;
                }
            }
            // 3. Airplane mode ON while disconnected
            if (!isAccountConnected(accountInstance) && isAirplaneModeOn(activity)) {
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean isAccountConnected(Object accountInstance) {
        try {
            int account = resolveAccountIndex(accountInstance);
            Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
            if (cmCls == null) return true;
            String getInstName = Obfuscate.getMethodName("ConnectionsManager", "getInstance");
            Object cm = ReflectHelper.callStaticMethod(cmCls, getInstName, account);
            if (cm == null) return true;
            Object state = ReflectHelper.callMethod(cm, "getConnectionState");
            if (state instanceof Number) {
                return ((Number) state).intValue() == CONNECTION_STATE_CONNECTED;
            }
        } catch (Throwable ignored) {}
        return true;
    }

    private static boolean isAirplaneModeOn(Context ctx) {
        if (ctx == null) return false;
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isCalledFromVoipPendingCall() {
        try {
            StackTraceElement[] stack = Thread.currentThread().getStackTrace();
            int limit = Math.min(stack.length, 16);
            for (int i = 0; i < limit; i++) {
                String cn = stack[i].getClassName();
                if (cn != null && cn.contains("VoIPPendingCall")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean isForkNativeCallConfirmEnabled(Context ctx) {
        if (ctx == null) return false;
        try {
            if (ClientManager.is(ClientManager.Client.Nagram)
                    || ClientManager.is(ClientManager.Client.NagramXF)
                    || ClientManager.is(ClientManager.Client.Hihigram)) {
                return Boolean.TRUE.equals(NativeConfigController.getNativeEnabled(ctx, NEKO_ASK_BEFORE_CALL));
            }
            if (ClientManager.is(ClientManager.Client.Nekogram)) {
                SharedPreferences sp = ctx.getSharedPreferences("nekoconfig", Context.MODE_PRIVATE);
                return sp != null && sp.getBoolean("askBeforeCall", false);
            }
            if (ClientManager.is(ClientManager.Client.Momogram)) {
                return Boolean.TRUE.equals(NativeConfigController.getNativeEnabled(ctx, MOMO_ASK_BEFORE_CALL));
            }
            if (ClientManager.is(ClientManager.Client.EntinyGram)) {
                return Boolean.TRUE.equals(NativeConfigController.getNativeEnabled(ctx, INU_CALL_CONFIRMATION));
            }
            if (ClientManager.is(ClientManager.Client.XPlus)) {
                Class<?> cfgCls = ClassLoad.getClass("dev.Utilities.MyConfig", Utils.classLoader, false);
                if (cfgCls != null) {
                    Field f = ReflectHelper.findFieldIfExists(cfgCls, "confirmCall");
                    if (f != null) return f.getBoolean(null);
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean isMissingCallPermission(Activity activity, boolean videoCall) {
        if (activity == null) return false;
        try {
            if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                return true;
            }
            if (videoCall && activity.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean consumeCallGrace(long userKey, boolean videoCall) {
        CallGraceToken grace = pendingCallGrace;
        if (grace == null) return false;
        long now = monotonicMs();
        if ((grace.expiresAt - now) <= 0L) {
            pendingCallGrace = null;
            return false;
        }
        if (grace.userKey == userKey && grace.videoCall == videoCall) {
            pendingCallGrace = null;
            return true;
        }
        return false;
    }

    // =========================================================================
    // 5. Document classification & metadata helpers
    // =========================================================================

    private static int classifyDocument(Object document, boolean hasVideoEditedInfo) {
        ensureAttrClassesLoaded();
        String mimeType = MappedReflect.getString(document, "TLRPC$Document", "mime_type");
        boolean isCustomEmoji = false;
        boolean isSticker = "application/x-tgsticker".equals(mimeType);
        boolean isRoundVideo = false;
        boolean isVoice = false;
        boolean isGif = false;

        Object attrsObj = MappedReflect.getObject(document, "TLRPC$Document", "attributes");
        if (attrsObj instanceof List<?>) {
            List<?> attrs = (List<?>) attrsObj;
            for (Object attr : attrs) {
                if (attr == null) continue;
                if (customEmojiAttrClass != null && customEmojiAttrClass.isInstance(attr)) {
                    isCustomEmoji = true;
                    break;
                }
                if (stickerAttrClass != null && stickerAttrClass.isInstance(attr)) {
                    isSticker = true;
                }
                if (animatedAttrClass != null && animatedAttrClass.isInstance(attr)) {
                    isGif = true;
                }
                if (audioAttrClass != null && audioAttrClass.isInstance(attr)) {
                    if (MappedReflect.getBoolean(attr, "TLRPC$DocumentAttribute", "voice")) {
                        isVoice = true;
                    }
                }
                if (videoAttrClass != null && videoAttrClass.isInstance(attr)) {
                    if (MappedReflect.getBoolean(attr, "TLRPC$DocumentAttribute", "round_message")) {
                        isRoundVideo = true;
                    }
                }
            }
        }

        return ConfirmSendingConfig.classifyDocumentKind(
                isCustomEmoji, isSticker, isRoundVideo, isVoice, isGif, hasVideoEditedInfo);
    }

    private static String extractDocumentDurationText(Object document) {
        ensureAttrClassesLoaded();
        Object attrsObj = MappedReflect.getObject(document, "TLRPC$Document", "attributes");
        if (!(attrsObj instanceof List<?>)) return "";
        for (Object attr : (List<?>) attrsObj) {
            if (attr == null) continue;
            boolean isAudioOrVideo = (audioAttrClass != null && audioAttrClass.isInstance(attr))
                    || (videoAttrClass != null && videoAttrClass.isInstance(attr));
            if (!isAudioOrVideo) continue;
            Object durVal = MappedReflect.getObject(attr, "TLRPC$DocumentAttribute", "duration");
            if (durVal instanceof Number) {
                String formatted = ConfirmSendingConfig.formatDuration(((Number) durVal).doubleValue());
                if (!formatted.isEmpty()) return formatted;
            }
        }
        return "";
    }

    // =========================================================================
    // 5. Reaction confirmation layer (Message, Story & Paid Star reactions)
    // =========================================================================

    private static void installMessageReactionHook() {
        try {
            Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            if (smhCls == null) return;

            String mappedName = Obfuscate.getMethodName("SendMessagesHelper", "sendReaction");
            Method target = findMessageSendReactionMethod(smhCls, mappedName);
            if (target == null) return;

            XposedCompat.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(MESSAGE_REACTION_BYPASS.get())) return;
                    ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                    if (!cfg.isKindEnabled(ConfirmSendingConfig.KIND_REACTION)) return;
                    if (param.thisObject == null || param.args == null || param.args.length < 5) return;

                    Object msgObj = param.args[0];
                    Object owner = msgObj != null ? MappedReflect.getObject(msgObj, "MessageObject", "messageOwner") : null;
                    Object visibleReaction = param.args[2];
                    if (visibleReaction == null) return;
                    boolean fromDoubleTap = Boolean.TRUE.equals(param.args[3]);
                    if (!fromDoubleTap && isReactionAlreadyChosenOnMessage(owner, visibleReaction)) {
                        return;
                    }

                    if (isConfirmDialogShowing()) {
                        param.setResult(null);
                        return;
                    }

                    Activity activity = Utils.getCurrentActivity();
                    if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }

                    long dialogId = MessageObject.resolveDialogId(msgObj, owner);
                    String emoji = extractReactionEmoji(visibleReaction);
                    Object helper = param.thisObject;
                    Object[] argsCopy = param.args.clone();
                    Method hookedMethod = param.method instanceof Method ? (Method) param.method : target;
                    param.setResult(null);

                    Runnable prompt = () -> showUiConfirmedPrompt(
                            activity,
                            ConfirmSendingConfig.KIND_REACTION,
                            dialogId,
                            emoji,
                            null,
                            () -> replayMethodWithBypass(MESSAGE_REACTION_BYPASS, hookedMethod, helper, argsCopy),
                            null);
                    if (MainThread.isMainThread()) {
                        prompt.run();
                    } else {
                        MainThread.post(prompt);
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void installStoryReactionHook() {
        try {
            Class<?> scCls = ClassLoad.getClass(ClassNames.STORIES_CONTROLLER, Utils.classLoader, false);
            if (scCls == null) return;

            String mappedName = Obfuscate.getMethodName("StoriesController", "sendReaction");
            Method target = findStorySendReactionMethod(scCls, mappedName);
            if (target == null) return;

            XposedCompat.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(STORY_REACTION_BYPASS.get())) return;
                    ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                    if (!cfg.isKindEnabled(ConfirmSendingConfig.KIND_REACTION)) return;
                    if (param.thisObject == null || param.args == null || param.args.length < 3) return;
                    if (!(param.args[0] instanceof Number)) return;

                    Object storyItem = param.args[1];
                    Object visibleReaction = param.args[2];
                    if (visibleReaction == null || isStoryReactionAlreadySent(storyItem, visibleReaction)) {
                        return;
                    }

                    if (isConfirmDialogShowing()) {
                        param.setResult(null);
                        return;
                    }

                    Activity activity = Utils.getCurrentActivity();
                    if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }

                    long dialogId = ((Number) param.args[0]).longValue();
                    String emoji = extractReactionEmoji(visibleReaction);
                    Object controller = param.thisObject;
                    Object[] argsCopy = param.args.clone();
                    Method hookedMethod = param.method instanceof Method ? (Method) param.method : target;
                    param.setResult(null);

                    Runnable prompt = () -> showUiConfirmedPrompt(
                            activity,
                            ConfirmSendingConfig.KIND_REACTION,
                            dialogId,
                            emoji,
                            null,
                            () -> replayMethodWithBypass(STORY_REACTION_BYPASS, hookedMethod, controller, argsCopy),
                            null);
                    if (MainThread.isMainThread()) {
                        prompt.run();
                    } else {
                        MainThread.post(prompt);
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Method findMessageSendReactionMethod(Class<?> smhCls, String mappedName) {
        if (smhCls == null) return null;
        for (Method m : smhCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            if (!m.getName().equals(mappedName) && !"sendReaction".equals(m.getName())) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length >= 5
                    && !p[0].isPrimitive()
                    && p[1] == ArrayList.class
                    && !p[2].isPrimitive()
                    && p[3] == boolean.class
                    && p[4] == boolean.class) {
                return m;
            }
        }
        return null;
    }

    private static Method findStorySendReactionMethod(Class<?> scCls, String mappedName) {
        if (scCls == null) return null;
        for (Method m : scCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            if (!m.getName().equals(mappedName) && !"sendReaction".equals(m.getName())) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 3 && p[0] == long.class && !p[1].isPrimitive() && !p[2].isPrimitive()) {
                return m;
            }
        }
        return null;
    }

    static boolean isReactionAlreadyChosenOnMessage(Object messageOwner, Object visibleReaction) {
        if (messageOwner == null || visibleReaction == null) return false;
        Object reactions = MappedReflect.getObject(messageOwner, "TLRPC$Message", "reactions");
        if (reactions == null) return false;
        Object resultsObj = MappedReflect.getObject(reactions, "TLRPC$MessageReactions", "results");
        if (!(resultsObj instanceof List<?>)) return false;
        for (Object rc : (List<?>) resultsObj) {
            if (rc == null) continue;
            boolean chosen = MappedReflect.getBoolean(rc, "TLRPC$ReactionCount", "chosen", false);
            if (!chosen) {
                int flags = MappedReflect.getInt(rc, "TLRPC$ReactionCount", "flags", 0);
                chosen = (flags & 1) != 0;
            }
            if (!chosen) continue;
            Object tlReaction = MappedReflect.getObject(rc, "TLRPC$ReactionCount", "reaction");
            if (matchesReaction(tlReaction, visibleReaction)) {
                return true;
            }
        }
        return false;
    }

    static boolean isStoryReactionAlreadySent(Object storyItem, Object visibleReaction) {
        if (storyItem == null || visibleReaction == null) return false;
        Object sentReaction = MappedReflect.getObject(storyItem, "TL_stories$StoryItem", "sent_reaction");
        return sentReaction != null && matchesReaction(sentReaction, visibleReaction);
    }

    private static boolean matchesReaction(Object tlReaction, Object visibleReaction) {
        if (tlReaction == null || visibleReaction == null) return false;
        String vrEmoji = MappedReflect.getString(visibleReaction, "VisibleReaction", "emojicon");
        if (vrEmoji != null && !vrEmoji.trim().isEmpty()) {
            String emoticon = MappedReflect.getString(tlReaction, "TLRPC$TL_reactionEmoji", "emoticon");
            return emoticon != null && emoticon.equals(vrEmoji.trim());
        }
        long vrDocId = MappedReflect.getLong(visibleReaction, "VisibleReaction", "documentId");
        if (vrDocId != 0L) {
            long docId = MappedReflect.getLong(tlReaction, "TLRPC$TL_reactionCustomEmoji", "document_id");
            return docId != 0L && docId == vrDocId;
        }
        return false;
    }

    private static String extractReactionEmoji(Object visibleReaction) {
        if (visibleReaction == null) return "";
        String emoji = MappedReflect.getString(visibleReaction, "VisibleReaction", "emojicon");
        return emoji != null ? emoji.trim() : "";
    }

    private static void replayMethodWithBypass(
            ThreadLocal<Boolean> bypassFlag, Method method, Object receiver, Object[] argsCopy) {
        if (method == null || receiver == null || argsCopy == null) return;
        bypassFlag.set(Boolean.TRUE);
        try {
            method.setAccessible(true);
            method.invoke(receiver, argsCopy);
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            bypassFlag.remove();
        }
    }

    private static void installPaidReactionHook() {
        OutgoingRpcPipeline.register("confirm_paid_reaction",
                OutgoingRpcPipeline.PRIORITY_CONFIRM_PAID_REACTION,
                ctx -> {
                    ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                    if (!cfg.isKindEnabled(ConfirmSendingConfig.KIND_PAID_REACTION)) return;
                    if (!ClassLoad.isTlInstance(ctx.request, ClassNames.TL_MESSAGES_SEND_PAID_REACTION,
                            "TL_messages_sendPaidReaction")) {
                        return;
                    }
                    if (consumeBypass(ctx.request)) return;
                    if (ctx.connectionsManager == null || ctx.targetMethod == null || ctx.args == null) return;

                    ctx.cancelWithSyntheticId();

                    final Object req = ctx.request;
                    final Object cm = ctx.connectionsManager;
                    final Method targetMethod = ctx.targetMethod;
                    final Object[] clonedArgs = ctx.args.clone();
                    final int delIdx = ctx.delegateArgIndex;
                    final int account = ctx.account;
                    final Object origDelegate = ctx.getDelegate();
                    final int starCount = Math.max(1, MappedReflect.getInt(
                            req, "TLRPC$TL_messages_sendPaidReaction", "count", 1));
                    Object rawPeer = MappedReflect.getObject(req, "TLRPC$TL_messages_sendPaidReaction", "peer");
                    final long peerId = GhostPeerResolver.dialogIdFromInputPeer(rawPeer, account);

                    MainThread.post(() -> {
                        Activity activity = Utils.getCurrentActivity();
                        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                                || isConfirmDialogShowing()) {
                            cancelPaidReactionDelegate(origDelegate);
                            return;
                        }
                        showUiConfirmedPrompt(
                                activity,
                                ConfirmSendingConfig.KIND_PAID_REACTION,
                                peerId,
                                String.valueOf(starCount),
                                null,
                                () -> replayPaidReaction(cm, targetMethod, clonedArgs, delIdx, account, req),
                                () -> cancelPaidReactionDelegate(origDelegate));
                    });
                });
    }

    private static void replayPaidReaction(
            Object connectionsManager,
            Method targetMethod,
            Object[] clonedArgs,
            int delegateArgIndex,
            int account,
            Object request) {
        if (connectionsManager == null || targetMethod == null || clonedArgs == null || request == null) {
            return;
        }
        markBypass(request);
        try {
            new OutgoingRpcPipeline.RpcContext(
                    connectionsManager, targetMethod, account, account, request, clonedArgs,
                    delegateArgIndex, targetMethod.getReturnType() == int.class)
                    .replay();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void cancelPaidReactionDelegate(Object origDelegate) {
        if (origDelegate == null) return;
        try {
            Object err = TLRPC.buildTlError(400, "TELEVIP_PAID_REACTION_CANCELLED");
            new RequestDelegate(origDelegate).run(null, err);
        } catch (Throwable ignored) {}
    }

    private static String resolveRecipientDisplayName(long peerId) {
        if (peerId == 0L) return "";
        try {
            int account = UserConfig.getSelectedAccount();
            UserConfig uc = UserConfig.getInstance(account);
            if (uc != null && uc.getClientUserId() == peerId) {
                return Translator.get(Keys.ConfirmSendSavedMessages);
            }
            Object mcRaw = getMessagesControllerRaw(account);
            if (mcRaw == null) return "";
            MessagesController mc = new MessagesController(mcRaw);
            if (peerId > 0L) {
                Object user = mc.getUser(peerId);
                return extractCalleeName(user);
            } else {
                Object chat = mc.getChat(-peerId);
                if (chat != null) {
                    String title = MappedReflect.getString(chat, "TLRPC$Chat", "title");
                    if (title != null && !title.trim().isEmpty()) {
                        return title.trim();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static Object getMessagesControllerRaw(int account) {
        try {
            Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
            if (mcCls == null) return null;
            String getInstName = Obfuscate.getMethodName("MessagesController", "getInstance");
            return ReflectHelper.callStaticMethod(mcCls, getInstName, account);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int resolveAccountIndex(Object accountInstance) {
        if (accountInstance != null) {
            try {
                Method m = ReflectHelper.findMethodExactIfExists(accountInstance.getClass(), "getCurrentAccount");
                if (m != null) {
                    Object res = m.invoke(accountInstance);
                    if (res instanceof Number) return ((Number) res).intValue();
                }
            } catch (Throwable ignored) {}
        }
        try {
            return UserConfig.getSelectedAccount();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static Object readBotResultDocument(Object gifObj) {
        if (gifObj == null) return null;
        try {
            Field f = ReflectHelper.findFieldIfExists(gifObj.getClass(), "document");
            if (f != null) return f.get(gifObj);
        } catch (Throwable ignored) {}
        return null;
    }

    private static void ensureAttrClassesLoaded() {
        if (attrClassesLoaded) return;
        customEmojiAttrClass = ClassLoad.getClass(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_CUSTOM_EMOJI, Utils.classLoader, false);
        stickerAttrClass = ClassLoad.getClass(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_STICKER, Utils.classLoader, false);
        animatedAttrClass = ClassLoad.getClass(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_ANIMATED, Utils.classLoader, false);
        audioAttrClass = ClassLoad.getClass(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, Utils.classLoader, false);
        videoAttrClass = ClassLoad.getClass(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, Utils.classLoader, false);
        attrClassesLoaded = true;
    }

    private static String extractCalleeName(Object user) {
        if (user == null) return "";
        String first = MappedReflect.getString(user, "TLRPC$User", "first_name");
        String last = MappedReflect.getString(user, "TLRPC$User", "last_name");
        String username = MappedReflect.getString(user, "TLRPC$User", "username");
        return ConfirmSendingConfig.formatCalleeName(first, last, username);
    }

    private static long extractUserId(Object user) {
        Object idVal = MappedReflect.getObject(user, "TLRPC$User", "id");
        return idVal instanceof Number ? ((Number) idVal).longValue() : 0L;
    }

}
