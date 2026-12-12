package com.magiii.televipnext.features.media.management.neko;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.virtuals.ActionBar.Theme;

/**
 * One bookmark-navigation action in the host's REGULAR shared-media menu.
 *
 * Reuses the normal ActionBarMenu next to search, never the selection toolbar.
 */
final class NekogramBookmarkJumpToolbar {
    interface Click {
        void openSingleBookmark();
    }

    private final Click click;
    private ViewGroup host;
    private ImageView button;

    NekogramBookmarkJumpToolbar(Click click) {
        this.click = click;
    }

    void update(View search, boolean selectionMode, boolean mediaTab,
                boolean hasBookmark) {
        if (!mediaTab) {
            // Remove the entire action from the regular ActionBarMenu when
            // switching to Members, Files, Links, Music, Polls, etc.
            // Recreate the button on returning to the Media tab.
            detach();
            return;
        }
        if (selectionMode) {
            // Keep the normal action mounted, but hidden while selecting.
            if (button != null && button.getVisibility() != View.GONE)
                button.setVisibility(View.GONE);
            return;
        }
        if (search == null || !(search.getParent() instanceof LinearLayout)) {
            if (button != null && button.getVisibility() != View.GONE)
                button.setVisibility(View.GONE);
            return;
        }
        ViewGroup newParent = (ViewGroup) search.getParent();
        if (newParent != host || button == null || button.getParent() != host) {
            detach();
            host = newParent;
            UiDesign.Palette colors = UiDesign.Palette.of(Theme.isLight());
            button = new ImageView(host.getContext());
            button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            button.setImageDrawable(new JumpGlyph(colors.textPrimary, dp(search, 28)));
            button.setBackground(UiDesign.createPillRippleOverlay(
                    colors.ripple, dp(search, 14)));
            button.setPadding(dp(search, 7), dp(search, 10),
                    dp(search, 7), dp(search, 10));
            button.setContentDescription(text(Keys.MediaUiJumpBookmark));
            button.setTooltipText(text(Keys.MediaUiJumpBookmark));
            button.setFocusable(true);
            button.setClickable(true);
            button.setOnClickListener(v -> click.openSingleBookmark());
            int where = Math.max(0, host.indexOfChild(search));
            host.addView(button, where, new LinearLayout.LayoutParams(
                    dp(search, 44), ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (button.isEnabled() != hasBookmark) button.setEnabled(hasBookmark);
        float alpha = hasBookmark ? 1f : 0.32f;
        if (button.getAlpha() != alpha) button.setAlpha(alpha);
        if (button.getVisibility() != View.VISIBLE)
            button.setVisibility(View.VISIBLE);
    }

    void detach() {
        if (button != null && button.getParent() instanceof ViewGroup) {
            ((ViewGroup) button.getParent()).removeView(button);
        }
        button = null;
        host = null;
    }

    private static int dp(View v, int size) {
        return Math.round(v.getResources().getDisplayMetrics().density * size);
    }

    private static String text(String key) {
        String value = Translator.get(key);
        return value == null || value.isEmpty() ? key : value;
    }

    private static final class JumpGlyph extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path line = new Path();
        private final int color;
        private final int size;
        private int alpha = 255;

        JumpGlyph(int color, int size) {
            this.color = color;
            this.size = size;
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            int saved = canvas.save();
            canvas.translate(b.left, b.top);
            canvas.scale(b.width() / 24f, b.height() / 24f);
            paint.setColor(color);
            paint.setAlpha(alpha);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.9f);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
            line.reset();
            line.moveTo(5, 3.5f);
            line.lineTo(15, 3.5f);
            line.lineTo(15, 18);
            line.lineTo(10, 14);
            line.lineTo(5, 18);
            line.close();
            canvas.drawPath(line, paint);
            line.reset();
            line.moveTo(17, 10);
            line.lineTo(22, 10);
            line.moveTo(19.5f, 7.5f);
            line.lineTo(22, 10);
            line.lineTo(19.5f, 12.5f);
            canvas.drawPath(line, paint);
            canvas.restoreToCount(saved);
        }
        @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter f) {
            paint.setColorFilter(f); invalidateSelf();
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
    }
}
