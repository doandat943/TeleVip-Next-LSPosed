package com.magiii.televipnext.design.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;

import java.util.ArrayList;
import java.util.List;

import com.magiii.televipnext.utils.AndroidHelpers;
/**
 * Reusable visual widgets and helpers extracted from {@link DesignStudioSheet}:
 * card headers, material thumbnails, swatch chips, mode pills, pack tiles, launcher rows,
 * flow-wrap layout, and recursive group interaction control.
 */
final class DesignStudioWidgets {

    private DesignStudioWidgets() {}

    /**
     * Applies unified selected / unselected chip styling inside Design Studio cards:
     * active uses solid accent with WCAG-safe {@code onAccentText}; unselected uses neutral
     * {@code pillFillTop} with hairline {@code divider} border so all chip rows in a card match.
     */
    static void styleSelectableChip(
            Context ctx, UiDesign.Palette p, TextView chip, boolean active, float radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radius);
        if (active) {
            bg.setColor(p.accentBlue);
            chip.setTextColor(p.tokens.onAccentText);
            chip.setForeground(UiDesign.createPillRippleOverlay(
                    ContrastGuard.withAlpha(p.tokens.onAccentText, 46), radius));
        } else {
            bg.setColor(p.pillFillTop);
            bg.setStroke(Math.max(1, UiDesign.dp(ctx, 0.75f)), p.divider);
            chip.setTextColor(p.textPrimary);
            chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        }
        chip.setBackground(bg);
    }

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
        badge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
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

    static LinearLayout buildMaterialCard(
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
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(ctx, 56)));

        if (selected) {
            FrameLayout checkCircle = new FrameLayout(ctx);
            GradientDrawable cBg = new GradientDrawable();
            cBg.setShape(GradientDrawable.OVAL);
            cBg.setColor(p.accentBlue);
            checkCircle.setBackground(cBg);
            ImageView checkIv = new ImageView(ctx);
            checkIv.setImageDrawable(UiDesign.UiIcons.checkIcon(p.tokens.onAccentText));
            checkCircle.addView(checkIv, new FrameLayout.LayoutParams(AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 12), Gravity.CENTER));
            FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                    AndroidHelpers.dp(ctx, 18), AndroidHelpers.dp(ctx, 18), Gravity.TOP | (rtl ? Gravity.LEFT : Gravity.RIGHT));
            cLp.setMargins(AndroidHelpers.dp(ctx, 5), AndroidHelpers.dp(ctx, 5), AndroidHelpers.dp(ctx, 5), AndroidHelpers.dp(ctx, 5));
            thumbBox.addView(checkCircle, cLp);
        }
        tile.addView(thumbBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(ctx, 56)));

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

    static LinearLayout buildNamedSwatchChip(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String label,
            int colorPrimary,
            int colorSecondary,
            boolean selected,
            Runnable onClick) {
        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setMinimumHeight(AndroidHelpers.dp(ctx, 40));
        chip.setPadding(AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 8));

        float r = AndroidHelpers.dp(ctx, 11);
        int fill = selected ? ContrastGuard.withAlpha(colorPrimary, p.light ? 28 : 48) : p.pillFillTop;
        int effectiveSurface = ContrastGuard.compositeOver(fill, ContrastGuard.compositeOver(p.cardFillTop, p.baseBg));
        int labelAccent = ContrastGuard.ensureContrast(colorPrimary, effectiveSurface, ContrastGuard.MIN_TEXT_CONTRAST);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(fill);
        bg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, selected ? 1.5f : 0.75f)), selected ? colorPrimary : p.divider);
        chip.setBackground(bg);
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        UiDesign.attachPressScale(chip);
        chip.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });

        View dot = new View(ctx);
        GradientDrawable dotBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{colorPrimary, colorSecondary});
        dotBg.setShape(GradientDrawable.OVAL);
        dot.setBackground(dotBg);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(ctx, 15), AndroidHelpers.dp(ctx, 15));

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(selected ? labelAccent : p.textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        tv.setSingleLine(true);

        if (rtl) {
            dotLp.leftMargin = AndroidHelpers.dp(ctx, 7);
            chip.addView(tv);
            chip.addView(dot, dotLp);
        } else {
            dotLp.rightMargin = AndroidHelpers.dp(ctx, 7);
            chip.addView(dot, dotLp);
            chip.addView(tv);
        }
        return chip;
    }

    static TextView buildModePill(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            String label,
            boolean active,
            float radius,
            Runnable onClick) {
        TextView btn = new TextView(ctx);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(AndroidHelpers.dp(ctx, 40));
        btn.setPadding(AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 8));
        styleSelectableChip(ctx, p, btn, active, radius);
        UiDesign.attachPressScale(btn);
        btn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });
        return btn;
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

        ImageView iconIv = new ImageView(ctx);
        iconIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(pack, accent));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(ctx, 22), AndroidHelpers.dp(ctx, 22));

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
            iconLp.leftMargin = AndroidHelpers.dp(ctx, 8);
            tile.addView(lbl, lblLp);
            tile.addView(iconIv, iconLp);
        } else {
            iconLp.rightMargin = AndroidHelpers.dp(ctx, 8);
            tile.addView(iconIv, iconLp);
            tile.addView(lbl, lblLp);
        }
        return tile;
    }

    static LinearLayout buildStudioLauncherRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            String subtitle,
            String badgeText,
            Runnable onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(AndroidHelpers.dp(ctx, 16), AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 14), AndroidHelpers.dp(ctx, 12));
        row.setMinimumHeight(AndroidHelpers.dp(ctx, 56));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> onClick.run());

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView tTv = new TextView(ctx);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tTv.setTypeface(mediumTf);
        tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(tTv);

        if (!TextUtils.isEmpty(subtitle)) {
            TextView sTv = new TextView(ctx);
            sTv.setText(subtitle);
            sTv.setTextColor(p.textSecondary);
            sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            sTv.setLineSpacing(AndroidHelpers.dp(ctx, 1.5f), 1f);
            sTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
            sLp.topMargin = AndroidHelpers.dp(ctx, 2);
            textCol.addView(sTv, sLp);
        }

        TextView pill = createCompactPill(ctx, p, mediumTf, badgeText);
        ImageView chev = new ImageView(ctx);
        chev.setImageDrawable(UiDesign.UiIcons.chevronRight(p.textMuted, rtl));
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(ctx, 15), AndroidHelpers.dp(ctx, 15));
        LinearLayout.LayoutParams pillLp = UiSheetComponents.wrapWrap();
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        if (rtl) {
            chevLp.rightMargin = AndroidHelpers.dp(ctx, 4);
            pillLp.rightMargin = AndroidHelpers.dp(ctx, 10);
            row.addView(chev, chevLp);
            row.addView(pill, pillLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = AndroidHelpers.dp(ctx, 10);
            chevLp.leftMargin = AndroidHelpers.dp(ctx, 4);
            row.addView(textCol, textLp);
            row.addView(pill, pillLp);
            row.addView(chev, chevLp);
        }
        return row;
    }

    static TextView createCompactPill(Context ctx, UiDesign.Palette p, Typeface mediumTf, String text) {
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
     * Crisp live-drawn miniature preview of each {@link SurfaceMaterial} with cached tokens,
     * pre-allocated {@link RectF}s, and size-cached backdrop shader (zero per-frame allocations).
     */
    static final class MaterialThumbView extends View {
        private final SurfaceMaterial material;
        private final ColorTokens tokens;
        private final float d;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bgRect = new RectF();
        private final RectF barRect = new RectF();
        private final RectF cardRect = new RectF();
        private final RectF textRect = new RectF();
        private final RectF switchRect = new RectF();
        private final int glowStart;
        private final int glowEnd;
        private final int textBarColor;
        private int lastShaderW = -1;
        private int lastShaderH = -1;
        private LinearGradient bgGradient;

        MaterialThumbView(Context ctx, SurfaceMaterial material, boolean light, DesignConfig.State cfg) {
            super(ctx);
            this.material = material;
            this.tokens = PaletteEngine.resolve(ctx, light, cfg != null ? cfg : DesignConfig.getState(), material);
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.stroke.setStyle(Paint.Style.STROKE);
            this.stroke.setStrokeWidth(Math.max(1f, d * 0.85f));
            this.glowStart = ContrastGuard.compositeOver(tokens.glowPrimary, tokens.baseBg);
            this.glowEnd = ContrastGuard.compositeOver(tokens.glowSecondary, tokens.baseBg);
            this.textBarColor = ContrastGuard.withAlpha(tokens.textPrimary, 150);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            ColorTokens t = tokens;
            float r = 9f * d;

            bgRect.set(0f, 0f, w, h);
            if (material == SurfaceMaterial.NEON_AURORA || material == SurfaceMaterial.LIQUID_GLASS) {
                if (w != lastShaderW || h != lastShaderH || bgGradient == null) {
                    lastShaderW = w;
                    lastShaderH = h;
                    bgGradient = new LinearGradient(0f, 0f, w, h, glowStart, glowEnd, Shader.TileMode.CLAMP);
                }
                paint.setShader(bgGradient);
            } else {
                paint.setShader(null);
                paint.setColor(t.baseBg);
            }
            canvas.drawRoundRect(bgRect, r, r, paint);
            paint.setShader(null);

            float pad = 6f * d;
            paint.setColor(t.accentBlue);
            barRect.set(pad, pad, w * 0.40f, pad + 4.5f * d);
            canvas.drawRoundRect(barRect, 2.2f * d, 2.2f * d, paint);

            float cardTop = pad + 9f * d;
            float cardR = Math.min(9f * d, t.spec.cardRadiusDp * 0.36f * d);
            cardRect.set(pad, cardTop, w - pad, h - pad);
            paint.setColor(t.cardFillTop);
            canvas.drawRoundRect(cardRect, cardR, cardR, paint);
            stroke.setColor(t.cardBorderTop);
            canvas.drawRoundRect(cardRect, cardR, cardR, stroke);

            float cy = cardRect.centerY();
            paint.setColor(textBarColor);
            textRect.set(pad + 6f * d, cy - 2.2f * d, w * 0.56f, cy + 2.2f * d);
            canvas.drawRoundRect(textRect, 2.2f * d, 2.2f * d, paint);

            paint.setColor(t.switchTrackOnStart);
            switchRect.set(w - pad - 18f * d, cy - 4f * d, w - pad - 5f * d, cy + 4f * d);
            canvas.drawRoundRect(switchRect, 4f * d, 4f * d, paint);

            paint.setColor(t.switchThumb);
            canvas.drawCircle(w - pad - 9f * d, cy, 2.6f * d, paint);
        }
    }

    /** Multi-row flow layout wrapping chips naturally across LTR and RTL with consistent spacing. */
    static final class WrapFlowLayout extends ViewGroup {
        private final int hGapPx;
        private final int vGapPx;
        private final boolean rtl;

        WrapFlowLayout(Context ctx, int hGapPx, int vGapPx, boolean rtl) {
            super(ctx);
            this.hGapPx = hGapPx;
            this.vGapPx = vGapPx;
            this.rtl = rtl;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxW = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                    ? Integer.MAX_VALUE
                    : MeasureSpec.getSize(widthMeasureSpec);
            int availW = Math.max(0, maxW - getPaddingLeft() - getPaddingRight());
            int childWSpec = MeasureSpec.makeMeasureSpec(availW, MeasureSpec.AT_MOST);
            int childHSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);

            int curX = 0;
            int totalH = getPaddingTop() + getPaddingBottom();
            int rowH = 0;
            int maxRowW = 0;

            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) continue;
                c.measure(childWSpec, childHSpec);
                int cw = c.getMeasuredWidth();
                int ch = c.getMeasuredHeight();
                if (curX > 0 && curX + hGapPx + cw > availW) {
                    maxRowW = Math.max(maxRowW, curX);
                    totalH += rowH + vGapPx;
                    curX = cw;
                    rowH = ch;
                } else {
                    curX = curX == 0 ? cw : curX + hGapPx + cw;
                    rowH = Math.max(rowH, ch);
                }
            }
            if (rowH > 0) {
                maxRowW = Math.max(maxRowW, curX);
                totalH += rowH;
            }

            int measuredW = resolveSize(maxRowW + getPaddingLeft() + getPaddingRight(), widthMeasureSpec);
            int measuredH = resolveSize(totalH, heightMeasureSpec);
            setMeasuredDimension(measuredW, measuredH);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int padL = getPaddingLeft();
            int padR = getPaddingRight();
            int innerW = Math.max(0, (r - l) - padL - padR);
            int y = getPaddingTop();

            List<View> rowViews = new ArrayList<>();
            int rowW = 0;
            int rowH = 0;

            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) continue;
                int cw = c.getMeasuredWidth();
                int ch = c.getMeasuredHeight();
                if (!rowViews.isEmpty() && rowW + hGapPx + cw > innerW) {
                    layoutRow(rowViews, padL, (r - l) - padR, y, rowH);
                    y += rowH + vGapPx;
                    rowViews.clear();
                    rowW = 0;
                    rowH = 0;
                }
                rowViews.add(c);
                rowW = rowViews.size() == 1 ? cw : rowW + hGapPx + cw;
                rowH = Math.max(rowH, ch);
            }
            if (!rowViews.isEmpty()) {
                layoutRow(rowViews, padL, (r - l) - padR, y, rowH);
            }
        }

        private void layoutRow(List<View> views, int leftEdge, int rightEdge, int top, int rowH) {
            if (rtl) {
                int x = rightEdge;
                for (View c : views) {
                    int cw = c.getMeasuredWidth();
                    int ch = c.getMeasuredHeight();
                    int cy = top + (rowH - ch) / 2;
                    c.layout(x - cw, cy, x, cy + ch);
                    x -= cw + hGapPx;
                }
            } else {
                int x = leftEdge;
                for (View c : views) {
                    int cw = c.getMeasuredWidth();
                    int ch = c.getMeasuredHeight();
                    int cy = top + (rowH - ch) / 2;
                    c.layout(x, cy, x + cw, cy + ch);
                    x += cw + hGapPx;
                }
            }
        }
    }
}
