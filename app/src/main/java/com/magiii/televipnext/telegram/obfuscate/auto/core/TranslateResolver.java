package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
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
        String feat1DialogMethods = null;
        if (feat1 == null && isChatEnabled != null && userConfigDesc != null && isPremiumMethod != null) {
            String dialogPerm = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                if (m.isStatic || !"Z".equals(m.returnDesc)
                        || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                    continue;
                }
                if (callsMethodNamed(scanner, tcDesc, m, tcDesc, isChatEnabled)
                        || readsInstanceFieldOfType(scanner, tcDesc, m, "Landroid/util/LongSparseArray;")
                        || (getClientUidMethod != null
                                && callsMethodNamed(scanner, tcDesc, m, userConfigDesc, getClientUidMethod))
                        || m.readsFieldNamed("translations_disabled")) {
                    continue;
                }
                if (m.readsFieldNamed("autotranslation")
                        && callsMethodNamed(scanner, tcDesc, m, userConfigDesc, isPremiumMethod)) {
                    dialogPerm = m.name;
                    break;
                }
            }
            if (dialogPerm != null) {
                Set<String> dialogAvail = new LinkedHashSet<>();
                for (DexScanner.MethodInfo w : scanner.getMethods(tcDesc)) {
                    if (w.isStatic || !"Z".equals(w.returnDesc)
                            || w.paramDescs.length != 1 || !"J".equals(w.paramDescs[0])
                            || dialogPerm.equals(w.name)) {
                        continue;
                    }
                    if (callsMethodNamed(scanner, tcDesc, w, tcDesc, isChatEnabled)
                            || readsInstanceFieldOfType(scanner, tcDesc, w, "Landroid/util/LongSparseArray;")
                            || (getClientUidMethod != null
                                    && callsMethodNamed(scanner, tcDesc, w, userConfigDesc, getClientUidMethod))
                            || w.readsFieldNamed("translations_disabled")) {
                        continue;
                    }
                    if (callsMethodNamed(scanner, tcDesc, w, tcDesc, dialogPerm)) {
                        dialogAvail.add(w.name);
                    }
                }
                dialogAvail.add(dialogPerm);
                for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                    if (m.isStatic || !"Z".equals(m.returnDesc)
                            || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                        continue;
                    }
                    if (!callsMethodNamed(scanner, tcDesc, m, tcDesc, isChatEnabled)
                            || readsInstanceFieldOfType(scanner, tcDesc, m, "Landroid/util/LongSparseArray;")
                            || (getClientUidMethod != null
                                    && callsMethodNamed(scanner, tcDesc, m, userConfigDesc, getClientUidMethod))) {
                        continue;
                    }
                    boolean callsDialogAvail = false;
                    for (String target : dialogAvail) {
                        if (callsMethodNamed(scanner, tcDesc, m, tcDesc, target)) {
                            callsDialogAvail = true;
                            break;
                        }
                    }
                    if (callsDialogAvail) {
                        feat1 = m.name;
                        feat1DialogMethods = String.join(",", dialogAvail);
                        break;
                    }
                }
            }
        }
        if (feat1 != null) {
            ctx.addMethod("TranslateController", "isFeatureAvailable1", feat1);
        }
        if (feat1DialogMethods != null && !feat1DialogMethods.isEmpty()) {
            ctx.addMethod("TranslateController", "isFeatureAvailableDialogMethods", feat1DialogMethods);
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

    /**
     * Resolves {@code EditTextEmoji}, {@code CaptionContainerView}, and {@code ChatAttachAlert}
     * classes and caption fields used by compose-before-send translation on media/file captions.
     */
    public static void resolveCaptionComposeTargets(
            MappingContext ctx,
            DexScanner scanner,
            String baseFragmentDesc,
            String userConfigDesc,
            String photoViewerDesc) {
        String existingCcvDesc = ctx.classMap.containsKey(ClassNames.CAPTION_CONTAINER_VIEW)
                ? ctx.resolvedDescOrRaw(ClassNames.CAPTION_CONTAINER_VIEW)
                : (MappingContext.hasClass(scanner, "Lorg/telegram/ui/Stories/recorder/CaptionContainerView;")
                        ? "Lorg/telegram/ui/Stories/recorder/CaptionContainerView;"
                        : null);
        String photoLayoutDesc = ctx.classMap.containsKey(ClassNames.CHAT_ATTACH_ALERT_PHOTO_LAYOUT)
                ? ctx.resolvedDescOrRaw(ClassNames.CHAT_ATTACH_ALERT_PHOTO_LAYOUT)
                : (MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/ChatAttachAlertPhotoLayout;")
                        ? "Lorg/telegram/ui/Components/ChatAttachAlertPhotoLayout;"
                        : null);

        String caaHintDesc = findChatAttachAlertDesc(scanner, photoLayoutDesc, null);
        String eteDesc = findEditTextEmojiDesc(scanner, baseFragmentDesc, existingCcvDesc, caaHintDesc);
        if (eteDesc != null) {
            ctx.addClass(ClassNames.EDIT_TEXT_EMOJI, eteDesc);
            resolveEditTextEmojiFields(ctx, scanner, eteDesc, baseFragmentDesc);
        } else {
            ctx.addClass(ClassNames.EDIT_TEXT_EMOJI, null);
        }

        String ccvDesc = resolveCaptionContainerView(
                ctx, scanner, existingCcvDesc, eteDesc, photoViewerDesc, userConfigDesc);
        if (ccvDesc == null) {
            ctx.addClass(ClassNames.CAPTION_CONTAINER_VIEW, null);
        }

        String caaDesc = (caaHintDesc != null && (eteDesc == null || hasAssignableField(scanner, caaHintDesc, eteDesc)))
                ? caaHintDesc
                : findChatAttachAlertDesc(scanner, photoLayoutDesc, eteDesc);
        if (caaDesc != null) {
            ctx.addClass(ClassNames.CHAT_ATTACH_ALERT, caaDesc);
            resolveChatAttachAlertFields(ctx, scanner, caaDesc, eteDesc);
        } else {
            ctx.addClass(ClassNames.CHAT_ATTACH_ALERT, null);
        }
    }

    private static String findEditTextEmojiDesc(
            DexScanner scanner,
            String baseFragmentDesc,
            String ccvHintDesc,
            String caaHintDesc) {
        String rawDesc = "Lorg/telegram/ui/Components/EditTextEmoji;";
        if (MappingContext.hasClass(scanner, rawDesc)) {
            return rawDesc;
        }
        String fromCcv = findEditTextEmojiFromHolder(scanner, ccvHintDesc, baseFragmentDesc);
        if (fromCcv != null) return fromCcv;
        String fromCaa = findEditTextEmojiFromHolder(scanner, caaHintDesc, baseFragmentDesc);
        if (fromCaa != null) return fromCaa;

        return scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (desc, fields, methods) -> {
            if (!isEditTextEmojiClass(scanner, desc, fields, baseFragmentDesc)) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (m.usesString("emoji_big_size") || m.usesString("keyboard_height")) {
                    return true;
                }
            }
            return false;
        });
    }

    private static String findEditTextEmojiFromHolder(
            DexScanner scanner, String holderDesc, String baseFragmentDesc) {
        if (holderDesc == null) return null;
        for (DexScanner.FieldInfo fi : scanner.getFields(holderDesc)) {
            if (fi.isStatic || fi.typeDesc == null || !fi.typeDesc.startsWith("L")) continue;
            if (!scanner.isSubclassOf(fi.typeDesc, "Landroid/widget/FrameLayout;")) continue;
            String cur = fi.typeDesc;
            for (int hop = 0; hop < 6 && cur != null && !"Landroid/widget/FrameLayout;".equals(cur); hop++) {
                String sup = scanner.getSuperClass(cur);
                if ("Landroid/widget/FrameLayout;".equals(sup)
                        && isEditTextEmojiClass(scanner, cur, scanner.getFields(cur), baseFragmentDesc)) {
                    return cur;
                }
                cur = sup;
            }
        }
        return null;
    }

    private static boolean isEditTextEmojiClass(
            DexScanner scanner,
            String desc,
            List<DexScanner.FieldInfo> fields,
            String baseFragmentDesc) {
        boolean hasEditText = false;
        boolean hasBaseFragment = baseFragmentDesc == null;
        for (DexScanner.FieldInfo fi : fields) {
            if (fi.isStatic || fi.typeDesc == null) continue;
            if ("Landroid/widget/EditText;".equals(fi.typeDesc)
                    || scanner.isSubclassOf(fi.typeDesc, "Landroid/widget/EditText;")) {
                hasEditText = true;
            }
            if (baseFragmentDesc != null && baseFragmentDesc.equals(fi.typeDesc)) {
                hasBaseFragment = true;
            }
        }
        return hasEditText && hasBaseFragment;
    }

    private static void resolveEditTextEmojiFields(
            MappingContext ctx,
            DexScanner scanner,
            String eteDesc,
            String baseFragmentDesc) {
        String editTextField = MappingContext.hasFieldNamed(scanner, eteDesc, "editText") ? "editText" : null;
        if (editTextField == null) {
            String candidate = null;
            int count = 0;
            for (DexScanner.FieldInfo fi : scanner.getFields(eteDesc)) {
                if (fi.isStatic || fi.typeDesc == null) continue;
                if ("Landroid/widget/EditText;".equals(fi.typeDesc)
                        || scanner.isSubclassOf(fi.typeDesc, "Landroid/widget/EditText;")) {
                    candidate = fi.name;
                    count++;
                }
            }
            if (count == 1) {
                editTextField = candidate;
            }
        }
        ctx.addField("EditTextEmoji", "editText", editTextField);

        String parentFragField = MappingContext.hasFieldNamed(scanner, eteDesc, "parentFragment")
                ? "parentFragment"
                : (baseFragmentDesc != null ? scanner.findSingleField(eteDesc, false, baseFragmentDesc) : null);
        ctx.addField("EditTextEmoji", "parentFragment", parentFragField);

        String currentStyleField = MappingContext.hasFieldNamed(scanner, eteDesc, "currentStyle")
                ? "currentStyle"
                : resolveEditTextEmojiCurrentStyleField(scanner, eteDesc);
        ctx.addField("EditTextEmoji", "currentStyle", currentStyleField);
    }

    private static String resolveEditTextEmojiCurrentStyleField(DexScanner scanner, String eteDesc) {
        Set<String> intWrittenInCtor = new LinkedHashSet<>();
        Set<String> intWrittenOutsideCtor = new HashSet<>();
        Map<String, Integer> intReadCounts = new LinkedHashMap<>();

        List<DexScanner.MethodInfo> methods = scanner.getMethods(eteDesc);
        for (DexScanner.MethodInfo m : methods) {
            if ("<init>".equals(m.name)) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(eteDesc, m.name, m.paramDescs, eteDesc)) {
                    if ("I".equals(wf.typeDesc)) {
                        intWrittenInCtor.add(wf.name);
                    }
                }
            } else {
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(eteDesc, m.name, m.paramDescs, eteDesc)) {
                    if ("I".equals(wf.typeDesc)) {
                        intWrittenOutsideCtor.add(wf.name);
                    }
                }
            }
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(eteDesc, m.name, m.paramDescs, eteDesc)) {
                if ("I".equals(rf.typeDesc)) {
                    intReadCounts.put(rf.name, intReadCounts.getOrDefault(rf.name, 0) + 1);
                }
            }
        }

        if (intWrittenInCtor.isEmpty()) return null;
        String bestCtorOnly = null;
        int bestCtorOnlyReads = -1;
        String bestAny = null;
        int bestAnyReads = -1;
        for (String name : intWrittenInCtor) {
            int reads = intReadCounts.getOrDefault(name, 0);
            if (!intWrittenOutsideCtor.contains(name)) {
                if (bestCtorOnly == null || reads > bestCtorOnlyReads) {
                    bestCtorOnly = name;
                    bestCtorOnlyReads = reads;
                }
            }
            if (bestAny == null || reads > bestAnyReads) {
                bestAny = name;
                bestAnyReads = reads;
            }
        }
        return bestCtorOnly != null ? bestCtorOnly : bestAny;
    }

    private static String resolveCaptionContainerView(
            MappingContext ctx,
            DexScanner scanner,
            String existingCcvDesc,
            String eteDesc,
            String photoViewerDesc,
            String userConfigDesc) {
        String ccvDesc = existingCcvDesc;
        if (ccvDesc == null && eteDesc != null) {
            Set<String> pvFieldTypes = new HashSet<>();
            if (photoViewerDesc != null) {
                for (DexScanner.FieldInfo fi : scanner.getFields(photoViewerDesc)) {
                    if (!fi.isStatic && fi.typeDesc != null && fi.typeDesc.startsWith("L")) {
                        pvFieldTypes.add(fi.typeDesc);
                    }
                }
            }
            final String[] fallbackMatch = new String[1];
            ccvDesc = scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (desc, fields, methods) -> {
                if (fields.size() < 40) return false;
                boolean hasEteField = false;
                for (DexScanner.FieldInfo fi : fields) {
                    if (!fi.isStatic && fi.typeDesc != null
                            && (eteDesc.equals(fi.typeDesc) || scanner.isSubclassOf(fi.typeDesc, eteDesc))) {
                        hasEteField = true;
                        break;
                    }
                }
                if (!hasEteField) return false;
                if (fallbackMatch[0] == null) {
                    fallbackMatch[0] = desc;
                }
                for (String pvType : pvFieldTypes) {
                    if (desc.equals(pvType) || scanner.isSubclassOf(pvType, desc)) {
                        return true;
                    }
                }
                return false;
            });
            if (ccvDesc == null) {
                ccvDesc = fallbackMatch[0];
            }
        }
        if (ccvDesc == null) return null;

        ctx.addClass(ClassNames.CAPTION_CONTAINER_VIEW, ccvDesc);

        String dialogIdField = MappingContext.hasFieldNamed(scanner, ccvDesc, "dialogId")
                ? "dialogId"
                : scanner.findSingleField(ccvDesc, false, "J");
        ctx.addField("CaptionContainerView", "dialogId", dialogIdField);

        String currentAccountField = MappingContext.hasFieldNamed(scanner, ccvDesc, "currentAccount")
                ? "currentAccount"
                : resolveCaptionContainerAccountField(ctx, scanner, ccvDesc, userConfigDesc);
        ctx.addField("CaptionContainerView", "currentAccount", currentAccountField);
        return ccvDesc;
    }

    private static String resolveCaptionContainerAccountField(
            MappingContext ctx,
            DexScanner scanner,
            String ccvDesc,
            String userConfigDesc) {
        String[][] targets = new String[][]{
                {userConfigDesc, ctx.methodMap.get("UserConfig#getInstance")},
                {ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER), ctx.methodMap.get("MessagesController#getInstance")},
                {ctx.resolvedDescOrRaw(ClassNames.NOTIFICATION_CENTER), ctx.methodMap.get("NotificationCenter#getInstance")}
        };
        List<DexScanner.MethodInfo> methods = scanner.getMethods(ccvDesc);
        for (String[] target : targets) {
            String ownerDesc = target[0];
            String getInstMethod = target[1];
            if (ownerDesc == null || getInstMethod == null) continue;
            for (DexScanner.MethodInfo m : methods) {
                String found = scanner.findReadFieldBeforeCall(
                        ccvDesc, m.name, m.paramDescs, ccvDesc, "I", ownerDesc, getInstMethod);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static String findChatAttachAlertDesc(
            DexScanner scanner, String photoLayoutDesc, String eteDesc) {
        String rawDesc = "Lorg/telegram/ui/Components/ChatAttachAlert;";
        if (MappingContext.hasClass(scanner, rawDesc)) {
            return rawDesc;
        }
        if (photoLayoutDesc == null) return null;
        return scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (!scanner.isSubclassOf(desc, "Landroid/app/Dialog;")) return false;
            boolean hasPhotoLayout = false;
            boolean hasEte = (eteDesc == null);
            for (DexScanner.FieldInfo fi : fields) {
                if (fi.isStatic || fi.typeDesc == null) continue;
                if (photoLayoutDesc.equals(fi.typeDesc)) {
                    hasPhotoLayout = true;
                }
                if (!hasEte && (eteDesc.equals(fi.typeDesc) || scanner.isSubclassOf(fi.typeDesc, eteDesc))) {
                    hasEte = true;
                }
                if (hasPhotoLayout && hasEte) {
                    return true;
                }
            }
            return false;
        });
    }

    private static boolean hasAssignableField(DexScanner scanner, String ownerDesc, String targetTypeDesc) {
        for (DexScanner.FieldInfo fi : scanner.getFields(ownerDesc)) {
            if (!fi.isStatic && fi.typeDesc != null
                    && (targetTypeDesc.equals(fi.typeDesc) || scanner.isSubclassOf(fi.typeDesc, targetTypeDesc))) {
                return true;
            }
        }
        return false;
    }

    private static void resolveChatAttachAlertFields(
            MappingContext ctx,
            DexScanner scanner,
            String caaDesc,
            String eteDesc) {
        String commentField = MappingContext.hasFieldNamed(scanner, caaDesc, "commentTextView")
                ? "commentTextView" : null;
        String topCommentField = MappingContext.hasFieldNamed(scanner, caaDesc, "topCommentTextView")
                ? "topCommentTextView" : null;

        if ((commentField == null || topCommentField == null) && eteDesc != null) {
            Set<String> eteFieldNames = new LinkedHashSet<>();
            for (DexScanner.FieldInfo fi : scanner.getFields(caaDesc)) {
                if (!fi.isStatic && fi.typeDesc != null
                        && (eteDesc.equals(fi.typeDesc) || scanner.isSubclassOf(fi.typeDesc, eteDesc))) {
                    eteFieldNames.add(fi.name);
                }
            }
            if (!eteFieldNames.isEmpty()) {
                List<String> ctorWriteOrder = new ArrayList<>();
                Map<String, Integer> readCounts = new LinkedHashMap<>();
                for (String name : eteFieldNames) {
                    readCounts.put(name, 0);
                }
                for (DexScanner.MethodInfo m : scanner.getMethods(caaDesc)) {
                    if ("<init>".equals(m.name)) {
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(caaDesc, m.name, m.paramDescs, caaDesc)) {
                            if (eteFieldNames.contains(wf.name) && !ctorWriteOrder.contains(wf.name)) {
                                ctorWriteOrder.add(wf.name);
                            }
                        }
                    }
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(caaDesc, m.name, m.paramDescs, caaDesc)) {
                        if (readCounts.containsKey(rf.name)) {
                            readCounts.put(rf.name, readCounts.get(rf.name) + 1);
                        }
                    }
                }

                List<String> byReads = new ArrayList<>(eteFieldNames);
                byReads.sort((a, b) -> Integer.compare(readCounts.getOrDefault(b, 0), readCounts.getOrDefault(a, 0)));

                if (commentField == null) {
                    commentField = !ctorWriteOrder.isEmpty() ? ctorWriteOrder.get(0) : byReads.get(0);
                }
                if (topCommentField == null && eteFieldNames.size() >= 2) {
                    for (String written : ctorWriteOrder) {
                        if (!written.equals(commentField)) {
                            topCommentField = written;
                            break;
                        }
                    }
                    if (topCommentField == null) {
                        for (String cand : byReads) {
                            if (!cand.equals(commentField)) {
                                topCommentField = cand;
                                break;
                            }
                        }
                    }
                }
            }
        }

        ctx.addField("ChatAttachAlert", "commentTextView", commentField);
        if (topCommentField != null) {
            ctx.addField("ChatAttachAlert", "topCommentTextView", topCommentField);
        }
    }

    /**
     * Resolves {@code BotHelpCell#setText} (6-arg primary + 5-arg fallback for Forkgram Classic),
     * {@code TL_bots$BotInfo} ({@code user_id}, {@code description}), {@code TL_messages_getWebPage},
     * {@code WebPage#cached_page}, {@code TL_iv$Page#blocks}, and {@code TL_iv$textPlain#text}.
     */
    public static void resolveBotGreetingAndInstantViewTargets(
            MappingContext ctx, DexScanner scanner) {
        // 1. BotHelpCell + setText + TL_bots$BotInfo
        String bhcDesc = null;
        DexScanner.MethodInfo bhcMethod = null;
        int bhcArity = 0;

        String rawBhc = "Lorg/telegram/ui/Cells/BotHelpCell;";
        if (MappingContext.hasClass(scanner, rawBhc)) {
            DexScanner.MethodInfo m6 = findBotHelpSetText(scanner, rawBhc, 6);
            if (m6 != null) {
                bhcDesc = rawBhc;
                bhcMethod = m6;
                bhcArity = 6;
            } else {
                DexScanner.MethodInfo m5 = findBotHelpSetText(scanner, rawBhc, 5);
                if (m5 != null) {
                    bhcDesc = rawBhc;
                    bhcMethod = m5;
                    bhcArity = 5;
                }
            }
        }
        if (bhcMethod == null) {
            final String[] found6 = new String[1];
            final DexScanner.MethodInfo[] found6M = new DexScanner.MethodInfo[1];
            scanner.findClassByPredicate(null, "Landroid/view/View;", (desc, fields, methods) -> {
                DexScanner.MethodInfo m = findBotHelpSetText(scanner, desc, 6);
                if (m != null && isLikelyBotInfoClass(scanner, m.paramDescs[4], m)) {
                    found6[0] = desc;
                    found6M[0] = m;
                    return true;
                }
                return false;
            });
            if (found6M[0] != null) {
                bhcDesc = found6[0];
                bhcMethod = found6M[0];
                bhcArity = 6;
            }
        }
        if (bhcMethod == null) {
            final String[] found5 = new String[1];
            final DexScanner.MethodInfo[] found5M = new DexScanner.MethodInfo[1];
            scanner.findClassByPredicate(null, "Landroid/view/View;", (desc, fields, methods) -> {
                DexScanner.MethodInfo m = findBotHelpSetText(scanner, desc, 5);
                if (m != null && isLikelyBotInfoClass(scanner, m.paramDescs[4], m)) {
                    found5[0] = desc;
                    found5M[0] = m;
                    return true;
                }
                return false;
            });
            if (found5M[0] != null) {
                bhcDesc = found5[0];
                bhcMethod = found5M[0];
                bhcArity = 5;
            }
        }

        if (bhcDesc != null && bhcMethod != null) {
            ctx.addClass(ClassNames.BOT_HELP_CELL, bhcDesc);
            ctx.addMethod("BotHelpCell", "setText", bhcMethod.name);
            String botInfoDesc = bhcMethod.paramDescs[4];
            ctx.addClass(ClassNames.TL_BOTS_BOT_INFO, botInfoDesc);
            resolveBotInfoFields(ctx, scanner, botInfoDesc);
            // Store detected arity hint via no-op? Keep method map clean; runtime checks both 6 and 5 args.
            if (bhcArity == 5 && !ctx.methodMap.containsKey("BotHelpCell#setText5")) {
                ctx.addMethod("BotHelpCell", "setText5", bhcMethod.name);
            }
        }

        // 2. TL_messages_getWebPage (unobfuscated first, then constructor int 0x8d9692a3 / 0x32ca8f91)
        String getWpDesc = null;
        String rawGetWp = "Lorg/telegram/tgnet/TLRPC$TL_messages_getWebPage;";
        if (MappingContext.hasClass(scanner, rawGetWp)) {
            getWpDesc = rawGetWp;
        } else {
            getWpDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && (m.containsConstInt(0x8d9692a3) || m.containsConstInt(0x32ca8f91))) {
                        return true;
                    }
                }
                return false;
            });
        }
        if (getWpDesc != null) {
            ctx.addClass(ClassNames.TL_MESSAGES_GET_WEB_PAGE, getWpDesc);
        }

        // 3. TLRPC$WebPage#cached_page -> TL_iv$Page#blocks
        String wpDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_WEB_PAGE);
        String pageDesc = null;
        String cachedPageField = null;
        if (MappingContext.hasClass(scanner, wpDesc)) {
            if (MappingContext.hasFieldNamed(scanner, wpDesc, "cached_page")) {
                cachedPageField = "cached_page";
                for (DexScanner.FieldInfo fi : scanner.getFields(wpDesc)) {
                    if (!fi.isStatic && "cached_page".equals(fi.name)) {
                        pageDesc = fi.typeDesc;
                        break;
                    }
                }
            } else {
                for (DexScanner.FieldInfo fi : scanner.getFields(wpDesc)) {
                    if (fi.isStatic || fi.typeDesc == null || !fi.typeDesc.startsWith("L")) continue;
                    if (fi.typeDesc.contains("TL_iv$Page") || isLikelyIvPageClass(scanner, fi.typeDesc)) {
                        cachedPageField = fi.name;
                        pageDesc = fi.typeDesc;
                        break;
                    }
                }
            }
        }
        if (pageDesc == null && MappingContext.hasClass(scanner, "Lorg/telegram/tgnet/tl/TL_iv$Page;")) {
            pageDesc = "Lorg/telegram/tgnet/tl/TL_iv$Page;";
        }
        if (cachedPageField != null) {
            ctx.addField("WebPage", "cached_page", cachedPageField);
        }
        if (pageDesc != null) {
            ctx.addClass(ClassNames.TL_IV_PAGE, pageDesc);
            if (MappingContext.hasFieldNamed(scanner, pageDesc, "blocks")) {
                ctx.addField("TL_iv$Page", "blocks", "blocks");
            } else {
                for (DexScanner.FieldInfo fi : scanner.getFields(pageDesc)) {
                    if (!fi.isStatic && "Ljava/util/ArrayList;".equals(fi.typeDesc)) {
                        // In TL_iv$Page declaration order: blocks, photos, documents
                        ctx.addField("TL_iv$Page", "blocks", fi.name);
                        break;
                    }
                }
            }
        }

        // 4. TL_iv$textPlain#text (unobfuscated first, then constructor int 0x744694e0)
        String tpDesc = null;
        String rawTp = "Lorg/telegram/tgnet/tl/TL_iv$textPlain;";
        if (MappingContext.hasClass(scanner, rawTp)) {
            tpDesc = rawTp;
        } else {
            tpDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && m.containsConstInt(0x744694e0)) {
                        return true;
                    }
                }
                return false;
            });
        }
        if (tpDesc != null) {
            ctx.addClass(ClassNames.TL_IV_TEXT_PLAIN, tpDesc);
            if (MappingContext.hasFieldNamed(scanner, tpDesc, "text")) {
                ctx.addField("TL_iv$textPlain", "text", "text");
            } else {
                String singleStr = scanner.findSingleField(tpDesc, false, "Ljava/lang/String;");
                if (singleStr != null) {
                    ctx.addField("TL_iv$textPlain", "text", singleStr);
                }
            }
        }
    }

    private static DexScanner.MethodInfo findBotHelpSetText(
            DexScanner scanner, String classDesc, int arity) {
        DexScanner.MethodInfo fallback = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != arity) continue;
            if (!"Z".equals(m.paramDescs[0])
                    || !"J".equals(m.paramDescs[1])
                    || !"Ljava/lang/String;".equals(m.paramDescs[2])) {
                continue;
            }
            if (!m.paramDescs[3].startsWith("L") || !m.paramDescs[4].startsWith("L")) continue;
            if (arity == 6 && !"Ljava/lang/String;".equals(m.paramDescs[5])) continue;
            if ("setText".equals(m.name)) return m;
            if (fallback == null) fallback = m;
        }
        return fallback;
    }

    private static boolean isLikelyBotInfoClass(
            DexScanner scanner, String typeDesc, DexScanner.MethodInfo caller) {
        if (typeDesc == null || !typeDesc.startsWith("L")
                || typeDesc.startsWith("Ljava/") || typeDesc.startsWith("Landroid/")) {
            return false;
        }
        if (typeDesc.contains("TL_bots$BotInfo")) return true;
        List<DexScanner.FieldInfo> fields = scanner.getFields(typeDesc);
        boolean hasLong = false;
        boolean hasStr = false;
        boolean hasList = false;
        for (DexScanner.FieldInfo f : fields) {
            if (f.isStatic) continue;
            if ("J".equals(f.typeDesc)) hasLong = true;
            else if ("Ljava/lang/String;".equals(f.typeDesc)) hasStr = true;
            else if ("Ljava/util/ArrayList;".equals(f.typeDesc)) hasList = true;
        }
        return hasLong && hasStr && (hasList || fields.size() >= 4
                || caller.usesString("BotInfoTitle")
                || caller.usesString("WhatCanThisBotDo"));
    }

    private static void resolveBotInfoFields(
            MappingContext ctx, DexScanner scanner, String botInfoDesc) {
        if (MappingContext.hasFieldNamed(scanner, botInfoDesc, "user_id")) {
            ctx.addField("TL_bots$BotInfo", "user_id", "user_id");
        } else {
            String singleLong = scanner.findSingleField(botInfoDesc, false, "J");
            if (singleLong != null) ctx.addField("TL_bots$BotInfo", "user_id", singleLong);
        }
        if (MappingContext.hasFieldNamed(scanner, botInfoDesc, "description")) {
            ctx.addField("TL_bots$BotInfo", "description", "description");
        } else {
            // In TL_bots$BotInfo declaration order: user_id (a), description (b), ..., privacy_policy_url (j)
            for (DexScanner.FieldInfo f : scanner.getFields(botInfoDesc)) {
                if (!f.isStatic && "Ljava/lang/String;".equals(f.typeDesc)) {
                    ctx.addField("TL_bots$BotInfo", "description", f.name);
                    break;
                }
            }
        }
    }

    private static boolean isLikelyIvPageClass(DexScanner scanner, String desc) {
        if (desc == null || desc.startsWith("Ljava/") || desc.startsWith("Landroid/")) return false;
        int al = 0, bools = 0, files = 0, strs = 0, ints = 0;
        for (DexScanner.FieldInfo f : scanner.getFields(desc)) {
            if (f.isStatic) continue;
            if ("Ljava/util/ArrayList;".equals(f.typeDesc)) al++;
            else if ("Z".equals(f.typeDesc)) bools++;
            else if ("Ljava/io/File;".equals(f.typeDesc)) files++;
            else if ("Ljava/lang/String;".equals(f.typeDesc)) strs++;
            else if ("I".equals(f.typeDesc)) ints++;
        }
        return al == 3 && bools >= 3 && bools <= 4 && files == 1 && strs == 1 && ints == 2;
    }

    /**
     * Resolves Telegram's on-device {@code VideoPlayerCaptions} controller, its update entrypoint
     * (either {@code VideoPlayerCaptions#update()} or an R8-inlined {@code tick} {@code Runnable#run()}),
     * and {@code StoryCaptions$Segment} text/words fields. Returns silently on older clients without
     * {@code asr_video_captions}.
     */
    public static void resolveVideoCaptionsTargets(MappingContext ctx, DexScanner scanner) {
        String vpcDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            int instanceFields = 0;
            for (DexScanner.FieldInfo f : fields) {
                if (!f.isStatic) instanceFields++;
            }
            if (instanceFields < 8) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (m.usesString("asr_video_captions")) return true;
            }
            return false;
        });
        if (vpcDesc == null) return;

        ctx.addClass(ClassNames.VIDEO_PLAYER_CAPTIONS, vpcDesc);

        String updateOwnerDesc = null;
        String updateMethodName = null;

        for (DexScanner.MethodInfo m : scanner.getMethods(vpcDesc)) {
            if (isVideoCaptionsUpdateMethod(scanner, vpcDesc, vpcDesc, m)) {
                updateOwnerDesc = vpcDesc;
                updateMethodName = m.name;
                break;
            }
        }

        if (updateOwnerDesc == null) {
            Set<String> candidateClasses = new LinkedHashSet<>();
            for (DexScanner.FieldInfo f : scanner.getFields(vpcDesc)) {
                if (!f.isStatic && f.typeDesc != null && f.typeDesc.startsWith("L")
                        && !f.typeDesc.startsWith("Ljava/") && !f.typeDesc.startsWith("Landroid/")) {
                    candidateClasses.add(f.typeDesc);
                }
            }
            for (String typeDesc : scanner.getInstantiatedTypesInClass(vpcDesc)) {
                if (typeDesc != null && !typeDesc.startsWith("Ljava/") && !typeDesc.startsWith("Landroid/")) {
                    candidateClasses.add(typeDesc);
                }
            }
            for (String candDesc : candidateClasses) {
                for (DexScanner.MethodInfo m : scanner.getMethods(candDesc)) {
                    if ("run".equals(m.name) && isVideoCaptionsUpdateMethod(scanner, vpcDesc, candDesc, m)) {
                        updateOwnerDesc = candDesc;
                        updateMethodName = m.name;
                        break;
                    }
                }
                if (updateOwnerDesc != null) break;
            }
        }

        if (updateOwnerDesc == null) {
            String[] holder = new String[1];
            String found = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if ("run".equals(m.name) && isVideoCaptionsUpdateMethod(scanner, vpcDesc, desc, m)) {
                        holder[0] = m.name;
                        return true;
                    }
                }
                return false;
            });
            if (found != null && holder[0] != null) {
                updateOwnerDesc = found;
                updateMethodName = holder[0];
            }
        }

        if (updateOwnerDesc == null || updateMethodName == null) return;

        if (updateOwnerDesc.equals(vpcDesc)) {
            ctx.addMethod("VideoPlayerCaptions", "update", updateMethodName);
        } else {
            ctx.addClass(ClassNames.VIDEO_PLAYER_CAPTIONS_TICK, updateOwnerDesc);
            ctx.addMethod("VideoPlayerCaptions$1", "run", updateMethodName);

            String tickField = scanner.findFieldWrittenAfterNewInstance(vpcDesc, updateOwnerDesc, vpcDesc);
            if (tickField == null) {
                tickField = scanner.findSingleField(vpcDesc, false, updateOwnerDesc);
            }
            if (tickField == null) {
                tickField = scanner.findSingleField(vpcDesc, false, "Ljava/lang/Runnable;");
            }
            if (tickField != null) {
                ctx.addField("VideoPlayerCaptions", "tick", tickField);
            }

            String recvField = scanner.findReceiverFieldInMethod(
                    updateOwnerDesc, updateMethodName, new String[0], vpcDesc);
            if (recvField == null) {
                recvField = scanner.findSingleField(updateOwnerDesc, false, vpcDesc);
            }
            if (recvField == null) {
                recvField = scanner.findSingleField(updateOwnerDesc, false, "Ljava/lang/Object;");
            }
            if (recvField != null) {
                ctx.addField("VideoPlayerCaptions$1", "this$0", recvField);
            }
        }

        String segmentsField = scanner.findReadFieldBeforeCall(
                updateOwnerDesc, updateMethodName, new String[0], vpcDesc, null,
                "Ljava/util/ArrayList;", "get");
        if (segmentsField != null) {
            ctx.addField("VideoPlayerCaptions", "segments", segmentsField);
        }

        String textViewField = scanner.findReadFieldBeforeCall(
                updateOwnerDesc, updateMethodName, new String[0], vpcDesc, null,
                null, "getText");
        if (textViewField == null) {
            textViewField = scanner.findReadFieldBeforeCall(
                    updateOwnerDesc, updateMethodName, new String[0], vpcDesc, null,
                    "Landroid/widget/TextView;", "setText");
        }
        if (textViewField != null) {
            ctx.addField("VideoPlayerCaptions", "textView", textViewField);
        }

        String videoField = scanner.findSingleField(vpcDesc, false, "Ljava/lang/String;");
        if (videoField != null) {
            ctx.addField("VideoPlayerCaptions", "video", videoField);
        }

        Map<String, Set<String>> longFields = new LinkedHashMap<>();
        Map<String, Set<String>> textFields = new LinkedHashMap<>();
        Map<String, Set<String>> wordsFields = new LinkedHashMap<>();
        for (DexScanner.FieldInfo fi : scanner.getReadInstanceFieldsInMethod(
                updateOwnerDesc, updateMethodName, new String[0], null)) {
            if (fi.ownerDesc == null || fi.ownerDesc.equals(vpcDesc) || fi.ownerDesc.equals(updateOwnerDesc)
                    || fi.ownerDesc.startsWith("Ljava/") || fi.ownerDesc.startsWith("Landroid/")) {
                continue;
            }
            if ("J".equals(fi.typeDesc)) {
                longFields.computeIfAbsent(fi.ownerDesc, k -> new LinkedHashSet<>()).add(fi.name);
            } else if ("Ljava/lang/CharSequence;".equals(fi.typeDesc)) {
                textFields.computeIfAbsent(fi.ownerDesc, k -> new LinkedHashSet<>()).add(fi.name);
            } else if ("[I".equals(fi.typeDesc)) {
                wordsFields.computeIfAbsent(fi.ownerDesc, k -> new LinkedHashSet<>()).add(fi.name);
            }
        }
        for (Map.Entry<String, Set<String>> entry : textFields.entrySet()) {
            String owner = entry.getKey();
            Set<String> longs = longFields.get(owner);
            Set<String> words = wordsFields.get(owner);
            if (longs != null && longs.size() >= 2
                    && entry.getValue().size() == 1
                    && words != null && words.size() == 1) {
                ctx.addClass(ClassNames.STORY_CAPTIONS_SEGMENT, owner);
                ctx.addField("StoryCaptions$Segment", "text", entry.getValue().iterator().next());
                ctx.addField("StoryCaptions$Segment", "words", words.iterator().next());
                break;
            }
        }
    }

    private static boolean isVideoCaptionsUpdateMethod(
            DexScanner scanner, String vpcDesc, String ownerDesc, DexScanner.MethodInfo m) {
        if (m == null || m.isStatic || m.codeOff == 0
                || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) {
            return false;
        }
        if (scanner.getReadInstanceFieldsInMethod(ownerDesc, m.name, m.paramDescs, vpcDesc).isEmpty()) {
            return false;
        }
        boolean hasAlGet = false;
        boolean hasGetText = false;
        boolean hasTextUtilsEquals = false;
        boolean hasTextViewSetText = false;
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, null)) {
            if ("Ljava/util/ArrayList;".equals(ref.ownerDesc) && "get".equals(ref.name)) {
                hasAlGet = true;
            } else if ("getText".equals(ref.name) && ref.paramDescs.length == 0) {
                hasGetText = true;
            } else if ("Landroid/text/TextUtils;".equals(ref.ownerDesc) && "equals".equals(ref.name)) {
                hasTextUtilsEquals = true;
            } else if ("Landroid/widget/TextView;".equals(ref.ownerDesc) && "setText".equals(ref.name)) {
                hasTextViewSetText = true;
            }
            if (hasAlGet && hasGetText && hasTextUtilsEquals && hasTextViewSetText) {
                return true;
            }
        }
        return false;
    }

}
