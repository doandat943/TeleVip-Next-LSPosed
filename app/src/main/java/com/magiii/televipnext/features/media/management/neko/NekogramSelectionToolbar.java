package com.magiii.televipnext.features.media.management.neko;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.virtuals.ActionBar.Theme;

/**
 * Three compact actions INSIDE the host's existing selection ActionBarMenu.
 * This Nekogram-only view adapter never changes the host toolbar's click IDs
 * or installs a detached floating overlay.
 */
final class NekogramSelectionToolbar {
    interface Actions {
        void selectAll();
        void selectRange();
        void toggleBookmarks();
    }

    private final Actions actions;
    private ViewGroup parent;
    private ImageView all;
    private ImageView range;
    private ImageView star;

    NekogramSelectionToolbar(Actions actions) {
        this.actions = actions;
    }

    void update(View forward, int nativeSelected, int allSelected,
                boolean everySelectedBookmarked, boolean thumbnailTab) {
        if (forward == null || nativeSelected == 0 || !(forward.getParent() instanceof ViewGroup)) {
            detach();
            return;
        }
        ViewGroup desiredParent = (ViewGroup) forward.getParent();
        if (!(desiredParent instanceof LinearLayout)) {
            detach();
            return; // Unknown host layout: fail closed instead of overlaying it.
        }
        if (parent != desiredParent || all == null || all.getParent() != parent) {
            detach();
            parent = desiredParent;
            int index = Math.max(0, parent.indexOfChild(forward));
            UiDesign.Palette palette = UiDesign.Palette.of(Theme.isLight());
            all = item(parent, palette, 0, text(Keys.MediaUiSelectAllHint),
                    v -> actions.selectAll());
            range = item(parent, palette, 1, text(Keys.MediaSelectRange),
                    v -> actions.selectRange());
            star = item(parent, palette, 2, text(Keys.MediaBookmarkSelected),
                    v -> actions.toggleBookmarks());
            // Insert before the native forward icon; original actions stay intact.
            parent.addView(all, index, lp(parent, 45));
            parent.addView(range, index + 1, lp(parent, 45));
            parent.addView(star, index + 2, lp(parent, 45));
        }
        boolean canRange = allSelected >= 2;
        range.setEnabled(canRange);
        range.setAlpha(canRange ? 1f : 0.32f);
        all.setContentDescription(text(Keys.MediaUiSelectAllHint) + " · " + allSelected);
        boolean canBookmark = allSelected == 1 && thumbnailTab;
        star.setEnabled(canBookmark);
        star.setAlpha(canBookmark ? 1f : 0.32f);
        star.setContentDescription(text(Keys.MediaBookmarkSelected));
        ((Glyph) star.getDrawable()).setFilled(
                canBookmark && everySelectedBookmarked);
        View visibilityOwner = forward;
        int visible = visibilityOwner.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE;
        all.setVisibility(visible);
        range.setVisibility(visible);
        // Non-media selection screens must not show even a disabled star.
        star.setVisibility(thumbnailTab ? visible : View.GONE);
    }

    void detach() {
        if (parent != null) {
            remove(all);
            remove(range);
            remove(star);
        }
        all = null;
        range = null;
        star = null;
        parent = null;
    }

    private static void remove(View child) {
        if (child != null && child.getParent() instanceof ViewGroup) {
            ((ViewGroup) child.getParent()).removeView(child);
        }
    }

    private static ImageView item(ViewGroup host, UiDesign.Palette p, int type,
                                  String description, View.OnClickListener listener) {
        ImageView view = new ImageView(host.getContext());
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        view.setImageDrawable(new Glyph(type, p.textPrimary, dp(host, 28)));
        view.setContentDescription(description);
        view.setTooltipText(description);
        view.setFocusable(true);
        view.setClickable(true);
        view.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(host, 14)));
        view.setPadding(dp(host, 5), dp(host, 7), dp(host, 5), dp(host, 7));
        view.setOnClickListener(listener);
        return view;
    }

    private static LinearLayout.LayoutParams lp(View host, int widthDp) {
        return new LinearLayout.LayoutParams(dp(host, widthDp), ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static int dp(View host, int v) {
        return Math.round(host.getResources().getDisplayMetrics().density * v);
    }

    private static String text(String key) {
        String translated = Translator.get(key);
        return translated == null || translated.trim().isEmpty() ? key : translated;
    }

    private static final class Glyph extends Drawable {
        private final int type;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private int color;
        private int alpha = 255;
        private boolean filled;
        private final int intrinsicPx;

        Glyph(int type, int color, int intrinsicPx) {
            this.type = type;
            this.color = color;
            this.intrinsicPx = intrinsicPx;
        }

        void setFilled(boolean filled) {
            if (this.filled != filled) {
                this.filled = filled;
                invalidateSelf();
            }
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            int saved = canvas.save();
            canvas.translate(b.left, b.top);
            canvas.scale(b.width() / 24f, b.height() / 24f);
            paint.setColor(color);
            paint.setAlpha(alpha);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            path.reset();

            if (type == 0) {
                canvas.drawRoundRect(3, 4, 21, 20, 3, 3, paint);
                path.moveTo(7, 12);
                path.lineTo(10.5f, 15.5f);
                path.lineTo(17, 9);
                canvas.drawPath(path, paint);
            } else if (type == 1) {
                canvas.drawCircle(5.5f, 12, 2.5f, paint);
                canvas.drawCircle(18.5f, 12, 2.5f, paint);
                canvas.drawLine(9.5f, 12, 14.5f, 12, paint);
                path.moveTo(12, 9.6f);
                path.lineTo(14.5f, 12);
                path.lineTo(12, 14.4f);
                canvas.drawPath(path, paint);
            } else {
                for (int i = 0; i < 10; i++) {
                    double t = -Math.PI / 2 + i * Math.PI / 5;
                    float radius = (i % 2 == 0) ? 9.1f : 4f;
                    float x = 12f + radius * (float) Math.cos(t);
                    float y = 12f + radius * (float) Math.sin(t);
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                if (filled) paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(path, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            canvas.restoreToCount(saved);
        }

        @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return intrinsicPx; }
        @Override public int getIntrinsicHeight() { return intrinsicPx; }
    }
}
