package com.magiii.televipnext.features.ui.theming;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LiquidGlassTest {

    private static final int OTHER_FLAG = 64;

    private static final String SAMPLE_PLAIN_AGSL = ""
            + "uniform shader img;\n"
            + "uniform float2 center;\n"
            + "uniform float2 size;\n"
            + "uniform float4 radius;\n"
            + "uniform float thickness;\n"
            + "uniform float refract_index;\n"
            + "uniform float refract_intensity;\n"
            + "uniform float4 foreground_color_premultiplied;\n"
            + "half4 main(in float2 fragCoord) {\n"
            + "  float2 p = fragCoord - center;\n"
            + "  half sdRaw = sdfRect(p, radius);\n"
            + "  half sd = -1.0;\n"
            + "  half3 normal = half3(0.0, 0.0, 1.0);\n"
            + "  half2 uv = fragCoord;\n"
            + "  half3 refract_vec = half3(0.0, 0.0, -1.0);\n"
            + "  half refract_length = 1.0;\n"
            + "  uv += refract_vec.xy * refract_length * refract_intensity;\n"
            + "  float outA = src.a + (1.0 - src.a) * dst.a;\n"
            + "  return srcOver(half4(foreground_color_premultiplied), img.eval(uv));\n"
            + "}\n";

    private static final String SAMPLE_ARROW_AGSL = ""
            + "uniform shader img;\n"
            + "uniform float2 center;\n"
            + "uniform float2 size;\n"
            + "uniform float4 radius;\n"
            + "uniform float thickness;\n"
            + "uniform float refract_index;\n"
            + "uniform float refract_intensity;\n"
            + "uniform float4 foreground_color_premultiplied;\n"
            + "uniform float4 arrow;\n"
            + "uniform float4 arrow_axis;\n"
            + "half4 main(in float2 fragCoord) {\n"
            + "  float2 p = fragCoord - center;\n"
            + "  half sdRaw = sdShape(p);\n"
            + "  half sd = -1.0;\n"
            + "  half3 normal = half3(0.0, 0.0, 1.0);\n"
            + "  float2 uv = fragCoord;\n"
            + "  half3 refract_vec = half3(0.0, 0.0, -1.0);\n"
            + "  half refract_length = 1.0;\n"
            + "  uv += refract_vec.xy * refract_length * refract_intensity;\n"
            + "  float outA = src.a + (1.0 - src.a) * dst.a;\n"
            + "  return srcOver(half4(foreground_color_premultiplied), img.eval(uv));\n"
            + "}\n";

    @Test
    public void defaultModeLeavesAllFlagsUntouched() {
        assertNull(LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_DEFAULT, LiquidGlass.FLAG_LIQUID_GLASS));
        assertNull(LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_DEFAULT, LiquidGlass.FLAG_CHAT_BLUR));
        assertNull(LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_DEFAULT, OTHER_FLAG));
        assertNull(LiquidGlass.resolveCanBlurChatOverride(LiquidGlass.MODE_DEFAULT));
    }

    @Test
    public void onModeForcesLiquidGlassAndChatBlur() {
        assertEquals(Boolean.TRUE, LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_ON, LiquidGlass.FLAG_LIQUID_GLASS));
        assertEquals(Boolean.TRUE, LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_ON, LiquidGlass.FLAG_CHAT_BLUR));
        assertNull(LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_ON, OTHER_FLAG));
        assertEquals(Boolean.TRUE, LiquidGlass.resolveCanBlurChatOverride(LiquidGlass.MODE_ON));
    }

    @Test
    public void offModeDisablesLiquidGlassOnly() {
        assertEquals(Boolean.FALSE, LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_OFF, LiquidGlass.FLAG_LIQUID_GLASS));
        assertNull(LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_OFF, LiquidGlass.FLAG_CHAT_BLUR));
        assertNull(LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_OFF, OTHER_FLAG));
        assertNull(LiquidGlass.resolveCanBlurChatOverride(LiquidGlass.MODE_OFF));
    }

    @Test
    public void noBlurModeDisablesBothLiquidGlassAndBlur() {
        assertEquals(Boolean.FALSE, LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_NO_BLUR, LiquidGlass.FLAG_LIQUID_GLASS));
        assertEquals(Boolean.FALSE, LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_NO_BLUR, LiquidGlass.FLAG_CHAT_BLUR));
        assertNull(LiquidGlass.resolveFlagOverride(LiquidGlass.MODE_NO_BLUR, OTHER_FLAG));
        assertEquals(Boolean.FALSE, LiquidGlass.resolveCanBlurChatOverride(LiquidGlass.MODE_NO_BLUR));
    }

    @Test
    public void unknownModesBehaveLikeDefault() {
        for (int mode : new int[]{-1, 4, 99}) {
            assertNull(LiquidGlass.resolveFlagOverride(mode, LiquidGlass.FLAG_LIQUID_GLASS));
            assertNull(LiquidGlass.resolveFlagOverride(mode, LiquidGlass.FLAG_CHAT_BLUR));
            assertNull(LiquidGlass.resolveFlagOverride(mode, OTHER_FLAG));
            assertNull(LiquidGlass.resolveCanBlurChatOverride(mode));
        }
    }

    @Test
    public void tintOpacityScalesAlphaAndPreservesRgb() {
        int argb = 0xD8123456; // alpha = 216
        assertEquals(argb, LiquidGlass.scaleTintAlpha(argb, 100));
        int half = LiquidGlass.scaleTintAlpha(argb, 50);
        assertEquals(108, (half >>> 24) & 0xFF);
        assertEquals(0x123456, half & 0x00FFFFFF);
        int clampedMin = LiquidGlass.scaleTintAlpha(0xFFABCDEF, 1);
        assertEquals(38, (clampedMin >>> 24) & 0xFF); // round(255 * 0.15) = 38

        assertEquals(0xFF123456, LiquidGlass.scaleTranslucentColorAlpha(0xFF123456, 40));
        assertEquals(0x00123456, LiquidGlass.scaleTranslucentColorAlpha(0x00123456, 40));
        assertEquals(half, LiquidGlass.scaleTranslucentColorAlpha(argb, 50));
    }

    @Test
    public void blurRadiusAndNativeHeaderGlassPolicyComputeSafely() {
        assertEquals(12.0f, LiquidGlass.computeBlurRadius(12.0f, 100), 0.001f);
        assertEquals(6.0f, LiquidGlass.computeBlurRadius(12.0f, 50), 0.001f);
        assertEquals(24.0f, LiquidGlass.computeBlurRadius(12.0f, 200), 0.001f);
        assertEquals(0.5f, LiquidGlass.computeBlurRadius(1.0f, 25), 0.001f);
        assertEquals(0.0f, LiquidGlass.computeBlurRadius(0.0f, 50), 0.001f);

        assertEquals(LiquidGlass.HEADER_STYLE_OFF,
                LiquidGlass.resolveEffectiveHeaderStyle(LiquidGlass.MODE_ON, LiquidGlass.HEADER_STYLE_OFF, true));
        assertEquals(LiquidGlass.HEADER_STYLE_PILLS,
                LiquidGlass.resolveEffectiveHeaderStyle(LiquidGlass.MODE_ON, LiquidGlass.HEADER_STYLE_PILLS, false));
        assertEquals(LiquidGlass.HEADER_STYLE_BAR,
                LiquidGlass.resolveEffectiveHeaderStyle(LiquidGlass.MODE_ON, LiquidGlass.HEADER_STYLE_BAR, true));
        assertEquals(LiquidGlass.HEADER_STYLE_PILLS,
                LiquidGlass.resolveEffectiveHeaderStyle(LiquidGlass.MODE_DEFAULT, LiquidGlass.HEADER_STYLE_PILLS, true));
        assertEquals(LiquidGlass.HEADER_STYLE_BAR,
                LiquidGlass.resolveEffectiveHeaderStyle(LiquidGlass.MODE_DEFAULT, LiquidGlass.HEADER_STYLE_BAR, true));
        assertEquals(LiquidGlass.HEADER_STYLE_OFF,
                LiquidGlass.resolveEffectiveHeaderStyle(LiquidGlass.MODE_DEFAULT, LiquidGlass.HEADER_STYLE_PILLS, false));
        assertEquals(LiquidGlass.HEADER_STYLE_OFF,
                LiquidGlass.resolveEffectiveHeaderStyle(LiquidGlass.MODE_OFF, LiquidGlass.HEADER_STYLE_BAR, true));
        assertEquals(LiquidGlass.HEADER_STYLE_OFF,
                LiquidGlass.resolveEffectiveHeaderStyle(LiquidGlass.MODE_NO_BLUR, LiquidGlass.HEADER_STYLE_PILLS, true));
        assertEquals(LiquidGlass.HEADER_STYLE_BAR,
                LiquidGlass.resolveEffectiveHeaderStyle(LiquidGlass.MODE_ON, 99, true));
        assertEquals(LiquidGlass.HEADER_STYLE_OFF,
                LiquidGlass.resolveEffectiveHeaderStyle(LiquidGlass.MODE_ON, -5, true));
    }

    @Test
    public void opticalComputationsScaleAndClampSafely() {
        assertEquals(30f, LiquidGlass.computeThickness(30f, 300f, 120f, 100), 0.001f);
        assertEquals(45f, LiquidGlass.computeThickness(30f, 300f, 120f, 150), 0.001f);
        // 30 * 2.0 = 60 clamped to 120 * 0.45 = 54
        assertEquals(54f, LiquidGlass.computeThickness(30f, 300f, 120f, 200), 0.001f);

        assertEquals(0.75f, LiquidGlass.computeIntensity(0.75f, 100), 0.001f);
        assertEquals(1.50f, LiquidGlass.computeIntensity(0.75f, 200), 0.001f);
        assertEquals(0.0f, LiquidGlass.computeIntensity(0.75f, -50), 0.001f);

        assertEquals(1.50f, LiquidGlass.computeRefractIndex(1.50f, 150), 0.001f);
        assertEquals(2.00f, LiquidGlass.computeRefractIndex(1.50f, 200), 0.001f);
        assertEquals(1.10f, LiquidGlass.computeRefractIndex(1.50f, 50), 0.001f);
        assertEquals(2.40f, LiquidGlass.computeRefractIndex(1.50f, 999), 0.001f);
    }

    @Test
    public void patchAgslShaderInjectsChromaticAndRimUniformsIntoPlainAndArrowShaders() {
        String patchedPlain = LiquidGlass.patchAgslShader(SAMPLE_PLAIN_AGSL);
        assertNotNull(patchedPlain);
        assertTrue(patchedPlain.contains("uniform float chromatic;"));
        assertTrue(patchedPlain.contains("uniform float rim;"));
        assertTrue(patchedPlain.contains("if (sdRaw <= -max(thickness, 2.0))"));
        assertTrue(patchedPlain.contains("half outA = src.a + (1.0 - src.a) * dst.a;"));
        assertFalse(patchedPlain.contains("float outA = src.a + (1.0 - src.a) * dst.a;"));
        assertTrue(patchedPlain.contains("float2 refr = float2(uv) - float2(fragCoord);"));
        assertTrue(patchedPlain.contains("if (dot(refr, refr) > 0.04)"));
        assertTrue(patchedPlain.contains("if (rim > 0.001)"));
        assertNull(LiquidGlass.patchAgslShader(patchedPlain));

        String patchedArrow = LiquidGlass.patchAgslShader(SAMPLE_ARROW_AGSL);
        assertNotNull(patchedArrow);
        assertTrue(patchedArrow.contains("uniform float chromatic;"));
        assertTrue(patchedArrow.contains("uniform float rim;"));
        assertTrue(patchedArrow.contains("if (sdRaw <= -max(thickness, 2.0))"));
        assertTrue(patchedArrow.contains("half outA = src.a + (1.0 - src.a) * dst.a;"));
        assertTrue(patchedArrow.contains("if (dot(refr, refr) > 0.04)"));
        assertTrue(patchedArrow.contains("if (rim > 0.001)"));
        assertNull(LiquidGlass.patchAgslShader(patchedArrow));

        assertNull(LiquidGlass.patchAgslShader(null));
        assertNull(LiquidGlass.patchAgslShader("half4 main(float2 c) { return half4(1.0); }"));
    }

    @Test
    public void presetsMatchExactConfigurations() {
        assertEquals(LiquidGlass.PRESET_DEFAULT, LiquidGlass.detectActivePreset(100, 100, 100, 100, 150, 0, 0, 100));
        assertEquals(LiquidGlass.PRESET_IOS26, LiquidGlass.detectActivePreset(55, 70, 120, 140, 165, 35, 55, 80));
        assertEquals(LiquidGlass.PRESET_CRYSTAL, LiquidGlass.detectActivePreset(40, 45, 155, 175, 200, 70, 80, 70));
        assertEquals(LiquidGlass.PRESET_SUBTLE, LiquidGlass.detectActivePreset(75, 85, 90, 115, 145, 15, 25, 90));
        assertEquals(LiquidGlass.PRESET_CUSTOM, LiquidGlass.detectActivePreset(60, 70, 120, 140, 165, 35, 55, 80));
        assertEquals(LiquidGlass.PRESET_CUSTOM, LiquidGlass.detectActivePreset(55, 75, 120, 140, 165, 35, 55, 80));
        assertEquals(LiquidGlass.PRESET_CUSTOM, LiquidGlass.detectActivePreset(55, 70, 120, 140, 165, 35, 50, 80));
        assertEquals(LiquidGlass.PRESET_CUSTOM, LiquidGlass.detectActivePreset(55, 70, 120, 140, 165, 35, 55, 75));

        assertTrue(LiquidGlass.isDefaultTuning(100, 100, 100, 100, 150, 0, 0, 100, false, LiquidGlass.HEADER_STYLE_OFF));
        assertFalse(LiquidGlass.isDefaultTuning(100, 100, 100, 100, 150, 0, 0, 100, true, LiquidGlass.HEADER_STYLE_OFF));
        assertFalse(LiquidGlass.isDefaultTuning(100, 100, 100, 100, 150, 0, 0, 100, false, LiquidGlass.HEADER_STYLE_PILLS));
        assertFalse(LiquidGlass.isDefaultTuning(100, 100, 100, 100, 150, 0, 0, 100, false, LiquidGlass.HEADER_STYLE_BAR));
        assertFalse(LiquidGlass.isDefaultTuning(100, 100, 100, 100, 150, 0, 0, 80, false, LiquidGlass.HEADER_STYLE_OFF));
        assertFalse(LiquidGlass.isDefaultTuning(55, 70, 120, 140, 165, 35, 55, 80, false, LiquidGlass.HEADER_STYLE_OFF));
    }

    @Test
    public void resumeRefreshPolicyTriggersOnColdStartOverrideAndConfigChangesOnly() {
        assertFalse(LiquidGlass.hasActiveOverride(LiquidGlass.MODE_DEFAULT, true));
        assertTrue(LiquidGlass.hasActiveOverride(LiquidGlass.MODE_DEFAULT, false));
        assertTrue(LiquidGlass.hasActiveOverride(LiquidGlass.MODE_ON, true));
        assertTrue(LiquidGlass.hasActiveOverride(LiquidGlass.MODE_OFF, true));
        assertTrue(LiquidGlass.hasActiveOverride(LiquidGlass.MODE_NO_BLUR, true));

        // Cold start without any override: no redundant refresh
        assertFalse(LiquidGlass.shouldRefreshOnResume(false, null, 1));
        // Cold start with active override: refresh on first resume after views attach
        assertTrue(LiquidGlass.shouldRefreshOnResume(true, null, 1));
        // Subsequent resume with unchanged generation: skip
        assertFalse(LiquidGlass.shouldRefreshOnResume(true, 2, 2));
        // Resume after live settings change (including reverting back to default): refresh once
        assertTrue(LiquidGlass.shouldRefreshOnResume(true, 2, 3));
        assertTrue(LiquidGlass.shouldRefreshOnResume(false, 2, 3));
        // Unseen fragment when already running without cold-start override triggers nothing extra;
        // existing fragments seeing a newer generation refresh once
        assertTrue(LiquidGlass.shouldRefreshOnResume(true, null, 2));
        assertFalse(LiquidGlass.shouldRefreshOnResume(false, null, 2));
        assertTrue(LiquidGlass.shouldRefreshOnResume(false, 1, 2));
        // Invalid generation
        assertFalse(LiquidGlass.shouldRefreshOnResume(true, null, 0));
    }

    @Test
    public void formatSummaryLabelCoversAllModesAndPresets() {
        assertEquals("Default", LiquidGlass.formatSummaryLabel(
                LiquidGlass.MODE_DEFAULT, LiquidGlass.PRESET_DEFAULT, true,
                "Default", "On", "Off", "Disable Blur", "iOS 26", "Crystal", "Subtle", "Custom"));
        assertEquals("iOS 26", LiquidGlass.formatSummaryLabel(
                LiquidGlass.MODE_DEFAULT, LiquidGlass.PRESET_IOS26, false,
                "Default", "On", "Off", "Disable Blur", "iOS 26", "Crystal", "Subtle", "Custom"));
        assertEquals("Custom", LiquidGlass.formatSummaryLabel(
                LiquidGlass.MODE_DEFAULT, LiquidGlass.PRESET_CUSTOM, false,
                "Default", "On", "Off", "Disable Blur", "iOS 26", "Crystal", "Subtle", "Custom"));
        assertEquals("On", LiquidGlass.formatSummaryLabel(
                LiquidGlass.MODE_ON, LiquidGlass.PRESET_DEFAULT, true,
                "Default", "On", "Off", "Disable Blur", "iOS 26", "Crystal", "Subtle", "Custom"));
        assertEquals("On · Crystal", LiquidGlass.formatSummaryLabel(
                LiquidGlass.MODE_ON, LiquidGlass.PRESET_CRYSTAL, false,
                "Default", "On", "Off", "Disable Blur", "iOS 26", "Crystal", "Subtle", "Custom"));
        assertEquals("On · Subtle", LiquidGlass.formatSummaryLabel(
                LiquidGlass.MODE_ON, LiquidGlass.PRESET_SUBTLE, false,
                "Default", "On", "Off", "Disable Blur", "iOS 26", "Crystal", "Subtle", "Custom"));
        assertEquals("On · Custom", LiquidGlass.formatSummaryLabel(
                LiquidGlass.MODE_ON, LiquidGlass.PRESET_CUSTOM, false,
                "Default", "On", "Off", "Disable Blur", "iOS 26", "Crystal", "Subtle", "Custom"));
        assertEquals("Off", LiquidGlass.formatSummaryLabel(
                LiquidGlass.MODE_OFF, LiquidGlass.PRESET_IOS26, false,
                "Default", "On", "Off", "Disable Blur", "iOS 26", "Crystal", "Subtle", "Custom"));
        assertEquals("Disable Blur", LiquidGlass.formatSummaryLabel(
                LiquidGlass.MODE_NO_BLUR, LiquidGlass.PRESET_CRYSTAL, false,
                "Default", "On", "Off", "Disable Blur", "iOS 26", "Crystal", "Subtle", "Custom"));
    }

    @Test
    public void noiseSuppressorDrawInlineRedirectMatchesClearAndFrostedModesOnly() {
        assertTrue(LiquidGlass.shouldRedirectNoiseSuppressorMode(-2));
        assertTrue(LiquidGlass.shouldRedirectNoiseSuppressorMode(-3));
        assertFalse(LiquidGlass.shouldRedirectNoiseSuppressorMode(-4));
        assertFalse(LiquidGlass.shouldRedirectNoiseSuppressorMode(-1));
        assertFalse(LiquidGlass.shouldRedirectNoiseSuppressorMode(0));
        assertFalse(LiquidGlass.shouldRedirectNoiseSuppressorMode(1));
    }

    @Test
    public void blurSetterReentrancyGuardPreventsNestedDoubleScaling() {
        assertFalse(LiquidGlass.isInBlurSetter());
        try {
            assertTrue(LiquidGlass.enterBlurSetter());
            assertTrue(LiquidGlass.isInBlurSetter());

            // Nested setter call (e.g. m1 -> m2 delegation) must NOT re-enter scaling
            assertFalse(LiquidGlass.enterBlurSetter());
            assertTrue(LiquidGlass.isInBlurSetter());

            LiquidGlass.exitBlurSetter();
            assertTrue(LiquidGlass.isInBlurSetter());

            LiquidGlass.exitBlurSetter();
            assertFalse(LiquidGlass.isInBlurSetter());

            // Subsequent top-level call succeeds again
            assertTrue(LiquidGlass.enterBlurSetter());
            assertTrue(LiquidGlass.isInBlurSetter());
        } finally {
            while (LiquidGlass.isInBlurSetter()) {
                LiquidGlass.exitBlurSetter();
            }
        }
    }

    @Test
    public void dialogsHeaderGlassAlphaAndDrawBlurRectPolicyFollowSearchState() {
        assertEquals(1.0f, LiquidGlass.computeDialogsHeaderGlassAlpha(0.0f, false), 0.001f);
        assertEquals(1.0f, LiquidGlass.computeDialogsHeaderGlassAlpha(-0.5f, false), 0.001f);
        assertEquals(0.5f, LiquidGlass.computeDialogsHeaderGlassAlpha(0.25f, false), 0.001f);
        assertEquals(0.0f, LiquidGlass.computeDialogsHeaderGlassAlpha(0.5f, false), 0.001f);
        assertEquals(0.0f, LiquidGlass.computeDialogsHeaderGlassAlpha(1.0f, false), 0.001f);
        assertEquals(0.0f, LiquidGlass.computeDialogsHeaderGlassAlpha(0.0f, true), 0.001f);

        assertTrue(LiquidGlass.shouldSuppressDialogsDrawBlurRect(0.0f, false));
        assertFalse(LiquidGlass.shouldSuppressDialogsDrawBlurRect(0.05f, false));
        assertFalse(LiquidGlass.shouldSuppressDialogsDrawBlurRect(1.0f, false));
        assertFalse(LiquidGlass.shouldSuppressDialogsDrawBlurRect(0.0f, true));
    }

    private interface FakeColorProvider {}
    private interface FakeBackgroundProvider extends FakeColorProvider {}
    private static final class FakeBbd {
        FakeBbd setFluent(FakeColorProvider cp) { return this; }
        void setVoid(FakeColorProvider cp) {}
    }
    private static final class FakeFactorySingleArg {
        FakeBbd create(android.view.View v) { return new FakeBbd(); }
    }
    private static final class FakeFactoryBothArgs {
        FakeBbd create(android.view.View v) { return new FakeBbd(); }
        FakeBbd create(android.view.View v, FakeColorProvider cp, boolean b) { return new FakeBbd(); }
    }
    private static final class FakeProviderImpl {
        static FakeBackgroundProvider topPanelChatActivity(Object rp) { return null; }
    }

    @Test
    public void dialogsHeaderGlassReflectionSupportsSingleArgFactoryFluentSettersAndInterfaces() {
        java.lang.reflect.Method single = DialogsHeaderGlass.findFactoryCreateMethod(
                FakeFactorySingleArg.class, "create", FakeColorProvider.class, FakeBbd.class);
        assertNotNull(single);
        assertEquals(1, single.getParameterTypes().length);

        java.lang.reflect.Method both = DialogsHeaderGlass.findFactoryCreateMethod(
                FakeFactoryBothArgs.class, "create", FakeColorProvider.class, FakeBbd.class);
        assertNotNull(both);
        assertEquals(3, both.getParameterTypes().length);

        assertNotNull(DialogsHeaderGlass.findSingleArgSetter(FakeBbd.class, "setFluent", FakeColorProvider.class));
        assertNotNull(DialogsHeaderGlass.findSingleArgSetter(FakeBbd.class, "setVoid", FakeColorProvider.class));
        assertNotNull(DialogsHeaderGlass.findStaticSingleArgMethod(
                FakeProviderImpl.class, "topPanelChatActivity", FakeColorProvider.class));
    }

    @Test
    public void popupGlassHookActivatesOnlyWhenExpandAllAndGlassEnabled() {
        LiquidGlass.TuningSnapshot defExpand = new LiquidGlass.TuningSnapshot(
                LiquidGlass.MODE_DEFAULT, 100, 100, 100, 100, 150, 0, 0, 100, true, LiquidGlass.HEADER_STYLE_OFF);
        LiquidGlass.TuningSnapshot onExpand = new LiquidGlass.TuningSnapshot(
                LiquidGlass.MODE_ON, 100, 100, 100, 100, 150, 0, 0, 100, true, LiquidGlass.HEADER_STYLE_OFF);
        LiquidGlass.TuningSnapshot defNoExpand = new LiquidGlass.TuningSnapshot(
                LiquidGlass.MODE_DEFAULT, 100, 100, 100, 100, 150, 0, 0, 100, false, LiquidGlass.HEADER_STYLE_OFF);
        LiquidGlass.TuningSnapshot onNoExpand = new LiquidGlass.TuningSnapshot(
                LiquidGlass.MODE_ON, 100, 100, 100, 100, 150, 0, 0, 100, false, LiquidGlass.HEADER_STYLE_OFF);
        LiquidGlass.TuningSnapshot offExpand = new LiquidGlass.TuningSnapshot(
                LiquidGlass.MODE_OFF, 100, 100, 100, 100, 150, 0, 0, 100, true, LiquidGlass.HEADER_STYLE_OFF);
        LiquidGlass.TuningSnapshot noBlurExpand = new LiquidGlass.TuningSnapshot(
                LiquidGlass.MODE_NO_BLUR, 100, 100, 100, 100, 150, 0, 0, 100, true, LiquidGlass.HEADER_STYLE_OFF);

        assertTrue(LiquidGlass.needsPopupGlassHook(defExpand));
        assertTrue(LiquidGlass.needsPopupGlassHook(onExpand));
        assertFalse(LiquidGlass.needsPopupGlassHook(defNoExpand));
        assertFalse(LiquidGlass.needsPopupGlassHook(onNoExpand));
        assertFalse(LiquidGlass.needsPopupGlassHook(offExpand));
        assertFalse(LiquidGlass.needsPopupGlassHook(noBlurExpand));
        assertFalse(LiquidGlass.needsPopupGlassHook(null));
    }
}
