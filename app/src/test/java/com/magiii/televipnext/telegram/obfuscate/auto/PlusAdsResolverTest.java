package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.features.PlusAdsResolver;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import static com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.voidStrings;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PlusAdsResolverTest {

    @Test
    public void plusAdsResolverResolvesManagerAndLoaderAcrossObfuscatedNames() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String sysDesc = "Ljava/lang/System;";
        String ucDesc = "Lvee;";
        String mcDesc = "Lvl8;";
        String mgrDesc = "Lwd;";
        String ldrDesc = "Lce;";
        String cbDesc = "Lzd;";

        ClassSpec sysCls = fix.addClass(sysDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec nowM = new MethodSpec(sysDesc, "currentTimeMillis", new ProtoSpec("J"), 0x0009, null, 0, 0);
        sysCls.methods.add(nowM);

        ClassSpec ucCls = fix.addClass(ucDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec ucInst = new MethodSpec(ucDesc, "g", new ProtoSpec("Z"), 0x0009, null, 0, 0);
        ucCls.methods.add(ucInst);
        fix.addClass(mcDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(cbDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec mgrCls = fix.addClass(mgrDesc, "Ljava/lang/Object;", 0x0011);
        MethodSpec mgrClinit = new MethodSpec(mgrDesc, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        MethodSpec mgrInitPrefs = new MethodSpec(mgrDesc, "l", new ProtoSpec("V"), 0x0001, null, 2, 1);
        MethodSpec mgrAdsDisabled = new MethodSpec(mgrDesc, "a", new ProtoSpec("Z"), 0x0019, null, 2, 0);
        MethodSpec mgrFeedDisabled = new MethodSpec(mgrDesc, "n", new ProtoSpec("Z"), 0x0019, null, 2, 0);
        MethodSpec mgrReplace = new MethodSpec(mgrDesc, "q", new ProtoSpec("Z"), 0x0019, null, 1, 0);
        MethodSpec mgrPreload = new MethodSpec(mgrDesc, "o", new ProtoSpec("V", "Landroid/content/Context;"), 0x0001, null, 2, 2);
        mgrCls.methods.addAll(Arrays.asList(
                mgrClinit, mgrInitPrefs, mgrAdsDisabled, mgrFeedDisabled, mgrReplace, mgrPreload));

        ClassSpec ldrCls = fix.addClass(ldrDesc, "Ljava/lang/Object;", 0x0011);
        MethodSpec ldrClinit = new MethodSpec(ldrDesc, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        MethodSpec ldrNative = new MethodSpec(
                ldrDesc, "d", new ProtoSpec("Z", "Landroid/content/Context;", "Z", cbDesc), 0x0011, null, 4, 4);
        MethodSpec ldrBanner = new MethodSpec(
                ldrDesc, "b", new ProtoSpec("V", "Landroid/app/Activity;", "Landroid/widget/FrameLayout;", "Ljava/lang/String;", "Z", cbDesc), 0x0011, null, 6, 6);
        ldrCls.methods.addAll(Arrays.asList(ldrClinit, ldrNative, ldrBanner));

        String sAdsConfig = fix.addString("adsconfig");
        String sShowChat = fix.addString("showChatNativeAdVisibility");
        String sRemoved = fix.addString("userRemovedAds");
        String sFail = fix.addString("onChatNativeAdFailedToLoad");
        String sHouse = fix.addString("onChatNativeAdLoadHouseAd");

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            int nowIdx = fix.methIdx.get(sysDesc + "#currentTimeMillis[]->J");
            int ucIdx = fix.methIdx.get(ucDesc + "#g[]->Z");
            int aIdx = fix.methIdx.get(mgrDesc + "#a[]->Z");

            mList.add(nowM); cList.add(new short[]{0x0016, 0x0000, 0x0010});
            mList.add(ucInst); cList.add(new short[]{0x0012, 0x000f});

            mList.add(mgrClinit); cList.add(voidStrings(fix.strIdx.get(sAdsConfig)));
            mList.add(mgrInitPrefs); cList.add(voidStrings(fix.strIdx.get(sShowChat), fix.strIdx.get(sRemoved)));
            mList.add(mgrAdsDisabled); cList.add(new short[]{
                    0x0071, (short) nowIdx, 0x0000,
                    0x0071, (short) ucIdx, 0x0000,
                    0x000a,
                    0x000f
            });
            mList.add(mgrFeedDisabled); cList.add(new short[]{
                    0x0071, (short) nowIdx, 0x0000,
                    0x0012,
                    0x000f
            });
            mList.add(mgrReplace); cList.add(new short[]{
                    0x0071, (short) aIdx, 0x0000,
                    0x000a,
                    0x000f
            });
            mList.add(mgrPreload); cList.add(new short[]{0x000e});

            mList.add(ldrClinit); cList.add(voidStrings(fix.strIdx.get(sFail), fix.strIdx.get(sHouse)));
            mList.add(ldrNative); cList.add(new short[]{0x0012, 0x000f});
            mList.add(ldrBanner); cList.add(new short[]{0x000e});
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        PlusAdsResolver.resolvePlusAds(ctx, scanner, ucDesc, mcDesc);

        assertEquals("wd", ctx.classMap.get(MappingKeys.OWNER_PLUS_ADS_MANAGER));
        assertEquals("a", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_PLUS_ADS_MANAGER, MappingKeys.METHOD_PLUS_IS_ADS_DISABLED)));
        assertEquals("n", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_PLUS_ADS_MANAGER, MappingKeys.METHOD_PLUS_IS_NEWS_FEED_ADS_DISABLED)));
        assertEquals("q", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_PLUS_ADS_MANAGER, MappingKeys.METHOD_PLUS_SHOULD_REPLACE_SPONSORED)));
        assertEquals("o", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_PLUS_ADS_MANAGER, MappingKeys.METHOD_PLUS_PRELOAD_NATIVE_AD)));

        assertEquals("ce", ctx.classMap.get(MappingKeys.OWNER_PLUS_AD_LOADER));
        assertEquals("d", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_PLUS_AD_LOADER, MappingKeys.METHOD_PLUS_LOAD_NATIVE_AD)));
        assertEquals("b", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_PLUS_AD_LOADER, MappingKeys.METHOD_PLUS_LOAD_BANNER_AD)));
        assertTrue(ctx.missedSymbols.isEmpty());
    }

    @Test
    public void plusAdsResolverSkipsNonPlusClientsWithZeroMisses() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        fix.addClass("Lorg/telegram/messenger/UserConfig;", "Ljava/lang/Object;", 0x0001);
        DexScanner scanner = fix.buildAndOpen();

        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        PlusAdsResolver.resolvePlusAds(ctx, scanner, "Lorg/telegram/messenger/UserConfig;", null);

        assertTrue(ctx.classMap.isEmpty());
        assertTrue(ctx.methodMap.isEmpty());
        assertTrue(ctx.missedSymbols.isEmpty());
    }
}
