package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Horizontal swooping flight engine with live wing-flap articulation for Halloween bats
 * paired with softly pulsing hovering will-o'-the-wisp orbs.
 */
public final class SwoopingFlightScene implements AmbientScene {

    private static final int MAX_BATS = 12;
    private static final int MAX_WISPS = 14;

    private final int[] lightPalette;
    private final int[] darkPalette;

    private final float[] batX = new float[MAX_BATS];
    private final float[] batBaseY = new float[MAX_BATS];
    private final float[] batY = new float[MAX_BATS];
    private final float[] batVx = new float[MAX_BATS];
    private final float[] batAmp = new float[MAX_BATS];
    private final float[] batFreq = new float[MAX_BATS];
    private final float[] batFlapFreq = new float[MAX_BATS];
    private final float[] batPhase = new float[MAX_BATS];
    private final float[] batRadius = new float[MAX_BATS];
    private final int[] batAlpha = new int[MAX_BATS];

    private final float[] wispX = new float[MAX_WISPS];
    private final float[] wispY = new float[MAX_WISPS];
    private final float[] wispR = new float[MAX_WISPS];
    private final float[] wispPhase = new float[MAX_WISPS];

    private int batCount = 0;
    private int wispCount = 0;

    public SwoopingFlightScene(int[] lightPalette, int[] darkPalette) {
        this.lightPalette = lightPalette != null && lightPalette.length > 0
                ? lightPalette.clone() : new int[]{0xFF5B21B6, 0xFFEA580C};
        this.darkPalette = darkPalette != null && darkPalette.length > 0
                ? darkPalette.clone() : new int[]{0xFFA78BFA, 0xFFFB923C};
    }

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            batCount = 0;
            wispCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        batCount = Math.max(4, Math.min(compact ? 6 : MAX_BATS, Math.round(5f + 6f * Math.min(1.1f, effectiveDensity))));
        wispCount = Math.max(5, Math.min(compact ? 6 : MAX_WISPS, Math.round(6f + 7f * Math.min(1.1f, effectiveDensity))));

        Random rnd = new Random(seed ^ 0x48414C4CL);
        for (int i = 0; i < batCount; i++) {
            boolean leftToRight = (i % 2 == 0);
            batX[i] = rnd.nextFloat() * w;
            batBaseY[i] = h * (0.12f + rnd.nextFloat() * 0.72f);
            batY[i] = batBaseY[i];
            float spd = (32f + rnd.nextFloat() * 34f) * density;
            batVx[i] = leftToRight ? spd : -spd;
            batAmp[i] = (compact ? 6f : 16f + rnd.nextFloat() * 20f) * density;
            batFreq[i] = 1.1f + rnd.nextFloat() * 0.9f;
            batFlapFreq[i] = 9.5f + rnd.nextFloat() * 5.5f;
            batPhase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
            batRadius[i] = (5.2f + rnd.nextFloat() * 3.2f) * density;
            batAlpha[i] = light ? (145 + rnd.nextInt(55)) : (155 + rnd.nextInt(65));
        }
        for (int i = 0; i < wispCount; i++) {
            wispX[i] = rnd.nextFloat() * w;
            wispY[i] = rnd.nextFloat() * h;
            wispR[i] = (2.6f + rnd.nextFloat() * 2.8f) * density;
            wispPhase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
        }
    }

    @Override
    public void onResize(int w, int h, int oldW, int oldH) {
        if (w <= 0 || h <= 0 || oldW <= 0 || oldH <= 0) return;
        float sx = w / (float) oldW;
        float sy = h / (float) oldH;
        for (int i = 0; i < batCount; i++) {
            batX[i] *= sx;
            batBaseY[i] *= sy;
            batY[i] *= sy;
        }
        for (int i = 0; i < wispCount; i++) {
            wispX[i] *= sx;
            wispY[i] *= sy;
        }
    }

    @Override
    public void step(float dt, float tSec, int w, int h, float density) {
        if (dt <= 0f) return;
        float margin = 28f * density;
        for (int i = 0; i < batCount; i++) {
            batX[i] += batVx[i] * dt;
            batY[i] = batBaseY[i] + (float) Math.sin(tSec * batFreq[i] + batPhase[i]) * batAmp[i];
            if (batVx[i] > 0f && batX[i] > w + margin) {
                batX[i] = -margin;
            } else if (batVx[i] < 0f && batX[i] < -margin) {
                batX[i] = w + margin;
            }
        }
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        int[] palette = light ? lightPalette : darkPalette;
        // Hovering violet & pumpkin will-o'-the-wisp orbs
        for (int i = 0; i < wispCount; i++) {
            float pulse = 0.50f + 0.50f * (float) Math.sin(tSec * 2.0f + wispPhase[i]);
            float dx = (float) Math.sin(tSec * 0.7f + wispPhase[i]) * 6f * density;
            float dy = (float) Math.cos(tSec * 0.6f + wispPhase[i]) * 5f * density;
            int col = palette[(i + 1) % palette.length];
            ctx.glow.setColor(ContrastGuard.withAlpha(col, Math.round((light ? 30 : 42) * pulse)));
            canvas.drawCircle(wispX[i] + dx, wispY[i] + dy, wispR[i] * 2.4f, ctx.glow);
            ctx.fill.setColor(ContrastGuard.withAlpha(col, Math.round((light ? 95 : 125) * pulse)));
            canvas.drawCircle(wispX[i] + dx, wispY[i] + dy, wispR[i] * 0.72f, ctx.fill);
        }

        // Horizontally swooping wing-flapping bats
        for (int i = 0; i < batCount; i++) {
            float r = batRadius[i];
            float flap = (float) Math.sin(tSec * batFlapFreq[i] + batPhase[i]);
            float wingTipY = -r * (0.28f + 0.86f * flap);
            float ctrlY = -r * (0.95f * flap + 0.18f);
            float tilt = (float) Math.cos(tSec * batFreq[i] + batPhase[i]) * (batVx[i] >= 0 ? 11f : -11f);
            int c = light ? (i % 3 == 0 ? 0xFF3B0764 : 0xFF4C1D95) : palette[i % palette.length];

            canvas.save();
            canvas.translate(batX[i], batY[i]);
            canvas.rotate(tilt);
            ctx.fill.setColor(ContrastGuard.withAlpha(c, batAlpha[i]));
            ctx.path1.reset();
            ctx.path1.moveTo(0f, -r * 0.30f);
            ctx.path1.quadTo(r * 0.68f, ctrlY, r * 1.48f, wingTipY);
            ctx.path1.quadTo(r * 0.78f, r * 0.35f, r * 0.35f, r * 0.25f);
            ctx.path1.lineTo(0f, r * 0.52f);
            ctx.path1.lineTo(-r * 0.35f, r * 0.25f);
            ctx.path1.quadTo(-r * 0.78f, r * 0.35f, -r * 1.48f, wingTipY);
            ctx.path1.quadTo(-r * 0.68f, ctrlY, 0f, -r * 0.30f);
            ctx.path1.close();
            canvas.drawPath(ctx.path1, ctx.fill);
            canvas.restore();
        }
    }

    @Override
    public int getActiveElementCount() {
        return batCount + wispCount;
    }

    public float getAverageAbsVx() {
        if (batCount == 0) return 0f;
        float sum = 0f;
        for (int i = 0; i < batCount; i++) sum += Math.abs(batVx[i]);
        return sum / batCount;
    }

    public float getFirstFlierX() {
        return batCount > 0 ? batX[0] : 0f;
    }

    public float getFirstFlierFlapPhase(float tSec) {
        return batCount > 0 ? (float) Math.sin(tSec * batFlapFreq[0] + batPhase[0]) : 0f;
    }
}
