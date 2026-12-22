package com.magiii.televipnext.design.atmosphere;

import com.magiii.televipnext.design.atmosphere.core.AtmosphereRenderer;

/**
 * Immutable descriptor for a modular cultural, seasonal, or fashion/aesthetic Atmosphere Pack.
 * <p>
 * All visual drawing, icon rendering, title accessories, header garlands, bespoke ambient
 * simulations, and wallpaper motifs live inside the pack's own {@link AtmosphereRenderer} under
 * {@code design/atmosphere/packs/}.
 */
public final class AtmospherePack {

    public enum Category {
        VIETNAM,
        FESTIVALS,
        CULTURE,
        STYLE
    }

    public enum MotionKind {
        NONE,
        FLUTTER_DRIFT,
        FIREWORK_BURST,
        RISING_LANTERN,
        AURORA_CURTAIN,
        SWOOPING_FLIGHT,
        SNOWFALL,
        DESERT_WIND,
        VAPORWAVE_HORIZON,
        SACRED_GEOMETRY,
        GOTHIC_VEIL,
        GILDED_BAROQUE
    }

    public interface SeasonMatcher {
        boolean matches(int year, int month, int day);
    }

    public final String id;
    public final Category category;
    public final String titleKey;
    public final String subtitleKey;
    public final String greetingKey;
    public final int accentLight;
    public final int accentDark;
    public final int secondaryLight;
    public final int secondaryDark;
    public final int backdropWashLight;
    public final int backdropWashDark;
    public final MotionKind motionKind;
    public final int[] particleColorsLight;
    public final int[] particleColorsDark;
    public final float particleDensity;
    public final AtmosphereRenderer renderer;
    private final SeasonMatcher seasonMatcher;

    private AtmospherePack(Builder b) {
        this.id = b.id;
        this.category = b.category != null ? b.category : Category.CULTURE;
        this.titleKey = b.titleKey;
        this.subtitleKey = b.subtitleKey;
        this.greetingKey = b.greetingKey;
        this.accentLight = b.accentLight;
        this.accentDark = b.accentDark;
        this.secondaryLight = b.secondaryLight;
        this.secondaryDark = b.secondaryDark;
        this.backdropWashLight = b.backdropWashLight;
        this.backdropWashDark = b.backdropWashDark;
        this.motionKind = b.motionKind != null ? b.motionKind : MotionKind.NONE;
        this.particleColorsLight = b.particleColorsLight != null ? b.particleColorsLight.clone() : new int[0];
        this.particleColorsDark = b.particleColorsDark != null ? b.particleColorsDark.clone() : new int[0];
        this.particleDensity = b.particleDensity;
        this.renderer = b.renderer != null ? b.renderer : AtmosphereRenderer.NONE;
        this.seasonMatcher = b.seasonMatcher;
    }

    public boolean isNone() {
        return AtmospherePacks.ID_NONE.equals(id);
    }

    public boolean isActive() {
        return !isNone();
    }

    public boolean hasParticles() {
        return isActive() && motionKind != MotionKind.NONE && particleDensity > 0.01f;
    }

    public boolean hasHeaderDecor() {
        return isActive() && renderer.hasHeaderDecor();
    }

    public boolean hasTitleAccessory() {
        return isActive() && renderer.hasTitleAccessory();
    }

    public boolean hasBackdrop() {
        return isActive() && renderer.hasBackdrop();
    }

    public boolean isInSeason(int year, int month, int day) {
        return seasonMatcher != null && seasonMatcher.matches(year, month, day);
    }

    public static Builder builder(String id) {
        return new Builder(id);
    }

    public static final class Builder {
        private final String id;
        private Category category = Category.CULTURE;
        private String titleKey = "";
        private String subtitleKey = "";
        private String greetingKey = "";
        private int accentLight = 0xFF007AFF;
        private int accentDark = 0xFF58A6FF;
        private int secondaryLight = 0xFF5856D6;
        private int secondaryDark = 0xFFA78BFA;
        private int backdropWashLight = 0x00000000;
        private int backdropWashDark = 0x00000000;
        private MotionKind motionKind = MotionKind.NONE;
        private int[] particleColorsLight = new int[0];
        private int[] particleColorsDark = new int[0];
        private float particleDensity = 0.8f;
        private AtmosphereRenderer renderer = AtmosphereRenderer.NONE;
        private SeasonMatcher seasonMatcher;

        private Builder(String id) {
            this.id = id;
        }

        public Builder category(Category category) {
            this.category = category != null ? category : Category.CULTURE;
            return this;
        }

        public Builder keys(String titleKey, String subtitleKey, String greetingKey) {
            this.titleKey = titleKey != null ? titleKey : "";
            this.subtitleKey = subtitleKey != null ? subtitleKey : "";
            this.greetingKey = greetingKey != null ? greetingKey : "";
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

        public Builder motion(MotionKind kind, float density, int[] lightColors, int[] darkColors) {
            this.motionKind = kind != null ? kind : MotionKind.NONE;
            this.particleDensity = density;
            this.particleColorsLight = lightColors;
            this.particleColorsDark = darkColors;
            return this;
        }

        public Builder renderer(AtmosphereRenderer renderer) {
            this.renderer = renderer != null ? renderer : AtmosphereRenderer.NONE;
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
