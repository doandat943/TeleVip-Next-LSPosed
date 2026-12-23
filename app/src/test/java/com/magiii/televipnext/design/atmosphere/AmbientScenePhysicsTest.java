package com.magiii.televipnext.design.atmosphere;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.backdrop.StyleBackdrops;
import com.magiii.televipnext.design.atmosphere.core.scene.AuroraCurtainScene;
import com.magiii.televipnext.design.atmosphere.core.scene.DesertWindScene;
import com.magiii.televipnext.design.atmosphere.core.scene.FireworkShowScene;
import com.magiii.televipnext.design.atmosphere.core.scene.FlutterDriftScene;
import com.magiii.televipnext.design.atmosphere.core.scene.GildedBaroqueScene;
import com.magiii.televipnext.design.atmosphere.core.scene.GothicVignetteScene;
import com.magiii.televipnext.design.atmosphere.core.scene.RisingLanternEmberScene;
import com.magiii.televipnext.design.atmosphere.core.scene.SacredGeometryScene;
import com.magiii.televipnext.design.atmosphere.core.scene.SwoopingFlightScene;
import com.magiii.televipnext.design.atmosphere.core.scene.VaporwaveHorizonScene;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * Pure-JVM verification that all 16 modular Atmosphere packs run without touching Android graphics
 * during {@code init}/{@code onResize}/{@code step} and exhibit distinct physical motion behaviors.
 */
public class AmbientScenePhysicsTest {

    @Test
    public void allSixteenPacksRunPureJavaInitResizeAndStepCleanly() {
        for (AtmospherePack pk : AtmospherePacks.allBuiltIn()) {
            AmbientScene scene = pk.renderer.createAmbientScene(pk);
            scene.init(1080, 2400, 3f, 1.0f, true, 42L);
            assertTrue("Expected active elements for " + pk.id, scene.getActiveElementCount() > 0);
            float t = 0f;
            for (int frame = 0; frame < 60; frame++) {
                t += 0.016f;
                scene.step(0.016f, t, 1080, 2400, 3f);
            }
            scene.onResize(900, 360, 1080, 2400);
            for (int frame = 0; frame < 10; frame++) {
                t += 0.016f;
                scene.step(0.016f, t, 900, 360, 3f);
            }
            assertTrue("Expected active elements after resize for " + pk.id,
                    scene.getActiveElementCount() > 0);
        }
    }

    @Test
    public void allSixteenBackdropsRunPureJavaInitResizeAndStepAndVaporwaveGridScrolls() {
        for (AtmospherePack pk : AtmospherePacks.allBuiltIn()) {
            assertTrue("Expected backdrop for " + pk.id, pk.hasBackdrop());
            AmbientScene bg = pk.renderer.createBackdropScene(pk);
            bg.init(1080, 2400, 3f, 1.0f, true, 42L);
            float t = 0f;
            for (int i = 0; i < 30; i++) {
                t += 0.016f;
                bg.step(0.016f, t, 1080, 2400, 3f);
            }
            bg.onResize(900, 408, 1080, 2400);
            for (int i = 0; i < 10; i++) {
                t += 0.016f;
                bg.step(0.016f, t, 900, 408, 3f);
            }
            assertTrue("Expected non-negative element count for backdrop " + pk.id,
                    bg.getActiveElementCount() >= 0);
        }

        AtmospherePack vw = AtmospherePacks.byId(AtmospherePacks.ID_CYBER_VAPORWAVE);
        StyleBackdrops.VaporwaveBackdrop vwBg = (StyleBackdrops.VaporwaveBackdrop) vw.renderer.createBackdropScene(vw);
        vwBg.init(1080, 2400, 3f, 1.0f, true, 1L);
        float s0 = vwBg.getGridScroll();
        vwBg.step(0.25f, 0.25f, 1080, 2400, 3f);
        assertNotEquals("Vaporwave 3D perspective grid must scroll over time", s0, vwBg.getGridScroll(), 0.01f);
    }

    @Test
    public void fireworksLaunchUpwardAndProgressIntoBurstPhase() {
        AtmospherePack ny = AtmospherePacks.byId(AtmospherePacks.ID_NEW_YEAR_FIREWORKS);
        FireworkShowScene scene = (FireworkShowScene) ny.renderer.createAmbientScene(ny);
        scene.init(1080, 2400, 3f, 1.0f, false, 7L);
        assertTrue(scene.getShellCount() >= 2);
        // Shell 0 starts at phase 0.0 (launching upward)
        float startY = scene.getShellCurrentY(0);
        float apexY = scene.getShellApexY(0);
        scene.step(0.25f, 0.25f, 1080, 2400, 3f);
        float midY = scene.getShellCurrentY(0);
        assertTrue("Rocket must climb upward toward apex: startY=" + startY + " midY=" + midY + " apexY=" + apexY,
                midY < startY);
        float t = 0.25f;
        for (int i = 0; i < 60; i++) {
            t += 0.02f;
            scene.step(0.02f, t, 1080, 2400, 3f);
        }
        assertTrue("Shell should advance past launch into burst phase", scene.getShellPhase(0) > 0.26f);
    }

    @Test
    public void fireworksBackgroundCalmStaysInUpperSkyAndHeaderStripFitsInsideBand() {
        AtmospherePack ny = AtmospherePacks.byId(AtmospherePacks.ID_NEW_YEAR_FIREWORKS);

        FireworkShowScene calm = (FireworkShowScene) ny.renderer.createAmbientScene(ny);
        calm.setPresentation(AmbientScene.Presentation.BACKGROUND_CALM);
        calm.init(1080, 2400, 3f, 1.0f, false, 7L);
        assertTrue("Expected 2..4 calm shells, got " + calm.getShellCount(),
                calm.getShellCount() >= 2 && calm.getShellCount() <= 4);
        for (int i = 0; i < calm.getShellCount(); i++) {
            float ay = calm.getShellApexY(i);
            float ly = calm.getShellLaunchY(i);
            assertTrue("Calm apexY out of upper sky: " + ay, ay >= 2400f * 0.09f && ay <= 2400f * 0.53f);
            assertTrue("Calm launchY too low: " + ly, ly <= 2400f * 0.73f);
            assertTrue("Calm launchY must be below apexY", ly > ay);
        }
        float startY = calm.getShellCurrentY(0);
        float calmConfY0 = calm.getAverageConfettiY();
        float calmPitch0 = calm.getAverageConfettiPitch();
        assertTrue("Expected >= 12 calm confetti particles, got " + calm.getConfettiCount(),
                calm.getConfettiCount() >= 12);
        calm.step(0.25f, 0.25f, 1080, 2400, 3f);
        assertTrue("Calm rocket must ascend upward", calm.getShellCurrentY(0) < startY);
        assertTrue("Calm confetti must descend downward", calm.getAverageConfettiY() > calmConfY0);
        assertNotEquals("Calm confetti must tumble in 3D", calmPitch0, calm.getAverageConfettiPitch(), 0.001f);
        float t = 0.25f;
        for (int i = 0; i < 60; i++) {
            t += 0.02f;
            calm.step(0.02f, t, 1080, 2400, 3f);
        }
        assertTrue("Calm shell should progress into burst phase", calm.getShellPhase(0) > 0.26f);

        FireworkShowScene strip = (FireworkShowScene) ny.renderer.createAmbientScene(ny);
        strip.setPresentation(AmbientScene.Presentation.HEADER_STRIP);
        strip.init(1080, 140, 2.5f, 1.0f, true, 7L);
        assertTrue("Expected 2..3 header shells, got " + strip.getShellCount(),
                strip.getShellCount() >= 2 && strip.getShellCount() <= 3);
        float st = 0f;
        for (int frame = 0; frame < 200; frame++) {
            for (int i = 0; i < strip.getShellCount(); i++) {
                float ay = strip.getShellApexY(i);
                float r = strip.getShellMaxRadius(i);
                float ly = strip.getShellLaunchY(i);
                assertTrue("Header shell top overflow: ay=" + ay + " r=" + r, ay - r >= 0f);
                assertTrue("Header shell bottom overflow: ay=" + ay + " r=" + r, ay + r * 1.35f <= 140f);
                assertTrue("Header launchY must stay below apexY", ly > ay);
                assertTrue("Header launchY must fit inside band: " + ly, ly <= 140f);
            }
            st += 0.02f;
            strip.step(0.02f, st, 1080, 140, 2.5f);
        }

        // Full-screen HEADER_STRIP with explicit header band confines fireworks to [105, 245]
        // while letting falling 3D confetti span the entire canvas.
        FireworkShowScene fullHeader = (FireworkShowScene) ny.renderer.createAmbientScene(ny);
        fullHeader.setPresentation(AmbientScene.Presentation.HEADER_STRIP);
        fullHeader.setHeaderBand(105, 140);
        fullHeader.init(1080, 2400, 2.5f, 0.8f, true, 7L);
        assertTrue("Expected >= 12 full-screen confetti particles, got " + fullHeader.getConfettiCount(),
                fullHeader.getConfettiCount() >= 12);
        assertTrue("Confetti must span below header band", fullHeader.getMaxConfettiY() > 245f);
        float fullConfY0 = fullHeader.getAverageConfettiY();
        float fullPitch0 = fullHeader.getAverageConfettiPitch();
        fullHeader.step(0.20f, 0.20f, 1080, 2400, 2.5f);
        assertTrue("Header-mode confetti must descend", fullHeader.getAverageConfettiY() > fullConfY0);
        assertNotEquals("Header-mode confetti must tumble in 3D", fullPitch0, fullHeader.getAverageConfettiPitch(), 0.001f);
        float ft = 0.20f;
        for (int frame = 0; frame < 200; frame++) {
            for (int i = 0; i < fullHeader.getShellCount(); i++) {
                float ay = fullHeader.getShellApexY(i);
                float r = fullHeader.getShellMaxRadius(i);
                float ly = fullHeader.getShellLaunchY(i);
                assertTrue("Band shell top overflow: ay=" + ay + " r=" + r, ay - r >= 105f);
                assertTrue("Band shell bottom overflow: ay=" + ay + " r=" + r, ay + r * 1.35f <= 245f);
                assertTrue("Band launchY must stay below apexY", ly > ay);
                assertTrue("Band launchY must fit inside [105,245]: " + ly, ly <= 245f);
            }
            ft += 0.02f;
            fullHeader.step(0.02f, ft, 1080, 2400, 2.5f);
        }
        fullHeader.onResize(1080, 2200, 1080, 2400);
        for (int i = 0; i < fullHeader.getShellCount(); i++) {
            float ay = fullHeader.getShellApexY(i);
            float r = fullHeader.getShellMaxRadius(i);
            float ly = fullHeader.getShellLaunchY(i);
            assertTrue("Resized band shell top overflow: ay=" + ay + " r=" + r, ay - r >= 105f);
            assertTrue("Resized band shell bottom overflow: ay=" + ay + " r=" + r, ay + r * 1.35f <= 245f);
            assertTrue("Resized band launchY must stay below apexY", ly > ay);
            assertTrue("Resized band launchY must fit inside [105,245]: " + ly, ly <= 245f);
        }
    }

    @Test
    public void skyLanternsAndDiyaEmbersRiseUpward() {
        for (String id : new String[]{AtmospherePacks.ID_MID_AUTUMN, AtmospherePacks.ID_INDIA_DIWALI}) {
            AtmospherePack pk = AtmospherePacks.byId(id);
            RisingLanternEmberScene scene = (RisingLanternEmberScene) pk.renderer.createAmbientScene(pk);
            scene.init(1080, 2400, 3f, 1.0f, true, 13L);
            float y0 = scene.getAverageY();
            scene.step(0.04f, 0.04f, 1080, 2400, 3f);
            float y1 = scene.getAverageY();
            assertTrue(id + " should drift upward (y1 < y0), got y0=" + y0 + " y1=" + y1, y1 < y0);
        }
    }

    @Test
    public void halloweenBatsFlyHorizontallyAndFlapWings() {
        AtmospherePack hw = AtmospherePacks.byId(AtmospherePacks.ID_HALLOWEEN);
        SwoopingFlightScene scene = (SwoopingFlightScene) hw.renderer.createAmbientScene(hw);
        scene.init(1080, 2400, 3f, 1.0f, false, 99L);
        assertTrue(scene.getAverageAbsVx() > 0f);
        float x0 = scene.getFirstFlierX();
        float f0 = scene.getFirstFlierFlapPhase(0f);
        scene.step(0.05f, 0.05f, 1080, 2400, 3f);
        float x1 = scene.getFirstFlierX();
        float f1 = scene.getFirstFlierFlapPhase(0.05f);
        assertNotEquals("Bat must advance horizontally", x0, x1, 0.01f);
        assertNotEquals("Bat wing flap must oscillate", f0, f1, 0.001f);
    }

    @Test
    public void flutterDriftTumblesIn3dAndDescends() {
        AtmospherePack tet = AtmospherePacks.byId(AtmospherePacks.ID_TET);
        FlutterDriftScene scene = (FlutterDriftScene) tet.renderer.createAmbientScene(tet);
        scene.init(1080, 2400, 3f, 1.0f, true, 2026L);
        float y0 = scene.getAverageY();
        float p0 = scene.getAveragePitch();
        scene.step(0.03f, 0.03f, 1080, 2400, 3f);
        assertTrue("Petals should descend gently", scene.getAverageY() > y0);
        assertNotEquals("Petals should tumble (pitch advances)", p0, scene.getAveragePitch(), 0.001f);
    }

    @Test
    public void sacredGeometryRotatesAndMotesRise() {
        AtmospherePack quran = AtmospherePacks.byId(AtmospherePacks.ID_ISLAMIC_QURAN);
        SacredGeometryScene scene = (SacredGeometryScene) quran.renderer.createAmbientScene(quran);
        scene.init(1080, 2400, 3f, 1.0f, true, 5L);
        float a0 = scene.getRosetteAngleDeg();
        float y0 = scene.getAverageMoteY();
        scene.step(0.05f, 0.05f, 1080, 2400, 3f);
        assertTrue("Corner rosette should rotate smoothly", scene.getRosetteAngleDeg() > a0);
        assertTrue("Illumination motes should ascend upward", scene.getAverageMoteY() < y0);
    }

    @Test
    public void gothicVignetteCounterFlowsPetalsDownAndEmbersUp() {
        AtmospherePack gothic = AtmospherePacks.byId(AtmospherePacks.ID_GOTHIC_NOIR);
        GothicVignetteScene scene = (GothicVignetteScene) gothic.renderer.createAmbientScene(gothic);
        scene.init(1080, 2400, 3f, 1.0f, false, 11L);
        float down0 = scene.getAverageDescendingY();
        float up0 = scene.getAverageAscendingY();
        scene.step(0.04f, 0.04f, 1080, 2400, 3f);
        assertTrue("Velvet rose petals must fall downward", scene.getAverageDescendingY() > down0);
        assertTrue("Silver/candle embers must rise upward", scene.getAverageAscendingY() < up0);
    }

    @Test
    public void auroraWaveUndulatesAndHasPolarStars() {
        AtmospherePack aurora = AtmospherePacks.byId(AtmospherePacks.ID_NORDIC_AURORA);
        AuroraCurtainScene scene = (AuroraCurtainScene) aurora.renderer.createAmbientScene(aurora);
        scene.init(1080, 2400, 3f, 1.0f, false, 31L);
        assertTrue(scene.getStarCount() >= 8);
        assertNotEquals(scene.getWaveSampleY(0.1f), scene.getWaveSampleY(1.4f), 0.01f);
    }

    @Test
    public void desertWindDriftsHorizontallyVaporwaveRisesAndBaroqueTurns() {
        AtmospherePack egypt = AtmospherePacks.byId(AtmospherePacks.ID_EGYPT_PHARAOH);
        DesertWindScene desert = (DesertWindScene) egypt.renderer.createAmbientScene(egypt);
        desert.init(1080, 2400, 3f, 1.0f, true, 17L);
        float dx0 = desert.getAverageX();
        desert.step(0.04f, 0.04f, 1080, 2400, 3f);
        assertNotEquals("Egypt desert sand must drift horizontally", dx0, desert.getAverageX(), 0.05f);

        AtmospherePack vapor = AtmospherePacks.byId(AtmospherePacks.ID_CYBER_VAPORWAVE);
        VaporwaveHorizonScene vw = (VaporwaveHorizonScene) vapor.renderer.createAmbientScene(vapor);
        vw.init(1080, 2400, 3f, 1.0f, false, 29L);
        float vy0 = vw.getAverageY();
        vw.step(0.04f, 0.04f, 1080, 2400, 3f);
        assertTrue("Vaporwave wireframes must rise upward", vw.getAverageY() < vy0);

        AtmospherePack baroque = AtmospherePacks.byId(AtmospherePacks.ID_ROYAL_BAROQUE);
        GildedBaroqueScene gb = (GildedBaroqueScene) baroque.renderer.createAmbientScene(baroque);
        gb.init(1080, 2400, 3f, 1.0f, true, 41L);
        float ba0 = gb.getAverageAngle();
        gb.step(0.05f, 0.05f, 1080, 2400, 3f);
        assertNotEquals("Baroque filigree stars should rotate", ba0, gb.getAverageAngle(), 0.01f);
    }

    @Test
    public void allSixteenScenesAndBackdropsReleaseSafelyAndIdempotentlyOnJvm() {
        for (AtmospherePack pk : AtmospherePacks.allBuiltIn()) {
            AmbientScene scene = pk.renderer.createAmbientScene(pk);
            scene.release();
            scene.init(1080, 2400, 3f, 1.0f, true, 42L);
            scene.step(0.016f, 0.016f, 1080, 2400, 3f);
            scene.release();
            scene.release();
            scene.step(0.016f, 0.032f, 1080, 2400, 3f);
            assertTrue("Scene should keep working after release for " + pk.id,
                    scene.getActiveElementCount() > 0);

            AmbientScene bg = pk.renderer.createBackdropScene(pk);
            bg.release();
            bg.init(1080, 2400, 3f, 1.0f, false, 42L);
            bg.step(0.016f, 0.016f, 1080, 2400, 3f);
            bg.release();
            bg.release();
            bg.step(0.016f, 0.032f, 1080, 2400, 3f);
            assertTrue("Backdrop should keep working after release for " + pk.id,
                    bg.getActiveElementCount() >= 0);
        }
    }

    @Test
    public void alphaScalingHelpersPreserveRgbAndHandleEdgeScales() {
        assertEquals(0, AtmosphereDrawContext.scaleAlphaByte(200, 0f));
        assertEquals(0, AtmosphereDrawContext.scaleAlphaByte(0, 0.56f));
        assertEquals(143, AtmosphereDrawContext.scaleAlphaByte(255, 0.56f));
        assertEquals(214, AtmosphereDrawContext.scaleAlphaByte(255, 0.84f));
        assertEquals(255, AtmosphereDrawContext.scaleAlphaByte(255, 1.0f));
        assertEquals(120, AtmosphereDrawContext.scaleAlphaByte(120, 1.0f));
        assertEquals(255, AtmosphereDrawContext.scaleAlphaByte(300, 1.0f));
        assertEquals(0, AtmosphereDrawContext.scaleAlphaByte(-10, 0.84f));

        assertEquals(0x00123456, AtmosphereDrawContext.scaleColorAlpha(0x00123456, 0.56f));
        assertEquals(0x8F123456, AtmosphereDrawContext.scaleColorAlpha(0xFF123456, 0.56f));
        assertEquals(0xD6ABCDEF, AtmosphereDrawContext.scaleColorAlpha(0xFFABCDEF, 0.84f));
        assertEquals(0x00ABCDEF, AtmosphereDrawContext.scaleColorAlpha(0xFFABCDEF, 0f));
        assertEquals(0xFFABCDEF, AtmosphereDrawContext.scaleColorAlpha(0xFFABCDEF, 1.0f));
    }
}
