package com.magiii.televipnext.features.ui.theming;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.annotation.RequiresApi;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.core.utils.Utils;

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
    private static final Map<Object, BbdState> BBD_STATES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Integer> FRAGMENT_APPLIED_GEN =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, BlurNodeRecord> LIVE_BLUR_NODES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, int[]> LIVE_CAPTURE_POSITIONS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final String EXTRA_HIDDEN_HEADER_GLASS = "tv_lg_hidden_header_glass";
    private static final Map<Object, DialogsHeaderState> LIVE_DIALOGS_HEADERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Object> GLASS_ACTION_BAR_TO_DIALOGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile ActionBarGlassSymbols cachedHeaderSymbols;
    private static volatile boolean dialogsSearchProgressChecked;
    private static volatile Field cachedDialogsSearchProgressField;

    private static final ThreadLocal<Boolean> IN_SHADER_VALIDATION = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_REAPPLY_BLUR = new ThreadLocal<>();
    private static final ThreadLocal<Integer> IN_GLASS_BLUR_SETUP = new ThreadLocal<>();
    private static final ThreadLocal<Integer> IN_BLUR_SETTER_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Integer> IN_BBD_RECORD_DEPTH = new ThreadLocal<>();
    private static volatile int shaderPatchSupport = 0; // 0 = unknown, 1 = supported, -1 = disabled
    private static volatile boolean bbdOpacityHooked;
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

    private static BbdState getOrCreateBbdState(Object target) {
        synchronized (BBD_STATES) {
            BbdState state = BBD_STATES.get(target);
            if (state == null) {
                state = new BbdState();
                BBD_STATES.put(target, state);
            }
            return state;
        }
    }

    private static final class DialogsHeaderState {
        final WeakReference<ViewGroup> actionBarRef;
        boolean origStateSaved;
        boolean pillsConfigured;
        int activeStyle = HEADER_STYLE_OFF;
        Object glassTitleDrawable;
        Object glassBackDrawable;
        Object glassMenuDrawable;
        Drawable glassBarDrawable;
        Object glassFactory;
        Object glassColorProvider;
        boolean origClipChildren;
        float origMenuTx;
        boolean hasOrigMenuTx;
        float origBackTx;
        boolean hasOrigBackTx;
        Drawable origActionModeBg;
        boolean savedActionModeBg;
        int origActionModeFirstLeftMargin;
        boolean savedActionModeFirstLeftMargin;
        float lastHeaderGlassAlpha = 1f;
        boolean headerGlassAlphaMutated;

        DialogsHeaderState(ViewGroup actionBar) {
            this.actionBarRef = new WeakReference<>(actionBar);
        }
    }

    private static final class ActionBarGlassSymbols {
        final Class<?> dialogsActivityCls;
        final Field daActionBarField;
        final Field daResourceProviderField;
        final Field daFactoryGlassField;
        final Method providerActionBarGlass;
        final Method abSetupGlass;
        final Field abGlassEnabled;
        final Field abGlassTitle;
        final Field abGlassBack;
        final Field abGlassMenu;
        final Field abGlassFactory;
        final Field abGlassColorProvider;
        final Field abMenu;
        final Field abActionMode;
        final Field abBackButton;
        final Method abUpdateColors;
        final Method abMenuSetGlassMode;
        final Method factoryCreate;
        final Method bbdSetColorProvider;
        final Method bbdSetPadding;
        final Method bbdSetRadius;
        final Method bbdUpdateColors;

        ActionBarGlassSymbols(
                Class<?> dialogsActivityCls,
                Field daActionBarField,
                Field daResourceProviderField,
                Field daFactoryGlassField,
                Method providerActionBarGlass,
                Method abSetupGlass,
                Field abGlassEnabled,
                Field abGlassTitle,
                Field abGlassBack,
                Field abGlassMenu,
                Field abGlassFactory,
                Field abGlassColorProvider,
                Field abMenu,
                Field abActionMode,
                Field abBackButton,
                Method abUpdateColors,
                Method abMenuSetGlassMode,
                Method factoryCreate,
                Method bbdSetColorProvider,
                Method bbdSetPadding,
                Method bbdSetRadius,
                Method bbdUpdateColors) {
            this.dialogsActivityCls = dialogsActivityCls;
            this.daActionBarField = daActionBarField;
            this.daResourceProviderField = daResourceProviderField;
            this.daFactoryGlassField = daFactoryGlassField;
            this.providerActionBarGlass = providerActionBarGlass;
            this.abSetupGlass = abSetupGlass;
            this.abGlassEnabled = abGlassEnabled;
            this.abGlassTitle = abGlassTitle;
            this.abGlassBack = abGlassBack;
            this.abGlassMenu = abGlassMenu;
            this.abGlassFactory = abGlassFactory;
            this.abGlassColorProvider = abGlassColorProvider;
            this.abMenu = abMenu;
            this.abActionMode = abActionMode;
            this.abBackButton = abBackButton;
            this.abUpdateColors = abUpdateColors;
            this.abMenuSetGlassMode = abMenuSetGlassMode;
            this.factoryCreate = factoryCreate;
            this.bbdSetColorProvider = bbdSetColorProvider;
            this.bbdSetPadding = bbdSetPadding;
            this.bbdSetRadius = bbdSetRadius;
            this.bbdUpdateColors = bbdUpdateColors;
        }

        boolean canBuildBarDrawable() {
            return factoryCreate != null && bbdSetColorProvider != null
                    && bbdSetPadding != null && bbdSetRadius != null;
        }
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
                readIntPref(PREF_HEADER_STYLE, DEFAULT_HEADER_STYLE, HEADER_STYLE_OFF, HEADER_STYLE_BAR));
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

    public static int resolveEffectiveHeaderStyle(int mode, int headerStyle, boolean nativeCanBlur) {
        int clamped = clamp(headerStyle, HEADER_STYLE_OFF, HEADER_STYLE_BAR);
        if (clamped == HEADER_STYLE_OFF) return HEADER_STYLE_OFF;
        if (mode == MODE_OFF || mode == MODE_NO_BLUR) return HEADER_STYLE_OFF;
        if (mode == MODE_DEFAULT && !nativeCanBlur) return HEADER_STYLE_OFF;
        return clamped;
    }

    /**
     * Returns the {@code [0, 1]} alpha multiplier for {@code DialogsActivity}'s native floating
     * ActionBar glass pills, matching Telegram's own {@code DialogsActivity} title fade during
     * search ({@code 1 - clamp(searchProgress * 2, 0, 1)}) and hiding completely when legacy
     * ActionBar search is active.
     */
    public static float computeDialogsHeaderGlassAlpha(float searchProgress, boolean searchFieldVisible) {
        if (searchFieldVisible) return 0f;
        if (searchProgress <= 0f) return 1f;
        float fade = 1f - searchProgress * 2f;
        return fade <= 0f ? 0f : (fade >= 1f ? 1f : fade);
    }

    /**
     * Suppresses Telegram's rectangular {@code DialogsActivity$ContentView#drawBlurRect} header
     * slab only while native floating ActionBar glass owns the header, allowing Telegram's native
     * search header backdrop to render as soon as search opens.
     */
    public static boolean shouldSuppressDialogsDrawBlurRect(float searchProgress, boolean searchFieldVisible) {
        return !searchFieldVisible && searchProgress <= 0.001f;
    }

    /**
     * Reads {@code DialogsActivity#searchProgress} ({@code 0f..1f}) without requiring Liquid Glass
     * hooks to be active, so both {@link LiquidGlass} and {@code MainWallpaperEngine} share a
     * single cached reflection lookup.
     */
    public static float getDialogsSearchProgress(Object dialogsActivity) {
        if (dialogsActivity == null) return 0f;
        Field f = cachedDialogsSearchProgressField;
        if (f == null && !dialogsSearchProgressChecked) {
            f = MappedReflect.resolveField(dialogsActivity.getClass(), "DialogsActivity", "searchProgress");
            if (f != null && f.getType() == float.class) {
                cachedDialogsSearchProgressField = f;
            }
            if (f != null || ObfuscationManager.peekCurrent() != null) {
                dialogsSearchProgressChecked = true;
            }
        }
        if (f == null) return 0f;
        try {
            float v = f.getFloat(dialogsActivity);
            if (Float.isNaN(v) || v <= 0f) return 0f;
            return Math.min(1f, v);
        } catch (Throwable ignored) {
            return 0f;
        }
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
        if (ConfigManager.liquidGlass != null) {
            ConfigManager.liquidGlass.setIntValue(mode);
        } else if (ConfigPreferences.isInitialized()) {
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

    public static void resetTuning() {
        if (ConfigPreferences.isInitialized()) {
            int[] defaults = PRESET_VALUES[0];
            for (int i = 0; i < TUNING_INT_PREF_KEYS.length; i++) {
                ConfigPreferences.putInt(TUNING_INT_PREF_KEYS[i], defaults[i + 1]);
            }
            ConfigPreferences.putBoolean(PREF_EXPAND_ALL, false);
            ConfigPreferences.putInt(PREF_HEADER_STYLE, DEFAULT_HEADER_STYLE);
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
        if (!loaded || !isSupported()) {
            cachedSnapshot = readSnapshotFromPrefs();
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
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        if (loaded) return;
        synchronized (LiquidGlass.class) {
            if (loaded) return;
            loaded = true;
        }
        installHooks();
        if (getSnapshot().hasActiveOverride) {
            syncGlassEngineSettings();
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

    private static void installHooks() {
        try {
            String hookedLiteMode = hookLiteMode();
            String hookedCanBlurChat = hookSharedConfig();
            String hookedBlurProvider = hookBlurProviderEnabled();
            String hookedBlurNodes = hookBlurNodes();
            boolean hookedShader = hookRuntimeShaderCtor();
            String hookedEffect = hookLiquidGlassEffect();
            String hookedBbd = hookBlurredBackgroundDrawable();
            String hookedHeaderGlass = hookDialogsHeaderGlass();
            String hookedSuppressorDraw = hookNoiseSuppressorDrawInline();
            String hookedBubble = hookMessageDrawable();
            int hookedFragments = hookFragmentResumes();

            String hookMsg = "hooks mode=" + getMode()
                    + " liteMode=" + hookedLiteMode
                    + " canBlurChat=" + hookedCanBlurChat
                    + " blurProvider=" + hookedBlurProvider
                    + " blurNodes=" + hookedBlurNodes
                    + " shader=" + hookedShader
                    + " effect=" + hookedEffect
                    + " bbd=" + hookedBbd
                    + " headerGlass=" + hookedHeaderGlass
                    + " suppressorDraw=" + hookedSuppressorDraw
                    + " bubble=" + hookedBubble
                    + " fragments=" + hookedFragments;
            Logger.l("LiquidGlass: " + hookMsg);
            DiagnosticLogBuffer.recordBreadcrumbDefault("LiquidGlass", hookMsg);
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
            ActionBarGlassSymbols headerSyms = cachedHeaderSymbols;
            if (headerSyms != null && headerSyms.dialogsActivityCls.isInstance(fragment)) {
                syncDialogsHeaderGlass(fragment, getSnapshot());
            }
            int gen = configGeneration;
            Integer last = FRAGMENT_APPLIED_GEN.get(fragment);
            FRAGMENT_APPLIED_GEN.put(fragment, gen);
            boolean activeOverride = getSnapshot().hasActiveOverride;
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
            if (drnM2 == null) {
                drnM2 = MappedReflect.probeInstanceMethod(drnCls, null, "setPrimaryEffectBlur",
                        float.class, RenderEffect.class);
            }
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
            if (gsrnM2 == null) {
                gsrnM2 = MappedReflect.probeInstanceMethod(gsrnCls, null, "setBlur",
                        float.class, RenderEffect.class);
            }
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
                if (opticsActive) {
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
                    try {
                        TuningSnapshot snap = getSnapshot();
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
                try {
                    BbdState state = getOrCreateBbdState(target);
                    boolean currentVal = fAllowed.getBoolean(target);
                    if (!state.hasOrigAllowed || !state.hasAppliedAllowed || currentVal != state.appliedAllowed) {
                        state.origAllowed = currentVal;
                        state.hasOrigAllowed = true;
                    }
                    TuningSnapshot snap = getSnapshot();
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
                    if (allowedChanged || bgChanged || (genChanged && (!firstSight || snap.hasActiveOverride))) {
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

    @RequiresApi(Build.VERSION_CODES.S)
    private static String hookDialogsHeaderGlass() {
        Class<?> cvCls = ClassLoad.getClass(ClassNames.DIALOGS_CONTENT_VIEW, Utils.classLoader, false);
        Class<?> daCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        Class<?> bfCls = ClassLoad.getClass(ClassNames.BASE_FRAGMENT, Utils.classLoader, false);
        Class<?> abCls = ClassLoad.getClass(ClassNames.ACTION_BAR, Utils.classLoader, false);
        Class<?> factoryCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_FACTORY, Utils.classLoader, false);
        Class<?> colorProviderCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_COLOR_PROVIDER, Utils.classLoader, false);
        Class<?> providerImplCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_PROVIDER_IMPL, Utils.classLoader, false);
        if (cvCls == null || daCls == null || bfCls == null || abCls == null
                || factoryCls == null || colorProviderCls == null || providerImplCls == null) {
            return null;
        }

        Method drawBlurMethod = MappedReflect.probeInstanceMethod(
                cvCls, "DialogsActivity$ContentView", "drawBlurRect",
                Canvas.class, float.class, Rect.class, Paint.class, boolean.class);
        if (drawBlurMethod == null) {
            drawBlurMethod = MappedReflect.probeInstanceMethod(
                    cvCls, "DialogsActivity$ContentView", "drawBlurRect",
                    Canvas.class, float.class, Rect.class, Paint.class);
        }
        Field daField = MappedReflect.resolveField(cvCls, "DialogsActivity$ContentView", "this$0");
        if (drawBlurMethod == null || daField == null || Modifier.isStatic(daField.getModifiers())
                || !daCls.isAssignableFrom(daField.getType())) {
            return null;
        }

        Field daActionBarField = MappedReflect.resolveField(bfCls, "BaseFragment", "actionBar");
        Field daResourceProviderField = MappedReflect.resolveField(bfCls, "BaseFragment", "resourceProvider");
        Field daFactoryGlassField = MappedReflect.resolveField(daCls, "DialogsActivity", "iBlur3FactoryGlass");
        Method abSetupGlass = MappedReflect.resolveInstanceMethod(
                abCls, "ActionBar", "setupGlass", factoryCls, colorProviderCls, boolean.class);
        Field abGlassEnabled = MappedReflect.resolveField(abCls, "ActionBar", "glassEnabled");
        Field abGlassTitle = MappedReflect.resolveField(abCls, "ActionBar", "glassTitleDrawable");
        Field abGlassBack = MappedReflect.resolveField(abCls, "ActionBar", "glassBackDrawable");
        Field abGlassMenu = MappedReflect.resolveField(abCls, "ActionBar", "glassMenuDrawable");
        if (daActionBarField == null || daFactoryGlassField == null || abSetupGlass == null
                || abGlassEnabled == null || abGlassEnabled.getType() != boolean.class
                || abGlassTitle == null || abGlassBack == null || abGlassMenu == null
                || !factoryCls.isAssignableFrom(daFactoryGlassField.getType())) {
            return null;
        }

        Method providerActionBarGlass = findStaticSingleArgMethod(
                providerImplCls, Obfuscate.getMethodName("BlurredBackgroundProviderImpl", "actionBarGlass"), colorProviderCls);
        if (providerActionBarGlass == null) return null;

        Field abGlassFactory = MappedReflect.resolveField(abCls, "ActionBar", "glassFactory");
        Field abGlassColorProvider = MappedReflect.resolveField(abCls, "ActionBar", "glassColorProvider");
        Field abMenu = MappedReflect.resolveField(abCls, "ActionBar", "menu");
        Field abActionMode = MappedReflect.resolveField(abCls, "ActionBar", "actionMode");
        Field abBackButton = MappedReflect.resolveField(abCls, "ActionBar", "backButtonImageView");
        Method abUpdateColors = MappedReflect.probeInstanceMethod(abCls, "ActionBar", "updateColors");
        Class<?> abmCls = ClassLoad.getClass(ClassNames.ACTION_BAR_MENU, Utils.classLoader, false);
        Method abMenuSetGlassMode = abmCls != null
                ? MappedReflect.probeInstanceMethod(abmCls, "ActionBarMenu", "setGlassMode", boolean.class)
                : null;
        Class<?> bbdCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_DRAWABLE, Utils.classLoader, false);
        Method factoryCreate = findFactoryCreateMethod(
                factoryCls, Obfuscate.getMethodName("BlurredBackgroundDrawableViewFactory", "create"),
                colorProviderCls, bbdCls);
        Method bbdSetColorProvider = findSingleArgSetter(
                bbdCls, Obfuscate.getMethodName("BlurredBackgroundDrawable", "setColorProvider"), colorProviderCls);
        Method bbdSetPadding = bbdCls != null
                ? MappedReflect.probeInstanceMethod(bbdCls, "BlurredBackgroundDrawable", "setPadding", int.class)
                : null;
        Method bbdSetRadius = bbdCls != null
                ? MappedReflect.probeInstanceMethod(bbdCls, "BlurredBackgroundDrawable", "setRadius", float.class)
                : null;
        Method bbdUpdateColors = bbdCls != null
                ? MappedReflect.probeInstanceMethod(bbdCls, "BlurredBackgroundDrawable", "updateColors")
                : null;

        ActionBarGlassSymbols syms = new ActionBarGlassSymbols(
                daCls, daActionBarField, daResourceProviderField, daFactoryGlassField,
                providerActionBarGlass, abSetupGlass, abGlassEnabled, abGlassTitle, abGlassBack, abGlassMenu,
                abGlassFactory, abGlassColorProvider, abMenu, abActionMode, abBackButton,
                abUpdateColors, abMenuSetGlassMode,
                factoryCreate, bbdSetColorProvider, bbdSetPadding, bbdSetRadius, bbdUpdateColors);
        cachedHeaderSymbols = syms;

        Method daCreateView = MappedReflect.probeInstanceMethod(daCls, "DialogsActivity", "createView", Context.class);
        if (daCreateView != null) {
            HMethod.hookMethod(daCreateView, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject != null) {
                        syncDialogsHeaderGlass(param.thisObject, getSnapshot());
                    }
                }
            });
        }

        Method daCreateActionMode = MappedReflect.probeInstanceMethod(
                daCls, "DialogsActivity", "createActionMode", String.class);
        if (daCreateActionMode != null) {
            HMethod.hookMethod(daCreateActionMode, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    Object da = param.thisObject;
                    if (da == null) return;
                    DialogsHeaderState state = LIVE_DIALOGS_HEADERS.get(da);
                    if (state != null && state.activeStyle != HEADER_STYLE_OFF) {
                        ViewGroup ab = getDialogsActionBar(syms, da);
                        if (ab != null) {
                            try {
                                View am = getFieldView(syms.abActionMode, ab);
                                if (am != null) {
                                    if (!state.savedActionModeBg) {
                                        state.origActionModeBg = am.getBackground();
                                        state.savedActionModeBg = true;
                                    }
                                    am.setBackground(null);
                                    syncActionModeGlassInset(am, state, state.activeStyle == HEADER_STYLE_PILLS);
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            });
        }

        if (abUpdateColors != null && bbdUpdateColors != null) {
            HMethod.hookMethod(abUpdateColors, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof View)) return;
                    Object da = GLASS_ACTION_BAR_TO_DIALOGS.get(param.thisObject);
                    if (da == null) return;
                    DialogsHeaderState state = LIVE_DIALOGS_HEADERS.get(da);
                    if (state != null && state.activeStyle == HEADER_STYLE_BAR && state.glassBarDrawable != null) {
                        try {
                            syms.bbdUpdateColors.invoke(state.glassBarDrawable);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            });
        }

        Method abDispatchDraw = ReflectHelper.findMethodInHierarchy(abCls, "dispatchDraw", false, Canvas.class);
        if (abDispatchDraw != null) {
            HMethod.hookMethod(abDispatchDraw, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof View)) return;
                    View ab = (View) param.thisObject;
                    Object da = GLASS_ACTION_BAR_TO_DIALOGS.get(ab);
                    if (da == null) return;
                    DialogsHeaderState state = LIVE_DIALOGS_HEADERS.get(da);
                    if (state == null || state.activeStyle == HEADER_STYLE_OFF) return;
                    try {
                        float sp = getDialogsSearchProgress(da);
                        boolean sfv = MappedReflect.getBoolean(ab, "ActionBar", "isSearchFieldVisible", false);
                        float factor = computeDialogsHeaderGlassAlpha(sp, sfv);
                        state.lastHeaderGlassAlpha = factor;
                        if (state.activeStyle == HEADER_STYLE_BAR) {
                            Drawable barDr = state.glassBarDrawable;
                            if (barDr != null && factor > 0.001f
                                    && param.args != null && param.args.length > 0
                                    && param.args[0] instanceof Canvas) {
                                int w = ab.getWidth();
                                int h = ab.getHeight();
                                if (w > 0 && h > 0) {
                                    barDr.setBounds(0, 0, w, h);
                                    barDr.setAlpha(clamp(Math.round(255f * factor), 0, 255));
                                    barDr.draw((Canvas) param.args[0]);
                                }
                            }
                            return;
                        }
                        if (factor <= 0.001f) {
                            Object titleDr = syms.abGlassTitle.get(ab);
                            Object backDr = syms.abGlassBack.get(ab);
                            Object menuDr = syms.abGlassMenu.get(ab);
                            if (titleDr != null || backDr != null || menuDr != null) {
                                param.setObjectExtra(EXTRA_HIDDEN_HEADER_GLASS, new Object[]{titleDr, backDr, menuDr});
                                if (titleDr != null) syms.abGlassTitle.set(ab, null);
                                if (backDr != null) syms.abGlassBack.set(ab, null);
                                if (menuDr != null) syms.abGlassMenu.set(ab, null);
                            }
                        } else if (factor < 0.999f || state.headerGlassAlphaMutated) {
                            int alpha = clamp(Math.round(255f * factor), 0, 255);
                            Object titleDr = syms.abGlassTitle.get(ab);
                            if (titleDr instanceof Drawable) ((Drawable) titleDr).setAlpha(alpha);
                            Object backDr = syms.abGlassBack.get(ab);
                            if (backDr instanceof Drawable) ((Drawable) backDr).setAlpha(alpha);
                            state.headerGlassAlphaMutated = factor < 0.999f;
                        }
                    } catch (Throwable ignored) {
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    Object extra = param.getObjectExtra(EXTRA_HIDDEN_HEADER_GLASS);
                    if (!(extra instanceof Object[]) || !(param.thisObject instanceof View)) return;
                    Object[] saved = (Object[]) extra;
                    if (saved.length < 3) return;
                    View ab = (View) param.thisObject;
                    try {
                        if (saved[0] != null) syms.abGlassTitle.set(ab, saved[0]);
                        if (saved[1] != null) syms.abGlassBack.set(ab, saved[1]);
                        if (saved[2] != null) syms.abGlassMenu.set(ab, saved[2]);
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        final Field fDa = daField;
        final boolean isFiveArg = drawBlurMethod.getParameterTypes().length == 5;
        drawBlurMethod.setAccessible(true);
        HMethod.hookMethod(drawBlurMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.thisObject == null || param.args == null || param.args.length < 4) {
                    return;
                }
                if (isFiveArg && !Boolean.TRUE.equals(param.args[4])) {
                    return;
                }
                try {
                    Object da = fDa.get(param.thisObject);
                    if (da == null) return;
                    if (syncDialogsHeaderGlass(da, getSnapshot()) != HEADER_STYLE_OFF) {
                        ViewGroup ab = getDialogsActionBar(syms, da);
                        float sp = getDialogsSearchProgress(da);
                        boolean sfv = ab != null && MappedReflect.getBoolean(ab, "ActionBar", "isSearchFieldVisible", false);
                        DialogsHeaderState state = LIVE_DIALOGS_HEADERS.get(da);
                        if (ab != null && state != null
                                && Math.abs(state.lastHeaderGlassAlpha - computeDialogsHeaderGlassAlpha(sp, sfv)) > 0.001f) {
                            ab.invalidate();
                        }
                        if (shouldSuppressDialogsDrawBlurRect(sp, sfv)) {
                            param.setResult(null);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        });
        return abCls.getName() + "#" + abSetupGlass.getName()
                + "(" + daFactoryGlassField.getName() + "," + providerActionBarGlass.getName()
                + ",bar=" + syms.canBuildBarDrawable() + ")";
    }

    private static Method findStaticSingleArgMethod(Class<?> cls, String name, Class<?> returnBase) {
        if (cls == null || name == null) return null;
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || !name.equals(m.getName())) continue;
            if (m.getParameterTypes().length == 1 && !m.getParameterTypes()[0].isPrimitive()
                    && (returnBase == null || returnBase.isAssignableFrom(m.getReturnType()))) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Method findFactoryCreateMethod(
            Class<?> factoryCls, String name, Class<?> colorProviderCls, Class<?> bbdCls) {
        if (factoryCls == null || name == null || bbdCls == null) return null;
        for (Method m : factoryCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || !name.equals(m.getName())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 3 && pt[0] == View.class && pt[2] == boolean.class
                    && (colorProviderCls == null || pt[1].isAssignableFrom(colorProviderCls))
                    && bbdCls.isAssignableFrom(m.getReturnType())) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Method findSingleArgSetter(Class<?> cls, String name, Class<?> valueCls) {
        if (cls == null || name == null) return null;
        for (Method m : cls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || !name.equals(m.getName())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 1 && m.getReturnType() == void.class
                    && (valueCls == null || pt[0].isAssignableFrom(valueCls))) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static ViewGroup getDialogsActionBar(ActionBarGlassSymbols syms, Object da) {
        if (syms == null || da == null) return null;
        try {
            Object ab = syms.daActionBarField.get(da);
            return ab instanceof ViewGroup ? (ViewGroup) ab : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static View getFieldView(Field f, Object target) throws IllegalAccessException {
        if (f == null || target == null) return null;
        Object val = f.get(target);
        return val instanceof View ? (View) val : null;
    }

    private static void setActionBarMenuGlassMode(ActionBarGlassSymbols syms, View menuView, boolean glass) {
        if (syms.abMenuSetGlassMode == null || menuView == null) return;
        if (!syms.abMenuSetGlassMode.getDeclaringClass().isInstance(menuView)) return;
        try {
            syms.abMenuSetGlassMode.invoke(menuView, glass);
        } catch (Throwable ignored) {
        }
    }

    private static void syncActionModeGlassInset(View am, DialogsHeaderState state, boolean active) {
        if (!(am instanceof ViewGroup) || state == null) return;
        ViewGroup group = (ViewGroup) am;
        if (group.getChildCount() == 0) return;
        View first = group.getChildAt(0);
        if (first == null || !(first.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) first.getLayoutParams();
        if (!state.savedActionModeFirstLeftMargin) {
            state.origActionModeFirstLeftMargin = lp.leftMargin;
            state.savedActionModeFirstLeftMargin = true;
        }
        float density = first.getResources().getDisplayMetrics().density;
        int targetLeft = active
                ? state.origActionModeFirstLeftMargin + Math.round(14f * density)
                : state.origActionModeFirstLeftMargin;
        if (lp.leftMargin != targetLeft) {
            lp.leftMargin = targetLeft;
            first.setLayoutParams(lp);
        }
    }

    private static boolean resolveNativeCanBlurChat() {
        Method m = cachedCanBlurChatMethod;
        if (m == null) return true;
        try {
            return Boolean.TRUE.equals(m.invoke(null));
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static void captureOriginalActionBarState(
            ViewGroup ab, ActionBarGlassSymbols syms, DialogsHeaderState state)
            throws IllegalAccessException {
        if (state.origStateSaved) return;
        state.origClipChildren = ab.getClipChildren();
        View menu = getFieldView(syms.abMenu, ab);
        if (menu != null) {
            state.origMenuTx = menu.getTranslationX();
            state.hasOrigMenuTx = true;
        }
        View back = getFieldView(syms.abBackButton, ab);
        if (back != null) {
            state.origBackTx = back.getTranslationX();
            state.hasOrigBackTx = true;
        }
        View am = getFieldView(syms.abActionMode, ab);
        if (am != null && !state.savedActionModeBg) {
            state.origActionModeBg = am.getBackground();
            state.savedActionModeBg = true;
        }
        state.origStateSaved = true;
    }

    private static boolean ensureGlassFactoryAndProvider(
            Object da, ActionBarGlassSymbols syms, DialogsHeaderState state) throws Exception {
        if (state.glassFactory != null && state.glassColorProvider != null) {
            return true;
        }
        Object factory = syms.daFactoryGlassField.get(da);
        if (factory == null) return false;
        Object rp = syms.daResourceProviderField != null ? syms.daResourceProviderField.get(da) : null;
        Object colorProvider = syms.providerActionBarGlass.invoke(null, rp);
        if (colorProvider == null) return false;
        state.glassFactory = factory;
        state.glassColorProvider = colorProvider;
        return true;
    }

    private static void restoreFloatingPillsLayout(
            ViewGroup ab, ActionBarGlassSymbols syms, DialogsHeaderState state, boolean keepActionModeTransparent)
            throws IllegalAccessException {
        if (state.headerGlassAlphaMutated) {
            if (state.glassTitleDrawable instanceof Drawable) {
                ((Drawable) state.glassTitleDrawable).setAlpha(255);
            }
            if (state.glassBackDrawable instanceof Drawable) {
                ((Drawable) state.glassBackDrawable).setAlpha(255);
            }
            state.headerGlassAlphaMutated = false;
        }
        syms.abGlassEnabled.setBoolean(ab, false);
        syms.abGlassTitle.set(ab, null);
        syms.abGlassBack.set(ab, null);
        syms.abGlassMenu.set(ab, null);
        if (state.origStateSaved) {
            ab.setClipChildren(state.origClipChildren);
        }

        View menu = getFieldView(syms.abMenu, ab);
        if (menu != null) {
            if (state.hasOrigMenuTx) menu.setTranslationX(state.origMenuTx);
            setActionBarMenuGlassMode(syms, menu, false);
        }
        View am = getFieldView(syms.abActionMode, ab);
        if (am != null) {
            am.setTranslationX(0f);
            setActionBarMenuGlassMode(syms, am, false);
            if (keepActionModeTransparent) {
                if (!state.savedActionModeBg) {
                    state.origActionModeBg = am.getBackground();
                    state.savedActionModeBg = true;
                }
                am.setBackground(null);
            } else if (state.savedActionModeBg) {
                am.setBackground(state.origActionModeBg);
            }
            syncActionModeGlassInset(am, state, false);
        }
        View back = getFieldView(syms.abBackButton, ab);
        if (back != null && state.hasOrigBackTx) {
            back.setTranslationX(state.origBackTx);
        }
    }

    private static int syncDialogsHeaderGlass(Object da, TuningSnapshot snap) {
        ActionBarGlassSymbols syms = cachedHeaderSymbols;
        if (syms == null || da == null) return HEADER_STYLE_OFF;
        ViewGroup ab = getDialogsActionBar(syms, da);
        if (ab == null) return HEADER_STYLE_OFF;

        int desired = resolveEffectiveHeaderStyle(
                snap.mode, snap.headerStyle, snap.mode != MODE_DEFAULT || resolveNativeCanBlurChat());
        if (desired == HEADER_STYLE_BAR && !syms.canBuildBarDrawable()) {
            desired = HEADER_STYLE_OFF;
        }

        DialogsHeaderState state;
        synchronized (LIVE_DIALOGS_HEADERS) {
            state = LIVE_DIALOGS_HEADERS.get(da);
            if (state == null || state.actionBarRef.get() != ab) {
                state = new DialogsHeaderState(ab);
                LIVE_DIALOGS_HEADERS.put(da, state);
            }
        }

        try {
            if (state.activeStyle == desired) {
                if (desired == HEADER_STYLE_OFF) return HEADER_STYLE_OFF;
                if (desired == HEADER_STYLE_PILLS
                        && syms.abGlassEnabled.getBoolean(ab) && syms.abGlassTitle.get(ab) != null) {
                    return HEADER_STYLE_PILLS;
                }
                if (desired == HEADER_STYLE_BAR && state.glassBarDrawable != null) {
                    return HEADER_STYLE_BAR;
                }
            }

            if (desired == HEADER_STYLE_PILLS) {
                captureOriginalActionBarState(ab, syms, state);
                if (!ensureGlassFactoryAndProvider(da, syms, state)) return state.activeStyle;
                if (!state.pillsConfigured) {
                    syms.abSetupGlass.invoke(ab, state.glassFactory, state.glassColorProvider, Boolean.FALSE);
                    View am = getFieldView(syms.abActionMode, ab);
                    if (am != null) {
                        am.setBackground(null);
                        syncActionModeGlassInset(am, state, true);
                    }
                    state.glassTitleDrawable = syms.abGlassTitle.get(ab);
                    state.glassBackDrawable = syms.abGlassBack.get(ab);
                    state.glassMenuDrawable = syms.abGlassMenu.get(ab);
                    state.pillsConfigured = true;
                } else {
                    ab.setBackground(null);
                    ab.setClipChildren(false);
                    syms.abGlassEnabled.setBoolean(ab, true);
                    syms.abGlassTitle.set(ab, state.glassTitleDrawable);
                    syms.abGlassBack.set(ab, state.glassBackDrawable);
                    syms.abGlassMenu.set(ab, state.glassMenuDrawable);
                    if (syms.abGlassFactory != null) syms.abGlassFactory.set(ab, state.glassFactory);
                    if (syms.abGlassColorProvider != null) syms.abGlassColorProvider.set(ab, state.glassColorProvider);

                    float density = ab.getResources().getDisplayMetrics().density;
                    float menuTx = -Math.round(10f * density);
                    View menu = getFieldView(syms.abMenu, ab);
                    if (menu != null) {
                        menu.setTranslationX(menuTx);
                        setActionBarMenuGlassMode(syms, menu, true);
                    }
                    View am = getFieldView(syms.abActionMode, ab);
                    if (am != null) {
                        am.setTranslationX(menuTx);
                        setActionBarMenuGlassMode(syms, am, true);
                        if (!state.savedActionModeBg) {
                            state.origActionModeBg = am.getBackground();
                            state.savedActionModeBg = true;
                        }
                        am.setBackground(null);
                        syncActionModeGlassInset(am, state, true);
                    }
                    View back = getFieldView(syms.abBackButton, ab);
                    if (back != null) {
                        back.setTranslationX(Math.round(2f * density));
                    }
                }
                if (syms.abUpdateColors != null) {
                    syms.abUpdateColors.invoke(ab);
                }
                GLASS_ACTION_BAR_TO_DIALOGS.put(ab, da);
                state.activeStyle = HEADER_STYLE_PILLS;
            } else if (desired == HEADER_STYLE_BAR) {
                captureOriginalActionBarState(ab, syms, state);
                if (!ensureGlassFactoryAndProvider(da, syms, state)) return state.activeStyle;
                restoreFloatingPillsLayout(ab, syms, state, true);
                ab.setBackground(null);
                if (state.glassBarDrawable == null) {
                    Object dr = syms.factoryCreate.invoke(state.glassFactory, ab, null, Boolean.FALSE);
                    if (dr instanceof Drawable) {
                        syms.bbdSetColorProvider.invoke(dr, state.glassColorProvider);
                        syms.bbdSetPadding.invoke(dr, 0);
                        syms.bbdSetRadius.invoke(dr, 0f);
                        state.glassBarDrawable = (Drawable) dr;
                    }
                }
                if (state.glassBarDrawable == null) return state.activeStyle;
                if (syms.bbdUpdateColors != null) {
                    syms.bbdUpdateColors.invoke(state.glassBarDrawable);
                }
                GLASS_ACTION_BAR_TO_DIALOGS.put(ab, da);
                state.activeStyle = HEADER_STYLE_BAR;
            } else {
                GLASS_ACTION_BAR_TO_DIALOGS.remove(ab);
                restoreFloatingPillsLayout(ab, syms, state, false);
                state.lastHeaderGlassAlpha = 1f;
                state.activeStyle = HEADER_STYLE_OFF;
            }

            ab.requestLayout();
            ab.invalidate();
            ViewParent parent = ab.getParent();
            if (parent instanceof View) {
                ((View) parent).invalidate();
            }
            return state.activeStyle;
        } catch (Throwable t) {
            Logger.e(t);
            return state.activeStyle;
        }
    }

    private static void syncAllLiveDialogsHeaders() {
        List<Object> targets;
        synchronized (LIVE_DIALOGS_HEADERS) {
            if (LIVE_DIALOGS_HEADERS.isEmpty()) return;
            targets = new ArrayList<>(LIVE_DIALOGS_HEADERS.keySet());
        }
        TuningSnapshot snap = getSnapshot();
        for (Object da : targets) {
            if (da != null) {
                syncDialogsHeaderGlass(da, snap);
            }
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
                if (snap.mode == MODE_OFF || snap.mode == MODE_NO_BLUR
                        || (!snap.hasActiveOverride && !DesignConfig.isMainWallpaperEnabled())) {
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
        cachedSnapshot = readSnapshotFromPrefs();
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
            syncAllLiveDialogsHeaders();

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
