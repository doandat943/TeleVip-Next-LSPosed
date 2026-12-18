package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.FieldSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.features.IMeAdsResolver;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import static com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.boolStrings;
import static com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.objStrings;
import static com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.voidStrings;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class IMeAdsResolverTest {

    @Test
    public void iMeAdsResolverHandlesPlayAndWebShiftsAndRejectsR8MergedFakes() throws Exception {
        assertIMeFixture(false);
        assertIMeFixture(true);
    }

    @Test
    public void iMeAdsResolverSkipsNonIMeClientsWithZeroMisses() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        fix.addClass("Lorg/telegram/messenger/UserConfig;", "Ljava/lang/Object;", 0x0001);
        DexScanner scanner = fix.buildAndOpen();

        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        IMeAdsResolver.resolveIMeAds(ctx, scanner);

        assertTrue(ctx.classMap.isEmpty());
        assertTrue(ctx.methodMap.isEmpty());
        assertTrue(ctx.fieldMap.isEmpty());
        assertTrue(ctx.missedSymbols.isEmpty());
    }

    private static void assertIMeFixture(boolean webShift) throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String launchAct = "Lorg/telegram/ui/LaunchActivity;";
        String msgObj = "Lorg/telegram/messenger/MessageObject;";
        String frameLayout = "Landroid/widget/FrameLayout;";
        String adPlacement = "Lcom/iMe/storage/domain/model/advertisement/i;";
        String adsConfig = "Lcom/iMe/manager/ads/config/b;";
        String adsManager = "Lcom/iMe/manager/ads/u;";
        String adsLoader = webShift ? "Lcom/iMe/manager/ads/loader/k;" : "Lcom/iMe/manager/ads/loader/j;";
        String appOpen = webShift ? "Lcom/iMe/manager/ads/appopen/g;" : "Lcom/iMe/manager/ads/appopen/f;";
        String videoOverlay = "Lcom/iMe/manager/ads/videooverlay/g;";
        String adProfile = "Lcom/iMe/manager/ads/profile/m;";
        String miniBanner = "Lcom/iMe/manager/ads/helper/banner/i;";
        String bannerType = "Lcom/iMe/model/dialogs/e;";
        String bannerModel = "Lcom/iMe/model/dialogs/k;";
        String bannerView = "Lcom/iMe/ui/dialogs/banner/c;";
        String integrator = "Lcom/iMe/fork/integrator/DialogsActivityIntegrator;";
        String forkPref = "Lcom/iMe/storage/data/locale/prefs/impl/i;";
        String forkHelper = webShift ? "Lcom/iMe/utils/helper/n1;" : "Lcom/iMe/utils/helper/o1;";

        fix.addClass("Lcom/iMe/manager/ads/AdsRenderer;", "Ljava/lang/Object;", 0x0011);
        fix.addClass(launchAct, "Ljava/lang/Object;", 0x0001);
        fix.addClass(msgObj, "Ljava/lang/Object;", 0x0001);
        fix.addClass(frameLayout, "Landroid/view/ViewGroup;", 0x0001);
        fix.addClass("Lcom/iMe/storage/data/locale/prefs/impl/g;", "Ljava/lang/Object;", 0x0401);

        ClassSpec fakeLoaderWrap = fix.addClass("Lcom/iMe/manager/ads/loader/a;", "Ljava/lang/Object;", 0x0011);
        MethodSpec flwInit = new MethodSpec("Lcom/iMe/manager/ads/loader/a;", "<init>", new ProtoSpec("V"), 0x10001, null, 1, 1);
        fakeLoaderWrap.methods.add(flwInit);

        ClassSpec fakeProfile = fix.addClass("Lcom/iMe/manager/ads/profile/h;", "Ljava/lang/Object;", 0x0011);
        MethodSpec fpClinit = new MethodSpec("Lcom/iMe/manager/ads/profile/h;", "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        fakeProfile.methods.add(fpClinit);

        ClassSpec fakeVoUi = fix.addClass("Lcom/iMe/ui/ads/j0;", "Ljava/lang/Object;", 0x0011);
        MethodSpec fvoInit = new MethodSpec("Lcom/iMe/ui/ads/j0;", "<init>", new ProtoSpec("V"), 0x10001, null, 1, 1);
        fakeVoUi.methods.add(fvoInit);

        ClassSpec fakeUiMerged = fix.addClass("Lorg/telegram/ui/dj1;", "Ljava/lang/Object;", 0x0011);
        MethodSpec fuRun = new MethodSpec("Lorg/telegram/ui/dj1;", "run", new ProtoSpec("V"), 0x0011, null, 1, 1);
        fakeUiMerged.methods.add(fuRun);

        ClassSpec fakeLambdaPref = fix.addClass("Lcom/iMe/domain/styled_profiles/g;", "Ljava/lang/Object;", 0x1011);
        MethodSpec flInvoke = new MethodSpec("Lcom/iMe/domain/styled_profiles/g;", "invoke",
                new ProtoSpec("Ljava/lang/Object;", "Ljava/lang/Object;"), 0x0011, null, 2, 2);
        fakeLambdaPref.methods.add(flInvoke);

        ClassSpec apCls = fix.addClass(adPlacement, "Ljava/lang/Enum;", 0x4011);
        MethodSpec apClinit = new MethodSpec(adPlacement, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        apCls.methods.add(apClinit);

        ClassSpec cfgCls = fix.addClass(adsConfig, "Ljava/lang/Object;", 0x0011);
        MethodSpec cfgToStr = new MethodSpec(adsConfig, "toString", new ProtoSpec("Ljava/lang/String;"), 0x0011, null, 1, 1);
        MethodSpec cfgEnabled = new MethodSpec(adsConfig, "c", new ProtoSpec("Z", adPlacement), 0x0011, null, 2, 2);
        cfgCls.methods.addAll(Arrays.asList(cfgToStr, cfgEnabled));

        ClassSpec mgrCls = fix.addClass(adsManager, "Ljava/lang/Object;", 0x0011);
        MethodSpec mgrClinit = new MethodSpec(adsManager, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        MethodSpec mgrCan = new MethodSpec(adsManager, "a", new ProtoSpec("Z", adPlacement, "J"), 0x0019, null, 4, 3);
        MethodSpec mgrLoad = new MethodSpec(adsManager, webShift ? "M" : "J", new ProtoSpec("V", adPlacement, "J"), 0x0019, null, 4, 3);
        MethodSpec mgrConsent = new MethodSpec(adsManager, webShift ? "A" : "z", new ProtoSpec("Z"), 0x0019, null, 1, 0);
        mgrCls.methods.addAll(Arrays.asList(mgrClinit, mgrCan, mgrLoad, mgrConsent));

        ClassSpec ldrCls = fix.addClass(adsLoader, "Ljava/lang/Object;", 0x0011);
        MethodSpec ldrInit = new MethodSpec(adsLoader, "<init>", new ProtoSpec("V"), 0x10001, null, 1, 1);
        MethodSpec ldrLoad = new MethodSpec(adsLoader, "z", new ProtoSpec("V", adPlacement, "J"), 0x0011, null, 4, 4);
        MethodSpec ldrRefill = new MethodSpec(adsLoader, "L", new ProtoSpec("V", adPlacement), 0x0011, null, 2, 2);
        ldrCls.methods.addAll(Arrays.asList(ldrInit, ldrLoad, ldrRefill));

        ClassSpec aoCls = fix.addClass(appOpen, "Ljava/lang/Object;", 0x0011);
        MethodSpec aoClinit = new MethodSpec(appOpen, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        MethodSpec aoGates = new MethodSpec(appOpen, "a", new ProtoSpec("Z"), 0x0009, null, 1, 0);
        MethodSpec aoLoad = new MethodSpec(appOpen, "d", new ProtoSpec("V", "Ljava/lang/String;"), 0x0009, null, 2, 1);
        MethodSpec aoConsume = new MethodSpec(appOpen, "o", new ProtoSpec("V", launchAct), 0x0009, null, 2, 1);
        aoCls.methods.addAll(Arrays.asList(aoClinit, aoGates, aoLoad, aoConsume));

        ClassSpec voCls = fix.addClass(videoOverlay, "Ljava/lang/Object;", 0x0011);
        MethodSpec voInit = new MethodSpec(videoOverlay, "<init>", new ProtoSpec("V", launchAct), 0x10001, null, 2, 2);
        MethodSpec voMedia = new MethodSpec(videoOverlay, "e", new ProtoSpec("V", msgObj), 0x0011, null, 2, 2);
        MethodSpec voSlot = new MethodSpec(videoOverlay, "f", new ProtoSpec("V"), 0x0011, null, 1, 1);
        voCls.methods.addAll(Arrays.asList(voInit, voMedia, voSlot));

        ClassSpec profCls = fix.addClass(adProfile, "Ljava/lang/Object;", 0x0011);
        MethodSpec profClinit = new MethodSpec(adProfile, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        MethodSpec profReason = new MethodSpec(adProfile, "b", new ProtoSpec("Ljava/lang/String;"), 0x0009, null, 1, 0);
        profCls.methods.addAll(Arrays.asList(profClinit, profReason));

        ClassSpec mbCls = fix.addClass(miniBanner, "Ljava/lang/Object;", 0x0011);
        MethodSpec mbInit = new MethodSpec(miniBanner, "<init>", new ProtoSpec("V"), 0x10001, null, 1, 1);
        MethodSpec mbLoad = new MethodSpec(miniBanner, "e", new ProtoSpec("V"), 0x0011, null, 1, 1);
        mbCls.methods.addAll(Arrays.asList(mbInit, mbLoad));

        ClassSpec btCls = fix.addClass(bannerType, "Ljava/lang/Enum;", 0x4011);
        btCls.fields.add(new FieldSpec(bannerType, "c", bannerType, 0x4019));
        btCls.fields.add(new FieldSpec(bannerType, "e", bannerType, 0x4019));
        btCls.fields.add(new FieldSpec(bannerType, "i", bannerType, 0x4019));
        MethodSpec btClinit = new MethodSpec(bannerType, "<clinit>", new ProtoSpec("V"), 0x10008, null, 2, 0);
        btCls.methods.add(btClinit);

        ClassSpec bmCls = fix.addClass(bannerModel, "Ljava/lang/Object;", 0x0401);
        bmCls.fields.add(new FieldSpec(bannerModel, "a", "Z", 0x0011));
        bmCls.fields.add(new FieldSpec(bannerModel, "b", "I", 0x0011));
        MethodSpec bmInit = new MethodSpec(bannerModel, "<init>", new ProtoSpec("V", bannerType, "Z"), 0x10001, null, 3, 3);
        bmCls.methods.add(bmInit);

        ClassSpec bvCls = fix.addClass(bannerView, frameLayout, 0x0011);
        bvCls.fields.add(new FieldSpec(bannerView, "k", bannerModel, 0x0001));
        MethodSpec bvBind = new MethodSpec(bannerView, "a", new ProtoSpec("V", bannerModel, "Z", "Ljava/lang/Object;"), 0x0011, null, 4, 4);
        bvCls.methods.add(bvBind);

        ClassSpec intCls = fix.addClass(integrator, "Ljava/lang/Object;", 0x0401);
        MethodSpec intShow = new MethodSpec(integrator, "Z3", new ProtoSpec("V", bannerModel), 0x0011, null, 2, 2);
        intCls.methods.add(intShow);

        ClassSpec prefCls = fix.addClass(forkPref, "Lcom/iMe/storage/data/locale/prefs/impl/g;", 0x0011);
        MethodSpec prefTier = new MethodSpec(forkPref, webShift ? "h" : "g", new ProtoSpec("Ljava/lang/String;"), 0x0011, null, 1, 1);
        MethodSpec prefIsPrem = new MethodSpec(forkPref, webShift ? "i" : "h", new ProtoSpec("Z"), 0x0011, null, 1, 1);
        MethodSpec prefLite = new MethodSpec(forkPref, webShift ? "j" : "i", new ProtoSpec("V", "Z"), 0x0011, null, 2, 2);
        prefCls.methods.addAll(Arrays.asList(prefTier, prefIsPrem, prefLite));

        ClassSpec helperCls = fix.addClass(forkHelper, "Ljava/lang/Object;", 0x0011);
        MethodSpec helperClinit = new MethodSpec(forkHelper, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        MethodSpec helperAny = new MethodSpec(forkHelper, "j", new ProtoSpec("Z"), 0x0019, null, 1, 0);
        helperCls.methods.addAll(Arrays.asList(helperClinit, helperAny));

        String sStories = fix.addString("STORIES");
        String sInteprost = fix.addString("INTEPROST");
        String sVidOverlay = fix.addString("VIDEO_OVERLAY");
        String sAdsCfg = fix.addString("AdsConfig(adValidationLimit=1)");
        String sNoLim = fix.addString("is_no_limits");
        String sCasBlk = fix.addString("is_cas_blocked");
        String sOwnBlk = fix.addString("is_own_ad_blocked");
        String sTimeout = fix.addString("thirds_part_ads_timeout_limit_reached");
        String sRewarded = fix.addString("loadAd() | skipped, rewarded ad on screen | placement: ");
        String sConsent = fix.addString("force_show_consent_enabled");
        String sLdrWrap = fix.addString("Ads LOADER Wrapper");
        String sAdsLoader = fix.addString("Ads LOADER");
        String sLdrStart = fix.addString("loadAd() | start | placement: ");
        String sRefill = fix.addString("refillOwnPool() | start | placement: ");
        String sAppOpen = fix.addString("Ads APP_OPEN");
        String sGates = fix.addString(" canShowByGates() | blocked: placement disabled");
        String sLoadElig = fix.addString("loadIfEligible(cold)");
        String sConsume = fix.addString("tryConsumePendingShow() | state: READY");
        String sVoTag = fix.addString("Ads VIDEO_OVERLAY");
        String sVoMedia = fix.addString("onMediaChanged() | not eligible: ");
        String sVoSlot = fix.addString("runSlot() | dialogId: ");
        String sProfTag = fix.addString("Ads PROFILE");
        String sProfSub = fix.addString("fork subscriber sees no ads");
        String sMiniTag = fix.addString("MiniAppBannerController");
        String sMiniLoad = fix.addString("load() | casInitialized=");
        String sConnHint = fix.addString("CONNECTION_HINT");
        String sAds = fix.addString("ADS");
        String sPremGift = fix.addString("PREMIUM_GIFT");
        String sShowBanner = fix.addString("showBanner currentBanner:");
        String sTier = fix.addString("tier");
        String sLite = fix.addString("ime_lite_enabled");
        String sPremHelper = fix.addString("Premium Helper");
        String sAnyPrem = fix.addString("any account premium check | isPremium = ");

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(flwInit); cList.add(voidStrings(fix.strIdx.get(sLdrWrap)));
            mList.add(fpClinit); cList.add(voidStrings(fix.strIdx.get(sProfTag)));
            mList.add(fvoInit); cList.add(voidStrings(fix.strIdx.get(sVoTag)));
            mList.add(fuRun); cList.add(voidStrings(fix.strIdx.get(sNoLim)));
            mList.add(flInvoke); cList.add(objStrings(fix.strIdx.get(sLite)));

            mList.add(apClinit); cList.add(voidStrings(fix.strIdx.get(sStories), fix.strIdx.get(sInteprost), fix.strIdx.get(sVidOverlay)));
            mList.add(cfgToStr); cList.add(objStrings(fix.strIdx.get(sAdsCfg)));
            mList.add(cfgEnabled); cList.add(boolStrings());
            mList.add(mgrClinit); cList.add(voidStrings(fix.strIdx.get(sNoLim), fix.strIdx.get(sCasBlk), fix.strIdx.get(sOwnBlk)));
            mList.add(mgrCan); cList.add(boolStrings(fix.strIdx.get(sTimeout)));
            mList.add(mgrLoad); cList.add(voidStrings(fix.strIdx.get(sRewarded)));
            mList.add(mgrConsent); cList.add(boolStrings(fix.strIdx.get(sConsent)));
            mList.add(ldrInit); cList.add(voidStrings(fix.strIdx.get(sAdsLoader)));
            mList.add(ldrLoad); cList.add(voidStrings(fix.strIdx.get(sLdrStart)));
            mList.add(ldrRefill); cList.add(voidStrings(fix.strIdx.get(sRefill)));
            mList.add(aoClinit); cList.add(voidStrings(fix.strIdx.get(sAppOpen)));
            mList.add(aoGates); cList.add(boolStrings(fix.strIdx.get(sGates)));
            mList.add(aoLoad); cList.add(voidStrings(fix.strIdx.get(sLoadElig)));
            mList.add(aoConsume); cList.add(voidStrings(fix.strIdx.get(sConsume)));
            mList.add(voInit); cList.add(voidStrings(fix.strIdx.get(sVoTag)));
            mList.add(voMedia); cList.add(voidStrings(fix.strIdx.get(sVoMedia)));
            mList.add(voSlot); cList.add(voidStrings(fix.strIdx.get(sVoSlot)));
            mList.add(profClinit); cList.add(voidStrings(fix.strIdx.get(sProfTag)));
            mList.add(profReason); cList.add(objStrings(fix.strIdx.get(sProfSub)));
            mList.add(mbInit); cList.add(voidStrings(fix.strIdx.get(sMiniTag)));
            mList.add(mbLoad); cList.add(voidStrings(fix.strIdx.get(sMiniLoad)));

            int fConn = fix.fieldIdx.get(bannerType + "#c:" + bannerType);
            int fAds = fix.fieldIdx.get(bannerType + "#e:" + bannerType);
            int fGift = fix.fieldIdx.get(bannerType + "#i:" + bannerType);
            mList.add(btClinit);
            cList.add(new short[]{
                    0x001a, fix.strIdx.get(sConnHint).shortValue(),
                    0x0069, (short) fConn,
                    0x001a, fix.strIdx.get(sAds).shortValue(),
                    0x0069, (short) fAds,
                    0x001a, fix.strIdx.get(sPremGift).shortValue(),
                    0x0069, (short) fGift,
                    0x000e
            });
            mList.add(bmInit); cList.add(new short[]{0x000e});
            mList.add(bvBind); cList.add(new short[]{0x000e});
            mList.add(intShow); cList.add(voidStrings(fix.strIdx.get(sShowBanner)));
            mList.add(prefTier); cList.add(objStrings(fix.strIdx.get(sTier)));
            mList.add(prefIsPrem); cList.add(new short[]{0x0012, 0x000f});
            mList.add(prefLite); cList.add(voidStrings(fix.strIdx.get(sLite)));
            mList.add(helperClinit); cList.add(voidStrings(fix.strIdx.get(sPremHelper)));
            mList.add(helperAny); cList.add(boolStrings(fix.strIdx.get(sAnyPrem)));
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        IMeAdsResolver.resolveIMeAds(ctx, scanner);

        assertTrue("Expected zero missed symbols: " + ctx.missedSymbols, ctx.missedSymbols.isEmpty());

        String json = AutoMappingResolver.serializeMapsToJson(
                ctx.classMap, ctx.fieldMap, ctx.methodMap, ctx.tlDiscriminatorMap, ctx.missedSymbols);
        ClientObfuscationData parsed = ClientObfuscationData.parse(json);
        assertNotNull(parsed);

        assertEquals(DexScanner.descToJava(adPlacement), parsed.resolveClass(MappingKeys.OWNER_IME_AD_PLACEMENT));
        assertEquals("c", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_CONFIG, MappingKeys.METHOD_IME_IS_PLACEMENT_ENABLED));
        assertEquals("a", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_MANAGER, MappingKeys.METHOD_IME_CAN_REQUEST_OR_SHOW_AD));
        assertEquals(webShift ? "M" : "J", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_MANAGER, MappingKeys.METHOD_IME_LOAD_AD));
        assertEquals(webShift ? "A" : "z", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_MANAGER, MappingKeys.METHOD_IME_SHOULD_SHOW_CONSENT_DIALOG));
        assertEquals(DexScanner.descToJava(adsLoader), parsed.resolveClass(MappingKeys.OWNER_IME_ADS_LOADER));
        assertEquals("z", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_LOADER, MappingKeys.METHOD_IME_LOAD_AD));
        assertEquals("L", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_LOADER, MappingKeys.METHOD_IME_REFILL_OWN_POOL));
        assertEquals(DexScanner.descToJava(appOpen), parsed.resolveClass(MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER));
        assertEquals("a", parsed.resolveMethod(MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER, MappingKeys.METHOD_IME_CAN_SHOW_BY_GATES));
        assertEquals("d", parsed.resolveMethod(MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER, MappingKeys.METHOD_IME_LOAD_IF_ELIGIBLE));
        assertEquals("o", parsed.resolveMethod(MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER, MappingKeys.METHOD_IME_TRY_CONSUME_PENDING_SHOW));
        assertEquals("e", parsed.resolveMethod(MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER, MappingKeys.METHOD_IME_ON_MEDIA_CHANGED));
        assertEquals("f", parsed.resolveMethod(MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER, MappingKeys.METHOD_IME_RUN_SLOT));
        assertEquals(DexScanner.descToJava(adProfile), parsed.resolveClass(MappingKeys.OWNER_IME_AD_PROFILE_MANAGER));
        assertEquals("b", parsed.resolveMethod(MappingKeys.OWNER_IME_AD_PROFILE_MANAGER, MappingKeys.METHOD_IME_GET_BLOCKING_REASON));
        assertEquals("e", parsed.resolveMethod(MappingKeys.OWNER_IME_MINI_APP_BANNER_CONTROLLER, MappingKeys.METHOD_IME_LOAD));
        assertEquals("e", parsed.resolveField(MappingKeys.OWNER_IME_DIALOGS_BANNER_TYPE, MappingKeys.FIELD_IME_ADS));
        assertEquals("b", parsed.resolveField(MappingKeys.OWNER_IME_DIALOGS_BANNER_MODEL, MappingKeys.FIELD_IME_TYPE_ORDINAL));
        assertEquals("k", parsed.resolveField(MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW, MappingKeys.FIELD_IME_CURRENT_BANNER));
        assertEquals("a", parsed.resolveMethod(MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW, MappingKeys.METHOD_IME_BIND));
        assertEquals("Z3", parsed.resolveMethod(MappingKeys.OWNER_IME_DIALOGS_ACTIVITY_INTEGRATOR, MappingKeys.METHOD_IME_SHOW_BANNER));
        assertEquals(webShift ? "i" : "h", parsed.resolveMethod(MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE, MappingKeys.METHOD_IS_PREMIUM));
        assertEquals(DexScanner.descToJava(forkHelper), parsed.resolveClass(MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER));
        assertEquals("j", parsed.resolveMethod(MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER, MappingKeys.METHOD_IME_ANY_ACCOUNT_HAS_PREMIUM));
    }
}
