package com.magiii.televipnext.design.atmosphere;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.atmosphere.packs.culture.EgyptPharaohPack;
import com.magiii.televipnext.design.atmosphere.packs.culture.IslamicQuranPack;
import com.magiii.televipnext.design.atmosphere.packs.culture.JapanSakuraPack;
import com.magiii.televipnext.design.atmosphere.packs.culture.KoreaAutumnPack;
import com.magiii.televipnext.design.atmosphere.packs.culture.NordicAuroraPack;
import com.magiii.televipnext.design.atmosphere.packs.festivals.ChristmasPack;
import com.magiii.televipnext.design.atmosphere.packs.festivals.DiwaliPack;
import com.magiii.televipnext.design.atmosphere.packs.festivals.HalloweenPack;
import com.magiii.televipnext.design.atmosphere.packs.festivals.NewYearFireworksPack;
import com.magiii.televipnext.design.atmosphere.packs.style.BotanicalCottagePack;
import com.magiii.televipnext.design.atmosphere.packs.style.GothicNoirPack;
import com.magiii.televipnext.design.atmosphere.packs.style.RoyalBaroquePack;
import com.magiii.televipnext.design.atmosphere.packs.style.VaporwavePack;
import com.magiii.televipnext.design.atmosphere.packs.vietnam.MidAutumnPack;
import com.magiii.televipnext.design.atmosphere.packs.vietnam.TetVietNamPack;
import com.magiii.televipnext.design.atmosphere.packs.vietnam.VietnamNonLaPack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry of all 16 modular cultural, holiday, and aesthetic Atmosphere Packs (plus {@link #NONE}).
 * Each pack owns its own icon, title accessory, header decor, live ambient scene, and wallpaper motif.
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
            .motion(AtmospherePack.MotionKind.NONE, 0f, new int[0], new int[0])
            .build();

    public static final AtmospherePack VIETNAM_NON_LA = VietnamNonLaPack.PACK;
    public static final AtmospherePack TET_LUNAR_NEW_YEAR = TetVietNamPack.PACK;
    public static final AtmospherePack MID_AUTUMN = MidAutumnPack.PACK;
    public static final AtmospherePack NEW_YEAR_FIREWORKS = NewYearFireworksPack.PACK;
    public static final AtmospherePack CHRISTMAS = ChristmasPack.PACK;
    public static final AtmospherePack HALLOWEEN = HalloweenPack.PACK;
    public static final AtmospherePack INDIA_DIWALI = DiwaliPack.PACK;
    public static final AtmospherePack ISLAMIC_QURAN = IslamicQuranPack.PACK;
    public static final AtmospherePack JAPAN_SAKURA = JapanSakuraPack.PACK;
    public static final AtmospherePack KOREA_AUTUMN = KoreaAutumnPack.PACK;
    public static final AtmospherePack EGYPT_PHARAOH = EgyptPharaohPack.PACK;
    public static final AtmospherePack NORDIC_AURORA = NordicAuroraPack.PACK;
    public static final AtmospherePack GOTHIC_NOIR = GothicNoirPack.PACK;
    public static final AtmospherePack CYBER_VAPORWAVE = VaporwavePack.PACK;
    public static final AtmospherePack ROYAL_BAROQUE = RoyalBaroquePack.PACK;
    public static final AtmospherePack COTTAGE_BOTANICAL = BotanicalCottagePack.PACK;

    private static final Map<String, AtmospherePack> BY_ID = new LinkedHashMap<>();
    private static final List<AtmospherePack> BUILT_IN_PACKS;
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
        priority.add(NEW_YEAR_FIREWORKS); // Dec 31 - Jan 3 overrides Christmas
        priority.add(TET_LUNAR_NEW_YEAR);
        priority.add(MID_AUTUMN);
        priority.add(HALLOWEEN);          // Oct 24 - Nov 2 overrides Korea Autumn
        priority.add(CHRISTMAS);
        priority.add(JAPAN_SAKURA);
        priority.add(KOREA_AUTUMN);
        SEASONAL_PRIORITY = Collections.unmodifiableList(priority);
    }

    private AtmospherePacks() {}

    public static List<AtmospherePack> allBuiltIn() {
        return BUILT_IN_PACKS;
    }

    public static List<AtmospherePack> byCategory(AtmospherePack.Category category) {
        if (category == null) return BUILT_IN_PACKS;
        List<AtmospherePack> out = new ArrayList<>();
        for (AtmospherePack p : BUILT_IN_PACKS) {
            if (p.category == category) out.add(p);
        }
        return out;
    }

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
