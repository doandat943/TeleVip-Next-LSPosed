package com.magiii.televipnext.features.ui.wallpaper;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

import com.magiii.televipnext.core.config.SettingsBackupCodec;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.custom.DesignConfig;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class MainWallpaperConfigTest {

    @Before
    public void setUp() {
        DesignConfig.resetForTests();
    }

    @After
    public void tearDown() {
        DesignConfig.resetForTests();
    }

    @Test
    public void defaultsClampAndJsonRoundTripAreValid() {
        DesignConfig.State def = new DesignConfig.State();
        def.normalize();
        assertEquals(DesignConfig.MAIN_WALLPAPER_OFF, def.telegramMainWallpaperMode);
        assertEquals(0, def.telegramMainWallpaperBlur);
        assertFalse(DesignConfig.isMainWallpaperEnabled());

        def.telegramMainWallpaperMode = "invalid_mode";
        def.telegramMainWallpaperBlur = -4;
        def.telegramMainWallpaperImageVer = -10L;
        def.normalize();
        assertEquals(DesignConfig.MAIN_WALLPAPER_OFF, def.telegramMainWallpaperMode);
        assertEquals(0, def.telegramMainWallpaperBlur);
        assertEquals(0L, def.telegramMainWallpaperImageVer);

        def.telegramMainWallpaperMode = DesignConfig.MAIN_WALLPAPER_IMAGE;
        def.telegramMainWallpaperBlur = 18;
        def.telegramMainWallpaperImageVer = 123456789L;
        String json = DesignConfig.toJson(def);
        DesignConfig.State parsed = DesignConfig.parseFromJson(json);
        assertEquals(DesignConfig.MAIN_WALLPAPER_IMAGE, parsed.telegramMainWallpaperMode);
        assertEquals(18, parsed.telegramMainWallpaperBlur);
        assertEquals(123456789L, parsed.telegramMainWallpaperImageVer);

        DesignConfig.State same = new DesignConfig.State();
        same.telegramMainWallpaperMode = DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT;
        same.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_TELEGRAM;
        assertEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, MainWallpaperEngine.resolveEffectiveMode(same));

        same.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_GRADIENT;
        assertEquals(DesignConfig.WALLPAPER_MODE_GRADIENT, MainWallpaperEngine.resolveEffectiveMode(same));

        same.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_PATTERN;
        assertEquals(DesignConfig.WALLPAPER_MODE_PATTERN, MainWallpaperEngine.resolveEffectiveMode(same));

        same.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_IMAGE;
        assertEquals(DesignConfig.WALLPAPER_MODE_IMAGE, MainWallpaperEngine.resolveEffectiveMode(same));

        // Match Chat mirrors Chat Blur and ignores independent Main Blur
        same.telegramChatWallpaperBlur = 11;
        same.telegramMainWallpaperBlur = 22;
        assertEquals(11, MainWallpaperEngine.resolveEffectiveBlur(same));
        same.telegramMainWallpaperMode = DesignConfig.MAIN_WALLPAPER_GRADIENT;
        assertEquals(22, MainWallpaperEngine.resolveEffectiveBlur(same));
        same.telegramMainWallpaperMode = DesignConfig.MAIN_WALLPAPER_OFF;
        assertEquals(0, MainWallpaperEngine.resolveEffectiveBlur(same));
    }

    @Test
    public void backupRoundTripPreservesMainWallpaperInsideDesignEngineData() {
        DesignConfig.State st = new DesignConfig.State();
        st.telegramMainWallpaperMode = DesignConfig.MAIN_WALLPAPER_PATTERN;
        st.telegramMainWallpaperBlur = 12;

        Map<String, Object> prefs = new LinkedHashMap<>();
        prefs.put(Keys.DesignEngineData, DesignConfig.toJson(st));

        SettingsBackupCodec.ExportOutcome exp = SettingsBackupCodec.exportToJson(prefs, "1.5.3", false);
        SettingsBackupCodec.ParseResult plan = SettingsBackupCodec.parseFromJson(exp.json);
        assertTrue(plan.validFormat);
        String restoredJson = (String) plan.flatSettings.get(Keys.DesignEngineData);
        DesignConfig.State restored = DesignConfig.parseFromJson(restoredJson);
        assertEquals(DesignConfig.MAIN_WALLPAPER_PATTERN, restored.telegramMainWallpaperMode);
        assertEquals(12, restored.telegramMainWallpaperBlur);
    }

    interface FakeR8BlurIface {
        void a(Object key, RectF rect);
        void f(Canvas canvas, RectF rect);
    }

    static final class FakeR8CaptureLambda implements FakeR8BlurIface {
        @Override public void a(Object key, RectF rect) {}
        @Override public void f(Canvas canvas, RectF rect) {}
    }

    static final class FakeR8SearchPager extends View implements FakeR8BlurIface {
        FakeR8SearchPager(Context c) { super(c); }
        @Override public void a(Object key, RectF rect) {}
        @Override public void f(Canvas canvas, RectF rect) {}
    }

    static final class FakeR8Dialogs {
        @SuppressWarnings("unused") FakeR8SearchPager D0;
        @SuppressWarnings("unused") FakeR8CaptureLambda z4;
    }

    interface FakeUnobfBlurIface {
        void capture(Canvas canvas, RectF rect);
        void captureCalculateHash(Object key, RectF rect);
    }

    static final class FakeUnobfLambda implements FakeUnobfBlurIface {
        @Override public void capture(Canvas canvas, RectF rect) {}
        @Override public void captureCalculateHash(Object key, RectF rect) {}
    }

    static final class FakeUnobfDialogs {
        @SuppressWarnings("unused") FakeUnobfBlurIface iBlur3Capture;
    }

    @Test
    public void resolveCaptureFieldHandlesR8ConcreteLambdaAndTwoMethodBlurInterface() {
        Field r8Field = MainWallpaperEngine.resolveCaptureField(FakeR8Dialogs.class);
        assertNotNull(r8Field);
        assertEquals("z4", r8Field.getName());
        Method r8Method = MainWallpaperEngine.findCaptureMethod(FakeR8CaptureLambda.class);
        assertNotNull(r8Method);
        assertEquals("f", r8Method.getName());

        Field unobfField = MainWallpaperEngine.resolveCaptureField(FakeUnobfDialogs.class);
        assertNotNull(unobfField);
        assertEquals("iBlur3Capture", unobfField.getName());
        Method unobfMethod = MainWallpaperEngine.findCaptureMethod(FakeUnobfLambda.class);
        assertNotNull(unobfMethod);
        assertEquals("capture", unobfMethod.getName());
    }

    @Test
    public void customDispatchDrawGuardRejectsFrameworkViewsAndAcceptsSubclasses() {
        assertFalse(MainWallpaperEngine.isCustomDispatchDrawClass(null));
        assertFalse(MainWallpaperEngine.isCustomDispatchDrawClass(View.class));
        assertFalse(MainWallpaperEngine.isCustomDispatchDrawClass(android.widget.FrameLayout.class));
        assertFalse(MainWallpaperEngine.isCustomDispatchDrawClass(android.view.ViewGroup.class));
        assertTrue(MainWallpaperEngine.isCustomDispatchDrawClass(FakeR8SearchPager.class));
        assertEquals(null, MainWallpaperEngine.resolveActiveSnapshotForContent(null));
    }

    @Test
    public void computeNativeCaptureSizePreservesAspectRatioAndCapsEdges() {
        assertArrayEquals(new int[]{720, 1600}, MainWallpaperEngine.computeNativeCaptureSize(1080, 2400, 1080, 2400));
        assertArrayEquals(new int[]{720, 1600}, MainWallpaperEngine.computeNativeCaptureSize(1440, 3200, 1440, 3200));
        assertArrayEquals(new int[]{720, 1280}, MainWallpaperEngine.computeNativeCaptureSize(720, 1280, 720, 1280));
        assertArrayEquals(new int[]{1600, 720}, MainWallpaperEngine.computeNativeCaptureSize(2400, 1080, 2400, 1080));
        assertArrayEquals(new int[]{720, 1600}, MainWallpaperEngine.computeNativeCaptureSize(0, 0, 0, 0));
    }

    @Test
    public void buildMainWallpaperSignatureIgnoresUnrelatedWhenOffAndTracksRelevantSettings() {
        DesignConfig.State st = new DesignConfig.State();
        st.telegramMainWallpaperMode = DesignConfig.MAIN_WALLPAPER_OFF;
        st.material = "clean";
        String offSig = MainWallpaperEngine.buildMainWallpaperSignature(st);
        assertEquals(DesignConfig.MAIN_WALLPAPER_OFF, offSig);

        // Unrelated changes while Main Wallpaper is OFF keep the same "off" signature
        st.material = "frosted_glass";
        st.telegramMainWallpaperBlur = 15;
        st.amoledBlackTelegram = true;
        assertEquals(offSig, MainWallpaperEngine.buildMainWallpaperSignature(st));

        // Turning ON changes signature and tracks main settings + SAME_AS_CHAT chat settings
        st.telegramMainWallpaperMode = DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT;
        String sameChatSig = MainWallpaperEngine.buildMainWallpaperSignature(st);
        assertTrue(!offSig.equals(sameChatSig));

        st.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_GRADIENT;
        String chatGradSig = MainWallpaperEngine.buildMainWallpaperSignature(st);
        assertTrue(!sameChatSig.equals(chatGradSig));

        st.telegramChatWallpaperImageVer = 42L;
        String verSig = MainWallpaperEngine.buildMainWallpaperSignature(st);
        assertTrue(!chatGradSig.equals(verSig));

        // SurfaceMaterial changes must NOT invalidate Main Wallpaper, while AccentColor MUST
        st.material = "clean";
        String matCleanSig = MainWallpaperEngine.buildMainWallpaperSignature(st);
        st.material = "clean_2";
        assertEquals(matCleanSig, MainWallpaperEngine.buildMainWallpaperSignature(st));
        st.material = "frosted_glass";
        assertEquals(matCleanSig, MainWallpaperEngine.buildMainWallpaperSignature(st));

        st.accentColor = "emerald";
        assertTrue(!matCleanSig.equals(MainWallpaperEngine.buildMainWallpaperSignature(st)));

        // When Match Chat is active, signature tracks Chat Blur and ignores Main Blur
        st.telegramMainWallpaperMode = DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT;
        st.telegramChatWallpaperBlur = 6;
        st.telegramMainWallpaperBlur = 0;
        String matchBase = MainWallpaperEngine.buildMainWallpaperSignature(st);
        st.telegramMainWallpaperBlur = 20;
        assertEquals(matchBase, MainWallpaperEngine.buildMainWallpaperSignature(st));
        st.telegramChatWallpaperBlur = 15;
        assertTrue(!matchBase.equals(MainWallpaperEngine.buildMainWallpaperSignature(st)));
    }

    @Test
    public void searchOverlayAlphaTracksDialogsSearchProgress() {
        assertEquals(0, MainWallpaperEngine.computeSearchOverlayAlpha(Float.NaN));
        assertEquals(0, MainWallpaperEngine.computeSearchOverlayAlpha(-0.2f));
        assertEquals(0, MainWallpaperEngine.computeSearchOverlayAlpha(0.0f));
        assertEquals(128, MainWallpaperEngine.computeSearchOverlayAlpha(0.5f));
        assertEquals(255, MainWallpaperEngine.computeSearchOverlayAlpha(1.0f));
        assertEquals(255, MainWallpaperEngine.computeSearchOverlayAlpha(1.5f));
    }
}
