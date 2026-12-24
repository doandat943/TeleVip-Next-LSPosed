package com.magiii.televipnext.features.media.management;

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

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

/**
 * Toolbar controls injected into Telegram's existing shared-media ActionBarMenu:
 * Select All, Select Range, and Bookmark inside the selection menu; Jump to Bookmark
 * inside the regular menu next to search.
 */
final class SharedMediaToolbar {

    interface SelectionActions {
        void selectAll();
        void selectRange();
        void toggleBookmark();
    }

    private final SelectionActions actions;
    private ViewGroup parent;
    private ImageView all;
    private ImageView range;
    private ImageView star;

    SharedMediaToolbar(SelectionActions actions) {
        this.actions = actions;
    }

    void update(
            View forward,
            int nativeSelected,
            int allSelected,
            boolean everySelectedBookmarked,
            boolean thumbnailTab) {
        if (forward == null || nativeSelected == 0 || !(forward.getParent() instanceof ViewGroup)) {
            detach();
            return;
        }
        ViewGroup desiredParent = (ViewGroup) forward.getParent();
        if (!(desiredParent instanceof LinearLayout)) {
            detach();
            return;
        }
        if (parent != desiredParent || all == null || all.getParent() != parent) {
            detach();
            parent = desiredParent;
            int index = Math.max(0, parent.indexOfChild(forward));
            UiDesign.Palette palette = UiDesign.Palette.of(Theme.isLight());
            all = createIconButton(parent, palette, Glyph.SELECT_ALL,
                    text(Keys.MediaUiSelectAllHint), v -> actions.selectAll());
            range = createIconButton(parent, palette, Glyph.SELECT_RANGE,
                    text(Keys.MediaSelectRange), v -> actions.selectRange());
            star = createIconButton(parent, palette, Glyph.STAR,
                    text(Keys.MediaBookmarkSelected), v -> actions.toggleBookmark());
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
        ((Glyph) star.getDrawable()).setFilled(canBookmark && everySelectedBookmarked);

        int visible = forward.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE;
        all.setVisibility(visible);
        range.setVisibility(visible);
        star.setVisibility(thumbnailTab ? visible : View.GONE);
    }

    void detach() {
        remove(all);
        remove(range);
        remove(star);
        all = null;
        range = null;
        star = null;
        parent = null;
    }

    static final class BookmarkJumpButton {
        private final Runnable onClick;
        private ViewGroup host;
        private ImageView button;

        BookmarkJumpButton(Runnable onClick) {
            this.onClick = onClick;
        }

        void update(View search, boolean selectionMode, boolean mediaTab, boolean hasBookmark) {
            if (!mediaTab) {
                detach();
                return;
            }
            if (selectionMode) {
                if (button != null && button.getVisibility() != View.GONE) {
                    button.setVisibility(View.GONE);
                }
                return;
            }
            if (search == null || !(search.getParent() instanceof LinearLayout)) {
                if (button != null && button.getVisibility() != View.GONE) {
                    button.setVisibility(View.GONE);
                }
                return;
            }
            ViewGroup newParent = (ViewGroup) search.getParent();
            if (newParent != host || button == null || button.getParent() != host) {
                detach();
                host = newParent;
                UiDesign.Palette colors = UiDesign.Palette.of(Theme.isLight());
                button = createIconButton(host, colors, Glyph.BOOKMARK_JUMP,
                        text(Keys.MediaUiJumpBookmark), v -> onClick.run());
                button.setPadding(dp(search, 7), dp(search, 10), dp(search, 7), dp(search, 10));
                int where = Math.max(0, host.indexOfChild(search));
                host.addView(button, where, lp(search, 44));
            }
            if (button.isEnabled() != hasBookmark) button.setEnabled(hasBookmark);
            float alpha = hasBookmark ? 1f : 0.32f;
            if (button.getAlpha() != alpha) button.setAlpha(alpha);
            if (button.getVisibility() != View.VISIBLE) button.setVisibility(View.VISIBLE);
        }

        void detach() {
            remove(button);
            button = null;
            host = null;
        }
    }

    private static ImageView createIconButton(
            ViewGroup host,
            UiDesign.Palette p,
            int glyphType,
            String description,
            View.OnClickListener listener) {
        ImageView view = new ImageView(host.getContext());
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        view.setImageDrawable(new Glyph(glyphType, p.textPrimary, dp(host, 28)));
        view.setContentDescription(description);
        view.setTooltipText(description);
        view.setFocusable(true);
        view.setClickable(true);
        view.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(host, 14)));
        view.setPadding(dp(host, 5), dp(host, 7), dp(host, 5), dp(host, 7));
        view.setOnClickListener(listener);
        return view;
    }

    private static void remove(View child) {
        if (child != null && child.getParent() instanceof ViewGroup) {
            ((ViewGroup) child.getParent()).removeView(child);
        }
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
        static final int SELECT_ALL = 0;
        static final int SELECT_RANGE = 1;
        static final int STAR = 2;
        static final int BOOKMARK_JUMP = 3;

        private final int type;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int color;
        private final int intrinsicPx;
        private int alpha = 255;
        private boolean filled;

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

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            int saved = canvas.save();
            canvas.translate(b.left, b.top);
            canvas.scale(b.width() / 24f, b.height() / 24f);
            paint.setColor(color);
            paint.setAlpha(alpha);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(type == BOOKMARK_JUMP ? 1.9f : 2f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            path.reset();

            if (type == SELECT_ALL) {
                canvas.drawRoundRect(3, 4, 21, 20, 3, 3, paint);
                path.moveTo(7, 12);
                path.lineTo(10.5f, 15.5f);
                path.lineTo(17, 9);
                canvas.drawPath(path, paint);
            } else if (type == SELECT_RANGE) {
                canvas.drawCircle(5.5f, 12, 2.5f, paint);
                canvas.drawCircle(18.5f, 12, 2.5f, paint);
                canvas.drawLine(9.5f, 12, 14.5f, 12, paint);
                path.moveTo(12, 9.6f);
                path.lineTo(14.5f, 12);
                path.lineTo(12, 14.4f);
                canvas.drawPath(path, paint);
            } else if (type == STAR) {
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
            } else {
                path.moveTo(5, 3.5f);
                path.lineTo(15, 3.5f);
                path.lineTo(15, 18);
                path.lineTo(10, 14);
                path.lineTo(5, 18);
                path.close();
                canvas.drawPath(path, paint);
                path.reset();
                path.moveTo(17, 10);
                path.lineTo(22, 10);
                path.moveTo(19.5f, 7.5f);
                path.lineTo(22, 10);
                path.lineTo(19.5f, 12.5f);
                canvas.drawPath(path, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            canvas.restoreToCount(saved);
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public int getIntrinsicWidth() {
            return intrinsicPx;
        }

        @Override
        public int getIntrinsicHeight() {
            return intrinsicPx;
        }
    }
}
