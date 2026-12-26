package com.magiii.televipnext.features.ui.theming;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.RequiresApi;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;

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

    public static final int HEADER_STYLE_OFF = 0;
    public static final int HEADER_STYLE_PILLS = 1;
    public static final int HEADER_STYLE_BAR = 2;
    public static final int DEFAULT_HEADER_STYLE = HEADER_STYLE_OFF;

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
    private static final String PREF_HEADER_STYLE = "LiquidGlassHeaderStyleInt";

    private static final String[] TUNING_INT_PREF_KEYS = {
            PREF_OPACITY,
            PREF_BLUR,
            PREF_INTENSITY,
            PREF_THICKNESS,
            PREF_REFRACT_INDEX,
            PREF_CHROMATIC,
            PREF_RIM,
            PREF_BUBBLE_OPACITY
    };
    private static final int[][] PRESET_VALUES = {
            {PRESET_DEFAULT, DEFAULT_OPACITY, DEFAULT_BLUR, DEFAULT_INTENSITY, DEFAULT_THICKNESS,
                    DEFAULT_REFRACT_INDEX, DEFAULT_CHROMATIC, DEFAULT_RIM, DEFAULT_BUBBLE_OPACITY},
            {PRESET_IOS26, 55, 70, 120, 140, 165, 35, 55, 80},
            {PRESET_CRYSTAL, 40, 45, 155, 175, 200, 70, 80, 70},
            {PRESET_SUBTLE, 75, 85, 90, 115, 145, 15, 25, 90}
    };

    private static final String UNIFORM_FG = "uniform float4 foreground_color_premultiplied;";
    private static final String UNIFORM_CHROMATIC = "uniform float chromatic;";
    private static final String UNIFORM_RIM = "uniform float rim;";
    private static final String PLAIN_SDF_LINE = "half sdRaw = sdfRect(p, radius);";
    private static final String ARROW_SDF_LINE = "half sdRaw = sdShape(p);";
    private static final String INTERIOR_FAST_PATH =
            "\n  if (sdRaw <= -max(thickness, 2.0)) {\n"
                    + "    return srcOver(half4(foreground_color_premultiplied), img.eval(fragCoord));\n"
                    + "  }";
    private static final String SRCOVER_FLOAT_OUT_A = "float outA = src.a + (1.0 - src.a) * dst.a;";
    private static final String SRCOVER_HALF_OUT_A = "half outA = src.a + (1.0 - src.a) * dst.a;";
    private static final String RETURN_LINE = "return srcOver(half4(foreground_color_premultiplied), img.eval(uv));";
    private static final String RETURN_PATCHED_CHROMATIC =
            "half4 outColor;\n"
                    + "  if (chromatic > 0.001) {\n"
                    + "    float2 refr = float2(uv) - float2(fragCoord);\n"
                    + "    if (dot(refr, refr) > 0.04) {\n"
                    + "      float2 uvG = float2(fragCoord) + refr * (1.0 - 0.32 * chromatic);\n"
                    + "      float2 uvB = float2(fragCoord) + refr * (1.0 - 0.64 * chromatic);\n"
                    + "      half4 cR = img.eval(uv);\n"
                    + "      half4 cG = img.eval(uvG);\n"
                    + "      half4 cB = img.eval(uvB);\n"
                    + "      half4 refracted = half4(cR.r, cG.g, cB.b, max(max(cR.a, cG.a), cB.a));\n"
                    + "      outColor = srcOver(half4(foreground_color_premultiplied), refracted);\n"
                    + "    } else {\n"
                    + "      outColor = srcOver(half4(foreground_color_premultiplied), img.eval(uv));\n"
                    + "    }\n"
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
    private static volatile boolean flagHooksInstalled;
    private static volatile boolean opticalHooksInstalled;
    private static volatile boolean headerGlassHooksInstalled;
    private static volatile boolean bubbleHookInstalled;
    private static volatile boolean popupGlassHookInstalled;
    private static volatile int configGeneration = 1;
    private static volatile int lastResumedActivityGen = 0;
    private static volatile Boolean cachedSupported;
    private static boolean refreshScheduled = false;
    private static final Object REFRESH_STATE_LOCK = new Object();
    private static WeakReference<Activity> pendingTargetActivityRef;
    private static volatile boolean glassEngineSymbolsChecked;
    private static Method cachedGlassEngineGetSettings;
    private static Field cachedGlassEngineGenField;

    private static final Map<Object, Boolean> PATCHED_SHADERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Integer> EFFECT_APPLIED_GEN =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final WeakHashMap<Object, Integer> MAIN_EFFECT_APPLIED_GEN = new WeakHashMap<>();
    private static volatile boolean effectOffMainWritten;
    private static final Map<Object, BbdState> BBD_STATES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final WeakHashMap<Object, BbdState> MAIN_BBD_STATES = new WeakHashMap<>();
    private static volatile boolean bbdOffMainWritten;
    private static final Map<Object, Integer> FRAGMENT_APPLIED_GEN =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, BlurNodeRecord> LIVE_BLUR_NODES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, int[]> LIVE_CAPTURE_POSITIONS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final ThreadLocal<Boolean> IN_SHADER_VALIDATION = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_REAPPLY_BLUR = new ThreadLocal<>();
    private static final ThreadLocal<Integer> IN_GLASS_BLUR_SETUP = new ThreadLocal<>();
    private static final ThreadLocal<Integer> IN_BLUR_SETTER_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Integer> IN_BBD_RECORD_DEPTH = new ThreadLocal<>();
    private static volatile int shaderPatchSupport = 0; // 0 = unknown, 1 = supported, -1 = disabled
    private static volatile boolean bbdOpacityHooked;
    private static volatile boolean hasMutatedAnyBbd;
    private static volatile Method cachedCanBlurChatMethod;
    private static volatile Method cachedCaptureSetDownsamples;
    private static volatile Field cachedCaptureGlassDownsampleField;
    private static volatile Field cachedCaptureFrostedDownsampleField;
    private static volatile long lastAppliedBlurKey = Long.MIN_VALUE;
    private static volatile TuningSnapshot cachedSnapshot;

    private static final class BbdState {
        boolean hasOrigAllowed;
        boolean origAllowed;
        boolean hasAppliedAllowed;
        boolean appliedAllowed;
        int appliedGen = Integer.MIN_VALUE;
        boolean hasOrigBg;
        int origBg;
        boolean hasAppliedBg;
        int appliedBg;
    }

    private static Integer getEffectAppliedGen(Object target) {
        if (MainThread.isMainThread() && !effectOffMainWritten) {
            return MAIN_EFFECT_APPLIED_GEN.get(target);
        }
        return EFFECT_APPLIED_GEN.get(target);
    }

    private static void putEffectAppliedGen(Object target, int gen) {
        if (MainThread.isMainThread()) {
            if (!effectOffMainWritten) {
                MAIN_EFFECT_APPLIED_GEN.put(target, gen);
                return;
            }
        } else {
            effectOffMainWritten = true;
        }
        EFFECT_APPLIED_GEN.put(target, gen);
    }

    private static BbdState getOrCreateBbdState(Object target) {
        boolean onMain = MainThread.isMainThread();
        if (onMain && !bbdOffMainWritten) {
            BbdState fast = MAIN_BBD_STATES.get(target);
            if (fast != null) {
                return fast;
            }
        }
        synchronized (BBD_STATES) {
            BbdState state = BBD_STATES.get(target);
            if (state == null) {
                state = new BbdState();
                BBD_STATES.put(target, state);
                hasMutatedAnyBbd = true;
            }
            if (onMain) {
                MAIN_BBD_STATES.put(target, state);
            } else {
                bbdOffMainWritten = true;
            }
            return state;
        }
    }

    static int getConfigGeneration() {
        return configGeneration;
    }

    private static final class BlurNodeRecord {
        final Method setter;
        final float origRadius;
        final Object origSecond;
        final boolean twoArg;

        BlurNodeRecord(Method setter, float origRadius, Object origSecond, boolean twoArg) {
            this.setter = setter;
            this.origRadius = origRadius;
            this.origSecond = origSecond;
            this.twoArg = twoArg;
        }
    }

    static final class TuningSnapshot {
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
        final int headerStyle;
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
                int headerStyle) {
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
            this.headerStyle = clamp(headerStyle, HEADER_STYLE_OFF, HEADER_STYLE_BAR);
            this.defaultTuning = isDefaultTuning(
                    opacity, blur, intensity, thickness, refractIndex,
                    chromatic, rim, bubbleOpacity, expandAll, this.headerStyle);
            this.hasActiveOverride = hasActiveOverride(mode, this.defaultTuning);
        }
    }

    static TuningSnapshot getSnapshot() {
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
                readIntPref(PREF_HEADER_STYLE, DEFAULT_HEADER_STYLE, HEADER_STYLE_OFF, HEADER_STYLE_BAR));
    }

    private static int readRawMode() {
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

    public static int resolveEffectiveHeaderStyle(int mode, int headerStyle, boolean nativeCanBlur) {
        int clamped = clamp(headerStyle, HEADER_STYLE_OFF, HEADER_STYLE_BAR);
        if (clamped == HEADER_STYLE_OFF) return HEADER_STYLE_OFF;
        if (mode == MODE_OFF || mode == MODE_NO_BLUR) return HEADER_STYLE_OFF;
        if (mode == MODE_DEFAULT && !nativeCanBlur) return HEADER_STYLE_OFF;
        return clamped;
    }

    /**
     * Returns the {@code [0, 1]} alpha multiplier for {@code DialogsActivity}'s native Liquid Glass
     * header (both Floating capsules and Full Bar), matching Telegram's title fade during search
     * ({@code 1 - clamp(searchProgress * 2, 0, 1)}) and hiding completely when legacy ActionBar
     * search is active.
     */
    public static float computeDialogsHeaderGlassAlpha(float searchProgress, boolean searchFieldVisible) {
        if (searchFieldVisible) return 0f;
        if (searchProgress <= 0f) return 1f;
        float fade = 1f - searchProgress * 2f;
        return fade <= 0f ? 0f : (fade >= 1f ? 1f : fade);
    }

    /**
     * Suppresses Telegram's rectangular {@code DialogsActivity$ContentView#drawBlurRect} header
     * slab only while native Liquid Glass owns the header, allowing Telegram's native search
     * header backdrop to render as soon as search opens.
     */
    public static boolean shouldSuppressDialogsDrawBlurRect(float searchProgress, boolean searchFieldVisible) {
        return !searchFieldVisible && searchProgress <= 0.001f;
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
        if (withUniforms.contains(SRCOVER_FLOAT_OUT_A)) {
            withUniforms = withUniforms.replace(SRCOVER_FLOAT_OUT_A, SRCOVER_HALF_OUT_A);
        }
        if (withUniforms.contains(PLAIN_SDF_LINE)) {
            withUniforms = withUniforms.replace(PLAIN_SDF_LINE, PLAIN_SDF_LINE + INTERIOR_FAST_PATH);
        } else if (withUniforms.contains(ARROW_SDF_LINE)) {
            withUniforms = withUniforms.replace(ARROW_SDF_LINE, ARROW_SDF_LINE + INTERIOR_FAST_PATH);
        }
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
        for (int[] row : PRESET_VALUES) {
            if (opacity == row[1] && blur == row[2] && intensity == row[3]
                    && thickness == row[4] && refractIndex == row[5]
                    && chromatic == row[6] && rim == row[7] && bubbleOpacity == row[8]) {
                return row[0];
            }
        }
        return PRESET_CUSTOM;
    }

    public static boolean isDefaultTuning(
            int opacity, int blur, int intensity, int thickness, int refractIndex,
            int chromatic, int rim, int bubbleOpacity, boolean expandAll, int headerStyle) {
        return !expandAll
                && clamp(headerStyle, HEADER_STYLE_OFF, HEADER_STYLE_BAR) == HEADER_STYLE_OFF
                && detectActivePreset(opacity, blur, intensity, thickness,
                        refractIndex, chromatic, rim, bubbleOpacity) == PRESET_DEFAULT;
    }

    public static boolean hasActiveOverride() {
        return getSnapshot().hasActiveOverride;
    }

    public static boolean hasActiveOverride(int mode, boolean defaultTuning) {
        return mode != MODE_DEFAULT || !defaultTuning;
    }

    /** Formats a concise status pill label for the Design Studio Liquid Glass tab and summary. */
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
            return hasActiveOverride;
        }
        return lastAppliedGen != currentGen;
    }

    static boolean shouldRedirectNoiseSuppressorMode(int mode) {
        return mode == -2 || mode == -3;
    }

    // --- Preferences accessors ---

    public static int getMode() {
        return getSnapshot().mode;
    }

    private static void writeRawMode(int mode) {
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putInt(PREF_MODE, mode);
        }
    }

    public static void setMode(int mode) {
        writeRawMode(clamp(mode, MODE_DEFAULT, MODE_NO_BLUR));
        bumpAndRefresh();
    }

    private static int readIntPref(String key, int defaultValue, int min, int max) {
        if (!ConfigPreferences.isInitialized() || !ConfigPreferences.contains(key)) {
            return defaultValue;
        }
        return clamp(ConfigPreferences.getInt(key), min, max);
    }

    private static void writeIntPref(String key, int value, int min, int max) {
        int val = clamp(value, min, max);
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putInt(key, val);
        bumpAndRefresh();
    }

    public static int getOpacity() {
        return getSnapshot().opacity;
    }

    public static void setOpacity(int opacity) {
        writeIntPref(PREF_OPACITY, opacity, OPACITY_MIN, OPACITY_MAX);
    }

    public static int getBlur() {
        return getSnapshot().blur;
    }

    public static void setBlur(int blur) {
        writeIntPref(PREF_BLUR, blur, BLUR_MIN, BLUR_MAX);
    }

    public static int getIntensity() {
        return getSnapshot().intensity;
    }

    public static void setIntensity(int intensity) {
        writeIntPref(PREF_INTENSITY, intensity, INTENSITY_MIN, INTENSITY_MAX);
    }

    public static int getThickness() {
        return getSnapshot().thickness;
    }

    public static void setThickness(int thickness) {
        writeIntPref(PREF_THICKNESS, thickness, THICKNESS_MIN, THICKNESS_MAX);
    }

    public static int getRefractIndex() {
        return getSnapshot().refractIndex;
    }

    public static void setRefractIndex(int refractIndexX100) {
        writeIntPref(PREF_REFRACT_INDEX, refractIndexX100, REFRACT_INDEX_MIN, REFRACT_INDEX_MAX);
    }

    public static int getChromatic() {
        return getSnapshot().chromatic;
    }

    public static void setChromatic(int chromatic) {
        writeIntPref(PREF_CHROMATIC, chromatic, CHROMATIC_MIN, CHROMATIC_MAX);
    }

    public static int getRim() {
        return getSnapshot().rim;
    }

    public static void setRim(int rim) {
        writeIntPref(PREF_RIM, rim, RIM_MIN, RIM_MAX);
    }

    public static int getBubbleOpacity() {
        return getSnapshot().bubbleOpacity;
    }

    public static void setBubbleOpacity(int bubbleOpacity) {
        writeIntPref(PREF_BUBBLE_OPACITY, bubbleOpacity, BUBBLE_OPACITY_MIN, BUBBLE_OPACITY_MAX);
    }

    public static boolean isExpandAll() {
        return getSnapshot().expandAll;
    }

    public static void setExpandAll(boolean expand) {
        if (ConfigPreferences.isInitialized()) ConfigPreferences.putBoolean(PREF_EXPAND_ALL, expand);
        bumpAndRefresh();
    }

    public static int getHeaderStyle() {
        return getSnapshot().headerStyle;
    }

    public static void setHeaderStyle(int style) {
        writeIntPref(PREF_HEADER_STYLE, style, HEADER_STYLE_OFF, HEADER_STYLE_BAR);
    }

    public static void applyPreset(int presetId) {
        int[] selected = PRESET_VALUES[0];
        for (int[] row : PRESET_VALUES) {
            if (row[0] == presetId) {
                selected = row;
                break;
            }
        }
        if (ConfigPreferences.isInitialized()) {
            for (int i = 0; i < TUNING_INT_PREF_KEYS.length; i++) {
                ConfigPreferences.putInt(TUNING_INT_PREF_KEYS[i], selected[i + 1]);
            }
        }
        if (presetId != PRESET_DEFAULT && readRawMode() == MODE_DEFAULT) {
            writeRawMode(MODE_ON);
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
        cachedSnapshot = readSnapshotFromPrefs();
        if (!isSupported()) {
            return;
        }
        if (!loaded && !cachedSnapshot.hasActiveOverride) {
            return;
        }
        bumpAndRefresh();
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
        Boolean cached = cachedSupported;
        if (cached != null) {
            return cached;
        }
        Class<?> liteModeCls = ClassLoad.getClass(ClassNames.LITE_MODE, Utils.classLoader, false);
        if (liteModeCls == null) {
            return false;
        }
        boolean supported = ClassLoad.getClass(ClassNames.GLASS_ENGINE, Utils.classLoader, false) != null
                || hasLiquidGlassConstant(liteModeCls);
        if (supported || ObfuscationManager.peekCurrent() != null) {
            cachedSupported = supported;
        }
        return supported;
    }

    public static boolean isHeaderStyleSupported() {
        return isSupported() && DialogsHeaderGlass.isSupported();
    }

    public static boolean isHeaderBarStyleSupported() {
        return isSupported() && DialogsHeaderGlass.isBarStyleSupported();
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

    static boolean needsFlagHooks(TuningSnapshot snap) {
        return snap != null && snap.hasActiveOverride;
    }

    static boolean needsOpticalHooks(TuningSnapshot snap) {
        return snap != null
                && snap.mode != MODE_OFF
                && snap.mode != MODE_NO_BLUR
                && (snap.mode == MODE_ON || !snap.defaultTuning);
    }

    static boolean needsHeaderGlassHooks(TuningSnapshot snap) {
        return snap != null
                && snap.mode != MODE_OFF
                && snap.mode != MODE_NO_BLUR
                && snap.headerStyle != HEADER_STYLE_OFF;
    }

    static boolean needsBubbleOpacityHook(TuningSnapshot snap) {
        return snap != null
                && snap.mode != MODE_OFF
                && snap.mode != MODE_NO_BLUR
                && snap.bubbleOpacity < DEFAULT_BUBBLE_OPACITY;
    }

    static boolean needsPopupGlassHook(TuningSnapshot snap) {
        return snap != null
                && snap.mode != MODE_OFF
                && snap.mode != MODE_NO_BLUR
                && snap.expandAll;
    }

    public static void init() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        TuningSnapshot snap = getSnapshot();
        if (!snap.hasActiveOverride) {
            return;
        }
        ensureHooksForSnapshot(snap);
        syncGlassEngineSettings();
    }

    private static void ensureHooksForSnapshot(TuningSnapshot snap) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || snap == null) return;
        boolean needFlags = needsFlagHooks(snap) && !flagHooksInstalled;
        boolean needOptics = needsOpticalHooks(snap) && !opticalHooksInstalled;
        boolean needHeader = needsHeaderGlassHooks(snap) && !headerGlassHooksInstalled;
        boolean needBubble = needsBubbleOpacityHook(snap) && !bubbleHookInstalled;
        boolean needPopup = needsPopupGlassHook(snap) && !popupGlassHookInstalled;
        if (!needFlags && !needOptics && !needHeader && !needBubble && !needPopup) {
            return;
        }
        synchronized (LiquidGlass.class) {
            installNeededHooksLocked(snap);
        }
    }

    public static void onLaunchActivityResumed(Activity act) {
        if (!loaded || act == null) return;
        try {
            int gen = configGeneration;
            Integer last = lastResumedActivityGen == 0 ? null : lastResumedActivityGen;
            boolean needRefresh = shouldRefreshOnResume(getSnapshot().hasActiveOverride, last, gen);
            lastResumedActivityGen = gen;
            if (!needRefresh) {
                return;
            }
            refreshAll(act);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void installNeededHooksLocked(TuningSnapshot snap) {
        try {
            String hookedLiteMode = null;
            String hookedCanBlurChat = null;
            String hookedBlurProvider = null;
            int hookedFragments = 0;
            String hookedBlurNodes = null;
            boolean hookedShader = false;
            String hookedEffect = null;
            String hookedBbd = null;
            String hookedHeaderGlass = null;
            String hookedSuppressorDraw = null;
            String hookedBubble = null;
            String hookedPopupGlass = null;
            boolean installedAny = false;

            if (needsFlagHooks(snap) && !flagHooksInstalled) {
                flagHooksInstalled = true;
                loaded = true;
                installedAny = true;
                hookedLiteMode = hookLiteMode();
                hookedCanBlurChat = hookSharedConfig();
                hookedBlurProvider = hookBlurProviderEnabled();
                hookedFragments = hookFragmentResumes();
            }
            if (needsOpticalHooks(snap) && !opticalHooksInstalled) {
                opticalHooksInstalled = true;
                loaded = true;
                installedAny = true;
                hookedBlurNodes = hookBlurNodes();
                hookedShader = hookRuntimeShaderCtor();
                hookedEffect = hookLiquidGlassEffect();
                hookedBbd = hookBlurredBackgroundDrawable();
                hookedSuppressorDraw = hookNoiseSuppressorDrawInline();
            }
            if (needsHeaderGlassHooks(snap) && !headerGlassHooksInstalled) {
                headerGlassHooksInstalled = true;
                loaded = true;
                installedAny = true;
                hookedHeaderGlass = DialogsHeaderGlass.installHooks();
            }
            if (needsBubbleOpacityHook(snap) && !bubbleHookInstalled) {
                bubbleHookInstalled = true;
                loaded = true;
                installedAny = true;
                hookedBubble = hookMessageDrawable();
            }
            if (needsPopupGlassHook(snap) && !popupGlassHookInstalled) {
                popupGlassHookInstalled = true;
                loaded = true;
                installedAny = true;
                hookedPopupGlass = hookItemOptionsPopupGlass();
            }

            if (installedAny) {
                String hookMsg = "hooks mode=" + snap.mode
                        + " flags=" + flagHooksInstalled
                        + " optics=" + opticalHooksInstalled
                        + " header=" + headerGlassHooksInstalled
                        + " bubble=" + bubbleHookInstalled
                        + " popup=" + popupGlassHookInstalled
                        + " liteMode=" + hookedLiteMode
                        + " canBlurChat=" + hookedCanBlurChat
                        + " blurProvider=" + hookedBlurProvider
                        + " blurNodes=" + hookedBlurNodes
                        + " shader=" + hookedShader
                        + " effect=" + hookedEffect
                        + " bbd=" + hookedBbd
                        + " headerGlass=" + hookedHeaderGlass
                        + " suppressorDraw=" + hookedSuppressorDraw
                        + " bubbleHook=" + hookedBubble
                        + " popupGlass=" + hookedPopupGlass
                        + " fragments=" + hookedFragments;
                Logger.l("LiquidGlass: " + hookMsg);
                DiagnosticLogBuffer.recordBreadcrumbDefault("LiquidGlass", hookMsg);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static int hookFragmentResumes() {
        Class<?> cls = ClassLoad.getClass(ClassNames.BASE_FRAGMENT, Utils.classLoader, false);
        if (cls == null) return 0;
        Method resumeM = MappedReflect.resolveMethodInHierarchy(cls, "BaseFragment", "onResume");
        if (resumeM == null) {
            return 0;
        }
        HMethod.hookMethod(resumeM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                onFragmentResumed(param.thisObject);
            }
        });
        return 1;
    }

    private static void onFragmentResumed(Object fragment) {
        if (!loaded || fragment == null) return;
        try {
            TuningSnapshot snap = getSnapshot();
            DialogsHeaderGlass.onFragmentResumed(fragment, snap);
            int gen = configGeneration;
            Integer last = FRAGMENT_APPLIED_GEN.get(fragment);
            FRAGMENT_APPLIED_GEN.put(fragment, gen);
            boolean activeOverride = snap.hasActiveOverride;
            if (last == null) {
                if (lastResumedActivityGen == gen || !shouldRefreshOnResume(activeOverride, null, gen)) {
                    return;
                }
                lastResumedActivityGen = gen;
                refreshAll(Utils.getCurrentActivity());
                return;
            }
            if (!shouldRefreshOnResume(activeOverride, last, gen)) {
                return;
            }
            ViewGroup fragView = TelegramUiViewHelper.resolveFragmentView(fragment, null);
            if (fragView != null) {
                syncGlassEngineSettings();
                reapplyLiveBlurNodes();
                invalidateTree(fragView);
            } else {
                lastResumedActivityGen = gen;
                refreshAll(Utils.getCurrentActivity());
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String hookLiteMode() {
        Class<?> liteModeCls = ClassLoad.getClass(ClassNames.LITE_MODE, Utils.classLoader, false);
        if (liteModeCls == null) return null;
        Method isEnabledMethod = MappedReflect.resolveStaticMethod(liteModeCls, "LiteMode", "isEnabled", int.class);
        if (isEnabledMethod == null) {
            Logger.w("LiquidGlass: LiteMode.isEnabled not found");
            return null;
        }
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
        Method canBlurChatMethod = MappedReflect.resolveStaticMethod(sharedConfigCls, "SharedConfig", "canBlurChat");
        if (canBlurChatMethod == null) {
            Logger.w("LiquidGlass: SharedConfig.canBlurChat not found");
            return null;
        }
        cachedCanBlurChatMethod = canBlurChatMethod;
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
        Method target = findStaticProviderBlurCheckMethod(
                providerCls, Obfuscate.getMethodName("BlurredBackgroundProviderImpl", "checkBlurEnabled"));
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

    static boolean enterBlurSetter() {
        Integer cur = IN_BLUR_SETTER_DEPTH.get();
        int depth = cur == null ? 0 : cur;
        IN_BLUR_SETTER_DEPTH.set(depth + 1);
        return depth == 0;
    }

    static void exitBlurSetter() {
        adjustThreadDepth(IN_BLUR_SETTER_DEPTH, -1);
    }

    static boolean isInBlurSetter() {
        Integer depth = IN_BLUR_SETTER_DEPTH.get();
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
        List<String> hookedParts = new ArrayList<>();

        Class<?> drnCls = ClassLoad.getClass(ClassNames.DOWNSCALED_RENDER_NODE, Utils.classLoader, false);
        if (drnCls != null) {
            Method drnM1 = MappedReflect.resolveInstanceMethod(
                    drnCls, "DownscaleScrollableNoiseSuppressor$DownscaledRenderNode", "setPrimaryEffectBlur", float.class);
            Method drnM2 = MappedReflect.probeInstanceMethod(
                    drnCls, "DownscaleScrollableNoiseSuppressor$DownscaledRenderNode", "setPrimaryEffectBlur2",
                    float.class, RenderEffect.class);
            if (hookRenderNodeBlurPair(drnM1, drnM2)) {
                hookedParts.add("drn");
            }
        }

        Class<?> gsrnCls = ClassLoad.getClass(ClassNames.GLASS_SOURCE_RENDER_NODE, Utils.classLoader, false);
        if (gsrnCls != null) {
            Method gsrnM1 = MappedReflect.resolveInstanceMethod(
                    gsrnCls, "GlassSourceRenderNode", "setBlur", float.class);
            Method gsrnM2 = MappedReflect.probeInstanceMethod(
                    gsrnCls, "GlassSourceRenderNode", "setBlur2", float.class, RenderEffect.class);
            if (hookRenderNodeBlurPair(gsrnM1, gsrnM2)) {
                hookedParts.add("gsrn");
            }
        }

        String posHook = hookCapturePositionBlur();
        if (posHook != null) {
            hookedParts.add(posHook);
        }

        return hookedParts.isEmpty() ? null : String.join(",", hookedParts);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private static boolean hookRenderNodeBlurPair(Method m1, Method m2) {
        if (m1 == null && m2 == null) return false;
        if (m1 != null) hookBlurSetter(m1, false);
        if (m2 != null) hookBlurSetter(m2, true);
        return true;
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private static void hookBlurSetter(Method setter, boolean twoArg) {
        HMethod.hookMethod(setter, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!enterBlurSetter()) {
                    return;
                }
                int minArgs = twoArg ? 2 : 1;
                if (param.thisObject == null || param.args == null || param.args.length < minArgs
                        || !(param.args[0] instanceof Float)) {
                    return;
                }
                float orig = (Float) param.args[0];
                Object second = twoArg ? param.args[1] : null;
                if (!Boolean.TRUE.equals(IN_REAPPLY_BLUR.get())) {
                    LIVE_BLUR_NODES.put(param.thisObject, new BlurNodeRecord(setter, orig, second, twoArg));
                }
                TuningSnapshot snap = getSnapshot();
                if (isBlurScalingActive(snap)) {
                    param.args[0] = computeBlurRadius(orig, snap.blur);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                exitBlurSetter();
            }
        });
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private static String hookCapturePositionBlur() {
        Class<?> posCls = ClassLoad.getClass(ClassNames.GLASS_CAPTURE_POSITION, Utils.classLoader, false);
        if (posCls == null) return null;

        Method setDownsamples = MappedReflect.resolveInstanceMethod(
                posCls,
                "GlassCaptureSourceCanvas$Position",
                "setDownsamples",
                int.class, int.class, int.class);
        if (setDownsamples == null) return null;

        Field glassDsF = filterInstanceNumericField(
                MappedReflect.resolveField(posCls, "GlassCaptureSourceCanvas$Position", "glassDownsample"),
                true);
        Field frostedDsF = filterInstanceNumericField(
                MappedReflect.resolveField(posCls, "GlassCaptureSourceCanvas$Position", "frostedGlassDownsample"),
                true);
        if (glassDsF == null || frostedDsF == null) return null;

        Method createBlur = MappedReflect.resolveStaticMethod(
                RenderEffect.class, null, "createBlurEffect", float.class, float.class, Shader.TileMode.class);
        if (createBlur == null) return null;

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
                if (!isInGlassBlurSetup() || isInBlurSetter() || param.args == null || param.args.length < 2) {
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

    private static Field filterInstanceNumericField(Field f, boolean allowNarrowInt) {
        if (f == null || Modifier.isStatic(f.getModifiers())) {
            return null;
        }
        Class<?> ft = f.getType();
        if (ft != int.class && !(allowNarrowInt && ft == byte.class)) {
            return null;
        }
        return f;
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static boolean hookRuntimeShaderCtor() {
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
                        boolean opticsActive = snap.mode != MODE_OFF && snap.mode != MODE_NO_BLUR;
                        try {
                            shader.setFloatUniform("chromatic", opticsActive ? snap.chromatic / 100f : 0f);
                            shader.setFloatUniform("rim", opticsActive ? snap.rim / 100f : 0f);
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
        Class<?> lgeCls = ClassLoad.getClass(ClassNames.LIQUID_GLASS_EFFECT, Utils.classLoader, false);
        if (lgeCls == null) return null;

        Method updateMethod = MappedReflect.resolveInstanceMethod(
                lgeCls, "LiquidGlassEffect", "update",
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

        HMethod.hookMethod(updateMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length < 12) return;
                TuningSnapshot snap = getSnapshot();
                int mode = snap.mode;
                boolean opticsActive = mode != MODE_OFF && mode != MODE_NO_BLUR;
                if (opticsActive && !snap.defaultTuning) {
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
                    Integer lastGen = getEffectAppliedGen(target);
                    if (lastGen == null || lastGen != gen) {
                        putEffectAppliedGen(target, gen);
                        if (lastGen == null && !snap.hasActiveOverride) {
                            return;
                        }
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
                            float chrom = opticsActive ? snap.chromatic / 100f : 0f;
                            float rimVal = opticsActive ? snap.rim / 100f : 0f;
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

        Method resolveImplMethod = MappedReflect.resolveInstanceMethod(bbdCls, "BlurredBackgroundDrawable", "resolveImpl");
        Field allowedField = MappedReflect.resolveField(bbdCls, "BlurredBackgroundDrawable", "liquidGlassEffectAllowed");
        if (resolveImplMethod == null || allowedField == null || allowedField.getType() != boolean.class) {
            Logger.w("LiquidGlass: BlurredBackgroundDrawable symbols missing on " + bbdCls.getName());
            return null;
        }
        Field implInvField = MappedReflect.resolveField(bbdCls, "BlurredBackgroundDrawable", "implInvalidated");
        if (implInvField != null && (Modifier.isStatic(implInvField.getModifiers()) || implInvField.getType() != boolean.class)) {
            implInvField = null;
        }

        Class<?> bbdImplCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_DRAWABLE_IMPL, Utils.classLoader, false);
        Field implDirtyField = null;
        boolean recordHooked = false;
        if (bbdImplCls != null) {
            implDirtyField = MappedReflect.resolveField(bbdImplCls, "BlurredBackgroundDrawable$ImplRenderNode", "invalidated");
            if (implDirtyField != null && (Modifier.isStatic(implDirtyField.getModifiers()) || implDirtyField.getType() != boolean.class)) {
                implDirtyField = null;
            }
            Method recordMethod = MappedReflect.resolveInstanceMethod(
                    bbdImplCls, "BlurredBackgroundDrawable$ImplRenderNode", "record");
            if (recordMethod != null) {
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
                recordHooked = true;
            }
        }

        Field bgField = filterInstanceNumericField(
                MappedReflect.resolveField(bbdCls, "BlurredBackgroundDrawable", "backgroundColor"),
                false);
        Method updateColorsMethod = MappedReflect.resolveInstanceMethod(
                bbdCls, "BlurredBackgroundDrawable", "updateColors");

        final Field fAllowed = allowedField;
        final Field fImplInvalidated = implInvField;
        final Class<?> bbdImplClsFinal = bbdImplCls;
        final Field fImplDirty = implDirtyField;
        final Field fBg = bgField;
        bbdOpacityHooked = (fBg != null && recordHooked);

        if (bbdOpacityHooked && updateColorsMethod != null) {
            HMethod.hookMethod(updateColorsMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    Object target = param.thisObject;
                    if (target == null) return;
                    TuningSnapshot snap = getSnapshot();
                    if (!snap.expandAll && snap.opacity == DEFAULT_OPACITY && !hasMutatedAnyBbd) {
                        return;
                    }
                    try {
                        if (syncBbdBackgroundColor(target, fBg, snap, getOrCreateBbdState(target))
                                && fImplInvalidated != null) {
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
                TuningSnapshot snap = getSnapshot();
                if (!snap.expandAll && snap.opacity == DEFAULT_OPACITY && !hasMutatedAnyBbd) {
                    return;
                }
                try {
                    BbdState state = getOrCreateBbdState(target);
                    boolean currentVal = fAllowed.getBoolean(target);
                    if (!state.hasOrigAllowed || !state.hasAppliedAllowed || currentVal != state.appliedAllowed) {
                        state.origAllowed = currentVal;
                        state.hasOrigAllowed = true;
                    }
                    int mode = snap.mode;
                    boolean forceExpand = snap.expandAll && mode != MODE_OFF && mode != MODE_NO_BLUR;
                    boolean desired = forceExpand || state.origAllowed;
                    state.appliedAllowed = desired;
                    state.hasAppliedAllowed = true;
                    boolean allowedChanged = currentVal != desired;
                    if (allowedChanged) {
                        fAllowed.setBoolean(target, desired);
                    }

                    boolean bgChanged = bbdOpacityHooked && fBg != null && syncBbdBackgroundColor(target, fBg, snap, state);

                    int gen = configGeneration;
                    boolean firstSight = state.appliedGen == Integer.MIN_VALUE;
                    boolean genChanged = state.appliedGen != gen;
                    state.appliedGen = gen;
                    if (allowedChanged || bgChanged || (!firstSight && genChanged)) {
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

    private static boolean syncBbdBackgroundColor(
            Object target, Field bgField, TuningSnapshot snap, BbdState state)
            throws IllegalAccessException {
        int cur = bgField.getInt(target);
        if (!state.hasOrigBg || !state.hasAppliedBg || cur != state.appliedBg) {
            state.origBg = cur;
            state.hasOrigBg = true;
        }
        boolean active = snap.mode != MODE_OFF && snap.mode != MODE_NO_BLUR;
        int desired = active ? scaleTranslucentColorAlpha(state.origBg, snap.opacity) : state.origBg;
        state.appliedBg = desired;
        state.hasAppliedBg = true;
        if (cur != desired) {
            bgField.setInt(target, desired);
            return true;
        }
        return false;
    }

    static boolean resolveNativeCanBlurChat() {
        Method m = cachedCanBlurChatMethod;
        if (m == null) return true;
        try {
            return Boolean.TRUE.equals(m.invoke(null));
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * Redirects {@code DownscaleScrollableNoiseSuppressor#drawInline(Canvas, int)} to
     * {@code draw(Canvas, int)} for clear (-2) and frosted (-3) glass modes so cached
     * {@code RenderNode} recorders (e.g. {@code MainTabsActivity} and
     * {@code BlurredBackgroundDrawable$ImplRenderNode}) reference the persistent,
     * live-updated {@code resultRenderNodes[]} instead of freezing frame-1 empty tiles.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private static String hookNoiseSuppressorDrawInline() {
        Class<?> cls = ClassLoad.getClass(ClassNames.NOISE_SUPPRESSOR, Utils.classLoader, false);
        if (cls == null) return null;
        Method drawM = MappedReflect.resolveInstanceMethod(
                cls, "DownscaleScrollableNoiseSuppressor", "draw", Canvas.class, int.class);
        Method drawInlineM = MappedReflect.resolveInstanceMethod(
                cls, "DownscaleScrollableNoiseSuppressor", "drawInline", Canvas.class, int.class);
        if (drawM == null || drawInlineM == null || drawM.equals(drawInlineM)) {
            return null;
        }
        drawM.setAccessible(true);
        drawInlineM.setAccessible(true);
        HMethod.hookMethod(drawInlineM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                TuningSnapshot snap = getSnapshot();
                if (snap.mode == MODE_OFF || snap.mode == MODE_NO_BLUR || !snap.hasActiveOverride) {
                    return;
                }
                if (param.thisObject == null || param.args == null || param.args.length < 2) {
                    return;
                }
                if (!(param.args[0] instanceof Canvas) || !(param.args[1] instanceof Integer)) {
                    return;
                }
                Canvas canvas = (Canvas) param.args[0];
                int mode = (Integer) param.args[1];
                if (!canvas.isHardwareAccelerated() || !shouldRedirectNoiseSuppressorMode(mode)) {
                    return;
                }
                try {
                    drawM.invoke(param.thisObject, canvas, mode);
                    param.setResult(null);
                } catch (Throwable ignored) {
                }
            }
        });
        return cls.getName() + "#" + drawInlineM.getName() + "->" + drawM.getName();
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

    private static void ensureGlassEngineSymbols() {
        if (glassEngineSymbolsChecked) return;
        Class<?> glassEngineCls = ClassLoad.getClass(ClassNames.GLASS_ENGINE, Utils.classLoader, false);
        if (glassEngineCls != null) {
            cachedGlassEngineGetSettings = MappedReflect.resolveStaticMethod(
                    glassEngineCls, "GlassEngine", "getCurrentGlassSettings");
            Field genField = MappedReflect.resolveField(
                    glassEngineCls, "GlassEngine", "glassSettingsGenerationId");
            if (genField != null && Modifier.isStatic(genField.getModifiers()) && genField.getType() == int.class) {
                cachedGlassEngineGenField = genField;
            }
        }
        if (glassEngineCls != null || ObfuscationManager.peekCurrent() != null) {
            glassEngineSymbolsChecked = true;
        }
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
        TuningSnapshot snap = getSnapshot();
        long key = (((long) snap.mode) << 32) | (snap.blur & 0xFFFFFFFFL);
        if (lastAppliedBlurKey == key) return;
        boolean firstSync = lastAppliedBlurKey == Long.MIN_VALUE;
        lastAppliedBlurKey = key;
        if (firstSync && !isBlurScalingActive(snap)) return;

        IN_REAPPLY_BLUR.set(Boolean.TRUE);
        try {
            List<Map.Entry<Object, BlurNodeRecord>> nodeSnapshot;
            synchronized (LIVE_BLUR_NODES) {
                nodeSnapshot = new ArrayList<>(LIVE_BLUR_NODES.entrySet());
            }
            for (Map.Entry<Object, BlurNodeRecord> entry : nodeSnapshot) {
                Object node = entry.getKey();
                BlurNodeRecord rec = entry.getValue();
                if (node == null || rec == null || rec.setter == null) continue;
                try {
                    if (rec.twoArg) {
                        rec.setter.invoke(node, rec.origRadius, rec.origSecond);
                    } else {
                        rec.setter.invoke(node, rec.origRadius);
                    }
                } catch (Throwable ignored) {
                }
            }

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
        if (field.getType() == byte.class) {
            field.setByte(target, (byte) -1);
        } else {
            field.setInt(target, -1);
        }
    }

    public static void refreshAll() {
        TuningSnapshot snap = readSnapshotFromPrefs();
        cachedSnapshot = snap;
        if (isSupported() && snap.hasActiveOverride) {
            ensureHooksForSnapshot(snap);
        }
        if (!loaded) return;
        refreshAll(null);
    }

    private static void refreshAll(Activity targetActivity) {
        if (!loaded) return;
        synchronized (REFRESH_STATE_LOCK) {
            if (targetActivity != null) {
                pendingTargetActivityRef = new WeakReference<>(targetActivity);
            }
            if (refreshScheduled) {
                return;
            }
            refreshScheduled = true;
        }
        MainThread.post(() -> {
            Activity target;
            synchronized (REFRESH_STATE_LOCK) {
                refreshScheduled = false;
                target = pendingTargetActivityRef != null ? pendingTargetActivityRef.get() : null;
                pendingTargetActivityRef = null;
            }
            syncGlassEngineSettings();
            reapplyLiveBlurNodes();
            DialogsHeaderGlass.syncAll(getSnapshot());

            List<Object> bbdTargets;
            synchronized (BBD_STATES) {
                bbdTargets = new ArrayList<>(BBD_STATES.keySet());
            }
            for (Object obj : bbdTargets) {
                if (obj instanceof Drawable) {
                    ((Drawable) obj).invalidateSelf();
                }
            }

            try {
                Activity act = target != null ? target : Utils.getCurrentActivity();
                if (act != null && act.getWindow() != null) {
                    lastResumedActivityGen = configGeneration;
                    invalidateTree(act.getWindow().getDecorView());
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static String hookItemOptionsPopupGlass() {
        Class<?> ioCls = ClassLoad.getClass(ClassNames.ITEM_OPTIONS, Utils.classLoader, false);
        if (ioCls == null) return null;
        Method showMethod = MappedReflect.resolveInstanceMethod(ioCls, "ItemOptions", "show");
        Field fBlurForMenu = MappedReflect.resolveField(ioCls, "ItemOptions", "blurForMenu");
        Field fScrimView = MappedReflect.resolveField(ioCls, "ItemOptions", "scrimView");
        Field fLayout = MappedReflect.resolveField(ioCls, "ItemOptions", "layout");
        if (showMethod == null
                || fBlurForMenu == null || Modifier.isStatic(fBlurForMenu.getModifiers()) || fBlurForMenu.getType() != boolean.class
                || fScrimView == null || Modifier.isStatic(fScrimView.getModifiers()) || !View.class.isAssignableFrom(fScrimView.getType())
                || fLayout == null || Modifier.isStatic(fLayout.getModifiers()) || !ViewGroup.class.isAssignableFrom(fLayout.getType())) {
            return null;
        }
        Class<?> bbdCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_DRAWABLE, Utils.classLoader, false);
        HMethod.hookMethod(showMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                TuningSnapshot snap = getSnapshot();
                if (!needsPopupGlassHook(snap)) return;
                Object target = param.thisObject;
                if (target == null) return;
                try {
                    if (fBlurForMenu.getBoolean(target)) return;
                    Object scrimObj = fScrimView.get(target);
                    if (!(scrimObj instanceof View) || !((View) scrimObj).isAttachedToWindow()) {
                        return;
                    }
                    Object layoutObj = fLayout.get(target);
                    if (!(layoutObj instanceof ViewGroup)) return;
                    if (hasExistingBlurBackground((ViewGroup) layoutObj, bbdCls)) {
                        return;
                    }
                    fBlurForMenu.setBoolean(target, true);
                } catch (Throwable ignored) {
                }
            }
        });
        return ioCls.getName() + "#" + showMethod.getName()
                + "(" + fBlurForMenu.getName() + "," + fScrimView.getName() + "," + fLayout.getName() + ")";
    }

    static boolean hasExistingBlurBackground(ViewGroup layout, Class<?> bbdCls) {
        if (layout == null || bbdCls == null) return false;
        if (bbdCls.isInstance(layout.getBackground())) return true;
        for (int i = 0, count = layout.getChildCount(); i < count; i++) {
            View child = layout.getChildAt(i);
            if (child != null && bbdCls.isInstance(child.getBackground())) {
                return true;
            }
        }
        return false;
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
