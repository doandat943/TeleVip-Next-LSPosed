package com.magiii.televipnext.design.atmosphere;

import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.magiii.televipnext.core.calendar.LunarCalendar;

/**
 * Registry of all 8 built-in cultural &amp; holiday Atmosphere Packs (plus {@link #NONE}).
 * <p>
 * Replaces the single hardcoded Christmas theme with an extensible, culturally expressive pack
 * system covering Vietnam (Nón Lá, Tết, Trung Thu), Japan (Sakura), Korea (Autumn), Christmas,
 * Halloween, and New Year Fireworks.
 */
public final class AtmospherePacks {

    public static final String ID_NONE = "none";
    public static final String ID_VIETNAM_NON_LA = "vietnam_non_la";
    public static final String ID_TET = "tet_lunar_new_year";
    public static final String ID_CHRISTMAS = "christmas";
    public static final String ID_MID_AUTUMN = "mid_autumn";
    public static final String ID_JAPAN_SAKURA = "japan_sakura";
    public static final String ID_KOREA_AUTUMN = "korea_autumn";
    public static final String ID_HALLOWEEN = "halloween";
    public static final String ID_NEW_YEAR_FIREWORKS = "new_year_fireworks";

    public static final AtmospherePack NONE = AtmospherePack.builder(ID_NONE)
            .keys(Keys.DesignAtmosphereOff, "", "")
            .accents(0xFF007AFF, 0xFF58A6FF, 0xFF5856D6, 0xFFA78BFA)
            .particles(ParticleShape.NONE, 0f, new int[0], new int[0])
            .artwork(AtmospherePack.EmblemHatStyle.NONE, AtmospherePack.HeaderMotif.NONE)
            .build();

    public static final AtmospherePack VIETNAM_NON_LA = AtmospherePack.builder(ID_VIETNAM_NON_LA)
            .keys(Keys.DesignPackVietnamNonLa, Keys.DesignPackVietnamNonLaDesc, Keys.DesignGreetingVietnamNonLa)
            .accents(0xFFC81E2B, 0xFFFF6B72, 0xFFD97706, 0xFFFBBF24)
            .backdropWash(0x16C81E2B, 0x1EE63946)
            .particles(
                    ParticleShape.LOTUS_PETAL,
                    0.85f,
                    new int[]{0xFFE85D75, 0xFFD97706, 0xFFF48FB1, 0xFFC81E2B},
                    new int[]{0xFFFF8FAB, 0xFFFBBF24, 0xFFFFB3C6, 0xFFFF6B72})
            .artwork(AtmospherePack.EmblemHatStyle.NON_LA, AtmospherePack.HeaderMotif.VIETNAM_NON_LA_BAMBOO)
            .build();

    public static final AtmospherePack TET_LUNAR_NEW_YEAR = AtmospherePack.builder(ID_TET)
            .keys(Keys.DesignPackTet, Keys.DesignPackTetDesc, Keys.DesignGreetingTet)
            .accents(0xFFD62828, 0xFFFF5C5C, 0xFFE6A100, 0xFFFFD166)
            .backdropWash(0x18D62828, 0x22D62828)
            .particles(
                    ParticleShape.BLOSSOM_PETAL,
                    0.95f,
                    new int[]{0xFFE6A100, 0xFFF472B6, 0xFFD62828, 0xFFFBBF24},
                    new int[]{0xFFFFD166, 0xFFF9A8D4, 0xFFFF758F, 0xFFFDE047})
            .artwork(AtmospherePack.EmblemHatStyle.LANTERN_CROWN, AtmospherePack.HeaderMotif.TET_LANTERNS)
            .season(LunarCalendar::isTetSeason)
            .build();

    public static final AtmospherePack CHRISTMAS = AtmospherePack.builder(ID_CHRISTMAS)
            .keys(Keys.DesignPackChristmas, Keys.DesignPackChristmasDesc, Keys.DesignGreetingChristmas)
            .accents(0xFF1B8A5A, 0xFF4ADE80, 0xFFD63230, 0xFFF87171)
            .backdropWash(0x162E8B57, 0x1E22C55E)
            .particles(
                    ParticleShape.SNOWFLAKE,
                    1.0f,
                    new int[]{0xFF60A5FA, 0xFF38BDF8, 0xFF93C5FD, 0xFF7DD3FC},
                    new int[]{0xFFFFFFFF, 0xFFE0F2FE, 0xFFBAE6FD, 0xFFDBEAFE})
            .artwork(AtmospherePack.EmblemHatStyle.SANTA_HAT, AtmospherePack.HeaderMotif.CHRISTMAS_FAIRY_LIGHTS)
            .season((y, m, d) -> (m == 12) || (m == 1 && d <= 5))
            .build();

    public static final AtmospherePack MID_AUTUMN = AtmospherePack.builder(ID_MID_AUTUMN)
            .keys(Keys.DesignPackMidAutumn, Keys.DesignPackMidAutumnDesc, Keys.DesignGreetingMidAutumn)
            .accents(0xFFD97706, 0xFFFBBF24, 0xFF4F46E5, 0xFF818CF8)
            .backdropWash(0x16D97706, 0x226366F1)
            .particles(
                    ParticleShape.STAR_LANTERN,
                    0.85f,
                    new int[]{0xFFF59E0B, 0xFFEF4444, 0xFFD97706, 0xFF6366F1},
                    new int[]{0xFFFDE047, 0xFFFBBF24, 0xFFFB7185, 0xFFA5B4FC})
            .artwork(AtmospherePack.EmblemHatStyle.MOON_HALO, AtmospherePack.HeaderMotif.MID_AUTUMN_MOON_STARS)
            .season(LunarCalendar::isMidAutumnSeason)
            .build();

    public static final AtmospherePack JAPAN_SAKURA = AtmospherePack.builder(ID_JAPAN_SAKURA)
            .keys(Keys.DesignPackSakura, Keys.DesignPackSakuraDesc, Keys.DesignGreetingSakura)
            .accents(0xFFDB2777, 0xFFF472B6, 0xFFEC4899, 0xFFFBCFE8)
            .backdropWash(0x16EC4899, 0x1EF472B6)
            .particles(
                    ParticleShape.SAKURA_PETAL,
                    0.95f,
                    new int[]{0xFFF472B6, 0xFFFB7185, 0xFFF9A8D4, 0xFFEC4899},
                    new int[]{0xFFFBCFE8, 0xFFF9A8D4, 0xFFFDA4AF, 0xFFF472B6})
            .artwork(AtmospherePack.EmblemHatStyle.SAKURA_CROWN, AtmospherePack.HeaderMotif.SAKURA_BRANCH)
            .season((y, m, d) -> (m == 3 && d >= 20) || (m == 4 && d <= 20))
            .build();

    public static final AtmospherePack KOREA_AUTUMN = AtmospherePack.builder(ID_KOREA_AUTUMN)
            .keys(Keys.DesignPackKoreaAutumn, Keys.DesignPackKoreaAutumnDesc, Keys.DesignGreetingKoreaAutumn)
            .accents(0xFFC2410C, 0xFFFB923C, 0xFFB45309, 0xFFFBBF24)
            .backdropWash(0x16EA580C, 0x1EEA580C)
            .particles(
                    ParticleShape.MAPLE_LEAF,
                    0.9f,
                    new int[]{0xFFDC2626, 0xFFEA580C, 0xFFD97706, 0xFFB45309},
                    new int[]{0xFFF87171, 0xFFFB923C, 0xFFFBBF24, 0xFFFDE047})
            .artwork(AtmospherePack.EmblemHatStyle.MAPLE_CROWN, AtmospherePack.HeaderMotif.KOREA_AUTUMN_CANOPY)
            .season((y, m, d) -> (m == 10 && d >= 15) || (m == 11 && d <= 20))
            .build();

    public static final AtmospherePack HALLOWEEN = AtmospherePack.builder(ID_HALLOWEEN)
            .keys(Keys.DesignPackHalloween, Keys.DesignPackHalloweenDesc, Keys.DesignGreetingHalloween)
            .accents(0xFF7C3AED, 0xFFA78BFA, 0xFFEA580C, 0xFFFB923C)
            .backdropWash(0x187C3AED, 0x247C3AED)
            .particles(
                    ParticleShape.BAT_SPARK,
                    0.8f,
                    new int[]{0xFF7C3AED, 0xFFEA580C, 0xFF6D28D9, 0xFFF59E0B},
                    new int[]{0xFFA78BFA, 0xFFFB923C, 0xFFC084FC, 0xFFFBBF24})
            .artwork(AtmospherePack.EmblemHatStyle.WITCH_HAT, AtmospherePack.HeaderMotif.HALLOWEEN_MOON_BATS)
            .season((y, m, d) -> (m == 10 && d >= 24) || (m == 11 && d <= 2))
            .build();

    public static final AtmospherePack NEW_YEAR_FIREWORKS = AtmospherePack.builder(ID_NEW_YEAR_FIREWORKS)
            .keys(Keys.DesignPackNewYear, Keys.DesignPackNewYearDesc, Keys.DesignGreetingNewYear)
            .accents(0xFF2563EB, 0xFF60A5FA, 0xFFD97706, 0xFFFDE047)
            .backdropWash(0x162563EB, 0x223B82F6)
            .particles(
                    ParticleShape.FIREWORK_SPARK,
                    1.0f,
                    new int[]{0xFF2563EB, 0xFFF59E0B, 0xFFEC4899, 0xFF06B6D4},
                    new int[]{0xFFFDE047, 0xFF38BDF8, 0xFFF472B6, 0xFFA78BFA})
            .artwork(AtmospherePack.EmblemHatStyle.PARTY_HAT, AtmospherePack.HeaderMotif.NEW_YEAR_FIREWORKS)
            .season((y, m, d) -> (m == 12 && d == 31) || (m == 1 && d <= 3))
            .build();

    private static final Map<String, AtmospherePack> BY_ID = new LinkedHashMap<>();
    private static final List<AtmospherePack> BUILT_IN_PACKS;
    /** Auto-seasonal priority order (shorter/more specific celebrations take precedence over overlaps like Dec 31–Jan 3 vs Christmas). */
    private static final List<AtmospherePack> SEASONAL_PRIORITY;

    static {
        AtmospherePack[] packs = new AtmospherePack[]{
                VIETNAM_NON_LA,
                TET_LUNAR_NEW_YEAR,
                CHRISTMAS,
                MID_AUTUMN,
                JAPAN_SAKURA,
                KOREA_AUTUMN,
                HALLOWEEN,
                NEW_YEAR_FIREWORKS
        };
        BY_ID.put(NONE.id, NONE);
        List<AtmospherePack> list = new ArrayList<>();
        for (AtmospherePack p : packs) {
            BY_ID.put(p.id, p);
            list.add(p);
        }
        BUILT_IN_PACKS = Collections.unmodifiableList(list);

        List<AtmospherePack> priority = new ArrayList<>();
        priority.add(NEW_YEAR_FIREWORKS); // Dec 31 - Jan 3 overrides Christmas during New Year window
        priority.add(TET_LUNAR_NEW_YEAR);
        priority.add(MID_AUTUMN);
        priority.add(HALLOWEEN);          // Oct 24 - Nov 2 overrides Korea Autumn during Halloween week
        priority.add(CHRISTMAS);
        priority.add(JAPAN_SAKURA);
        priority.add(KOREA_AUTUMN);
        SEASONAL_PRIORITY = Collections.unmodifiableList(priority);
    }

    private AtmospherePacks() {}

    /** All 8 built-in cultural &amp; holiday packs in user-facing order. */
    public static List<AtmospherePack> allBuiltIn() {
        return BUILT_IN_PACKS;
    }

    /** Seasonal auto-detection packs in precedence order. */
    public static List<AtmospherePack> seasonalPriorityOrder() {
        return SEASONAL_PRIORITY;
    }

    public static AtmospherePack byId(String id) {
        if (id == null || id.trim().isEmpty()) return NONE;
        AtmospherePack found = BY_ID.get(id.trim());
        return found != null ? found : NONE;
    }

    public static boolean isBuiltInId(String id) {
        return id != null && BY_ID.containsKey(id.trim());
    }
}
