package com.magiii.televipnext.design.atmosphere;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Vector emblems and top-edge header garlands for cultural, sacred-geometry, and fashion/aesthetic
 * Atmosphere packs (including authentic Vietnamese Tết Bánh Chưng + lá dong/lá tẻ + lì xì + hoa mai/đào,
 * Islamic Rub el Hizb geometric illumination, Diwali diyas, Ancient Egypt lapis frieze, Nordic Aurora,
 * Gothic cathedral roses, Vaporwave retro horizon, Royal Baroque filigree, and Botanical vine).
 */
final class AtmosphereCulturalArtwork {

    private AtmosphereCulturalArtwork() {}

    static boolean drawEmblem(
            Canvas canvas,
            AtmospherePack.EmblemHatStyle style,
            Paint fill,
            Paint stroke,
            Path p1,
            Path p2,
            RectF rect) {
        switch (style) {
            case BANH_CHUNG:
                drawBanhChungEmblem(canvas, fill, stroke, p1, rect);
                return true;
            case ISLAMIC_STAR:
                drawIslamicStarEmblem(canvas, fill, stroke, rect);
                return true;
            case DIWALI_DIYA:
                drawDiwaliDiyaEmblem(canvas, fill, stroke, p1, rect);
                return true;
            case EGYPT_PYRAMID:
                drawEgyptPyramidEmblem(canvas, fill, stroke, p1);
                return true;
            case AURORA_CROWN:
                drawAuroraCrownEmblem(canvas, fill, stroke, p1);
                return true;
            case GOTHIC_ROSE:
                drawGothicRoseEmblem(canvas, fill, stroke, p1);
                return true;
            case RETRO_SUN:
                drawRetroSunEmblem(canvas, fill, stroke, rect);
                return true;
            case ROYAL_CROWN:
                drawRoyalCrownEmblem(canvas, fill, stroke, p1);
                return true;
            case BOTANICAL_WREATH:
                drawBotanicalWreathEmblem(canvas, fill, stroke, p1, p2);
                return true;
            default:
                return false;
        }
    }

    /** Authentic Vietnamese square Bánh Chưng wrapped in green lá dong/lá tẻ with bamboo lạt cross-ties. */
    private static void drawBanhChungEmblem(Canvas canvas, Paint fill, Paint stroke, Path p1, RectF rect) {
        canvas.rotate(-7f);
        // Background corner lá dong/lá tẻ peeking behind the square cake
        fill.setColor(0xFF14532D);
        rect.set(-5.8f, -6.2f, 4.2f, 0.8f);
        canvas.drawRoundRect(rect, 1.3f, 1.3f, fill);

        // Main glossy lá dong/lá tẻ square cake
        rect.set(-4.9f, -6.6f, 4.9f, 1.8f);
        fill.setColor(0xFF16A34A);
        canvas.drawRoundRect(rect, 1.25f, 1.25f, fill);

        // Subtle leaf-fold diagonal shadow on bottom-right half
        p1.reset();
        p1.moveTo(-4.7f, 1.6f);
        p1.lineTo(4.7f, -6.4f);
        p1.lineTo(4.7f, 1.6f);
        p1.close();
        fill.setColor(0x36064E3B);
        canvas.drawPath(p1, fill);

        // Crisp bamboo lạt ties forming classic 3x3 cross pattern
        stroke.setColor(0xFFFEF08A);
        stroke.setStrokeWidth(0.72f);
        canvas.drawLine(-1.7f, -6.6f, -1.7f, 1.8f, stroke);
        canvas.drawLine(1.7f, -6.6f, 1.7f, 1.8f, stroke);
        canvas.drawLine(-4.9f, -3.8f, 4.9f, -3.8f, stroke);
        canvas.drawLine(-4.9f, -1.0f, 4.9f, -1.0f, stroke);

        // Dark green leaf outline
        stroke.setColor(0xFF14532D);
        stroke.setStrokeWidth(0.55f);
        canvas.drawRoundRect(rect, 1.25f, 1.25f, stroke);

        // Tiny golden Hoa Mai tucked at upper-right corner
        AtmosphereArtwork.drawFivePetalFlower(canvas, fill, 4.4f, -5.8f, 2.0f, 0xFFFACC15, 0xFFD62828);
        // Tiny red lì xì knot ribbon at bottom-left
        fill.setColor(0xFFD62828);
        canvas.drawCircle(-4.2f, 0.9f, 1.15f, fill);
    }

    /** Respectful Islamic geometric Rub el Hizb 8-pointed star seal (Mushaf illumination palette). */
    private static void drawIslamicStarEmblem(Canvas canvas, Paint fill, Paint stroke, RectF rect) {
        // Two overlaid rotated squares = classic Rub el Hizb 8-pointed star
        fill.setColor(0xFF047857);
        rect.set(-3.9f, -6.9f, 3.9f, 0.9f);
        canvas.drawRect(rect, fill);
        stroke.setColor(0xFFFBBF24);
        stroke.setStrokeWidth(0.7f);
        canvas.drawRect(rect, stroke);

        canvas.save();
        canvas.rotate(45f, 0f, -3.0f);
        fill.setColor(0xFF065F46);
        canvas.drawRect(rect, fill);
        stroke.setColor(0xFFFDE047);
        stroke.setStrokeWidth(0.7f);
        canvas.drawRect(rect, stroke);
        canvas.restore();

        // Inner emerald rosette + antique gold illumination bead
        fill.setColor(0xFF064E3B);
        canvas.drawCircle(0f, -3.0f, 2.15f, fill);
        stroke.setColor(0xFFFDE047);
        stroke.setStrokeWidth(0.55f);
        canvas.drawCircle(0f, -3.0f, 2.15f, stroke);
        fill.setColor(0xFFFEF08A);
        canvas.drawCircle(0f, -3.0f, 0.9f, fill);
    }

    /** Glowing clay Diwali diya oil lamp with golden-saffron flame. */
    private static void drawDiwaliDiyaEmblem(Canvas canvas, Paint fill, Paint stroke, Path p1, RectF rect) {
        // Glowing teardrop flame
        p1.reset();
        p1.moveTo(0f, -7.2f);
        p1.cubicTo(2.4f, -4.4f, 1.9f, -1.7f, 0f, -1.4f);
        p1.cubicTo(-1.9f, -1.7f, -2.4f, -4.4f, 0f, -7.2f);
        p1.close();
        fill.setColor(0xFFF59E0B);
        canvas.drawPath(p1, fill);
        fill.setColor(0xFFFEF08A);
        canvas.drawCircle(0f, -3.2f, 1.0f, fill);

        // Terracotta bowl
        p1.reset();
        p1.moveTo(-5.6f, -1.4f);
        p1.lineTo(5.6f, -1.4f);
        p1.quadTo(4.2f, 1.9f, 0f, 1.9f);
        p1.quadTo(-4.2f, 1.9f, -5.6f, -1.4f);
        p1.close();
        fill.setColor(0xFFC2410C);
        canvas.drawPath(p1, fill);
        stroke.setColor(0xFFFACC15);
        stroke.setStrokeWidth(0.65f);
        canvas.drawLine(-5.1f, -1.2f, 5.1f, -1.2f, stroke);
        rect.set(-5.6f, -1.8f, 5.6f, -0.7f);
        fill.setColor(0xFF9333EA);
        canvas.drawOval(rect, fill);
    }

    /** Golden Egyptian pyramid crowned by a lapis-framed sun disc. */
    private static void drawEgyptPyramidEmblem(Canvas canvas, Paint fill, Paint stroke, Path p1) {
        // Solar disc halo behind apex
        fill.setColor(0xFFFBBF24);
        canvas.drawCircle(0f, -5.3f, 1.9f, fill);
        stroke.setColor(0xFF1D4ED8);
        stroke.setStrokeWidth(0.6f);
        canvas.drawCircle(0f, -5.3f, 1.9f, stroke);

        // Lit left pyramid face
        p1.reset();
        p1.moveTo(0f, -4.6f);
        p1.lineTo(-6.2f, 1.4f);
        p1.lineTo(0.8f, 1.4f);
        p1.close();
        fill.setColor(0xFFF59E0B);
        canvas.drawPath(p1, fill);

        // Shaded right pyramid face
        p1.reset();
        p1.moveTo(0f, -4.6f);
        p1.lineTo(0.8f, 1.4f);
        p1.lineTo(6.2f, 1.4f);
        p1.close();
        fill.setColor(0xFFB45309);
        canvas.drawPath(p1, fill);

        // Lapis stripe trim
        stroke.setColor(0xFF1D4ED8);
        stroke.setStrokeWidth(0.65f);
        canvas.drawLine(-6.2f, 1.4f, 6.2f, 1.4f, stroke);
    }

    /** Flowing Nordic aurora ribbon over crisp teal peaks & polar star. */
    private static void drawAuroraCrownEmblem(Canvas canvas, Paint fill, Paint stroke, Path p1) {
        // Sweeping aurora ribbon
        stroke.setStrokeWidth(2.1f);
        stroke.setColor(0xFF2DD4BF);
        p1.reset();
        p1.moveTo(-6.0f, -2.0f);
        p1.cubicTo(-2.5f, -6.5f, 1.8f, -1.0f, 6.0f, -5.2f);
        canvas.drawPath(p1, stroke);

        stroke.setStrokeWidth(1.2f);
        stroke.setColor(0xFF818CF8);
        p1.reset();
        p1.moveTo(-5.4f, -0.8f);
        p1.cubicTo(-1.8f, -5.0f, 2.2f, 0.2f, 5.8f, -3.6f);
        canvas.drawPath(p1, stroke);

        // Twin fjord mountain peaks
        p1.reset();
        p1.moveTo(-5.6f, 1.6f);
        p1.lineTo(-1.8f, -3.0f);
        p1.lineTo(1.2f, 1.6f);
        p1.close();
        fill.setColor(0xFF0F766E);
        canvas.drawPath(p1, fill);
        p1.reset();
        p1.moveTo(-0.4f, 1.6f);
        p1.lineTo(3.2f, -2.4f);
        p1.lineTo(6.0f, 1.6f);
        p1.close();
        fill.setColor(0xFF115E59);
        canvas.drawPath(p1, fill);

        fill.setColor(0xFFE0F2FE);
        AtmosphereArtwork.drawMiniStar(canvas, fill, -4.4f, -5.6f, 1.35f);
    }

    /** High-fashion Gothic pointed arch frame with deep crimson velvet rose & antique silver tracery. */
    private static void drawGothicRoseEmblem(Canvas canvas, Paint fill, Paint stroke, Path p1) {
        // Pointed Gothic lancet arch silhouette
        p1.reset();
        p1.moveTo(-5.4f, 1.4f);
        p1.lineTo(-5.4f, -1.6f);
        p1.quadTo(-4.8f, -5.6f, 0f, -7.2f);
        p1.quadTo(4.8f, -5.6f, 5.4f, -1.6f);
        p1.lineTo(5.4f, 1.4f);
        p1.close();
        fill.setColor(0xFF1F1722);
        canvas.drawPath(p1, fill);
        stroke.setColor(0xFFCBD5E1);
        stroke.setStrokeWidth(0.8f);
        canvas.drawPath(p1, stroke);

        // Inner trefoil filigree rib
        stroke.setColor(0x9994A3B8);
        stroke.setStrokeWidth(0.55f);
        canvas.drawLine(0f, -7.0f, 0f, -4.8f, stroke);

        // Velvet oxblood rose layered bloom
        AtmosphereArtwork.drawFivePetalFlower(canvas, fill, 0f, -2.0f, 3.0f, 0xFF9F1239, 0xFF4C0519);
        fill.setColor(0xFFFB7185);
        canvas.drawCircle(-0.6f, -2.5f, 0.75f, fill);
    }

    /** Striped retro synthwave/vaporwave sunset disc. */
    private static void drawRetroSunEmblem(Canvas canvas, Paint fill, Paint stroke, RectF rect) {
        fill.setColor(0xFFE879F9);
        canvas.drawCircle(0f, -2.8f, 4.6f, fill);
        // Bottom half gradient band illusion
        stroke.setColor(0xFF22D3EE);
        stroke.setStrokeWidth(0.95f);
        canvas.drawLine(-4.2f, -2.0f, 4.2f, -2.0f, stroke);
        stroke.setColor(0xFF1E1B4B);
        stroke.setStrokeWidth(0.85f);
        canvas.drawLine(-3.8f, -0.5f, 3.8f, -0.5f, stroke);
        canvas.drawLine(-2.6f, 0.9f, 2.6f, 0.9f, stroke);
        stroke.setColor(0xFF22D3EE);
        stroke.setStrokeWidth(0.85f);
        canvas.drawLine(-6.6f, 1.5f, 6.6f, 1.5f, stroke);
        rect.set(-4.6f, -7.4f, 4.6f, 1.8f);
        stroke.setColor(0xFFFDE047);
        stroke.setStrokeWidth(0.5f);
        canvas.drawOval(rect, stroke);
    }

    /** Gilded Baroque tiara crown with royal burgundy velvet cushion & pearls. */
    private static void drawRoyalCrownEmblem(Canvas canvas, Paint fill, Paint stroke, Path p1) {
        // Burgundy velvet cushion inside crown
        p1.reset();
        p1.moveTo(-4.8f, 0.8f);
        p1.lineTo(-5.8f, -4.4f);
        p1.lineTo(-2.4f, -1.6f);
        p1.lineTo(0f, -6.2f);
        p1.lineTo(2.4f, -1.6f);
        p1.lineTo(5.8f, -4.4f);
        p1.lineTo(4.8f, 0.8f);
        p1.close();
        fill.setColor(0xFFF59E0B);
        canvas.drawPath(p1, fill);
        stroke.setColor(0xFF78350F);
        stroke.setStrokeWidth(0.6f);
        canvas.drawPath(p1, stroke);

        // Burgundy base jewel band
        fill.setColor(0xFF991B1B);
        canvas.drawRect(-4.6f, -0.2f, 4.6f, 1.2f, fill);

        // Pearl finials
        fill.setColor(0xFFFEF3C7);
        canvas.drawCircle(-5.8f, -4.7f, 0.95f, fill);
        canvas.drawCircle(0f, -6.6f, 1.15f, fill);
        canvas.drawCircle(5.8f, -4.7f, 0.95f, fill);
    }

    /** Calm Botanical olive/eucalyptus twin sprigs & tiny cream wildflower. */
    private static void drawBotanicalWreathEmblem(Canvas canvas, Paint fill, Paint stroke, Path p1, Path p2) {
        stroke.setColor(0xFF3F6212);
        stroke.setStrokeWidth(0.8f);
        p1.reset();
        p1.moveTo(-5.8f, 0.8f);
        p1.quadTo(0f, -3.0f, 5.8f, 0.8f);
        canvas.drawPath(p1, stroke);

        float[] lx = {-4.2f, -1.8f, 1.8f, 4.2f};
        float[] deg = {-38f, -18f, 18f, 38f};
        int[] cols = {0xFF4D7C0F, 0xFF65A30D, 0xFF4D7C0F, 0xFF65A30D};
        for (int i = 0; i < lx.length; i++) {
            canvas.save();
            canvas.translate(lx[i], -0.8f - (i == 1 || i == 2 ? 0.6f : 0f));
            canvas.rotate(deg[i]);
            p2.reset();
            p2.moveTo(0f, 0f);
            p2.quadTo(2.0f, -2.5f, 0f, -4.4f);
            p2.quadTo(-2.0f, -2.5f, 0f, 0f);
            p2.close();
            fill.setColor(cols[i]);
            canvas.drawPath(p2, fill);
            canvas.restore();
        }
        AtmosphereArtwork.drawFivePetalFlower(canvas, fill, 0f, -3.0f, 1.9f, 0xFFFFFBEB, 0xFFD97706);
    }

    // -------------------------------------------------------------------------
    // Header Garlands
    // -------------------------------------------------------------------------

    static boolean drawHeader(
            AtmospherePack.HeaderMotif motif,
            Canvas canvas,
            int w,
            int h,
            float d,
            float tSec,
            boolean light,
            Paint fill,
            Paint stroke,
            Paint glow,
            Path wirePath,
            Path shapePath,
            RectF rect) {
        switch (motif) {
            case TET_BANH_CHUNG_MAI:
                drawTetBanhChungHeader(canvas, w, h, d, tSec, light, fill, stroke, glow, wirePath, shapePath, rect);
                return true;
            case ISLAMIC_ARABESQUE:
                drawIslamicArabesqueHeader(canvas, w, h, d, tSec, light, fill, stroke, glow, wirePath, shapePath, rect);
                return true;
            case DIWALI_DIYAS:
                drawDiwaliDiyasHeader(canvas, w, h, d, tSec, light, fill, stroke, glow, wirePath, shapePath);
                return true;
            case EGYPT_LOTUS_FRIEZE:
                drawEgyptLotusHeader(canvas, w, h, d, tSec, light, fill, stroke, glow, shapePath, rect);
                return true;
            case NORDIC_AURORA:
                drawNordicAuroraHeader(canvas, w, h, d, tSec, light, fill, stroke, glow, wirePath);
                return true;
            case GOTHIC_ARCH_ROSES:
                drawGothicArchHeader(canvas, w, h, d, tSec, light, fill, stroke, glow, wirePath, shapePath);
                return true;
            case VAPORWAVE_HORIZON:
                drawVaporwaveHeader(canvas, w, h, d, tSec, light, fill, stroke, glow, shapePath);
                return true;
            case BAROQUE_FILIGREE:
                drawBaroqueFiligreeHeader(canvas, w, h, d, tSec, light, fill, stroke, glow, wirePath, shapePath);
                return true;
            case BOTANICAL_VINE:
                drawBotanicalVineHeader(canvas, w, h, d, tSec, light, fill, stroke, wirePath, shapePath);
                return true;
            default:
                return false;
        }
    }

    /** Authentic Vietnamese Tết: lá dong/lá tẻ corner bundles, square Bánh Chưng buộc lạt, bao lì xì & hoa mai/hoa đào. */
    private static void drawTetBanhChungHeader(
            Canvas canvas, int w, int h, float d, float tSec, boolean light,
            Paint fill, Paint stroke, Paint glow, Path wirePath, Path shapePath, RectF rect) {
        float topY = 1.8f * d;
        float dipMax = Math.min(h * 0.23f, 5.8f * d);
        stroke.setColor(light ? 0xCCD97706 : 0xDDFBBF24);
        stroke.setStrokeWidth(1.35f * d);
        wirePath.reset();
        wirePath.moveTo(0f, topY);
        wirePath.quadTo(w * 0.25f, topY + dipMax * 2f, w * 0.5f, topY + 1.2f * d);
        wirePath.quadTo(w * 0.75f, topY + dipMax * 2f, w, topY);
        canvas.drawPath(wirePath, stroke);

        // Broad green lá dong / lá tẻ clusters framing both upper corners
        drawLaDongCorner(canvas, 4f * d, topY + 1.0f * d, d, false, light, fill, stroke, shapePath);
        drawLaDongCorner(canvas, w - 4f * d, topY + 1.0f * d, d, true, light, fill, stroke, shapePath);

        int count = 7;
        for (int i = 0; i < count; i++) {
            float u = (i + 0.5f) / (float) count;
            float x = u * w;
            float seg = (u * 2f) % 1f;
            float wy = topY + 4f * dipMax * seg * (1f - seg);
            float sway = (float) Math.sin(tSec * 1.8f + i * 1.05f) * 1.15f * d;
            float pulse = 0.74f + 0.26f * (float) Math.sin(tSec * 2.1f + i * 0.9f);

            stroke.setColor(0xFFD62828);
            stroke.setStrokeWidth(0.95f * d);
            canvas.drawLine(x, wy, x + sway * 0.5f, wy + 2.8f * d, stroke);

            if (i == 1 || i == 5) {
                // Square green Bánh Chưng with cream bamboo lạt cross-ties
                float cx = x + sway;
                float cy = wy + 8.0f * d;
                float sz = 5.1f * d;
                glow.setColor(ContrastGuard.withAlpha(0xFF22C55E, Math.round((light ? 28 : 44) * pulse)));
                canvas.drawCircle(cx, cy, 8.0f * d, glow);
                rect.set(cx - sz, cy - sz, cx + sz, cy + sz);
                fill.setColor(0xFF15803D);
                canvas.drawRoundRect(rect, 1.4f * d, 1.4f * d, fill);
                stroke.setColor(0xFFFEF08A);
                stroke.setStrokeWidth(0.85f * d);
                canvas.drawLine(cx - sz * 0.36f, cy - sz, cx - sz * 0.36f, cy + sz, stroke);
                canvas.drawLine(cx + sz * 0.36f, cy - sz, cx + sz * 0.36f, cy + sz, stroke);
                canvas.drawLine(cx - sz, cy - sz * 0.36f, cx + sz, cy - sz * 0.36f, stroke);
                canvas.drawLine(cx - sz, cy + sz * 0.36f, cx + sz, cy + sz * 0.36f, stroke);
                stroke.setColor(0xFF14532D);
                stroke.setStrokeWidth(0.7f * d);
                canvas.drawRoundRect(rect, 1.4f * d, 1.4f * d, stroke);
            } else if (i == 3) {
                // Crimson phong bao lì xì with gold diamond seal
                float cx = x + sway;
                float cy = wy + 8.8f * d;
                glow.setColor(ContrastGuard.withAlpha(0xFFEF4444, Math.round((light ? 34 : 56) * pulse)));
                canvas.drawCircle(cx, cy, 8.5f * d, glow);
                rect.set(cx - 4.4f * d, cy - 5.6f * d, cx + 4.4f * d, cy + 5.6f * d);
                fill.setColor(0xFFD62828);
                canvas.drawRoundRect(rect, 1.1f * d, 1.1f * d, fill);
                stroke.setColor(0xFFFACC15);
                stroke.setStrokeWidth(0.85f * d);
                canvas.drawRoundRect(rect, 1.1f * d, 1.1f * d, stroke);
                fill.setColor(0xFFFDE047);
                canvas.drawCircle(cx, cy - 0.6f * d, 1.55f * d, fill);
                stroke.setColor(0xFFFDE047);
                stroke.setStrokeWidth(1.0f * d);
                canvas.drawLine(cx, cy + 5.6f * d, cx + sway * 0.4f, cy + 9.2f * d, stroke);
            } else {
                // Alternating Southern golden Hoa Mai & Northern pink Hoa Đào blossoms
                boolean mai = (i % 2 == 0);
                float fy = wy + 6.4f * d;
                int petal = mai ? 0xFFFACC15 : 0xFFF472B6;
                int center = mai ? 0xFFD62828 : 0xFFBE185D;
                glow.setColor(ContrastGuard.withAlpha(petal, Math.round((light ? 38 : 56) * pulse)));
                canvas.drawCircle(x + sway * 0.6f, fy, 6.8f * d, glow);
                AtmosphereArtwork.drawFivePetalFlower(
                        canvas, fill, x + sway * 0.6f, fy, 4.3f * d, petal, center);
            }
        }
    }

    private static void drawLaDongCorner(
            Canvas canvas, float anchorX, float anchorY, float d, boolean mirror,
            boolean light, Paint fill, Paint stroke, Path shapePath) {
        float dir = mirror ? -1f : 1f;
        float[] lens = {23f * d, 18f * d};
        float[] degs = {mirror ? 162f : 18f, mirror ? 142f : 38f};
        int[] cols = {light ? 0xE015803D : 0xE016A34A, light ? 0xE616A34A : 0xE622C55E};
        for (int i = 0; i < 2; i++) {
            canvas.save();
            canvas.translate(anchorX + dir * i * 6f * d, anchorY + i * 2f * d);
            canvas.rotate(degs[i]);
            float len = lens[i];
            shapePath.reset();
            shapePath.moveTo(0f, 0f);
            shapePath.quadTo(len * 0.48f, -len * 0.34f, len, 0f);
            shapePath.quadTo(len * 0.48f, len * 0.34f, 0f, 0f);
            shapePath.close();
            fill.setColor(cols[i]);
            canvas.drawPath(shapePath, fill);
            stroke.setColor(0x8814532D);
            stroke.setStrokeWidth(0.75f * d);
            canvas.drawLine(1f * d, 0f, len * 0.88f, 0f, stroke);
            canvas.restore();
        }
    }

    /** Islamic geometric ogee arch tracery, hanging Fanous lanterns & Rub el Hizb 8-pointed stars. */
    private static void drawIslamicArabesqueHeader(
            Canvas canvas, int w, int h, float d, float tSec, boolean light,
            Paint fill, Paint stroke, Paint glow, Path wirePath, Path shapePath, RectF rect) {
        int arches = 5;
        float aw = w / (float) arches;
        float topY = 2.0f * d;
        float archH = Math.min(h * 0.36f, 10.5f * d);
        stroke.setColor(light ? 0xB8B45309 : 0xCCFBBF24);
        stroke.setStrokeWidth(1.25f * d);
        wirePath.reset();
        for (int i = 0; i < arches; i++) {
            float sx = i * aw;
            float mx = sx + aw * 0.5f;
            if (i == 0) wirePath.moveTo(sx, topY);
            wirePath.quadTo(sx + aw * 0.25f, topY + archH * 0.12f, mx, topY + archH);
            wirePath.quadTo(sx + aw * 0.75f, topY + archH * 0.12f, sx + aw, topY);
        }
        canvas.drawPath(wirePath, stroke);

        int gold = light ? 0xFFB45309 : 0xFFFDE047;
        int emerald = light ? 0xFF047857 : 0xFF10B981;
        for (int i = 0; i < arches; i++) {
            float mx = (i + 0.5f) * aw;
            float sway = (float) Math.sin(tSec * 1.5f + i * 1.1f) * 0.9f * d;
            float pulse = 0.72f + 0.28f * (float) Math.sin(tSec * 2.0f + i * 1.2f);
            float cy = topY + archH + 5.2f * d;

            stroke.setColor(gold);
            stroke.setStrokeWidth(0.85f * d);
            canvas.drawLine(mx, topY + archH - 0.5f * d, mx + sway, cy - 4.0f * d, stroke);

            if (i % 2 == 0) {
                // Rub el Hizb 8-pointed geometric star charm
                float sr = 3.5f * d;
                glow.setColor(ContrastGuard.withAlpha(0xFFFBBF24, Math.round((light ? 34 : 52) * pulse)));
                canvas.drawCircle(mx + sway, cy, 7.2f * d, glow);
                rect.set(mx + sway - sr, cy - sr, mx + sway + sr, cy + sr);
                fill.setColor(emerald);
                canvas.drawRect(rect, fill);
                stroke.setColor(gold);
                stroke.setStrokeWidth(0.75f * d);
                canvas.drawRect(rect, stroke);
                canvas.save();
                canvas.rotate(45f, mx + sway, cy);
                canvas.drawRect(rect, fill);
                canvas.drawRect(rect, stroke);
                canvas.restore();
                fill.setColor(0xFFFEF08A);
                canvas.drawCircle(mx + sway, cy, 1.0f * d, fill);
            } else {
                // Miniature pierced Fanous lantern
                glow.setColor(ContrastGuard.withAlpha(0xFF10B981, Math.round((light ? 32 : 52) * pulse)));
                canvas.drawCircle(mx + sway, cy + 0.5f * d, 7.8f * d, glow);
                shapePath.reset();
                shapePath.moveTo(mx + sway, cy - 4.4f * d);
                shapePath.lineTo(mx + sway + 3.4f * d, cy - 1.4f * d);
                shapePath.lineTo(mx + sway + 2.4f * d, cy + 3.6f * d);
                shapePath.lineTo(mx + sway - 2.4f * d, cy + 3.6f * d);
                shapePath.lineTo(mx + sway - 3.4f * d, cy - 1.4f * d);
                shapePath.close();
                fill.setColor(emerald);
                canvas.drawPath(shapePath, fill);
                stroke.setColor(gold);
                stroke.setStrokeWidth(0.8f * d);
                canvas.drawPath(shapePath, stroke);
                fill.setColor(0xFFFEF08A);
                canvas.drawCircle(mx + sway, cy + 0.4f * d, 1.25f * d, fill);
            }
        }
    }

    /** Diwali marigold toran garland with glowing clay diya oil lamps. */
    private static void drawDiwaliDiyasHeader(
            Canvas canvas, int w, int h, float d, float tSec, boolean light,
            Paint fill, Paint stroke, Paint glow, Path wirePath, Path shapePath) {
        float topY = 2.0f * d;
        float dip = Math.min(h * 0.24f, 6.2f * d);
        stroke.setColor(light ? 0xCCD97706 : 0xCCFBBF24);
        stroke.setStrokeWidth(1.25f * d);
        wirePath.reset();
        wirePath.moveTo(0f, topY);
        wirePath.quadTo(w * 0.25f, topY + dip * 2f, w * 0.5f, topY + 1.5f * d);
        wirePath.quadTo(w * 0.75f, topY + dip * 2f, w, topY);
        canvas.drawPath(wirePath, stroke);

        int count = 9;
        for (int i = 0; i < count; i++) {
            float u = (i + 0.5f) / (float) count;
            float x = u * w;
            float seg = (u * 2f) % 1f;
            float wy = topY + 4f * dip * seg * (1f - seg);
            if (i % 2 == 0) {
                // Marigold blossom bead
                fill.setColor((i % 4 == 0) ? 0xFFEA580C : 0xFFFACC15);
                canvas.drawCircle(x, wy + 2.4f * d, 3.0f * d, fill);
                fill.setColor(0xFFDB2777);
                canvas.drawCircle(x, wy + 2.4f * d, 1.0f * d, fill);
            } else {
                // Glowing Diwali diya oil lamp
                float ly = wy + 8.0f * d;
                float flick = 0.72f + 0.28f * (float) Math.sin(tSec * 5.2f + i * 1.7f);
                glow.setColor(ContrastGuard.withAlpha(0xFFF59E0B, Math.round((light ? 44 : 68) * flick)));
                canvas.drawCircle(x, ly - 1.5f * d, 7.6f * d, glow);
                shapePath.reset();
                shapePath.moveTo(x - 4.4f * d, ly);
                shapePath.lineTo(x + 4.4f * d, ly);
                shapePath.quadTo(x + 3.2f * d, ly + 3.2f * d, x, ly + 3.2f * d);
                shapePath.quadTo(x - 3.2f * d, ly + 3.2f * d, x - 4.4f * d, ly);
                shapePath.close();
                fill.setColor(0xFFC2410C);
                canvas.drawPath(shapePath, fill);
                fill.setColor(0xFFF59E0B);
                canvas.drawCircle(x, ly - 2.0f * d, 2.0f * d * flick, fill);
                fill.setColor(0xFFFEF08A);
                canvas.drawCircle(x, ly - 1.8f * d, 1.0f * d, fill);
            }
        }
    }

    /** Ancient Egypt lapis & gold lotus collar frieze with hanging mini pyramids. */
    private static void drawEgyptLotusHeader(
            Canvas canvas, int w, int h, float d, float tSec, boolean light,
            Paint fill, Paint stroke, Paint glow, Path shapePath, RectF rect) {
        float y = 2.6f * d;
        stroke.setColor(light ? 0xFFB45309 : 0xFFFBBF24);
        stroke.setStrokeWidth(1.4f * d);
        canvas.drawLine(0f, y, w, y, stroke);
        stroke.setColor(light ? 0xFF1D4ED8 : 0xFF60A5FA);
        stroke.setStrokeWidth(1.0f * d);
        canvas.drawLine(0f, y + 2.4f * d, w, y + 2.4f * d, stroke);

        int count = 7;
        for (int i = 0; i < count; i++) {
            float x = ((i + 0.5f) / (float) count) * w;
            float pulse = 0.78f + 0.22f * (float) Math.sin(tSec * 1.9f + i);
            float cy = y + 9.2f * d;
            if (i % 2 == 0) {
                // Golden mini pyramid charm
                glow.setColor(ContrastGuard.withAlpha(0xFFFBBF24, Math.round(36 * pulse)));
                canvas.drawCircle(x, cy, 6.8f * d, glow);
                shapePath.reset();
                shapePath.moveTo(x, cy - 4.4f * d);
                shapePath.lineTo(x + 4.4f * d, cy + 3.2f * d);
                shapePath.lineTo(x - 4.4f * d, cy + 3.2f * d);
                shapePath.close();
                fill.setColor(light ? 0xFFD97706 : 0xFFFBBF24);
                canvas.drawPath(shapePath, fill);
                stroke.setColor(light ? 0xFF1E3A8A : 0xFF60A5FA);
                stroke.setStrokeWidth(0.75f * d);
                canvas.drawPath(shapePath, stroke);
            } else {
                // Stylized blue lotus bead
                rect.set(x - 2.6f * d, y + 4.2f * d, x + 2.6f * d, y + 11.4f * d);
                fill.setColor(light ? 0xFF1D4ED8 : 0xFF38BDF8);
                canvas.drawOval(rect, fill);
                fill.setColor(0xFFFBBF24);
                canvas.drawCircle(x, y + 11.2f * d, 1.4f * d, fill);
            }
        }
    }

    /** Animated multi-wave Nordic Aurora Borealis ribbon curtain + polar stars. */
    private static void drawNordicAuroraHeader(
            Canvas canvas, int w, int h, float d, float tSec, boolean light,
            Paint fill, Paint stroke, Paint glow, Path wirePath) {
        int[] cols = light
                ? new int[]{0x550F766E, 0x480284C7, 0x3D4F46E5}
                : new int[]{0x662DD4BF, 0x5838BDF8, 0x48818CF8};
        for (int band = 0; band < 3; band++) {
            float baseY = (7f + band * 4.5f) * d;
            wirePath.reset();
            wirePath.moveTo(0f, baseY + (float) Math.sin(tSec * 0.9f + band) * 3f * d);
            for (int step = 1; step <= 6; step++) {
                float u = step / 6f;
                float x = u * w;
                float y = baseY + (float) Math.sin(u * Math.PI * 2.5f + tSec * (0.9f + band * 0.2f) + band * 1.3f) * 4.2f * d;
                wirePath.lineTo(x, y);
            }
            stroke.setColor(cols[band]);
            stroke.setStrokeWidth((5.2f - band * 0.9f) * d);
            canvas.drawPath(wirePath, stroke);
        }
        for (int i = 0; i < 6; i++) {
            float x = (0.10f + i * 0.16f) * w;
            float y = (5f + (i % 3) * 4.5f) * d;
            float tw = 0.55f + 0.45f * (float) Math.sin(tSec * 2.3f + i * 1.7f);
            fill.setColor(ContrastGuard.withAlpha(light ? 0xFF0F766E : 0xFFE0F2FE, Math.round(215 * tw)));
            AtmosphereArtwork.drawMiniStar(canvas, fill, x, y, 2.2f * d);
        }
        glow.setColor(ContrastGuard.withAlpha(0xFF2DD4BF, light ? 18 : 26));
        canvas.drawCircle(w * 0.5f, 4f * d, Math.min(w * 0.45f, 90f * d), glow);
    }

    /** Wrought-iron Gothic cathedral lancet arches, crimson velvet roses & antique silver drops. */
    private static void drawGothicArchHeader(
            Canvas canvas, int w, int h, float d, float tSec, boolean light,
            Paint fill, Paint stroke, Paint glow, Path wirePath, Path shapePath) {
        int arches = 5;
        float aw = w / (float) arches;
        float topY = 2.0f * d;
        float archH = Math.min(h * 0.42f, 12.0f * d);
        int iron = light ? 0xBB334155 : 0xCC94A3B8;
        stroke.setColor(iron);
        stroke.setStrokeWidth(1.3f * d);
        wirePath.reset();
        for (int i = 0; i < arches; i++) {
            float sx = i * aw;
            float mx = sx + aw * 0.5f;
            if (i == 0) wirePath.moveTo(sx, topY);
            wirePath.quadTo(sx + aw * 0.12f, topY + archH * 0.85f, mx, topY + archH);
            wirePath.quadTo(sx + aw * 0.88f, topY + archH * 0.85f, sx + aw, topY);
        }
        canvas.drawPath(wirePath, stroke);

        for (int i = 0; i < arches; i++) {
            float mx = (i + 0.5f) * aw;
            float sway = (float) Math.sin(tSec * 1.4f + i * 1.2f) * 0.8f * d;
            float pulse = 0.72f + 0.28f * (float) Math.sin(tSec * 1.8f + i * 1.0f);
            float cy = topY + archH + 3.2f * d;

            if (i % 2 == 0) {
                glow.setColor(ContrastGuard.withAlpha(0xFF9F1239, Math.round((light ? 30 : 52) * pulse)));
                canvas.drawCircle(mx, cy, 7.0f * d, glow);
                AtmosphereArtwork.drawFivePetalFlower(
                        canvas, fill, mx, cy, 4.3f * d, light ? 0xFF881337 : 0xFFE11D48, 0xFF4C0519);
                fill.setColor(0xFFFDA4AF);
                canvas.drawCircle(mx - 0.9f * d, cy - 0.9f * d, 0.85f * d, fill);
            } else {
                // Hanging antique silver diamond pendant drop
                stroke.setColor(iron);
                stroke.setStrokeWidth(0.85f * d);
                canvas.drawLine(mx, topY + archH - 0.5f * d, mx + sway, cy + 1.0f * d, stroke);
                shapePath.reset();
                shapePath.moveTo(mx + sway, cy - 1.0f * d);
                shapePath.lineTo(mx + sway + 2.4f * d, cy + 2.5f * d);
                shapePath.lineTo(mx + sway, cy + 6.0f * d);
                shapePath.lineTo(mx + sway - 2.4f * d, cy + 2.5f * d);
                shapePath.close();
                fill.setColor(light ? 0xFF475569 : 0xFFCBD5E1);
                canvas.drawPath(shapePath, fill);
            }
        }
    }

    /** Retro Vaporwave neon sunset disc, scanline horizon & floating wire diamonds. */
    private static void drawVaporwaveHeader(
            Canvas canvas, int w, int h, float d, float tSec, boolean light,
            Paint fill, Paint stroke, Paint glow, Path shapePath) {
        float cy = Math.min(h * 0.44f, 13.0f * d);
        float sunX = w * 0.5f;
        glow.setColor(ContrastGuard.withAlpha(0xFFE879F9, light ? 32 : 52));
        canvas.drawCircle(sunX, cy, 13f * d, glow);
        fill.setColor(light ? 0xFFC026D3 : 0xFFE879F9);
        canvas.drawCircle(sunX, cy, 7.6f * d, fill);
        stroke.setColor(light ? 0xFF0891B2 : 0xFF22D3EE);
        stroke.setStrokeWidth(1.1f * d);
        canvas.drawLine(0f, cy + 3.2f * d, w, cy + 3.2f * d, stroke);
        stroke.setColor(ContrastGuard.withAlpha(0xFFC026D3, 150));
        stroke.setStrokeWidth(0.85f * d);
        canvas.drawLine(0f, cy + 6.5f * d, w, cy + 6.5f * d, stroke);

        for (int i = 0; i < 6; i++) {
            float x = (i < 3 ? (0.09f + i * 0.11f) : (0.69f + (i - 3) * 0.11f)) * w;
            float dy = (float) Math.sin(tSec * 2.2f + i * 1.1f) * 1.8f * d;
            float r = 3.4f * d;
            shapePath.reset();
            shapePath.moveTo(x, cy + dy - r);
            shapePath.lineTo(x + r, cy + dy);
            shapePath.lineTo(x, cy + dy + r);
            shapePath.lineTo(x - r, cy + dy);
            shapePath.close();
            stroke.setColor((i % 2 == 0) ? (light ? 0xFF0891B2 : 0xFF22D3EE) : (light ? 0xFFC026D3 : 0xFFE879F9));
            stroke.setStrokeWidth(1.15f * d);
            canvas.drawPath(shapePath, stroke);
        }
    }

    /** Opulent Royal Baroque gilded scroll filigree & hanging chandelier pearls. */
    private static void drawBaroqueFiligreeHeader(
            Canvas canvas, int w, int h, float d, float tSec, boolean light,
            Paint fill, Paint stroke, Paint glow, Path wirePath, Path shapePath) {
        float topY = 2.0f * d;
        float dip = Math.min(h * 0.24f, 6.2f * d);
        int gold = light ? 0xFFB45309 : 0xFFFBBF24;
        int pearl = light ? 0xFF991B1B : 0xFFFEF3C7;
        stroke.setColor(ContrastGuard.withAlpha(gold, 215));
        stroke.setStrokeWidth(1.35f * d);
        wirePath.reset();
        wirePath.moveTo(0f, topY);
        wirePath.quadTo(w * 0.17f, topY + dip * 2f, w * 0.34f, topY + 1.0f * d);
        wirePath.quadTo(w * 0.50f, topY + dip * 2.3f, w * 0.66f, topY + 1.0f * d);
        wirePath.quadTo(w * 0.83f, topY + dip * 2f, w, topY);
        canvas.drawPath(wirePath, stroke);

        for (int i = 0; i < 7; i++) {
            float u = (i + 0.5f) / 7f;
            float x = u * w;
            float wy = topY + dip * (0.5f + 0.5f * (float) Math.sin(u * Math.PI * 3.0));
            float sway = (float) Math.sin(tSec * 1.4f + i * 0.9f) * 0.9f * d;
            float pulse = 0.72f + 0.28f * (float) Math.sin(tSec * 2.0f + i);
            float cy = wy + 6.8f * d;
            stroke.setColor(gold);
            stroke.setStrokeWidth(0.85f * d);
            canvas.drawLine(x, wy, x + sway, cy - 2.4f * d, stroke);
            glow.setColor(ContrastGuard.withAlpha(gold, Math.round(38 * pulse)));
            canvas.drawCircle(x + sway, cy, 5.8f * d, glow);
            shapePath.reset();
            shapePath.moveTo(x + sway, cy - 3.2f * d);
            shapePath.lineTo(x + sway + 2.4f * d, cy);
            shapePath.lineTo(x + sway, cy + 3.8f * d);
            shapePath.lineTo(x + sway - 2.4f * d, cy);
            shapePath.close();
            fill.setColor(i % 2 == 0 ? pearl : gold);
            canvas.drawPath(shapePath, fill);
        }
    }

    /** Calm Botanical eucalyptus vine with paired sage leaves & tiny cream chamomile flowers. */
    private static void drawBotanicalVineHeader(
            Canvas canvas, int w, int h, float d, float tSec, boolean light,
            Paint fill, Paint stroke, Path wirePath, Path shapePath) {
        float y = Math.min(h * 0.30f, 9.2f * d);
        stroke.setColor(light ? 0xAA3F6212 : 0xBBA3E635);
        stroke.setStrokeWidth(1.5f * d);
        wirePath.reset();
        wirePath.moveTo(0f, y);
        wirePath.cubicTo(w * 0.30f, y + 7.5f * d, w * 0.68f, y - 4.0f * d, w, y + 3.0f * d);
        canvas.drawPath(wirePath, stroke);

        for (int i = 0; i < 10; i++) {
            float u = (i + 0.45f) / 10f;
            float x = u * w;
            float by = y + (float) Math.sin(u * Math.PI * 2.0) * 3.8f * d;
            float sway = (float) Math.sin(tSec * 1.3f + i * 0.85f) * 0.9f * d;
            if (i % 3 == 1) {
                AtmosphereArtwork.drawFivePetalFlower(
                        canvas, fill, x + sway, by + 2.8f * d, 3.2f * d,
                        light ? 0xFFFFFBEB : 0xFFFEF3C7, 0xFFD97706);
            } else {
                canvas.save();
                canvas.translate(x + sway, by + 1.8f * d);
                canvas.rotate((i % 2 == 0 ? -36f : 36f) + sway * 2f);
                shapePath.reset();
                shapePath.moveTo(0f, 0f);
                shapePath.quadTo(3.2f * d, -2.8f * d, 0f, -6.2f * d);
                shapePath.quadTo(-3.2f * d, -2.8f * d, 0f, 0f);
                shapePath.close();
                fill.setColor(light ? 0xD84D7C0F : 0xD8A3E635);
                canvas.drawPath(shapePath, fill);
                canvas.restore();
            }
        }
    }
}
