package com.magiii.televipnext.design.atmosphere;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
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
}
