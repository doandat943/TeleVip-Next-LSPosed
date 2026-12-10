package com.magiii.televipnext.design.custom;

import com.magiii.televipnext.design.atmosphere.ParticleShape;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.UUID;

/**
 * Serializable custom theme specification stored in {@link DesignConfig} and shared via
 * portable single-file {@code .tvtheme.json} bundles.
 */
public final class CustomThemeSpec {

    public String id = "";
    public String name = "My Custom Theme";
    public String author = "";
    public String material = SurfaceMaterial.LIQUID_GLASS.slug;
    public String accentLight = "#007AFF";
    public String accentDark = "#58A6FF";
    public String secondaryLight = "#5856D6";
    public String secondaryDark = "#A78BFA";
    public String surfaceTintLight = "#F2F6FC";
    public String surfaceTintDark = "#0A101C";
    public float cornerScale = 1.0f;
    public String particleShape = ParticleShape.NONE.id;
    public String particleColorLight = "#E63946";
    public String particleColorDark = "#FFD166";
    public float particleDensity = 0.7f;
    /** Optional built-in atmosphere pack ID to layer emblem/header art from (e.g. {@code "vietnam_non_la"}). */
    public String baseAtmosphereId = "none";
    /** Optional base64-encoded WEBP_LOSSY badge icon (<= 96 KB raw bytes). */
    public String badgeImageWebpBase64 = "";
    /** Optional base64-encoded WEBP_LOSSY header artwork banner (<= 96 KB raw bytes). */
    public String headerBannerWebpBase64 = "";

    public CustomThemeSpec() {}

    public CustomThemeSpec copy() {
        CustomThemeSpec c = new CustomThemeSpec();
        c.id = id;
        c.name = name;
        c.author = author;
        c.material = material;
        c.accentLight = accentLight;
        c.accentDark = accentDark;
        c.secondaryLight = secondaryLight;
        c.secondaryDark = secondaryDark;
        c.surfaceTintLight = surfaceTintLight;
        c.surfaceTintDark = surfaceTintDark;
        c.cornerScale = cornerScale;
        c.particleShape = particleShape;
        c.particleColorLight = particleColorLight;
        c.particleColorDark = particleColorDark;
        c.particleDensity = particleDensity;
        c.baseAtmosphereId = baseAtmosphereId;
        c.badgeImageWebpBase64 = badgeImageWebpBase64;
        c.headerBannerWebpBase64 = headerBannerWebpBase64;
        return c;
    }

    public void normalize() {
        if (id == null || id.trim().isEmpty()) {
            id = "theme_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        } else {
            id = id.trim();
        }
        if (name == null || name.trim().isEmpty()) {
            name = "Custom Theme";
        } else {
            name = name.trim();
            if (name.length() > 48) name = name.substring(0, 48);
        }
        author = author != null ? author.trim() : "";
        if (author.length() > 36) author = author.substring(0, 36);

        material = SurfaceMaterial.fromSlug(material).slug;
        accentLight = normalizeHex(accentLight, "#007AFF");
        accentDark = normalizeHex(accentDark, "#58A6FF");
        secondaryLight = normalizeHex(secondaryLight, "#5856D6");
        secondaryDark = normalizeHex(secondaryDark, "#A78BFA");
        surfaceTintLight = normalizeHex(surfaceTintLight, "#F2F6FC");
        surfaceTintDark = normalizeHex(surfaceTintDark, "#0A101C");
        cornerScale = MaterialSpec.clampCornerScale(cornerScale);
        particleShape = ParticleShape.fromId(particleShape).id;
        particleColorLight = normalizeHex(particleColorLight, accentLight);
        particleColorDark = normalizeHex(particleColorDark, accentDark);
        if (Float.isNaN(particleDensity) || Float.isInfinite(particleDensity)) {
            particleDensity = 0.7f;
        }
        particleDensity = Math.max(0f, Math.min(1.5f, particleDensity));
        baseAtmosphereId = baseAtmosphereId != null && !baseAtmosphereId.trim().isEmpty()
                ? baseAtmosphereId.trim()
                : "none";
        badgeImageWebpBase64 = sanitizeBase64(badgeImageWebpBase64);
        headerBannerWebpBase64 = sanitizeBase64(headerBannerWebpBase64);
    }

    public SurfaceMaterial resolveMaterial() {
        return SurfaceMaterial.fromSlug(material);
    }

    public ParticleShape resolveParticleShape() {
        return ParticleShape.fromId(particleShape);
    }

    public boolean hasBadgeImage() {
        return badgeImageWebpBase64 != null && !badgeImageWebpBase64.isEmpty();
    }

    public boolean hasHeaderBanner() {
        return headerBannerWebpBase64 != null && !headerBannerWebpBase64.isEmpty();
    }

    public static CustomThemeSpec createVietnamNonLaStarter() {
        CustomThemeSpec s = new CustomThemeSpec();
        s.id = "starter_vietnam_non_la";
        s.name = "Việt Nam — Nón Lá";
        s.author = "TeleVip Next";
        s.material = SurfaceMaterial.LIQUID_GLASS.slug;
        s.accentLight = "#C81E2B";
        s.accentDark = "#FF6B72";
        s.secondaryLight = "#D97706";
        s.secondaryDark = "#FBBF24";
        s.surfaceTintLight = "#FDF6F2";
        s.surfaceTintDark = "#160D10";
        s.cornerScale = 1.05f;
        s.particleShape = ParticleShape.LOTUS_PETAL.id;
        s.particleColorLight = "#E85D75";
        s.particleColorDark = "#FBBF24";
        s.particleDensity = 0.75f;
        s.baseAtmosphereId = "vietnam_non_la";
        return s;
    }

    private static String normalizeHex(String raw, String fallback) {
        int fallbackColor = ContrastGuard.parseHexColor(fallback, 0xFF007AFF);
        int parsed = ContrastGuard.parseHexColor(raw, fallbackColor);
        return ContrastGuard.toRgbHex(parsed);
    }

    private static String sanitizeBase64(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        // 96 KB raw bytes -> ~131,072 Base64 chars max
        if (trimmed.length() > CustomThemeCodec.MAX_BASE64_IMAGE_CHARS) {
            return "";
        }
        return trimmed;
    }
}
