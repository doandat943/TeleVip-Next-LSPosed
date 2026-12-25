package com.magiii.televipnext.telegram.obfuscate.auto.features;

import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolves Plus Messenger's custom Google AdMob manager and loader classes using distinctive
 * SharedPreferences and log-tag strings so resolution remains resilient to R8 renaming.
 */
public final class PlusAdsResolver {

    private static final String DESC_CONTEXT = "Landroid/content/Context;";
    private static final String DESC_ACTIVITY = "Landroid/app/Activity;";
    private static final String DESC_FRAME_LAYOUT = "Landroid/widget/FrameLayout;";
    private static final String DESC_STRING = "Ljava/lang/String;";
    private static final String DESC_SYSTEM = "Ljava/lang/System;";

    private PlusAdsResolver() {}

    public static void resolvePlusAds(
            MappingContext ctx, DexScanner scanner, String userConfigDesc, String msgCtrlDesc) {
        if (ctx == null || scanner == null) return;

        String managerDesc = resolveAdsManager(ctx, scanner, userConfigDesc, msgCtrlDesc);
        String loaderDesc = resolveAdLoader(ctx, scanner);
        if (managerDesc == null && loaderDesc == null) {
            return;
        }
    }

    private static String resolveAdsManager(
            MappingContext ctx, DexScanner scanner, String userConfigDesc, String msgCtrlDesc) {
        String managerDesc = scanner.findClassByPredicate(null, (d, fs, ms) ->
                hasMethodMatchingStrings(ms, "<clinit>", "adsconfig")
                        && hasZeroArgVoidMethodMatchingStrings(ms, "showChatNativeAdVisibility", "userRemovedAds"));
        if (managerDesc == null) return null;

        ctx.addClass(MappingKeys.OWNER_PLUS_ADS_MANAGER, managerDesc);
        List<DexScanner.MethodInfo> methods = scanner.getMethods(managerDesc);

        List<DexScanner.MethodInfo> timeGatedStaticBool = new ArrayList<>();
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) {
                continue;
            }
            if (callsSystemCurrentTimeMillis(scanner, managerDesc, m)) {
                timeGatedStaticBool.add(m);
            }
        }

        DexScanner.MethodInfo adsDisabledM = null;
        for (DexScanner.MethodInfo m : timeGatedStaticBool) {
            if (callsOwner(scanner, managerDesc, m, userConfigDesc)
                    || callsOwner(scanner, managerDesc, m, msgCtrlDesc)) {
                if (adsDisabledM == null || m.getInsnsSize() > adsDisabledM.getInsnsSize()) {
                    adsDisabledM = m;
                }
            }
        }
        if (adsDisabledM == null && !timeGatedStaticBool.isEmpty()) {
            for (DexScanner.MethodInfo m : timeGatedStaticBool) {
                if (adsDisabledM == null || m.getInsnsSize() > adsDisabledM.getInsnsSize()) {
                    adsDisabledM = m;
                }
            }
        }

        DexScanner.MethodInfo newsFeedDisabledM = null;
        for (DexScanner.MethodInfo m : timeGatedStaticBool) {
            if (adsDisabledM != null && m.name.equals(adsDisabledM.name)) continue;
            if (callsOwner(scanner, managerDesc, m, userConfigDesc)
                    || callsOwner(scanner, managerDesc, m, msgCtrlDesc)) {
                continue;
            }
            if (newsFeedDisabledM == null || m.getInsnsSize() > newsFeedDisabledM.getInsnsSize()) {
                newsFeedDisabledM = m;
            }
        }

        if (adsDisabledM != null) {
            ctx.addMethod(MappingKeys.OWNER_PLUS_ADS_MANAGER, MappingKeys.METHOD_PLUS_IS_ADS_DISABLED, adsDisabledM.name);
        }
        if (newsFeedDisabledM != null) {
            ctx.addMethod(
                    MappingKeys.OWNER_PLUS_ADS_MANAGER,
                    MappingKeys.METHOD_PLUS_IS_NEWS_FEED_ADS_DISABLED,
                    newsFeedDisabledM.name);
        }

        if (adsDisabledM != null) {
            String replaceSponsored = null;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) {
                    continue;
                }
                if (m.name.equals(adsDisabledM.name)
                        || (newsFeedDisabledM != null && m.name.equals(newsFeedDisabledM.name))) {
                    continue;
                }
                if (callsSystemCurrentTimeMillis(scanner, managerDesc, m)
                        || callsOwner(scanner, managerDesc, m, userConfigDesc)) {
                    continue;
                }
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        managerDesc, m.name, m.paramDescs, managerDesc)) {
                    if (adsDisabledM.name.equals(ref.name) && "Z".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                        replaceSponsored = m.name;
                        break;
                    }
                }
                if (replaceSponsored != null) break;
            }
            if (replaceSponsored != null) {
                ctx.addMethod(
                        MappingKeys.OWNER_PLUS_ADS_MANAGER,
                        MappingKeys.METHOD_PLUS_SHOULD_REPLACE_SPONSORED,
                        replaceSponsored);
            }
        }

        String preloadNative = scanner.findSingleMethod(managerDesc, false, "V", DESC_CONTEXT);
        if (preloadNative != null) {
            ctx.addMethod(MappingKeys.OWNER_PLUS_ADS_MANAGER, MappingKeys.METHOD_PLUS_PRELOAD_NATIVE_AD, preloadNative);
        }
        return managerDesc;
    }

    private static String resolveAdLoader(MappingContext ctx, DexScanner scanner) {
        String loaderDesc = scanner.findClassByPredicate(null, (d, fs, ms) ->
                hasMethodMatchingStrings(ms, "<clinit>", "onChatNativeAdFailedToLoad", "onChatNativeAdLoadHouseAd"));
        if (loaderDesc == null) return null;

        ctx.addClass(MappingKeys.OWNER_PLUS_AD_LOADER, loaderDesc);
        String loadNative = null;
        String loadBanner = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(loaderDesc)) {
            if (m.isStatic || m.name.startsWith("<")) continue;
            if ("Z".equals(m.returnDesc)
                    && m.paramDescs.length == 3
                    && DESC_CONTEXT.equals(m.paramDescs[0])
                    && "Z".equals(m.paramDescs[1])
                    && m.paramDescs[2].startsWith("L")) {
                loadNative = loadNative == null ? m.name : null;
            } else if ("V".equals(m.returnDesc)
                    && m.paramDescs.length == 5
                    && DESC_ACTIVITY.equals(m.paramDescs[0])
                    && DESC_FRAME_LAYOUT.equals(m.paramDescs[1])
                    && DESC_STRING.equals(m.paramDescs[2])
                    && "Z".equals(m.paramDescs[3])
                    && m.paramDescs[4].startsWith("L")) {
                loadBanner = loadBanner == null ? m.name : null;
            }
        }
        if (loadNative != null) {
            ctx.addMethod(MappingKeys.OWNER_PLUS_AD_LOADER, MappingKeys.METHOD_PLUS_LOAD_NATIVE_AD, loadNative);
        }
        if (loadBanner != null) {
            ctx.addMethod(MappingKeys.OWNER_PLUS_AD_LOADER, MappingKeys.METHOD_PLUS_LOAD_BANNER_AD, loadBanner);
        }
        return loaderDesc;
    }

    private static boolean callsSystemCurrentTimeMillis(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m) {
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                ownerDesc, m.name, m.paramDescs, DESC_SYSTEM)) {
            if ("currentTimeMillis".equals(ref.name) && "J".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean callsOwner(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m, String targetOwnerDesc) {
        if (targetOwnerDesc == null || targetOwnerDesc.isEmpty()) return false;
        return !scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, targetOwnerDesc).isEmpty();
    }

    private static boolean hasMethodMatchingStrings(
            List<DexScanner.MethodInfo> methods, String methodName, String... required) {
        for (DexScanner.MethodInfo m : methods) {
            if (!methodName.equals(m.name) || m.codeOff == 0) continue;
            boolean allFound = true;
            for (String s : required) {
                if (!m.usesString(s)) {
                    allFound = false;
                    break;
                }
            }
            if (allFound) return true;
        }
        return false;
    }

    private static boolean hasZeroArgVoidMethodMatchingStrings(
            List<DexScanner.MethodInfo> methods, String... required) {
        for (DexScanner.MethodInfo m : methods) {
            if (!"V".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) continue;
            boolean allFound = true;
            for (String s : required) {
                if (!m.usesString(s)) {
                    allFound = false;
                    break;
                }
            }
            if (allFound) return true;
        }
        return false;
    }
}
