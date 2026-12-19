package com.magiii.televipnext.telegram.obfuscate.auto.features;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.config.NativeMappingKeys;

import java.util.List;

/**
 * Resolves obfuscated client-native settings classes and config bindings for
 * Nagram family (including Hihigram), Nekogram, Momogram, Cherrygram, Forkgram,
 * Telegraph, Mercurygram, Plus Messenger, iMe, and Nullgram.
 */
public final class ClientNativeSettingsResolver {

    private ClientNativeSettingsResolver() {}

    public static boolean hasNativeSettingsMappings(ClientManager.Client client) {
        if (client == null) {
            return false;
        }
        if (ClientManager.isNagramFamily(client)) {
            return true;
        }
        switch (client) {
            case Nekogram:
            case Momogram:
            case Cherrygram:
            case Telegraph:
            case forkgram:
            case forkgramBeta:
            case ForkgramClassic:
            case Mercurygram:
            case TelegramPlus:
            case iMe:
            case iMeWeb:
            case Nicegram:
            case Nullgram:
                return true;
            default:
                return false;
        }
    }

    public static void resolveClientNativeSettings(MappingContext ctx, DexScanner scanner, String baseFragmentDesc) {
        if (baseFragmentDesc == null) return;
        ClientManager.Client current = ClientManager.getCurrent();
        if (current != null && !hasNativeSettingsMappings(current)) {
            return;
        }

        // 1. Nagram family (tw.nekomimi.nekogram.settings.*)
        if (current == null || ClientManager.isNagramFamily(current)) {
            String nekoPkg = "Ltw/nekomimi/nekogram/settings/";
            String baseNekoXDesc = "Ltw/nekomimi/nekogram/settings/BaseNekoXSettingsActivity;";
            if (!MappingContext.hasClass(scanner, baseNekoXDesc)) {
                DexScanner.ClassPredicate baseNekoPred = (desc, fields, methods) -> {
                    boolean hasHashMap = false;
                    for (DexScanner.FieldInfo f : fields) {
                        if (!f.isStatic && "Ljava/util/HashMap;".equals(f.typeDesc)) {
                            hasHashMap = true;
                            break;
                        }
                    }
                    return hasHashMap && findNekoScrollToRowMethod(scanner, desc, methods) != null;
                };
                baseNekoXDesc = scanner.findClassByPredicate(nekoPkg, baseFragmentDesc, baseNekoPred);
                if (baseNekoXDesc == null) {
                    baseNekoXDesc = scanner.findClassByPredicate(null, baseFragmentDesc, baseNekoPred);
                }
            }
            if (baseNekoXDesc != null) {
                List<DexScanner.MethodInfo> baseMethods = scanner.getMethods(baseNekoXDesc);
                String scrollToRow = null;
                for (DexScanner.MethodInfo m : baseMethods) {
                    if (!m.isStatic && "scrollToRow".equals(m.name) && "V".equals(m.returnDesc)
                            && isStringRunnablePair(m.paramDescs)) {
                        scrollToRow = m.name;
                        break;
                    }
                }
                if (scrollToRow == null) {
                    scrollToRow = scanner.findSingleMethod(baseNekoXDesc, false, "V",
                            "Ljava/lang/String;", "Ljava/lang/Runnable;");
                }
                if (scrollToRow == null) {
                    scrollToRow = scanner.findSingleMethod(baseNekoXDesc, false, "V",
                            "Ljava/lang/Runnable;", "Ljava/lang/String;");
                }
                if (scrollToRow != null) {
                    ctx.addMethod("BaseNekoXSettingsActivity", "scrollToRow", scrollToRow);
                }

                String nekoGeneral = "Ltw/nekomimi/nekogram/settings/NekoGeneralSettingsActivity;";
                if (!MappingContext.hasClass(scanner, nekoGeneral)) {
                    nekoGeneral = MappingContext.findClassByStringsWithFallback(
                            scanner, nekoPkg, baseNekoXDesc, "4.8K -> 4777", "DialogsSettings");
                }
                if (nekoGeneral != null) {
                    ctx.addClass("tw.nekomimi.nekogram.settings.NekoGeneralSettingsActivity", nekoGeneral);
                }

                String nekoChat = "Ltw/nekomimi/nekogram/settings/NekoChatSettingsActivity;";
                if (!MappingContext.hasClass(scanner, nekoChat)) {
                    nekoChat = MappingContext.findClassByStringsWithFallback(
                            scanner, nekoPkg, baseNekoXDesc, "StickerSize", "DoubleTapAction", "MessageMenu");
                }
                if (nekoChat != null) {
                    ctx.addClass("tw.nekomimi.nekogram.settings.NekoChatSettingsActivity", nekoChat);
                }

                String nekoExp = "Ltw/nekomimi/nekogram/settings/NekoExperimentalSettingsActivity;";
                if (!MappingContext.hasClass(scanner, nekoExp)) {
                    nekoExp = MappingContext.findClassByStringsWithFallback(
                            scanner, nekoPkg, baseNekoXDesc, "Experiment", "GhostMode", "SensitiveDisableFiltering");
                }
                if (nekoExp != null) {
                    ctx.addClass("tw.nekomimi.nekogram.settings.NekoExperimentalSettingsActivity", nekoExp);
                }

                String ghostAct = "Ltw/nekomimi/nekogram/settings/GhostModeActivity;";
                if (!MappingContext.hasClass(scanner, ghostAct)) {
                    String cand = MappingContext.findClassByStringsWithFallback(
                            scanner, nekoPkg, null,
                            "sendReadMessagePackets", "sendOnlinePackets", "sendUploadProgress");
                    if (cand != null && scanner.isSubclassOf(cand, baseFragmentDesc)) {
                        ghostAct = cand;
                    } else {
                        ghostAct = null;
                    }
                }
                if (ghostAct != null) {
                    ctx.addClass("tw.nekomimi.nekogram.settings.GhostModeActivity", ghostAct);
                }

                String homeLayout = "Ltw/nekomimi/nekogram/settings/HomeLayoutSettingsActivity;";
                if (!MappingContext.hasClass(scanner, homeLayout)) {
                    homeLayout = MappingContext.findClassByStringsWithFallback(
                            scanner, nekoPkg, baseNekoXDesc,
                            "HomeLayoutBottomVisibility", "HomeLayoutDownloadButton");
                }
                if (homeLayout != null) {
                    ctx.addClass("tw.nekomimi.nekogram.settings.HomeLayoutSettingsActivity", homeLayout);
                }

                String turboAct = "Ltw/nekomimi/nekogram/settings/TurboSettingsActivity;";
                if (!MappingContext.hasClass(scanner, turboAct)) {
                    turboAct = MappingContext.findClassByStringsWithFallback(
                            scanner, nekoPkg, baseNekoXDesc,
                            "HidePinnedMessagesBar", "DownloadSpeedBoost");
                }
                if (turboAct != null) {
                    ctx.addClass("tw.nekomimi.nekogram.settings.TurboSettingsActivity", turboAct);
                }
            }

            String regexFilters = "Ltw/nekomimi/nekogram/filters/RegexFiltersSettingActivity;";
            if (!MappingContext.hasClass(scanner, regexFilters)) {
                regexFilters = findSubclassByStrings(
                        scanner, baseFragmentDesc,
                        "RegexFiltersEnableInChats", "RegexFiltersImport");
            }
            if (regexFilters != null) {
                ctx.addClass("tw.nekomimi.nekogram.filters.RegexFiltersSettingActivity", regexFilters);
            }

            String naConfigDesc = "Lxyz/nextalone/nagram/NaConfig;";
            if (!MappingContext.hasClass(scanner, naConfigDesc)) {
                naConfigDesc = scanner.findClassByStrings(null, null, "ShowHiddenFeature", "DisableStories");
            }
            if (naConfigDesc != null) {
                ctx.addClass("xyz.nextalone.nagram.NaConfig", naConfigDesc);
            }

            resolveNekoConfigItem(ctx, scanner);
        }

        if (current == null || current == ClientManager.Client.Momogram) {
            resolveMomogramNativeConfigs(ctx, scanner);
        }
        if (current == null || current == ClientManager.Client.Cherrygram) {
            resolveCherrygramNativeConfigs(ctx, scanner);
        }
        if (current == null || current == ClientManager.Client.Telegraph) {
            resolveTelegraphNativeConfigs(ctx, scanner, baseFragmentDesc);
        }
        if (current == null || current == ClientManager.Client.Nekogram) {
            resolveNekogramNativeConfigs(ctx, scanner);
        }

        // 4. Forkgram / Forkgram Beta / Forkgram Classic
        if (current == null || ClientManager.isForkgramFamily(current)) {
            String forkSettingsDesc = MappingContext.findClassByStringsWithFallback(
                    scanner, "Lorg/telegram/ui/", baseFragmentDesc,
                    "hideSensitivePhone", "formatWithSeconds", "disableSlideToNextChannel");
            if (forkSettingsDesc != null) {
                ctx.addClass("org.forkgram.messenger.ForkSettingsActivity", forkSettingsDesc);
            }
        }

        if (current == null || current == ClientManager.Client.Mercurygram) {
            resolveMercurygramNativeConfigs(ctx, scanner);
        }
        if (current == null || current == ClientManager.Client.TelegramPlus) {
            resolvePlusNativeConfigs(ctx, scanner, baseFragmentDesc);
        }
        if (current == null || current == ClientManager.Client.iMe || current == ClientManager.Client.iMeWeb) {
            resolveIMeNativeConfigs(ctx, scanner);
        }
        if (current == null || current == ClientManager.Client.Nicegram) {
            resolveNicegramNativeConfigs(ctx, scanner, baseFragmentDesc);
        }
        if (current == null || current == ClientManager.Client.Nullgram) {
            resolveNullgramNativeConfigs(ctx, scanner, baseFragmentDesc);
        }
    }

    private static boolean isStringRunnablePair(String[] paramDescs) {
        if (paramDescs.length != 2) return false;
        return ("Ljava/lang/String;".equals(paramDescs[0]) && "Ljava/lang/Runnable;".equals(paramDescs[1]))
                || ("Ljava/lang/Runnable;".equals(paramDescs[0]) && "Ljava/lang/String;".equals(paramDescs[1]));
    }

    private static String findNekoScrollToRowMethod(
            DexScanner scanner, String classDesc, List<DexScanner.MethodInfo> methods) {
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"V".equals(m.returnDesc) || !isStringRunnablePair(m.paramDescs)) {
                continue;
            }
            boolean callsParseInt = false;
            boolean callsMapGet = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    classDesc, m.name, m.paramDescs, null)) {
                if ("Ljava/lang/Integer;".equals(ref.ownerDesc) && "parseInt".equals(ref.name)) {
                    callsParseInt = true;
                } else if (("Ljava/util/HashMap;".equals(ref.ownerDesc)
                        || "Ljava/util/AbstractMap;".equals(ref.ownerDesc))
                        && "get".equals(ref.name)) {
                    callsMapGet = true;
                }
            }
            if (callsParseInt && callsMapGet) {
                return m.name;
            }
        }
        return null;
    }

    private static void resolveNekoConfigItem(MappingContext ctx, DexScanner scanner) {
        String nekoConfigDesc = "Ltw/nekomimi/nekogram/NekoConfig;";
        if (!MappingContext.hasClass(scanner, nekoConfigDesc)) {
            nekoConfigDesc = scanner.findClassByStrings(null, null, "HidePhone", "NekoConfigMigrate");
        }
        if (nekoConfigDesc == null) return;
        ctx.addClass("tw.nekomimi.nekogram.NekoConfig", nekoConfigDesc);

        resolveConfigItemMethods(ctx, scanner, nekoConfigDesc, "HidePhone");

        resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NAGRAM_SEND_READ_MESSAGE_PACKETS,
                nekoConfigDesc, "sendReadMessagePackets");
        resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NAGRAM_SEND_ONLINE_PACKETS,
                nekoConfigDesc, "sendOnlinePackets");
        resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NAGRAM_SEND_UPLOAD_PROGRESS,
                nekoConfigDesc, "sendUploadProgress");
        resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NAGRAM_SEND_READ_STORY_PACKETS,
                nekoConfigDesc, "sendReadStoryPackets");
        resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NAGRAM_MARK_READ_AFTER_SEND,
                nekoConfigDesc, "markReadAfterSend");
    }

    private static void resolveMomogramNativeConfigs(MappingContext ctx, DexScanner scanner) {
        String momoConfigDesc = "Lmoe/hx030/momogram/MomoConfig;";
        if (!MappingContext.hasClass(scanner, momoConfigDesc)) {
            return;
        }
        if (!resolveConfigItemMethods(ctx, scanner, momoConfigDesc, "HidePhone")) {
            resolveConfigItemMethods(ctx, scanner, momoConfigDesc, "DisableStories");
        }
    }

    private static boolean resolveConfigItemMethods(
            MappingContext ctx, DexScanner scanner, String configClassDesc, String anchorKey) {
        DexScanner.FieldInfo itemField = scanner.findStaticFieldWrittenAfterString(
                configClassDesc, "<clinit>", new String[0],
                anchorKey, configClassDesc, null, 12);
        if (itemField == null || itemField.typeDesc == null || !itemField.typeDesc.startsWith("L")) {
            return false;
        }
        String configItemDesc = itemField.typeDesc;

        String boolMethod = null;
        String uniqueBool = null;
        boolean multipleBool = false;
        String setBoolMethod = null;
        String uniqueVoidBool = null;
        boolean multipleVoidBool = false;
        String intMethod = null;
        String uniqueInt = null;
        boolean multipleInt = false;
        String setIntMethod = null;
        String uniqueVoidInt = null;
        boolean multipleVoidInt = false;

        for (DexScanner.MethodInfo m : scanner.getMethods(configItemDesc)) {
            if (m.isStatic) continue;
            if ("Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                if ("Bool".equals(m.name)) {
                    boolMethod = m.name;
                } else if (scanner.getWrittenFieldsInMethod(
                        configItemDesc, m.name, m.paramDescs, configItemDesc).isEmpty()) {
                    boolean callsBooleanValue = false;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            configItemDesc, m.name, m.paramDescs, "Ljava/lang/Boolean;")) {
                        if ("booleanValue".equals(ref.name)) {
                            callsBooleanValue = true;
                            break;
                        }
                    }
                    if (callsBooleanValue) {
                        if (uniqueBool == null) {
                            uniqueBool = m.name;
                        } else if (!uniqueBool.equals(m.name)) {
                            multipleBool = true;
                        }
                    }
                }
            } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])) {
                if ("setConfigBool".equals(m.name)) {
                    setBoolMethod = m.name;
                } else {
                    if (uniqueVoidBool == null) {
                        uniqueVoidBool = m.name;
                    } else if (!uniqueVoidBool.equals(m.name)) {
                        multipleVoidBool = true;
                    }
                }
            } else if ("I".equals(m.returnDesc) && m.paramDescs.length == 0) {
                if ("Int".equals(m.name)) {
                    intMethod = m.name;
                } else if (scanner.getWrittenFieldsInMethod(
                        configItemDesc, m.name, m.paramDescs, configItemDesc).isEmpty()) {
                    boolean callsIntValue = false;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            configItemDesc, m.name, m.paramDescs, "Ljava/lang/Integer;")) {
                        if ("intValue".equals(ref.name)) {
                            callsIntValue = true;
                            break;
                        }
                    }
                    if (callsIntValue) {
                        if (uniqueInt == null) {
                            uniqueInt = m.name;
                        } else if (!uniqueInt.equals(m.name)) {
                            multipleInt = true;
                        }
                    }
                }
            } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                if ("setConfigInt".equals(m.name)) {
                    setIntMethod = m.name;
                } else {
                    if (uniqueVoidInt == null) {
                        uniqueVoidInt = m.name;
                    } else if (!uniqueVoidInt.equals(m.name)) {
                        multipleVoidInt = true;
                    }
                }
            }
        }
        if (boolMethod == null && !multipleBool) {
            boolMethod = uniqueBool;
        }
        if (setBoolMethod == null && !multipleVoidBool) {
            setBoolMethod = uniqueVoidBool;
        }
        if (intMethod == null && !multipleInt) {
            intMethod = uniqueInt;
        }
        if (setIntMethod == null && !multipleVoidInt) {
            setIntMethod = uniqueVoidInt;
        }
        if (boolMethod != null) {
            ctx.addMethod(NativeMappingKeys.NEKO_CONFIG_ITEM, "Bool", boolMethod);
        }
        if (setBoolMethod != null) {
            ctx.addMethod(NativeMappingKeys.NEKO_CONFIG_ITEM, "setConfigBool", setBoolMethod);
        }
        if (intMethod != null) {
            ctx.addMethod(NativeMappingKeys.NEKO_CONFIG_ITEM, "Int", intMethod);
        }
        if (setIntMethod != null) {
            ctx.addMethod(NativeMappingKeys.NEKO_CONFIG_ITEM, "setConfigInt", setIntMethod);
        }
        return boolMethod != null || setBoolMethod != null || intMethod != null || setIntMethod != null;
    }

    private static void resolveCherrygramNativeConfigs(MappingContext ctx, DexScanner scanner) {
        if (!MappingContext.hasClass(scanner,
                "Luz/unnarsx/cherrygram/preferences/MessagesAndProfilesPreferencesEntry;")) {
            return;
        }
        resolveCherrygramBoolDelegate(
                ctx, scanner, NativeMappingKeys.CG_HIDE_PHONE,
                "CP_ProfileHidePhoneNumber", "getProfileHidePhoneNumber()Z");
        resolveCherrygramBoolDelegate(
                ctx, scanner, NativeMappingKeys.CG_SHOW_ID_DC,
                "AP_ShowID_DC_new", "getShowIDDC()Z");
        resolveCherrygramBoolDelegate(
                ctx, scanner, NativeMappingKeys.CG_HIDE_STORIES,
                "CP_HideStories", "getHideStories()Z");
        resolveCherrygramBoolDelegate(
                ctx, scanner, NativeMappingKeys.CG_DISABLE_SWIPE_TO_NEXT,
                "CP_DisableSwipeToNext", "getDisableSwipeToNext()Z");
    }

    private static void resolveTelegraphNativeConfigs(
            MappingContext ctx, DexScanner scanner, String baseFragmentDesc) {
        resolveTelegraphSettingsActivity(
                ctx, scanner, baseFragmentDesc,
                "org.telegram.ui.TelegraphSettingsGeneralActivity",
                "boostDownloadSpeedSelectorRow", "scratchNumberRow",
                "boost_upload_speed", "scratch_number");
        resolveTelegraphSettingsActivity(
                ctx, scanner, baseFragmentDesc,
                "org.telegram.ui.TelegraphSettingsDialogsActivity",
                "activeDownloadsButtonRow", "showStoriesRow",
                "main_page_show_downloads", "main_page_show_stories");
        resolveTelegraphSettingsActivity(
                ctx, scanner, baseFragmentDesc,
                "org.telegram.ui.TelegraphSettingsChatActivity",
                "showShortMemberRow", "jumpToNextChannelRow",
                "show_short_member", "chat_jump_next_channel");

        String tgCfgDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", null, "scratch_number", "boost_upload_speed");
        if (tgCfgDesc == null) return;
        resolveStaticBoolCacheOrWrapper(ctx, scanner, NativeMappingKeys.TG_SCRATCH_NUMBER,
                tgCfgDesc, "scratch_number");
        resolveStaticBoolCacheOrWrapper(ctx, scanner, NativeMappingKeys.TG_BOOST_UPLOAD_SPEED,
                tgCfgDesc, "boost_upload_speed");
        resolveStaticBoolCacheOrWrapper(ctx, scanner, NativeMappingKeys.TG_MAIN_PAGE_SHOW_DOWNLOADS,
                tgCfgDesc, "main_page_show_downloads");
        resolveStaticBoolCacheOrWrapper(ctx, scanner, NativeMappingKeys.TG_MAIN_PAGE_SHOW_STORIES,
                tgCfgDesc, "main_page_show_stories");
        resolveStaticBoolCacheOrWrapper(ctx, scanner, NativeMappingKeys.TG_SHOW_SHORT_MEMBER,
                tgCfgDesc, "show_short_member");
        resolveStaticBoolCacheOrWrapper(ctx, scanner, NativeMappingKeys.TG_JUMP_NEXT_CHANNEL,
                tgCfgDesc, "chat_jump_next_channel");
    }

    private static void resolveTelegraphSettingsActivity(
            MappingContext ctx,
            DexScanner scanner,
            String baseFragmentDesc,
            String logicalName,
            String rowFieldA,
            String rowFieldB,
            String prefA,
            String prefB) {
        String rawDesc = "L" + logicalName.replace('.', '/') + ";";
        if (MappingContext.hasClass(scanner, rawDesc)) {
            ctx.addClass(logicalName, rawDesc);
            return;
        }
        String found = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/ui/", baseFragmentDesc, prefA, prefB);
        if (found == null) {
            found = scanner.findClassByPredicate("Lorg/telegram/ui/", baseFragmentDesc, (desc, fields, methods) -> {
                boolean hasA = false;
                boolean hasB = false;
                for (DexScanner.FieldInfo f : fields) {
                    if (f.isStatic || !"I".equals(f.typeDesc)) continue;
                    if (rowFieldA.equals(f.name)) hasA = true;
                    else if (rowFieldB.equals(f.name)) hasB = true;
                }
                return hasA && hasB;
            });
        }
        if (found != null) {
            ctx.addClass(logicalName, found);
        }
    }

    private static void resolveStaticBoolCacheOrWrapper(
            MappingContext ctx,
            DexScanner scanner,
            String mappingKey,
            String cfgDesc,
            String prefKey) {
        resolveStaticBoolCache(ctx, scanner, mappingKey, cfgDesc, prefKey);
        if (ctx.classMap.containsKey(mappingKey)) {
            return;
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(cfgDesc)) {
            if (!m.usesString(prefKey)) continue;
            DexScanner.FieldInfo fi = scanner.findStaticFieldWrittenAfterString(
                    cfgDesc, m.name, m.paramDescs, prefKey, cfgDesc, null, 12);
            if (fi == null || fi.typeDesc == null || !fi.typeDesc.startsWith("L")) continue;

            String getter = null;
            boolean multiGetter = false;
            String setter = null;
            boolean multiSetter = false;
            for (DexScanner.MethodInfo wm : scanner.getMethods(fi.typeDesc)) {
                if (wm.isStatic) continue;
                if ("Z".equals(wm.returnDesc) && wm.paramDescs.length == 0) {
                    if (getter == null) getter = wm.name;
                    else if (!getter.equals(wm.name)) multiGetter = true;
                } else if ("V".equals(wm.returnDesc) && wm.paramDescs.length == 1
                        && "Z".equals(wm.paramDescs[0])) {
                    if (setter == null) setter = wm.name;
                    else if (!setter.equals(wm.name)) multiSetter = true;
                }
            }
            if (!multiGetter && getter != null && !multiSetter && setter != null) {
                ctx.addClass(mappingKey, cfgDesc);
                ctx.addField(mappingKey, "field", fi.name);
                ctx.addClass(NativeMappingKeys.TG_BOOL_WRAPPER, fi.typeDesc);
                ctx.addMethod(NativeMappingKeys.TG_BOOL_WRAPPER, "get", getter);
                ctx.addMethod(NativeMappingKeys.TG_BOOL_WRAPPER, "set", setter);
                return;
            }
        }
    }

    private static void resolveNekogramNativeConfigs(MappingContext ctx, DexScanner scanner) {
        String baseNekoDesc = "Ltw/nekomimi/nekogram/settings/BaseNekoSettingsActivity;";
        if (!MappingContext.hasClass(scanner, baseNekoDesc)) {
            return;
        }
        String nekoScroll = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(baseNekoDesc)) {
            if (!m.isStatic && "scrollToRow".equals(m.name) && "V".equals(m.returnDesc)
                    && m.paramDescs.length == 2 && "Ljava/lang/String;".equals(m.paramDescs[0])) {
                nekoScroll = m.name;
                break;
            }
        }
        if (nekoScroll == null) {
            String unique = null;
            boolean ambiguous = false;
            for (DexScanner.MethodInfo m : scanner.getMethods(baseNekoDesc)) {
                if (m.isStatic || m.name.startsWith("<") || m.name.startsWith("lambda$")) continue;
                if ("V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && "Ljava/lang/String;".equals(m.paramDescs[0])) {
                    if (unique != null && !unique.equals(m.name)) {
                        ambiguous = true;
                        break;
                    }
                    unique = m.name;
                }
            }
            if (!ambiguous) {
                nekoScroll = unique;
            }
        }
        if (nekoScroll != null) {
            ctx.addMethod("BaseNekoSettingsActivity", "scrollToRow", nekoScroll);
        }

        String nekoCfgDesc = scanner.findClassByStrings(
                null, null, "nekoconfig", "hideStories", "disableNumberRounding");
        if (nekoCfgDesc != null) {
            resolveStaticIntCache(ctx, scanner, NativeMappingKeys.NEKO_ID_TYPE,
                    nekoCfgDesc, "idType");
            resolveStaticIntCache(ctx, scanner, NativeMappingKeys.NEKO_DOWNLOAD_SPEED_BOOST,
                    nekoCfgDesc, "downloadSpeedBoost2");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NEKO_DISABLE_NUMBER_ROUNDING,
                    nekoCfgDesc, "disableNumberRounding");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NEKO_HIDE_STORIES,
                    nekoCfgDesc, "hideStories");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NEKO_HIDE_BOTTOM_NAV,
                    nekoCfgDesc, "hideBottomNavigationBar");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NEKO_PREDICTIVE_BACK,
                    nekoCfgDesc, "predictiveBackAnimation");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NEKO_IGNORE_CONTENT_RESTRICTION,
                    nekoCfgDesc, "ignoreContentRestriction");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NEKO_DISABLE_JUMP_TO_NEXT_CHANNEL,
                    nekoCfgDesc, "disableJumpToNextChannel");
        }
    }

    private static void resolveMercurygramNativeConfigs(
            MappingContext ctx, DexScanner scanner) {
        String mercuryMainDesc = "Lit/belloworld/mercurygram/ui/MercurygramSettingsActivity;";
        if (!MappingContext.hasClass(scanner, mercuryMainDesc)) {
            return;
        }
        String universalFragDesc = scanner.getSuperClass(mercuryMainDesc);
        String mercuryDebugDesc = null;
        if (universalFragDesc != null && !"Ljava/lang/Object;".equals(universalFragDesc)) {
            mercuryDebugDesc = MappingContext.findClassByStringsWithFallback(
                    scanner, "Lorg/telegram/ui/", universalFragDesc,
                    "Remove Ads & Proxy Sponsor", "Disable Secure Flags", "Make Memory Dump");
        }
        if (mercuryDebugDesc != null) {
            ctx.addClass("it.belloworld.mercurygram.DebugSettingsActivity", mercuryDebugDesc);
        }

        String mgCfgDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", null, "mg_disableAutoUpdate", "mg_removeAdsAndProxySponsor");
        if (mgCfgDesc != null) {
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.MG_DISABLE_AUTO_UPDATE,
                    mgCfgDesc, "mg_disableAutoUpdate");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.MG_REMOVE_ADS_AND_PROXY_SPONSOR,
                    mgCfgDesc, "mg_removeAdsAndProxySponsor");
        }
    }

    private static void resolveIMeNativeConfigs(MappingContext ctx, DexScanner scanner) {
        String accDesc = "Lorg/telegram/messenger/AccountInstance;";
        if (!MappingContext.hasClass(scanner, accDesc)) {
            return;
        }
        if (MappingContext.hasMethodNamed(scanner, accDesc, "getProfileManager")
                && MappingContext.hasMethodNamed(scanner, accDesc, "getProfileSettings")) {
            return;
        }
        String enumDesc = scanner.findClassByStrings("Lcom/iMe/", null, "DISABLED", "TELEGRAM_API");
        if (enumDesc == null) {
            enumDesc = scanner.findClassByStrings("Lcom/iMe/", null, "DISABLED", "BOT_API");
        }
        if (enumDesc == null) return;

        final String idTypeDesc = enumDesc;
        String psDesc = scanner.findClassByPredicate("Lcom/iMe/", (d, fs, ms) -> {
            for (DexScanner.FieldInfo f : fs) {
                if (!f.isStatic && idTypeDesc.equals(f.typeDesc)) {
                    return true;
                }
            }
            return false;
        });
        if (psDesc == null) return;

        final String profileSettingsDesc = psDesc;
        String pmDesc = scanner.findClassByPredicate("Lcom/iMe/fork/manager/", (d, fs, ms) -> {
            for (DexScanner.MethodInfo m : ms) {
                if (profileSettingsDesc.equals(m.returnDesc)) return true;
                for (String p : m.paramDescs) {
                    if (profileSettingsDesc.equals(p)) return true;
                }
            }
            for (DexScanner.MethodInfo m : ms) {
                if (m.codeOff != 0 && !scanner.getCalledMethodsInMethod(d, m.name, m.paramDescs, profileSettingsDesc).isEmpty()) {
                    return true;
                }
            }
            return false;
        });
        if (pmDesc == null) return;

        String fcDesc = null;
        String accFcMethod = null;
        String fcPmMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(accDesc)) {
            if (m.isStatic || m.paramDescs.length != 0 || m.returnDesc == null
                    || !m.returnDesc.startsWith("Lcom/iMe/fork/controller/")) {
                continue;
            }
            String uniquePm = null;
            boolean ambiguous = false;
            for (DexScanner.MethodInfo fm : scanner.getMethods(m.returnDesc)) {
                if (!fm.isStatic && fm.paramDescs.length == 0 && pmDesc.equals(fm.returnDesc)) {
                    if (uniquePm != null) {
                        ambiguous = true;
                        break;
                    }
                    uniquePm = fm.name;
                }
            }
            if (!ambiguous && uniquePm != null) {
                fcDesc = m.returnDesc;
                accFcMethod = m.name;
                fcPmMethod = uniquePm;
                break;
            }
        }
        if (fcDesc == null) return;

        String pmGetSettingsMethod = null;
        for (String cur = pmDesc; cur != null && cur.startsWith("Lcom/iMe/") && pmGetSettingsMethod == null;
                cur = scanner.getSuperClass(cur)) {
            for (DexScanner.MethodInfo m : scanner.getMethods(cur)) {
                if (m.isStatic || m.paramDescs.length != 0 || m.returnDesc == null) continue;
                if (!psDesc.equals(m.returnDesc)
                        && !m.returnDesc.startsWith("Lcom/iMe/fork/model/settings/")
                        && !scanner.isSubclassOf(psDesc, m.returnDesc)) {
                    continue;
                }
                boolean readsField = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(cur, m.name, m.paramDescs, cur)) {
                    if (m.returnDesc.equals(rf.typeDesc)) {
                        readsField = true;
                        break;
                    }
                }
                if (!readsField) continue;
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(cur, m.name, m.paramDescs, cur)) {
                    if (m.returnDesc.equals(wf.typeDesc)) {
                        pmGetSettingsMethod = m.name;
                        break;
                    }
                }
                if (pmGetSettingsMethod != null) break;
            }
        }
        if (pmGetSettingsMethod == null) return;

        ctx.addClass(NativeMappingKeys.IME_FORK_CONTROLLER, fcDesc);
        ctx.addMethod(NativeMappingKeys.IME_FORK_CONTROLLER, "fromAccount", accFcMethod);
        ctx.addMethod(NativeMappingKeys.IME_FORK_CONTROLLER, "profileManager", fcPmMethod);
        ctx.addClass(NativeMappingKeys.IME_PROFILE_MANAGER, pmDesc);
        ctx.addMethod(NativeMappingKeys.IME_PROFILE_MANAGER, "getSettings", pmGetSettingsMethod);
    }

    private static void resolvePlusNativeConfigs(
            MappingContext ctx, DexScanner scanner, String baseFragmentDesc) {
        String plusCfgDesc = scanner.findClassByStrings(
                null, null, "plusconfig", "showIdInProfile");
        if (plusCfgDesc != null) {
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.PLUS_SHOW_ID_IN_PROFILE,
                    plusCfgDesc, "showIdInProfile");
        }
        String plusSettingsDesc = scanner.findClassByStrings(
                null, baseFragmentDesc, "showIdInProfile", "plusShowPrefix");
        if (plusSettingsDesc != null) {
            ctx.addClass("org.telegram.plus.PlusSettingsActivity", plusSettingsDesc);
        }
    }

    private static void resolveNicegramNativeConfigs(
            MappingContext ctx, DexScanner scanner, String baseFragmentDesc) {
        String ngSettingsDesc = "Lapp/nicegram/NicegramSettingsActivity;";
        if (!MappingContext.hasClass(scanner, ngSettingsDesc)) {
            ngSettingsDesc = scanner.findClassByStrings(
                    null, baseFragmentDesc,
                    "HidePhoneNumber", "ShowProfileId", "ShowRegistrationDate");
        }
        if (ngSettingsDesc != null) {
            ctx.addClass("app.nicegram.NicegramSettingsActivity", ngSettingsDesc);
        }
    }

    private static void resolveNullgramNativeConfigs(
            MappingContext ctx, DexScanner scanner, String baseFragmentDesc) {
        String generalDesc = "Ltop/qwq2333/nullgram/activity/GeneralSettingActivity;";
        if (!MappingContext.hasClass(scanner, generalDesc)) {
            generalDesc = findSubclassByStrings(
                    scanner, baseFragmentDesc, "hidePhone", "showExactNumber", "hideStories");
        }
        if (generalDesc != null) {
            ctx.addClass("top.qwq2333.nullgram.activity.GeneralSettingActivity", generalDesc);
        }

        String chatDesc = "Ltop/qwq2333/nullgram/activity/ChatSettingActivity;";
        if (!MappingContext.hasClass(scanner, chatDesc)) {
            chatDesc = findSubclassByStrings(
                    scanner, baseFragmentDesc,
                    "allowScreenshotOnNoForwardChat", "showMessageID", "disableJumpToNextChannel");
        }
        if (chatDesc != null) {
            ctx.addClass("top.qwq2333.nullgram.activity.ChatSettingActivity", chatDesc);
        }

        String expDesc = "Ltop/qwq2333/nullgram/activity/ExperimentSettingActivity;";
        if (!MappingContext.hasClass(scanner, expDesc)) {
            expDesc = findSubclassByStrings(
                    scanner, baseFragmentDesc,
                    "blockSponsorAds", "disableSendTyping", "modifyDownloadSpeed");
        }
        if (expDesc != null) {
            ctx.addClass("top.qwq2333.nullgram.activity.ExperimentSettingActivity", expDesc);
        }

        String cfgDesc = "Ltop/qwq2333/gen/Config;";
        if (!MappingContext.hasClass(scanner, cfgDesc)) {
            cfgDesc = scanner.findClassByStrings(
                    null, null, "hidePhone", "blockSponsorMessages", "modifyDownloadSpeed");
        }
        if (cfgDesc != null) {
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_HIDE_STORIES,
                    cfgDesc, "hideStories");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_STORY_STEALTH_MODE,
                    cfgDesc, "storyStealthMode");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_DISABLE_SEND_TYPING,
                    cfgDesc, "disableSendTyping");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_BLOCK_SPONSOR_ADS,
                    cfgDesc, "blockSponsorMessages");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_HIDE_PROXY_SPONSOR,
                    cfgDesc, "hideProxySponsorChannel");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_SHOW_MESSAGE_ID,
                    cfgDesc, "showMessageID");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_DATE_OF_FORWARDED_MSG,
                    cfgDesc, "dateOfForwardedMsg");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_SHOW_EXACT_NUMBER,
                    cfgDesc, "showExactNumber");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_ALWAYS_SHOW_DOWNLOAD_ICON,
                    cfgDesc, "alwaysShowDownloadIcon");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_DISABLE_JUMP_TO_NEXT,
                    cfgDesc, "disableJumpToNextChannel");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_DISPLAY_SPOILER_DIRECTLY,
                    cfgDesc, "displaySpoilerMsgDirectly");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_DISABLE_VIBRATION,
                    cfgDesc, "disableVibration");
            resolveStaticBoolCache(ctx, scanner, NativeMappingKeys.NULLGRAM_SHOW_HIDDEN_SETTINGS,
                    cfgDesc, "showHiddenSettings");
        }
    }

    private static String findSubclassByStrings(
            DexScanner scanner, String superDesc, String... requiredStrings) {
        if (requiredStrings == null || requiredStrings.length == 0) return null;
        return scanner.findClassByPredicate(null, (d, fs, ms) -> {
            if (superDesc != null && !scanner.isSubclassOf(d, superDesc)) {
                return false;
            }
            for (String req : requiredStrings) {
                boolean found = false;
                for (DexScanner.MethodInfo m : ms) {
                    if (m.usesString(req)) {
                        found = true;
                        break;
                    }
                }
                if (!found) return false;
            }
            return true;
        });
    }

    private static void resolveCherrygramBoolDelegate(
            MappingContext ctx,
            DexScanner scanner,
            String mappingKey,
            String prefKey,
            String getterHint) {
        String cfgDesc = scanner.findClassByStrings(null, null, prefKey, getterHint);
        if (cfgDesc == null) return;

        DexScanner.FieldInfo delegateField = scanner.findStaticFieldWrittenAfterString(
                cfgDesc, "<clinit>", new String[0], prefKey, cfgDesc, null, 12);
        if (delegateField == null) return;

        String exactGetterName = (getterHint != null && getterHint.endsWith("()Z"))
                ? getterHint.substring(0, getterHint.length() - 3)
                : null;
        String exactGetter = null;
        String uniqueGetter = null;
        boolean ambiguousGetter = false;
        String uniqueSetter = null;
        boolean ambiguousSetter = false;

        for (DexScanner.MethodInfo m : scanner.getMethods(cfgDesc)) {
            if (m.isStatic) continue;
            boolean readsDelegate = false;
            for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                    cfgDesc, m.name, m.paramDescs, cfgDesc)) {
                if (delegateField.name.equals(rf.name)) {
                    readsDelegate = true;
                    break;
                }
            }
            if (!readsDelegate) continue;
            if ("Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                if (exactGetterName != null && exactGetterName.equals(m.name)) {
                    exactGetter = m.name;
                }
                if (uniqueGetter == null) {
                    uniqueGetter = m.name;
                } else if (!uniqueGetter.equals(m.name)) {
                    ambiguousGetter = true;
                }
            } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])) {
                if (uniqueSetter == null) {
                    uniqueSetter = m.name;
                } else if (!uniqueSetter.equals(m.name)) {
                    ambiguousSetter = true;
                }
            }
        }
        String getter = exactGetter != null ? exactGetter : (ambiguousGetter ? null : uniqueGetter);
        String setter = ambiguousSetter ? null : uniqueSetter;
        if (getter != null && setter != null) {
            ctx.addClass(mappingKey, cfgDesc);
            ctx.addMethod(mappingKey, "get", getter);
            ctx.addMethod(mappingKey, "set", setter);
        }
    }

    private static void resolveStaticBoolCache(
            MappingContext ctx,
            DexScanner scanner,
            String mappingKey,
            String cfgDesc,
            String prefKey) {
        resolveStaticCache(ctx, scanner, mappingKey, cfgDesc, prefKey, "Z");
    }

    private static void resolveStaticIntCache(
            MappingContext ctx,
            DexScanner scanner,
            String mappingKey,
            String cfgDesc,
            String prefKey) {
        resolveStaticCache(ctx, scanner, mappingKey, cfgDesc, prefKey, "I");
    }

    private static void resolveStaticCache(
            MappingContext ctx,
            DexScanner scanner,
            String mappingKey,
            String cfgDesc,
            String prefKey,
            String fieldTypeDesc) {
        if (cfgDesc == null) return;
        for (DexScanner.MethodInfo m : scanner.getMethods(cfgDesc)) {
            if (!m.usesString(prefKey)) continue;
            DexScanner.FieldInfo fi = scanner.findStaticFieldWrittenAfterString(
                    cfgDesc, m.name, m.paramDescs, prefKey, cfgDesc, fieldTypeDesc, 8);
            if (fi != null) {
                ctx.addClass(mappingKey, cfgDesc);
                ctx.addField(mappingKey, "field", fi.name);
                return;
            }
        }
    }

}
