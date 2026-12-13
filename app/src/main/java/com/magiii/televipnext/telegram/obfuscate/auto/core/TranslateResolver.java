package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Resolves obfuscated {@code TranslateController} methods and fields.
 */
public final class TranslateResolver {

    private TranslateResolver() {}

    public static void resolveTranslateController(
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

}
