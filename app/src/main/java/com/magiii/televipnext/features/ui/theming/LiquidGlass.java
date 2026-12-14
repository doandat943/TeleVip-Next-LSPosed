package com.magiii.televipnext.features.ui.theming;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.annotation.RequiresApi;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Controls Telegram's built-in Liquid Glass flag, blur gating, live AGSL optics/tint/chromatic
 * uniforms, translucent message bubbles, and surface expansion on Android 13+.
 */
public class LiquidGlass {

    public static final int MODE_DEFAULT = 0;
    public static final int MODE_ON = 1;
    public static final int MODE_OFF = 2;
    public static final int MODE_NO_BLUR = 3;

    public static final int FLAG_CHAT_BLUR = 256;
    public static final int FLAG_LIQUID_GLASS = 1 << 18;

    public static final int PRESET_CUSTOM = -1;
    public static final int PRESET_DEFAULT = 0;
    public static final int PRESET_IOS26 = 1;
    public static final int PRESET_CRYSTAL = 2;
    public static final int PRESET_SUBTLE = 3;

    public static final int OPACITY_MIN = 15;
    public static final int OPACITY_MAX = 100;
    public static final int DEFAULT_OPACITY = 100;

    public static final int BLUR_MIN = 25;
    public static final int BLUR_MAX = 200;
    public static final int DEFAULT_BLUR = 100;

    public static final int INTENSITY_MIN = 0;
    public static final int INTENSITY_MAX = 200;
    public static final int DEFAULT_INTENSITY = 100;

    public static final int THICKNESS_MIN = 50;
    public static final int THICKNESS_MAX = 200;
    public static final int DEFAULT_THICKNESS = 100;

    public static final int REFRACT_INDEX_MIN = 110;
    public static final int REFRACT_INDEX_MAX = 240;
    public static final int DEFAULT_REFRACT_INDEX = 150;

    public static final int CHROMATIC_MIN = 0;
    public static final int CHROMATIC_MAX = 100;
    public static final int DEFAULT_CHROMATIC = 0;

    public static final int RIM_MIN = 0;
    public static final int RIM_MAX = 100;
    public static final int DEFAULT_RIM = 0;

    public static final int BUBBLE_OPACITY_MIN = 40;
    public static final int BUBBLE_OPACITY_MAX = 100;
    public static final int DEFAULT_BUBBLE_OPACITY = 100;

    private static final String PREF_MODE = Keys.LiquidGlass + "Int";
    private static final String PREF_OPACITY = "LiquidGlassOpacityInt";
    private static final String PREF_BLUR = "LiquidGlassBlurInt";
    private static final String PREF_BUBBLE_OPACITY = "LiquidGlassBubbleOpacityInt";
    private static final String PREF_INTENSITY = "LiquidGlassIntensityInt";
    private static final String PREF_THICKNESS = "LiquidGlassThicknessInt";
    private static final String PREF_REFRACT_INDEX = "LiquidGlassRefractIndexInt";
    private static final String PREF_CHROMATIC = "LiquidGlassChromaticInt";
    private static final String PREF_RIM = "LiquidGlassRimInt";
    private static final String PREF_EXPAND_ALL = "LiquidGlassExpandAll";
    private static final String PREF_HEADER_GLASS = "LiquidGlassHeader";

    private static final String UNIFORM_FG = "uniform float4 foreground_color_premultiplied;";
    private static final String UNIFORM_CHROMATIC = "uniform float chromatic;";
    private static final String UNIFORM_RIM = "uniform float rim;";
    private static final String RETURN_LINE = "return srcOver(half4(foreground_color_premultiplied), img.eval(uv));";
    private static final String RETURN_PATCHED_CHROMATIC =
            "half4 outColor;\n"
                    + "  if (chromatic > 0.001) {\n"
                    + "    float2 refr = float2(uv) - float2(fragCoord);\n"
                    + "    float2 uvG = float2(fragCoord) + refr * (1.0 - 0.32 * chromatic);\n"
                    + "    float2 uvB = float2(fragCoord) + refr * (1.0 - 0.64 * chromatic);\n"
                    + "    half4 cR = img.eval(uv);\n"
                    + "    half4 cG = img.eval(uvG);\n"
                    + "    half4 cB = img.eval(uvB);\n"
                    + "    half4 refracted = half4(cR.r, cG.g, cB.b, max(max(cR.a, cG.a), cB.a));\n"
                    + "    outColor = srcOver(half4(foreground_color_premultiplied), refracted);\n"
                    + "  } else {\n"
                    + "    outColor = srcOver(half4(foreground_color_premultiplied), img.eval(uv));\n"
                    + "  }";
    private static final String RETURN_PATCHED_RIM =
            "\n  if (rim > 0.001) {\n"
                    + "    float rimEdge = 1.0 - smoothstep(0.0, max(thickness * 0.72, 2.0), -float(sd));\n"
                    + "    float fresnelBase = clamp(1.0 - abs(float(normal.z)), 0.0, 1.0);\n"
                    + "    float rimFresnel = fresnelBase * sqrt(fresnelBase);\n"
                    + "    float lightBias = clamp(0.65 - float(normal.y) * 0.35 - float(normal.x) * 0.2, 0.15, 1.0);\n"
                    + "    half rimAlpha = half(clamp(rim * 0.42 * rimEdge * (0.28 + 0.72 * rimFresnel) * lightBias, 0.0, 0.6));\n"
                    + "    outColor = srcOver(half4(rimAlpha, rimAlpha, rimAlpha, rimAlpha), outColor);\n"
                    + "  }";

    private static volatile boolean loaded;
    private static volatile int configGeneration = 1;
    private static volatile int startupRefreshedGen = 0;
    private static volatile int lastResumedActivityGen = 0;
    private static final AtomicBoolean refreshScheduled = new AtomicBoolean(false);
    private static final Object REFRESH_STATE_LOCK = new Object();
    private static WeakReference<Activity> pendingTargetActivityRef;
    private static WeakReference<View> pendingDelayedDecorRef;
    private static Runnable pendingDelayedRunnable;
    private static volatile boolean glassEngineSymbolsChecked;
    private static Method cachedGlassEngineGetSettings;
    private static Field cachedGlassEngineGenField;

    private static final Map<Object, Boolean> PATCHED_SHADERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Integer> EFFECT_APPLIED_GEN =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> BBD_ORIG_ALLOWED =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Integer> BBD_APPLIED_GEN =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Integer> BBD_ORIG_BG =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Integer> BBD_APPLIED_BG =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Integer> FRAGMENT_APPLIED_GEN =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, BlurNodeRecord> LIVE_DOWNSCALED_NODES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, BlurNodeRecord> LIVE_GLASS_SOURCE_NODES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, int[]> LIVE_CAPTURE_POSITIONS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final ThreadLocal<Boolean> IN_SHADER_VALIDATION = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_REAPPLY_BLUR = new ThreadLocal<>();
    private static final ThreadLocal<Integer> IN_GLASS_BLUR_SETUP = new ThreadLocal<>();
    private static final ThreadLocal<Integer> IN_BBD_RECORD_DEPTH = new ThreadLocal<>();
    private static volatile int shaderPatchSupport = 0; // 0 = unknown, 1 = supported, -1 = disabled
    private static volatile boolean bbdOpacityHooked;
    private static volatile Method cachedDownscaledM1;
    private static volatile Method cachedDownscaledM2;
    private static volatile Method cachedGlassNodeM1;
    private static volatile Method cachedGlassNodeM2;
    private static volatile Method cachedCaptureSetDownsamples;
    private static volatile Field cachedCaptureGlassDownsampleField;
    private static volatile Field cachedCaptureFrostedDownsampleField;
    private static volatile long lastAppliedBlurKey = Long.MIN_VALUE;
    private static volatile TuningSnapshot cachedSnapshot;

    private static final class BlurNodeRecord {
        final float origRadius;
        final Object origSecond;
        final boolean twoArg;

        BlurNodeRecord(float origRadius, Object origSecond, boolean twoArg) {
            this.origRadius = origRadius;
            this.origSecond = origSecond;
            this.twoArg = twoArg;
        }
    }

    private static final class TuningSnapshot {
        final int mode;
        final int opacity;
        final int blur;
        final int intensity;
        final int thickness;
        final int refractIndex;
        final int chromatic;
        final int rim;
        final int bubbleOpacity;
        final boolean expandAll;
        final boolean headerGlass;
        final boolean defaultTuning;
        final boolean hasActiveOverride;

        TuningSnapshot(
                int mode,
                int opacity,
                int blur,
                int intensity,
                int thickness,
                int refractIndex,
                int chromatic,
                int rim,
                int bubbleOpacity,
                boolean expandAll,
                boolean headerGlass) {
            this.mode = mode;
            this.opacity = opacity;
            this.blur = blur;
            this.intensity = intensity;
            this.thickness = thickness;
            this.refractIndex = refractIndex;
            this.chromatic = chromatic;
            this.rim = rim;
            this.bubbleOpacity = bubbleOpacity;
            this.expandAll = expandAll;
            this.headerGlass = headerGlass;
            this.defaultTuning = isDefaultTuning(
                    opacity, blur, intensity, thickness, refractIndex,
                    chromatic, rim, bubbleOpacity, expandAll, headerGlass);
            this.hasActiveOverride = hasActiveOverride(mode, this.defaultTuning);
        }
    }

    private static TuningSnapshot getSnapshot() {
        TuningSnapshot s = cachedSnapshot;
        if (s == null) {
            s = readSnapshotFromPrefs();
            cachedSnapshot = s;
        }
        return s;
    }

    private static TuningSnapshot readSnapshotFromPrefs() {
        return new TuningSnapshot(
                readRawMode(),
                readIntPref(PREF_OPACITY, DEFAULT_OPACITY, OPACITY_MIN, OPACITY_MAX),
                readIntPref(PREF_BLUR, DEFAULT_BLUR, BLUR_MIN, BLUR_MAX),
                readIntPref(PREF_INTENSITY, DEFAULT_INTENSITY, INTENSITY_MIN, INTENSITY_MAX),
                readIntPref(PREF_THICKNESS, DEFAULT_THICKNESS, THICKNESS_MIN, THICKNESS_MAX),
                readIntPref(PREF_REFRACT_INDEX, DEFAULT_REFRACT_INDEX, REFRACT_INDEX_MIN, REFRACT_INDEX_MAX),
                readIntPref(PREF_CHROMATIC, DEFAULT_CHROMATIC, CHROMATIC_MIN, CHROMATIC_MAX),
                readIntPref(PREF_RIM, DEFAULT_RIM, RIM_MIN, RIM_MAX),
                readIntPref(PREF_BUBBLE_OPACITY, DEFAULT_BUBBLE_OPACITY, BUBBLE_OPACITY_MIN, BUBBLE_OPACITY_MAX),
                ConfigPreferences.isInitialized() && ConfigPreferences.getBoolean(PREF_EXPAND_ALL),
                ConfigPreferences.isInitialized() && ConfigPreferences.getBoolean(PREF_HEADER_GLASS));
    }

    private static int readRawMode() {
        if (ConfigManager.liquidGlass != null) {
            return ConfigManager.liquidGlass.getIntValue();
        }
        return ConfigPreferences.isInitialized() ? ConfigPreferences.getInt(PREF_MODE) : MODE_DEFAULT;
    }

    // --- Pure-Java unit-testable optical & flag helpers ---

    public static Boolean resolveFlagOverride(int mode, int flag) {
        if (mode == MODE_ON && (flag == FLAG_LIQUID_GLASS || flag == FLAG_CHAT_BLUR)) {
            return Boolean.TRUE;
        }
        if (mode == MODE_OFF && flag == FLAG_LIQUID_GLASS) {
            return Boolean.FALSE;
        }
        if (mode == MODE_NO_BLUR && (flag == FLAG_LIQUID_GLASS || flag == FLAG_CHAT_BLUR)) {
            return Boolean.FALSE;
        }
        return null;
    }

    public static Boolean resolveCanBlurChatOverride(int mode) {
        if (mode == MODE_ON) return Boolean.TRUE;
        if (mode == MODE_NO_BLUR) return Boolean.FALSE;
        return null;
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static int scaleTintAlpha(int argbColor, int opacityPercent) {
        int clamped = clamp(opacityPercent, OPACITY_MIN, OPACITY_MAX);
        if (clamped == DEFAULT_OPACITY) {
            return argbColor;
        }
        int alpha = (argbColor >>> 24) & 0xFF;
        int scaledAlpha = clamp(Math.round(alpha * (clamped / 100f)), 0, 255);
        return (scaledAlpha << 24) | (argbColor & 0x00FFFFFF);
    }

    public static int scaleTranslucentColorAlpha(int argbColor, int opacityPercent) {
        int alpha = (argbColor >>> 24) & 0xFF;
        if (alpha == 0 || alpha == 255) {
            return argbColor;
        }
        return scaleTintAlpha(argbColor, opacityPercent);
    }

    public static float computeBlurRadius(float originalRadius, int blurPercent) {
        int clamped = clamp(blurPercent, BLUR_MIN, BLUR_MAX);
        if (originalRadius <= 0f || clamped == DEFAULT_BLUR) {
            return originalRadius;
        }
        return Math.max(0.5f, originalRadius * (clamped / 100f));
    }

    public static int computeHeaderScrimAlpha(int opacityPercent, boolean isDark, boolean covered) {
        if (covered) {
            return isDark ? 230 : 217;
        }
        int clamped = clamp(opacityPercent, OPACITY_MIN, OPACITY_MAX);
        float frac = Math.max(0.16f, Math.min(0.55f, (clamped / 100f) * 0.48f));
        return Math.round(255f * frac);
    }

    public static float computeThickness(float originalThickness, float width, float height, int thicknessPercent) {
        int clamped = clamp(thicknessPercent, THICKNESS_MIN, THICKNESS_MAX);
        if (clamped == DEFAULT_THICKNESS) {
            return originalThickness;
        }
        float maxThickness = Math.max(1f, Math.min(width, height) * 0.45f);
        float scaled = originalThickness * (clamped / 100f);
        return Math.max(1f, Math.min(maxThickness, scaled));
    }

    public static float computeIntensity(float originalIntensity, int intensityPercent) {
        int clamped = clamp(intensityPercent, INTENSITY_MIN, INTENSITY_MAX);
        if (clamped == DEFAULT_INTENSITY) {
            return originalIntensity;
        }
        return originalIntensity * (clamped / 100f);
    }

    public static float computeRefractIndex(float originalIndex, int refractIndexX100) {
        int clamped = clamp(refractIndexX100, REFRACT_INDEX_MIN, REFRACT_INDEX_MAX);
        if (clamped == DEFAULT_REFRACT_INDEX) {
            return originalIndex;
        }
        return clamped / 100f;
    }

    public static String patchAgslShader(String source) {
        if (source == null || source.contains(UNIFORM_CHROMATIC) || source.contains(UNIFORM_RIM)) {
            return null;
        }
        if (!source.contains(UNIFORM_FG)
                || !source.contains("refract_vec")
                || !source.contains("refract_length")
                || !source.contains("refract_intensity")
                || !source.contains("center")
                || !source.contains("size")
                || !source.contains(RETURN_LINE)) {
            return null;
        }
        String withUniforms = source.replace(UNIFORM_FG, UNIFORM_FG + "\n" + UNIFORM_CHROMATIC + "\n" + UNIFORM_RIM);
        String body = RETURN_PATCHED_CHROMATIC;
        if (source.contains("half sd") && source.contains("half3 normal")) {
            body += RETURN_PATCHED_RIM;
        }
        body += "\n  return outColor;";
        return withUniforms.replace(RETURN_LINE, body);
    }

    public static int detectActivePreset(
            int opacity, int blur, int intensity, int thickness,
            int refractIndex, int chromatic, int rim, int bubbleOpacity) {
        if (opacity == 100 && blur == 100 && intensity == 100 && thickness == 100
                && refractIndex == 150 && chromatic == 0 && rim == 0 && bubbleOpacity == 100) {
            return PRESET_DEFAULT;
        }
        if (opacity == 55 && blur == 70 && intensity == 120 && thickness == 140
                && refractIndex == 165 && chromatic == 35 && rim == 55 && bubbleOpacity == 80) {
            return PRESET_IOS26;
        }
        if (opacity == 40 && blur == 45 && intensity == 155 && thickness == 175
                && refractIndex == 200 && chromatic == 70 && rim == 80 && bubbleOpacity == 70) {
            return PRESET_CRYSTAL;
        }
        if (opacity == 75 && blur == 85 && intensity == 90 && thickness == 115
                && refractIndex == 145 && chromatic == 15 && rim == 25 && bubbleOpacity == 90) {
            return PRESET_SUBTLE;
        }
        return PRESET_CUSTOM;
    }

    public static boolean isDefaultTuning(
            int opacity, int blur, int intensity, int thickness, int refractIndex,
            int chromatic, int rim, int bubbleOpacity, boolean expandAll, boolean headerGlass) {
        return !expandAll
                && !headerGlass
                && detectActivePreset(opacity, blur, intensity, thickness,
                        refractIndex, chromatic, rim, bubbleOpacity) == PRESET_DEFAULT;
    }

    public static boolean hasActiveOverride(int mode, boolean defaultTuning) {
        return mode != MODE_DEFAULT || !defaultTuning;
    }

    /** Formats a concise status pill label for the Liquid Glass entry card on Settings -> Appearance. */
    public static String formatSummaryLabel(
            int mode,
            int activePreset,
            boolean defaultTuning,
            String lblDefault,
            String lblOn,
            String lblOff,
            String lblNoBlur,
            String lblPresetIos,
            String lblPresetCrystal,
            String lblPresetSubtle,
            String lblPresetCustom) {
        if (mode == MODE_OFF) return lblOff;
        if (mode == MODE_NO_BLUR) return lblNoBlur;
        String presetTag = null;
        if (activePreset == PRESET_IOS26) {
            presetTag = lblPresetIos;
        } else if (activePreset == PRESET_CRYSTAL) {
            presetTag = lblPresetCrystal;
        } else if (activePreset == PRESET_SUBTLE) {
            presetTag = lblPresetSubtle;
        } else if (!defaultTuning) {
            presetTag = lblPresetCustom;
        }
        if (mode == MODE_ON) {
            return presetTag != null ? (lblOn + " · " + presetTag) : lblOn;
        }
        return presetTag != null ? presetTag : lblDefault;
    }

    public static boolean shouldRefreshOnResume(
            boolean hasActiveOverride, Integer lastAppliedGen, int currentGen) {
        if (currentGen <= 0) return false;
        if (lastAppliedGen == null) {
            return hasActiveOverride || currentGen > 1;
        }
        return lastAppliedGen != currentGen;
    }

    // --- Preferences accessors ---

    public static int getMode() {
        return getSnapshot().mode;
    }

    public static void setMode(int mode) {
        int normalized = clamp(mode, MODE_DEFAULT, MODE_NO_BLUR);
        if (ConfigManager.liquidGlass != null) {
            ConfigManager.liquidGlass.setIntValue(normalized);
        } else if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putInt(PREF_MODE, normalized);
        }
        if (!loaded) {
            cachedSnapshot = null;
            init();
        } else {
            bumpAndRefresh();
        }
    }

    private static int readIntPref(String key, int defaultValue, int min, int max) {
        if (!ConfigPreferences.isInitialized() || !ConfigPreferences.contains(key)) {
            return defaultValue;
        }
        return clamp(ConfigPreferences.getInt(key), min, max);
    }

    public static int getOpacity() {
        return getSnapshot().opacity;
    }

    public static void setOpacity(int opacity) {
        int val = clamp(opacity, OPACITY_MIN, OPACITY_MAX);
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putInt(PREF_OPACITY, val);
        bumpAndRefresh();
    }

    public static int getBlur() {
        return getSnapshot().blur;
    }

    public static void setBlur(int blur) {
        int val = clamp(blur, BLUR_MIN, BLUR_MAX);
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putInt(PREF_BLUR, val);
        bumpAndRefresh();
    }

    public static int getIntensity() {
        return getSnapshot().intensity;
    }

    public static void setIntensity(int intensity) {
        int val = clamp(intensity, INTENSITY_MIN, INTENSITY_MAX);
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putInt(PREF_INTENSITY, val);
        bumpAndRefresh();
    }

    public static int getThickness() {
        return getSnapshot().thickness;
    }

    public static void setThickness(int thickness) {
        int val = clamp(thickness, THICKNESS_MIN, THICKNESS_MAX);
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putInt(PREF_THICKNESS, val);
        bumpAndRefresh();
    }

    public static int getRefractIndex() {
        return getSnapshot().refractIndex;
    }

    public static void setRefractIndex(int refractIndexX100) {
        int val = clamp(refractIndexX100, REFRACT_INDEX_MIN, REFRACT_INDEX_MAX);
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putInt(PREF_REFRACT_INDEX, val);
        bumpAndRefresh();
    }

    public static int getChromatic() {
        return getSnapshot().chromatic;
    }

    public static void setChromatic(int chromatic) {
        int val = clamp(chromatic, CHROMATIC_MIN, CHROMATIC_MAX);
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putInt(PREF_CHROMATIC, val);
        bumpAndRefresh();
    }

    public static int getRim() {
        return getSnapshot().rim;
    }

    public static void setRim(int rim) {
        int val = clamp(rim, RIM_MIN, RIM_MAX);
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putInt(PREF_RIM, val);
        bumpAndRefresh();
    }

    public static int getBubbleOpacity() {
        return getSnapshot().bubbleOpacity;
    }

    public static void setBubbleOpacity(int bubbleOpacity) {
        int val = clamp(bubbleOpacity, BUBBLE_OPACITY_MIN, BUBBLE_OPACITY_MAX);
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putInt(PREF_BUBBLE_OPACITY, val);
        bumpAndRefresh();
    }

    public static boolean isExpandAll() {
        return getSnapshot().expandAll;
    }

    public static void setExpandAll(boolean expand) {
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putBoolean(PREF_EXPAND_ALL, expand);
        bumpAndRefresh();
    }

    public static boolean isHeaderGlass() {
        return getSnapshot().headerGlass;
    }

    public static void setHeaderGlass(boolean enabled) {
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putBoolean(PREF_HEADER_GLASS, enabled);
        bumpAndRefresh();
    }

    public static void applyPreset(int presetId) {
        int opacity = DEFAULT_OPACITY;
        int blur = DEFAULT_BLUR;
        int intensity = DEFAULT_INTENSITY;
        int thickness = DEFAULT_THICKNESS;
        int refractIndex = DEFAULT_REFRACT_INDEX;
        int chromatic = DEFAULT_CHROMATIC;
        int rim = DEFAULT_RIM;
        int bubbleOpacity = DEFAULT_BUBBLE_OPACITY;

        if (presetId == PRESET_IOS26) {
            opacity = 55;
            blur = 70;
            intensity = 120;
            thickness = 140;
            refractIndex = 165;
            chromatic = 35;
            rim = 55;
            bubbleOpacity = 80;
        } else if (presetId == PRESET_CRYSTAL) {
            opacity = 40;
            blur = 45;
            intensity = 155;
            thickness = 175;
            refractIndex = 200;
            chromatic = 70;
            rim = 80;
            bubbleOpacity = 70;
        } else if (presetId == PRESET_SUBTLE) {
            opacity = 75;
            blur = 85;
            intensity = 90;
            thickness = 115;
            refractIndex = 145;
            chromatic = 15;
            rim = 25;
            bubbleOpacity = 90;
        }

        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putInt(PREF_OPACITY, opacity);
            ConfigPreferences.putInt(PREF_BLUR, blur);
            ConfigPreferences.putInt(PREF_INTENSITY, intensity);
            ConfigPreferences.putInt(PREF_THICKNESS, thickness);
            ConfigPreferences.putInt(PREF_REFRACT_INDEX, refractIndex);
            ConfigPreferences.putInt(PREF_CHROMATIC, chromatic);
            ConfigPreferences.putInt(PREF_RIM, rim);
            ConfigPreferences.putInt(PREF_BUBBLE_OPACITY, bubbleOpacity);
        }
        if (presetId != PRESET_DEFAULT && readRawMode() == MODE_DEFAULT) {
            if (ConfigManager.liquidGlass != null) {
                ConfigManager.liquidGlass.setIntValue(MODE_ON);
            } else if (ConfigPreferences.isInitialized()) {
                ConfigPreferences.putInt(PREF_MODE, MODE_ON);
            }
        }
        bumpAndRefresh();
    }

    public static void resetTuning() {
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putInt(PREF_OPACITY, DEFAULT_OPACITY);
            ConfigPreferences.putInt(PREF_BLUR, DEFAULT_BLUR);
            ConfigPreferences.putInt(PREF_INTENSITY, DEFAULT_INTENSITY);
            ConfigPreferences.putInt(PREF_THICKNESS, DEFAULT_THICKNESS);
            ConfigPreferences.putInt(PREF_REFRACT_INDEX, DEFAULT_REFRACT_INDEX);
            ConfigPreferences.putInt(PREF_CHROMATIC, DEFAULT_CHROMATIC);
            ConfigPreferences.putInt(PREF_RIM, DEFAULT_RIM);
            ConfigPreferences.putInt(PREF_BUBBLE_OPACITY, DEFAULT_BUBBLE_OPACITY);
            ConfigPreferences.putBoolean(PREF_EXPAND_ALL, false);
            ConfigPreferences.putBoolean(PREF_HEADER_GLASS, false);
        }
        bumpAndRefresh();
    }

    public static int detectActivePreset() {
        TuningSnapshot s = getSnapshot();
        return detectActivePreset(
                s.opacity, s.blur, s.intensity, s.thickness,
                s.refractIndex, s.chromatic, s.rim, s.bubbleOpacity);
    }

    public static boolean isDefaultTuning() {
        return getSnapshot().defaultTuning;
    }

    public static void reloadFromPrefs() {
        cachedSnapshot = null;
        if (isSupported()) {
            bumpAndRefresh();
        }
    }

    private static void bumpAndRefresh() {
        configGeneration++;
        refreshAll();
    }

    // --- Support & lifecycle ---

    public static boolean isSupported() {
        if (Build.VERSION.SDK_INT < 33) {
            return false;
        }
        Class<?> liteModeCls = ClassLoad.getClass(ClassNames.LITE_MODE, Utils.classLoader, false);
        if (liteModeCls == null) {
            return false;
        }
        if (ClassLoad.getClass(ClassNames.GLASS_ENGINE, Utils.classLoader, false) != null) {
            return true;
        }
        return hasLiquidGlassConstant(liteModeCls);
    }

    private static boolean hasLiquidGlassConstant(Class<?> liteModeCls) {
        try {
            for (Field f : liteModeCls.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                    f.setAccessible(true);
                    if (f.getInt(null) == FLAG_LIQUID_GLASS) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static void init() {
        cachedSnapshot = readSnapshotFromPrefs();
        if (!loaded) {
            loaded = true;
            installHooks();
        }
        refreshAll();
    }

    public static void onLaunchActivityResumed(Activity act) {
        if (!loaded || act == null) return;
        try {
            int gen = configGeneration;
            Integer last = lastResumedActivityGen == 0 ? null : lastResumedActivityGen;
            if (!shouldRefreshOnResume(getSnapshot().hasActiveOverride, last, gen)) {
                return;
            }
            if (startupRefreshedGen == 0) {
                gen = ++configGeneration;
                startupRefreshedGen = gen;
            }
            lastResumedActivityGen = gen;
            refreshAll(act);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void installHooks() {
        try {
            String hookedLiteMode = hookLiteMode();
            String hookedCanBlurChat = hookSharedConfig();
            String hookedBlurProvider = hookBlurProviderEnabled();
            String hookedBlurNodes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? hookBlurNodes() : null;
            boolean hookedShader = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && hookRuntimeShaderCtor();
            String hookedEffect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ? hookLiquidGlassEffect() : null;
            String hookedBbd = hookBlurredBackgroundDrawable();
            String hookedHeaderGlass = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? hookDialogsHeaderGlass() : null;
            String hookedBubble = hookMessageDrawable();
            int hookedFragments = hookFragmentResumes();

            Logger.w("LiquidGlass: hooks mode=" + getMode()
                    + " liteMode=" + hookedLiteMode
                    + " canBlurChat=" + hookedCanBlurChat
                    + " blurProvider=" + hookedBlurProvider
                    + " blurNodes=" + hookedBlurNodes
                    + " shader=" + hookedShader
                    + " effect=" + hookedEffect
                    + " bbd=" + hookedBbd
                    + " headerGlass=" + hookedHeaderGlass
                    + " bubble=" + hookedBubble
                    + " fragments=" + hookedFragments);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static int hookFragmentResumes() {
        String bfResume = Obfuscate.getMethodName("BaseFragment", "onResume");
        String[] targets = {
                ClassNames.MAIN_TABS_ACTIVITY,
                ClassNames.DIALOGS_ACTIVITY,
                ClassNames.BASE_FRAGMENT
        };
        List<Method> hooked = new ArrayList<>();
        for (String clsName : targets) {
            Class<?> cls = ClassLoad.getClass(clsName, Utils.classLoader, false);
            if (cls == null) continue;
            Method resumeM = ReflectHelper.findMethodInHierarchy(cls, bfResume);
            if (resumeM == null && !"onResume".equals(bfResume)) {
                resumeM = ReflectHelper.findMethodInHierarchy(cls, "onResume");
            }
            if (resumeM == null || Modifier.isStatic(resumeM.getModifiers()) || hooked.contains(resumeM)) {
                continue;
            }
            hooked.add(resumeM);
            resumeM.setAccessible(true);
            HMethod.hookMethod(resumeM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    onFragmentResumed(param.thisObject);
                }
            });
        }
        return hooked.size();
    }

    private static void onFragmentResumed(Object fragment) {
        if (!loaded || fragment == null) return;
        try {
            int gen = configGeneration;
            Integer last = FRAGMENT_APPLIED_GEN.get(fragment);
            if (!shouldRefreshOnResume(getSnapshot().hasActiveOverride, last, gen)) {
                return;
            }
            if (startupRefreshedGen == 0) {
                gen = ++configGeneration;
                startupRefreshedGen = gen;
            }
            FRAGMENT_APPLIED_GEN.put(fragment, gen);
            lastResumedActivityGen = gen;
            refreshAll(Utils.getCurrentActivity());
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String hookLiteMode() {
        Class<?> liteModeCls = ClassLoad.getClass(ClassNames.LITE_MODE, Utils.classLoader, false);
        if (liteModeCls == null) return null;
        Method isEnabledMethod = findStaticMethod(
                liteModeCls,
                Obfuscate.getMethodName("LiteMode", "isEnabled"),
                "isEnabled",
                int.class);
        if (isEnabledMethod == null) {
            Logger.w("LiquidGlass: LiteMode.isEnabled not found");
            return null;
        }
        isEnabledMethod.setAccessible(true);
        HMethod.hookMethod(isEnabledMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) {
                    return;
                }
                Boolean override = resolveFlagOverride(getMode(), (Integer) param.args[0]);
                if (override != null) {
                    param.setResult(override);
                }
            }
        });
        return liteModeCls.getName() + "#" + isEnabledMethod.getName();
    }

    private static String hookSharedConfig() {
        Class<?> sharedConfigCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
        if (sharedConfigCls == null) return null;
        Method canBlurChatMethod = findStaticMethod(
                sharedConfigCls,
                Obfuscate.getMethodName("SharedConfig", "canBlurChat"),
                "canBlurChat");
        if (canBlurChatMethod == null) {
            Logger.w("LiquidGlass: SharedConfig.canBlurChat not found");
            return null;
        }
        canBlurChatMethod.setAccessible(true);
        HMethod.hookMethod(canBlurChatMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                Boolean override = resolveCanBlurChatOverride(getMode());
                if (override != null) {
                    param.setResult(override);
                }
            }
        });
        return sharedConfigCls.getName() + "#" + canBlurChatMethod.getName();
    }

    private static String hookBlurProviderEnabled() {
        Class<?> providerCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_PROVIDER_IMPL, Utils.classLoader, false);
        if (providerCls == null) return null;
        String resolvedName = Obfuscate.getMethodName("BlurredBackgroundProviderImpl", "checkBlurEnabled");
        Method target = findStaticProviderBlurCheckMethod(providerCls, resolvedName);
        if (target == null && !"checkBlurEnabled".equals(resolvedName)) {
            target = findStaticProviderBlurCheckMethod(providerCls, "checkBlurEnabled");
        }
        if (target == null) return null;
        target.setAccessible(true);
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                Boolean override = resolveCanBlurChatOverride(getMode());
                if (override != null) {
                    param.setResult(override);
                }
            }
        });
        return providerCls.getName() + "#" + target.getName();
    }

    private static Method findStaticProviderBlurCheckMethod(Class<?> cls, String name) {
        if (cls == null || name == null) return null;
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || !name.equals(m.getName())) continue;
            if (m.getReturnType() != boolean.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 2 && pt[0] == int.class && !pt[1].isPrimitive()) {
                return m;
            }
        }
        return null;
    }

    private static boolean isBlurScalingActive(TuningSnapshot snap) {
        return snap.mode != MODE_OFF && snap.mode != MODE_NO_BLUR && snap.blur != DEFAULT_BLUR;
    }

    private static boolean isInGlassBlurSetup() {
        Integer depth = IN_GLASS_BLUR_SETUP.get();
        return depth != null && depth > 0;
    }

    private static boolean isInBbdRecord() {
        Integer depth = IN_BBD_RECORD_DEPTH.get();
        return depth != null && depth > 0;
    }

    private static void adjustThreadDepth(ThreadLocal<Integer> tl, int delta) {
        Integer cur = tl.get();
        int next = (cur == null ? 0 : cur) + delta;
        if (next <= 0) {
            tl.remove();
        } else {
            tl.set(next);
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private static String hookBlurNodes() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null;
        List<String> hookedParts = new ArrayList<>();

        Method[] drnMethods = hookRenderNodeBlurPair(
                ClassNames.DOWNSCALED_RENDER_NODE,
                Obfuscate.getMethodName("DownscaleScrollableNoiseSuppressor$DownscaledRenderNode", "setPrimaryEffectBlur"),
                "setPrimaryEffectBlur",
                Obfuscate.getMethodName("DownscaleScrollableNoiseSuppressor$DownscaledRenderNode", "setPrimaryEffectBlur2"),
                "setPrimaryEffectBlur",
                LIVE_DOWNSCALED_NODES);
        if (drnMethods != null) {
            cachedDownscaledM1 = drnMethods[0];
            cachedDownscaledM2 = drnMethods[1];
            hookedParts.add("drn");
        }

        Method[] gsrnMethods = hookRenderNodeBlurPair(
                ClassNames.GLASS_SOURCE_RENDER_NODE,
                Obfuscate.getMethodName("GlassSourceRenderNode", "setBlur"),
                "setBlur",
                Obfuscate.getMethodName("GlassSourceRenderNode", "setBlur2"),
                "setBlur",
                LIVE_GLASS_SOURCE_NODES);
        if (gsrnMethods != null) {
            cachedGlassNodeM1 = gsrnMethods[0];
            cachedGlassNodeM2 = gsrnMethods[1];
            hookedParts.add("gsrn");
        }

        String posHook = hookCapturePositionBlur();
        if (posHook != null) {
            hookedParts.add(posHook);
        }

        return hookedParts.isEmpty() ? null : String.join(",", hookedParts);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private static Method[] hookRenderNodeBlurPair(
            String className,
            String m1Resolved,
            String m1Fallback,
            String m2Resolved,
            String m2Fallback,
            Map<Object, BlurNodeRecord> liveMap) {
        Class<?> cls = ClassLoad.getClass(className, Utils.classLoader, false);
        if (cls == null) return null;

        Method m1 = findInstanceMethod(cls, m1Resolved, m1Fallback, float.class);
        Method m2 = findInstanceMethod(cls, m2Resolved, m2Fallback, float.class, RenderEffect.class);
        if (m1 == null && m2 == null) return null;

        if (m1 != null) {
            m1.setAccessible(true);
            HMethod.hookMethod(m1, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.thisObject == null || param.args == null || param.args.length < 1
                            || !(param.args[0] instanceof Float)) {
                        return;
                    }
                    float orig = (Float) param.args[0];
                    if (!Boolean.TRUE.equals(IN_REAPPLY_BLUR.get())) {
                        liveMap.put(param.thisObject, new BlurNodeRecord(orig, null, false));
                    }
                    TuningSnapshot snap = getSnapshot();
                    if (isBlurScalingActive(snap)) {
                        param.args[0] = computeBlurRadius(orig, snap.blur);
                    }
                }
            });
        }
        if (m2 != null) {
            m2.setAccessible(true);
            HMethod.hookMethod(m2, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.thisObject == null || param.args == null || param.args.length < 2
                            || !(param.args[0] instanceof Float)) {
                        return;
                    }
                    float orig = (Float) param.args[0];
                    Object second = param.args[1];
                    if (!Boolean.TRUE.equals(IN_REAPPLY_BLUR.get())) {
                        liveMap.put(param.thisObject, new BlurNodeRecord(orig, second, true));
                    }
                    TuningSnapshot snap = getSnapshot();
                    if (isBlurScalingActive(snap)) {
                        param.args[0] = computeBlurRadius(orig, snap.blur);
                    }
                }
            });
        }
        return new Method[]{m1, m2};
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private static String hookCapturePositionBlur() {
        Class<?> posCls = ClassLoad.getClass(ClassNames.GLASS_CAPTURE_POSITION, Utils.classLoader, false);
        if (posCls == null) return null;

        Method setDownsamples = findInstanceMethod(
                posCls,
                Obfuscate.getMethodName("GlassCaptureSourceCanvas$Position", "setDownsamples"),
                "setDownsamples",
                int.class, int.class, int.class);
        if (setDownsamples == null) return null;

        Field glassDsF = resolveNumericField(
                posCls,
                Obfuscate.getFieldName("GlassCaptureSourceCanvas$Position", "glassDownsample"),
                "glassDownsample",
                true);
        Field frostedDsF = resolveNumericField(
                posCls,
                Obfuscate.getFieldName("GlassCaptureSourceCanvas$Position", "frostedGlassDownsample"),
                "frostedGlassDownsample",
                true);
        if (glassDsF == null || frostedDsF == null) return null;

        Method createBlur = ReflectHelper.findMethodExactIfExists(
                RenderEffect.class, "createBlurEffect", float.class, float.class, Shader.TileMode.class);
        if (createBlur == null) return null;

        setDownsamples.setAccessible(true);
        cachedCaptureSetDownsamples = setDownsamples;
        cachedCaptureGlassDownsampleField = glassDsF;
        cachedCaptureFrostedDownsampleField = frostedDsF;

        HMethod.hookMethod(setDownsamples, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!Boolean.TRUE.equals(IN_REAPPLY_BLUR.get())
                        && param.thisObject != null
                        && param.args != null && param.args.length >= 3
                        && param.args[0] instanceof Integer
                        && param.args[1] instanceof Integer
                        && param.args[2] instanceof Integer) {
                    LIVE_CAPTURE_POSITIONS.put(param.thisObject, new int[]{
                            (Integer) param.args[0],
                            (Integer) param.args[1],
                            (Integer) param.args[2]
                    });
                }
                adjustThreadDepth(IN_GLASS_BLUR_SETUP, 1);
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                adjustThreadDepth(IN_GLASS_BLUR_SETUP, -1);
            }
        });

        HMethod.hookMethod(createBlur, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isInGlassBlurSetup() || param.args == null || param.args.length < 2) {
                    return;
                }
                TuningSnapshot snap = getSnapshot();
                if (!isBlurScalingActive(snap)) return;
                if (param.args[0] instanceof Float) {
                    param.args[0] = computeBlurRadius((Float) param.args[0], snap.blur);
                }
                if (param.args[1] instanceof Float) {
                    param.args[1] = computeBlurRadius((Float) param.args[1], snap.blur);
                }
            }
        });

        return "pos";
    }

    private static Field resolveNumericField(
            Class<?> cls, String resolvedName, String fallbackName, boolean allowNarrowInt) {
        if (cls == null) return null;
        Field f = ReflectHelper.findFieldIfExists(cls, resolvedName);
        if (f == null && fallbackName != null && !fallbackName.equals(resolvedName)) {
            f = ReflectHelper.findFieldIfExists(cls, fallbackName);
        }
        if (f == null || Modifier.isStatic(f.getModifiers())) {
            return null;
        }
        Class<?> ft = f.getType();
        boolean okType = ft == int.class || (allowNarrowInt && (ft == byte.class || ft == short.class));
        if (!okType) {
            return null;
        }
        f.setAccessible(true);
        return f;
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static boolean hookRuntimeShaderCtor() {
        if (Build.VERSION.SDK_INT < 33) return false;
        try {
            Constructor<RuntimeShader> ctor = RuntimeShader.class.getDeclaredConstructor(String.class);
            ctor.setAccessible(true);
            HMethod.hookConstructor(ctor, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(IN_SHADER_VALIDATION.get()) || shaderPatchSupport < 0) {
                        return;
                    }
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof String)) {
                        return;
                    }
                    String patched = patchAgslShader((String) param.args[0]);
                    if (patched == null) {
                        return;
                    }
                    if (shaderPatchSupport == 0) {
                        IN_SHADER_VALIDATION.set(Boolean.TRUE);
                        try {
                            new RuntimeShader(patched);
                            shaderPatchSupport = 1;
                        } catch (Throwable t) {
                            shaderPatchSupport = -1;
                            Logger.w("LiquidGlass: AGSL chromatic patch rejected by device: " + t.getMessage());
                        } finally {
                            IN_SHADER_VALIDATION.remove();
                        }
                    }
                    if (shaderPatchSupport == 1) {
                        param.args[0] = patched;
                        param.setObjectExtra("lgJustPatchedShader", Boolean.TRUE);
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!Boolean.TRUE.equals(param.getObjectExtra("lgJustPatchedShader"))) {
                        return;
                    }
                    if (param.thisObject instanceof RuntimeShader && !param.hasThrowable()) {
                        RuntimeShader shader = (RuntimeShader) param.thisObject;
                        PATCHED_SHADERS.put(shader, Boolean.TRUE);
                        TuningSnapshot snap = getSnapshot();
                        try {
                            shader.setFloatUniform("chromatic", snap.chromatic / 100f);
                            shader.setFloatUniform("rim", snap.rim / 100f);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            Logger.w("LiquidGlass: failed to hook RuntimeShader ctor: " + t.getMessage());
            return false;
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static String hookLiquidGlassEffect() {
        if (Build.VERSION.SDK_INT < 33) return null;
        Class<?> lgeCls = ClassLoad.getClass(ClassNames.LIQUID_GLASS_EFFECT, Utils.classLoader, false);
        if (lgeCls == null) return null;

        String updateName = Obfuscate.getMethodName("LiquidGlassEffect", "update");
        Method updateMethod = findInstanceMethod(
                lgeCls, updateName, "update",
                float.class, float.class, float.class, float.class,
                float.class, float.class, float.class, float.class,
                float.class, float.class, float.class, int.class,
                float.class, float.class, int.class);
        if (updateMethod == null) {
            Logger.w("LiquidGlass: LiquidGlassEffect.update not found on " + lgeCls.getName());
            return null;
        }

        Field effectPoolField = null;
        Field effectField = null;
        Field uniqueBoolField = null;
        int boolFieldCount = 0;
        List<Field> shaderFields = new ArrayList<>();
        for (Field f : lgeCls.getDeclaredFields()) {
            f.setAccessible(true);
            Class<?> ft = f.getType();
            if (ft == RenderEffect[].class) {
                effectPoolField = f;
            } else if (ft == RenderEffect.class) {
                effectField = f;
            } else if (ft == RuntimeShader.class) {
                shaderFields.add(f);
            } else if (!Modifier.isStatic(f.getModifiers()) && ft == boolean.class) {
                uniqueBoolField = f;
                boolFieldCount++;
            }
        }
        final Field poolF = effectPoolField;
        final Field effectF = effectField;
        final Field arrowChangedF = (boolFieldCount == 1) ? uniqueBoolField : null;
        final List<Field> sFields = shaderFields;

        updateMethod.setAccessible(true);
        HMethod.hookMethod(updateMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length < 12) return;
                TuningSnapshot snap = getSnapshot();
                int mode = snap.mode;
                if (mode != MODE_OFF && mode != MODE_NO_BLUR) {
                    if (param.args[0] instanceof Float && param.args[1] instanceof Float
                            && param.args[8] instanceof Float) {
                        param.args[8] = computeThickness(
                                (Float) param.args[8],
                                (Float) param.args[0],
                                (Float) param.args[1],
                                snap.thickness);
                    }
                    if (param.args[9] instanceof Float) {
                        param.args[9] = computeIntensity((Float) param.args[9], snap.intensity);
                    }
                    if (param.args[10] instanceof Float) {
                        param.args[10] = computeRefractIndex((Float) param.args[10], snap.refractIndex);
                    }
                    if (param.args[11] instanceof Integer && (!bbdOpacityHooked || !isInBbdRecord())) {
                        param.args[11] = scaleTranslucentColorAlpha((Integer) param.args[11], snap.opacity);
                    }
                }

                Object target = param.thisObject;
                if (target != null) {
                    int gen = configGeneration;
                    Integer lastGen = EFFECT_APPLIED_GEN.get(target);
                    if (lastGen == null || lastGen != gen) {
                        EFFECT_APPLIED_GEN.put(target, gen);
                        try {
                            if (arrowChangedF != null) {
                                arrowChangedF.setBoolean(target, true);
                            }
                            if (poolF != null) {
                                Object poolObj = poolF.get(target);
                                if (poolObj instanceof RenderEffect[]) {
                                    Arrays.fill((RenderEffect[]) poolObj, null);
                                }
                            }
                            if (effectF != null) effectF.set(target, null);
                            float chrom = snap.chromatic / 100f;
                            float rimVal = snap.rim / 100f;
                            for (Field sf : sFields) {
                                Object shaderObj = sf.get(target);
                                if (shaderObj instanceof RuntimeShader && PATCHED_SHADERS.containsKey(shaderObj)) {
                                    RuntimeShader shader = (RuntimeShader) shaderObj;
                                    shader.setFloatUniform("chromatic", chrom);
                                    shader.setFloatUniform("rim", rimVal);
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        });
        return lgeCls.getName() + "#" + updateMethod.getName();
    }

    private static String hookBlurredBackgroundDrawable() {
        Class<?> bbdCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_DRAWABLE, Utils.classLoader, false);
        if (bbdCls == null) return null;

        String resolveImplName = Obfuscate.getMethodName("BlurredBackgroundDrawable", "resolveImpl");
        Method resolveImplMethod = findInstanceMethod(bbdCls, resolveImplName, "resolveImpl");
        String allowedFieldName = Obfuscate.getFieldName("BlurredBackgroundDrawable", "liquidGlassEffectAllowed");
        Field allowedField = ReflectHelper.findFieldIfExists(bbdCls, allowedFieldName);
        if (allowedField == null && !"liquidGlassEffectAllowed".equals(allowedFieldName)) {
            allowedField = ReflectHelper.findFieldIfExists(bbdCls, "liquidGlassEffectAllowed");
        }
        if (resolveImplMethod == null || allowedField == null || allowedField.getType() != boolean.class) {
            Logger.w("LiquidGlass: BlurredBackgroundDrawable symbols missing on " + bbdCls.getName());
            return null;
        }
        String implInvName = Obfuscate.getFieldName("BlurredBackgroundDrawable", "implInvalidated");
        Field implInvField = ReflectHelper.findFieldIfExists(bbdCls, implInvName);
        if (implInvField == null && !"implInvalidated".equals(implInvName)) {
            implInvField = ReflectHelper.findFieldIfExists(bbdCls, "implInvalidated");
        }
        if (implInvField != null && (Modifier.isStatic(implInvField.getModifiers()) || implInvField.getType() != boolean.class)) {
            implInvField = null;
        }
        if (implInvField != null) {
            implInvField.setAccessible(true);
        }

        Class<?> bbdImplCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_DRAWABLE_IMPL, Utils.classLoader, false);
        Field implDirtyField = null;
        if (bbdImplCls != null) {
            String implDirtyName = Obfuscate.getFieldName("BlurredBackgroundDrawable$ImplRenderNode", "invalidated");
            implDirtyField = ReflectHelper.findFieldIfExists(bbdImplCls, implDirtyName);
            if (implDirtyField == null && !"invalidated".equals(implDirtyName)) {
                implDirtyField = ReflectHelper.findFieldIfExists(bbdImplCls, "invalidated");
            }
            if (implDirtyField != null && (Modifier.isStatic(implDirtyField.getModifiers()) || implDirtyField.getType() != boolean.class)) {
                implDirtyField = null;
            }
            if (implDirtyField != null) {
                implDirtyField.setAccessible(true);
            }
            Method recordMethod = findInstanceMethod(
                    bbdImplCls,
                    Obfuscate.getMethodName("BlurredBackgroundDrawable$ImplRenderNode", "record"),
                    "record");
            if (recordMethod != null) {
                recordMethod.setAccessible(true);
                HMethod.hookMethod(recordMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        adjustThreadDepth(IN_BBD_RECORD_DEPTH, 1);
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        adjustThreadDepth(IN_BBD_RECORD_DEPTH, -1);
                    }
                });
            }
        }

        Field bgField = resolveNumericField(
                bbdCls,
                Obfuscate.getFieldName("BlurredBackgroundDrawable", "backgroundColor"),
                "backgroundColor",
                false);
        Method updateColorsMethod = findInstanceMethod(
                bbdCls,
                Obfuscate.getMethodName("BlurredBackgroundDrawable", "updateColors"),
                "updateColors");

        resolveImplMethod.setAccessible(true);
        allowedField.setAccessible(true);
        final Field fAllowed = allowedField;
        final Field fImplInvalidated = implInvField;
        final Class<?> bbdImplClsFinal = bbdImplCls;
        final Field fImplDirty = implDirtyField;
        final Field fBg = bgField;
        bbdOpacityHooked = (fBg != null);

        if (fBg != null && updateColorsMethod != null) {
            updateColorsMethod.setAccessible(true);
            HMethod.hookMethod(updateColorsMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    Object target = param.thisObject;
                    if (target == null) return;
                    try {
                        TuningSnapshot snap = getSnapshot();
                        if (syncBbdBackgroundColor(target, fBg, snap) && fImplInvalidated != null) {
                            fImplInvalidated.setBoolean(target, true);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        HMethod.hookMethod(resolveImplMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                Object target = param.thisObject;
                if (target == null) return;
                try {
                    Boolean orig = BBD_ORIG_ALLOWED.get(target);
                    boolean currentVal = fAllowed.getBoolean(target);
                    if (orig == null) {
                        orig = currentVal;
                        BBD_ORIG_ALLOWED.put(target, orig);
                    }
                    TuningSnapshot snap = getSnapshot();
                    int mode = snap.mode;
                    boolean forceExpand = snap.expandAll && mode != MODE_OFF && mode != MODE_NO_BLUR;
                    boolean desired = forceExpand || orig;
                    boolean allowedChanged = currentVal != desired;
                    if (allowedChanged) {
                        fAllowed.setBoolean(target, desired);
                    }

                    boolean bgChanged = fBg != null && syncBbdBackgroundColor(target, fBg, snap);

                    int gen = configGeneration;
                    Integer lastGen = BBD_APPLIED_GEN.get(target);
                    boolean genChanged = lastGen == null || lastGen != gen;
                    if (genChanged || allowedChanged || bgChanged) {
                        BBD_APPLIED_GEN.put(target, gen);
                        if (fImplInvalidated != null) {
                            fImplInvalidated.setBoolean(target, true);
                        }
                        param.setObjectExtra("lgNeedsImplInvalidate", Boolean.TRUE);
                    }
                } catch (Throwable ignored) {
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!Boolean.TRUE.equals(param.getObjectExtra("lgNeedsImplInvalidate"))) {
                    return;
                }
                try {
                    Object implObj = param.getResult();
                    if (implObj != null && fImplDirty != null
                            && bbdImplClsFinal != null && bbdImplClsFinal.isInstance(implObj)) {
                        fImplDirty.setBoolean(implObj, true);
                    }
                } catch (Throwable ignored) {
                }
            }
        });
        return bbdCls.getName() + "#" + resolveImplMethod.getName()
                + "(" + allowedField.getName()
                + ",bg=" + (fBg != null ? fBg.getName() : "null")
                + ",inv=" + (fImplInvalidated != null ? fImplInvalidated.getName() : "null")
                + ",implDirty=" + (fImplDirty != null ? fImplDirty.getName() : "null") + ")";
    }

    private static boolean syncBbdBackgroundColor(Object target, Field bgField, TuningSnapshot snap)
            throws IllegalAccessException {
        int cur = bgField.getInt(target);
        Integer lastApplied = BBD_APPLIED_BG.get(target);
        Integer orig = BBD_ORIG_BG.get(target);
        if (orig == null || lastApplied == null || cur != lastApplied) {
            orig = cur;
            BBD_ORIG_BG.put(target, orig);
        }
        boolean active = snap.mode != MODE_OFF && snap.mode != MODE_NO_BLUR;
        int desired = active ? scaleTranslucentColorAlpha(orig, snap.opacity) : orig;
        BBD_APPLIED_BG.put(target, desired);
        if (cur != desired) {
            bgField.setInt(target, desired);
            return true;
        }
        return false;
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private static String hookDialogsHeaderGlass() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null;
        Class<?> cvCls = ClassLoad.getClass(ClassNames.DIALOGS_CONTENT_VIEW, Utils.classLoader, false);
        Class<?> daCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        Class<?> srcCls = ClassLoad.getClass(ClassNames.GLASS_SOURCE_RENDER_NODE, Utils.classLoader, false);
        if (cvCls == null || daCls == null || srcCls == null) return null;

        Method drawBlurMethod = findDialogsDrawBlurRectMethod(
                cvCls, Obfuscate.getMethodName("DialogsActivity$ContentView", "drawBlurRect"));
        if (drawBlurMethod == null) return null;

        String daFieldName = Obfuscate.getFieldName("DialogsActivity$ContentView", "this$0");
        Field daField = ReflectHelper.findFieldIfExists(cvCls, daFieldName);
        if (daField == null || !daCls.isAssignableFrom(daField.getType())) {
            for (Field f : cvCls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && daCls.isAssignableFrom(f.getType())) {
                    daField = f;
                    break;
                }
            }
        }
        if (daField == null) return null;
        daField.setAccessible(true);

        String glassFieldName = Obfuscate.getFieldName("DialogsActivity", "iBlur3SourceGlass");
        Field glassField = ReflectHelper.findFieldIfExists(daCls, glassFieldName);
        if (glassField == null && !"iBlur3SourceGlass".equals(glassFieldName)) {
            glassField = ReflectHelper.findFieldIfExists(daCls, "iBlur3SourceGlass");
        }
        if (glassField == null || !srcCls.isAssignableFrom(glassField.getType())) return null;
        glassField.setAccessible(true);

        Method srcDrawMethod = findInstanceMethod(
                srcCls, Obfuscate.getMethodName("GlassSourceRenderNode", "draw"), "draw",
                Canvas.class, float.class, float.class, float.class, float.class);
        boolean canvasFirst = true;
        if (srcDrawMethod == null) {
            srcDrawMethod = findInstanceMethod(
                    srcCls, Obfuscate.getMethodName("GlassSourceRenderNode", "draw"), "draw",
                    float.class, float.class, float.class, float.class, Canvas.class);
            canvasFirst = false;
        }
        if (srcDrawMethod == null) return null;
        srcDrawMethod.setAccessible(true);

        Class<?> sharedConfigCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
        final Method canBlurChatMethod = findStaticMethod(
                sharedConfigCls, Obfuscate.getMethodName("SharedConfig", "canBlurChat"), "canBlurChat");
        if (canBlurChatMethod != null) {
            canBlurChatMethod.setAccessible(true);
        }

        Class<?> bfCls = ClassLoad.getClass(ClassNames.BASE_FRAGMENT, Utils.classLoader, false);
        Class<?> abCls = ClassLoad.getClass("org.telegram.ui.ActionBar.ActionBar", Utils.classLoader, false);
        Field abF = ReflectHelper.findFieldIfExists(bfCls, Obfuscate.getFieldName("BaseFragment", "actionBar"));
        if (abF == null && bfCls != null) abF = ReflectHelper.findFieldIfExists(bfCls, "actionBar");
        if (abF != null) abF.setAccessible(true);
        Field amF = ReflectHelper.findFieldIfExists(abCls, Obfuscate.getFieldName("ActionBar", "actionMode"));
        if (amF == null && abCls != null) amF = ReflectHelper.findFieldIfExists(abCls, "actionMode");
        if (amF != null) amF.setAccessible(true);

        final Field fDa = daField;
        final Field fGlass = glassField;
        final Method fSrcDraw = srcDrawMethod;
        final boolean fCanvasFirst = canvasFirst;
        final Field fAb = abF;
        final Field fAm = amF;
        final boolean isFiveArg = drawBlurMethod.getParameterTypes().length == 5;
        final Paint featherPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        featherPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        final float[] cachedFeatherSpan = new float[]{-1f, -1f};

        drawBlurMethod.setAccessible(true);
        HMethod.hookMethod(drawBlurMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                TuningSnapshot snap = getSnapshot();
                if (!snap.headerGlass || snap.mode == MODE_OFF || snap.mode == MODE_NO_BLUR) {
                    return;
                }
                if (param.thisObject == null || param.args == null || param.args.length < 4) {
                    return;
                }
                if (isFiveArg && !Boolean.TRUE.equals(param.args[4])) {
                    return;
                }
                if (!(param.args[0] instanceof Canvas)
                        || !(param.args[1] instanceof Float)
                        || !(param.args[2] instanceof Rect)
                        || !(param.args[3] instanceof Paint)) {
                    return;
                }
                Canvas canvas = (Canvas) param.args[0];
                float y = (Float) param.args[1];
                Rect rectTmp = (Rect) param.args[2];
                Paint scrimPaint = (Paint) param.args[3];
                if (!canvas.isHardwareAccelerated() || rectTmp.isEmpty()) {
                    return;
                }
                if (snap.mode == MODE_DEFAULT && canBlurChatMethod != null) {
                    try {
                        if (!Boolean.TRUE.equals(canBlurChatMethod.invoke(null))) {
                            return;
                        }
                    } catch (Throwable ignored) {
                    }
                }

                int preSaveCount = canvas.getSaveCount();
                try {
                    Object da = fDa.get(param.thisObject);
                    if (da == null) return;
                    Object clearGlass = fGlass.get(da);
                    if (clearGlass == null) return;

                    boolean covered = isDialogsActionBarCovered(da, fAb, fAm);
                    int scrimColor = scrimPaint.getColor();
                    int lum = (Color.red(scrimColor) * 299
                            + Color.green(scrimColor) * 587
                            + Color.blue(scrimColor) * 114);
                    boolean isDark = lum < 128000;
                    int blurAlpha = computeHeaderScrimAlpha(snap.opacity, isDark, covered);

                    float density = (param.thisObject instanceof View)
                            ? ((View) param.thisObject).getResources().getDisplayMetrics().density
                            : 3f;
                    float featherH = (!covered && rectTmp.height() > 24f * density)
                            ? Math.min(18f * density, rectTmp.height() / 3f)
                            : 0f;

                    int saveLayer = -1;
                    if (featherH > 1f) {
                        saveLayer = canvas.saveLayer(
                                rectTmp.left, rectTmp.top, rectTmp.right, rectTmp.bottom, null);
                    }

                    canvas.save();
                    canvas.clipRect(rectTmp);
                    canvas.translate(0f, -y);
                    float l = rectTmp.left;
                    float t = rectTmp.top + y;
                    float r = rectTmp.right;
                    float b = rectTmp.bottom + y;
                    if (fCanvasFirst) {
                        fSrcDraw.invoke(clearGlass, canvas, l, t, r, b);
                    } else {
                        fSrcDraw.invoke(clearGlass, l, t, r, b, canvas);
                    }
                    canvas.restore();

                    int origAlpha = scrimPaint.getAlpha();
                    try {
                        scrimPaint.setAlpha(blurAlpha);
                        canvas.drawRect(rectTmp, scrimPaint);
                    } finally {
                        scrimPaint.setAlpha(origAlpha);
                    }

                    if (saveLayer != -1) {
                        float fStart = rectTmp.bottom - featherH;
                        float fEnd = rectTmp.bottom;
                        if (cachedFeatherSpan[0] != fStart || cachedFeatherSpan[1] != fEnd) {
                            cachedFeatherSpan[0] = fStart;
                            cachedFeatherSpan[1] = fEnd;
                            featherPaint.setShader(new LinearGradient(
                                    0f, fStart, 0f, fEnd,
                                    0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                        }
                        canvas.drawRect(rectTmp.left, fStart, rectTmp.right, fEnd, featherPaint);
                        canvas.restoreToCount(saveLayer);
                    }

                    param.setResult(null);
                } catch (Throwable ignored) {
                    if (canvas.getSaveCount() > preSaveCount) {
                        canvas.restoreToCount(preSaveCount);
                    }
                }
            }
        });
        return cvCls.getName() + "#" + drawBlurMethod.getName() + "(" + glassField.getName() + ")";
    }

    private static Method findDialogsDrawBlurRectMethod(Class<?> cvCls, String resolvedName) {
        Method fallback = null;
        for (Method m : cvCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if ((pt.length != 4 && pt.length != 5)
                    || pt[0] != Canvas.class || pt[1] != float.class
                    || pt[2] != Rect.class || pt[3] != Paint.class) {
                continue;
            }
            if (pt.length == 5 && pt[4] != boolean.class) continue;
            if (m.getName().equals(resolvedName) || "drawBlurRect".equals(m.getName())) {
                return m;
            }
            if (fallback == null) fallback = m;
        }
        return fallback;
    }

    private static boolean isDialogsActionBarCovered(Object da, Field abField, Field amField) {
        if (da == null || abField == null) return false;
        try {
            Object ab = abField.get(da);
            if (!(ab instanceof ViewGroup)) return false;
            ViewGroup abGroup = (ViewGroup) ab;
            if (amField != null) {
                Object am = amField.get(abGroup);
                if (am instanceof View && ((View) am).getVisibility() == View.VISIBLE) {
                    return true;
                }
            }
            return hasVisibleEditText(abGroup);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean hasVisibleEditText(ViewGroup group) {
        for (int i = 0, n = group.getChildCount(); i < n; i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child instanceof EditText) return true;
            if (child instanceof ViewGroup && hasVisibleEditText((ViewGroup) child)) {
                return true;
            }
        }
        return false;
    }

    private static String hookMessageDrawable() {
        return MessageBubblePipeline.registerBubblePaintModifier(() -> {
            TuningSnapshot snap = getSnapshot();
            int mode = snap.mode;
            if (mode == MODE_OFF || mode == MODE_NO_BLUR) {
                return DEFAULT_BUBBLE_OPACITY;
            }
            return snap.bubbleOpacity;
        });
    }

    private static Method findStaticMethod(Class<?> cls, String resolvedName, String fallbackName, Class<?>... params) {
        if (cls == null) return null;
        Method m = ReflectHelper.findMethodExactIfExists(cls, resolvedName, (Object[]) params);
        if (m == null && !fallbackName.equals(resolvedName)) {
            m = ReflectHelper.findMethodExactIfExists(cls, fallbackName, (Object[]) params);
        }
        return (m != null && Modifier.isStatic(m.getModifiers())) ? m : null;
    }

    private static Method findInstanceMethod(Class<?> cls, String resolvedName, String fallbackName, Class<?>... params) {
        if (cls == null) return null;
        Method m = ReflectHelper.findMethodExactIfExists(cls, resolvedName, (Object[]) params);
        if (m == null && !fallbackName.equals(resolvedName)) {
            m = ReflectHelper.findMethodExactIfExists(cls, fallbackName, (Object[]) params);
        }
        return (m != null && !Modifier.isStatic(m.getModifiers())) ? m : null;
    }

    private static void ensureGlassEngineSymbols() {
        if (glassEngineSymbolsChecked) return;
        Class<?> glassEngineCls = ClassLoad.getClass(ClassNames.GLASS_ENGINE, Utils.classLoader, false);
        if (glassEngineCls != null) {
            cachedGlassEngineGetSettings = findStaticMethod(
                    glassEngineCls,
                    Obfuscate.getMethodName("GlassEngine", "getCurrentGlassSettings"),
                    "getCurrentGlassSettings");
            if (cachedGlassEngineGetSettings != null) {
                cachedGlassEngineGetSettings.setAccessible(true);
            }
            String genFieldName = Obfuscate.getFieldName("GlassEngine", "glassSettingsGenerationId");
            Field genField = ReflectHelper.findFieldIfExists(glassEngineCls, genFieldName);
            if (genField == null && !"glassSettingsGenerationId".equals(genFieldName)) {
                genField = ReflectHelper.findFieldIfExists(glassEngineCls, "glassSettingsGenerationId");
            }
            if (genField != null && Modifier.isStatic(genField.getModifiers()) && genField.getType() == int.class) {
                genField.setAccessible(true);
                cachedGlassEngineGenField = genField;
            }
        }
        glassEngineSymbolsChecked = true;
    }

    private static void syncGlassEngineSettings() {
        try {
            ensureGlassEngineSymbols();
            if (cachedGlassEngineGetSettings != null) {
                cachedGlassEngineGetSettings.invoke(null);
            }
            // Bump glassSettingsGenerationId so BlurredBackgroundDrawable & GlassEngine re-record uniforms immediately.
            if (cachedGlassEngineGenField != null) {
                cachedGlassEngineGenField.setInt(null, cachedGlassEngineGenField.getInt(null) + 1);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void reapplyLiveBlurNodes() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        TuningSnapshot snap = getSnapshot();
        long key = (((long) snap.mode) << 32) | (snap.blur & 0xFFFFFFFFL);
        if (lastAppliedBlurKey == key) return;
        lastAppliedBlurKey = key;

        IN_REAPPLY_BLUR.set(Boolean.TRUE);
        try {
            reapplyBlurNodeMap(LIVE_DOWNSCALED_NODES, cachedDownscaledM1, cachedDownscaledM2);
            reapplyBlurNodeMap(LIVE_GLASS_SOURCE_NODES, cachedGlassNodeM1, cachedGlassNodeM2);

            Method setDs = cachedCaptureSetDownsamples;
            Field glassDsF = cachedCaptureGlassDownsampleField;
            Field frostedDsF = cachedCaptureFrostedDownsampleField;
            if (setDs != null && glassDsF != null && frostedDsF != null) {
                List<Map.Entry<Object, int[]>> snapshot;
                synchronized (LIVE_CAPTURE_POSITIONS) {
                    snapshot = new ArrayList<>(LIVE_CAPTURE_POSITIONS.entrySet());
                }
                for (Map.Entry<Object, int[]> entry : snapshot) {
                    Object pos = entry.getKey();
                    int[] args = entry.getValue();
                    if (pos == null || args == null || args.length < 3) continue;
                    try {
                        resetDownsampleField(glassDsF, pos);
                        resetDownsampleField(frostedDsF, pos);
                        setDs.invoke(pos, args[0], args[1], args[2]);
                    } catch (Throwable ignored) {
                    }
                }
            }
        } finally {
            IN_REAPPLY_BLUR.remove();
        }
    }

    private static void resetDownsampleField(Field field, Object target) throws IllegalAccessException {
        Class<?> ft = field.getType();
        if (ft == byte.class) {
            field.setByte(target, (byte) -1);
        } else if (ft == short.class) {
            field.setShort(target, (short) -1);
        } else {
            field.setInt(target, -1);
        }
    }

    private static void reapplyBlurNodeMap(
            Map<Object, BlurNodeRecord> map, Method m1, Method m2) {
        if (m1 == null && m2 == null) return;
        List<Map.Entry<Object, BlurNodeRecord>> snapshot;
        synchronized (map) {
            snapshot = new ArrayList<>(map.entrySet());
        }
        for (Map.Entry<Object, BlurNodeRecord> entry : snapshot) {
            Object node = entry.getKey();
            BlurNodeRecord rec = entry.getValue();
            if (node == null || rec == null) continue;
            try {
                if (rec.twoArg && m2 != null) {
                    m2.invoke(node, rec.origRadius, rec.origSecond);
                } else if (!rec.twoArg && m1 != null) {
                    m1.invoke(node, rec.origRadius);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public static void refreshAll() {
        cachedSnapshot = readSnapshotFromPrefs();
        refreshAll(null);
    }

    private static void refreshAll(Activity targetActivity) {
        synchronized (REFRESH_STATE_LOCK) {
            if (targetActivity != null) {
                pendingTargetActivityRef = new WeakReference<>(targetActivity);
            }
            if (!refreshScheduled.compareAndSet(false, true)) {
                return;
            }
        }
        MainThread.post(() -> {
            Activity target;
            synchronized (REFRESH_STATE_LOCK) {
                refreshScheduled.set(false);
                target = pendingTargetActivityRef != null ? pendingTargetActivityRef.get() : null;
                pendingTargetActivityRef = null;
            }
            syncGlassEngineSettings();
            reapplyLiveBlurNodes();

            try {
                Activity act = target != null ? target : Utils.getCurrentActivity();
                if (act != null && act.getWindow() != null) {
                    View decor = act.getWindow().getDecorView();
                    if (pendingDelayedRunnable != null && pendingDelayedDecorRef != null) {
                        View prevDecor = pendingDelayedDecorRef.get();
                        if (prevDecor != null) {
                            prevDecor.removeCallbacks(pendingDelayedRunnable);
                        }
                    }
                    invalidateTree(decor);
                    decor.post(() -> {
                        if (decor.isAttachedToWindow()) {
                            invalidateTree(decor);
                        }
                    });
                    Runnable delayed = () -> {
                        pendingDelayedDecorRef = null;
                        pendingDelayedRunnable = null;
                        if (decor.isAttachedToWindow()) {
                            syncGlassEngineSettings();
                            invalidateTree(decor);
                        }
                    };
                    pendingDelayedDecorRef = new WeakReference<>(decor);
                    pendingDelayedRunnable = delayed;
                    decor.postDelayed(delayed, 160L);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static void invalidateTree(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) return;
        view.invalidate();
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0, count = group.getChildCount(); i < count; i++) {
                invalidateTree(group.getChildAt(i));
            }
        }
    }
}
