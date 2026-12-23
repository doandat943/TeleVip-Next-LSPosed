package com.magiii.televipnext.design.atmosphere.core;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Shared zero-allocation Canvas vector primitives reused across modular Atmosphere packs.
 */
public final class AtmosphereVectorPrimitives {

    private static final float[] LOTUS_ANGLES = {-56f, 56f, -28f, 28f, 0f};
    private static final float[] LOTUS_SCALES = {0.82f, 0.82f, 0.94f, 0.94f, 1.0f};
    private static final float[] LA_DONG_LEN_DP = {25f, 19f};
    private static final float[] LA_DONG_DEGS = {20f, 42f};
    private static final float[] LA_DONG_DEGS_MIRROR = {160f, 138f};
    private static final int[] LA_DONG_COLS_LIGHT = {0xE615803D, 0xEB16A34A};
    private static final int[] LA_DONG_COLS_DARK = {0xE616A34A, 0xEB22C55E};

    private AtmosphereVectorPrimitives() {}

    public static void drawStar(
            Canvas canvas, Paint paint, Path p,
            float cx, float cy, float outerR, float innerR, int points) {
        p.reset();
        int total = points * 2;
        double step = 360.0 / total;
        for (int i = 0; i < total; i++) {
            double a = Math.toRadians(i * step - 90.0);
            float rad = (i % 2 == 0) ? outerR : innerR;
            float x = cx + (float) (Math.cos(a) * rad);
            float y = cy + (float) (Math.sin(a) * rad);
            if (i == 0) p.moveTo(x, y);
            else p.lineTo(x, y);
        }
        p.close();
        canvas.drawPath(p, paint);
    }

    public static void drawSparkle4(Canvas canvas, Paint fill, Path p, float cx, float cy, float r) {
        float waist = r * 0.18f;
        p.reset();
        p.moveTo(cx, cy - r);
        p.quadTo(cx + waist, cy - waist, cx + r, cy);
        p.quadTo(cx + waist, cy + waist, cx, cy + r);
        p.quadTo(cx - waist, cy + waist, cx - r, cy);
        p.quadTo(cx - waist, cy - waist, cx, cy - r);
        p.close();
        canvas.drawPath(p, fill);
    }

    public static void drawCrescent(Canvas canvas, Paint fill, Path p, float cx, float cy, float r) {
        p.reset();
        p.moveTo(cx + r * 0.25f, cy - r * 0.95f);
        p.cubicTo(
                cx - r * 1.15f, cy - r * 0.72f,
                cx - r * 1.12f, cy + r * 0.85f,
                cx + r * 0.36f, cy + r * 0.92f);
        p.cubicTo(
                cx - r * 0.34f, cy + r * 0.44f,
                cx - r * 0.36f, cy - r * 0.44f,
                cx + r * 0.25f, cy - r * 0.95f);
        p.close();
        canvas.drawPath(p, fill);
    }

    /** Tapered 5-petal blossom with optional sakura tip notch and crisp stamen dots. */
    public static void drawSculptedBlossom(
            Canvas canvas, Paint fill, Paint accent, Path p,
            float cx, float cy, float r,
            int petalCol, int innerCol, int centerCol,
            boolean notched) {
        p.reset();
        p.moveTo(0f, -r * 0.10f);
        if (notched) {
            p.cubicTo(r * 0.42f, -r * 0.26f, r * 0.46f, -r * 0.88f, r * 0.17f, -r * 1.06f);
            p.lineTo(0f, -r * 0.86f);
            p.lineTo(-r * 0.17f, -r * 1.06f);
            p.cubicTo(-r * 0.46f, -r * 0.88f, -r * 0.42f, -r * 0.26f, 0f, -r * 0.10f);
        } else {
            p.cubicTo(r * 0.44f, -r * 0.24f, r * 0.42f, -r * 0.96f, 0f, -r * 1.02f);
            p.cubicTo(-r * 0.42f, -r * 0.96f, -r * 0.44f, -r * 0.24f, 0f, -r * 0.10f);
        }
        p.close();

        canvas.save();
        canvas.translate(cx, cy);
        for (int i = 0; i < 5; i++) {
            canvas.save();
            canvas.rotate(i * 72f);
            fill.setColor(petalCol);
            canvas.drawPath(p, fill);
            canvas.scale(0.62f, 0.62f);
            accent.setColor(innerCol);
            canvas.drawPath(p, accent);
            canvas.restore();
        }
        fill.setColor(centerCol);
        canvas.drawCircle(0f, 0f, r * 0.20f, fill);
        accent.setColor(ContrastGuard.withAlpha(0xFFFEF08A, Math.min(255, ContrastGuard.alpha(petalCol))));
        for (int i = 0; i < 5; i++) {
            double a = Math.toRadians(i * 72.0 - 54.0);
            float sx = (float) (Math.cos(a) * r * 0.28f);
            float sy = (float) (Math.sin(a) * r * 0.28f);
            canvas.drawCircle(sx, sy, Math.max(0.45f, r * 0.065f), accent);
        }
        canvas.restore();
    }

    /** Multi-layered lotus flower with wide lower sepals and upturned central petals. */
    public static void drawLotusBlossom(
            Canvas canvas, Paint fill, Paint stroke, Path p,
            float cx, float cy, float r,
            int outerCol, int innerCol, int centerCol) {
        canvas.save();
        canvas.translate(cx, cy);
        for (int i = 0; i < LOTUS_ANGLES.length; i++) {
            canvas.save();
            canvas.rotate(LOTUS_ANGLES[i]);
            float s = r * LOTUS_SCALES[i];
            p.reset();
            p.moveTo(0f, s * 0.36f);
            p.cubicTo(s * 0.46f, s * 0.08f, s * 0.38f, -s * 0.56f, 0f, -s * 0.96f);
            p.cubicTo(-s * 0.38f, -s * 0.56f, -s * 0.46f, s * 0.08f, 0f, s * 0.36f);
            p.close();
            fill.setColor(i < 2 ? outerCol : innerCol);
            canvas.drawPath(p, fill);
            if (stroke != null) {
                stroke.setColor(ContrastGuard.withAlpha(0xFF9F1239, 90));
                stroke.setStrokeWidth(Math.max(0.4f, r * 0.055f));
                canvas.drawPath(p, stroke);
            }
            canvas.restore();
        }
        fill.setColor(centerCol);
        canvas.drawCircle(0f, r * 0.14f, r * 0.17f, fill);
        canvas.restore();
    }

    /** Layered crimson velvet Gothic rose with inner petal spiral highlight. */
    public static void drawLayeredRose(
            Canvas canvas, Paint fill, Paint stroke, Path p,
            float cx, float cy, float r,
            int outerCol, int midCol, int highlightCol) {
        canvas.save();
        canvas.translate(cx, cy);
        fill.setColor(outerCol);
        for (int i = 0; i < 5; i++) {
            double a = Math.toRadians(i * 72.0 - 90.0);
            canvas.drawCircle(
                    (float) (Math.cos(a) * r * 0.44f),
                    (float) (Math.sin(a) * r * 0.44f),
                    r * 0.46f, fill);
        }
        fill.setColor(midCol);
        for (int i = 0; i < 4; i++) {
            double a = Math.toRadians(i * 90.0 - 45.0);
            canvas.drawCircle(
                    (float) (Math.cos(a) * r * 0.24f),
                    (float) (Math.sin(a) * r * 0.24f),
                    r * 0.34f, fill);
        }
        fill.setColor(0xFF4C0519);
        canvas.drawCircle(0f, 0f, r * 0.24f, fill);
        stroke.setColor(highlightCol);
        stroke.setStrokeWidth(Math.max(0.45f, r * 0.09f));
        p.reset();
        p.moveTo(-r * 0.18f, -r * 0.06f);
        p.cubicTo(-r * 0.12f, -r * 0.26f, r * 0.24f, -r * 0.18f, r * 0.16f, r * 0.12f);
        canvas.drawPath(p, stroke);
        canvas.restore();
    }

    /** Authentic Vietnamese square Bánh Chưng wrapped in green lá dong/lá tẻ with cream bamboo lạt ties. */
    public static void drawBanhChung(
            Canvas canvas, Paint fill, Paint stroke, Path p, RectF rect,
            float cx, float cy, float halfSize, boolean detailed) {
        if (detailed) {
            // Angled outer lá dong / lá tẻ corner peeking beneath
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(10f);
            rect.set(-halfSize * 1.06f, -halfSize * 1.02f, halfSize * 1.06f, halfSize * 1.02f);
            fill.setColor(0xFF14532D);
            canvas.drawRoundRect(rect, halfSize * 0.28f, halfSize * 0.28f, fill);
            canvas.restore();
        }
        rect.set(cx - halfSize, cy - halfSize, cx + halfSize, cy + halfSize);
        fill.setColor(0xFF16A34A);
        canvas.drawRoundRect(rect, halfSize * 0.26f, halfSize * 0.26f, fill);

        // Diagonal leaf fold shading for plump three-dimensional look
        p.reset();
        p.moveTo(cx - halfSize * 0.94f, cy + halfSize * 0.94f);
        p.lineTo(cx + halfSize * 0.94f, cy - halfSize * 0.94f);
        p.lineTo(cx + halfSize * 0.94f, cy + halfSize * 0.94f);
        p.close();
        fill.setColor(0x38064E3B);
        canvas.drawPath(p, fill);

        // Classic 3x3 bamboo lạt cross-ties
        stroke.setColor(0xFFFEF08A);
        stroke.setStrokeWidth(Math.max(0.55f, halfSize * 0.16f));
        float off = halfSize * 0.36f;
        canvas.drawLine(cx - off, cy - halfSize, cx - off, cy + halfSize, stroke);
        canvas.drawLine(cx + off, cy - halfSize, cx + off, cy + halfSize, stroke);
        canvas.drawLine(cx - halfSize, cy - off, cx + halfSize, cy - off, stroke);
        canvas.drawLine(cx - halfSize, cy + off, cx + halfSize, cy + off, stroke);

        stroke.setColor(0xFF14532D);
        stroke.setStrokeWidth(Math.max(0.45f, halfSize * 0.12f));
        canvas.drawRoundRect(rect, halfSize * 0.26f, halfSize * 0.26f, stroke);
    }

    /** Crimson Vietnamese phong bao lì xì with curved gold flap and central seal diamond. */
    public static void drawLiXiEnvelope(
            Canvas canvas, Paint fill, Paint stroke, Path p, RectF rect,
            float cx, float cy, float halfW, float halfH) {
        rect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
        fill.setColor(0xFFD62828);
        canvas.drawRoundRect(rect, halfW * 0.24f, halfW * 0.24f, fill);
        stroke.setColor(0xFFFACC15);
        stroke.setStrokeWidth(Math.max(0.45f, halfW * 0.18f));
        canvas.drawRoundRect(rect, halfW * 0.24f, halfW * 0.24f, stroke);
        // Curved flap line
        p.reset();
        p.moveTo(cx - halfW * 0.92f, cy - halfH * 0.52f);
        p.quadTo(cx, cy - halfH * 0.04f, cx + halfW * 0.92f, cy - halfH * 0.52f);
        canvas.drawPath(p, stroke);
        // Gold diamond seal
        float sr = halfW * 0.38f;
        float sy = cy - halfH * 0.18f;
        p.reset();
        p.moveTo(cx, sy - sr);
        p.lineTo(cx + sr, sy);
        p.lineTo(cx, sy + sr);
        p.lineTo(cx - sr, sy);
        p.close();
        fill.setColor(0xFFFDE047);
        canvas.drawPath(p, fill);
    }

    /** Broad glossy green lá dong / lá tẻ leaf cluster framing Tết headers. */
    public static void drawLaDongCluster(
            Canvas canvas, Paint fill, Paint stroke, Path p,
            float anchorX, float anchorY, float d, boolean mirror, boolean light) {
        float dir = mirror ? -1f : 1f;
        float[] degs = mirror ? LA_DONG_DEGS_MIRROR : LA_DONG_DEGS;
        int[] cols = light ? LA_DONG_COLS_LIGHT : LA_DONG_COLS_DARK;
        for (int i = 0; i < 2; i++) {
            canvas.save();
            canvas.translate(anchorX + dir * i * 6.5f * d, anchorY + i * 2.2f * d);
            canvas.rotate(degs[i]);
            float len = LA_DONG_LEN_DP[i] * d;
            p.reset();
            p.moveTo(0f, 0f);
            p.quadTo(len * 0.48f, -len * 0.36f, len, 0f);
            p.quadTo(len * 0.48f, len * 0.36f, 0f, 0f);
            p.close();
            fill.setColor(cols[i]);
            canvas.drawPath(p, fill);
            stroke.setColor(0x9914532D);
            stroke.setStrokeWidth(Math.max(0.6f, 0.75f * d));
            canvas.drawLine(1f * d, 0f, len * 0.88f, 0f, stroke);
            canvas.restore();
        }
    }

    /** Interlaced 8-pointed Rub el Hizb sacred geometry star with inner rosette. */
    public static void drawRubElHizb(
            Canvas canvas, Paint fill, Paint stroke, RectF rect,
            float cx, float cy, float r, int fillCol, int strokeCol, float strokeW) {
        float sq = r * 0.72f;
        rect.set(cx - sq, cy - sq, cx + sq, cy + sq);
        stroke.setColor(strokeCol);
        stroke.setStrokeWidth(strokeW);

        if (ContrastGuard.alpha(fillCol) > 0) {
            fill.setColor(fillCol);
            canvas.drawRect(rect, fill);
        }
        canvas.drawRect(rect, stroke);

        canvas.save();
        canvas.rotate(45f, cx, cy);
        if (ContrastGuard.alpha(fillCol) > 0) {
            canvas.drawRect(rect, fill);
        }
        canvas.drawRect(rect, stroke);
        canvas.restore();

        canvas.drawCircle(cx, cy, sq * 0.56f, stroke);
    }

    /** Six-pointed branched crystalline snowflake. */
    public static void drawCrystalSnowflake(Canvas canvas, Paint stroke, float cx, float cy, float radius) {
        float branchLen = radius * 0.38f;
        float branchPos = radius * 0.56f;
        for (int i = 0; i < 6; i++) {
            double rad = Math.toRadians(i * 60.0 - 90.0);
            float cos = (float) Math.cos(rad);
            float sin = (float) Math.sin(rad);
            canvas.drawLine(cx, cy, cx + cos * radius, cy + sin * radius, stroke);
            float bx = cx + cos * branchPos;
            float by = cy + sin * branchPos;
            double radL = rad - Math.toRadians(42.0);
            double radR = rad + Math.toRadians(42.0);
            canvas.drawLine(bx, by,
                    bx + (float) Math.cos(radL) * branchLen,
                    by + (float) Math.sin(radL) * branchLen, stroke);
            canvas.drawLine(bx, by,
                    bx + (float) Math.cos(radR) * branchLen,
                    by + (float) Math.sin(radR) * branchLen, stroke);
        }
    }

    /** Five-lobed autumn maple leaf with center stem & vein. */
    public static void drawMapleLeaf(
            Canvas canvas, Paint fill, Paint stroke, Path p, float r, int fillCol, int veinCol) {
        p.reset();
        p.moveTo(0f, -r * 1.25f);
        p.lineTo(r * 0.32f, -r * 0.44f);
        p.lineTo(r * 1.16f, -r * 0.36f);
        p.lineTo(r * 0.54f, r * 0.18f);
        p.lineTo(r * 0.82f, r * 0.82f);
        p.lineTo(0f, r * 0.44f);
        p.lineTo(-r * 0.82f, r * 0.82f);
        p.lineTo(-r * 0.54f, r * 0.18f);
        p.lineTo(-r * 1.16f, -r * 0.36f);
        p.lineTo(-r * 0.32f, -r * 0.44f);
        p.close();
        fill.setColor(fillCol);
        canvas.drawPath(p, fill);
        if (stroke != null) {
            stroke.setColor(veinCol);
            stroke.setStrokeWidth(Math.max(0.55f, r * 0.12f));
            canvas.drawLine(0f, -r * 0.55f, 0f, r * 1.08f, stroke);
        }
    }

    /** Fan-shaped Korean autumn ginkgo leaf with subtle central notch. */
    public static void drawGinkgoLeaf(
            Canvas canvas, Paint fill, Paint stroke, Path p, float r, int fillCol, int veinCol) {
        p.reset();
        p.moveTo(0f, r * 0.65f);
        p.quadTo(r * 0.85f, r * 0.05f, r * 1.02f, -r * 0.48f);
        p.quadTo(r * 0.52f, -r * 1.08f, r * 0.08f, -r * 0.88f);
        p.lineTo(0f, -r * 0.58f);
        p.lineTo(-r * 0.08f, -r * 0.88f);
        p.quadTo(-r * 0.52f, -r * 1.08f, -r * 1.02f, -r * 0.48f);
        p.quadTo(-r * 0.85f, r * 0.05f, 0f, r * 0.65f);
        p.close();
        fill.setColor(fillCol);
        canvas.drawPath(p, fill);
        if (stroke != null) {
            stroke.setColor(veinCol);
            stroke.setStrokeWidth(Math.max(0.55f, r * 0.11f));
            canvas.drawLine(0f, r * 0.65f, 0f, r * 1.12f, stroke);
            canvas.drawLine(0f, r * 0.52f, -r * 0.42f, -r * 0.35f, stroke);
            canvas.drawLine(0f, r * 0.52f, r * 0.42f, -r * 0.35f, stroke);
        }
    }
}
