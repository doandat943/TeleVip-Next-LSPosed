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
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.xposed.pipelines.BubbleSideButton;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;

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
            public BubbleSideButton.ButtonState evaluate(View cell, Object rawMsgObj) {
                if (rawMsgObj == null) return null;
                TranslatorConfig.State state = TranslatorConfig.getState();
                if (!state.bubbleTranslateEnabled) {
                    return null;
                }
                if (MessageBubblePipeline.isMessageOutgoing(rawMsgObj) && !state.bubbleTranslateOutgoing) {
                    return null;
                }

                boolean inlineTranslated = TranslatorHooks.isMessageInlineTranslated(rawMsgObj);
                boolean inFlight = TranslatorHooks.isMessageInlineInFlight(rawMsgObj);
                if (!inlineTranslated && !inFlight) {
                    String rawText = AiMessageMenuHooks.extractMessageText(new MessageObject(rawMsgObj));
                    Object tlMsg = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
                    String origLang = tlMsg != null
                            ? MappedReflect.getString(tlMsg, "TLRPC$Message", "originalLanguage") : null;
                    int account = TranslatorHooks.extractMessageAccount(rawMsgObj);
                    long dialogId = MessageObject.resolveDialogId(rawMsgObj, tlMsg);
                    String targetLang = TranslatorHooks.resolveBubbleTargetLang(account, dialogId, state);
                    if (!BubbleLangDetector.shouldOfferBubbleButton(state, rawText, origLang, targetLang)) {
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
                drawTranslateIcon(ctx, canvas, cx, cy, iconSizePx, res());
            }

            @Override
            public void onTap(View cell, Object rawMsgObj) {
                TranslatorHooks.toggleInlineMessageTranslation(cell, rawMsgObj);
            }

            @Override
            public int getLongPressTimeoutMs(View cell, Object rawMsgObj) {
                return TranslatorConfig.getState().bubbleTranslateHoldMs;
            }

            @Override
            public void onLongPress(View cell, Object rawMsgObj) {
                TranslatorHooks.openDeepTranslateSheet(cell, rawMsgObj);
            }
        };
    }

    private static void drawTranslateIcon(
            Context ctx, Canvas canvas, float cx, float cy, float sizePx, DrawResources r) {
        Drawable d = r.resolveTranslateDrawable(ctx);
        if (d != null) {
            int half = Math.round(sizePx * 0.5f);
            int l = Math.round(cx) - half;
            int t = Math.round(cy) - half;
            d.setBounds(l, t, l + half * 2, t + half * 2);
            d.draw(canvas);
            return;
        }
        drawFallbackTranslateVector(ctx, canvas, cx, cy, sizePx, r);
    }

    private static void drawFallbackTranslateVector(
            Context ctx, Canvas canvas, float cx, float cy, float sizePx, DrawResources r) {
        float s = sizePx / 24f;
        float ox = cx - sizePx * 0.5f;
        float oy = cy - sizePx * 0.5f;
        r.iconPaint.setStrokeWidth(Math.max(1.4f, MessageBubblePipeline.dpf(ctx, 1.65f)));
        r.iconPaint.setColor(Color.WHITE);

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
