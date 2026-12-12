package com.magiii.televipnext.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves SharedConfig, NoForwards, TranslateController, Logging, VoIPHelper, DispatchQueue, and MessagesStorage mappings.
 */
final class CorePrivacyAndStorageMappingResolver {

    private CorePrivacyAndStorageMappingResolver() {}

    static void resolveSharedConfigUpdate(
            MappingContext ctx, DexScanner scanner, String sharedConfigDesc, String launchActDesc) {
        String tlAppUpdateDesc = ctx.resolvedDescOrRaw(ClassNames.TL_HELP_APP_UPDATE);
        String appUpdateField = scanner.findSingleField(sharedConfigDesc, true, tlAppUpdateDesc);
        if (appUpdateField != null) {
            ctx.addField("SharedConfig", "pendingAppUpdate", appUpdateField);
        }

        String setVer = null;
        if (MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "setNewAppVersionAvailable")) {
            setVer = "setNewAppVersionAvailable";
        }
        if (setVer == null) {
            setVer = scanner.findSingleMethod(sharedConfigDesc, true, "Z", tlAppUpdateDesc);
        }
        if (setVer == null) {
            setVer = scanner.findSingleMethod(sharedConfigDesc, true, "Z", tlAppUpdateDesc, "Z");
        }
        if (setVer == null && appUpdateField != null) {
            DexScanner.MethodInfo bestVoidSetter = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                if (!m.isStatic || !"V".equals(m.returnDesc)
                        || m.paramDescs.length != 1 || !tlAppUpdateDesc.equals(m.paramDescs[0])) {
                    continue;
                }
                for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(
                        sharedConfigDesc, m.name, m.paramDescs, sharedConfigDesc)) {
                    if (appUpdateField.equals(wf.name)) {
                        if (bestVoidSetter == null || m.getInsnsSize() < bestVoidSetter.getInsnsSize()) {
                            bestVoidSetter = m;
                        }
                        break;
                    }
                }
            }
            if (bestVoidSetter != null) {
                setVer = bestVoidSetter.name;
            }
        }
        if (setVer != null) {
            ctx.addMethod("SharedConfig", "setNewAppVersionAvailable", setVer);
        }

        if (MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "isAppUpdateAvailable")) {
            ctx.addMethod("SharedConfig", "isAppUpdateAvailable", "isAppUpdateAvailable");
        } else if (appUpdateField != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(sharedConfigDesc, m.name, new String[0], sharedConfigDesc)) {
                    if (appUpdateField.equals(rf.name)) {
                        ctx.addMethod("SharedConfig", "isAppUpdateAvailable", m.name);
                        break;
                    }
                }
            }
        }

        resolveAppUpdateHooks(ctx, scanner, launchActDesc, tlAppUpdateDesc);
    }

    static void resolveSharedConfigProxy(
            MappingContext ctx, DexScanner scanner, String sharedConfigDesc) {
        String proxyInfoDesc = null;
        String addProxyMethod = null;
        String proxyListField = null;
        String currentProxyField = null;

        if (MappingContext.hasClass(scanner, "Lorg/telegram/messenger/SharedConfig$ProxyInfo;")) {
            proxyInfoDesc = "Lorg/telegram/messenger/SharedConfig$ProxyInfo;";
        }

        // Locate SharedConfig.addProxy(ProxyInfo) -> ProxyInfo via unique static T -> T signature
        for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
            if (!m.isStatic || m.paramDescs.length != 1) continue;
            String argDesc = m.paramDescs[0];
            if (!argDesc.equals(m.returnDesc) || !argDesc.startsWith("L")) continue;
            if (argDesc.startsWith("Ljava/") || argDesc.startsWith("Landroid/")) continue;
            if (proxyInfoDesc != null && !proxyInfoDesc.equals(argDesc)) continue;

            String curField = scanner.findSingleField(sharedConfigDesc, true, argDesc);
            if (curField == null) continue;

            String listField = null;
            for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                    sharedConfigDesc, m.name, m.paramDescs, sharedConfigDesc)) {
                if ("Ljava/util/ArrayList;".equals(rf.typeDesc)
                        || "Ljava/util/concurrent/CopyOnWriteArrayList;".equals(rf.typeDesc)) {
                    listField = rf.name;
                    break;
                }
            }
            if (listField == null && !"addProxy".equals(m.name)) continue;

            proxyInfoDesc = argDesc;
            addProxyMethod = m.name;
            currentProxyField = curField;
            proxyListField = listField;
            if ("addProxy".equals(m.name)) break;
        }

        if (proxyInfoDesc == null) return;
        ctx.addClass(ClassNames.PROXY_INFO, proxyInfoDesc);

        if (addProxyMethod != null) {
            ctx.addMethod("SharedConfig", "addProxy", addProxyMethod);
        }
        if (proxyListField == null && MappingContext.hasFieldNamed(scanner, sharedConfigDesc, "proxyList")) {
            proxyListField = "proxyList";
        }
        if (proxyListField != null) {
            ctx.addField("SharedConfig", "proxyList", proxyListField);
        }
        if (currentProxyField == null && MappingContext.hasFieldNamed(scanner, sharedConfigDesc, "currentProxy")) {
            currentProxyField = "currentProxy";
        }
        if (currentProxyField != null) {
            ctx.addField("SharedConfig", "currentProxy", currentProxyField);
        }

        // Locate SharedConfig.deleteProxy(ProxyInfo) -> void
        String deleteProxyMethod = null;
        if (MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "deleteProxy")) {
            deleteProxyMethod = "deleteProxy";
        } else {
            deleteProxyMethod = scanner.findSingleMethod(sharedConfigDesc, true, "V", proxyInfoDesc);
        }
        if (deleteProxyMethod != null) {
            ctx.addMethod("SharedConfig", "deleteProxy", deleteProxyMethod);
        }

        // Resolve ProxyInfo#checking, available, availableCheckTime
        String availableField = MappingContext.hasFieldNamed(scanner, proxyInfoDesc, "available") ? "available" : null;
        String checkingField = MappingContext.hasFieldNamed(scanner, proxyInfoDesc, "checking") ? "checking" : null;
        String checkTimeField = MappingContext.hasFieldNamed(scanner, proxyInfoDesc, "availableCheckTime")
                ? "availableCheckTime" : null;

        if (availableField == null || checkingField == null || checkTimeField == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(proxyInfoDesc)) {
                if (!m.isStatic || !proxyInfoDesc.equals(m.returnDesc)
                        || m.paramDescs.length != 2 || !"I".equals(m.paramDescs[0])) {
                    continue;
                }
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        proxyInfoDesc, m.name, m.paramDescs, proxyInfoDesc)) {
                    if (availableField == null && "Z".equals(wf.typeDesc)) {
                        availableField = wf.name;
                    } else if (checkTimeField == null && "J".equals(wf.typeDesc)) {
                        checkTimeField = wf.name;
                    }
                }
                if (availableField != null) break;
            }
            if (checkingField == null && availableField != null) {
                for (DexScanner.FieldInfo f : scanner.getFields(proxyInfoDesc)) {
                    if (!f.isStatic && "Z".equals(f.typeDesc) && !availableField.equals(f.name)) {
                        checkingField = f.name;
                        break;
                    }
                }
            }
        }
        if (availableField != null) ctx.addField("ProxyInfo", "available", availableField);
        if (checkingField != null) ctx.addField("ProxyInfo", "checking", checkingField);
        if (checkTimeField != null) ctx.addField("ProxyInfo", "availableCheckTime", checkTimeField);

        // Telegram 13.4+ wraps address/port/secret inside a ProxyData value object parsed from Uri
        for (DexScanner.MethodInfo m : scanner.getMethods(proxyInfoDesc)) {
            if (!"<init>".equals(m.name) || m.paramDescs.length != 1) continue;
            String candidateDataDesc = m.paramDescs[0];
            if (!candidateDataDesc.startsWith("L")
                    || candidateDataDesc.startsWith("Ljava/")
                    || candidateDataDesc.startsWith("Landroid/")) {
                continue;
            }
            String parseUriMethod = scanner.findSingleMethod(
                    candidateDataDesc, true, candidateDataDesc, "Landroid/net/Uri;");
            if (parseUriMethod != null) {
                ctx.addClass(ClassNames.PROXY_DATA, candidateDataDesc);
                ctx.addMethod("ProxyData", "parse", parseUriMethod);
                String dataField = scanner.findSingleField(proxyInfoDesc, false, candidateDataDesc);
                if (dataField != null) {
                    ctx.addField("ProxyInfo", "proxy", dataField);
                }
                break;
            }
        }
    }

    private static void resolveAppUpdateHooks(
            MappingContext ctx, DexScanner scanner, String launchActDesc, String tlAppUpdateDesc) {
        String betaUpdaterDesc = MappingContext.hasClass(scanner, "Lorg/telegram/messenger/BetaUpdater;")
                ? "Lorg/telegram/messenger/BetaUpdater;"
                : scanner.findClassByStrings(null, "Ljava/lang/Object;",
                        "https://telegram.org/dl/android/apk-public-beta.json", "beta", "lastCheck");
        if (betaUpdaterDesc != null) {
            ctx.addClass(ClassNames.BETA_UPDATER, betaUpdaterDesc);
            String instField = scanner.findSingleField(betaUpdaterDesc, true, betaUpdaterDesc);
            if (instField != null) {
                ctx.addField("BetaUpdater", "instance", instField);
            }
            String verCodeField = MappingContext.hasFieldNamed(scanner, betaUpdaterDesc, "versionCode")
                    ? "versionCode"
                    : scanner.findSingleField(betaUpdaterDesc, false, "I");
            if (verCodeField != null) {
                ctx.addField("BetaUpdater", "versionCode", verCodeField);
            }
            String checkForUpdate = MappingContext.hasMethodNamed(scanner, betaUpdaterDesc, "checkForUpdate")
                    ? "checkForUpdate" : null;
            if (checkForUpdate == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(betaUpdaterDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc)
                            && m.usesString("https://telegram.org/dl/android/apk-public-beta.json")) {
                        checkForUpdate = m.name;
                        break;
                    }
                }
            }
            if (checkForUpdate != null) {
                ctx.addMethod("BetaUpdater", "checkForUpdate", checkForUpdate);
            }
            String downloadUpdate = MappingContext.hasMethodNamed(scanner, betaUpdaterDesc, "downloadUpdate")
                    ? "downloadUpdate" : null;
            if (downloadUpdate == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(betaUpdaterDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            betaUpdaterDesc, m.name, m.paramDescs, "Lorg/telegram/ui/web/HttpGetFileTask;")) {
                        downloadUpdate = m.name;
                        break;
                    }
                    if (downloadUpdate != null) break;
                }
            }
            if (downloadUpdate != null) {
                ctx.addMethod("BetaUpdater", "downloadUpdate", downloadUpdate);
            }
        }

        if (launchActDesc == null) return;

        String showUpd = MappingContext.hasMethodNamed(scanner, launchActDesc, "showUpdateActivity")
                ? "showUpdateActivity"
                : scanner.findSingleMethod(launchActDesc, false, "V", "I", tlAppUpdateDesc, "Z");
        if (showUpd != null) {
            ctx.addMethod("LaunchActivity", "showUpdateActivity", showUpd);
        }

        String checkUpd = MappingContext.hasMethodNamed(scanner, launchActDesc, "checkAppUpdate")
                ? "checkAppUpdate" : null;
        if (checkUpd == null) {
            String match = null;
            boolean ambiguous = false;
            for (DexScanner.MethodInfo m : scanner.getMethods(launchActDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                if ((m.paramDescs.length != 1 && m.paramDescs.length != 2)
                        || !"Z".equals(m.paramDescs[0])) {
                    continue;
                }
                boolean triggersUpdate = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        launchActDesc, m.name, m.paramDescs, null)) {
                    if ("Lorg/telegram/tgnet/TLRPC$TL_help_getAppUpdate;".equals(ref.ownerDesc)
                            || (betaUpdaterDesc != null && betaUpdaterDesc.equals(ref.ownerDesc))) {
                        triggersUpdate = true;
                        break;
                    }
                }
                if (triggersUpdate) {
                    if (match != null && !match.equals(m.name)) {
                        ambiguous = true;
                        break;
                    }
                    match = m.name;
                }
            }
            if (!ambiguous) {
                checkUpd = match;
            }
        }
        if (checkUpd != null) {
            ctx.addMethod("LaunchActivity", "checkAppUpdate", checkUpd);
        }
    }

    static void resolveBlockedPeersField(MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        if (msgCtrlDesc == null) return;
        if (MappingContext.hasFieldNamed(scanner, msgCtrlDesc, "blockePeers")) {
            ctx.addField("MessagesController", "blockePeers", "blockePeers");
            return;
        }
        final String LSIA = "Lorg/telegram/messenger/support/LongSparseIntArray;";
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                continue;
            }
            List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc);
            String lsiaField = null;
            int lsiaCount = 0;
            for (DexScanner.FieldInfo rf : reads) {
                if (LSIA.equals(rf.typeDesc)) {
                    if (!rf.name.equals(lsiaField)) {
                        lsiaField = rf.name;
                        lsiaCount++;
                    }
                }
            }
            if (lsiaCount != 1 || lsiaField == null) continue;
            List<DexScanner.MethodRef> blockCalls = scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, "Lorg/telegram/tgnet/TLRPC$TL_contacts_block;");
            if (!blockCalls.isEmpty()) {
                ctx.addField("MessagesController", "blockePeers", lsiaField);
                return;
            }
        }
    }

    static void resolveTranslateController(
            MappingContext ctx,
            DexScanner scanner,
            String baseControllerDesc,
            String msgObjDesc,
            String userConfigDesc) {
        String tcDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", baseControllerDesc, "translating_dialog_languages2");
        if (tcDesc == null) {
            tcDesc = MappingContext.findClassByStringsWithFallback(
                    scanner, "Lorg/telegram/messenger/", baseControllerDesc, "translating_dialog_languages");
        }
        if (tcDesc == null) return;
        ctx.addClass(ClassNames.TRANSLATE_CONTROLLER, tcDesc);

        String isChatEnabled = MappingContext.hasZeroArgMethodNamed(scanner, tcDesc, "isChatTranslateEnabled")
                ? "isChatTranslateEnabled"
                : null;
        if (isChatEnabled == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                        && m.usesString("translate_chat_button")) {
                    isChatEnabled = m.name;
                    break;
                }
            }
        }
        if (isChatEnabled != null) {
            ctx.addMethod("TranslateController", "isChatTranslateEnabled", isChatEnabled);
        }

        String isPremiumMethod = ctx.methodMap.get("UserConfig#isPremium");
        String feat0 = null;
        String feat1 = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc)) continue;
            if (m.paramDescs.length == 0) {
                if ("isFeatureAvailable".equals(m.name)) {
                    feat0 = m.name;
                } else if (feat0 == null && isChatEnabled != null && !isChatEnabled.equals(m.name)
                        && callsMethodNamed(scanner, tcDesc, m, tcDesc, isChatEnabled)
                        && userConfigDesc != null && isPremiumMethod != null
                        && callsMethodNamed(scanner, tcDesc, m, userConfigDesc, isPremiumMethod)) {
                    feat0 = m.name;
                }
            } else if (m.paramDescs.length == 1 && "J".equals(m.paramDescs[0])) {
                if ("isFeatureAvailable".equals(m.name)) {
                    feat1 = m.name;
                } else if (feat1 == null && isChatEnabled != null
                        && callsMethodNamed(scanner, tcDesc, m, tcDesc, isChatEnabled)
                        && (m.readsFieldNamed("autotranslation")
                        || (userConfigDesc != null && isPremiumMethod != null
                        && callsMethodNamed(scanner, tcDesc, m, userConfigDesc, isPremiumMethod)))) {
                    feat1 = m.name;
                }
            }
        }
        if (feat0 != null) {
            ctx.addMethod("TranslateController", "isFeatureAvailable0", feat0);
        }
        if (feat1 != null) {
            ctx.addMethod("TranslateController", "isFeatureAvailable1", feat1);
        }

        if (msgObjDesc != null) {
            List<String> pushMethods = new ArrayList<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length < 2) continue;
                if (!msgObjDesc.equals(m.paramDescs[0])) continue;
                if ("pushToTranslate".equals(m.name) || m.usesString("pending translation +")) {
                    if (!pushMethods.contains(m.name)) {
                        pushMethods.add(m.name);
                    }
                }
            }
            if (!pushMethods.isEmpty()) {
                ctx.addMethod("TranslateController", "pushToTranslateMethods", String.join(",", pushMethods));
            }
        }

        // getRestrictedLanguages() -> Set<String> (references "do_not_translate" pref key on older clients)
        String restrictedLangsM = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
            if (m.paramDescs.length == 0
                    && ("Ljava/util/HashSet;".equals(m.returnDesc) || "Ljava/util/Set;".equals(m.returnDesc))
                    && ("getRestrictedLanguages".equals(m.name) || m.usesString("do_not_translate"))) {
                restrictedLangsM = m.name;
                break;
            }
        }
        if (restrictedLangsM != null) {
            ctx.addMethod("TranslateController", "getRestrictedLanguages", restrictedLangsM);
        }

        // isLanguageRestricted(String) -> Z (TG 13.4+ replacement for per-message translate gate)
        String isLangRestricted = MappingContext.hasMethodNamed(scanner, tcDesc, "isLanguageRestricted")
                ? "isLanguageRestricted"
                : null;
        if (isLangRestricted == null) {
            List<DexScanner.MethodInfo> strBoolCands = new ArrayList<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc)
                        && m.paramDescs.length == 1 && "Ljava/lang/String;".equals(m.paramDescs[0])) {
                    strBoolCands.add(m);
                }
            }
            if (strBoolCands.size() == 1) {
                isLangRestricted = strBoolCands.get(0).name;
            } else {
                for (DexScanner.MethodInfo m : strBoolCands) {
                    if (callsAndroidTextUtilsEquals(scanner, tcDesc, m)) {
                        isLangRestricted = m.name;
                        break;
                    }
                }
            }
        }
        if (isLangRestricted != null) {
            ctx.addMethod("TranslateController", "isLanguageRestricted", isLangRestricted);
        }

        // isContextTranslateEnabled() -> Z (reads "translate_button" pref)
        String isContextEnabled = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                    && ("isContextTranslateEnabled".equals(m.name) || m.usesString("translate_button"))) {
                isContextEnabled = m.name;
                if ("isContextTranslateEnabled".equals(m.name)) break;
            }
        }
        if (isContextEnabled != null) {
            ctx.addMethod("TranslateController", "isContextTranslateEnabled", isContextEnabled);
        }

        // isDialogTranslatable(long) -> Z & isTranslateDialogHidden(long) -> Z
        String isDialogTranslatable = MappingContext.hasMethodNamed(scanner, tcDesc, "isDialogTranslatable")
                ? "isDialogTranslatable"
                : null;
        String isDialogHidden = MappingContext.hasMethodNamed(scanner, tcDesc, "isTranslateDialogHidden")
                ? "isTranslateDialogHidden"
                : null;
        String getClientUidMethod = ctx.methodMap.get("UserConfig#getClientUserId");
        String chatFullDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT_FULL);
        String msgCtrlDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
        String getChatFullMethod = ctx.methodMap.get("MessagesController#getChatFull");

        for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                continue;
            }
            if (isDialogHidden == null) {
                if (m.readsFieldNamed("translations_disabled")
                        || (getChatFullMethod != null && msgCtrlDesc != null
                                && callsMethodNamed(scanner, tcDesc, m, msgCtrlDesc, getChatFullMethod)
                                && callsSetContains(scanner, tcDesc, m)
                                && !callsMethodNamed(scanner, tcDesc, m, tcDesc, feat1)
                                && !(userConfigDesc != null && getClientUidMethod != null
                                        && callsMethodNamed(scanner, tcDesc, m, userConfigDesc, getClientUidMethod)))) {
                    isDialogHidden = m.name;
                    continue;
                }
            }
            if (isDialogTranslatable == null) {
                boolean hasFeat1 = feat1 == null || callsMethodNamed(scanner, tcDesc, m, tcDesc, feat1);
                boolean hasUid = userConfigDesc != null && getClientUidMethod != null
                        && callsMethodNamed(scanner, tcDesc, m, userConfigDesc, getClientUidMethod);
                if (hasFeat1 && hasUid && !m.readsFieldNamed("translations_disabled")) {
                    isDialogTranslatable = m.name;
                }
            }
        }
        if (isDialogHidden == null && chatFullDesc != null && msgCtrlDesc != null && getChatFullMethod != null) {
            // Fallback for tgnet-obfuscated forks: only isTranslateDialogHidden reads ChatFull boolean + calls getChatFull + HashSet.contains
            for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                if (m.isStatic || !"Z".equals(m.returnDesc)
                        || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                    continue;
                }
                if (callsMethodNamed(scanner, tcDesc, m, msgCtrlDesc, getChatFullMethod)
                        && !callsMethodNamed(scanner, tcDesc, m, tcDesc, feat1)) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(tcDesc, m.name, m.paramDescs, chatFullDesc)) {
                        if ("Z".equals(rf.typeDesc)) {
                            isDialogHidden = m.name;
                            break;
                        }
                    }
                    if (isDialogHidden != null) break;
                }
            }
        }
        if (isDialogTranslatable != null) {
            ctx.addMethod("TranslateController", "isDialogTranslatable", isDialogTranslatable);
        }
        if (isDialogHidden != null) {
            ctx.addMethod("TranslateController", "isTranslateDialogHidden", isDialogHidden);
        }
    }

    private static boolean callsSetContains(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m) {
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, null)) {
            if ("contains".equals(ref.name)
                    && ("Ljava/util/HashSet;".equals(ref.ownerDesc) || "Ljava/util/Set;".equals(ref.ownerDesc))) {
                return true;
            }
        }
        return false;
    }

    private static boolean callsAndroidTextUtilsEquals(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m) {
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                ownerDesc, m.name, m.paramDescs, "Landroid/text/TextUtils;")) {
            if ("equals".equals(ref.name)) return true;
        }
        return false;
    }

    private static boolean callsMethodNamed(
            DexScanner scanner,
            String ownerDesc,
            DexScanner.MethodInfo m,
            String targetOwnerDesc,
            String targetMethodName) {
        if (targetOwnerDesc == null || targetMethodName == null) return false;
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, targetOwnerDesc)) {
            if (targetMethodName.equals(ref.name)) return true;
        }
        return false;
    }

    static void resolveObfuscatedNoForwardsMethods(
            MappingContext ctx, DexScanner scanner, String msgObjDesc, String chatActDesc) {
        String tlMsgDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
        String msgNfField = ctx.fieldMap.get("TLRPC$Message#noforwards");
        if (tlMsgDesc == null || msgNfField == null) return;

        if (msgObjDesc != null && !ctx.methodMap.containsKey("MessageObject#canForwardMessage")) {
            DexScanner.MethodInfo bestCanFwd = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                boolean readsNf = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        msgObjDesc, m.name, m.paramDescs, tlMsgDesc)) {
                    if (msgNfField.equals(rf.name) && "Z".equals(rf.typeDesc)) {
                        readsNf = true;
                        break;
                    }
                }
                if (readsNf && (bestCanFwd == null || m.getInsnsSize() < bestCanFwd.getInsnsSize())) {
                    bestCanFwd = m;
                }
            }
            if (bestCanFwd != null) {
                ctx.addMethod("MessageObject", "canForwardMessage", bestCanFwd.name);
            }
        }

        if (chatActDesc != null && !ctx.methodMap.containsKey("ChatActivity#hasSelectedNoforwardsMessage")) {
            DexScanner.MethodInfo bestHasNf = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                boolean readsNf = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        chatActDesc, m.name, m.paramDescs, tlMsgDesc)) {
                    if (msgNfField.equals(rf.name) && "Z".equals(rf.typeDesc)) {
                        readsNf = true;
                        break;
                    }
                }
                if (readsNf && (bestHasNf == null || m.getInsnsSize() < bestHasNf.getInsnsSize())) {
                    bestHasNf = m;
                }
            }
            if (bestHasNf != null) {
                ctx.addMethod("ChatActivity", "hasSelectedNoforwardsMessage", bestHasNf.name);
            }
        }
    }

    static String resolveIsChatNoForwards(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String tlChatDesc) {
        if (msgCtrlDesc == null || tlChatDesc == null) return null;
        String mappedNf = ctx.fieldMap.get("TLRPC$Chat#noforwards");
        String namedMatch = null;
        int namedCount = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                    && tlChatDesc.equals(m.paramDescs[0])) {
                boolean readsNf = m.readsFieldNamed("noforwards");
                if (!readsNf && mappedNf != null) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            msgCtrlDesc, m.name, m.paramDescs, tlChatDesc)) {
                        if (mappedNf.equals(rf.name) && "Z".equals(rf.typeDesc)) {
                            readsNf = true;
                            break;
                        }
                    }
                }
                if (readsNf) {
                    if ("isChatNoForwards".equals(m.name)) return m.name;
                    namedMatch = m.name;
                    namedCount++;
                }
            }
        }
        return namedCount == 1 ? namedMatch : null;
    }

    static String resolveIsUserNoForwards(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String userFullDesc) {
        if (msgCtrlDesc == null || userFullDesc == null) return null;
        String mappedPeer = ctx.fieldMap.get("TLRPC$UserFull#noforwards_peer_enabled");
        String mappedMy = ctx.fieldMap.get("TLRPC$UserFull#noforwards_my_enabled");
        String match = null;
        int count = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if ("Z".equals(m.returnDesc) && m.paramDescs.length == 1
                    && userFullDesc.equals(m.paramDescs[0])) {
                boolean readsNf = m.readsFieldNamed("noforwards_peer_enabled")
                        || m.readsFieldNamed("noforwards_my_enabled");
                if (!readsNf && (mappedPeer != null || mappedMy != null)) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            msgCtrlDesc, m.name, m.paramDescs, userFullDesc)) {
                        if ("Z".equals(rf.typeDesc)
                                && ((mappedPeer != null && mappedPeer.equals(rf.name))
                                || (mappedMy != null && mappedMy.equals(rf.name)))) {
                            readsNf = true;
                            break;
                        }
                    }
                }
                if (readsNf) {
                    if ("isUserNoForwards".equals(m.name)) return m.name;
                    match = m.name;
                    count++;
                }
            }
        }
        return count == 1 ? match : null;
    }

    static String resolveIsPeerNoForwards(
            DexScanner scanner,
            String msgCtrlDesc,
            String isChatNoForwardsM,
            String isUserNoForwardsM,
            String getUserFullM) {
        if (msgCtrlDesc == null) return null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (!m.isStatic && "isPeerNoForwards".equals(m.name)
                    && "Z".equals(m.returnDesc) && m.paramDescs.length == 1 && "J".equals(m.paramDescs[0])) {
                return m.name;
            }
        }
        if (isChatNoForwardsM == null || (isUserNoForwardsM == null && getUserFullM == null)) {
            return null;
        }
        DexScanner.MethodInfo best = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                continue;
            }
            boolean callsChatNf = false;
            boolean callsUserNf = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if (isChatNoForwardsM.equals(ref.name)) callsChatNf = true;
                if ((isUserNoForwardsM != null && isUserNoForwardsM.equals(ref.name))
                        || (getUserFullM != null && getUserFullM.equals(ref.name))) {
                    callsUserNf = true;
                }
            }
            if (callsChatNf && callsUserNf
                    && (best == null || m.getInsnsSize() < best.getInsnsSize())) {
                best = m;
            }
        }
        return best != null ? best.name : null;
    }

    /**
     * Resolves {@code UserConfig.selectedAccount} while avoiding {@code MAX_ACCOUNT_COUNT} on forks
     * such as Plus Messenger where {@code MAX_ACCOUNT_COUNT} is a non-final static int read by
     * {@code getInstance(int)}.
     */
    static String resolveSelectedAccountField(
            DexScanner scanner, String userConfigDesc, String getInstName) {
        if (scanner == null || userConfigDesc == null) return null;

        for (DexScanner.FieldInfo f : scanner.getFields(userConfigDesc)) {
            if (f.isStatic && "I".equals(f.typeDesc) && "selectedAccount".equals(f.name)) {
                return f.name;
            }
        }

        for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
            if (m.codeOff != 0 && m.usesString("selectedAccount")) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(
                        userConfigDesc, m.name, m.paramDescs, userConfigDesc)) {
                    if ("I".equals(wf.typeDesc)) {
                        return wf.name;
                    }
                }
            }
        }

        String single = scanner.findSingleField(userConfigDesc, true, "I");
        if (single != null) {
            return single;
        }

        Set<String> excludedMaxFields = new HashSet<>();
        String firstInstRead = null;
        if (getInstName != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                    userConfigDesc, getInstName, new String[]{"I"}, userConfigDesc)) {
                if ("I".equals(rf.typeDesc)) {
                    excludedMaxFields.add(rf.name);
                    if (firstInstRead == null) {
                        firstInstRead = rf.name;
                    }
                }
            }
        }

        String launchActDesc = DexScanner.javaToDesc(ClassNames.LAUNCH_ACTIVITY);
        for (DexScanner.MethodInfo m : scanner.getMethods(launchActDesc)) {
            if (m.codeOff == 0) continue;
            for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(
                    launchActDesc, m.name, m.paramDescs, userConfigDesc)) {
                if ("I".equals(wf.typeDesc) && !excludedMaxFields.contains(wf.name)) {
                    return wf.name;
                }
            }
        }

        for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
            if (!m.isStatic || !"I".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            String candidate = null;
            boolean valid = true;
            for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                    userConfigDesc, m.name, new String[0], userConfigDesc)) {
                if ("I".equals(rf.typeDesc) && !excludedMaxFields.contains(rf.name)) {
                    if (candidate == null) {
                        candidate = rf.name;
                    } else if (!candidate.equals(rf.name)) {
                        valid = false;
                        break;
                    }
                }
            }
            if (valid && candidate != null) {
                return candidate;
            }
        }

        return firstInstRead;
    }

    static String resolveScrollToMessageIdMethod(DexScanner scanner, String chatActDesc) {
        if (MappingContext.hasMethodNamed(scanner, chatActDesc, "scrollToMessageId")) {
            return "scrollToMessageId";
        }
        String sixArg = scanner.findSingleMethod(chatActDesc, false, "V", "I", "I", "Z", "I", "Z", "I");
        if (sixArg != null) return sixArg;

        String reorderedSixArg = scanner.findSingleMethod(chatActDesc, false, "V", "I", "I", "I", "I", "Z", "Z");
        return reorderedSixArg;
    }

    static String resolveJumpToDateMethod(DexScanner scanner, String chatActDesc, String msgCtrlDesc) {
        if (MappingContext.hasMethodNamed(scanner, chatActDesc, "jumpToDate")) {
            return "jumpToDate";
        }
        String match = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"I".equals(m.paramDescs[0])) {
                continue;
            }
            boolean callsLoadMessages = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    chatActDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if ("V".equals(ref.returnDesc) && ref.paramDescs.length >= 10) {
                    callsLoadMessages = true;
                    break;
                }
            }
            if (callsLoadMessages) {
                if (match != null && !match.equals(m.name)) {
                    return null;
                }
                match = m.name;
            }
        }
        return match;
    }

    static void resolveLoggingHooks(MappingContext ctx, DexScanner scanner) {
        String fileLogDesc = MappingContext.hasClass(scanner, "Lorg/telegram/messenger/FileLog;")
                ? "Lorg/telegram/messenger/FileLog;"
                : scanner.findClassByStrings("", null, "-----start log ");
        String getInstanceMethod = null;
        String initMethod = null;
        if (fileLogDesc != null) {
            ctx.addClass(ClassNames.FILE_LOG, fileLogDesc);

            getInstanceMethod = MappingContext.hasZeroArgMethodNamed(scanner, fileLogDesc, "getInstance")
                    ? "getInstance"
                    : scanner.findSingleMethod(fileLogDesc, true, fileLogDesc);
            if (getInstanceMethod != null) {
                ctx.addMethod("FileLog", "getInstance", getInstanceMethod);
            }

            String instanceField = MappingContext.hasFieldNamed(scanner, fileLogDesc, "Instance")
                    ? "Instance"
                    : scanner.findSingleField(fileLogDesc, true, fileLogDesc);
            if (instanceField != null) {
                ctx.addField("FileLog", "Instance", instanceField);
            }

            initMethod = MappingContext.hasZeroArgMethodNamed(scanner, fileLogDesc, "init")
                    ? "init"
                    : scanner.findMethodByString(fileLogDesc, "-----start log ", false, "V");
            if (initMethod != null) {
                ctx.addMethod("FileLog", "init", initMethod);
            }
        }

        String buildVarsDesc = MappingContext.hasClass(scanner, "Lorg/telegram/messenger/BuildVars;")
                ? "Lorg/telegram/messenger/BuildVars;"
                : scanner.findClassByStrings("", null,
                        "https://play.google.com/store/apps/details?id=org.telegram.messenger");
        String logsEnabledField = null;
        if (buildVarsDesc != null) {
            logsEnabledField = MappingContext.hasFieldNamed(scanner, buildVarsDesc, "LOGS_ENABLED")
                    ? "LOGS_ENABLED"
                    : resolveReadStaticBoolField(scanner, fileLogDesc, getInstanceMethod, buildVarsDesc);
        }
        // Fallback when Play Store URL differs (Nicegram, Mercurygram, Momogram, Nagram) or BuildVars.LOGS_ENABLED was moved/repackaged:
        // FileLog.getInstance() reads a single external static boolean field (BuildVars.LOGS_ENABLED).
        if ((buildVarsDesc == null || logsEnabledField == null) && fileLogDesc != null && getInstanceMethod != null) {
            DexScanner.FieldInfo extBool = null;
            boolean ambiguous = false;
            for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                    fileLogDesc, getInstanceMethod, new String[0], null)) {
                if (!"Z".equals(rf.typeDesc) || rf.ownerDesc == null || fileLogDesc.equals(rf.ownerDesc)
                        || rf.ownerDesc.startsWith("Ljava/")
                        || rf.ownerDesc.startsWith("Landroid/")
                        || rf.ownerDesc.startsWith("Landroidx/")) {
                    continue;
                }
                if (extBool == null) {
                    extBool = rf;
                } else if (!extBool.ownerDesc.equals(rf.ownerDesc) || !extBool.name.equals(rf.name)) {
                    ambiguous = true;
                    break;
                }
            }
            if (!ambiguous && extBool != null) {
                if (buildVarsDesc == null
                        || !hasStaticBoolField(scanner, buildVarsDesc)
                        || hasNoInstanceFields(scanner, extBool.ownerDesc)) {
                    buildVarsDesc = extBool.ownerDesc;
                    logsEnabledField = extBool.name;
                }
            }
        }
        if (buildVarsDesc != null) {
            ctx.addClass(ClassNames.BUILD_VARS, buildVarsDesc);
            if (logsEnabledField != null) {
                ctx.addField("BuildVars", "LOGS_ENABLED", logsEnabledField);
            }
        }
    }

    static String resolveUniqueWrittenLongField(
            DexScanner scanner, String callerDesc, DexScanner.MethodInfo method, String targetDesc) {
        if (callerDesc == null || method == null || targetDesc == null) return null;
        String match = null;
        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                callerDesc, method.name, method.paramDescs, targetDesc)) {
            if ("J".equals(wf.typeDesc)) {
                if (match != null && !match.equals(wf.name)) {
                    return null;
                }
                match = wf.name;
            }
        }
        return match;
    }

    private static String resolveReadStaticBoolField(
            DexScanner scanner, String callerDesc, String methodName, String targetDesc) {
        if (callerDesc == null || methodName == null || targetDesc == null) return null;
        String match = null;
        for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                callerDesc, methodName, new String[0], targetDesc)) {
            if ("Z".equals(rf.typeDesc)) {
                if (match != null && !match.equals(rf.name)) {
                    return null;
                }
                match = rf.name;
            }
        }
        return match;
    }

    private static boolean hasStaticBoolField(DexScanner scanner, String classDesc) {
        if (classDesc == null) return false;
        for (DexScanner.FieldInfo f : scanner.getFields(classDesc)) {
            if (f.isStatic && "Z".equals(f.typeDesc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasNoInstanceFields(DexScanner scanner, String classDesc) {
        if (classDesc == null) return false;
        List<DexScanner.FieldInfo> fields = scanner.getFields(classDesc);
        if (fields.isEmpty()) return false;
        for (DexScanner.FieldInfo f : fields) {
            if (!f.isStatic) {
                return false;
            }
        }
        return true;
    }

    static void resolveVoIPHelper(MappingContext ctx, DexScanner scanner) {
        String voipDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/ui/Components/voip/", null,
                "Invalid call data saving preset configuration: ");
        if (voipDesc == null) return;

        ctx.addClass(ClassNames.VOIP_HELPER, voipDesc);

        String userDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
        String userFullDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER_FULL);
        String accInstDesc = ctx.resolvedDescOrRaw(ClassNames.ACCOUNT_INSTANCE);

        List<DexScanner.MethodInfo> candidates = new ArrayList<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(voipDesc)) {
            if (!m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 6) continue;
            if (!"Z".equals(m.paramDescs[1]) || !"Z".equals(m.paramDescs[2])
                    || !"Landroid/app/Activity;".equals(m.paramDescs[3])) {
                continue;
            }
            if (userDesc.equals(m.paramDescs[0])
                    && userFullDesc.equals(m.paramDescs[4])
                    && accInstDesc.equals(m.paramDescs[5])) {
                candidates.add(m);
            }
        }
        if (candidates.isEmpty()) return;

        DexScanner.MethodInfo chosen = null;
        if (candidates.size() == 1) {
            chosen = candidates.get(0);
        } else {
            for (DexScanner.MethodInfo m : candidates) {
                if ("startCall".equals(m.name)) {
                    chosen = m;
                    break;
                }
            }
            if (chosen == null) {
                for (DexScanner.MethodInfo m : candidates) {
                    if (!m.usesString("android.permission.RECORD_AUDIO")) {
                        chosen = m;
                        break;
                    }
                }
            }
            if (chosen == null) {
                chosen = candidates.get(0);
            }
        }
        ctx.addMethod("VoIPHelper", "startCallUser", chosen.name);

        // Inspect either chosen (6-arg) or its 7-arg delegate (when fork splits startCall(..., boolean confirmed))
        // to resolve MessagesController#isFrozen and TLRPC$UserFull#phone_calls_private.
        DexScanner.MethodInfo callBody = chosen;
        if (callBody.getInsnsSize() < 25) {
            for (DexScanner.MethodInfo m : scanner.getMethods(voipDesc)) {
                if (!m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 7) continue;
                if ("Z".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2])
                        && "Landroid/app/Activity;".equals(m.paramDescs[3])
                        && "Z".equals(m.paramDescs[6])
                        && m.getInsnsSize() >= 40) {
                    callBody = m;
                    break;
                }
            }
        }

        String msgCtrlDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
        if (msgCtrlDesc != null) {
            String isFrozen = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "isFrozen")
                    ? "isFrozen" : null;
            if (isFrozen == null) {
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        voipDesc, callBody.name, callBody.paramDescs, msgCtrlDesc)) {
                    if (mr.paramDescs.length == 0 && "Z".equals(mr.returnDesc)) {
                        isFrozen = mr.name;
                        break;
                    }
                }
            }
            if (isFrozen != null) {
                ctx.addMethod("MessagesController", "isFrozen", isFrozen);
            }
        }

        if (userFullDesc != null) {
            String phoneCallsPrivate = MappingContext.hasFieldNamed(scanner, userFullDesc, "phone_calls_private")
                    ? "phone_calls_private" : null;
            if (phoneCallsPrivate == null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        voipDesc, callBody.name, callBody.paramDescs, userFullDesc)) {
                    if ("Z".equals(rf.typeDesc)) {
                        phoneCallsPrivate = rf.name;
                        break;
                    }
                }
            }
            if (phoneCallsPrivate != null) {
                ctx.addField("TLRPC$UserFull", "phone_calls_private", phoneCallsPrivate);
            }
        }
    }

    static String resolveMessagesStorageDatabaseField(DexScanner scanner, String msgStorageDesc) {
        final String dbDesc = "Lorg/telegram/SQLite/SQLiteDatabase;";
        if (MappingContext.hasFieldNamed(scanner, msgStorageDesc, "database")) {
            return "database";
        }
        String single = scanner.findSingleField(msgStorageDesc, false, dbDesc);
        if (single != null) {
            return single;
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            if (!m.isStatic && m.usesString("PRAGMA secure_delete = ON")) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        msgStorageDesc, m.name, m.paramDescs, msgStorageDesc)) {
                    if (dbDesc.equals(wf.typeDesc)) {
                        return wf.name;
                    }
                }
            }
        }
        return null;
    }

    static void resolveDispatchQueueAndStorageQueue(
            MappingContext ctx, DexScanner scanner, String msgStorageDesc) {
        String dqDesc = null;

        // 1. Check non-inlined MessagesStorage#getStorageQueue() returning a Thread-backed queue
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            if (!m.isStatic && m.paramDescs.length == 0 && isDispatchQueueClass(scanner, m.returnDesc)) {
                ctx.addMethod("MessagesStorage", "getStorageQueue", m.name);
                dqDesc = m.returnDesc;
                break;
            }
        }

        // 2. Always map MessagesStorage#storageQueue field directly (essential when getStorageQueue() is R8-inlined)
        String storageQueueField = MappingContext.hasFieldNamed(scanner, msgStorageDesc, "storageQueue")
                ? "storageQueue" : null;
        for (DexScanner.FieldInfo f : scanner.getFields(msgStorageDesc)) {
            if (f.isStatic) continue;
            if (isDispatchQueueClass(scanner, f.typeDesc)) {
                if (storageQueueField == null || "storageQueue".equals(f.name)) {
                    storageQueueField = f.name;
                }
                if (dqDesc == null) {
                    dqDesc = f.typeDesc;
                }
                if ("storageQueue".equals(f.name)) break;
            }
        }
        if (storageQueueField != null) {
            ctx.addField("MessagesStorage", "storageQueue", storageQueueField);
        }

        // 3. Resolve Utilities#stageQueue directly via "stageQueue" literal in Utilities.<clinit>
        String utilDesc = DexScanner.javaToDesc(ClassNames.UTILITIES);
        String stageQueueField = MappingContext.hasFieldNamed(scanner, utilDesc, "stageQueue")
                ? "stageQueue" : null;
        DexScanner.FieldInfo stageWritten = scanner.findStaticFieldWrittenAfterString(
                utilDesc, "<clinit>", new String[0], "stageQueue", utilDesc, null, 12);
        if (stageWritten != null) {
            if (stageQueueField == null) {
                stageQueueField = stageWritten.name;
            }
            if (dqDesc == null && isDispatchQueueClass(scanner, stageWritten.typeDesc)) {
                dqDesc = stageWritten.typeDesc;
            }
        }

        if (dqDesc == null) return;

        ctx.addClass("org.telegram.messenger.DispatchQueue", dqDesc);
        String postRunName = resolveDispatchQueuePostRunnable(scanner, dqDesc);
        if (postRunName != null) {
            ctx.addMethod("DispatchQueue", "postRunnable", postRunName);
        }

        if (stageQueueField == null) {
            for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(utilDesc, "<clinit>", new String[0], utilDesc)) {
                if (dqDesc.equals(wf.typeDesc)
                        || scanner.isSubclassOf(wf.typeDesc, dqDesc)
                        || scanner.isSubclassOf(dqDesc, wf.typeDesc)) {
                    stageQueueField = wf.name;
                    break;
                }
            }
        }
        if (stageQueueField != null) {
            ctx.addField("Utilities", "stageQueue", stageQueueField);
        }
    }

    private static boolean isDispatchQueueClass(DexScanner scanner, String desc) {
        if (desc == null || !desc.startsWith("L") || desc.startsWith("Ljava/") || desc.startsWith("Landroid/")) {
            return false;
        }
        if (!scanner.isSubclassOf(desc, "Ljava/lang/Thread;")) {
            return false;
        }
        boolean has1 = false;
        boolean has2 = false;
        for (DexScanner.MethodInfo dm : scanner.getMethods(desc)) {
            if (dm.isStatic || !("Z".equals(dm.returnDesc) || "V".equals(dm.returnDesc))) continue;
            if (dm.paramDescs.length == 1 && "Ljava/lang/Runnable;".equals(dm.paramDescs[0])) {
                has1 = true;
            } else if (dm.paramDescs.length == 2
                    && "Ljava/lang/Runnable;".equals(dm.paramDescs[0])
                    && "J".equals(dm.paramDescs[1])) {
                has2 = true;
            }
            if (has1 && has2) return true;
        }
        return false;
    }

    private static String resolveDispatchQueuePostRunnable(DexScanner scanner, String dqDesc) {
        String delayedName = null;
        List<DexScanner.MethodInfo> singleArg = new ArrayList<>();
        for (DexScanner.MethodInfo dm : scanner.getMethods(dqDesc)) {
            if (dm.isStatic || !("Z".equals(dm.returnDesc) || "V".equals(dm.returnDesc))) continue;
            if (dm.paramDescs.length == 2
                    && "Ljava/lang/Runnable;".equals(dm.paramDescs[0])
                    && "J".equals(dm.paramDescs[1])) {
                delayedName = dm.name;
            } else if (dm.paramDescs.length == 1 && "Ljava/lang/Runnable;".equals(dm.paramDescs[0])) {
                if ("postRunnable".equals(dm.name)) {
                    return "postRunnable";
                }
                singleArg.add(dm);
            }
        }
        if (singleArg.isEmpty()) return null;
        if (delayedName != null) {
            for (DexScanner.MethodInfo dm : singleArg) {
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(dqDesc, dm.name, dm.paramDescs, dqDesc)) {
                    if (delayedName.equals(mr.name) && mr.paramDescs.length == 2
                            && "Ljava/lang/Runnable;".equals(mr.paramDescs[0])
                            && "J".equals(mr.paramDescs[1])) {
                        return dm.name;
                    }
                }
            }
        }
        DexScanner.MethodInfo shortest = singleArg.get(0);
        for (int i = 1; i < singleArg.size(); i++) {
            if (singleArg.get(i).getInsnsSize() < shortest.getInsnsSize()) {
                shortest = singleArg.get(i);
            }
        }
        return shortest.name;
    }

    static void resolveMessagesStorageSecretMediaCleanup(
            MappingContext ctx, DexScanner scanner, String msgStorageDesc) {
        if (msgStorageDesc == null) return;

        // 1. MessagesStorage#createTaskForSecretMedia(long, SparseArray)
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2) continue;
            boolean sigOk = ("J".equals(m.paramDescs[0]) && "Landroid/util/SparseArray;".equals(m.paramDescs[1]))
                    || ("Landroid/util/SparseArray;".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1]));
            if (sigOk && m.usesString("REPLACE INTO enc_tasks_v4 VALUES(?, ?, ?, ?)")) {
                ctx.addMethod("MessagesStorage", "createTaskForSecretMedia", m.name);
                break;
            }
        }

        // 2. MessagesStorage#emptyMessagesMedia lambda (either on MessagesStorage or R8-extracted Runnable)
        String[] emptyQueries = new String[]{
                "SELECT data, mid, date, uid, custom_params FROM messages_v2 WHERE mid IN (%s) AND uid = %d",
                "SELECT data, mid, date, uid, custom_params FROM messages_v2 WHERE mid IN ("
        };
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            for (String q : emptyQueries) {
                if (m.usesString(q)) {
                    ctx.addMethod("MessagesStorage", "emptyMessagesMediaLambda", m.name);
                    return;
                }
            }
        }

        for (String q : emptyQueries) {
            String runnableDesc = scanner.findClassByStrings("", null, q);
            if (runnableDesc == null || msgStorageDesc.equals(runnableDesc)) continue;
            for (DexScanner.MethodInfo m : scanner.getMethods(runnableDesc)) {
                if (!m.isStatic && "run".equals(m.name) && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    String disc = m.findSwitchCaseForString(q);
                    if (disc != null) {
                        ctx.addClass(ClassNames.EMPTY_MESSAGES_MEDIA_RUNNABLE, runnableDesc);
                        int colon = disc.indexOf(':');
                        if (colon > 0 && colon < disc.length() - 1) {
                            try {
                                ctx.addTlDiscriminator(
                                        ClassNames.EMPTY_MESSAGES_MEDIA_RUNNABLE,
                                        disc.substring(0, colon),
                                        Integer.parseInt(disc.substring(colon + 1)));
                            } catch (NumberFormatException ignored) {}
                        }
                        return;
                    }
                }
            }
        }
    }

    /**
     * Resolves {@code SecretChatHelper} ({@code sendScreenshotMessage}, {@code processUpdateEncryption},
     * {@code performSendEncryptedRequest}), {@code SharedConfig} privacy/UX symbols
     * ({@code getChatSwipeAction}, {@code appLocked}, {@code autoLockIn}, {@code passcodeHash},
     * {@code saveConfig}), {@code NotificationsController#playInChatSound}, {@code MediaController}
     * playback symbols, {@code ChatMessageCell} declutter hooks, and {@code PhotoViewer#seekVideoOrWebTo}.
     */
    static void resolvePrivacyAndUxExtras(
            MappingContext ctx,
            DexScanner scanner,
            String baseControllerDesc,
            String baseFragmentDesc,
            String sharedConfigDesc,
            String notifCtrlDesc,
            String mediaCtrlDesc,
            String msgObjDesc,
            String photoViewerDesc,
            String chatCellDesc) {

        // 1. SecretChatHelper (unobfuscated or BaseController subclass with processUpdateEncryption(*TL_updateEncryption, *ConcurrentHashMap))
        String screenshotActDesc = ctx.resolvedDescOrRaw(ClassNames.TL_DECRYPTED_MESSAGE_ACTION_SCREENSHOT_MESSAGES);
        String encChatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_ENCRYPTED_CHAT);
        String schDesc = MappingContext.hasClass(scanner, "Lorg/telegram/messenger/SecretChatHelper;")
                ? "Lorg/telegram/messenger/SecretChatHelper;" : null;
        final String[] schProcEnc = new String[1];
        if (schDesc == null) {
            schDesc = scanner.findClassByPredicate(null, baseControllerDesc, (desc, fs, ms) -> {
                for (DexScanner.MethodInfo m : ms) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && m.paramDescs[1].endsWith("/ConcurrentHashMap;")
                            && m.paramDescs[0].contains("TL_updateEncryption")
                            && m.getInsnsSize() >= 80) {
                        schProcEnc[0] = m.name;
                        return true;
                    }
                }
                return false;
            });
        }
        if (schDesc == null) {
            // Fallback when TL_updateEncryption itself is obfuscated
            schDesc = scanner.findClassByPredicate(null, baseControllerDesc, (desc, fs, ms) -> {
                for (DexScanner.MethodInfo m : ms) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && m.paramDescs[1].endsWith("/ConcurrentHashMap;")
                            && m.getInsnsSize() >= 100) {
                        for (DexScanner.MethodInfo m2 : ms) {
                            if (!m2.isStatic && "V".equals(m2.returnDesc) && m2.paramDescs.length == 3
                                    && "Ljava/util/ArrayList;".equals(m2.paramDescs[1])
                                    && (encChatDesc == null || encChatDesc.equals(m2.paramDescs[0]))) {
                                schProcEnc[0] = m.name;
                                return true;
                            }
                        }
                    }
                }
                return false;
            });
        }
        if (schDesc != null) {
            ctx.addClass(ClassNames.SECRET_CHAT_HELPER, schDesc);
            String sendScreen = MappingContext.hasMethodNamed(scanner, schDesc, "sendScreenshotMessage")
                    ? "sendScreenshotMessage" : null;
            if (sendScreen == null && screenshotActDesc != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(schDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 3
                            && "Ljava/util/ArrayList;".equals(m.paramDescs[1])) {
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                schDesc, m.name, m.paramDescs, screenshotActDesc)) {
                            if ("<init>".equals(mr.name)) {
                                sendScreen = m.name;
                                break;
                            }
                        }
                        if (sendScreen != null) break;
                    }
                }
            }
            if (sendScreen != null) {
                ctx.addMethod("SecretChatHelper", "sendScreenshotMessage", sendScreen);
            }

            // performSendEncryptedRequest(DecryptedMessage, Message, EncryptedChat, InputEncryptedFile, String, MessageObject) -> V
            String perfSend = MappingContext.hasMethodNamed(scanner, schDesc, "performSendEncryptedRequest")
                    ? "performSendEncryptedRequest" : null;
            if (perfSend == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(schDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 6
                            && "Ljava/lang/String;".equals(m.paramDescs[4])
                            && (encChatDesc == null || encChatDesc.equals(m.paramDescs[2]))) {
                        perfSend = m.name;
                        break;
                    }
                }
            }
            if (perfSend != null) {
                ctx.addMethod("SecretChatHelper", "performSendEncryptedRequest", perfSend);
            }

            String procEnc = schProcEnc[0];
            if (procEnc == null && MappingContext.hasMethodNamed(scanner, schDesc, "processUpdateEncryption")) {
                procEnc = "processUpdateEncryption";
            }
            if (procEnc == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(schDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && m.paramDescs[1].endsWith("/ConcurrentHashMap;")
                            && m.getInsnsSize() >= 80) {
                        procEnc = m.name;
                        break;
                    }
                }
            }
            if (procEnc != null) {
                ctx.addMethod("SecretChatHelper", "processUpdateEncryption", procEnc);
            }
        }

        // 2. SharedConfig extras (chatSwipeAction, getChatSwipeAction, appLocked, autoLockIn, passcodeHash, saveConfig)
        if (sharedConfigDesc != null) {
            DexScanner.MethodInfo loadConfigM = null;
            DexScanner.MethodInfo saveConfigM = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                if (!m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                if (m.usesString("appLocked") && m.usesString("autoLockIn")) {
                    if (m.usesString("ChatSwipeAction")) {
                        loadConfigM = m;
                    } else if (saveConfigM == null || m.getInsnsSize() > saveConfigM.getInsnsSize()) {
                        saveConfigM = m;
                    }
                }
            }

            String chatSwipeField = null;
            if (loadConfigM != null) {
                DexScanner.FieldInfo appLockedF = scanner.findStaticFieldWrittenAfterString(
                        sharedConfigDesc, loadConfigM.name, loadConfigM.paramDescs,
                        "appLocked", sharedConfigDesc, "Z", 24);
                if (appLockedF != null) {
                    ctx.addField("SharedConfig", "appLocked", appLockedF.name);
                }
                DexScanner.FieldInfo autoLockF = scanner.findStaticFieldWrittenAfterString(
                        sharedConfigDesc, loadConfigM.name, loadConfigM.paramDescs,
                        "autoLockIn", sharedConfigDesc, "I", 24);
                if (autoLockF != null) {
                    ctx.addField("SharedConfig", "autoLockIn", autoLockF.name);
                }
                DexScanner.FieldInfo swipeF = scanner.findStaticFieldWrittenAfterString(
                        sharedConfigDesc, loadConfigM.name, loadConfigM.paramDescs,
                        "ChatSwipeAction", sharedConfigDesc, "I", 24);
                if (swipeF != null) {
                    chatSwipeField = swipeF.name;
                    ctx.addField("SharedConfig", "chatSwipeAction", swipeF.name);
                }
            }

            if (saveConfigM != null) {
                ctx.addMethod("SharedConfig", "saveConfig", saveConfigM.name);
                // First static String field read in saveConfig() is always passcodeHash
                for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                        sharedConfigDesc, saveConfigM.name, saveConfigM.paramDescs, sharedConfigDesc)) {
                    if ("Ljava/lang/String;".equals(rf.typeDesc)) {
                        ctx.addField("SharedConfig", "passcodeHash", rf.name);
                        break;
                    }
                }
            } else if (MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "saveConfig")) {
                ctx.addMethod("SharedConfig", "saveConfig", "saveConfig");
            }

            if (MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "getChatSwipeAction")) {
                ctx.addMethod("SharedConfig", "getChatSwipeAction", "getChatSwipeAction");
            } else if (chatSwipeField != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                    if (m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "I".equals(m.paramDescs[0]) && m.getInsnsSize() <= 80) {
                        boolean readsSwipe = false;
                        for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                                sharedConfigDesc, m.name, m.paramDescs, sharedConfigDesc)) {
                            if (chatSwipeField.equals(rf.name)) {
                                readsSwipe = true;
                                break;
                            }
                        }
                        if (readsSwipe) {
                            ctx.addMethod("SharedConfig", "getChatSwipeAction", m.name);
                            break;
                        }
                    }
                }
            }
            if (MappingContext.hasFieldNamed(scanner, sharedConfigDesc, "appLocked")) {
                ctx.addField("SharedConfig", "appLocked", "appLocked");
            }
            if (MappingContext.hasFieldNamed(scanner, sharedConfigDesc, "autoLockIn")) {
                ctx.addField("SharedConfig", "autoLockIn", "autoLockIn");
            }
            if (MappingContext.hasFieldNamed(scanner, sharedConfigDesc, "passcodeHash")) {
                ctx.addField("SharedConfig", "passcodeHash", "passcodeHash");
            }
        }

        // 3. NotificationsController#playInChatSound
        if (notifCtrlDesc != null) {
            String playSound = MappingContext.hasMethodNamed(scanner, notifCtrlDesc, "playInChatSound")
                    ? "playInChatSound" : null;
            if (playSound == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(notifCtrlDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                            && m.getInsnsSize() >= 45 && m.getInsnsSize() <= 110) {
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                notifCtrlDesc, m.name, m.paramDescs, "Landroid/media/AudioManager;")) {
                            if ("getRingerMode".equals(mr.name)) {
                                playSound = m.name;
                                break;
                            }
                        }
                        if (playSound != null) break;
                    }
                }
            }
            if (playSound != null) {
                ctx.addMethod("NotificationsController", "playInChatSound", playSound);
            }
        }

        // 4. MediaController playback controls (playNextMessageWithoutOrder, playNextMessage, playMessage)
        if (mediaCtrlDesc != null && msgObjDesc != null) {
            String playNextWO = MappingContext.hasMethodNamed(scanner, mediaCtrlDesc, "playNextMessageWithoutOrder")
                    ? "playNextMessageWithoutOrder" : null;
            String playMsg = MappingContext.hasMethodNamed(scanner, mediaCtrlDesc, "playMessage")
                    ? "playMessage" : null;
            if (playNextWO == null || playMsg == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(mediaCtrlDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "Z".equals(m.paramDescs[0]) && m.getInsnsSize() >= 180) {
                        String calledPlayMsg = null;
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                mediaCtrlDesc, m.name, m.paramDescs, mediaCtrlDesc)) {
                            if (mr.paramDescs.length == 1 && msgObjDesc.equals(mr.paramDescs[0])
                                    && "Z".equals(mr.returnDesc)) {
                                calledPlayMsg = mr.name;
                                break;
                            }
                        }
                        if (calledPlayMsg != null) {
                            if (playNextWO == null) playNextWO = m.name;
                            if (playMsg == null) playMsg = calledPlayMsg;
                            break;
                        }
                    }
                }
            }
            if (playMsg != null) {
                ctx.addMethod("MediaController", "playMessage", playMsg);
            }
            if (playNextWO != null) {
                ctx.addMethod("MediaController", "playNextMessageWithoutOrder", playNextWO);
            }
            if (MappingContext.hasMethodNamed(scanner, mediaCtrlDesc, "playNextMessage")) {
                ctx.addMethod("MediaController", "playNextMessage", "playNextMessage");
            }
            String playingField = MappingContext.hasFieldNamed(scanner, mediaCtrlDesc, "playingMessageObject")
                    ? "playingMessageObject" : null;
            if (playingField == null && playNextWO != null) {
                Map<String, Integer> moReads = new HashMap<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        mediaCtrlDesc, playNextWO, new String[]{"Z"}, mediaCtrlDesc)) {
                    if (msgObjDesc.equals(rf.typeDesc)) {
                        moReads.put(rf.name, moReads.getOrDefault(rf.name, 0) + 1);
                    }
                }
                int bestReads = 0;
                for (Map.Entry<String, Integer> e : moReads.entrySet()) {
                    if (e.getValue() > bestReads) {
                        bestReads = e.getValue();
                        playingField = e.getKey();
                    }
                }
            }
            if (playingField != null) {
                ctx.addField("MediaController", "playingMessageObject", playingField);
            }
        }

        // 5. ChatMessageCell#checkNeedDrawShareButton, drawReactionsLayout & hasReactionsToDraw
        if (chatCellDesc != null) {
            String shareM = MappingContext.hasMethodNamed(scanner, chatCellDesc, "checkNeedDrawShareButton")
                    ? "checkNeedDrawShareButton" : null;
            if (shareM == null && msgObjDesc != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                            && msgObjDesc.equals(m.paramDescs[0])
                            && m.getInsnsSize() >= 55 && m.getInsnsSize() <= 130) {
                        int msgObjBoolCalls = 0;
                        boolean callsConnMgr = false;
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                chatCellDesc, m.name, m.paramDescs, null)) {
                            if (msgObjDesc.equals(mr.ownerDesc) && "Z".equals(mr.returnDesc)) {
                                msgObjBoolCalls++;
                            } else if (mr.ownerDesc.contains("ConnectionsManager")) {
                                callsConnMgr = true;
                            }
                        }
                        if (msgObjBoolCalls >= 3 && !callsConnMgr) {
                            shareM = m.name;
                            break;
                        }
                    }
                }
            }
            if (shareM != null) {
                ctx.addMethod("ChatMessageCell", "checkNeedDrawShareButton", shareM);
            }

            String drawReactM = MappingContext.hasMethodNamed(scanner, chatCellDesc, "drawReactionsLayout")
                    ? "drawReactionsLayout" : null;
            if (drawReactM == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 3
                            && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])
                            && "F".equals(m.paramDescs[1])
                            && "Ljava/lang/Integer;".equals(m.paramDescs[2])) {
                        drawReactM = m.name;
                        break;
                    }
                }
            }
            if (drawReactM != null) {
                ctx.addMethod("ChatMessageCell", "drawReactionsLayout", drawReactM);
            }
            if (MappingContext.hasMethodNamed(scanner, chatCellDesc, "hasReactionsToDraw")) {
                ctx.addMethod("ChatMessageCell", "hasReactionsToDraw", "hasReactionsToDraw");
            }
        }

        // 6. PhotoViewer video seek, videoPlayer & mute (seekVideoOrWebTo is the shorter (J)->V method: ~20-50 insns)
        if (photoViewerDesc != null) {
            String seekMethod = null;
            if (MappingContext.hasMethodNamed(scanner, photoViewerDesc, "seekVideoOrWebTo")) {
                seekMethod = "seekVideoOrWebTo";
            } else {
                DexScanner.MethodInfo bestSeek = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "J".equals(m.paramDescs[0]) && m.getInsnsSize() >= 10 && m.getInsnsSize() <= 50) {
                        if (bestSeek == null || m.getInsnsSize() < bestSeek.getInsnsSize()) {
                            bestSeek = m;
                        }
                    }
                }
                if (bestSeek != null) {
                    seekMethod = bestSeek.name;
                }
            }
            if (seekMethod != null) {
                ctx.addMethod("PhotoViewer", "seekVideoOrWebTo", seekMethod);
                String videoPlayerField = null;
                String videoPlayerDesc = null;
                for (DexScanner.FieldInfo f : scanner.getFields(photoViewerDesc)) {
                    if (!f.isStatic && "videoPlayer".equals(f.name)) {
                        videoPlayerField = f.name;
                        videoPlayerDesc = f.typeDesc;
                        break;
                    }
                }
                if (videoPlayerField == null) {
                    // seekVideoOrWebTo reads videoPlayer and calls seekTo(J)V on it
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            photoViewerDesc, seekMethod, new String[]{"J"}, photoViewerDesc)) {
                        if (rf.typeDesc.startsWith("L") && !rf.typeDesc.startsWith("Ljava/") && !rf.typeDesc.startsWith("Landroid/")) {
                            boolean hasSeekTo = false;
                            for (DexScanner.MethodInfo vm : scanner.getMethods(rf.typeDesc)) {
                                if (!vm.isStatic && "V".equals(vm.returnDesc) && vm.paramDescs.length == 1 && "J".equals(vm.paramDescs[0])) {
                                    hasSeekTo = true;
                                    break;
                                }
                            }
                            if (hasSeekTo) {
                                videoPlayerField = rf.name;
                                videoPlayerDesc = rf.typeDesc;
                                break;
                            }
                        }
                    }
                }
                if (videoPlayerField != null) {
                    ctx.addField("PhotoViewer", "videoPlayer", videoPlayerField);
                }
                if (videoPlayerDesc != null) {
                    ctx.addClass(ClassNames.VIDEO_PLAYER, videoPlayerDesc);
                    String setPlayWhenReadyName = MappingContext.hasMethodNamed(scanner, videoPlayerDesc, "setPlayWhenReady")
                            ? "setPlayWhenReady" : null;
                    if (setPlayWhenReadyName == null) {
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                "Lorg/telegram/ui/LaunchActivity;", "onPause", new String[0], videoPlayerDesc)) {
                            if (ref.paramDescs.length == 1 && "Z".equals(ref.paramDescs[0])
                                    && "V".equals(ref.returnDesc)) {
                                setPlayWhenReadyName = ref.name;
                                break;
                            }
                        }
                    }
                    if (setPlayWhenReadyName != null) {
                        ctx.addMethod("VideoPlayer", "setPlayWhenReady", setPlayWhenReadyName);
                    }
                }
            }
            String pvOnStopName = null;
            for (DexScanner.MethodInfo pm : scanner.getMethods(photoViewerDesc)) {
                if (!pm.isStatic && pm.codeOff != 0 && "V".equals(pm.returnDesc) && pm.paramDescs.length == 0
                        && ("onStop".equals(pm.name)
                        || pm.usesString("PhotoViewer: onStop in multi-window mode, keep playing"))) {
                    pvOnStopName = pm.name;
                    break;
                }
            }
            if (pvOnStopName == null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        "Lorg/telegram/ui/LaunchActivity;", "onStop", new String[0], photoViewerDesc)) {
                    if (ref.paramDescs.length == 0 && "V".equals(ref.returnDesc)) {
                        pvOnStopName = ref.name;
                        break;
                    }
                }
            }
            if (pvOnStopName != null) {
                ctx.addMethod("PhotoViewer", "onStop", pvOnStopName);
            }
            if (MappingContext.hasFieldNamed(scanner, photoViewerDesc, "muteVideo")) {
                ctx.addField("PhotoViewer", "muteVideo", "muteVideo");
            }
            if (MappingContext.hasMethodNamed(scanner, photoViewerDesc, "updateMuteButton")) {
                ctx.addMethod("PhotoViewer", "updateMuteButton", "updateMuteButton");
            }
        }

        // 7. Wave 2 targets: ThemeColors (AMOLED key mapper), EmulatorDetector, ReactionsEffectOverlay,
        // ChatAttachAlertPhotoLayout, PasscodeView, TranslateController, ChatMessageCell#drawTime, EnterView#updateSendAsButton
        String themeMapper = scanner.findClassByPredicate(null, null, (d, fs, ms) -> {
            for (DexScanner.MethodInfo m : ms) {
                if (m.usesString("windowBackgroundWhite") && m.usesString("actionBarDefault")
                        && "Landroid/util/SparseArray;".equals(m.returnDesc) && m.isStatic && m.paramDescs.length == 0) {
                    return true;
                }
            }
            return false;
        });
        if (themeMapper != null) {
            ctx.addClass(ClassNames.THEME_KEY_MAPPER, themeMapper);
        }

        // EmulatorDetector (org.telegram.messenger.EmuDetector) — verified 19/19 APKs
        String emuCls = MappingContext.hasClass(scanner, "Lorg/telegram/messenger/EmuDetector;")
                ? "Lorg/telegram/messenger/EmuDetector;"
                : scanner.findClassByStrings(null, null, "goldfish", "ranchu", "vbox86");
        if (emuCls != null) {
            ctx.addClass(ClassNames.EMULATOR_DETECTOR, emuCls);
            String detectM = MappingContext.hasZeroArgMethodNamed(scanner, emuCls, "detect")
                    ? "detect" : null;
            if (detectM == null) {
                // On R8-inlined builds (official/plus/nekogram/nagram/mercury/momo), checkBasic is inlined
                // into detect(), making detect() the single largest instance ()Z method (>= 300 insns).
                DexScanner.MethodInfo largestInst = null;
                Map<String, DexScanner.MethodInfo> instBoolByName = new HashMap<>();
                for (DexScanner.MethodInfo m : scanner.getMethods(emuCls)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                        instBoolByName.put(m.name, m);
                        if (largestInst == null || m.getInsnsSize() > largestInst.getInsnsSize()) {
                            largestInst = m;
                        }
                    }
                }
                if (largestInst != null && largestInst.getInsnsSize() >= 300) {
                    detectM = largestInst.name;
                } else {
                    // On non-inlined obfuscated builds (Forkgram/Cherrygram), detect() (~45-70 insns) calls
                    // both checkBasic (>= 200 insns) and checkAdvanced (>= 70 insns).
                    for (DexScanner.MethodInfo m : instBoolByName.values()) {
                        int sz = m.getInsnsSize();
                        if (sz < 25 || sz > 90) continue;
                        boolean callsBasic = false;
                        boolean callsAdvanced = false;
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                emuCls, m.name, m.paramDescs, emuCls)) {
                            if (ref.paramDescs.length == 0 && "Z".equals(ref.returnDesc) && !ref.name.equals(m.name)) {
                                DexScanner.MethodInfo target = instBoolByName.get(ref.name);
                                if (target != null) {
                                    int tsz = target.getInsnsSize();
                                    if (tsz >= 200) callsBasic = true;
                                    else if (tsz >= 70 && tsz < 150) callsAdvanced = true;
                                }
                            }
                        }
                        if (callsBasic && callsAdvanced) {
                            detectM = m.name;
                            break;
                        }
                    }
                }
            }
            if (detectM != null) {
                ctx.addMethod("EmulatorDetector", "detect", detectM);
            }
        }

        // ContactAddActivity & CheckBoxCell#setChecked
        String contactAddDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/ContactAddActivity;")
                ? "Lorg/telegram/ui/ContactAddActivity;" : null;
        final String[] bestCheckBoxCell = new String[1];
        final String[] bestCheckBoxSetChecked = new String[1];
        if (contactAddDesc == null && baseFragmentDesc != null) {
            final String[] bestCa = new String[1];
            final int[] bestCaFields = new int[]{Integer.MAX_VALUE};
            scanner.findClassByPredicate(null, baseFragmentDesc, (d, fs, ms) -> {
                if (fs.size() > 60 || ms.size() > 60) return false;
                boolean hasAdd = false, hasPhone = false, hasUserId = false;
                for (DexScanner.MethodInfo m : ms) {
                    if (!hasAdd && m.usesString("addContact")) hasAdd = true;
                    if (!hasPhone && m.usesString("phone")) hasPhone = true;
                    if (!hasUserId && m.usesString("user_id")) hasUserId = true;
                }
                if (!hasAdd || !hasPhone || !hasUserId) return false;
                if (fs.size() < bestCaFields[0]) {
                    bestCaFields[0] = fs.size();
                    bestCa[0] = d;
                }
                return false;
            });
            contactAddDesc = bestCa[0];
        }
        if (contactAddDesc != null) {
            ctx.addClass(ClassNames.CONTACT_ADD_ACTIVITY, contactAddDesc);
            for (DexScanner.FieldInfo f : scanner.getFields(contactAddDesc)) {
                if (f.isStatic || !scanner.isSubclassOf(f.typeDesc, "Landroid/widget/FrameLayout;")) continue;
                for (DexScanner.MethodInfo cm : scanner.getMethods(f.typeDesc)) {
                    if (!cm.isStatic && "V".equals(cm.returnDesc) && cm.paramDescs.length == 2
                            && "Z".equals(cm.paramDescs[0]) && "Z".equals(cm.paramDescs[1])) {
                        if ("setChecked".equals(cm.name)) {
                            bestCheckBoxCell[0] = f.typeDesc;
                            bestCheckBoxSetChecked[0] = "setChecked";
                            break;
                        }
                        if (bestCheckBoxSetChecked[0] == null && cm.getInsnsSize() >= 40 && cm.getInsnsSize() <= 150) {
                            bestCheckBoxCell[0] = f.typeDesc;
                            bestCheckBoxSetChecked[0] = cm.name;
                        }
                    }
                }
                if ("setChecked".equals(bestCheckBoxSetChecked[0])) break;
            }
            if (bestCheckBoxSetChecked[0] != null) {
                ctx.addMethod("CheckBoxCell", "setChecked", bestCheckBoxSetChecked[0]);
            }
        }

        // PasscodeView & PasscodeView#processDone(Z)V (anchored via SharedConfig#checkPasscode caller)
        String passcodeViewDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/PasscodeView;")
                ? "Lorg/telegram/ui/Components/PasscodeView;" : null;
        String processDoneM = passcodeViewDesc != null && MappingContext.hasMethodNamed(scanner, passcodeViewDesc, "processDone")
                ? "processDone" : null;
        String checkPassM = ctx.methodMap.get("SharedConfig#checkPasscode");
        if ((passcodeViewDesc == null || processDoneM == null) && sharedConfigDesc != null && checkPassM != null) {
            final String fSc = sharedConfigDesc;
            final String fCp = checkPassM;
            final String[] foundPv = new String[2];
            scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (d, fs, ms) -> {
                for (DexScanner.MethodInfo m : ms) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                            || !"Z".equals(m.paramDescs[0]) || m.getInsnsSize() < 80) {
                        continue;
                    }
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(d, m.name, m.paramDescs, fSc)) {
                        if (fCp.equals(ref.name)) {
                            foundPv[0] = d;
                            foundPv[1] = m.name;
                            return true;
                        }
                    }
                }
                return false;
            });
            if (passcodeViewDesc == null && foundPv[0] != null) passcodeViewDesc = foundPv[0];
            if (processDoneM == null && foundPv[1] != null) processDoneM = foundPv[1];
        }
        if (passcodeViewDesc != null) {
            ctx.addClass(ClassNames.PASSCODE_VIEW, passcodeViewDesc);
            if (processDoneM != null) {
                ctx.addMethod("PasscodeView", "processDone", processDoneM);
            }
        }

        final String[] reoShow = new String[1];
        String reoCls = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/Reactions/ReactionsEffectOverlay;")
                ? "Lorg/telegram/ui/Components/Reactions/ReactionsEffectOverlay;" : null;
        if (reoCls == null) {
            reoCls = scanner.findClassByPredicate(null, null, (d, fs, ms) -> {
                for (DexScanner.MethodInfo m : ms) {
                    if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 9
                            && "Landroid/view/View;".equals(m.paramDescs[2])
                            && "Landroid/view/View;".equals(m.paramDescs[3])
                            && "F".equals(m.paramDescs[4]) && "F".equals(m.paramDescs[5])
                            && "I".equals(m.paramDescs[7]) && "I".equals(m.paramDescs[8])) {
                        reoShow[0] = m.name;
                        return true;
                    }
                }
                return false;
            });
        } else if (MappingContext.hasMethodNamed(scanner, reoCls, "show")) {
            reoShow[0] = "show";
        }
        if (reoCls != null) {
            ctx.addClass(ClassNames.REACTIONS_EFFECT_OVERLAY, reoCls);
            if (reoShow[0] != null) {
                ctx.addMethod("ReactionsEffectOverlay", "show", reoShow[0]);
            }
        }

        // ChatMessageCell#drawTime(Canvas, F, Z) / R8-reordered (F, Canvas, Z) & drawTimeInternal
        if (chatCellDesc != null) {
            String drawTimeInternalM = MappingContext.hasMethodNamed(scanner, chatCellDesc, "drawTimeInternal")
                    ? "drawTimeInternal" : null;
            if (drawTimeInternalM == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 7
                            && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])
                            && "F".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2])
                            && "Landroid/text/StaticLayout;".equals(m.paramDescs[4])
                            && m.getInsnsSize() >= 1000) {
                        drawTimeInternalM = m.name;
                        break;
                    }
                }
            }
            if (drawTimeInternalM != null) {
                ctx.addMethod("ChatMessageCell", "drawTimeInternal", drawTimeInternalM);
            }
            String drawTimeM = MappingContext.hasMethodNamed(scanner, chatCellDesc, "drawTime")
                    ? "drawTime" : null;
            if (drawTimeM == null && drawTimeInternalM != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 3) continue;
                    boolean sigStd = "Landroid/graphics/Canvas;".equals(m.paramDescs[0])
                            && "F".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2]);
                    boolean sigReordered = "F".equals(m.paramDescs[0])
                            && "Landroid/graphics/Canvas;".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2]);
                    if (!sigStd && !sigReordered) continue;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            chatCellDesc, m.name, m.paramDescs, chatCellDesc)) {
                        if (drawTimeInternalM.equals(ref.name)) {
                            drawTimeM = m.name;
                            break;
                        }
                    }
                    if (drawTimeM != null) break;
                }
            }
            if (drawTimeM != null) {
                ctx.addMethod("ChatMessageCell", "drawTime", drawTimeM);
            }
        }

        // ChatActivityEnterView#updateSendAsButton(Z, Z)
        String enterDesc = ctx.resolvedDescOrRaw(ClassNames.CHAT_ACTIVITY_ENTER_VIEW);
        if (enterDesc != null) {
            if (MappingContext.hasMethodNamed(scanner, enterDesc, "updateSendAsButton")) {
                ctx.addMethod("ChatActivityEnterView", "updateSendAsButton", "updateSendAsButton");
            }
        }

        // ChatAttachAlertPhotoLayout#checkCamera(Z), #onShow(AttachAlertLayout), #openCamera*
        String photoLayoutDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/ChatAttachAlertPhotoLayout;")
                ? "Lorg/telegram/ui/Components/ChatAttachAlertPhotoLayout;" : null;
        final String[] checkCamM = new String[1];
        if (photoLayoutDesc == null) {
            photoLayoutDesc = scanner.findClassByPredicate(null, null, (d, fs, ms) -> {
                for (DexScanner.MethodInfo m : ms) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "Z".equals(m.paramDescs[0]) && m.usesString("android.permission.CAMERA")
                            && m.getInsnsSize() >= 80 && m.getInsnsSize() <= 350) {
                        checkCamM[0] = m.name;
                        return true;
                    }
                }
                return false;
            });
        } else if (MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "checkCamera")) {
            checkCamM[0] = "checkCamera";
        } else {
            for (DexScanner.MethodInfo m : scanner.getMethods(photoLayoutDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                        && "Z".equals(m.paramDescs[0]) && m.usesString("android.permission.CAMERA")) {
                    checkCamM[0] = m.name;
                    break;
                }
            }
        }
        if (photoLayoutDesc != null) {
            ctx.addClass(ClassNames.CHAT_ATTACH_ALERT_PHOTO_LAYOUT, photoLayoutDesc);
            if (checkCamM[0] != null) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "checkCamera", checkCamM[0]);
            }
            String onShowM = MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "onShow")
                    ? "onShow" : null;
            if (onShowM == null) {
                String plSuper = scanner.getSuperClass(photoLayoutDesc);
                if (plSuper != null && !"Ljava/lang/Object;".equals(plSuper)) {
                    onShowM = scanner.findSingleMethod(photoLayoutDesc, false, "V", plSuper);
                }
            }
            if (onShowM != null) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "onShow", onShowM);
            }
            if (MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "openCameraByClick")) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "openCameraByClick", "openCameraByClick");
            }
            if (MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "openCameraWithPermissionCheck")) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "openCameraWithPermissionCheck", "openCameraWithPermissionCheck");
            }
            if (MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "openCamera")) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "openCamera", "openCamera");
            }
            if (MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "showCamera")) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "showCamera", "showCamera");
            }
        }
    }
}
