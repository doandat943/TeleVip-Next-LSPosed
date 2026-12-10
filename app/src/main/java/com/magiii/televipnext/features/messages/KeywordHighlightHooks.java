package com.magiii.televipnext.features.messages;

import android.graphics.Color;
import android.graphics.Paint;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.StyleSpan;
import android.graphics.Typeface;
import android.view.View;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.hooks.MessageBubblePipeline;
import com.magiii.televipnext.logging.Logger;

import java.util.List;

/**
 * Highlights messages containing user-defined keywords via {@link MessageBubblePipeline}:
 * draws a soft accent bubble tint + left accent stroke and highlights matched keyword spans inline.
 */
public final class KeywordHighlightHooks {

    private static volatile boolean initialized = false;
    private static final Paint FILL_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint STROKE_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);

    static {
        FILL_PAINT.setStyle(Paint.Style.FILL);
        STROKE_PAINT.setStyle(Paint.Style.STROKE);
        STROKE_PAINT.setStrokeWidth(3.2f);
    }

    private KeywordHighlightHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            MessageBubblePipeline.registerBackgroundDecorator(new MessageBubblePipeline.BubbleBackgroundDecorator() {
                @Override
                public boolean shouldDecorate(View cell, Object messageObject) {
                    KeywordHighlightConfig.State st = KeywordHighlightConfig.peek();
                    if (!st.enabled || !st.tintBubble || st.rules.isEmpty()) return false;
                    return resolveHighlightColor(messageObject, st) != 0;
                }

                @Override
                public int getDecorationStateKey(View cell, Object messageObject) {
                    KeywordHighlightConfig.State st = KeywordHighlightConfig.peek();
                    if (!st.enabled || !st.tintBubble || st.rules.isEmpty()) return 0;
                    return resolveHighlightColor(messageObject, st);
                }

                @Override
                public void onBubbleBackgroundDrawn(MessageBubblePipeline.BubbleSurface surface) {
                    KeywordHighlightConfig.State st = KeywordHighlightConfig.peek();
                    int color = resolveHighlightColor(surface.messageObject, st);
                    if (color == 0 || surface.canvas == null || surface.path == null) return;
                    int alphaFill = surface.lightTheme ? 34 : 46;
                    int alphaStroke = surface.lightTheme ? 150 : 185;
                    FILL_PAINT.setColor(Color.argb(alphaFill, Color.red(color), Color.green(color), Color.blue(color)));
                    STROKE_PAINT.setColor(Color.argb(alphaStroke, Color.red(color), Color.green(color), Color.blue(color)));
                    surface.canvas.drawPath(surface.path, FILL_PAINT);
                    surface.canvas.drawPath(surface.path, STROKE_PAINT);
                }
            });

            MessageBubblePipeline.registerCellBindObserver((cell, messageObject) -> {
                KeywordHighlightConfig.State st = KeywordHighlightConfig.peek();
                if (!st.enabled || st.rules.isEmpty() || messageObject == null) return;
                applyInlineSpans(messageObject, "messageText", st);
                applyInlineSpans(messageObject, "caption", st);
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static int resolveHighlightColor(Object messageObject, KeywordHighlightConfig.State st) {
        if (messageObject == null) return 0;
        CharSequence txt = readCharSeq(messageObject, "messageText");
        int c = KeywordHighlightConfig.matchFirstColor(txt, st);
        if (c != 0) return c;
        CharSequence cap = readCharSeq(messageObject, "caption");
        return KeywordHighlightConfig.matchFirstColor(cap, st);
    }

    private static void applyInlineSpans(Object messageObject, String fieldName, KeywordHighlightConfig.State st) {
        CharSequence raw = readCharSeq(messageObject, fieldName);
        if (raw == null || raw.length() == 0) return;
        List<KeywordHighlightConfig.MatchSpan> matches = KeywordHighlightConfig.findMatches(raw, st);
        if (matches.isEmpty()) return;

        Spannable sp;
        if (raw instanceof Spannable) {
            sp = (Spannable) raw;
        } else {
            sp = new SpannableStringBuilder(raw);
            MappedReflect.setObject(messageObject, "MessageObject", fieldName, sp);
        }
        // Avoid duplicating spans on recycled binds
        HighlightMarkerSpan[] existing = sp.getSpans(0, sp.length(), HighlightMarkerSpan.class);
        if (existing != null && existing.length > 0) return;

        for (KeywordHighlightConfig.MatchSpan m : matches) {
            if (m.start >= 0 && m.end <= sp.length() && m.start < m.end) {
                int bg = Color.argb(72, Color.red(m.colorArgb), Color.green(m.colorArgb), Color.blue(m.colorArgb));
                sp.setSpan(new HighlightMarkerSpan(bg), m.start, m.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sp.setSpan(new StyleSpan(Typeface.BOLD), m.start, m.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }

    private static CharSequence readCharSeq(Object messageObject, String fieldName) {
        Object v = MappedReflect.getObject(messageObject, "MessageObject", fieldName);
        return v instanceof CharSequence ? (CharSequence) v : null;
    }

    private static final class HighlightMarkerSpan extends BackgroundColorSpan {
        HighlightMarkerSpan(int color) {
            super(color);
        }
    }
}
