package com.magiii.televipnext.telegram.obfuscate.auto.features;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.List;

/**
 * Resolves iMe's custom ad system and ForkPremium classes/members across both Play (13.4.4+)
 * and Web (13.4.6+) builds using descriptor signatures paired with distinctive strings to
 * stay immune to R8 class-merging false positives.
 */
public final class IMeAdsResolver {

    private static final String DESC_ENUM = "Ljava/lang/Enum;";
    private static final String DESC_FRAME_LAYOUT = "Landroid/widget/FrameLayout;";
    private static final String DESC_ADS_RENDERER = "Lcom/iMe/manager/ads/AdsRenderer;";
    private static final String DESC_FORK_PREF_RAW = "Lcom/iMe/storage/data/locale/prefs/impl/ForkPremiumPreference;";
    private static final String DESC_DIALOGS_INTEGRATOR = "Lcom/iMe/fork/integrator/DialogsActivityIntegrator;";

    private IMeAdsResolver() {}

    public static void resolveIMeAds(MappingContext ctx, DexScanner scanner) {
        if (ctx == null || scanner == null) return;
        if (!MappingContext.hasClass(scanner, DESC_ADS_RENDERER)
                && !MappingContext.hasClass(scanner, DESC_FORK_PREF_RAW)
                && !MappingContext.hasClass(scanner, DESC_DIALOGS_INTEGRATOR)) {
            return;
        }

        String adPlacementDesc = resolveAdPlacement(ctx, scanner);
        resolveAdsConfig(ctx, scanner, adPlacementDesc);
        resolveAdsManager(ctx, scanner, adPlacementDesc);
        resolveAdsLoader(ctx, scanner, adPlacementDesc);
        resolveAppOpenAdManager(ctx, scanner);
        resolveVideoOverlayAdManager(ctx, scanner);
        resolveAdProfileManager(ctx, scanner);
        resolveMiniAppBannerController(ctx, scanner);

        String bannerTypeDesc = resolveDialogsBannerType(ctx, scanner);
        String bannerModelDesc = resolveDialogsBannerModel(ctx, scanner, bannerTypeDesc);
        resolveDialogsBannerView(ctx, scanner, bannerModelDesc);
        resolveDialogsActivityIntegrator(ctx, scanner, bannerModelDesc);

        resolveForkPremiumPreference(ctx, scanner);
        resolveForkPremiumHelper(ctx, scanner);
    }

    private static String resolveAdPlacement(MappingContext ctx, DexScanner scanner) {
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/storage/domain/model/advertisement/",
                DESC_ENUM,
                (d, fs, ms) -> hasMethodMatchingStrings(ms, "<clinit>", "STORIES", "INTEPROST", "VIDEO_OVERLAY"));
        ctx.addClass(MappingKeys.OWNER_IME_AD_PLACEMENT, desc);
        return desc;
    }

    private static void resolveAdsConfig(MappingContext ctx, DexScanner scanner, String adPlacementDesc) {
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/manager/ads/config/",
                null,
                (d, fs, ms) -> findMethod(ms, false, "toString", "Ljava/lang/String;", new String[0],
                        "AdsConfig(adValidationLimit=") != null);
        ctx.addClass(MappingKeys.OWNER_IME_ADS_CONFIG, desc);
        if (desc == null) return;

        List<DexScanner.MethodInfo> methods = scanner.getMethods(desc);
        String isEnabled = null;
        if (adPlacementDesc != null) {
            isEnabled = findMethod(methods, false, MappingKeys.METHOD_IME_IS_PLACEMENT_ENABLED,
                    "Z", new String[]{adPlacementDesc}, null);
            if (isEnabled == null) {
                isEnabled = scanner.findSingleMethod(desc, false, "Z", adPlacementDesc);
            }
        }
        ctx.addMethod(MappingKeys.OWNER_IME_ADS_CONFIG, MappingKeys.METHOD_IME_IS_PLACEMENT_ENABLED, isEnabled);
    }

    private static void resolveAdsManager(MappingContext ctx, DexScanner scanner, String adPlacementDesc) {
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/manager/ads/",
                null,
                (d, fs, ms) -> hasMethodMatchingStrings(ms, "<clinit>",
                        "is_no_limits", "is_cas_blocked", "is_own_ad_blocked")
                        && findMethod(ms, null, null, "Z",
                        adPlacementDesc != null ? new String[]{adPlacementDesc, "J"} : new String[]{null, "J"},
                        "thirds_part_ads_timeout_limit_reached") != null);
        ctx.addClass(MappingKeys.OWNER_IME_ADS_MANAGER, desc);
        if (desc == null) return;

        List<DexScanner.MethodInfo> methods = scanner.getMethods(desc);
        String[] placementAndLong = adPlacementDesc != null
                ? new String[]{adPlacementDesc, "J"}
                : new String[]{null, "J"};
        ctx.addMethod(
                MappingKeys.OWNER_IME_ADS_MANAGER,
                MappingKeys.METHOD_IME_CAN_REQUEST_OR_SHOW_AD,
                findMethod(methods, null, MappingKeys.METHOD_IME_CAN_REQUEST_OR_SHOW_AD,
                        "Z", placementAndLong, "thirds_part_ads_timeout_limit_reached"));
        ctx.addMethod(
                MappingKeys.OWNER_IME_ADS_MANAGER,
                MappingKeys.METHOD_IME_LOAD_AD,
                findMethod(methods, null, MappingKeys.METHOD_IME_LOAD_AD,
                        "V", placementAndLong, "loadAd() | skipped, rewarded ad on screen | placement: "));
        ctx.addMethod(
                MappingKeys.OWNER_IME_ADS_MANAGER,
                MappingKeys.METHOD_IME_SHOULD_SHOW_CONSENT_DIALOG,
                findMethod(methods, null, MappingKeys.METHOD_IME_SHOULD_SHOW_CONSENT_DIALOG,
                        "Z", new String[0], "force_show_consent_enabled"));
    }

    private static void resolveAdsLoader(MappingContext ctx, DexScanner scanner, String adPlacementDesc) {
        String[] placementAndLong = adPlacementDesc != null
                ? new String[]{adPlacementDesc, "J"}
                : new String[]{null, "J"};
        String[] placementOnly = adPlacementDesc != null
                ? new String[]{adPlacementDesc}
                : new String[]{null};
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/manager/ads/loader/",
                null,
                (d, fs, ms) -> hasMethodMatchingStrings(ms, "<init>", "Ads LOADER")
                        && findMethod(ms, false, null, "V", placementAndLong,
                        "loadAd() | start | placement: ") != null);
        ctx.addClass(MappingKeys.OWNER_IME_ADS_LOADER, desc);
        if (desc == null) return;

        List<DexScanner.MethodInfo> methods = scanner.getMethods(desc);
        ctx.addMethod(
                MappingKeys.OWNER_IME_ADS_LOADER,
                MappingKeys.METHOD_IME_LOAD_AD,
                findMethod(methods, false, MappingKeys.METHOD_IME_LOAD_AD,
                        "V", placementAndLong, "loadAd() | start | placement: "));
        ctx.addMethod(
                MappingKeys.OWNER_IME_ADS_LOADER,
                MappingKeys.METHOD_IME_REFILL_OWN_POOL,
                findMethod(methods, false, MappingKeys.METHOD_IME_REFILL_OWN_POOL,
                        "V", placementOnly, "refillOwnPool() | start | placement: "));
    }

    private static void resolveAppOpenAdManager(MappingContext ctx, DexScanner scanner) {
        String launchActDesc = ctx.resolvedDescOrRaw(ClassNames.LAUNCH_ACTIVITY);
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/manager/ads/appopen/",
                null,
                (d, fs, ms) -> hasMethodMatchingStrings(ms, "<clinit>", "Ads APP_OPEN")
                        && findMethod(ms, null, null, "Z", new String[0],
                        "canShowByGates() | blocked: placement disabled") != null);
        ctx.addClass(MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER, desc);
        if (desc == null) return;

        List<DexScanner.MethodInfo> methods = scanner.getMethods(desc);
        ctx.addMethod(
                MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER,
                MappingKeys.METHOD_IME_CAN_SHOW_BY_GATES,
                findMethod(methods, null, MappingKeys.METHOD_IME_CAN_SHOW_BY_GATES,
                        "Z", new String[0], "canShowByGates() | blocked: placement disabled"));
        ctx.addMethod(
                MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER,
                MappingKeys.METHOD_IME_LOAD_IF_ELIGIBLE,
                findMethod(methods, null, MappingKeys.METHOD_IME_LOAD_IF_ELIGIBLE,
                        "V", new String[]{"Ljava/lang/String;"}, "loadIfEligible("));
        ctx.addMethod(
                MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER,
                MappingKeys.METHOD_IME_TRY_CONSUME_PENDING_SHOW,
                findMethod(methods, null, MappingKeys.METHOD_IME_TRY_CONSUME_PENDING_SHOW,
                        "V", new String[]{launchActDesc}, "tryConsumePendingShow() | state: "));
    }

    private static void resolveVideoOverlayAdManager(MappingContext ctx, DexScanner scanner) {
        String msgObjDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE_OBJECT);
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/manager/ads/videooverlay/",
                null,
                (d, fs, ms) -> hasMethodMatchingStrings(ms, "<init>", "Ads VIDEO_OVERLAY")
                        && findMethod(ms, false, null, "V", new String[0], "runSlot() | dialogId: ") != null);
        ctx.addClass(MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER, desc);
        if (desc == null) return;

        List<DexScanner.MethodInfo> methods = scanner.getMethods(desc);
        ctx.addMethod(
                MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER,
                MappingKeys.METHOD_IME_ON_MEDIA_CHANGED,
                findMethod(methods, false, MappingKeys.METHOD_IME_ON_MEDIA_CHANGED,
                        "V", new String[]{msgObjDesc}, "onMediaChanged() | not eligible: "));
        ctx.addMethod(
                MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER,
                MappingKeys.METHOD_IME_RUN_SLOT,
                findMethod(methods, false, MappingKeys.METHOD_IME_RUN_SLOT,
                        "V", new String[0], "runSlot() | dialogId: "));
    }

    private static void resolveAdProfileManager(MappingContext ctx, DexScanner scanner) {
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/manager/ads/profile/",
                null,
                (d, fs, ms) -> hasMethodMatchingStrings(ms, "<clinit>", "Ads PROFILE")
                        && findMethod(ms, null, null, "Ljava/lang/String;", new String[0],
                        "fork subscriber sees no ads") != null);
        ctx.addClass(MappingKeys.OWNER_IME_AD_PROFILE_MANAGER, desc);
        if (desc == null) return;

        List<DexScanner.MethodInfo> methods = scanner.getMethods(desc);
        ctx.addMethod(
                MappingKeys.OWNER_IME_AD_PROFILE_MANAGER,
                MappingKeys.METHOD_IME_GET_BLOCKING_REASON,
                findMethod(methods, null, MappingKeys.METHOD_IME_GET_BLOCKING_REASON,
                        "Ljava/lang/String;", new String[0], "fork subscriber sees no ads"));
    }

    private static void resolveMiniAppBannerController(MappingContext ctx, DexScanner scanner) {
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/manager/ads/helper/banner/",
                null,
                (d, fs, ms) -> hasMethodMatchingStrings(ms, "<init>", "MiniAppBannerController")
                        && findMethod(ms, false, null, "V", new String[0], "load() | casInitialized=") != null);
        ctx.addClass(MappingKeys.OWNER_IME_MINI_APP_BANNER_CONTROLLER, desc);
        if (desc == null) return;

        List<DexScanner.MethodInfo> methods = scanner.getMethods(desc);
        ctx.addMethod(
                MappingKeys.OWNER_IME_MINI_APP_BANNER_CONTROLLER,
                MappingKeys.METHOD_IME_LOAD,
                findMethod(methods, false, MappingKeys.METHOD_IME_LOAD,
                        "V", new String[0], "load() | casInitialized="));
    }

    private static String resolveDialogsBannerType(MappingContext ctx, DexScanner scanner) {
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/model/dialogs/",
                DESC_ENUM,
                (d, fs, ms) -> hasMethodMatchingStrings(ms, "<clinit>",
                        "CONNECTION_HINT", "ADS", "PREMIUM_GIFT"));
        ctx.addClass(MappingKeys.OWNER_IME_DIALOGS_BANNER_TYPE, desc);
        if (desc == null) return null;

        String adsField = null;
        for (DexScanner.FieldInfo f : scanner.getFields(desc)) {
            if (f.isStatic && desc.equals(f.typeDesc) && MappingKeys.FIELD_IME_ADS.equals(f.name)) {
                adsField = f.name;
                break;
            }
        }
        if (adsField == null) {
            DexScanner.FieldInfo fi = scanner.findStaticFieldWrittenAfterString(
                    desc, "<clinit>", new String[0], "ADS", desc, desc, 8);
            if (fi != null) {
                adsField = fi.name;
            }
        }
        ctx.addField(MappingKeys.OWNER_IME_DIALOGS_BANNER_TYPE, MappingKeys.FIELD_IME_ADS, adsField);
        return desc;
    }

    private static String resolveDialogsBannerModel(
            MappingContext ctx, DexScanner scanner, String bannerTypeDesc) {
        if (bannerTypeDesc == null) {
            ctx.addClass(MappingKeys.OWNER_IME_DIALOGS_BANNER_MODEL, null);
            return null;
        }
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/model/dialogs/",
                null,
                (d, fs, ms) -> hasCtor(ms, bannerTypeDesc, "Z"));
        ctx.addClass(MappingKeys.OWNER_IME_DIALOGS_BANNER_MODEL, desc);
        if (desc == null) return null;

        String typeOrdinalField = scanner.findSingleField(desc, false, "I");
        if (typeOrdinalField == null) {
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    desc, "<init>", new String[]{bannerTypeDesc, "Z"}, desc)) {
                if ("I".equals(wf.typeDesc)) {
                    typeOrdinalField = wf.name;
                    break;
                }
            }
        }
        ctx.addField(MappingKeys.OWNER_IME_DIALOGS_BANNER_MODEL,
                MappingKeys.FIELD_IME_TYPE_ORDINAL, typeOrdinalField);
        return desc;
    }

    private static void resolveDialogsBannerView(
            MappingContext ctx, DexScanner scanner, String bannerModelDesc) {
        if (bannerModelDesc == null) {
            ctx.addClass(MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW, null);
            return;
        }
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/ui/dialogs/banner/",
                DESC_FRAME_LAYOUT,
                (d, fs, ms) -> hasFieldOfType(fs, false, bannerModelDesc)
                        && findBindMethod(ms, bannerModelDesc) != null);
        ctx.addClass(MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW, desc);
        if (desc == null) return;

        ctx.addField(
                MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW,
                MappingKeys.FIELD_IME_CURRENT_BANNER,
                scanner.findSingleField(desc, false, bannerModelDesc));
        ctx.addMethod(
                MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW,
                MappingKeys.METHOD_IME_BIND,
                findBindMethod(scanner.getMethods(desc), bannerModelDesc));
    }

    private static void resolveDialogsActivityIntegrator(
            MappingContext ctx, DexScanner scanner, String bannerModelDesc) {
        String desc = MappingContext.hasClass(scanner, DESC_DIALOGS_INTEGRATOR)
                ? DESC_DIALOGS_INTEGRATOR
                : findClassWithPkgFallback(
                        scanner,
                        "Lcom/iMe/fork/integrator/",
                        null,
                        (d, fs, ms) -> findMethod(ms, false, null, "V",
                                bannerModelDesc != null ? new String[]{bannerModelDesc} : new String[]{null},
                                "showBanner currentBanner:") != null);
        ctx.addClass(MappingKeys.OWNER_IME_DIALOGS_ACTIVITY_INTEGRATOR, desc);
        if (desc == null) return;

        String[] params = bannerModelDesc != null ? new String[]{bannerModelDesc} : new String[]{null};
        ctx.addMethod(
                MappingKeys.OWNER_IME_DIALOGS_ACTIVITY_INTEGRATOR,
                MappingKeys.METHOD_IME_SHOW_BANNER,
                findMethod(scanner.getMethods(desc), false, MappingKeys.METHOD_IME_SHOW_BANNER,
                        "V", params, "showBanner currentBanner:"));
    }

    private static void resolveForkPremiumPreference(MappingContext ctx, DexScanner scanner) {
        String desc = MappingContext.hasClass(scanner, DESC_FORK_PREF_RAW)
                ? DESC_FORK_PREF_RAW
                : findClassWithPkgFallback(
                        scanner,
                        "Lcom/iMe/storage/data/locale/prefs/impl/",
                        null,
                        (d, fs, ms) -> !hasMethodMatchingStrings(ms, "<clinit>", "Premium Helper")
                                && findMethod(ms, false, null, "V", new String[]{"Z"}, "ime_lite_enabled") != null
                                && findMethod(ms, false, null, null, new String[0], "tier") != null
                                && hasZeroArgInstanceBooleanMethod(ms));
        ctx.addClass(MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE, desc);
        if (desc == null) return;

        String isPrem = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(desc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                    && MappingKeys.METHOD_IS_PREMIUM.equals(m.name)) {
                isPrem = m.name;
                break;
            }
        }
        if (isPrem == null) {
            isPrem = scanner.findSingleMethod(desc, false, "Z");
        }
        ctx.addMethod(MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE, MappingKeys.METHOD_IS_PREMIUM, isPrem);
    }

    private static void resolveForkPremiumHelper(MappingContext ctx, DexScanner scanner) {
        String desc = findClassWithPkgFallback(
                scanner,
                "Lcom/iMe/utils/helper/",
                null,
                (d, fs, ms) -> hasMethodMatchingStrings(ms, "<clinit>", "Premium Helper")
                        && findMethod(ms, null, null, "Z", new String[0],
                        "any account premium check | isPremium = ") != null);
        ctx.addClass(MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER, desc);
        if (desc == null) return;

        ctx.addMethod(
                MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER,
                MappingKeys.METHOD_IME_ANY_ACCOUNT_HAS_PREMIUM,
                findMethod(scanner.getMethods(desc), null, MappingKeys.METHOD_IME_ANY_ACCOUNT_HAS_PREMIUM,
                        "Z", new String[0], "any account premium check | isPremium = "));
    }

    private static String findClassWithPkgFallback(
            DexScanner scanner, String pkgPrefix, String superDesc, DexScanner.ClassPredicate pred) {
        String found = scanner.findClassByPredicate(pkgPrefix, superDesc, pred);
        if (found == null && pkgPrefix != null) {
            found = scanner.findClassByPredicate(null, superDesc, pred);
        }
        return found;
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

    private static boolean hasCtor(List<DexScanner.MethodInfo> methods, String... paramDescs) {
        for (DexScanner.MethodInfo m : methods) {
            if ("<init>".equals(m.name) && paramsMatch(m.paramDescs, paramDescs)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasFieldOfType(
            List<DexScanner.FieldInfo> fields, boolean isStatic, String typeDesc) {
        for (DexScanner.FieldInfo f : fields) {
            if (f.isStatic == isStatic && typeDesc.equals(f.typeDesc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasZeroArgInstanceBooleanMethod(List<DexScanner.MethodInfo> methods) {
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                return true;
            }
        }
        return false;
    }

    private static String findBindMethod(List<DexScanner.MethodInfo> methods, String bannerModelDesc) {
        String unique = null;
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || m.name.startsWith("<") || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length >= 2 && bannerModelDesc.equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                if (MappingKeys.METHOD_IME_BIND.equals(m.name)) {
                    return m.name;
                }
                if (unique != null && !unique.equals(m.name)) {
                    return null;
                }
                unique = m.name;
            }
        }
        return unique;
    }

    private static String findMethod(
            List<DexScanner.MethodInfo> methods,
            Boolean isStatic,
            String preferredName,
            String returnDesc,
            String[] paramDescs,
            String requiredSubstring) {
        String match = null;
        for (DexScanner.MethodInfo m : methods) {
            if (m.name.startsWith("<")) continue;
            if (isStatic != null && m.isStatic != isStatic) continue;
            if (returnDesc != null && !returnDesc.equals(m.returnDesc)) continue;
            if (paramDescs != null && !paramsMatch(m.paramDescs, paramDescs)) continue;
            if (requiredSubstring != null && !m.usesStringContaining(requiredSubstring)) continue;
            if (preferredName != null && preferredName.equals(m.name)) {
                return m.name;
            }
            if (match == null) {
                match = m.name;
            } else if (!match.equals(m.name)) {
                return null;
            }
        }
        return match;
    }

    private static boolean paramsMatch(String[] actual, String[] expected) {
        if (actual.length != expected.length) return false;
        for (int i = 0; i < expected.length; i++) {
            if (expected[i] != null && !expected[i].equals(actual[i])) {
                return false;
            }
        }
        return true;
    }
}
