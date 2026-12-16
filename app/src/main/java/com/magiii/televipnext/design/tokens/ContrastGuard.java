package com.magiii.televipnext.design.tokens;

/**
 * WCAG 2.1 contrast &amp; color blending utilities used by {@link PaletteEngine} to guarantee
 * readable typography and interactive controls across Light, Dark, Material You, and Custom themes.
 * <p>
 * Pure integer ARGB math (no {@code android.graphics.Color} runtime dependency), so unit tests
 * execute identically on the host JVM and Android ART.
 */
public final class ContrastGuard {

    public static final double MIN_TEXT_CONTRAST = 4.5;
    public static final double MIN_LARGE_UI_CONTRAST = 3.0;

    private ContrastGuard() {}

    public static int argb(int a, int r, int g, int b) {
        return ((clamp8(a) & 0xFF) << 24)
                | ((clamp8(r) & 0xFF) << 16)
                | ((clamp8(g) & 0xFF) << 8)
                | (clamp8(b) & 0xFF);
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((clamp8(alpha) & 0xFF) << 24);
    }

    public static int alpha(int color) {
        return (color >>> 24) & 0xFF;
    }

    public static int red(int color) {
        return (color >>> 16) & 0xFF;
    }

    public static int green(int color) {
        return (color >>> 8) & 0xFF;
    }

    public static int blue(int color) {
        return color & 0xFF;
    }

    /** Linearly blends RGB channels of {@code c1} toward {@code c2} by {@code ratio} while preserving {@code alpha(c1)}. */
    public static int blend(int c1, int c2, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        float inv = 1f - t;
        int r = Math.round(red(c1) * inv + red(c2) * t);
        int g = Math.round(green(c1) * inv + green(c2) * t);
        int b = Math.round(blue(c1) * inv + blue(c2) * t);
        return argb(alpha(c1), r, g, b);
    }

    /** Composites a translucent {@code fg} over an opaque {@code bg}. */
    public static int compositeOver(int fg, int bg) {
        int a = alpha(fg);
        if (a >= 255) return fg;
        if (a <= 0) return bg | 0xFF000000;
        float t = a / 255f;
        float inv = 1f - t;
        int r = Math.round(red(fg) * t + red(bg) * inv);
        int g = Math.round(green(fg) * t + green(bg) * inv);
        int b = Math.round(blue(fg) * t + blue(bg) * inv);
        return argb(255, r, g, b);
    }

    /** WCAG 2.1 relative luminance in {@code [0, 1]} (ignores alpha). */
    public static double relativeLuminance(int color) {
        double r = linearizeChannel(red(color) / 255.0);
        double g = linearizeChannel(green(color) / 255.0);
        double b = linearizeChannel(blue(color) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    /** WCAG 2.1 contrast ratio in {@code [1.0, 21.0]} after compositing {@code fg} over {@code bg}. */
    public static double contrastRatio(int fg, int bg) {
        int opaqueBg = bg | 0xFF000000;
        int effectiveFg = compositeOver(fg, opaqueBg);
        double l1 = relativeLuminance(effectiveFg);
        double l2 = relativeLuminance(opaqueBg);
        double lighter = Math.max(l1, l2);
        double darker = Math.min(l1, l2);
        return (lighter + 0.05) / (darker + 0.05);
    }

    /**
     * Adjusts {@code fg} toward near-black or near-white if needed so its contrast against
     * {@code bg} meets at least {@code minRatio}, while preserving its hue as closely as possible.
     */
    public static int ensureContrast(int fg, int bg, double minRatio) {
        int opaqueBg = bg | 0xFF000000;
        int fgAlpha = alpha(fg);
        int effAlpha = fgAlpha == 0 ? 255 : fgAlpha;
        int opaqueFg = fg | 0xFF000000;
        if (contrastRatio(withAlpha(opaqueFg, effAlpha), opaqueBg) >= minRatio) {
            return withAlpha(opaqueFg, effAlpha);
        }

        boolean preferDark = contrastRatio(0xFF0B111C, opaqueBg) >= contrastRatio(0xFFF8FAFF, opaqueBg);
        int target = preferDark ? 0xFF0B111C : 0xFFF8FAFF;
        if (contrastRatio(withAlpha(target, effAlpha), opaqueBg) < minRatio) {
            target = preferDark ? 0xFF000000 : 0xFFFFFFFF;
        }

        float lo = 0f;
        float hi = 1f;
        int best = target;
        for (int i = 0; i < 12; i++) {
            float mid = (lo + hi) * 0.5f;
            int candidate = blend(opaqueFg, target, mid);
            if (contrastRatio(withAlpha(candidate, effAlpha), opaqueBg) >= minRatio) {
                best = candidate;
                hi = mid;
            } else {
                lo = mid;
            }
        }
        return withAlpha(best, effAlpha);
    }

    /**
     * Returns pure white or dark ink for foreground text/icons over {@code surfaceColor}.
     * Prefers crisp white on saturated mid-dark accents (such as iOS/Telegram blue) whenever
     * contrast meets bold UI legibility ({@code >= 3.5:1}), reserving dark ink for bright/pastel fills.
     */
    public static int bestOnColor(int surfaceColor) {
        double whiteRatio = contrastRatio(0xFFFFFFFF, surfaceColor);
        if (whiteRatio >= 3.5) {
            return 0xFFFFFFFF;
        }
        double inkRatio = contrastRatio(0xFF0F172A, surfaceColor);
        return whiteRatio >= inkRatio ? 0xFFFFFFFF : 0xFF0F172A;
    }

    /**
     * Rotates the HSL hue of {@code color} by {@code deltaDegrees} while preserving saturation,
     * lightness, and alpha. Pure integer/float math (safe on both host JVM and Android ART).
     */
    public static int shiftHue(int color, float deltaDegrees) {
        float r = red(color) / 255f;
        float g = green(color) / 255f;
        float b = blue(color) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        if (d < 1e-4f) {
            return color;
        }
        float l = (max + min) * 0.5f;
        float s = d / (1f - Math.abs(2f * l - 1f));
        float h;
        if (max == r) {
            h = ((g - b) / d) % 6f;
        } else if (max == g) {
            h = (b - r) / d + 2f;
        } else {
            h = (r - g) / d + 4f;
        }
        h = (h * 60f + deltaDegrees) % 360f;
        if (h < 0f) h += 360f;

        float c = (1f - Math.abs(2f * l - 1f)) * s;
        float x = c * (1f - Math.abs((h / 60f) % 2f - 1f));
        float m = l - c * 0.5f;
        float nr, ng, nb;
        if (h < 60f) {
            nr = c; ng = x; nb = 0f;
        } else if (h < 120f) {
            nr = x; ng = c; nb = 0f;
        } else if (h < 180f) {
            nr = 0f; ng = c; nb = x;
        } else if (h < 240f) {
            nr = 0f; ng = x; nb = c;
        } else if (h < 300f) {
            nr = x; ng = 0f; nb = c;
        } else {
            nr = c; ng = 0f; nb = x;
        }
        return argb(alpha(color),
                Math.round((nr + m) * 255f),
                Math.round((ng + m) * 255f),
                Math.round((nb + m) * 255f));
    }

    private static double linearizeChannel(double c) {
        return c <= 0.03928 ? (c / 12.92) : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static int clamp8(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }
}
