package com.magiii.televipnext.design.custom;

import com.magiii.televipnext.design.atmosphere.ParticleShape;
import com.magiii.televipnext.design.material.SurfaceMaterial;

import org.junit.Test;

import java.util.Base64;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class CustomThemeCodecTest {

    @Test
    public void roundTripsPortableTvThemeJsonWithEmbeddedImagePayload() {
        CustomThemeSpec spec = CustomThemeSpec.createVietnamNonLaStarter();
        spec.name = "Việt Nam — Nón Lá Studio";
        spec.author = "Dat";
        spec.material = SurfaceMaterial.MATERIAL_YOU.slug;
        spec.cornerScale = 1.2f;
        spec.particleShape = ParticleShape.LOTUS_PETAL.id;
        spec.badgeImageWebpBase64 = Base64.getEncoder().encodeToString(new byte[]{1, 2, 3, 4, 5, 6, 7, 8});

        String json = CustomThemeCodec.exportToJson(spec, true);
        assertTrue(json.contains("\"format\": \"televipnext_theme\""));
        assertTrue(json.contains("\"version\": 1"));

        CustomThemeCodec.ParseResult parsed = CustomThemeCodec.parseFromJson("\uFEFF" + json);
        assertTrue(parsed.valid);
        assertFalse(parsed.unsupportedVersion);
        assertNotNull(parsed.theme);
        assertEquals("Việt Nam — Nón Lá Studio", parsed.theme.name);
        assertEquals("Dat", parsed.theme.author);
        assertEquals(SurfaceMaterial.MATERIAL_YOU, parsed.theme.resolveMaterial());
        assertEquals(1.2f, parsed.theme.cornerScale, 0.001f);
        assertEquals(ParticleShape.LOTUS_PETAL, parsed.theme.resolveParticleShape());
        assertEquals(spec.badgeImageWebpBase64, parsed.theme.badgeImageWebpBase64);
    }

    @Test
    public void rejectsInvalidOrOversizedOrUnsupportedThemesSafely() {
        assertFalse(CustomThemeCodec.parseFromJson(null).valid);
        assertFalse(CustomThemeCodec.parseFromJson("").valid);
        assertFalse(CustomThemeCodec.parseFromJson("{bad}").valid);
        assertFalse(CustomThemeCodec.parseFromJson("{\"format\":\"other\",\"version\":1,\"theme\":{}}").valid);

        CustomThemeCodec.ParseResult future = CustomThemeCodec.parseFromJson(
                "{\"format\":\"televipnext_theme\",\"version\":99,\"theme\":{}}");
        assertFalse(future.valid);
        assertTrue(future.unsupportedVersion);

        // Invalid Base64 attachment is stripped cleanly without failing theme import
        String badB64 = "{\"format\":\"televipnext_theme\",\"version\":1,\"theme\":"
                + "{\"name\":\"Safe\",\"badgeImageWebpBase64\":\"!!!not-base64!!!\"}}";
        CustomThemeCodec.ParseResult res = CustomThemeCodec.parseFromJson(badB64);
        assertTrue(res.valid);
        assertEquals("", res.theme.badgeImageWebpBase64);

        CustomThemeSpec named = new CustomThemeSpec();
        named.name = "Vietnam / Non La!";
        assertEquals("TeleVipNext_Vietnam_Non_La.tvtheme.json",
                CustomThemeCodec.buildExportFileName(named));
    }
}
