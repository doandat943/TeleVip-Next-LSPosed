package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import java.util.Locale;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Dedicated bottom sheet for configuring Telegram's Liquid Glass engine (Android 13+):
 * <ul>
 *     <li>Pinned real-time optical preview (floating glass pill + translucent chat bubble reacting
 *         live to opacity, refraction intensity, edge lens thickness, refractive index, and
 *         chromatic RGB dispersion)</li>
 *     <li>1-tap Glass Mode selector (Default, On, Off, Disable Blur) &amp; Style Presets</li>
 *     <li>Logically grouped Translucency, Lens &amp; Optics, and Coverage &amp; Reset cards</li>
 * </ul>
 */
public final class LiquidGlassSheet {

    private static final UiOptionSpec OPT_MODE =
            UiOptionSpec.of("Mode", Keys.LiquidGlassMode);
    private static final UiOptionSpec OPT_PRESET =
            UiOptionSpec.of("Preset", Keys.LiquidGlassPreset);
    private static final UiOptionSpec OPT_OPACITY =
            UiOptionSpec.of("Opacity", Keys.LiquidGlassOpacity);
    private static final UiOptionSpec OPT_BLUR =
            UiOptionSpec.of("Blur", Keys.LiquidGlassBlur);
    private static final UiOptionSpec OPT_BUBBLE_OPACITY =
            UiOptionSpec.of("BubbleOpacity", Keys.LiquidGlassBubbleOpacity);
    private static final UiOptionSpec OPT_INTENSITY =
            UiOptionSpec.of("Intensity", Keys.LiquidGlassIntensity);
    private static final UiOptionSpec OPT_THICKNESS =
            UiOptionSpec.of("Thickness", Keys.LiquidGlassThickness);
    private static final UiOptionSpec OPT_REFRACT_INDEX =
            UiOptionSpec.of("RefractIndex", Keys.LiquidGlassRefractIndex);
    private static final UiOptionSpec OPT_CHROMATIC =
            UiOptionSpec.of("Chromatic", Keys.LiquidGlassChromatic);
    private static final UiOptionSpec OPT_RIM =
            UiOptionSpec.of("Rim", Keys.LiquidGlassRim);
    private static final UiOptionSpec OPT_EXPAND_ALL =
            UiOptionSpec.of("ExpandAll", Keys.LiquidGlassExpandAll, Keys.LiquidGlassExpandAllDesc);
    private static final UiOptionSpec OPT_HEADER =
            UiOptionSpec.of("Header", Keys.LiquidGlassHeader, Keys.LiquidGlassHeaderDesc);
    private static final UiOptionSpec OPT_RESET =
            UiOptionSpec.of("Reset", Keys.LiquidGlassReset);

    public static final UiSheetSpec SPEC = UiSheetSpec
            .card(Keys.LiquidGlass, UiSheetSpec.TAB_APPEARANCE, Keys.LiquidGlass)
            .keywords("liquid glass blur frost refraction chromatic aberration rim opacity frosted ios translucent")
            .options(
                    OPT_MODE,
                    OPT_PRESET,
                    OPT_OPACITY,
                    OPT_BLUR,
                    OPT_BUBBLE_OPACITY,
                    OPT_INTENSITY,
                    OPT_THICKNESS,
                    OPT_REFRACT_INDEX,
                    OPT_CHROMATIC,
                    OPT_RIM,
                    OPT_EXPAND_ALL,
                    OPT_HEADER,
                    OPT_RESET)
            .build();

    private LiquidGlassSheet() {}

    public static String resolveSummaryLabel() {
        return LiquidGlass.formatSummaryLabel(
                LiquidGlass.getMode(),
                LiquidGlass.detectActivePreset(),
                LiquidGlass.isDefaultTuning(),
                Translator.get(Keys.LiquidGlassDefault),
                Translator.get(Keys.LiquidGlassOn),
                Translator.get(Keys.LiquidGlassOff),
                Translator.get(Keys.LiquidGlassNoBlur),
                Translator.get(Keys.LiquidGlassPresetIos),
                Translator.get(Keys.LiquidGlassPresetCrystal),
                Translator.get(Keys.LiquidGlassPresetSubtle),
                Translator.get(Keys.LiquidGlassPresetCustom));
    }

    public static void show(Context ctx, UiDesign.Palette p, final Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            final boolean rtl = Translator.isRtl();
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity,
                    p,
                    mediumTf,
                    Translator.get(Keys.LiquidGlass),
                    0.90f,
                    680).setStartExpanded(true);
            final UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);

            // Pinned Real-Time Optical Preview Banner
            final FrameLayout previewWrap = new FrameLayout(activity);
            final float previewRadius = AndroidHelpers.dp(activity, p.cardRadiusDp);
            previewWrap.setClipToOutline(true);
            previewWrap.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), previewRadius);
                }
            });

            final GlassOpticsPreviewView opticsPreview = new GlassOpticsPreviewView(activity, p);
            previewWrap.addView(opticsPreview, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            final TextView previewBadge = new TextView(activity);
            previewBadge.setTextColor(Color.WHITE);
            previewBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            previewBadge.setTypeface(mediumTf);
            previewBadge.setSingleLine(true);
            previewBadge.setPadding(AndroidHelpers.dp(activity, 9), AndroidHelpers.dp(activity, 3.5f), AndroidHelpers.dp(activity, 9), AndroidHelpers.dp(activity, 3.5f));
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(AndroidHelpers.dp(activity, 9));
            badgeBg.setColor(Color.argb(148, 12, 18, 32));
            badgeBg.setStroke(Math.max(1, AndroidHelpers.dp(activity, 0.7f)), Color.argb(72, 255, 255, 255));
            previewBadge.setBackground(badgeBg);
            FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | (rtl ? Gravity.LEFT : Gravity.RIGHT));
            badgeLp.setMargins(AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8));
            previewWrap.addView(previewBadge, badgeLp);

            LinearLayout.LayoutParams pinnedLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 98));
            pinnedLp.setMargins(AndroidHelpers.dp(activity, 14), 0, AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
            sheet.addPinnedHeader(previewWrap, pinnedLp);
            ui.bindMaster(previewWrap);

            LinearLayout content = sheet.content;

            // Live state holder for smooth 60fps preview updates during drag
            final int[] liveVals = new int[]{
                    LiquidGlass.getMode(),
                    LiquidGlass.getOpacity(),
                    LiquidGlass.getBubbleOpacity(),
                    LiquidGlass.getIntensity(),
                    LiquidGlass.getThickness(),
                    LiquidGlass.getRefractIndex(),
                    LiquidGlass.getChromatic(),
                    LiquidGlass.getBlur(),
                    LiquidGlass.getRim()
            };

            final UiSheetComponents.SliderRow[] sliderRows = new UiSheetComponents.SliderRow[8];
            final java.util.function.IntSupplier[] sliderGetters = new java.util.function.IntSupplier[8];
            final Runnable[] refreshUiState = new Runnable[1];

            // 1. Mode & Presets Card
            LinearLayout modeCard = ui.card();

            final String[] modeLabels = new String[]{
                    Translator.get(Keys.LiquidGlassDefault),
                    Translator.get(Keys.LiquidGlassOn),
                    Translator.get(Keys.LiquidGlassOff),
                    Translator.get(Keys.LiquidGlassNoBlur)
            };
            final UiSheetComponents.ChipGridRow modeGridRow = ui.chipGrid(
                    modeCard, OPT_MODE, modeLabels, new int[]{2, 2},
                    LiquidGlass::getMode,
                    idx -> {
                        LiquidGlass.setMode(idx);
                        liveVals[0] = LiquidGlass.getMode();
                        refreshUiState[0].run();
                        if (onChanged != null) onChanged.run();
                    },
                    false);

            UiSheetComponents.addCardHint(activity, p, rtl, modeCard,
                    Translator.getOrDefault(Keys.LiquidGlass + "Desc", ""));

            final int[] presetIds = new int[]{
                    LiquidGlass.PRESET_DEFAULT,
                    LiquidGlass.PRESET_IOS26,
                    LiquidGlass.PRESET_CRYSTAL,
                    LiquidGlass.PRESET_SUBTLE
            };
            final String[] presetLabels = new String[]{
                    Translator.get(Keys.LiquidGlassPresetDefault),
                    Translator.get(Keys.LiquidGlassPresetIos),
                    Translator.get(Keys.LiquidGlassPresetCrystal),
                    Translator.get(Keys.LiquidGlassPresetSubtle)
            };
            final UiSheetComponents.ChipGridRow presetGridRow = ui.chipGrid(
                    modeCard, OPT_PRESET, presetLabels, new int[]{2, 2},
                    () -> {
                        int m = LiquidGlass.getMode();
                        if (m != LiquidGlass.MODE_DEFAULT && m != LiquidGlass.MODE_ON) return -1;
                        int active = LiquidGlass.detectActivePreset();
                        for (int i = 0; i < presetIds.length; i++) {
                            if (presetIds[i] == active) return i;
                        }
                        return -1;
                    },
                    idx -> {
                        LiquidGlass.applyPreset(presetIds[idx]);
                        syncLiveValsFromPrefs(liveVals);
                        for (int i = 0; i < sliderRows.length; i++) {
                            sliderRows[i].syncValue(sliderGetters[i].getAsInt());
                        }
                        refreshUiState[0].run();
                        if (onChanged != null) onChanged.run();
                    },
                    true);
            content.addView(modeCard, UiSheetComponents.matchWrap());

            // 2. Translucency Card (Glass Tint Opacity + Blur + Message Bubble Opacity)
            final LinearLayout translucencyCard = ui.card();
            ui.sectionHeader(translucencyCard, Keys.LiquidGlassSectionTranslucency,
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_GLASS);

            sliderGetters[0] = LiquidGlass::getOpacity;
            sliderRows[0] = addGlassSlider(
                    ui, translucencyCard, OPT_OPACITY,
                    LiquidGlass.OPACITY_MIN, LiquidGlass.OPACITY_MAX, 5,
                    sliderGetters[0], LiquidGlass::setOpacity, v -> v + "%",
                    liveVals, 1, opticsPreview, refreshUiState, onChanged);

            sliderGetters[1] = LiquidGlass::getBlur;
            sliderRows[1] = addGlassSlider(
                    ui, translucencyCard, OPT_BLUR,
                    LiquidGlass.BLUR_MIN, LiquidGlass.BLUR_MAX, 5,
                    sliderGetters[1], LiquidGlass::setBlur, v -> v + "%",
                    liveVals, 7, opticsPreview, refreshUiState, onChanged);

            sliderGetters[2] = LiquidGlass::getBubbleOpacity;
            sliderRows[2] = addGlassSlider(
                    ui, translucencyCard, OPT_BUBBLE_OPACITY,
                    LiquidGlass.BUBBLE_OPACITY_MIN, LiquidGlass.BUBBLE_OPACITY_MAX, 5,
                    sliderGetters[2], LiquidGlass::setBubbleOpacity, v -> v + "%",
                    liveVals, 2, opticsPreview, refreshUiState, onChanged);
            content.addView(translucencyCard, UiSheetComponents.topMarginLp(activity, 12));

            // 3. Lens & Optics Card (Refraction Intensity, Edge Thickness, Refractive Index, Chromatic Dispersion, Rim Glow)
            final LinearLayout opticsCard = ui.card();
            ui.sectionHeader(opticsCard, Keys.LiquidGlassSectionOptics,
                    Color.rgb(124, 77, 255), UiVectorIcons.ICON_SPARKLES);

            sliderGetters[3] = LiquidGlass::getIntensity;
            sliderRows[3] = addGlassSlider(
                    ui, opticsCard, OPT_INTENSITY,
                    LiquidGlass.INTENSITY_MIN, LiquidGlass.INTENSITY_MAX, 5,
                    sliderGetters[3], LiquidGlass::setIntensity, v -> v + "%",
                    liveVals, 3, opticsPreview, refreshUiState, onChanged);

            sliderGetters[4] = LiquidGlass::getThickness;
            sliderRows[4] = addGlassSlider(
                    ui, opticsCard, OPT_THICKNESS,
                    LiquidGlass.THICKNESS_MIN, LiquidGlass.THICKNESS_MAX, 5,
                    sliderGetters[4], LiquidGlass::setThickness, v -> v + "%",
                    liveVals, 4, opticsPreview, refreshUiState, onChanged);

            sliderGetters[5] = LiquidGlass::getRefractIndex;
            sliderRows[5] = addGlassSlider(
                    ui, opticsCard, OPT_REFRACT_INDEX,
                    LiquidGlass.REFRACT_INDEX_MIN, LiquidGlass.REFRACT_INDEX_MAX, 5,
                    sliderGetters[5], LiquidGlass::setRefractIndex,
                    v -> String.format(Locale.US, "%.2fx", v / 100f),
                    liveVals, 5, opticsPreview, refreshUiState, onChanged);

            sliderGetters[6] = LiquidGlass::getChromatic;
            sliderRows[6] = addGlassSlider(
                    ui, opticsCard, OPT_CHROMATIC,
                    LiquidGlass.CHROMATIC_MIN, LiquidGlass.CHROMATIC_MAX, 5,
                    sliderGetters[6], LiquidGlass::setChromatic, v -> v + "%",
                    liveVals, 6, opticsPreview, refreshUiState, onChanged);

            sliderGetters[7] = LiquidGlass::getRim;
            sliderRows[7] = addGlassSlider(
                    ui, opticsCard, OPT_RIM,
                    LiquidGlass.RIM_MIN, LiquidGlass.RIM_MAX, 5,
                    sliderGetters[7], LiquidGlass::setRim, v -> v + "%",
                    liveVals, 8, opticsPreview, refreshUiState, onChanged);
            content.addView(opticsCard, UiSheetComponents.topMarginLp(activity, 12));

            // 4. Coverage & Reset Card
            LinearLayout coverageCard = ui.card();
            ui.sectionHeader(coverageCard, Keys.LiquidGlassSectionCoverage,
                    Color.rgb(42, 196, 155), UiVectorIcons.ICON_UI);

            final LinearLayout expandWrap = new LinearLayout(activity);
            expandWrap.setOrientation(LinearLayout.VERTICAL);
            final UiDesign.PillSwitchView expandSw = ui.toggle(
                    expandWrap,
                    OPT_EXPAND_ALL,
                    LiquidGlass::isExpandAll,
                    LiquidGlass::setExpandAll,
                    () -> {
                        refreshUiState[0].run();
                        if (onChanged != null) onChanged.run();
                    },
                    true);
            final UiDesign.PillSwitchView headerSw = ui.toggle(
                    expandWrap,
                    OPT_HEADER,
                    LiquidGlass::isHeaderGlass,
                    LiquidGlass::setHeaderGlass,
                    () -> {
                        refreshUiState[0].run();
                        if (onChanged != null) onChanged.run();
                    },
                    true);
            coverageCard.addView(expandWrap, UiSheetComponents.matchWrap());

            final TextView resetRow = ui.action(
                    coverageCard,
                    OPT_RESET,
                    p.tokens.dangerRed,
                    true,
                    () -> {
                        if (LiquidGlass.isDefaultTuning()) return;
                        new UiDialog.Builder(activity)
                                .setTitle(Translator.get(Keys.LiquidGlassReset))
                                .setMessage(Translator.get(Keys.LiquidGlassResetConfirm))
                                .setNegativeButton(Translator.get(Keys.Cancel), null)
                                .setPositiveButton(Translator.get(Keys.LiquidGlassReset), () -> {
                                    LiquidGlass.resetTuning();
                                    syncLiveValsFromPrefs(liveVals);
                                    for (int i = 0; i < sliderRows.length; i++) {
                                        sliderRows[i].syncValue(sliderGetters[i].getAsInt());
                                    }
                                    expandSw.setChecked(false, true);
                                    headerSw.setChecked(false, true);
                                    refreshUiState[0].run();
                                    if (onChanged != null) onChanged.run();
                                })
                                .show();
                    });
            content.addView(coverageCard, UiSheetComponents.topMarginLp(activity, 12));

            refreshUiState[0] = () -> {
                syncLiveValsFromPrefs(liveVals);
                int mode = liveVals[0];
                boolean tuningActive = (mode == LiquidGlass.MODE_DEFAULT || mode == LiquidGlass.MODE_ON);

                modeGridRow.syncSelection();

                float activeAlpha = tuningActive ? 1f : 0.45f;
                presetGridRow.container.setAlpha(activeAlpha);
                presetGridRow.setInteractive(tuningActive);
                presetGridRow.syncSelection();
                translucencyCard.setAlpha(activeAlpha);
                opticsCard.setAlpha(activeAlpha);
                expandWrap.setAlpha(activeAlpha);
                UiSheetComponents.setGroupInteractive(expandWrap, tuningActive);
                for (UiSheetComponents.SliderRow row : sliderRows) {
                    if (row != null) row.setInteractive(tuningActive);
                }

                boolean isDefault = LiquidGlass.isDefaultTuning();
                resetRow.setEnabled(!isDefault);
                resetRow.setClickable(!isDefault);
                resetRow.setAlpha(isDefault ? 0.38f : 1f);

                previewBadge.setText(resolveSummaryLabel());
                opticsPreview.updateOptics(liveVals);
            };

            refreshUiState[0].run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void syncLiveValsFromPrefs(int[] liveVals) {
        liveVals[0] = LiquidGlass.getMode();
        liveVals[1] = LiquidGlass.getOpacity();
        liveVals[2] = LiquidGlass.getBubbleOpacity();
        liveVals[3] = LiquidGlass.getIntensity();
        liveVals[4] = LiquidGlass.getThickness();
        liveVals[5] = LiquidGlass.getRefractIndex();
        liveVals[6] = LiquidGlass.getChromatic();
        liveVals[7] = LiquidGlass.getBlur();
        liveVals[8] = LiquidGlass.getRim();
    }

    private static UiSheetComponents.SliderRow addGlassSlider(
            UiSheetScope ui,
            LinearLayout card,
            UiOptionSpec opt,
            int min,
            int max,
            int step,
            java.util.function.IntSupplier getter,
            UiSheetComponents.IntSetter setter,
            UiSheetComponents.IntFormatter formatter,
            int[] liveVals,
            int liveValIdx,
            GlassOpticsPreviewView preview,
            Runnable[] refreshUiState,
            Runnable onChanged) {
        final long[] lastCommitMs = {0L};
        return ui.slider(card, opt, min, max, step, getter.getAsInt(), formatter,
                (value, fromUser, finished) -> {
                    liveVals[liveValIdx] = value;
                    preview.updateOptics(liveVals);
                    long now = SystemClock.uptimeMillis();
                    if (finished || (now - lastCommitMs[0]) >= 36L) {
                        lastCommitMs[0] = now;
                        setter.set(value);
                        if (finished) {
                            refreshUiState[0].run();
                            if (onChanged != null) onChanged.run();
                        }
                    }
                },
                true);
    }

    /**
     * Real-time procedural preview rendering a floating Liquid Glass bar and a translucent chat
     * message bubble over a luminous wallpaper backdrop so every optical slider reacts visually
     * at 60fps with cached shaders and zero per-frame object allocations.
     */
    private static final class GlassOpticsPreviewView extends View {
        private final UiDesign.Palette palette;
        private final float d;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF pillRect = new RectF();
        private final RectF bubbleRect = new RectF();
        private final RectF tmpRect = new RectF();

        private int cachedW = -1;
        private int cachedH = -1;
        private LinearGradient bgGradient;
        private RadialGradient orb1Gradient;
        private RadialGradient orb2Gradient;
        private RadialGradient orb3Gradient;
        private LinearGradient sheenGradient;
        private float cachedSheenStrength = -1f;
        private final int[] sheenColors = new int[4];
        private final float[] sheenStops = new float[]{0f, 0.36f, 0.68f, 1f};

        private int mode = LiquidGlass.MODE_DEFAULT;
        private int opacity = LiquidGlass.DEFAULT_OPACITY;
        private int blur = LiquidGlass.DEFAULT_BLUR;
        private int bubbleOpacity = LiquidGlass.DEFAULT_BUBBLE_OPACITY;
        private int intensity = LiquidGlass.DEFAULT_INTENSITY;
        private int thickness = LiquidGlass.DEFAULT_THICKNESS;
        private int refractIndex = LiquidGlass.DEFAULT_REFRACT_INDEX;
        private int chromatic = LiquidGlass.DEFAULT_CHROMATIC;
        private int rim = LiquidGlass.DEFAULT_RIM;

        GlassOpticsPreviewView(Context ctx, UiDesign.Palette palette) {
            super(ctx);
            this.palette = palette;
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.strokePaint.setStyle(Paint.Style.STROKE);
        }

        void updateOptics(int[] vals) {
            if (vals == null || vals.length < 7) return;
            this.mode = vals[0];
            this.opacity = vals[1];
            this.bubbleOpacity = vals[2];
            this.intensity = vals[3];
            this.thickness = vals[4];
            this.refractIndex = vals[5];
            this.chromatic = vals[6];
            if (vals.length >= 8) this.blur = vals[7];
            if (vals.length >= 9) this.rim = vals[8];
            invalidate();
        }

        private void ensureStaticShaders(int w, int h) {
            if (w == cachedW && h == cachedH && bgGradient != null) return;
            cachedW = w;
            cachedH = h;
            cachedSheenStrength = -1f;

            int bgStart = palette.light ? Color.rgb(186, 224, 255) : Color.rgb(16, 28, 52);
            int bgMid = palette.light ? Color.rgb(218, 206, 255) : Color.rgb(32, 22, 60);
            int bgEnd = palette.light ? Color.rgb(252, 214, 232) : Color.rgb(18, 42, 58);
            bgGradient = new LinearGradient(
                    0f, 0f, w, h,
                    new int[]{bgStart, bgMid, bgEnd},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP);

            orb1Gradient = new RadialGradient(
                    w * 0.22f, h * 0.38f, 34f * d,
                    palette.light ? Color.argb(145, 56, 189, 248) : Color.argb(135, 56, 189, 248),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP);
            orb2Gradient = new RadialGradient(
                    w * 0.50f, h * 0.72f, 38f * d,
                    palette.light ? Color.argb(140, 167, 139, 250) : Color.argb(130, 139, 92, 246),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP);
            orb3Gradient = new RadialGradient(
                    w * 0.80f, h * 0.44f, 32f * d,
                    palette.light ? Color.argb(140, 244, 114, 182) : Color.argb(128, 236, 72, 153),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            ensureStaticShaders(w, h);
            boolean glassActive = (mode == LiquidGlass.MODE_DEFAULT || mode == LiquidGlass.MODE_ON);

            // 1. Vibrant wallpaper backdrop
            paint.setShader(bgGradient);
            canvas.drawRect(0f, 0f, w, h, paint);

            // Luminous bokeh orbs behind the glass surfaces
            paint.setShader(orb1Gradient);
            canvas.drawCircle(w * 0.22f, h * 0.38f, 34f * d, paint);
            paint.setShader(orb2Gradient);
            canvas.drawCircle(w * 0.50f, h * 0.72f, 38f * d, paint);
            paint.setShader(orb3Gradient);
            canvas.drawCircle(w * 0.80f, h * 0.44f, 32f * d, paint);
            paint.setShader(null);

            // Subtle wallpaper pattern lines softened by current Blur radius
            float normBlur = glassActive ? ((blur - LiquidGlass.BLUR_MIN) / (float) (LiquidGlass.BLUR_MAX - LiquidGlass.BLUR_MIN)) : 0f;
            float lineHalfW = (1.25f + 2.4f * normBlur) * d;
            int lineAlpha = Math.max(12, Math.round((palette.light ? 42 : 40) * (1.1f - 0.65f * normBlur)));
            paint.setColor(ContrastGuard.withAlpha(palette.light ? Color.rgb(15, 23, 42) : Color.WHITE, lineAlpha));
            for (int i = 0; i < 4; i++) {
                float lx = w * (0.14f + i * 0.23f);
                tmpRect.set(lx - lineHalfW + 1.25f * d, 12f * d, lx + lineHalfW + 1.25f * d, h - 12f * d);
                canvas.drawRoundRect(tmpRect, lineHalfW, lineHalfW, paint);
            }

            // 2. Floating Glass Pill (left/center)
            float pad = 14f * d;
            float topY = h - 54f * d;
            float botY = h - 14f * d;
            float pillRight = w * 0.60f;
            pillRect.set(pad, topY, pillRight, botY);
            float pillR = (botY - topY) * 0.5f;

            float normOp = glassActive ? (opacity / 100f) : 0.96f;
            float normInt = glassActive ? (intensity / 200f) : 0f;
            float normThick = glassActive ? ((thickness - 50f) / 150f) : 0f;
            float normRefr = glassActive ? ((refractIndex - 110f) / 130f) : 0f;
            float normChrom = glassActive ? (chromatic / 100f) : 0f;
            float normRim = glassActive ? (rim / 100f) : 0f;

            // Chromatic RGB dispersion halos around glass rim
            if (glassActive && normChrom > 0.02f) {
                float shift = (1.0f + 2.6f * normChrom) * d;
                float rimW = (1.2f + 1.8f * normThick) * d;
                strokePaint.setStrokeWidth(rimW);
                strokePaint.setColor(Color.argb(Math.round(165 * normChrom), 56, 189, 248));
                rect.set(pillRect.left - shift, pillRect.top, pillRect.right - shift, pillRect.bottom);
                canvas.drawRoundRect(rect, pillR, pillR, strokePaint);

                strokePaint.setColor(Color.argb(Math.round(160 * normChrom), 244, 114, 182));
                rect.set(pillRect.left + shift, pillRect.top, pillRect.right + shift, pillRect.bottom);
                canvas.drawRoundRect(rect, pillR, pillR, strokePaint);
            }

            // Glass body tint fill
            int baseTint = palette.light ? Color.WHITE : Color.rgb(22, 30, 46);
            int fillAlpha = glassActive
                    ? Math.round(36 + 190 * normOp)
                    : 245;
            paint.setColor(ContrastGuard.withAlpha(baseTint, fillAlpha));
            canvas.drawRoundRect(pillRect, pillR, pillR, paint);

            // Inner lens refraction highlight band
            if (glassActive && (normInt > 0.02f || normRefr > 0.02f)) {
                float sheenStrength = Math.min(1f, normInt * 0.7f + normRefr * 0.45f);
                if (sheenGradient == null || Math.abs(sheenStrength - cachedSheenStrength) > 0.01f) {
                    cachedSheenStrength = sheenStrength;
                    sheenColors[0] = Color.argb(Math.round(120 * sheenStrength), 255, 255, 255);
                    sheenColors[1] = Color.argb(Math.round(24 * sheenStrength), 255, 255, 255);
                    sheenColors[2] = Color.TRANSPARENT;
                    sheenColors[3] = Color.argb(Math.round(64 * sheenStrength), 255, 255, 255);
                    sheenGradient = new LinearGradient(
                            pillRect.left, pillRect.top, pillRect.left, pillRect.bottom,
                            sheenColors, sheenStops, Shader.TileMode.CLAMP);
                }
                paint.setShader(sheenGradient);
                canvas.drawRoundRect(pillRect, pillR, pillR, paint);
                paint.setShader(null);
            }

            // Specular edge lens rim
            float borderW = glassActive ? (1.0f + 2.4f * normThick) * d : 1.0f * d;
            strokePaint.setStrokeWidth(borderW);
            strokePaint.setColor(glassActive
                    ? Color.argb(palette.light ? 210 : 145, 255, 255, 255)
                    : palette.cardBorderTop);
            canvas.drawRoundRect(pillRect, pillR, pillR, strokePaint);
            if (glassActive && normRim > 0.02f) {
                strokePaint.setStrokeWidth((1.4f + 2.0f * normRim) * d);
                strokePaint.setColor(Color.argb(Math.round(70 + 180 * normRim), 255, 255, 255));
                canvas.drawRoundRect(pillRect, pillR, pillR, strokePaint);
            }

            // Simulated nav icons inside the floating glass pill
            float pillCy = pillRect.centerY();
            float segW = pillRect.width() / 3f;
            for (int i = 0; i < 3; i++) {
                float cx = pillRect.left + segW * (i + 0.5f);
                if (i == 0) {
                    paint.setColor(ContrastGuard.withAlpha(palette.accentBlue, 46));
                    tmpRect.set(cx - 18f * d, pillCy - 12f * d, cx + 18f * d, pillCy + 12f * d);
                    canvas.drawRoundRect(tmpRect, 12f * d, 12f * d, paint);
                    paint.setColor(palette.accentBlue);
                } else {
                    paint.setColor(ContrastGuard.withAlpha(palette.textPrimary, 130));
                }
                canvas.drawCircle(cx, pillCy, 4.5f * d, paint);
            }

            // 3. Translucent Message Bubble (right)
            float bubLeft = pillRight + 10f * d;
            float bubRight = w - pad;
            bubbleRect.set(bubLeft, topY, bubRight, botY);
            float bubR = 14f * d;

            float normBub = glassActive ? (bubbleOpacity / 100f) : 0.98f;
            int bubBase = palette.light ? Color.rgb(225, 245, 224) : Color.rgb(42, 72, 118);
            int bubAlpha = glassActive ? Math.round(70 + 185 * normBub) : 248;
            paint.setColor(ContrastGuard.withAlpha(bubBase, bubAlpha));
            canvas.drawRoundRect(bubbleRect, bubR, bubR, paint);

            strokePaint.setStrokeWidth(Math.max(1f, 0.9f * d));
            strokePaint.setColor(glassActive
                    ? Color.argb(palette.light ? 155 : 95, 255, 255, 255)
                    : palette.cardBorderTop);
            canvas.drawRoundRect(bubbleRect, bubR, bubR, strokePaint);

            // Two crisp message text lines inside bubble
            float lineL = bubLeft + 10f * d;
            float lineR1 = bubRight - 14f * d;
            float lineR2 = bubLeft + (bubRight - bubLeft) * 0.58f;
            if (lineR1 > lineL + 6f * d) {
                paint.setColor(ContrastGuard.withAlpha(palette.textPrimary, 165));
                tmpRect.set(lineL, topY + 12f * d, lineR1, topY + 16f * d);
                canvas.drawRoundRect(tmpRect, 2f * d, 2f * d, paint);
                paint.setColor(ContrastGuard.withAlpha(palette.textPrimary, 115));
                tmpRect.set(lineL, topY + 21f * d, Math.max(lineL + 8f * d, lineR2), topY + 25f * d);
                canvas.drawRoundRect(tmpRect, 2f * d, 2f * d, paint);
            }

            // Outer frame hairline border
            strokePaint.setStrokeWidth(Math.max(1f, 0.85f * d));
            strokePaint.setColor(palette.cardBorderTop);
            rect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
            canvas.drawRoundRect(rect, palette.cardRadiusDp * d, palette.cardRadiusDp * d, strokePaint);
        }
    }

}
