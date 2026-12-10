package com.magiii.televipnext.design.atmosphere;

/**
 * Immutable descriptor for a cultural, seasonal, or custom Atmosphere Pack.
 * <p>
 * Drives emblem accessories (e.g. Vietnamese Nón Lá, Santa Hat, Sakura Crown), overhead header
 * motifs, ambient floating particles, and harmonious accent tints across TeleVip Next and the
 * optional Telegram overlay.
 */
public final class AtmospherePack {

    public enum EmblemHatStyle {
        NONE,
        NON_LA,
        LANTERN_CROWN,
        SANTA_HAT,
        MOON_HALO,
        SAKURA_CROWN,
        MAPLE_CROWN,
        WITCH_HAT,
        PARTY_HAT
    }

    public enum HeaderMotif {
        NONE,
        VIETNAM_NON_LA_BAMBOO,
        TET_LANTERNS,
        CHRISTMAS_FAIRY_LIGHTS,
        MID_AUTUMN_MOON_STARS,
        SAKURA_BRANCH,
        KOREA_AUTUMN_CANOPY,
        HALLOWEEN_MOON_BATS,
        NEW_YEAR_FIREWORKS,
        CUSTOM_BANNER
    }

    public interface SeasonMatcher {
        boolean matches(int year, int month, int day);
    }

    public final String id;
    public final String titleKey;
    public final String subtitleKey;
    public final String greetingKey;
    public final String customTitle;
    public final int accentLight;
    public final int accentDark;
    public final int secondaryLight;
    public final int secondaryDark;
    public final int backdropWashLight;
    public final int backdropWashDark;
    public final ParticleShape particleShape;
    public final int[] particleColorsLight;
    public final int[] particleColorsDark;
    public final float particleDensity;
    public final EmblemHatStyle emblemHatStyle;
    public final HeaderMotif headerMotif;
    public final String customBannerBase64;
    public final String customBadgeBase64;
    private final SeasonMatcher seasonMatcher;

    private AtmospherePack(Builder b) {
        this.id = b.id;
        this.titleKey = b.titleKey;
        this.subtitleKey = b.subtitleKey;
        this.greetingKey = b.greetingKey;
        this.customTitle = b.customTitle;
        this.accentLight = b.accentLight;
        this.accentDark = b.accentDark;
        this.secondaryLight = b.secondaryLight;
        this.secondaryDark = b.secondaryDark;
        this.backdropWashLight = b.backdropWashLight;
        this.backdropWashDark = b.backdropWashDark;
        this.particleShape = b.particleShape != null ? b.particleShape : ParticleShape.NONE;
        this.particleColorsLight = b.particleColorsLight != null ? b.particleColorsLight.clone() : new int[0];
        this.particleColorsDark = b.particleColorsDark != null ? b.particleColorsDark.clone() : new int[0];
        this.particleDensity = b.particleDensity;
        this.emblemHatStyle = b.emblemHatStyle != null ? b.emblemHatStyle : EmblemHatStyle.NONE;
        this.headerMotif = b.headerMotif != null ? b.headerMotif : HeaderMotif.NONE;
        this.customBannerBase64 = b.customBannerBase64 != null ? b.customBannerBase64 : "";
        this.customBadgeBase64 = b.customBadgeBase64 != null ? b.customBadgeBase64 : "";
        this.seasonMatcher = b.seasonMatcher;
    }

    public boolean isNone() {
        return AtmospherePacks.ID_NONE.equals(id);
    }

    public boolean isActive() {
        return !isNone();
    }

    public boolean hasParticles() {
        return particleShape != ParticleShape.NONE && particleDensity > 0.01f;
    }

    public boolean isInSeason(int year, int month, int day) {
        return seasonMatcher != null && seasonMatcher.matches(year, month, day);
    }

    public static Builder builder(String id) {
        return new Builder(id);
    }

    public static final class Builder {
        private final String id;
        private String titleKey = "";
        private String subtitleKey = "";
        private String greetingKey = "";
        private String customTitle = "";
        private int accentLight = 0xFF007AFF;
        private int accentDark = 0xFF58A6FF;
        private int secondaryLight = 0xFF5856D6;
        private int secondaryDark = 0xFFA78BFA;
        private int backdropWashLight = 0x00000000;
        private int backdropWashDark = 0x00000000;
        private ParticleShape particleShape = ParticleShape.NONE;
        private int[] particleColorsLight = new int[0];
        private int[] particleColorsDark = new int[0];
        private float particleDensity = 0.8f;
        private EmblemHatStyle emblemHatStyle = EmblemHatStyle.NONE;
        private HeaderMotif headerMotif = HeaderMotif.NONE;
        private String customBannerBase64 = "";
        private String customBadgeBase64 = "";
        private SeasonMatcher seasonMatcher;

        private Builder(String id) {
            this.id = id;
        }

        public Builder keys(String titleKey, String subtitleKey, String greetingKey) {
            this.titleKey = titleKey != null ? titleKey : "";
            this.subtitleKey = subtitleKey != null ? subtitleKey : "";
            this.greetingKey = greetingKey != null ? greetingKey : "";
            return this;
        }

        public Builder customTitle(String customTitle) {
            this.customTitle = customTitle != null ? customTitle : "";
            return this;
        }

        public Builder accents(int accentLight, int accentDark, int secondaryLight, int secondaryDark) {
            this.accentLight = accentLight;
            this.accentDark = accentDark;
            this.secondaryLight = secondaryLight;
            this.secondaryDark = secondaryDark;
            return this;
        }

        public Builder backdropWash(int lightColor, int darkColor) {
            this.backdropWashLight = lightColor;
            this.backdropWashDark = darkColor;
            return this;
        }

        public Builder particles(ParticleShape shape, float density, int[] lightColors, int[] darkColors) {
            this.particleShape = shape;
            this.particleDensity = density;
            this.particleColorsLight = lightColors;
            this.particleColorsDark = darkColors;
            return this;
        }

        public Builder artwork(EmblemHatStyle hat, HeaderMotif motif) {
            this.emblemHatStyle = hat;
            this.headerMotif = motif;
            return this;
        }

        public Builder customMedia(String badgeBase64, String bannerBase64) {
            this.customBadgeBase64 = badgeBase64;
            this.customBannerBase64 = bannerBase64;
            return this;
        }

        public Builder season(SeasonMatcher matcher) {
            this.seasonMatcher = matcher;
            return this;
        }

        public AtmospherePack build() {
            return new AtmospherePack(this);
        }
    }
}
