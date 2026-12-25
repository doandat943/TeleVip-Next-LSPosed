package com.magiii.televipnext.features.translator;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.view.View;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.xposed.pipelines.BubbleSideButton;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;

import java.lang.ref.WeakReference;
import java.util.Objects;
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

    private static volatile boolean initialized = false;
    private static DrawResources drawResources;
    // UI-thread-only eligibility cache keyed by live ChatMessageCell so onDrawOverlays does 0 reflection/regex per frame.
    private static final WeakHashMap<View, EvalCache> EVAL_CACHE = new WeakHashMap<>();

    private static final class EvalCache {
        Object cellMsgObj;
        Object targetMsgObj;
        Object tlMsg;
        int account;
        long dialogId;
        int configStamp;
        String msgKey;
        boolean privacyAllowed;
        String rawText;
        String textKey;
        String origLang;
        String detectedLang;
        String targetLang;
        boolean pendingDetect;
        boolean textEligible;
        boolean voiceTranscriptionReady;
        int voiceTranscriptionHash;
    }

    private BubbleQuickTranslate() {}

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        MessageBubblePipeline.registerSideButton(createAction());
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
                    int account = 0;
                    long dialogId = 0L;
                    String msgKey = null;
                    boolean privacyAllowed = false;
                    String rawText = "";
                    String textKey = "";
                    String origLang = null;
                    String detectedLang = null;
                    String targetLang = null;
                    boolean pendingDetect = false;
                    boolean textEligible = false;
                    boolean voiceReady = false;
                    int voiceHash = 0;
                    if (!outgoingBlocked) {
                        tlMsg = MappedReflect.getObject(targetMsgObj, "MessageObject", "messageOwner");
                        account = TranslatorHooks.extractMessageAccount(targetMsgObj);
                        dialogId = MessageObject.resolveDialogId(targetMsgObj, tlMsg);
                        int msgId = tlMsg != null ? MappedReflect.getInt(tlMsg, "TLRPC$Message", "id") : 0;
                        msgKey = (dialogId != 0L && msgId != 0)
                                ? (account + ":" + dialogId + ":" + msgId) : null;
                        privacyAllowed = TranslatorHooks.preparePrivacySafeState(account, dialogId, state) != null;
                        if (privacyAllowed) {
                            voiceReady = MessageObject.isVoiceTranscriptionReady(tlMsg);
                            voiceHash = voiceReady ? MessageObject.extractVoiceTranscriptionText(tlMsg).hashCode() : 0;
                            rawText = MessageObject.extractText(targetMsgObj);
                            textKey = BubbleLangDetector.normalizeForDetectionKey(rawText);
                            origLang = (!voiceReady && tlMsg != null)
                                    ? MappedReflect.getString(tlMsg, "TLRPC$Message", "originalLanguage") : null;
                            detectedLang = textKey.isEmpty() ? null : OnDeviceLangDetector.peekCached(textKey);
                            targetLang = TranslatorHooks.resolveBubbleTargetLangCached(account, dialogId, state, configStamp);
                            BubbleLangDetector.OfferDecision dec = BubbleLangDetector.evaluateOffer(
                                    state, rawText, origLang, detectedLang, targetLang);
                            textEligible = (dec == BubbleLangDetector.OfferDecision.OFFER);
                            pendingDetect = (dec == BubbleLangDetector.OfferDecision.PENDING);
                            if (pendingDetect && cell != null && !textKey.isEmpty()) {
                                requestOnDeviceDetection(cell, textKey);
                            }
                        }
                    }
                    if (cache != null) {
                        cache.cellMsgObj = rawMsgObj;
                        cache.targetMsgObj = targetMsgObj;
                        cache.tlMsg = tlMsg;
                        cache.account = account;
                        cache.dialogId = dialogId;
                        cache.configStamp = configStamp;
                        cache.msgKey = msgKey;
                        cache.privacyAllowed = privacyAllowed;
                        cache.rawText = rawText;
                        cache.textKey = textKey;
                        cache.origLang = origLang;
                        cache.detectedLang = detectedLang;
                        cache.targetLang = targetLang;
                        cache.pendingDetect = pendingDetect;
                        cache.textEligible = textEligible;
                        cache.voiceTranscriptionReady = voiceReady;
                        cache.voiceTranscriptionHash = voiceHash;
                    } else {
                        if (!privacyAllowed) return null;
                        boolean inlineTranslated = TranslatorHooks.isMessageInlineTranslatedByKey(msgKey, targetMsgObj);
                        boolean inFlight = TranslatorHooks.isMessageInlineInFlightByKey(msgKey);
                        if (!inlineTranslated && !inFlight && !textEligible) return null;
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
                        cache.rawText = MessageObject.extractText(targetMsgObj);
                        cache.textKey = BubbleLangDetector.normalizeForDetectionKey(cache.rawText);
                        cache.origLang = (!curVoiceReady && cache.tlMsg != null)
                                ? MappedReflect.getString(cache.tlMsg, "TLRPC$Message", "originalLanguage") : null;
                        cache.detectedLang = cache.textKey.isEmpty() ? null : OnDeviceLangDetector.peekCached(cache.textKey);
                        cache.targetLang = TranslatorHooks.resolveBubbleTargetLangCached(
                                cache.account, cache.dialogId, state, configStamp);
                        BubbleLangDetector.OfferDecision dec = BubbleLangDetector.evaluateOffer(
                                state, cache.rawText, cache.origLang, cache.detectedLang, cache.targetLang);
                        cache.textEligible = (dec == BubbleLangDetector.OfferDecision.OFFER);
                        cache.pendingDetect = (dec == BubbleLangDetector.OfferDecision.PENDING);
                        if (cache.pendingDetect && !cache.textKey.isEmpty()) {
                            requestOnDeviceDetection(cell, cache.textKey);
                        }
                    } else {
                        String curOrigLang = (!cache.voiceTranscriptionReady && cache.origLang == null && cache.tlMsg != null)
                                ? MappedReflect.getString(cache.tlMsg, "TLRPC$Message", "originalLanguage")
                                : (cache.voiceTranscriptionReady ? null : cache.origLang);
                        String curTargetLang = TranslatorHooks.resolveBubbleTargetLangCached(
                                cache.account, cache.dialogId, state, configStamp);
                        String curDetectedLang = (cache.pendingDetect && cache.textKey != null && !cache.textKey.isEmpty())
                                ? OnDeviceLangDetector.peekCached(cache.textKey)
                                : cache.detectedLang;
                        if (!Objects.equals(curOrigLang, cache.origLang)
                                || !Objects.equals(curTargetLang, cache.targetLang)
                                || !Objects.equals(curDetectedLang, cache.detectedLang)) {
                            cache.origLang = curOrigLang;
                            cache.targetLang = curTargetLang;
                            cache.detectedLang = curDetectedLang;
                            BubbleLangDetector.OfferDecision dec = BubbleLangDetector.evaluateOffer(
                                    state, cache.rawText, curOrigLang, curDetectedLang, curTargetLang);
                            cache.textEligible = (dec == BubbleLangDetector.OfferDecision.OFFER);
                            cache.pendingDetect = (dec == BubbleLangDetector.OfferDecision.PENDING);
                            if (cache.pendingDetect && cache.textKey != null && !cache.textKey.isEmpty()) {
                                requestOnDeviceDetection(cell, cache.textKey);
                            }
                        }
                    }
                }

                boolean inFlight = TranslatorHooks.isMessageInlineInFlightByKey(cache.msgKey);
                boolean inlineTranslated = TranslatorHooks.isMessageInlineTranslatedByKey(cache.msgKey, targetMsgObj);
                if (!inlineTranslated && !inFlight) {
                    if (!cache.privacyAllowed || !cache.textEligible) {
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

    private static void requestOnDeviceDetection(View cell, String textKey) {
        if (cell == null || textKey == null || textKey.isEmpty()) return;
        final WeakReference<View> cellRef = new WeakReference<>(cell);
        OnDeviceLangDetector.requestDetect(cell.getContext(), textKey, () -> {
            View live = cellRef.get();
            if (live != null && live.isAttachedToWindow()) {
                MessageBubblePipeline.invalidateCellWithParent(live);
            }
        });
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
