package com.magiii.televipnext.design.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.MaterialRenderer;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.AccentColor;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;


import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Reusable visual widgets extracted from {@link DesignStudioSheet}:
 * card headers, Surface Material carousel and miniature preview, and Atmosphere pack tiles.
 */
final class DesignStudioWidgets {

    private DesignStudioWidgets() {}

    static LinearLayout buildCardHeaderWithPill(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int badgeColor,
            int iconType,
            String title,
            String pillText) {
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(AndroidHelpers.dp(ctx, 16), AndroidHelpers.dp(ctx, 13), AndroidHelpers.dp(ctx, 16), AndroidHelpers.dp(ctx, 11));

        ImageView badge = new ImageView(ctx);
        badge.setImageDrawable(UiDesign.badgeDrawable(
                p, badgeColor, AndroidHelpers.dp(ctx, 8), iconType, ContrastGuard.bestOnColor(badgeColor)));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(ctx, 26), AndroidHelpers.dp(ctx, 26));

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextColor(p.tokens.accentText);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView pill = createCompactPill(ctx, p, mediumTf, pillText);
        LinearLayout.LayoutParams pillLp = UiSheetComponents.wrapWrap();

        if (rtl) {
            pillLp.rightMargin = AndroidHelpers.dp(ctx, 10);
            badgeLp.leftMargin = AndroidHelpers.dp(ctx, 10);
            header.addView(pill, pillLp);
            header.addView(titleTv, titleLp);
            header.addView(badge, badgeLp);
        } else {
            badgeLp.rightMargin = AndroidHelpers.dp(ctx, 10);
            pillLp.leftMargin = AndroidHelpers.dp(ctx, 10);
            header.addView(badge, badgeLp);
            header.addView(titleTv, titleLp);
            header.addView(pill, pillLp);
        }
        return header;
    }

    private static LinearLayout buildMaterialCard(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            DesignConfig.State cfg,
            SurfaceMaterial material,
            boolean selected,
            Runnable onClick) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 10));

        float r = AndroidHelpers.dp(ctx, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(selected ? p.accentSoft : p.pillFillTop);
        bg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, selected ? 1.6f : 0.75f)), selected ? p.accentBlue : p.divider);
        tile.setBackground(bg);
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        tile.setClipToOutline(true);
        UiDesign.attachPressScale(tile);
        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });

        FrameLayout thumbBox = new FrameLayout(ctx);
        MaterialThumbView thumb = new MaterialThumbView(ctx, material, p.light, cfg);
        thumbBox.addView(thumb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(ctx, 72)));

        if (selected) {
            FrameLayout checkCircle = new FrameLayout(ctx);
            GradientDrawable cBg = new GradientDrawable();
            cBg.setShape(GradientDrawable.OVAL);
            cBg.setColor(p.accentBlue);
            checkCircle.setBackground(cBg);
            ImageView checkIv = new ImageView(ctx);
            checkIv.setImageDrawable(UiVectorIcons.checkIcon(p.tokens.onAccentText));
            checkCircle.addView(checkIv, new FrameLayout.LayoutParams(AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 12), Gravity.CENTER));
            FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                    AndroidHelpers.dp(ctx, 18), AndroidHelpers.dp(ctx, 18), Gravity.TOP | (rtl ? Gravity.LEFT : Gravity.RIGHT));
            cLp.setMargins(AndroidHelpers.dp(ctx, 5), AndroidHelpers.dp(ctx, 5), AndroidHelpers.dp(ctx, 5), AndroidHelpers.dp(ctx, 5));
            thumbBox.addView(checkCircle, cLp);
        }
        tile.addView(thumbBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(ctx, 72)));

        TextView lbl = new TextView(ctx);
        lbl.setText(Translator.get(material.labelKey));
        lbl.setTextColor(selected ? p.tokens.accentText : p.textPrimary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        lbl.setTypeface(mediumTf);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams lLp = UiSheetComponents.matchWrap();
        lLp.topMargin = AndroidHelpers.dp(ctx, 7);
        tile.addView(lbl, lLp);

        TextView desc = new TextView(ctx);
        desc.setText(Translator.get(material.descKey));
        desc.setTextColor(p.textSecondary);
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        desc.setLineSpacing(AndroidHelpers.dp(ctx, 1f), 1f);
        desc.setMaxLines(2);
        desc.setMinLines(2);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        desc.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        desc.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams dLp = UiSheetComponents.matchWrap();
        dLp.topMargin = AndroidHelpers.dp(ctx, 2);
        tile.addView(desc, dLp);

        return tile;
    }

    /**
     * Horizontal gesture-isolated Surface Material carousel with next-card peek, smooth reveal of
     * the selected card across live re-theming, and interactive stretch-pill pagination dots.
     */
    static LinearLayout buildMaterialCarousel(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            DesignConfig.State cfg,
            SurfaceMaterial activeMaterial,
            int[] savedScrollX,
            java.util.function.Consumer<SurfaceMaterial> onSelect) {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);

        final int padH = AndroidHelpers.dp(ctx, 12);
        final int gapPx = AndroidHelpers.dp(ctx, 10);
        int screenWidthPx = ctx.getResources().getDisplayMetrics().widthPixels;
        int cardWidthPx = Math.max(
                AndroidHelpers.dp(ctx, 138),
                Math.min(AndroidHelpers.dp(ctx, 162), Math.round(screenWidthPx * 0.38f)));

        final CarouselScrollView hsv = new CarouselScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setHorizontalFadingEdgeEnabled(false);
        hsv.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        hsv.setClipToPadding(false);
        hsv.setPadding(padH, AndroidHelpers.dp(ctx, 12), padH, AndroidHelpers.dp(ctx, 4));
        hsv.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        LinearLayout track = new LinearLayout(ctx);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        SurfaceMaterial[] materials = SurfaceMaterial.values();
        final View[] cardViews = new View[materials.length];
        int activeIdx = 0;

        for (int i = 0; i < materials.length; i++) {
            final SurfaceMaterial m = materials[i];
            boolean selected = (m == activeMaterial);
            if (selected) activeIdx = i;
            LinearLayout tile = buildMaterialCard(ctx, p, mediumTf, rtl, cfg, m, selected, () -> {
                if (savedScrollX != null) {
                    savedScrollX[0] = hsv.getScrollX();
                }
                onSelect.accept(m);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    cardWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(gapPx);
            track.addView(tile, lp);
            cardViews[i] = tile;
        }
        hsv.addView(track, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(hsv, UiSheetComponents.matchWrap());

        // Interactive stretch-pill page dots cleanly underneath the carousel
        LinearLayout dotsRow = new LinearLayout(ctx);
        dotsRow.setOrientation(LinearLayout.HORIZONTAL);
        dotsRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        dotsRow.setGravity(Gravity.CENTER);
        dotsRow.setPadding(padH, AndroidHelpers.dp(ctx, 2), padH, AndroidHelpers.dp(ctx, 6));

        int dotH = AndroidHelpers.dp(ctx, 6);
        int dotActiveW = AndroidHelpers.dp(ctx, 18);
        int dotPadH = AndroidHelpers.dp(ctx, 3);
        int dotHitH = AndroidHelpers.dp(ctx, 24);
        int inactiveDotColor = ContrastGuard.withAlpha(p.textMuted, p.light ? 88 : 112);

        for (int i = 0; i < materials.length; i++) {
            final SurfaceMaterial m = materials[i];
            boolean selected = (m == activeMaterial);
            FrameLayout dotHit = new FrameLayout(ctx);
            dotHit.setPadding(dotPadH, 0, dotPadH, 0);
            View dot = new View(ctx);
            GradientDrawable dBg = new GradientDrawable();
            dBg.setCornerRadius(dotH * 0.5f);
            dBg.setColor(selected ? p.accentBlue : inactiveDotColor);
            dot.setBackground(dBg);
            dotHit.addView(dot, new FrameLayout.LayoutParams(
                    selected ? dotActiveW : dotH, dotH, Gravity.CENTER));
            dotHit.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (savedScrollX != null) {
                    savedScrollX[0] = hsv.getScrollX();
                }
                onSelect.accept(m);
            });
            dotsRow.addView(dotHit, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dotHitH));
        }
        wrap.addView(dotsRow, UiSheetComponents.matchWrap());

        if (savedScrollX != null) {
            hsv.setOnScrollChangeListener((v, sx, sy, oldx, oldy) -> savedScrollX[0] = sx);
        }

        final int selectedIdxFinal = activeIdx;
        final boolean hadSavedScroll = savedScrollX != null && savedScrollX[0] >= 0;
        final int initialRestoreX = hadSavedScroll ? savedScrollX[0] : -1;
        hsv.post(() -> {
            int viewportW = hsv.getWidth();
            if (viewportW <= 0 || selectedIdxFinal < 0 || selectedIdxFinal >= cardViews.length) return;
            View target = cardViews[selectedIdxFinal];
            int maxScroll = Math.max(0, track.getWidth() + hsv.getPaddingLeft() + hsv.getPaddingRight() - viewportW);
            if (hadSavedScroll) {
                int clamped = Math.max(0, Math.min(maxScroll, initialRestoreX));
                hsv.scrollTo(clamped, 0);
                // Gently slide into full view only if the newly tapped card is clipped at an edge
                int visLeft = clamped + padH;
                int visRight = clamped + viewportW - padH;
                int cardLeft = target.getLeft() + hsv.getPaddingLeft();
                int cardRight = target.getRight() + hsv.getPaddingLeft();
                if (cardLeft < visLeft) {
                    hsv.smoothScrollTo(Math.max(0, cardLeft - padH), 0);
                } else if (cardRight > visRight) {
                    hsv.smoothScrollTo(Math.min(maxScroll, cardRight - viewportW + padH), 0);
                }
            } else if (selectedIdxFinal > 0) {
                int cardCenter = target.getLeft() + hsv.getPaddingLeft() + (target.getWidth() / 2);
                int centered = Math.max(0, Math.min(maxScroll, cardCenter - (viewportW / 2)));
                hsv.scrollTo(centered, 0);
                if (savedScrollX != null) savedScrollX[0] = centered;
            } else if (savedScrollX != null) {
                savedScrollX[0] = hsv.getScrollX();
            }
        });

        return wrap;
    }

    /**
     * Unified 4x2 Material-3 split-orb Accent Color grid: dynamic sources (Android 12+
     * {@link AccentColor#MONET} and {@link AccentColor#ATMOSPHERE}) seamlessly share the exact
     * same visual tile grammar as the 6 curated presets.
     */
    static LinearLayout buildAccentColorPicker(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AccentColor activeColor,
            AccentColor fallbackColor,
            AtmospherePack activePack,
            java.util.function.Consumer<AccentColor> onSelect) {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);
        int padH = AndroidHelpers.dp(ctx, 12);
        wrap.setPadding(padH, AndroidHelpers.dp(ctx, 12), padH, AndroidHelpers.dp(ctx, 12));

        boolean showMonet = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
        java.util.List<AccentColor> items = new java.util.ArrayList<>(AccentColor.values().length);
        for (AccentColor c : AccentColor.values()) {
            if (c == AccentColor.MONET && !showMonet) continue;
            items.add(c);
        }

        final int cols = 4;
        final int gapPx = AndroidHelpers.dp(ctx, 8);
        int total = items.size();

        for (int rowStart = 0; rowStart < total; rowStart += cols) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
            if (rowStart > 0) rLp.topMargin = gapPx;

            for (int col = 0; col < cols; col++) {
                int idx = rowStart + col;
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col > 0) cellLp.setMarginStart(gapPx);

                if (idx < total) {
                    final AccentColor c = items.get(idx);
                    boolean selected = (c == activeColor);
                    int[] seeds = PaletteEngine.resolveSeedColors(ctx, p.light, c, activePack, fallbackColor);
                    LinearLayout tile = buildColorSwatchTile(
                            ctx, p, mediumTf, c, seeds[0], seeds[1], selected, () -> {
                                if (!selected) onSelect.accept(c);
                            });
                    row.addView(tile, cellLp);
                } else {
                    row.addView(new View(ctx), cellLp);
                }
            }
            wrap.addView(row, rLp);
        }
        return wrap;
    }

    private static LinearLayout buildColorSwatchTile(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            AccentColor color,
            int seedPrimary,
            int seedSecondary,
            boolean selected,
            Runnable onClick) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(
                AndroidHelpers.dp(ctx, 4),
                AndroidHelpers.dp(ctx, 10),
                AndroidHelpers.dp(ctx, 4),
                AndroidHelpers.dp(ctx, 8));

        float r = AndroidHelpers.dp(ctx, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(selected ? p.accentSoft : p.pillFillTop);
        bg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, selected ? 1.6f : 0.75f)),
                selected ? p.accentBlue : p.divider);
        tile.setBackground(bg);
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        tile.setClipToOutline(true);
        tile.setContentDescription(Translator.get(color.labelKey));
        UiDesign.attachPressScale(tile);
        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });

        int orbPx = AndroidHelpers.dp(ctx, 36);
        int surfaceTone = ContrastGuard.blend(
                p.light ? 0xFFFFFFFF : 0xFF1C212C,
                seedPrimary,
                p.light ? 0.18f : 0.30f);
        FrameLayout orbHost = new FrameLayout(ctx);
        orbHost.addView(new SplitColorOrbView(ctx, seedPrimary, seedSecondary, surfaceTone, p.light),
                new FrameLayout.LayoutParams(orbPx, orbPx, Gravity.CENTER));
        if (selected) {
            int badgePx = AndroidHelpers.dp(ctx, 18);
            FrameLayout checkBadge = new FrameLayout(ctx);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setShape(GradientDrawable.OVAL);
            badgeBg.setColor(p.light ? 0xFFFFFFFF : 0xFF141822);
            checkBadge.setBackground(badgeBg);
            checkBadge.setElevation(AndroidHelpers.dp(ctx, 1.5f));
            ImageView checkIv = new ImageView(ctx);
            int checkTint = ContrastGuard.ensureContrast(
                    seedPrimary, p.light ? 0xFFFFFFFF : 0xFF141822, ContrastGuard.MIN_LARGE_UI_CONTRAST);
            checkIv.setImageDrawable(UiVectorIcons.checkIcon(checkTint));
            checkBadge.addView(checkIv, new FrameLayout.LayoutParams(
                    AndroidHelpers.dp(ctx, 11), AndroidHelpers.dp(ctx, 11), Gravity.CENTER));
            orbHost.addView(checkBadge, new FrameLayout.LayoutParams(badgePx, badgePx, Gravity.CENTER));
        }
        tile.addView(orbHost, new LinearLayout.LayoutParams(orbPx, orbPx));

        TextView lbl = new TextView(ctx);
        lbl.setText(Translator.get(color.labelKey));
        lbl.setTextColor(selected ? p.tokens.accentText : p.textSecondary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        lbl.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lblLp = UiSheetComponents.matchWrap();
        lblLp.topMargin = AndroidHelpers.dp(ctx, 6);
        tile.addView(lbl, lblLp);

        return tile;
    }

    /**
     * Crisp Material-3 3-tone split palette orb: top semicircle shows primary accent, bottom-left
     * quarter shows secondary accent, bottom-right quarter shows soft tonal surface tint.
     */
    private static final class SplitColorOrbView extends View {
        private final int primary;
        private final int secondary;
        private final int surfaceTone;
        private final int strokeColor;
        private final float strokePx;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();

        SplitColorOrbView(Context ctx, int primary, int secondary, int surfaceTone, boolean light) {
            super(ctx);
            this.primary = primary;
            this.secondary = secondary;
            this.surfaceTone = surfaceTone;
            this.strokeColor = light ? 0x1A0F172A : 0x2CFFFFFF;
            float d = ctx.getResources().getDisplayMetrics().density;
            this.strokePx = Math.max(1f, 0.85f * d);
            this.fillPaint.setStyle(Paint.Style.FILL);
            this.strokePaint.setStyle(Paint.Style.STROKE);
            this.strokePaint.setStrokeWidth(this.strokePx);
            this.strokePaint.setColor(this.strokeColor);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            float inset = strokePx * 0.5f;
            oval.set(inset, inset, w - inset, h - inset);

            // Top semicircle: primary accent
            fillPaint.setColor(primary);
            canvas.drawArc(oval, 180f, 180f, true, fillPaint);

            // Bottom-left quarter: secondary accent
            fillPaint.setColor(secondary);
            canvas.drawArc(oval, 90f, 90f, true, fillPaint);

            // Bottom-right quarter: tonal surface tint
            fillPaint.setColor(surfaceTone);
            canvas.drawArc(oval, 0f, 90f, true, fillPaint);

            // Clean hairline outer border
            canvas.drawOval(oval, strokePaint);
        }
    }

    /**
     * HorizontalScrollView that claims horizontal drags once horizontal slop is crossed so
     * swiping through cards inside a tabbed {@code UiBottomSheet} never accidentally triggers
     * a tab switch, while vertical drags continue to scroll the outer sheet seamlessly.
     */
    private static final class CarouselScrollView extends HorizontalScrollView {
        private final int touchSlop;
        private float downX;
        private float downY;
        private boolean horizontalClaimed;

        CarouselScrollView(Context ctx) {
            super(ctx);
            this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = ev.getX();
                downY = ev.getY();
                horizontalClaimed = false;
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dx = Math.abs(ev.getX() - downX);
                float dy = Math.abs(ev.getY() - downY);
                if (dx > touchSlop && dx > dy && (canScrollHorizontally(-1) || canScrollHorizontally(1))) {
                    horizontalClaimed = true;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                horizontalClaimed = false;
            }
            return super.onInterceptTouchEvent(ev);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_MOVE && horizontalClaimed && getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                horizontalClaimed = false;
            }
            return super.onTouchEvent(ev);
        }
    }

    static LinearLayout buildPackGridTile(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AtmospherePack pack,
            boolean selected,
            Runnable onClick) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setMinimumHeight(AndroidHelpers.dp(ctx, 52));
        tile.setPadding(AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 9), AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 9));

        int accent = p.light ? pack.accentLight : pack.accentDark;
        int secondary = p.light ? pack.secondaryLight : pack.secondaryDark;
        int fill = selected ? ContrastGuard.withAlpha(accent, p.light ? 26 : 44) : p.pillFillTop;
        int effectiveSurface = ContrastGuard.compositeOver(fill, ContrastGuard.compositeOver(p.cardFillTop, p.baseBg));
        int safeAccentText = ContrastGuard.ensureContrast(accent, effectiveSurface, ContrastGuard.MIN_TEXT_CONTRAST);

        float r = AndroidHelpers.dp(ctx, 13);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(fill);
        bg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, selected ? 1.5f : 0.75f)), selected ? accent : p.divider);
        tile.setBackground(bg);
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        tile.setClipToOutline(true);
        UiDesign.attachPressScale(tile);
        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });

        FrameLayout medallion = new FrameLayout(ctx);
        GradientDrawable medBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{
                        ContrastGuard.withAlpha(accent, p.light ? 32 : 52),
                        ContrastGuard.withAlpha(secondary, p.light ? 22 : 40)
                });
        medBg.setCornerRadius(AndroidHelpers.dp(ctx, 10));
        medBg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, 0.85f)),
                ContrastGuard.withAlpha(accent, p.light ? 78 : 112));
        medallion.setBackground(medBg);

        ImageView iconIv = new ImageView(ctx);
        iconIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(pack, accent));
        medallion.addView(iconIv, new FrameLayout.LayoutParams(
                AndroidHelpers.dp(ctx, 22), AndroidHelpers.dp(ctx, 22), Gravity.CENTER));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                AndroidHelpers.dp(ctx, 34), AndroidHelpers.dp(ctx, 34));

        TextView lbl = new TextView(ctx);
        lbl.setText(Translator.get(pack.titleKey));
        lbl.setTextColor(selected ? safeAccentText : p.textPrimary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        lbl.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        lbl.setMaxLines(2);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        if (rtl) {
            iconLp.leftMargin = AndroidHelpers.dp(ctx, 9);
            tile.addView(lbl, lblLp);
            tile.addView(medallion, iconLp);
        } else {
            iconLp.rightMargin = AndroidHelpers.dp(ctx, 9);
            tile.addView(medallion, iconLp);
            tile.addView(lbl, lblLp);
        }
        return tile;
    }

    private static TextView createCompactPill(Context ctx, UiDesign.Palette p, Typeface mediumTf, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(p.tokens.accentText);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(mediumTf);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMaxWidth(AndroidHelpers.dp(ctx, 150));
        tv.setPadding(AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 4), AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 4));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidHelpers.dp(ctx, 10));
        bg.setColor(p.accentSoft);
        tv.setBackground(bg);
        return tv;
    }

    /**
     * Crisp live-drawn miniature preview of each {@link SurfaceMaterial} delegating directly to
     * {@link MaterialRenderer#createBackdropDrawable(ColorTokens, float)} and
     * {@link UiDesign#createCardDrawable(UiDesign.Palette, float)} so thumbnails match each
     * material's true backdrop, card physics, chrome, tab strip, and switch silhouette.
     */
    private static final class MaterialThumbView extends View {
        private final ColorTokens tokens;
        private final UiDesign.Palette palette;
        private final Drawable backdrop;
        private final Drawable miniCard;
        private final float d;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint switchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF headerRect = new RectF();
        private final RectF tabRect = new RectF();
        private final RectF activeTabRect = new RectF();
        private final RectF cardRect = new RectF();
        private final RectF textRect = new RectF();
        private final RectF switchRect = new RectF();
        private final RectF thumbRect = new RectF();
        private final int textBarColor;
        private final int tabTrackColor;
        private int lastW = -1;
        private int lastH = -1;

        MaterialThumbView(Context ctx, SurfaceMaterial material, boolean light, DesignConfig.State cfg) {
            super(ctx);
            this.tokens = PaletteEngine.resolve(ctx, light, cfg != null ? cfg : DesignConfig.getState(), material);
            this.palette = UiDesign.Palette.of(tokens);
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.backdrop = MaterialRenderer.createBackdropDrawable(tokens, d);
            float cardR = Math.min(10f * d, tokens.spec.cardRadiusDp * 0.42f * d);
            this.miniCard = UiDesign.createCardDrawable(palette, cardR);
            this.textBarColor = ContrastGuard.withAlpha(tokens.textPrimary, 150);
            this.tabTrackColor = ContrastGuard.withAlpha(tokens.textTertiary, light ? 46 : 64);
            this.strokePaint.setStyle(Paint.Style.STROKE);
            final float radiusPx = Math.min(10f * d, Math.max(3f * d, tokens.spec.cardRadiusDp * 0.45f * d));
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    int vw = view.getWidth();
                    int vh = view.getHeight();
                    if (vw > 0 && vh > 0) {
                        outline.setRoundRect(0, 0, vw, vh, radiusPx);
                    }
                }
            });
            setClipToOutline(true);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            ColorTokens t = tokens;
            MaterialSpec spec = t.spec;
            float pad = 6f * d;
            float cardTop = pad + 15.5f * d;
            if (w != lastW || h != lastH) {
                lastW = w;
                lastH = h;
                backdrop.setBounds(0, 0, w, h);
                cardRect.set(pad, cardTop, w - pad, h - pad);
                float cy = cardRect.centerY();
                switchRect.set(w - pad - 18f * d, cy - 4.5f * d, w - pad - 5f * d, cy + 4.5f * d);
                if (t.switchTrackOnStart != t.switchTrackOnEnd) {
                    switchPaint.setShader(new LinearGradient(
                            switchRect.left, cy, switchRect.right, cy,
                            t.switchTrackOnStart, t.switchTrackOnEnd, Shader.TileMode.CLAMP));
                } else {
                    switchPaint.setShader(null);
                    switchPaint.setColor(t.switchTrackOnStart);
                }
            }

            backdrop.draw(canvas);

            // Structural header reflecting chrome silhouette
            boolean isHud = spec.surfaceStyle == MaterialSpec.SurfaceStyle.CYBER_HUD;
            boolean isBrutal = spec.surfaceStyle == MaterialSpec.SurfaceStyle.NEO_BRUTAL;
            boolean isEditorial = spec.surfaceStyle == MaterialSpec.SurfaceStyle.EDITORIAL_RULED;
            if (spec.usesFloatingChrome) {
                float pillW = w * 0.44f;
                float pillL = (w - pillW) * 0.5f;
                float pillR = isHud ? 2f * d : 3.25f * d;
                paint.setColor(t.pillFillTop);
                headerRect.set(pillL, pad, pillL + pillW, pad + 6.5f * d);
                canvas.drawRoundRect(headerRect, pillR, pillR, paint);
                if (isHud) {
                    strokePaint.setStrokeWidth(Math.max(0.8f, 0.7f * d));
                    strokePaint.setColor(ContrastGuard.withAlpha(t.accentBlue, 150));
                    canvas.drawRoundRect(headerRect, pillR, pillR, strokePaint);
                }
                paint.setColor(t.accentBlue);
                canvas.drawCircle(pillL + 4.5f * d, pad + 3.25f * d, 1.7f * d, paint);
                paint.setColor(t.pillFillTop);
                canvas.drawCircle(pad + 3.2f * d, pad + 3.25f * d, isHud ? 2.6f * d : 3.0f * d, paint);
                canvas.drawCircle(w - pad - 3.2f * d, pad + 3.25f * d, isHud ? 2.6f * d : 3.0f * d, paint);
            } else {
                paint.setColor(t.accentBlue);
                float hdrR = isEditorial ? 0.8f * d : (isBrutal ? 1.4f * d : 2.1f * d);
                headerRect.set(pad, pad + 0.5f * d, w * 0.38f, pad + 4.7f * d);
                canvas.drawRoundRect(headerRect, hdrR, hdrR, paint);
            }

            // Tab strip honoring useSegmentedTabs and bold Neo-Brutal outline
            if (spec.useSegmentedTabs) {
                float tabTop = pad + 8.4f * d;
                float tabR = (isBrutal || isHud) ? 1.5f * d : 2.2f * d;
                paint.setColor(tabTrackColor);
                tabRect.set(pad, tabTop, w - pad, tabTop + 4.6f * d);
                canvas.drawRoundRect(tabRect, tabR, tabR, paint);
                if (isBrutal) {
                    strokePaint.setStrokeWidth(Math.max(1f, 1.0f * d));
                    strokePaint.setColor(palette.tabThumbBorder);
                    canvas.drawRoundRect(tabRect, tabR, tabR, strokePaint);
                }
                paint.setColor(t.tabThumbTop);
                activeTabRect.set(
                        pad + 1f * d, tabTop + 0.7f * d,
                        pad + (w - 2f * pad) * 0.36f, tabTop + 3.9f * d);
                canvas.drawRoundRect(activeTabRect, Math.max(1f * d, tabR - 0.5f * d),
                        Math.max(1f * d, tabR - 0.5f * d), paint);
                if (isBrutal) {
                    strokePaint.setStrokeWidth(Math.max(0.9f, 0.85f * d));
                    strokePaint.setColor(palette.tabThumbBorder);
                    canvas.drawRoundRect(activeTabRect, Math.max(1f * d, tabR - 0.5f * d),
                            Math.max(1f * d, tabR - 0.5f * d), strokePaint);
                }
                paint.setColor(palette.tabThumbActiveText);
                float midY = activeTabRect.centerY();
                textRect.set(activeTabRect.left + 3f * d, midY - 0.7f * d,
                        activeTabRect.right - 3f * d, midY + 0.7f * d);
                canvas.drawRoundRect(textRect, 0.7f * d, 0.7f * d, paint);
            } else {
                float lineY = pad + 11.2f * d;
                paint.setColor(tabTrackColor);
                canvas.drawRect(pad, lineY, w - pad, lineY + (isEditorial ? 0.8f * d : 1.0f * d), paint);
                paint.setColor(t.accentBlue);
                float activeH = isEditorial ? 1.2f * d : 1.6f * d;
                tabRect.set(pad, lineY - 0.6f * d, pad + (w - 2f * pad) * 0.34f, lineY - 0.6f * d + activeH);
                canvas.drawRoundRect(tabRect, isEditorial ? 0f : 0.8f * d, isEditorial ? 0f : 0.8f * d, paint);
            }

            miniCard.setBounds(
                    Math.round(cardRect.left), Math.round(cardRect.top),
                    Math.round(cardRect.right), Math.round(cardRect.bottom));
            miniCard.draw(canvas);

            float cy = cardRect.centerY();
            paint.setColor(textBarColor);
            float txtR = isEditorial ? 0.8f * d : (isBrutal || isHud ? 1.2f * d : 2.2f * d);
            textRect.set(pad + 6f * d, cy - 2.1f * d, w * 0.54f, cy + 2.1f * d);
            canvas.drawRoundRect(textRect, txtR, txtR, paint);

            // Miniature switch matching MaterialSpec.SwitchStyle
            switch (spec.switchStyle) {
                case BRUTAL_BOX: {
                    float sr = 1.5f * d;
                    canvas.drawRoundRect(switchRect, sr, sr, switchPaint);
                    strokePaint.setStrokeWidth(Math.max(1f, 1.1f * d));
                    strokePaint.setColor(palette.tabThumbBorder);
                    canvas.drawRoundRect(switchRect, sr, sr, strokePaint);
                    float sz = 5.4f * d;
                    thumbRect.set(switchRect.right - 2f * d - sz, cy - sz * 0.5f,
                            switchRect.right - 2f * d, cy + sz * 0.5f);
                    paint.setColor(t.switchThumb);
                    canvas.drawRoundRect(thumbRect, 1f * d, 1f * d, paint);
                    canvas.drawRoundRect(thumbRect, 1f * d, 1f * d, strokePaint);
                    break;
                }
                case HUD_TECH: {
                    float sr = 1.5f * d;
                    canvas.drawRoundRect(switchRect, sr, sr, switchPaint);
                    strokePaint.setStrokeWidth(Math.max(0.8f, 0.8f * d));
                    strokePaint.setColor(ContrastGuard.withAlpha(t.accentBlue, 180));
                    canvas.drawRoundRect(switchRect, sr, sr, strokePaint);
                    thumbRect.set(switchRect.right - 4.4f * d, cy - 2.9f * d,
                            switchRect.right - 2.0f * d, cy + 2.9f * d);
                    paint.setColor(t.switchThumb);
                    canvas.drawRoundRect(thumbRect, 0.6f * d, 0.6f * d, paint);
                    break;
                }
                case EDITORIAL_SLIM: {
                    thumbRect.set(switchRect.left, cy - 1.3f * d, switchRect.right, cy + 1.3f * d);
                    canvas.drawRoundRect(thumbRect, 1.3f * d, 1.3f * d, switchPaint);
                    float kx = switchRect.right - 2.8f * d;
                    paint.setColor(t.switchThumb);
                    canvas.drawCircle(kx, cy, 3.0f * d, paint);
                    strokePaint.setStrokeWidth(Math.max(0.9f, 0.9f * d));
                    strokePaint.setColor(t.accentBlue);
                    canvas.drawCircle(kx, cy, 3.0f * d, strokePaint);
                    break;
                }
                case IOS_PILL:
                default: {
                    thumbRect.set(switchRect.left, cy - 4f * d, switchRect.right, cy + 4f * d);
                    canvas.drawRoundRect(thumbRect, 4f * d, 4f * d, switchPaint);
                    paint.setColor(t.switchThumb);
                    canvas.drawCircle(switchRect.right - 4f * d, cy, 2.7f * d, paint);
                    break;
                }
            }
        }
    }
}
