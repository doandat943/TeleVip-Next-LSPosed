package com.magiii.televipnext.telegram.obfuscate.auto.features;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.List;

public final class LocalPremiumResolver {

    private LocalPremiumResolver() {}

    public static void resolveLocalPremiumAllowlist(MappingContext ctx, DexScanner scanner) {
        String ucDesc = ctx.resolvedDescOrRaw(ClassNames.USER_CONFIG);
        String isPremMethod = ctx.methodMap.getOrDefault("UserConfig#isPremium", "isPremium");
        if (ucDesc == null || isPremMethod == null) return;

        resolveUserConfigIsPremiumOrLocal(ctx, scanner, ucDesc);
        resolveLockFiltersInternal(ctx, scanner, ucDesc, isPremMethod);
        resolveMessageMediaGetDocument(ctx, scanner);
        resolveLiteModeSwitchCell(ctx, scanner, ucDesc, isPremMethod);
        resolveDownloadUpsellTargets(ctx, scanner, ucDesc, isPremMethod);
        resolveAvatarConstructorTargets(ctx, scanner, ucDesc, isPremMethod);
        resolveFolderTagsTargets(ctx, scanner, ucDesc, isPremMethod);
        resolveQrShareTargets(ctx, scanner, ucDesc, isPremMethod);
        resolveChatPromoTargets(ctx, scanner, ucDesc, isPremMethod);
    }

    private static void resolveUserConfigIsPremiumOrLocal(
            MappingContext ctx, DexScanner scanner, String ucDesc) {
        if (ctx.methodMap.containsKey("UserConfig#isPremiumOrLocal")) return;
        for (DexScanner.MethodInfo m : scanner.getMethods(ucDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                    && "isPremiumOrLocal".equals(m.name)) {
                ctx.addMethod("UserConfig", "isPremiumOrLocal", m.name);
                return;
            }
        }
    }

    private static void resolveLockFiltersInternal(
            MappingContext ctx, DexScanner scanner, String ucDesc, String isPremMethod) {
        String mcDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
        if (mcDesc == null) return;

        List<DexScanner.MethodInfo> methods = scanner.getMethods(mcDesc);
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                    && "lockFiltersInternal".equals(m.name)) {
                ctx.addMethod("MessagesController", "lockFiltersInternal", m.name);
                return;
            }
        }
        String heuristicMatch = null;
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            int sz = m.getInsnsSize();
            if (sz < 40 || sz > 260) continue;
            if (!callsUserConfigIsPremium(scanner, mcDesc, m, ucDesc, isPremMethod)) continue;
            if (!callsMethod(scanner, mcDesc, m, "Ljava/util/ArrayList;", "get")) continue;
            boolean writesFilterLocked = false;
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(mcDesc, m.name, m.paramDescs, null)) {
                if ("Z".equals(wf.typeDesc) && !mcDesc.equals(wf.ownerDesc)
                        && wf.ownerDesc.startsWith("L")
                        && !wf.ownerDesc.startsWith("Ljava/") && !wf.ownerDesc.startsWith("Landroid/")) {
                    writesFilterLocked = true;
                    break;
                }
            }
            if (!writesFilterLocked) continue;
            if (heuristicMatch != null) return;
            heuristicMatch = m.name;
        }
        if (heuristicMatch != null) {
            ctx.addMethod("MessagesController", "lockFiltersInternal", heuristicMatch);
        }
    }

    private static void resolveMessageMediaGetDocument(MappingContext ctx, DexScanner scanner) {
        String mmDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_MESSAGE_MEDIA);
        String docDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_DOCUMENT);
        if (mmDesc == null || docDesc == null) return;
        String match = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(mmDesc)) {
            if (m.isStatic || m.paramDescs.length != 0 || !docDesc.equals(m.returnDesc)) continue;
            if ("getDocument".equals(m.name)) {
                match = m.name;
                break;
            }
            if (match == null) {
                match = m.name;
            }
        }
        if (match != null) {
            ctx.addMethod("TLRPC$MessageMedia", "getDocument", match);
        }
    }

    private static void resolveLiteModeSwitchCell(
            MappingContext ctx, DexScanner scanner, String ucDesc, String isPremMethod) {
        final String[] methodHolder = new String[1];
        String rawDesc = DexScanner.javaToDesc(ClassNames.LITE_MODE_SWITCH_CELL);
        String cellDesc = null;
        if (MappingContext.hasClass(scanner, rawDesc)) {
            String found = findPreprocessFlagsCount(scanner, rawDesc, scanner.getMethods(rawDesc), ucDesc, isPremMethod);
            if (found != null) {
                cellDesc = rawDesc;
                methodHolder[0] = found;
            }
        }
        if (cellDesc == null) {
            cellDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                String found = findPreprocessFlagsCount(scanner, desc, methods, ucDesc, isPremMethod);
                if (found != null) {
                    methodHolder[0] = found;
                    return true;
                }
                return false;
            });
        }
        if (cellDesc != null && methodHolder[0] != null) {
            ctx.addClass(ClassNames.LITE_MODE_SWITCH_CELL, cellDesc);
            ctx.addMethod("LiteModeSettingsActivity$SwitchCell", "preprocessFlagsCount", methodHolder[0]);
        }
    }

    private static void resolveDownloadUpsellTargets(
            MappingContext ctx, DexScanner scanner, String ucDesc, String isPremMethod) {
        String caDesc = ctx.resolvedDescOrRaw(ClassNames.CHAT_ACTIVITY);
        if (caDesc != null) {
            String caFlood = findFloodWaitBulletinMethod(scanner, caDesc, scanner.getMethods(caDesc), ucDesc, isPremMethod);
            if (caFlood != null) {
                ctx.addMethod("ChatActivity", "showPremiumFloodWaitBulletin", caFlood);
            }
        }

        final String[] sdcFloodHolder = new String[1];
        final String[] sdcCheckHolder = new String[1];
        String sdcRaw = DexScanner.javaToDesc(ClassNames.SEARCH_DOWNLOADS_CONTAINER);
        String sdcDesc = null;
        if (MappingContext.hasClass(scanner, sdcRaw)) {
            List<DexScanner.MethodInfo> methods = scanner.getMethods(sdcRaw);
            String flood = findFloodWaitBulletinMethod(scanner, sdcRaw, methods, ucDesc, isPremMethod);
            if (flood != null) {
                sdcDesc = sdcRaw;
                sdcFloodHolder[0] = flood;
                sdcCheckHolder[0] = findCheckItemsFloodWait(scanner, sdcRaw, methods, ucDesc, isPremMethod);
            }
        }
        if (sdcDesc == null) {
            sdcDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (desc.equals(caDesc) || methods.size() < 12 || methods.size() > 80) return false;
                if (!scanner.isSubclassOf(desc, "Landroid/widget/FrameLayout;")) return false;
                String flood = findFloodWaitBulletinMethod(scanner, desc, methods, ucDesc, isPremMethod);
                if (flood == null) return false;
                sdcFloodHolder[0] = flood;
                sdcCheckHolder[0] = findCheckItemsFloodWait(scanner, desc, methods, ucDesc, isPremMethod);
                return true;
            });
        }
        if (sdcDesc != null && sdcFloodHolder[0] != null) {
            ctx.addClass(ClassNames.SEARCH_DOWNLOADS_CONTAINER, sdcDesc);
            ctx.addMethod("SearchDownloadsContainer", "showPremiumFloodWaitBulletin", sdcFloodHolder[0]);
            if (sdcCheckHolder[0] != null) {
                ctx.addMethod("SearchDownloadsContainer", "checkItemsFloodWait", sdcCheckHolder[0]);
            }
        }

        final String[] svpMethodHolder = new String[1];
        String svpRaw = DexScanner.javaToDesc(ClassNames.SEARCH_VIEW_PAGER);
        String svpDesc = null;
        if (MappingContext.hasClass(scanner, svpRaw)) {
            String found = findIsSpeedItemVisible(scanner, svpRaw, scanner.getMethods(svpRaw), ucDesc, isPremMethod);
            if (found != null) {
                svpDesc = svpRaw;
                svpMethodHolder[0] = found;
            }
        }
        if (svpDesc == null) {
            svpDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (fields.size() < 20 || methods.size() < 20) return false;
                String found = findIsSpeedItemVisible(scanner, desc, methods, ucDesc, isPremMethod);
                if (found != null) {
                    svpMethodHolder[0] = found;
                    return true;
                }
                return false;
            });
        }
        if (svpDesc != null && svpMethodHolder[0] != null) {
            ctx.addClass(ClassNames.SEARCH_VIEW_PAGER, svpDesc);
            ctx.addMethod("SearchViewPager", "isSpeedItemVisible", svpMethodHolder[0]);
        }
    }

    private static String findPreprocessFlagsCount(
            DexScanner scanner, String desc, List<DexScanner.MethodInfo> methods,
            String ucDesc, String isPremMethod) {
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "I".equals(m.returnDesc)
                    && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])
                    && "preprocessFlagsCount".equals(m.name)) {
                return m.name;
            }
        }
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"I".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"I".equals(m.paramDescs[0])) continue;
            if (callsUserConfigIsPremium(scanner, desc, m, ucDesc, isPremMethod)
                    && callsMethod(scanner, desc, m, "Ljava/lang/Integer;", "bitCount")) {
                return m.name;
            }
        }
        return null;
    }

    private static String findFloodWaitBulletinMethod(
            DexScanner scanner, String desc, List<DexScanner.MethodInfo> methods,
            String ucDesc, String isPremMethod) {
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "V".equals(m.returnDesc)
                    && (m.paramDescs.length == 1 || m.paramDescs.length == 2)
                    && "Z".equals(m.paramDescs[0])
                    && (m.paramDescs.length == 1 || "Z".equals(m.paramDescs[1]))
                    && "showPremiumFloodWaitBulletin".equals(m.name)) {
                return m.name;
            }
        }
        String twoArgFallback = null;
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])) {
                int sz = m.getInsnsSize();
                if (sz < 100 || sz > 450) continue;
                if (callsUserConfigIsPremium(scanner, desc, m, ucDesc, isPremMethod)
                        && callsMethod(scanner, desc, m, "Ljava/lang/System;", "currentTimeMillis")) {
                    return m.name;
                }
            } else if (twoArgFallback == null && m.paramDescs.length == 2
                    && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                // Telegram 13.5+ added a second boolean param to showPremiumFloodWaitBulletin(Z, Z)
                int sz = m.getInsnsSize();
                if (sz < 100 || sz > 450) continue;
                if (callsUserConfigIsPremium(scanner, desc, m, ucDesc, isPremMethod)
                        && callsMethod(scanner, desc, m, "Ljava/lang/System;", "currentTimeMillis")) {
                    twoArgFallback = m.name;
                }
            }
        }
        return twoArgFallback;
    }

    private static String findCheckItemsFloodWait(
            DexScanner scanner, String desc, List<DexScanner.MethodInfo> methods,
            String ucDesc, String isPremMethod) {
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                    && "checkItemsFloodWait".equals(m.name)) {
                return m.name;
            }
        }
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            int sz = m.getInsnsSize();
            if (sz < 25 || sz > 180) continue;
            if (callsUserConfigIsPremium(scanner, desc, m, ucDesc, isPremMethod)
                    && callsMethod(scanner, desc, m, null, "getChildCount")) {
                return m.name;
            }
        }
        return null;
    }

    private static String findIsSpeedItemVisible(
            DexScanner scanner, String desc, List<DexScanner.MethodInfo> methods,
            String ucDesc, String isPremMethod) {
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                    && "isSpeedItemVisible".equals(m.name)) {
                return m.name;
            }
        }
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            int sz = m.getInsnsSize();
            if (sz < 20 || sz > 140) continue;
            if (callsUserConfigIsPremium(scanner, desc, m, ucDesc, isPremMethod)
                    && callsMethod(scanner, desc, m, "Ljava/util/HashMap;", "values")) {
                return m.name;
            }
        }
        return null;
    }

    private static void resolveAvatarConstructorTargets(
            MappingContext ctx, DexScanner scanner, String ucDesc, String isPremMethod) {
        String baseFragDesc = ctx.resolvedDescOrRaw(ClassNames.BASE_FRAGMENT);
        String rvAdapterDesc = ctx.resolvedDescOrRaw(ClassNames.RECYCLER_VIEW_ADAPTER);
        final String[] lockedMethodHolder = new String[1];

        String rawFragDesc = DexScanner.javaToDesc(ClassNames.AVATAR_CONSTRUCTOR_FRAGMENT);
        String fragDesc = null;
        if (MappingContext.hasClass(scanner, rawFragDesc)) {
            String locked = findAvatarIsLockedMethod(scanner, rawFragDesc, scanner.getMethods(rawFragDesc), ucDesc, isPremMethod);
            if (locked != null) {
                fragDesc = rawFragDesc;
                lockedMethodHolder[0] = locked;
            }
        }
        if (fragDesc == null) {
            fragDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (baseFragDesc != null && !scanner.isSubclassOf(desc, baseFragDesc)) return false;
                int int2dArrays = 0;
                for (DexScanner.FieldInfo f : fields) {
                    if (f.isStatic && "[[I".equals(f.typeDesc)) int2dArrays++;
                }
                if (int2dArrays < 2) return false;
                String locked = findAvatarIsLockedMethod(scanner, desc, methods, ucDesc, isPremMethod);
                if (locked != null) {
                    lockedMethodHolder[0] = locked;
                    return true;
                }
                return false;
            });
        }
        if (fragDesc == null || lockedMethodHolder[0] == null) return;

        ctx.addClass(ClassNames.AVATAR_CONSTRUCTOR_FRAGMENT, fragDesc);
        ctx.addMethod("AvatarConstructorFragment", "isLocked", lockedMethodHolder[0]);

        for (DexScanner.FieldInfo f : scanner.getFields(fragDesc)) {
            if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")
                    || f.typeDesc.startsWith("Ljava/") || f.typeDesc.startsWith("Landroid/")) {
                continue;
            }
            String bgViewDesc = f.typeDesc;
            boolean hasArrayList = false;
            for (DexScanner.FieldInfo bf : scanner.getFields(bgViewDesc)) {
                if (!bf.isStatic && "Ljava/util/ArrayList;".equals(bf.typeDesc)) {
                    hasArrayList = true;
                    break;
                }
            }
            if (!hasArrayList) continue;
            for (DexScanner.MethodInfo bm : scanner.getMethods(bgViewDesc)) {
                if (!"<init>".equals(bm.name)) continue;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(bgViewDesc, bm.name, bm.paramDescs, null)) {
                    if (!"<init>".equals(mr.name) || mr.ownerDesc == null) continue;
                    if (rvAdapterDesc != null && !scanner.isSubclassOf(mr.ownerDesc, rvAdapterDesc)) continue;
                    String bindMethod = findAdapterOnBindCallingPremium(scanner, mr.ownerDesc, ucDesc, isPremMethod);
                    if (bindMethod != null) {
                        ctx.addClass(ClassNames.AVATAR_BG_SELECT_VIEW, bgViewDesc);
                        ctx.addClass(ClassNames.AVATAR_BG_SELECT_ADAPTER, mr.ownerDesc);
                        ctx.addMethod("AvatarConstructorFragment$BackgroundSelectView$1", "onBindViewHolder", bindMethod);
                        return;
                    }
                }
            }
        }
    }

    private static String findAvatarIsLockedMethod(
            DexScanner scanner, String desc, List<DexScanner.MethodInfo> methods,
            String ucDesc, String isPremMethod) {
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                    && "isLocked".equals(m.name)) {
                return m.name;
            }
        }
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            int sz = m.getInsnsSize();
            if (sz < 15 || sz > 90) continue;
            if (callsUserConfigIsPremium(scanner, desc, m, ucDesc, isPremMethod)) {
                return m.name;
            }
        }
        return null;
    }

    private static void resolveFolderTagsTargets(
            MappingContext ctx, DexScanner scanner, String ucDesc, String isPremMethod) {
        String dfDesc = ctx.resolvedDescOrRaw(ClassNames.DIALOG_FILTER);
        String dcDesc = ctx.resolvedDescOrRaw(ClassNames.DIALOG_CELL);
        String rvAdapterDesc = ctx.resolvedDescOrRaw(ClassNames.RECYCLER_VIEW_ADAPTER);
        String baseFragDesc = ctx.resolvedDescOrRaw(ClassNames.BASE_FRAGMENT);
        String toggleTagsDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_TOGGLE_DIALOG_FILTER_TAGS);
        String updateFilterDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTER);

        resolveDialogCellTagsUpdate(ctx, scanner, ucDesc, isPremMethod, dfDesc, dcDesc);

        String fsaDesc = ctx.resolvedDescOrRaw(ClassNames.FILTERS_SETUP_ACTIVITY);
        if (fsaDesc != null && MappingContext.hasClass(scanner, fsaDesc)) {
            List<DexScanner.MethodInfo> fsaMethods = scanner.getMethods(fsaDesc);
            String clickOwnerDesc = null;
            String clickMethod = null;
            String updateRowsMethod = null;
            for (DexScanner.MethodInfo m : fsaMethods) {
                if (!"V".equals(m.returnDesc)) continue;
                if (clickMethod == null && toggleTagsDesc != null
                        && MappingContext.instantiatesOrCallsInit(scanner, fsaDesc, m, toggleTagsDesc)
                        && callsUserConfigIsPremiumOrLocal(scanner, fsaDesc, m, ucDesc, isPremMethod)) {
                    clickOwnerDesc = fsaDesc;
                    clickMethod = m.name;
                }
                if (!m.isStatic && m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])) {
                    if ("updateRows".equals(m.name)) {
                        updateRowsMethod = m.name;
                    } else if (updateRowsMethod == null && m.getInsnsSize() >= 150
                            && callsUserConfigIsPremiumOrLocal(scanner, fsaDesc, m, ucDesc, isPremMethod)) {
                        updateRowsMethod = m.name;
                    }
                }
            }
            if (clickMethod == null && toggleTagsDesc != null) {
                for (DexScanner.MethodInfo m : fsaMethods) {
                    if (m.isStatic || m.paramDescs.length != 1
                            || !"Landroid/content/Context;".equals(m.paramDescs[0])
                            || !"Landroid/view/View;".equals(m.returnDesc)) {
                        continue;
                    }
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(fsaDesc, m.name, m.paramDescs, null)) {
                        if (!"<init>".equals(mr.name) || mr.ownerDesc == null
                                || mr.ownerDesc.startsWith("Ljava/") || mr.ownerDesc.startsWith("Landroid/")) {
                            continue;
                        }
                        for (DexScanner.MethodInfo lm : scanner.getMethods(mr.ownerDesc)) {
                            if ("V".equals(lm.returnDesc) && lm.containsConstInt(35)
                                    && MappingContext.instantiatesOrCallsInit(scanner, mr.ownerDesc, lm, toggleTagsDesc)
                                    && callsUserConfigIsPremiumOrLocal(scanner, mr.ownerDesc, lm, ucDesc, isPremMethod)) {
                                clickOwnerDesc = mr.ownerDesc;
                                clickMethod = lm.name;
                                break;
                            }
                        }
                        if (clickMethod != null) break;
                    }
                    if (clickMethod != null) break;
                }
            }
            if (clickOwnerDesc != null && clickMethod != null) {
                ctx.addClass(ClassNames.FILTERS_SETUP_CLICK_OWNER, clickOwnerDesc);
                ctx.addMethod("FiltersSetupActivity$FolderTagsClickCallback", "onFolderTagsItemClick", clickMethod);
            }
            if (updateRowsMethod != null) {
                ctx.addMethod("FiltersSetupActivity", "updateRows", updateRowsMethod);
            }
            resolveOuterAdapterOnBind(
                    ctx, scanner, ucDesc, isPremMethod, rvAdapterDesc,
                    fsaDesc, ClassNames.FILTERS_SETUP_LIST_ADAPTER, "FiltersSetupActivity$ListAdapter");
        }

        String fcaDesc = null;
        String rawFcaDesc = DexScanner.javaToDesc(ClassNames.FILTER_CREATE_ACTIVITY);
        if (MappingContext.hasClass(scanner, rawFcaDesc)) {
            fcaDesc = rawFcaDesc;
        } else if (updateFilterDesc != null) {
            fcaDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (baseFragDesc != null && !scanner.isSubclassOf(desc, baseFragDesc)) return false;
                for (DexScanner.MethodInfo m : methods) {
                    if (MappingContext.instantiatesOrCallsInit(scanner, desc, m, updateFilterDesc)) {
                        return true;
                    }
                }
                return false;
            });
        }
        if (fcaDesc == null) return;
        ctx.addClass(ClassNames.FILTER_CREATE_ACTIVITY, fcaDesc);

        String fcaUpdateRows0 = null;
        int bestUpdateRows0Sz = -1;
        String fcaUpdateRows1 = null;
        int bestUpdateRows1Sz = -1;
        for (DexScanner.MethodInfo m : scanner.getMethods(fcaDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length == 0) {
                int sz = m.getInsnsSize();
                if ("updateRows".equals(m.name) && sz >= 100) {
                    fcaUpdateRows0 = m.name;
                    bestUpdateRows0Sz = Integer.MAX_VALUE;
                } else if (sz >= 300 && sz > bestUpdateRows0Sz
                        && callsUserConfigIsPremiumOrLocal(scanner, fcaDesc, m, ucDesc, isPremMethod)
                        && callsMethod(scanner, fcaDesc, m, "Ljava/util/ArrayList;", "add")) {
                    bestUpdateRows0Sz = sz;
                    fcaUpdateRows0 = m.name;
                }
            } else if (m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])) {
                int sz = m.getInsnsSize();
                if ("updateRows".equals(m.name) && sz >= 100) {
                    fcaUpdateRows1 = m.name;
                    bestUpdateRows1Sz = Integer.MAX_VALUE;
                } else if (sz >= 300 && sz > bestUpdateRows1Sz
                        && callsUserConfigIsPremiumOrLocal(scanner, fcaDesc, m, ucDesc, isPremMethod)
                        && callsMethod(scanner, fcaDesc, m, "Ljava/util/ArrayList;", "add")) {
                    bestUpdateRows1Sz = sz;
                    fcaUpdateRows1 = m.name;
                }
            }
        }
        if (fcaUpdateRows0 != null) {
            ctx.addMethod("FilterCreateActivity", "updateRows", fcaUpdateRows0);
        }
        if (fcaUpdateRows1 != null) {
            ctx.addMethod("FilterCreateActivity", "updateRowsBool", fcaUpdateRows1);
        }

        final String targetFcaDesc = fcaDesc;
        final String[] previewSetColorHolder = new String[1];
        String rawPreviewDesc = DexScanner.javaToDesc(ClassNames.FILTER_CREATE_HEADER_COLOR_PREVIEW);
        String previewDesc = null;
        if (MappingContext.hasClass(scanner, rawPreviewDesc)) {
            String sc = findHeaderColorPreviewSetMethod(scanner, rawPreviewDesc, scanner.getMethods(rawPreviewDesc), ucDesc, isPremMethod);
            if (sc != null) {
                previewDesc = rawPreviewDesc;
                previewSetColorHolder[0] = sc;
            }
        }
        if (previewDesc == null) {
            previewDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (!hasInstanceFieldOfType(fields, targetFcaDesc)) return false;
                String sc = findHeaderColorPreviewSetMethod(scanner, desc, methods, ucDesc, isPremMethod);
                if (sc != null) {
                    previewSetColorHolder[0] = sc;
                    return true;
                }
                return false;
            });
        }
        if (previewDesc != null && previewSetColorHolder[0] != null) {
            ctx.addClass(ClassNames.FILTER_CREATE_HEADER_COLOR_PREVIEW, previewDesc);
            ctx.addMethod("FilterCreateActivity$HeaderCellColorPreview", "setPreviewColor", previewSetColorHolder[0]);
        }

        String fcaAdapterDesc = resolveOuterAdapterOnBind(
                ctx, scanner, ucDesc, isPremMethod, rvAdapterDesc,
                fcaDesc, ClassNames.FILTER_CREATE_LIST_ADAPTER, "FilterCreateActivity$ListAdapter");
        if (fcaAdapterDesc != null) {
            resolveFilterCreateColorClick(ctx, scanner, ucDesc, isPremMethod, fcaAdapterDesc);
        }
    }

    private static void resolveDialogCellTagsUpdate(
            MappingContext ctx, DexScanner scanner, String ucDesc, String isPremMethod,
            String dfDesc, String dcDesc) {
        boolean dfKnown = dfDesc != null && MappingContext.hasClass(scanner, dfDesc);
        String rawTagsDesc = DexScanner.javaToDesc(ClassNames.DIALOG_CELL_TAGS);
        if (MappingContext.hasClass(scanner, rawTagsDesc)) {
            for (DexScanner.MethodInfo m : scanner.getMethods(rawTagsDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc)
                        && m.paramDescs.length == 3
                        && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1]) && "J".equals(m.paramDescs[2])) {
                    if ("update".equals(m.name)
                            || callsUserConfigIsPremiumOrLocal(scanner, rawTagsDesc, m, ucDesc, isPremMethod)) {
                        ctx.addClass(ClassNames.DIALOG_CELL_TAGS, rawTagsDesc);
                        ctx.addMethod("DialogCellTags", "update", m.name);
                        recordFolderTagsAndLocalPremFromUpdate(ctx, scanner, rawTagsDesc, m, ucDesc, isPremMethod);
                        return;
                    }
                }
            }
        }
        final String[] updateMethodHolder = new String[1];
        final DexScanner.MethodInfo[] updateInfoHolder = new DexScanner.MethodInfo[1];
        String foundSeparate = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "Z".equals(m.returnDesc)
                        && m.paramDescs.length == 3
                        && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1]) && "J".equals(m.paramDescs[2])
                        && m.getInsnsSize() >= 100
                        && callsUserConfigIsPremiumOrLocal(scanner, desc, m, ucDesc, isPremMethod)
                        && (!dfKnown || !scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, dfDesc).isEmpty())) {
                    updateMethodHolder[0] = m.name;
                    updateInfoHolder[0] = m;
                    return true;
                }
            }
            return false;
        });
        if (foundSeparate != null && updateMethodHolder[0] != null) {
            ctx.addClass(ClassNames.DIALOG_CELL_TAGS, foundSeparate);
            ctx.addMethod("DialogCellTags", "update", updateMethodHolder[0]);
            recordFolderTagsAndLocalPremFromUpdate(ctx, scanner, foundSeparate, updateInfoHolder[0], ucDesc, isPremMethod);
            return;
        }
        if (dcDesc != null && MappingContext.hasClass(scanner, dcDesc)) {
            for (DexScanner.MethodInfo m : scanner.getMethods(dcDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc)
                        && m.paramDescs.length == 2
                        && "I".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                        && m.getInsnsSize() >= 500
                        && callsUserConfigIsPremiumOrLocal(scanner, dcDesc, m, ucDesc, isPremMethod)
                        && (!dfKnown || !scanner.getReadInstanceFieldsInMethod(dcDesc, m.name, m.paramDescs, dfDesc).isEmpty())) {
                    ctx.addClass(ClassNames.DIALOG_CELL_TAGS, dcDesc);
                    ctx.addMethod("DialogCellTags", "update", m.name);
                    recordFolderTagsAndLocalPremFromUpdate(ctx, scanner, dcDesc, m, ucDesc, isPremMethod);
                    return;
                }
            }
        }
    }

    private static void recordFolderTagsAndLocalPremFromUpdate(
            MappingContext ctx,
            DexScanner scanner,
            String tagsDesc,
            DexScanner.MethodInfo updateMethod,
            String ucDesc,
            String isPremMethod) {
        if (tagsDesc == null || updateMethod == null) return;
        String mcDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
        if (mcDesc != null && !ctx.fieldMap.containsKey("MessagesController#folderTags")) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    tagsDesc, updateMethod.name, updateMethod.paramDescs, mcDesc)) {
                if ("Z".equals(rf.typeDesc)) {
                    ctx.addField("MessagesController", "folderTags", rf.name);
                    break;
                }
            }
        }
        if (ucDesc != null && !ctx.methodMap.containsKey("UserConfig#isPremiumOrLocal")) {
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                    tagsDesc, updateMethod.name, updateMethod.paramDescs, ucDesc)) {
                if (mr.paramDescs.length == 0 && "Z".equals(mr.returnDesc)
                        && !isPremMethod.equals(mr.name)) {
                    ctx.addMethod("UserConfig", "isPremiumOrLocal", mr.name);
                    break;
                }
            }
        }
    }

    private static String findHeaderColorPreviewSetMethod(
            DexScanner scanner, String desc, List<DexScanner.MethodInfo> methods,
            String ucDesc, String isPremMethod) {
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "V".equals(m.returnDesc)
                    && m.paramDescs.length == 2 && "I".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                if ("setPreviewColor".equals(m.name)
                        || callsUserConfigIsPremiumOrLocal(scanner, desc, m, ucDesc, isPremMethod)) {
                    return m.name;
                }
            }
        }
        return null;
    }

    private static String resolveOuterAdapterOnBind(
            MappingContext ctx, DexScanner scanner, String ucDesc, String isPremMethod,
            String rvAdapterDesc, String outerDesc, String classKey, String ownerKey) {
        final String[] bindHolder = new String[1];
        String rawDesc = DexScanner.javaToDesc(classKey);
        String adapterDesc = null;
        if (MappingContext.hasClass(scanner, rawDesc)) {
            String bm = findAdapterOnBindCallingPremium(scanner, rawDesc, ucDesc, isPremMethod);
            if (bm != null) {
                adapterDesc = rawDesc;
                bindHolder[0] = bm;
            }
        }
        if (adapterDesc == null) {
            adapterDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (rvAdapterDesc != null && !scanner.isSubclassOf(desc, rvAdapterDesc)) return false;
                if (!hasInstanceFieldOfType(fields, outerDesc)) return false;
                String bm = findAdapterOnBindCallingPremium(scanner, desc, ucDesc, isPremMethod);
                if (bm != null) {
                    bindHolder[0] = bm;
                    return true;
                }
                return false;
            });
        }
        if (adapterDesc == null && outerDesc != null && MappingContext.hasClass(scanner, outerDesc)) {
            for (DexScanner.MethodInfo m : scanner.getMethods(outerDesc)) {
                if (m.isStatic || m.paramDescs.length != 1
                        || !"Landroid/content/Context;".equals(m.paramDescs[0])
                        || !"Landroid/view/View;".equals(m.returnDesc)) {
                    continue;
                }
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(outerDesc, m.name, m.paramDescs, null)) {
                    if (!"<init>".equals(mr.name) || mr.ownerDesc == null) continue;
                    if (rvAdapterDesc != null && !scanner.isSubclassOf(mr.ownerDesc, rvAdapterDesc)) continue;
                    String bm = findAdapterOnBindCallingPremium(scanner, mr.ownerDesc, ucDesc, isPremMethod);
                    if (bm != null) {
                        adapterDesc = mr.ownerDesc;
                        bindHolder[0] = bm;
                        break;
                    }
                }
                if (adapterDesc != null) break;
            }
        }
        if (adapterDesc != null && bindHolder[0] != null) {
            ctx.addClass(classKey, adapterDesc);
            ctx.addMethod(ownerKey, "onBindViewHolder", bindHolder[0]);
            return adapterDesc;
        }
        return null;
    }

    private static void resolveFilterCreateColorClick(
            MappingContext ctx, DexScanner scanner, String ucDesc, String isPremMethod, String fcaAdapterDesc) {
        String bindMethod = ctx.methodMap.getOrDefault("FilterCreateActivity$ListAdapter#onBindViewHolder", "onBindViewHolder");
        for (DexScanner.MethodInfo m : scanner.getMethods(fcaAdapterDesc)) {
            if (!"V".equals(m.returnDesc) || bindMethod.equals(m.name) || m.paramDescs.length < 2) continue;
            if ("Ljava/lang/Integer;".equals(m.paramDescs[m.paramDescs.length - 1])
                    && m.containsConstInt(35)
                    && callsUserConfigIsPremiumOrLocal(scanner, fcaAdapterDesc, m, ucDesc, isPremMethod)) {
                ctx.addClass(ClassNames.FILTER_CREATE_COLOR_CLICK_OWNER, fcaAdapterDesc);
                ctx.addMethod("FilterCreateActivity$ColorClickCallback", "onColorSelected", m.name);
                return;
            }
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(fcaAdapterDesc)) {
            if (!bindMethod.equals(m.name)) continue;
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(fcaAdapterDesc, m.name, m.paramDescs, null)) {
                if (!"<init>".equals(mr.name) || mr.ownerDesc == null
                        || mr.ownerDesc.startsWith("Ljava/") || mr.ownerDesc.startsWith("Landroid/")) {
                    continue;
                }
                for (DexScanner.MethodInfo cm : scanner.getMethods(mr.ownerDesc)) {
                    if (cm.isStatic || !"V".equals(cm.returnDesc) || cm.paramDescs.length != 1) continue;
                    String p0 = cm.paramDescs[0];
                    if (!"Ljava/lang/Object;".equals(p0) && !"Ljava/lang/Integer;".equals(p0)) continue;
                    if (cm.containsConstInt(35)
                            && callsUserConfigIsPremiumOrLocal(scanner, mr.ownerDesc, cm, ucDesc, isPremMethod)) {
                        ctx.addClass(ClassNames.FILTER_CREATE_COLOR_CLICK_OWNER, mr.ownerDesc);
                        ctx.addMethod("FilterCreateActivity$ColorClickCallback", "onColorSelected", cm.name);
                        return;
                    }
                }
            }
        }
    }

    private static void resolveQrShareTargets(
            MappingContext ctx, DexScanner scanner, String ucDesc, String isPremMethod) {
        String setShareThemeDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_SET_SHARE_THEME);
        if (setShareThemeDesc == null || !MappingContext.hasClass(scanner, setShareThemeDesc)) return;

        final String[] openLayerHolder = new String[1];
        String rawViewDesc = DexScanner.javaToDesc(ClassNames.QR_SHARE_VIEW);
        String qrViewDesc = null;
        if (MappingContext.hasClass(scanner, rawViewDesc)) {
            String ol = findQrOpenLayerMethod(scanner, rawViewDesc, scanner.getMethods(rawViewDesc), ucDesc, isPremMethod);
            if (ol != null) {
                qrViewDesc = rawViewDesc;
                openLayerHolder[0] = ol;
            }
        }
        if (qrViewDesc == null) {
            String qrServerDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (m.usesString("QrShare: setShareTheme ")) return true;
                }
                return false;
            });
            if (qrServerDesc != null) {
                for (DexScanner.FieldInfo f : scanner.getFields(qrServerDesc)) {
                    if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")) continue;
                    if (!scanner.isSubclassOf(f.typeDesc, "Landroid/view/View;")) continue;
                    String ol = findQrOpenLayerMethod(scanner, f.typeDesc, scanner.getMethods(f.typeDesc), ucDesc, isPremMethod);
                    if (ol != null) {
                        qrViewDesc = f.typeDesc;
                        openLayerHolder[0] = ol;
                        break;
                    }
                }
            }
            if (qrViewDesc == null) {
                qrViewDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                    if (!"Landroid/view/View;".equals(scanner.getSuperClass(desc))) return false;
                    if (fields.size() < 40 || methods.size() < 40) return false;
                    String ol = findQrOpenLayerMethod(scanner, desc, methods, ucDesc, isPremMethod);
                    if (ol != null) {
                        openLayerHolder[0] = ol;
                        return true;
                    }
                    return false;
                });
            }
        }
        if (qrViewDesc != null && openLayerHolder[0] != null) {
            ctx.addClass(ClassNames.QR_SHARE_VIEW, qrViewDesc);
            ctx.addMethod("QrShareView", "openLayer", openLayerHolder[0]);
        }

        String rawPanelDesc = DexScanner.javaToDesc(ClassNames.QR_EMOJI_PANEL);
        String qrPanelDesc = null;
        if (MappingContext.hasClass(scanner, rawPanelDesc)) {
            qrPanelDesc = rawPanelDesc;
        } else {
            qrPanelDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (!"Landroid/widget/FrameLayout;".equals(scanner.getSuperClass(desc))) return false;
                boolean hasStaticLongArr = false;
                boolean hasStaticColorFilter = false;
                for (DexScanner.FieldInfo f : fields) {
                    if (f.isStatic && "[J".equals(f.typeDesc)) hasStaticLongArr = true;
                    if (f.isStatic && "Landroid/graphics/PorterDuffColorFilter;".equals(f.typeDesc)) hasStaticColorFilter = true;
                }
                if (!hasStaticLongArr || !hasStaticColorFilter) return false;
                for (DexScanner.MethodInfo m : methods) {
                    if ("<init>".equals(m.name)
                            && callsUserConfigIsPremium(scanner, desc, m, ucDesc, isPremMethod)) {
                        return true;
                    }
                }
                return false;
            });
        }
        if (qrPanelDesc == null) return;
        ctx.addClass(ClassNames.QR_EMOJI_PANEL, qrPanelDesc);

        String docDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_DOCUMENT);
        String rawDelDesc = DexScanner.javaToDesc(ClassNames.QR_EMOJI_DELEGATE);
        if (MappingContext.hasClass(scanner, rawDelDesc)) {
            for (DexScanner.MethodInfo m : scanner.getMethods(rawDelDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc)
                        && m.paramDescs.length == 2 && "J".equals(m.paramDescs[0])
                        && (docDesc == null || docDesc.equals(m.paramDescs[1]))
                        && callsUserConfigIsPremium(scanner, rawDelDesc, m, ucDesc, isPremMethod)) {
                    ctx.addClass(ClassNames.QR_EMOJI_DELEGATE, rawDelDesc);
                    ctx.addClass(ClassNames.QR_EMOJI_PICK_OWNER, rawDelDesc);
                    ctx.addMethod("QrEmojiPickCallback", "onEmojiPicked", m.name);
                    return;
                }
            }
        }

        String delegateDesc = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(qrPanelDesc)) {
            if (!"<init>".equals(m.name) || m.paramDescs.length < 3) continue;
            for (int i = 1; i + 1 < m.paramDescs.length; i++) {
                if ("I".equals(m.paramDescs[i]) && m.paramDescs[i + 1].startsWith("L")) {
                    delegateDesc = m.paramDescs[i + 1];
                    break;
                }
            }
            if (delegateDesc != null) break;
        }
        if (delegateDesc == null) return;

        for (DexScanner.MethodInfo dm : scanner.getMethods(delegateDesc)) {
            if (!dm.isStatic && "V".equals(dm.returnDesc)
                    && dm.paramDescs.length == 2 && "J".equals(dm.paramDescs[0])
                    && (docDesc == null || docDesc.equals(dm.paramDescs[1]))
                    && callsUserConfigIsPremium(scanner, delegateDesc, dm, ucDesc, isPremMethod)) {
                ctx.addClass(ClassNames.QR_EMOJI_DELEGATE, delegateDesc);
                ctx.addClass(ClassNames.QR_EMOJI_PICK_OWNER, delegateDesc);
                ctx.addMethod("QrEmojiPickCallback", "onEmojiPicked", dm.name);
                return;
            }
        }

        final String targetDelegateDesc = delegateDesc;
        final String[] implMethodHolder = new String[1];
        String implDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (!scanner.isAssignableTo(desc, targetDelegateDesc)) return false;
            for (DexScanner.MethodInfo dm : methods) {
                if (!dm.isStatic && "V".equals(dm.returnDesc)
                        && dm.paramDescs.length == 2 && "J".equals(dm.paramDescs[0])
                        && (docDesc == null || docDesc.equals(dm.paramDescs[1]))
                        && callsUserConfigIsPremium(scanner, desc, dm, ucDesc, isPremMethod)) {
                    implMethodHolder[0] = dm.name;
                    return true;
                }
            }
            return false;
        });
        if (implDesc != null && implMethodHolder[0] != null) {
            ctx.addClass(ClassNames.QR_EMOJI_DELEGATE, implDesc);
            ctx.addClass(ClassNames.QR_EMOJI_PICK_OWNER, implDesc);
            ctx.addMethod("QrEmojiPickCallback", "onEmojiPicked", implMethodHolder[0]);
            return;
        }

        for (DexScanner.MethodInfo pm : scanner.getMethods(qrPanelDesc)) {
            if (!"<init>".equals(pm.name)) continue;
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(qrPanelDesc, pm.name, pm.paramDescs, null)) {
                if (!"<init>".equals(mr.name) || mr.ownerDesc == null
                        || mr.ownerDesc.startsWith("Ljava/") || mr.ownerDesc.startsWith("Landroid/")) {
                    continue;
                }
                for (DexScanner.MethodInfo lm : scanner.getMethods(mr.ownerDesc)) {
                    if (lm.isStatic || !"V".equals(lm.returnDesc) || lm.paramDescs.length != 2) continue;
                    boolean hasIntAndView = ("I".equals(lm.paramDescs[0]) && "Landroid/view/View;".equals(lm.paramDescs[1]))
                            || ("Landroid/view/View;".equals(lm.paramDescs[0]) && "I".equals(lm.paramDescs[1]));
                    if (!hasIntAndView) continue;
                    if (!callsUserConfigIsPremium(scanner, mr.ownerDesc, lm, ucDesc, isPremMethod)) continue;
                    if (!scanner.getReadInstanceFieldsInMethod(mr.ownerDesc, lm.name, lm.paramDescs, delegateDesc).isEmpty()) {
                        ctx.addClass(ClassNames.QR_EMOJI_DELEGATE, delegateDesc);
                        ctx.addClass(ClassNames.QR_EMOJI_PICK_OWNER, mr.ownerDesc);
                        ctx.addMethod("QrEmojiPickCallback", "onEmojiPicked", lm.name);
                        return;
                    }
                }
            }
        }
    }

    private static String findQrOpenLayerMethod(
            DexScanner scanner, String desc, List<DexScanner.MethodInfo> methods,
            String ucDesc, String isPremMethod) {
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "V".equals(m.returnDesc)
                    && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])
                    && "openLayer".equals(m.name)) {
                return m.name;
            }
        }
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"I".equals(m.paramDescs[0])) continue;
            int sz = m.getInsnsSize();
            if (sz < 70 || sz > 220) continue;
            if (callsUserConfigIsPremium(scanner, desc, m, ucDesc, isPremMethod)
                    && callsMethod(scanner, desc, m, "Landroid/widget/OverScroller;", "forceFinished")) {
                return m.name;
            }
        }
        return null;
    }

    private static void resolveChatPromoTargets(
            MappingContext ctx, DexScanner scanner, String ucDesc, String isPremMethod) {
        String caDesc = ctx.resolvedDescOrRaw(ClassNames.CHAT_ACTIVITY);
        if (caDesc == null || !MappingContext.hasClass(scanner, caDesc)) return;

        for (DexScanner.MethodInfo m : scanner.getMethods(caDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                if ("onBecomeFullyHidden".equals(m.name)) {
                    ctx.addMethod("ChatActivity", "onBecomeFullyHidden", m.name);
                    break;
                }
            }
        }

        final String[] onSendHolder = new String[1];
        String rawDelDesc = DexScanner.javaToDesc(ClassNames.CHAT_ACTIVITY_ENTER_VIEW_DELEGATE);
        String delDesc = null;
        if (MappingContext.hasClass(scanner, rawDelDesc)) {
            String sm = findEnterViewOnMessageSend(scanner, rawDelDesc, scanner.getMethods(rawDelDesc), ucDesc, isPremMethod);
            if (sm != null) {
                delDesc = rawDelDesc;
                onSendHolder[0] = sm;
            }
        }
        if (delDesc == null) {
            delDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (!hasInstanceFieldOfType(fields, caDesc)) return false;
                String sm = findEnterViewOnMessageSend(scanner, desc, methods, ucDesc, isPremMethod);
                if (sm != null) {
                    onSendHolder[0] = sm;
                    return true;
                }
                return false;
            });
        }
        if (delDesc != null && onSendHolder[0] != null) {
            ctx.addClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW_DELEGATE, delDesc);
            ctx.addMethod("ChatActivity$ChatActivityEnterViewDelegate", "onMessageSend", onSendHolder[0]);
        }
    }

    private static String findEnterViewOnMessageSend(
            DexScanner scanner, String desc, List<DexScanner.MethodInfo> methods,
            String ucDesc, String isPremMethod) {
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 5) continue;
            if (!"Ljava/lang/CharSequence;".equals(m.paramDescs[0])
                    || !"Z".equals(m.paramDescs[1])
                    || !"I".equals(m.paramDescs[2])
                    || !"I".equals(m.paramDescs[3])
                    || !"J".equals(m.paramDescs[4])) {
                continue;
            }
            if ("onMessageSend".equals(m.name)
                    || callsUserConfigIsPremium(scanner, desc, m, ucDesc, isPremMethod)) {
                return m.name;
            }
        }
        return null;
    }

    private static String findAdapterOnBindCallingPremium(
            DexScanner scanner, String desc, String ucDesc, String isPremMethod) {
        for (DexScanner.MethodInfo m : scanner.getMethods(desc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2) continue;
            if (!"I".equals(m.paramDescs[1]) || !m.paramDescs[0].startsWith("L")) continue;
            if ("onBindViewHolder".equals(m.name)
                    || callsUserConfigIsPremiumOrLocal(scanner, desc, m, ucDesc, isPremMethod)) {
                return m.name;
            }
        }
        return null;
    }

    private static boolean hasInstanceFieldOfType(List<DexScanner.FieldInfo> fields, String typeDesc) {
        if (typeDesc == null) return false;
        for (DexScanner.FieldInfo f : fields) {
            if (!f.isStatic && typeDesc.equals(f.typeDesc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean callsUserConfigIsPremiumOrLocal(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo method,
            String ucDesc, String isPremMethod) {
        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                ownerDesc, method.name, method.paramDescs, ucDesc)) {
            if ((isPremMethod.equals(mr.name) || "isPremiumOrLocal".equals(mr.name))
                    && mr.paramDescs.length == 0 && "Z".equals(mr.returnDesc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean callsUserConfigIsPremium(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo method,
            String ucDesc, String isPremMethod) {
        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                ownerDesc, method.name, method.paramDescs, ucDesc)) {
            if (isPremMethod.equals(mr.name) && mr.paramDescs.length == 0 && "Z".equals(mr.returnDesc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean callsMethod(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo method,
            String targetOwnerDesc, String targetMethodName) {
        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                ownerDesc, method.name, method.paramDescs, targetOwnerDesc)) {
            if (targetMethodName.equals(mr.name)) {
                return true;
            }
        }
        return false;
    }
}
