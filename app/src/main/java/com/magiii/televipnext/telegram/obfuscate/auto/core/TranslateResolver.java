package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
        if (tcDesc == null && baseControllerDesc != null) {
            // Forks extending BaseController via an intermediate subclass (e.g. Turrit DialogsTranslateController)
            tcDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (!scanner.isSubclassOf(desc, baseControllerDesc)) return false;
                for (DexScanner.MethodInfo m : methods) {
                    if (m.usesString("translating_dialog_languages2")) return true;
                }
                return false;
            });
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
        String getClientUidMethod = ctx.methodMap.get("UserConfig#getClientUserId");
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
                        && !readsInstanceFieldOfType(scanner, tcDesc, m, "Landroid/util/LongSparseArray;")
                        && !(userConfigDesc != null && getClientUidMethod != null
                                && callsMethodNamed(scanner, tcDesc, m, userConfigDesc, getClientUidMethod))
                        && (m.readsFieldNamed("autotranslation")
                        || (userConfigDesc != null && isPremiumMethod != null
                        && callsMethodNamed(scanner, tcDesc, m, userConfigDesc, isPremiumMethod)))) {
                    feat1 = m.name;
                }
            }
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

        // isLanguageRestricted(String) -> Z (TG 13.4+ replacement for per-message translate gate)
        String isLangRestricted = MappingContext.hasMethodNamed(scanner, tcDesc, "isLanguageRestricted")
                ? "isLanguageRestricted"
                : null;
        if (isLangRestricted == null) {
            List<DexScanner.MethodInfo> strBoolCands = new ArrayList<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                if ("Z".equals(m.returnDesc)
                        && m.paramDescs.length == 1 && "Ljava/lang/String;".equals(m.paramDescs[0])) {
                    strBoolCands.add(m);
                }
            }
            if (strBoolCands.size() == 1) {
                isLangRestricted = strBoolCands.get(0).name;
            } else {
                for (DexScanner.MethodInfo m : strBoolCands) {
                    if (callsAndroidTextUtilsEquals(scanner, tcDesc, m) || callsSetContains(scanner, tcDesc, m)) {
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

        // Fallback for Telegraph / Nekogram where UserConfig#isPremium check inside isFeatureAvailable() is stubbed or static
        if (feat0 == null) {
            if (isDialogTranslatable != null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        tcDesc, isDialogTranslatable, new String[]{"J"}, tcDesc)) {
                    if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 0
                            && !ref.name.equals(isChatEnabled) && !ref.name.equals(isContextEnabled)) {
                        feat0 = ref.name;
                        break;
                    }
                }
            }
            if (feat0 == null && isChatEnabled != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                            && !m.name.equals(isChatEnabled) && !m.name.equals(isContextEnabled)
                            && m.getInsnsSize() <= 45
                            && callsMethodNamed(scanner, tcDesc, m, tcDesc, isChatEnabled)) {
                        feat0 = m.name;
                        break;
                    }
                }
            }
        }
        if (feat0 != null) {
            ctx.addMethod("TranslateController", "isFeatureAvailable0", feat0);
        }

        resolveBubbleTranslationMethods(ctx, scanner, tcDesc, msgObjDesc);
        String isTranslatingDialog = ctx.methodMap.get("TranslateController#isTranslatingDialog");
        String toggleMethod = resolveToggleTranslatingDialog(ctx, scanner, tcDesc, isTranslatingDialog);
        resolveWholeChatTranslatePremiumGates(
                ctx, scanner, tcDesc, userConfigDesc, isPremiumMethod,
                isDialogTranslatable, isDialogHidden, toggleMethod);
        resolveRestrictedLanguagesSelectActivity(ctx, scanner, tcDesc, isLangRestricted);
        resolveLanguageDetector(ctx, scanner, tcDesc);
    }

    private static String resolveToggleTranslatingDialog(
            MappingContext ctx,
            DexScanner scanner,
            String tcDesc,
            String isTranslatingDialog) {
        String match = null;
        DexScanner.MethodInfo uniqueCand = null;
        int candCount = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc)
                    || m.paramDescs.length != 2
                    || !"J".equals(m.paramDescs[0])
                    || !"Z".equals(m.paramDescs[1])) {
                continue;
            }
            if ("toggleTranslatingDialog".equals(m.name)) {
                match = m.name;
                break;
            }
            candCount++;
            uniqueCand = m;
            if (match == null && isTranslatingDialog != null
                    && callsMethodNamed(scanner, tcDesc, m, tcDesc, isTranslatingDialog)) {
                match = m.name;
            }
        }
        if (match == null && candCount == 1 && uniqueCand != null) {
            match = uniqueCand.name;
        }
        if (match != null) {
            ctx.addMethod("TranslateController", "toggleTranslatingDialog", match);
        }
        return match;
    }

    private static void resolveWholeChatTranslatePremiumGates(
            MappingContext ctx,
            DexScanner scanner,
            String tcDesc,
            String userConfigDesc,
            String isPremiumMethod,
            String isDialogTranslatable,
            String isDialogHidden,
            String toggleMethod) {
        if (userConfigDesc == null || isPremiumMethod == null) return;
        final String caDesc = ctx.resolvedDescOrRaw(ClassNames.CHAT_ACTIVITY);
        final Map<DexScanner.DexPart, int[]> midCache = new IdentityHashMap<>();
        final Set<String> gates = new LinkedHashSet<>();

        scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (tcDesc.equals(desc)
                    || desc.startsWith("Ljava/")
                    || desc.startsWith("Landroid/")
                    || desc.startsWith("Landroidx/")
                    || desc.startsWith("Lkotlin/")
                    || desc.startsWith("Lcom/google/")) {
                return false;
            }
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic || m.codeOff == 0 || !"V".equals(m.returnDesc)) continue;
                int[] mids = midCache.get(m.dex);
                if (mids == null) {
                    mids = new int[]{
                            scanner.findMethodId(m.dex, userConfigDesc, isPremiumMethod, "Z"),
                            toggleMethod != null
                                    ? scanner.findMethodId(m.dex, tcDesc, toggleMethod, "Z", "J", "Z")
                                    : -1,
                            isDialogTranslatable != null
                                    ? scanner.findMethodId(m.dex, tcDesc, isDialogTranslatable, "Z", "J")
                                    : -1,
                            isDialogHidden != null
                                    ? scanner.findMethodId(m.dex, tcDesc, isDialogHidden, "Z", "J")
                                    : -1
                    };
                    midCache.put(m.dex, mids);
                }
                if (mids[0] < 0) continue;

                boolean isPinnedUpdate = desc.equals(caDesc)
                        && "V".equals(m.returnDesc)
                        && m.paramDescs.length == 1
                        && "Z".equals(m.paramDescs[0])
                        && (m.usesString("dialog_show_translate_count")
                        || (mids[2] >= 0 && scanner.countCallsToMethodId(m, mids[2]) > 0)
                        || (mids[3] >= 0 && scanner.countCallsToMethodId(m, mids[3]) > 0));
                boolean usesChatBtn = m.usesString("translate_chat_button");
                boolean usesShowCountSmall = m.paramDescs.length <= 2
                        && m.usesString("dialog_show_translate_count");
                boolean callsToggle = mids[1] >= 0 && scanner.countCallsToMethodId(m, mids[1]) > 0;

                if (!isPinnedUpdate && !usesChatBtn && !usesShowCountSmall && !callsToggle) {
                    continue;
                }
                int maxInsns = isPinnedUpdate ? 5000 : 2000;
                if (m.getInsnsSize() > maxInsns) continue;
                int premCalls = scanner.countCallsToMethodId(m, mids[0]);
                if (premCalls > 0 && premCalls <= 4) {
                    gates.add(DexScanner.descToJava(desc) + "#" + m.name + "#" + m.paramDescs.length);
                }
            }
            return false;
        });

        if (!gates.isEmpty()) {
            ctx.addMethod("TranslateController", "wholeChatPremiumGates", String.join(";", gates));
        }
    }

    private static void resolveBubbleTranslationMethods(
            MappingContext ctx,
            DexScanner scanner,
            String tcDesc,
            String msgObjDesc) {
        String isTranslatingDialog = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                continue;
            }
            if ("isTranslatingDialog".equals(m.name)) {
                isTranslatingDialog = m.name;
                break;
            }
            if (isTranslatingDialog == null && m.getInsnsSize() <= 80
                    && readsInstanceFieldOfType(scanner, tcDesc, m, "Landroid/util/LongSparseArray;")) {
                isTranslatingDialog = m.name;
            }
        }
        if (isTranslatingDialog != null) {
            ctx.addMethod("TranslateController", "isTranslatingDialog", isTranslatingDialog);
        }

        if (msgObjDesc != null) {
            String isTranslating = null;
            List<DexScanner.MethodInfo> moBoolCands = new ArrayList<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc)
                        && m.paramDescs.length == 1 && msgObjDesc.equals(m.paramDescs[0])) {
                    if ("isTranslating".equals(m.name)) {
                        isTranslating = m.name;
                        break;
                    }
                    moBoolCands.add(m);
                }
            }
            if (isTranslating == null) {
                if (moBoolCands.size() == 1) {
                    isTranslating = moBoolCands.get(0).name;
                } else if (isTranslatingDialog != null) {
                    for (DexScanner.MethodInfo m : moBoolCands) {
                        if (callsMethodNamed(scanner, tcDesc, m, tcDesc, isTranslatingDialog)) {
                            isTranslating = m.name;
                            break;
                        }
                    }
                }
            }
            if (isTranslating != null) {
                ctx.addMethod("TranslateController", "isTranslating", isTranslating);
            }

            String msgMediaDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_MESSAGE_MEDIA);
            String widgetMediaDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$TL_messageMediaWidget");
            String isTranslatable = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                if (!m.isStatic || !"Z".equals(m.returnDesc) || !"isTranslatable".equals(m.name)) {
                    continue;
                }
                if ((m.paramDescs.length == 1 && msgObjDesc.equals(m.paramDescs[0]))
                        || (m.paramDescs.length == 2 && msgObjDesc.equals(m.paramDescs[0])
                        && "Z".equals(m.paramDescs[1]))) {
                    isTranslatable = m.name;
                    break;
                }
            }
            if (isTranslatable == null) {
                isTranslatable = findIsTranslatableCandidate(
                        scanner, tcDesc, msgObjDesc, msgMediaDesc, widgetMediaDesc, 1);
            }
            if (isTranslatable == null) {
                // Nekogram adds a trailing boolean parameter: isTranslatable(MessageObject, boolean)
                isTranslatable = findIsTranslatableCandidate(
                        scanner, tcDesc, msgObjDesc, msgMediaDesc, widgetMediaDesc, 2);
            }
            if (isTranslatable != null) {
                ctx.addMethod("TranslateController", "isTranslatable", isTranslatable);
            }
        }

        String getDialogTranslateTo = null;
        String outsideFallback = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
            if (m.isStatic || !"Ljava/lang/String;".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                continue;
            }
            if ("getDialogTranslateTo".equals(m.name)) {
                getDialogTranslateTo = m.name;
                break;
            }
            if (m.getInsnsSize() < 25) {
                continue;
            }
            if (m.usesString("nb") || m.usesString("no")) {
                getDialogTranslateTo = m.name;
            } else if (outsideFallback == null && callsOutsideOwner(scanner, tcDesc, m)) {
                outsideFallback = m.name;
            }
        }
        if (getDialogTranslateTo == null) {
            getDialogTranslateTo = outsideFallback;
        }
        if (getDialogTranslateTo != null) {
            ctx.addMethod("TranslateController", "getDialogTranslateTo", getDialogTranslateTo);
        }
    }

    private static String findIsTranslatableCandidate(
            DexScanner scanner,
            String tcDesc,
            String msgObjDesc,
            String msgMediaDesc,
            String widgetMediaDesc,
            int paramCount) {
        for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
            if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != paramCount
                    || !msgObjDesc.equals(m.paramDescs[0])) {
                continue;
            }
            if (paramCount == 2 && !"Z".equals(m.paramDescs[1])) {
                continue;
            }
            if (m.readsFieldNamed("summary_from_language") || m.usesString("summary_from_language")) {
                continue;
            }
            boolean checksWidget = m.checksInstanceOf(widgetMediaDesc)
                    || m.checksInstanceOf("Lorg/telegram/tgnet/TLRPC$TL_messageMediaWidget;");
            boolean hasVoice = m.readsFieldNamed("voiceTranscriptionOpen")
                    || m.usesString("voiceTranscriptionOpen");
            boolean callsGetMedia = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    tcDesc, m.name, m.paramDescs, msgObjDesc)) {
                if (ref.paramDescs.length == 1 && msgObjDesc.equals(ref.paramDescs[0])
                        && ref.returnDesc != null
                        && (ref.returnDesc.equals(msgMediaDesc)
                        || (ref.returnDesc.startsWith("L")
                        && !ref.returnDesc.startsWith("Ljava/")
                        && !ref.returnDesc.startsWith("Landroid/")))) {
                    callsGetMedia = true;
                    break;
                }
            }
            if (callsGetMedia || checksWidget || hasVoice) {
                return m.name;
            }
        }
        return null;
    }

    private static boolean readsInstanceFieldOfType(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m, String typeDesc) {
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                ownerDesc, m.name, m.paramDescs, ownerDesc)) {
            if (typeDesc.equals(rf.typeDesc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean callsOutsideOwner(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m) {
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                ownerDesc, m.name, m.paramDescs, null)) {
            if (!ownerDesc.equals(ref.ownerDesc)) {
                return true;
            }
        }
        return false;
    }

    private static void resolveRestrictedLanguagesSelectActivity(
            MappingContext ctx,
            DexScanner scanner,
            String tcDesc,
            String isLangRestricted) {
        String rlsaDesc = null;
        String rlsaMethod = null;
        String rawRlsaDesc = "Lorg/telegram/ui/RestrictedLanguagesSelectActivity;";
        if (MappingContext.hasClass(scanner, rawRlsaDesc)) {
            for (DexScanner.MethodInfo m : scanner.getMethods(rawRlsaDesc)) {
                if (m.isStatic && "getRestrictedLanguages".equals(m.name) && m.paramDescs.length == 0
                        && ("Ljava/util/HashSet;".equals(m.returnDesc) || "Ljava/util/Set;".equals(m.returnDesc))) {
                    rlsaDesc = rawRlsaDesc;
                    rlsaMethod = m.name;
                    break;
                }
            }
        }
        if (rlsaDesc == null && isLangRestricted != null && tcDesc != null) {
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    tcDesc, isLangRestricted, new String[]{"Ljava/lang/String;"}, null)) {
                if (ref.paramDescs.length == 0
                        && ("Ljava/util/HashSet;".equals(ref.returnDesc) || "Ljava/util/Set;".equals(ref.returnDesc))
                        && !ref.ownerDesc.startsWith("Ljava/") && !ref.ownerDesc.startsWith("Landroid/")) {
                    rlsaDesc = ref.ownerDesc;
                    rlsaMethod = ref.name;
                    break;
                }
            }
        }
        if (rlsaDesc == null) {
            final String[] uniqueHit = new String[2];
            final boolean[] multiHit = new boolean[]{false};
            scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (desc.startsWith("Landroidx/") || desc.startsWith("Lcom/google/")) return false;
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic || m.paramDescs.length != 0) continue;
                    if (!"Ljava/util/HashSet;".equals(m.returnDesc) && !"Ljava/util/Set;".equals(m.returnDesc)) continue;
                    int insns = m.getInsnsSize();
                    if (insns < 25 || insns > 95) continue;
                    boolean callsGetStringSet = false;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            desc, m.name, m.paramDescs, "Landroid/content/SharedPreferences;")) {
                        if ("getStringSet".equals(ref.name)) {
                            callsGetStringSet = true;
                            break;
                        }
                    }
                    if (callsGetStringSet) {
                        if (uniqueHit[0] == null) {
                            uniqueHit[0] = desc;
                            uniqueHit[1] = m.name;
                        } else {
                            multiHit[0] = true;
                            return true;
                        }
                    }
                }
                return false;
            });
            if (!multiHit[0] && uniqueHit[0] != null) {
                rlsaDesc = uniqueHit[0];
                rlsaMethod = uniqueHit[1];
            }
        }
        if (rlsaDesc != null && rlsaMethod != null) {
            ctx.addClass(ClassNames.RESTRICTED_LANGUAGES_SELECT_ACTIVITY, rlsaDesc);
            ctx.addMethod("RestrictedLanguagesSelectActivity", "getRestrictedLanguages", rlsaMethod);
        }
    }

    /**
     * Resolves Telegram's on-device MLKit {@code LanguageDetector} class and its static
     * {@code detectLanguage(String, StringCallback, ExceptionCallback[, boolean])} entry point.
     * FOSS clients without bundled MLKit cleanly leave this unmapped and fall back to Android's
     * built-in {@code TextClassifier#detectLanguage} at runtime.
     */
    private static void resolveLanguageDetector(
            MappingContext ctx,
            DexScanner scanner,
            String tcDesc) {
        String ldDesc = null;
        String detectMethod = null;

        String exactDesc = "Lorg/telegram/messenger/LanguageDetector;";
        if (MappingContext.hasClass(scanner, exactDesc)) {
            DexScanner.MethodInfo best = findLanguageDetectorMethod(scanner, exactDesc);
            if (best != null) {
                ldDesc = exactDesc;
                detectMethod = best.name;
            }
        }

        if (ldDesc == null && tcDesc != null) {
            int bestParams = Integer.MAX_VALUE;
            for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        tcDesc, m.name, m.paramDescs, null)) {
                    if (!"V".equals(ref.returnDesc)
                            || (ref.paramDescs.length != 3 && ref.paramDescs.length != 4)
                            || !"Ljava/lang/String;".equals(ref.paramDescs[0])
                            || (ref.paramDescs.length == 4 && !"Z".equals(ref.paramDescs[3]))) {
                        continue;
                    }
                    if (!isSingleMethodCallback(scanner, ref.paramDescs[1], "Ljava/lang/String;")
                            || !isSingleMethodCallback(scanner, ref.paramDescs[2], "Ljava/lang/Exception;")) {
                        continue;
                    }
                    DexScanner.MethodInfo target = findStaticMethod(
                            scanner, ref.ownerDesc, ref.name, ref.paramDescs);
                    if (target == null) continue;
                    boolean verified = false;
                    for (DexScanner.MethodRef inner : scanner.getCalledMethodsInMethod(
                            ref.ownerDesc, target.name, target.paramDescs, null)) {
                        if ("addOnSuccessListener".equals(inner.name)
                                || ref.ownerDesc.equals(inner.ownerDesc)) {
                            verified = true;
                            break;
                        }
                    }
                    if (verified && ref.paramDescs.length < bestParams) {
                        ldDesc = ref.ownerDesc;
                        detectMethod = ref.name;
                        bestParams = ref.paramDescs.length;
                        if (bestParams == 3) break;
                    }
                }
                if (bestParams == 3) break;
            }
        }

        if (ldDesc != null && detectMethod != null) {
            ctx.addClass(ClassNames.LANGUAGE_DETECTOR, ldDesc);
            ctx.addMethod("LanguageDetector", "detectLanguage", detectMethod);
        }
    }

    private static DexScanner.MethodInfo findLanguageDetectorMethod(DexScanner scanner, String ldDesc) {
        DexScanner.MethodInfo best = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(ldDesc)) {
            if (!m.isStatic || !"V".equals(m.returnDesc)
                    || (m.paramDescs.length != 3 && m.paramDescs.length != 4)
                    || !"Ljava/lang/String;".equals(m.paramDescs[0])
                    || (m.paramDescs.length == 4 && !"Z".equals(m.paramDescs[3]))) {
                continue;
            }
            if (!isSingleMethodCallback(scanner, m.paramDescs[1], "Ljava/lang/String;")
                    || !isSingleMethodCallback(scanner, m.paramDescs[2], "Ljava/lang/Exception;")) {
                continue;
            }
            if ("detectLanguage".equals(m.name) && m.paramDescs.length == 3) {
                return m;
            }
            if (best == null || m.paramDescs.length < best.paramDescs.length) {
                best = m;
            }
        }
        return best;
    }

    private static boolean isSingleMethodCallback(
            DexScanner scanner, String typeDesc, String expectedParamDesc) {
        if (typeDesc == null || !typeDesc.startsWith("L")
                || typeDesc.startsWith("Ljava/") || typeDesc.startsWith("Landroid/")) {
            return false;
        }
        List<DexScanner.MethodInfo> ms = scanner.getMethods(typeDesc);
        if (ms.size() != 1) return false;
        DexScanner.MethodInfo cb = ms.get(0);
        return !cb.isStatic && "V".equals(cb.returnDesc)
                && cb.paramDescs.length == 1 && expectedParamDesc.equals(cb.paramDescs[0]);
    }

    private static DexScanner.MethodInfo findStaticMethod(
            DexScanner scanner, String ownerDesc, String name, String[] paramDescs) {
        for (DexScanner.MethodInfo m : scanner.getMethods(ownerDesc)) {
            if (m.isStatic && name.equals(m.name) && java.util.Arrays.equals(m.paramDescs, paramDescs)) {
                return m;
            }
        }
        return null;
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
