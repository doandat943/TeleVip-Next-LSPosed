package com.magiii.televipnext.design.atmosphere;

import com.magiii.televipnext.core.calendar.LunarCalendar;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry of all 16 built-in cultural, holiday, and aesthetic Atmosphere Packs (plus {@link #NONE}),
 * grouped across four categories:
 * <ul>
 *     <li><b>Vietnam</b> — Nón Lá &amp; Lotus, Tết Cổ Truyền (Bánh Chưng, lá dong/lá tẻ, lì xì, hoa mai/đào), Mid-Autumn</li>
 *     <li><b>Festivals</b> — Happy New Year Fireworks, Christmas, Halloween, India Diwali</li>
 *     <li><b>Culture</b> — Islamic Sacred Geometry (Quran / Rub el Hizb &amp; Fanous), Japan Sakura,
 *         Korea Autumn, Ancient Egypt, Nordic Aurora</li>
 *     <li><b>Style</b> — Gothic Noir, Synth Vaporwave, Royal Baroque, Botanical Cottage</li>
 * </ul>
 */
public final class AtmospherePacks {

    public static final String ID_NONE = "none";
    public static final String ID_VIETNAM_NON_LA = "vietnam_non_la";
    public static final String ID_TET = "tet_lunar_new_year";
    public static final String ID_MID_AUTUMN = "mid_autumn";
    public static final String ID_NEW_YEAR_FIREWORKS = "new_year_fireworks";
    public static final String ID_CHRISTMAS = "christmas";
    public static final String ID_HALLOWEEN = "halloween";
    public static final String ID_INDIA_DIWALI = "india_diwali";
    public static final String ID_ISLAMIC_QURAN = "islamic_quran";
    public static final String ID_JAPAN_SAKURA = "japan_sakura";
    public static final String ID_KOREA_AUTUMN = "korea_autumn";
    public static final String ID_EGYPT_PHARAOH = "egypt_pharaoh";
    public static final String ID_NORDIC_AURORA = "nordic_aurora";
    public static final String ID_GOTHIC_NOIR = "gothic_noir";
    public static final String ID_CYBER_VAPORWAVE = "cyber_vaporwave";
    public static final String ID_ROYAL_BAROQUE = "royal_baroque";
    public static final String ID_COTTAGE_BOTANICAL = "cottage_botanical";

    public static final AtmospherePack NONE = AtmospherePack.builder(ID_NONE)
            .keys(Keys.DesignAtmosphereOff, "", "")
            .accents(0xFF007AFF, 0xFF58A6FF, 0xFF5856D6, 0xFFA78BFA)
            .particles(ParticleShape.NONE, 0f, new int[0], new int[0])
            .artwork(AtmospherePack.EmblemHatStyle.NONE, AtmospherePack.HeaderMotif.NONE)
            .build();

    // --- Vietnam ---

    public static final AtmospherePack VIETNAM_NON_LA = AtmospherePack.builder(ID_VIETNAM_NON_LA)
            .category(AtmospherePack.Category.VIETNAM)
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
            .category(AtmospherePack.Category.VIETNAM)
            .keys(Keys.DesignPackTet, Keys.DesignPackTetDesc, Keys.DesignGreetingTet)
            .accents(0xFFD62828, 0xFFFF5C5C, 0xFF15803D, 0xFFFACC15)
            .backdropWash(0x18D62828, 0x22D62828)
            .particles(
                    ParticleShape.TET_FESTIVE,
                    0.95f,
                    new int[]{0xFFEAB308, 0xFFEC4899, 0xFF15803D, 0xFFD62828},
                    new int[]{0xFFFDE047, 0xFFF9A8D4, 0xFF22C55E, 0xFFFF6B6B})
            .artwork(AtmospherePack.EmblemHatStyle.BANH_CHUNG, AtmospherePack.HeaderMotif.TET_BANH_CHUNG_MAI)
            .season(LunarCalendar::isTetSeason)
            .build();

    public static final AtmospherePack MID_AUTUMN = AtmospherePack.builder(ID_MID_AUTUMN)
            .category(AtmospherePack.Category.VIETNAM)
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

    // --- Festivals ---

    public static final AtmospherePack NEW_YEAR_FIREWORKS = AtmospherePack.builder(ID_NEW_YEAR_FIREWORKS)
            .category(AtmospherePack.Category.FESTIVALS)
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

    public static final AtmospherePack CHRISTMAS = AtmospherePack.builder(ID_CHRISTMAS)
            .category(AtmospherePack.Category.FESTIVALS)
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

    public static final AtmospherePack HALLOWEEN = AtmospherePack.builder(ID_HALLOWEEN)
            .category(AtmospherePack.Category.FESTIVALS)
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

    public static final AtmospherePack INDIA_DIWALI = AtmospherePack.builder(ID_INDIA_DIWALI)
            .category(AtmospherePack.Category.FESTIVALS)
            .keys(Keys.DesignPackDiwali, Keys.DesignPackDiwaliDesc, Keys.DesignGreetingDiwali)
            .accents(0xFFC2410C, 0xFFFB923C, 0xFF9333EA, 0xFFFACC15)
            .backdropWash(0x18EA580C, 0x24C026D3)
            .particles(
                    ParticleShape.DIYA_FLAME,
                    0.9f,
                    new int[]{0xFFEA580C, 0xFFD97706, 0xFFDB2777, 0xFF9333EA},
                    new int[]{0xFFFDE047, 0xFFFB923C, 0xFFF472B6, 0xFFC084FC})
            .artwork(AtmospherePack.EmblemHatStyle.DIWALI_DIYA, AtmospherePack.HeaderMotif.DIWALI_DIYAS)
            .build();

    // --- World Cultures & Sacred Heritage ---

    public static final AtmospherePack ISLAMIC_QURAN = AtmospherePack.builder(ID_ISLAMIC_QURAN)
            .category(AtmospherePack.Category.CULTURE)
            .keys(Keys.DesignPackIslamicQuran, Keys.DesignPackIslamicQuranDesc, Keys.DesignGreetingIslamicQuran)
            .accents(0xFF047857, 0xFF34D399, 0xFFB45309, 0xFFFBBF24)
            .backdropWash(0x16047857, 0x22065F46)
            .particles(
                    ParticleShape.ISLAMIC_STAR,
                    0.85f,
                    new int[]{0xFF047857, 0xFFB45309, 0xFF0D9488, 0xFFD97706},
                    new int[]{0xFFFDE047, 0xFF34D399, 0xFFFBBF24, 0xFF5EEAD4})
            .artwork(AtmospherePack.EmblemHatStyle.ISLAMIC_STAR, AtmospherePack.HeaderMotif.ISLAMIC_ARABESQUE)
            .build();

    public static final AtmospherePack JAPAN_SAKURA = AtmospherePack.builder(ID_JAPAN_SAKURA)
            .category(AtmospherePack.Category.CULTURE)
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
            .category(AtmospherePack.Category.CULTURE)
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

    public static final AtmospherePack EGYPT_PHARAOH = AtmospherePack.builder(ID_EGYPT_PHARAOH)
            .category(AtmospherePack.Category.CULTURE)
            .keys(Keys.DesignPackEgyptPharaoh, Keys.DesignPackEgyptPharaohDesc, Keys.DesignGreetingEgyptPharaoh)
            .accents(0xFF1D4ED8, 0xFF60A5FA, 0xFFB45309, 0xFFFBBF24)
            .backdropWash(0x16B45309, 0x221E3A8A)
            .particles(
                    ParticleShape.SAND_SCARAB,
                    0.8f,
                    new int[]{0xFFD97706, 0xFF1D4ED8, 0xFF0284C7, 0xFFB45309},
                    new int[]{0xFFFDE047, 0xFF38BDF8, 0xFFFBBF24, 0xFF60A5FA})
            .artwork(AtmospherePack.EmblemHatStyle.EGYPT_PYRAMID, AtmospherePack.HeaderMotif.EGYPT_LOTUS_FRIEZE)
            .build();

    public static final AtmospherePack NORDIC_AURORA = AtmospherePack.builder(ID_NORDIC_AURORA)
            .category(AtmospherePack.Category.CULTURE)
            .keys(Keys.DesignPackNordicAurora, Keys.DesignPackNordicAuroraDesc, Keys.DesignGreetingNordicAurora)
            .accents(0xFF0F766E, 0xFF2DD4BF, 0xFF4F46E5, 0xFF818CF8)
            .backdropWash(0x160D9488, 0x240F766E)
            .particles(
                    ParticleShape.AURORA_MOTE,
                    0.9f,
                    new int[]{0xFF0D9488, 0xFF0284C7, 0xFF6366F1, 0xFF10B981},
                    new int[]{0xFF5EEAD4, 0xFF38BDF8, 0xFF818CF8, 0xFF6EE7B7})
            .artwork(AtmospherePack.EmblemHatStyle.AURORA_CROWN, AtmospherePack.HeaderMotif.NORDIC_AURORA)
            .build();

    // --- Fashion & Aesthetic Styles ---

    public static final AtmospherePack GOTHIC_NOIR = AtmospherePack.builder(ID_GOTHIC_NOIR)
            .category(AtmospherePack.Category.STYLE)
            .keys(Keys.DesignPackGothic, Keys.DesignPackGothicDesc, Keys.DesignGreetingGothic)
            .accents(0xFF881337, 0xFFFB7185, 0xFF475569, 0xFFCBD5E1)
            .backdropWash(0x18881337, 0x264C0519)
            .particles(
                    ParticleShape.GOTHIC_ROSE_PETAL,
                    0.85f,
                    new int[]{0xFF881337, 0xFF334155, 0xFFBE123C, 0xFF475569},
                    new int[]{0xFFE11D48, 0xFFCBD5E1, 0xFF9F1239, 0xFFFDA4AF})
            .artwork(AtmospherePack.EmblemHatStyle.GOTHIC_ROSE, AtmospherePack.HeaderMotif.GOTHIC_ARCH_ROSES)
            .build();

    public static final AtmospherePack CYBER_VAPORWAVE = AtmospherePack.builder(ID_CYBER_VAPORWAVE)
            .category(AtmospherePack.Category.STYLE)
            .keys(Keys.DesignPackVaporwave, Keys.DesignPackVaporwaveDesc, Keys.DesignGreetingVaporwave)
            .accents(0xFFC026D3, 0xFFE879F9, 0xFF0891B2, 0xFF22D3EE)
            .backdropWash(0x16C026D3, 0x22A21CAF)
            .particles(
                    ParticleShape.RETRO_DIAMOND,
                    0.9f,
                    new int[]{0xFFC026D3, 0xFF0891B2, 0xFF7C3AED, 0xFFDB2777},
                    new int[]{0xFFE879F9, 0xFF22D3EE, 0xFFA78BFA, 0xFFF472B6})
            .artwork(AtmospherePack.EmblemHatStyle.RETRO_SUN, AtmospherePack.HeaderMotif.VAPORWAVE_HORIZON)
            .build();

    public static final AtmospherePack ROYAL_BAROQUE = AtmospherePack.builder(ID_ROYAL_BAROQUE)
            .category(AtmospherePack.Category.STYLE)
            .keys(Keys.DesignPackBaroque, Keys.DesignPackBaroqueDesc, Keys.DesignGreetingBaroque)
            .accents(0xFFB45309, 0xFFFBBF24, 0xFF7F1D1D, 0xFFFDE68A)
            .backdropWash(0x16B45309, 0x2278350F)
            .particles(
                    ParticleShape.GOLD_FILIGREE,
                    0.8f,
                    new int[]{0xFFB45309, 0xFFD97706, 0xFF991B1B, 0xFFA16207},
                    new int[]{0xFFFDE68A, 0xFFFBBF24, 0xFFFEF08A, 0xFFFCA5A5})
            .artwork(AtmospherePack.EmblemHatStyle.ROYAL_CROWN, AtmospherePack.HeaderMotif.BAROQUE_FILIGREE)
            .build();

    public static final AtmospherePack COTTAGE_BOTANICAL = AtmospherePack.builder(ID_COTTAGE_BOTANICAL)
            .category(AtmospherePack.Category.STYLE)
            .keys(Keys.DesignPackBotanical, Keys.DesignPackBotanicalDesc, Keys.DesignGreetingBotanical)
            .accents(0xFF4D7C0F, 0xFFA3E635, 0xFF0F766E, 0xFFD9F99D)
            .backdropWash(0x144D7C0F, 0x1E365314)
            .particles(
                    ParticleShape.BOTANICAL_LEAF,
                    0.85f,
                    new int[]{0xFF4D7C0F, 0xFF65A30D, 0xFF0F766E, 0xFFC2410C},
                    new int[]{0xFFBEF264, 0xFF86EFAC, 0xFF99F6E4, 0xFFFED7AA})
            .artwork(AtmospherePack.EmblemHatStyle.BOTANICAL_WREATH, AtmospherePack.HeaderMotif.BOTANICAL_VINE)
            .build();

    private static final Map<String, AtmospherePack> BY_ID = new LinkedHashMap<>();
    private static final List<AtmospherePack> BUILT_IN_PACKS;
    /** Auto-seasonal priority order (shorter/more specific celebrations take precedence over overlaps like Dec 31–Jan 3 vs Christmas). */
    private static final List<AtmospherePack> SEASONAL_PRIORITY;

    static {
        AtmospherePack[] packs = new AtmospherePack[]{
                VIETNAM_NON_LA,
                TET_LUNAR_NEW_YEAR,
                MID_AUTUMN,
                NEW_YEAR_FIREWORKS,
                CHRISTMAS,
                HALLOWEEN,
                INDIA_DIWALI,
                ISLAMIC_QURAN,
                JAPAN_SAKURA,
                KOREA_AUTUMN,
                EGYPT_PHARAOH,
                NORDIC_AURORA,
                GOTHIC_NOIR,
                CYBER_VAPORWAVE,
                ROYAL_BAROQUE,
                COTTAGE_BOTANICAL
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

    /** All 16 built-in cultural, holiday, and aesthetic packs in user-facing order. */
    public static List<AtmospherePack> allBuiltIn() {
        return BUILT_IN_PACKS;
    }

    /** Packs matching the given {@link AtmospherePack.Category} (or all when {@code category == null}). */
    public static List<AtmospherePack> byCategory(AtmospherePack.Category category) {
        if (category == null) return BUILT_IN_PACKS;
        List<AtmospherePack> out = new ArrayList<>();
        for (AtmospherePack p : BUILT_IN_PACKS) {
            if (p.category == category) out.add(p);
        }
        return out;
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
