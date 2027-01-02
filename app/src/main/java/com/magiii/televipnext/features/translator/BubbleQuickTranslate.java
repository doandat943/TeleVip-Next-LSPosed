package com.magiii.televipnext.features.translator;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.BubbleSideButton;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;

import java.lang.reflect.Method;
import java.util.WeakHashMap;

/**
 * iMe-style Quick Bubble Translate ({@code 文A}) floating circular side button beside eligible
 * chat message bubbles, hosted by {@link MessageBubblePipeline#registerSideButton}:
 * <ul>
 *     <li>Tap: instant single-message inline translate / revert.</li>
 *     <li>Long-press ({@code bubbleTranslateHoldMs}): open Deep AI Translate sheet ({@code AiTaskSlot.DEEP_TRANSLATE}).</li>
 * </ul>
 */
public final class BubbleQuickTranslate {

    public static final String ACTION_ID = "quick_translate";
    static final float NATIVE_SIDE_BUTTON_RESERVE_DP = 14f;
    static final float MIN_ADJUSTED_TEXT_WIDTH_DP = 120f;

    private static volatile boolean initialized = false;
    private static volatile boolean maxWidthHooked = false;
    private static DrawResources drawResources;
    // UI-thread-only eligibility cache keyed by live ChatMessageCell so onDrawOverlays does 0 reflection/regex per frame.
    private static final WeakHashMap<View, EvalCache> EVAL_CACHE = new WeakHashMap<>();

    private static final class EvalCache {
        Object cellMsgObj;
        Object targetMsgObj;
        Object tlMsg;
        int configStamp;
        String msgKey;
        boolean privacyAllowed;
        boolean textEligible;
        boolean voiceTranscriptionReady;
        int voiceTranscriptionHash;
        String cachedDetectedLang;
    }

    private BubbleQuickTranslate() {}

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        MessageBubblePipeline.registerSideButton(createAction());
        installMaxWidthHook();
    }

    static int adjustMaxMessageTextWidth(int origWidthPx, int reservePx, int minWidthPx) {
        if (origWidthPx <= 0 || reservePx <= 0) {
            return origWidthPx;
        }
        int floor = Math.min(origWidthPx, Math.max(0, minWidthPx));
        return Math.max(floor, origWidthPx - reservePx);
    }

    static int clampCellLayoutWidth(int origWidthPx, int maxTextWidthPx) {
        if (origWidthPx <= 0 || maxTextWidthPx <= 0) {
            return origWidthPx;
        }
        return Math.min(origWidthPx, maxTextWidthPx);
    }

    static boolean shouldReserveSideButtonWidth(
            TranslatorConfig.State state,
            boolean isOutgoing,
            boolean nativeShareAlreadyReserved,
            boolean privacyAllowed,
            String rawText) {
        if (state == null || !state.bubbleTranslateEnabled) {
            return false;
        }
        if (isOutgoing && !state.bubbleTranslateOutgoing) {
            return false;
        }
        if (nativeShareAlreadyReserved || !privacyAllowed) {
            return false;
        }
        return BubbleLangDetector.isBubbleTextEligible(rawText);
    }

    private static boolean isEligibleForWidthReserve(
            TranslatorConfig.State state,
            Object msgObj,
            Method needShareM,
            boolean hasValidNeedShare) {
        if (state == null || !state.bubbleTranslateEnabled || msgObj == null) return false;
        Object tlMsg = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
        if (tlMsg == null) return false;
        boolean isOutgoing = MessageBubblePipeline.isMessageOutgoing(msgObj);
        if (isOutgoing && !state.bubbleTranslateOutgoing) return false;
        boolean nativeReserved = false;
        if (!isOutgoing && hasValidNeedShare) {
            try {
                nativeReserved = Boolean.TRUE.equals(needShareM.invoke(msgObj));
            } catch (Throwable ignored) {}
        }
        if (nativeReserved) return false;
        int account = TranslatorHooks.extractMessageAccount(msgObj);
        long dialogId = MessageObject.resolveDialogId(msgObj, tlMsg);
        boolean privacyAllowed = TranslatorHooks.preparePrivacySafeState(account, dialogId, state) != null;
        if (!privacyAllowed) return false;
        String rawText = MessageObject.extractText(msgObj);
        return shouldReserveSideButtonWidth(state, isOutgoing, false, true, rawText);
    }

    private static int resolveClampedTextWidthPx(
            TranslatorConfig.State state,
            Object msgObj,
            Method maxWidthM,
            Method needShareM,
            boolean hasValidNeedShare) {
        if (!isEligibleForWidthReserve(state, msgObj, needShareM, hasValidNeedShare)) {
            return 0;
        }
        try {
            Object res = maxWidthM.invoke(msgObj);
            if (res instanceof Integer) {
                int w = (Integer) res;
                return w > 0 ? w : 0;
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private static void installMaxWidthHook() {
        if (maxWidthHooked) return;
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (msgObjCls == null) return;
        final Method maxWidthM = MappedReflect.resolveMethodInHierarchy(
                msgObjCls, "MessageObject", "getMaxMessageTextWidth");
        if (maxWidthM == null || maxWidthM.getReturnType() != int.class) {
            return;
        }
        final Method needShareM = MappedReflect.resolveMethodInHierarchy(
                msgObjCls, "MessageObject", "needDrawShareButton");
        final boolean hasValidNeedShare = needShareM != null && needShareM.getReturnType() == boolean.class;
        maxWidthHooked = true;
        HMethod.hookMethod(maxWidthM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                TranslatorConfig.State state = TranslatorConfig.getState();
                if (state == null || !state.bubbleTranslateEnabled) return;
                Object res = param.getResult();
                if (!(res instanceof Integer)) return;
                int origWidth = (Integer) res;
                if (origWidth <= 0) return;
                if (!isEligibleForWidthReserve(state, param.thisObject, needShareM, hasValidNeedShare)) {
                    return;
                }
                Context ctx = HostApplicationContext.getApplicationContext();
                int reservePx = Math.round(MessageBubblePipeline.dpf(ctx, NATIVE_SIDE_BUTTON_RESERVE_DP));
                int minWidthPx = Math.round(MessageBubblePipeline.dpf(ctx, MIN_ADJUSTED_TEXT_WIDTH_DP));
                int adjusted = adjustMaxMessageTextWidth(origWidth, reservePx, minWidthPx);
                if (adjusted != origWidth) {
                    param.setResult(adjusted);
                }
            }
        });

        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;

        Method maxNameM = MappedReflect.resolveMethodInHierarchy(
                cellCls, "ChatMessageCell", "getMaxNameWidth");
        if (maxNameM != null && maxNameM.getReturnType() == int.class) {
            HMethod.hookMethod(maxNameM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    TranslatorConfig.State state = TranslatorConfig.getState();
                    if (state == null || !state.bubbleTranslateEnabled) return;
                    Object res = param.getResult();
                    if (!(res instanceof Integer)) return;
                    int origWidth = (Integer) res;
                    Object cell = param.thisObject;
                    if (origWidth <= 0 || cell == null) return;
                    if (MappedReflect.getObject(cell, "ChatMessageCell", "currentMessagesGroup") != null) return;
                    Object msgObj = MappedReflect.getObject(cell, "ChatMessageCell", "currentMessageObject");
                    if (msgObj == null) return;
                    if (MappedReflect.getObject(msgObj, "MessageObject", "caption") != null) return;
                    int maxTextW = resolveClampedTextWidthPx(
                            state, msgObj, maxWidthM, needShareM, hasValidNeedShare);
                    int clamped = clampCellLayoutWidth(origWidth, maxTextW);
                    if (clamped != origWidth) {
                        param.setResult(clamped);
                    }
                }
            });
        }

        Method calcBgM = MappedReflect.resolveMethodInHierarchy(
                cellCls, "ChatMessageCell", "calcBackgroundWidth",
                int.class, int.class, int.class);
        if (calcBgM != null) {
            HMethod.hookMethod(calcBgM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    TranslatorConfig.State state = TranslatorConfig.getState();
                    if (state == null || !state.bubbleTranslateEnabled) return;
                    if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) return;
                    int origMaxWidth = (Integer) param.args[0];
                    Object cell = param.thisObject;
                    if (origMaxWidth <= 0 || cell == null) return;
                    if (MappedReflect.getObject(cell, "ChatMessageCell", "currentMessagesGroup") != null) return;
                    Object msgObj = MappedReflect.getObject(cell, "ChatMessageCell", "currentMessageObject");
                    if (msgObj == null) return;
                    int maxTextW = resolveClampedTextWidthPx(
                            state, msgObj, maxWidthM, needShareM, hasValidNeedShare);
                    int clamped = clampCellLayoutWidth(origMaxWidth, maxTextW);
                    if (clamped != origMaxWidth) {
                        param.args[0] = clamped;
                    }
                }
            });
        }
    }

    static BubbleSideButton.Action createAction() {
        return new BubbleSideButton.Action() {
            @Override
            public String getId() {
                return ACTION_ID;
            }

            @Override
            public int getPriority() {
                return BubbleSideButton.PRIORITY_TRANSLATE;
            }

            @Override
            public boolean isGloballyEnabled() {
                return TranslatorConfig.getState().bubbleTranslateEnabled;
            }

            @Override
            public BubbleSideButton.ButtonState evaluate(View cell, Object rawMsgObj) {
                if (rawMsgObj == null) return null;
                TranslatorConfig.State state = TranslatorConfig.getState();
                if (!state.bubbleTranslateEnabled) {
                    return null;
                }

                Object targetMsgObj = MessageBubblePipeline.resolveAlbumPrimaryTextMessage(cell, rawMsgObj);
                if (targetMsgObj == null) return null;

                int configStamp = TranslatorConfig.getVersion() * 961
                        + AiConfig.getVersion() * 31
                        + ChatTranslatePrefs.getVersion();
                EvalCache cache = cell != null ? EVAL_CACHE.get(cell) : null;
                if (cache == null || cache.cellMsgObj != rawMsgObj
                        || cache.targetMsgObj != targetMsgObj
                        || cache.configStamp != configStamp) {
                    if (cache == null && cell != null) {
                        cache = new EvalCache();
                        EVAL_CACHE.put(cell, cache);
                    }
                    boolean outgoingBlocked = MessageBubblePipeline.isMessageOutgoing(targetMsgObj)
                            && !state.bubbleTranslateOutgoing;
                    Object tlMsg = null;
                    String msgKey = null;
                    boolean privacyAllowed = false;
                    boolean textEligible = false;
                    boolean voiceReady = false;
                    int voiceHash = 0;
                    if (!outgoingBlocked) {
                        tlMsg = MappedReflect.getObject(targetMsgObj, "MessageObject", "messageOwner");
                        int account = TranslatorHooks.extractMessageAccount(targetMsgObj);
                        long dialogId = MessageObject.resolveDialogId(targetMsgObj, tlMsg);
                        int msgId = tlMsg != null ? MappedReflect.getInt(tlMsg, "TLRPC$Message", "id") : 0;
                        msgKey = (dialogId != 0L && msgId != 0)
                                ? (account + ":" + dialogId + ":" + msgId) : null;
                        privacyAllowed = TranslatorHooks.preparePrivacySafeState(account, dialogId, state) != null;
                        if (privacyAllowed) {
                            voiceReady = MessageObject.isVoiceTranscriptionReady(tlMsg);
                            voiceHash = voiceReady ? MessageObject.extractVoiceTranscriptionText(tlMsg).hashCode() : 0;
                            String rawText = extractBubbleText(targetMsgObj, tlMsg);
                            textEligible = BubbleLangDetector.isBubbleTextEligible(rawText)
                                    || (state.translateBotButtons && TranslatorHooks.hasTranslatableBotButtons(tlMsg));
                        }
                    }
                    if (cache != null) {
                        cache.cellMsgObj = rawMsgObj;
                        cache.targetMsgObj = targetMsgObj;
                        cache.tlMsg = tlMsg;
                        cache.configStamp = configStamp;
                        cache.msgKey = msgKey;
                        cache.privacyAllowed = privacyAllowed;
                        cache.textEligible = textEligible;
                        cache.voiceTranscriptionReady = voiceReady;
                        cache.voiceTranscriptionHash = voiceHash;
                        cache.cachedDetectedLang = null;
                    } else {
                        if (!privacyAllowed) return null;
                        boolean inlineTranslated = TranslatorHooks.isMessageInlineTranslatedByKey(msgKey, targetMsgObj);
                        boolean inFlight = TranslatorHooks.isMessageInlineInFlightByKey(msgKey);
                        if (!inlineTranslated && !inFlight) {
                            if (!textEligible) return null;
                            if (shouldSkipForIgnoredLanguage(cell, targetMsgObj, tlMsg, state, null)) {
                                return null;
                            }
                        }
                        return BubbleSideButton.ButtonState.of(inlineTranslated, inFlight);
                    }
                } else if (cache.privacyAllowed) {
                    boolean curVoiceReady = MessageObject.isVoiceTranscriptionReady(cache.tlMsg);
                    int curVoiceHash = curVoiceReady
                            ? MessageObject.extractVoiceTranscriptionText(cache.tlMsg).hashCode() : 0;
                    if (curVoiceReady != cache.voiceTranscriptionReady
                            || curVoiceHash != cache.voiceTranscriptionHash) {
                        cache.voiceTranscriptionReady = curVoiceReady;
                        cache.voiceTranscriptionHash = curVoiceHash;
                        cache.textEligible = BubbleLangDetector.isBubbleTextEligible(
                                MessageObject.extractText(targetMsgObj))
                                || (state.translateBotButtons && TranslatorHooks.hasTranslatableBotButtons(cache.tlMsg));
                        cache.cachedDetectedLang = null;
                    }
                }

                boolean inFlight = TranslatorHooks.isMessageInlineInFlightByKey(cache.msgKey);
                boolean inlineTranslated = TranslatorHooks.isMessageInlineTranslatedByKey(cache.msgKey, targetMsgObj);
                if (!inlineTranslated && !inFlight) {
                    if (!cache.privacyAllowed || !cache.textEligible) {
                        return null;
                    }
                    if (shouldSkipForIgnoredLanguage(cell, targetMsgObj, cache.tlMsg, state, cache)) {
                        return null;
                    }
                }
                return BubbleSideButton.ButtonState.of(inlineTranslated, inFlight);
            }

            @Override
            public void drawIcon(
                    Context ctx,
                    Canvas canvas,
                    float cx,
                    float cy,
                    float iconSizePx,
                    BubbleSideButton.ButtonState state) {
                int alpha = (state != null && state.loading) ? 115 : 255;
                drawTranslateIcon(ctx, canvas, cx, cy, iconSizePx, alpha, res());
            }

            @Override
            public void onTap(View cell, Object rawMsgObj) {
                Object targetMsgObj = MessageBubblePipeline.resolveAlbumPrimaryTextMessage(cell, rawMsgObj);
                TranslatorHooks.toggleInlineMessageTranslation(cell, targetMsgObj);
            }

            @Override
            public int getLongPressTimeoutMs(View cell, Object rawMsgObj) {
                return TranslatorConfig.getState().bubbleTranslateHoldMs;
            }

            @Override
            public void onLongPress(View cell, Object rawMsgObj) {
                Object targetMsgObj = MessageBubblePipeline.resolveAlbumPrimaryTextMessage(cell, rawMsgObj);
                TranslatorHooks.openDeepTranslateSheet(cell, targetMsgObj);
            }
        };
    }

    private static void drawTranslateIcon(
            Context ctx, Canvas canvas, float cx, float cy, float sizePx, int alpha, DrawResources r) {
        Drawable d = r.resolveTranslateDrawable(ctx);
        if (d != null) {
            int half = Math.round(sizePx * 0.5f);
            int l = Math.round(cx) - half;
            int t = Math.round(cy) - half;
            d.setAlpha(alpha);
            d.setBounds(l, t, l + half * 2, t + half * 2);
            d.draw(canvas);
            return;
        }
        drawFallbackTranslateVector(ctx, canvas, cx, cy, sizePx, alpha, r);
    }

    private static void drawFallbackTranslateVector(
            Context ctx, Canvas canvas, float cx, float cy, float sizePx, int alpha, DrawResources r) {
        float s = sizePx / 24f;
        float ox = cx - sizePx * 0.5f;
        float oy = cy - sizePx * 0.5f;
        r.iconPaint.setStrokeWidth(Math.max(1.4f, MessageBubblePipeline.dpf(ctx, 1.65f)));
        r.iconPaint.setColor(Color.WHITE);
        r.iconPaint.setAlpha(alpha);

        Path p = r.iconPath;
        p.rewind();
        // Top stem + bar of 文
        p.moveTo(ox + 8.5f * s, oy + 4.2f * s);
        p.lineTo(ox + 8.5f * s, oy + 6.6f * s);
        p.moveTo(ox + 3.6f * s, oy + 6.6f * s);
        p.lineTo(ox + 13.4f * s, oy + 6.6f * s);
        // Right-to-left curved stroke + left-to-right cross of 文
        p.moveTo(ox + 11.4f * s, oy + 6.6f * s);
        p.quadTo(ox + 9.2f * s, oy + 11.4f * s, ox + 4.2f * s, oy + 14.0f * s);
        p.moveTo(ox + 5.8f * s, oy + 8.2f * s);
        p.quadTo(ox + 8.0f * s, oy + 11.2f * s, ox + 11.2f * s, oy + 13.4f * s);
        // Geometric A on bottom-right
        p.moveTo(ox + 12.6f * s, oy + 19.6f * s);
        p.lineTo(ox + 16.0f * s, oy + 10.4f * s);
        p.lineTo(ox + 19.4f * s, oy + 19.6f * s);
        p.moveTo(ox + 13.8f * s, oy + 16.8f * s);
        p.lineTo(ox + 18.2f * s, oy + 16.8f * s);
        canvas.drawPath(p, r.iconPaint);
    }

    private static String extractBubbleText(Object targetMsgObj, Object tlMsg) {
        String rawText = MessageObject.extractText(targetMsgObj);
        if (rawText.isEmpty() && tlMsg != null) {
            Object richMsg = MappedReflect.getObject(tlMsg, "TLRPC$Message", "rich_message");
            if (richMsg != null) {
                return RichMessageTranslator.extractSampleText(richMsg, 256);
            }
        }
        return rawText;
    }

    private static boolean shouldSkipForIgnoredLanguage(
            View cell, Object targetMsgObj, Object tlMsg, TranslatorConfig.State state, EvalCache cache) {
        if (state == null || state.ignoredLanguages == null || state.ignoredLanguages.isEmpty()) {
            return false;
        }
        String rawText = extractBubbleText(targetMsgObj, tlMsg);
        String origLang = tlMsg != null ? MappedReflect.getString(tlMsg, "TLRPC$Message", "originalLanguage") : null;
        String cachedLang = cache != null ? cache.cachedDetectedLang : null;
        String detectKey = null;
        if (cachedLang == null && (origLang == null || origLang.trim().isEmpty() || "und".equalsIgnoreCase(origLang.trim()))) {
            String script = BubbleLangDetector.detectUnambiguousScript(rawText);
            if (!script.isEmpty()) {
                cachedLang = script;
            } else {
                detectKey = BubbleLangDetector.normalizeForDetectionKey(rawText);
                cachedLang = OnDeviceLangDetector.peekCached(detectKey);
            }
            if (cache != null && cachedLang != null) {
                cache.cachedDetectedLang = cachedLang;
            }
        }
        BubbleLangDetector.OfferDecision decision = BubbleLangDetector.evaluateOffer(
                state, rawText, origLang, cachedLang, null);
        if (decision == BubbleLangDetector.OfferDecision.HIDE) {
            return true;
        }
        if (cachedLang == null && detectKey != null && cell != null) {
            final View anchor = cell;
            final String finalKey = detectKey;
            OnDeviceLangDetector.requestDetect(cell.getContext(), finalKey, () -> {
                if (cache != null) {
                    cache.cachedDetectedLang = OnDeviceLangDetector.peekCached(finalKey);
                }
                MessageBubblePipeline.invalidateCellWithParent(anchor);
            });
        }
        return false;
    }

    private static DrawResources res() {
        DrawResources r = drawResources;
        if (r == null) {
            r = new DrawResources();
            drawResources = r;
        }
        return r;
    }

    private static final class DrawResources {
        final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path iconPath = new Path();
        private boolean drawableScanned;
        private Drawable cachedDrawable;

        DrawResources() {
            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStrokeCap(Paint.Cap.ROUND);
            iconPaint.setStrokeJoin(Paint.Join.ROUND);
        }

        Drawable resolveTranslateDrawable(Context ctx) {
            if (drawableScanned) return cachedDrawable;
            drawableScanned = true;
            try {
                int id = TelegramDrawableResolver.resolveDrawableId(ctx, "msg_translate", "msg_language");
                if (id != 0) {
                    Drawable raw = ctx.getDrawable(id);
                    if (raw != null) {
                        Drawable d = raw.mutate();
                        d.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
                        cachedDrawable = d;
                    }
                }
            } catch (Throwable ignored) {}
            return cachedDrawable;
        }
    }
}
