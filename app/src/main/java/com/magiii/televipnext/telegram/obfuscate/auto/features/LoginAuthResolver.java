package com.magiii.televipnext.telegram.obfuscate.auto.features;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Resolves LoginActivity, PhoneView, LoginPayView, SlideView, and BuildVars credentials for login bypasses.
 */
public final class LoginAuthResolver {

    private static final String ANCHOR_ON_AUTH_SUCCESS = "onAuthSuccess future_auth_token is empty";
    private static final String ANCHOR_SMS_FEE = "SMSFee3TextDays";

    private LoginAuthResolver() {}

    public static void resolveLoginAndAuth(
            MappingContext ctx,
            DexScanner scanner,
            String baseFragmentDesc,
            String buildVarsDesc) {
        if (ctx == null || scanner == null) return;

        String loginActDesc = resolveLoginActivity(ctx, scanner, baseFragmentDesc);
        if (loginActDesc != null) {
            ctx.addClass(ClassNames.LOGIN_ACTIVITY, loginActDesc);
            resolveLoginActivityMethods(ctx, scanner, loginActDesc);

            String payViewDesc = resolvePayView(ctx, scanner, loginActDesc);
            String slideViewDesc = null;
            if (payViewDesc != null) {
                ctx.addClass(ClassNames.LOGIN_PAY_VIEW, payViewDesc);
                String s = scanner.getSuperClass(payViewDesc);
                if (s != null && !"Landroid/widget/LinearLayout;".equals(s)) {
                    slideViewDesc = s;
                }
                String setParams = MappingContext.hasMethodNamed(scanner, payViewDesc, "setParams")
                        ? "setParams"
                        : scanner.findSingleMethod(payViewDesc, false, "V", "Landroid/os/Bundle;", "Z");
                if (setParams == null) {
                    setParams = scanner.findSingleMethod(payViewDesc, false, "V", "Z", "Landroid/os/Bundle;");
                }
                if (setParams != null) {
                    ctx.addMethod("LoginPayView", "setParams", setParams);
                }
            }

            String phoneViewDesc = resolvePhoneView(ctx, scanner, loginActDesc, slideViewDesc);
            if (phoneViewDesc != null) {
                ctx.addClass(ClassNames.LOGIN_PHONE_VIEW, phoneViewDesc);
                resolveBuildVarsCredentials(ctx, scanner, phoneViewDesc, buildVarsDesc);
            }
        }
    }

    private static String resolveLoginActivity(
            MappingContext ctx, DexScanner scanner, String baseFragmentDesc) {
        String raw = DexScanner.javaToDesc(ClassNames.LOGIN_ACTIVITY);
        if (MappingContext.hasClass(scanner, raw)) {
            return raw;
        }
        if (baseFragmentDesc == null) return null;
        return MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/ui/", baseFragmentDesc, ANCHOR_ON_AUTH_SUCCESS);
    }

    private static void resolveLoginActivityMethods(
            MappingContext ctx, DexScanner scanner, String loginActDesc) {
        String setPage = MappingContext.hasMethodNamed(scanner, loginActDesc, "setPage")
                ? "setPage"
                : scanner.findSingleMethod(loginActDesc, false, "V", "I", "Z", "Landroid/os/Bundle;", "Z");
        if (setPage != null) {
            ctx.addMethod("LoginActivity", "setPage", setPage);
        }

        String onAuthSuccess = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(loginActDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2
                    || !"Z".equals(m.paramDescs[1])) {
                continue;
            }
            if ("onAuthSuccess".equals(m.name) || m.usesString(ANCHOR_ON_AUTH_SUCCESS)) {
                onAuthSuccess = m.name;
                break;
            }
        }
        if (onAuthSuccess != null) {
            ctx.addMethod("LoginActivity", "onAuthSuccess", onAuthSuccess);
        }
    }

    private static String resolvePhoneView(
            MappingContext ctx, DexScanner scanner, String loginActDesc, String slideViewDesc) {
        String raw = DexScanner.javaToDesc(ClassNames.LOGIN_PHONE_VIEW);
        if (MappingContext.hasClass(scanner, raw)) {
            return raw;
        }
        String sendCodeDesc = ctx.resolvedDescOrRaw(ClassNames.TL_AUTH_SEND_CODE);
        String directSuper = (slideViewDesc != null && MappingContext.hasClass(scanner, slideViewDesc))
                ? slideViewDesc : null;
        AtomicReference<String> matched = new AtomicReference<>();
        scanner.findClassByPredicate(null, directSuper, (desc, fields, methods) -> {
            if (directSuper == null && !scanner.isSubclassOf(desc, "Landroid/widget/LinearLayout;")) {
                return false;
            }
            if (!hasLoginActivityCtor(methods, loginActDesc)) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && !scanner.getWrittenFieldsInMethod(desc, m.name, m.paramDescs, sendCodeDesc).isEmpty()) {
                    matched.set(desc);
                    return true;
                }
            }
            return false;
        });
        return matched.get();
    }

    private static String resolvePayView(
            MappingContext ctx, DexScanner scanner, String loginActDesc) {
        String raw = DexScanner.javaToDesc(ClassNames.LOGIN_PAY_VIEW);
        if (MappingContext.hasClass(scanner, raw)) {
            return raw;
        }
        String superDesc = ctx.resolvedDescOrRaw(ClassNames.SLIDE_VIEW);
        if (!MappingContext.hasClass(scanner, superDesc)) {
            superDesc = null;
        }
        String byStr = scanner.findClassByStrings(null, superDesc, ANCHOR_SMS_FEE);
        if (byStr != null && hasLoginActivityCtor(scanner.getMethods(byStr), loginActDesc)) {
            return byStr;
        }
        return null;
    }

    private static boolean isIgnoredBuildVarsField(String name) {
        return "BUILD_VERSION".equals(name)
                || "BUILD_VERSION_STRING".equals(name)
                || "SMS_HASH".equals(name)
                || "SAFETYNET_KEY".equals(name)
                || "PLAYSTORE_APP_URL".equals(name)
                || "HUAWEI_STORE_URL".equals(name)
                || "GOOGLE_AUTH_CLIENT_ID".equals(name)
                || "APPCENTER_HASH".equals(name);
    }

    private static boolean isIntLikePrimitive(String typeDesc) {
        return "I".equals(typeDesc) || "B".equals(typeDesc) || "S".equals(typeDesc) || "C".equals(typeDesc);
    }

    private static void resolveBuildVarsCredentials(
            MappingContext ctx, DexScanner scanner, String phoneViewDesc, String buildVarsDesc) {
        if (buildVarsDesc == null) return;
        if (MappingContext.hasFieldNamed(scanner, buildVarsDesc, "APP_ID")) {
            ctx.addField("BuildVars", "APP_ID", "APP_ID");
        }
        if (MappingContext.hasFieldNamed(scanner, buildVarsDesc, "APP_HASH")) {
            ctx.addField("BuildVars", "APP_HASH", "APP_HASH");
        }
        if (ctx.fieldMap.containsKey("BuildVars#APP_ID") && ctx.fieldMap.containsKey("BuildVars#APP_HASH")) {
            return;
        }

        // Identify SAFETYNET_KEY-like obfuscated fields (assigned "AIza..." in BuildVars.<clinit>)
        java.util.Set<String> safetyNetFields = new java.util.HashSet<>();
        for (DexScanner.MethodInfo cm : scanner.getMethods(buildVarsDesc)) {
            if ("<clinit>".equals(cm.name) && cm.codeOff != 0) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(buildVarsDesc, cm.name, cm.paramDescs, buildVarsDesc)) {
                    if ("SAFETYNET_KEY".equals(wf.name)) {
                        safetyNetFields.add(wf.name);
                    }
                }
            }
        }

        String sendCodeDesc = ctx.resolvedDescOrRaw(ClassNames.TL_AUTH_SEND_CODE);
        for (DexScanner.MethodInfo m : scanner.getMethods(phoneViewDesc)) {
            if (m.isStatic) continue;
            if (scanner.getWrittenFieldsInMethod(phoneViewDesc, m.name, m.paramDescs, sendCodeDesc).isEmpty()) {
                continue;
            }
            boolean hasId = ctx.fieldMap.containsKey("BuildVars#APP_ID");
            boolean hasHash = ctx.fieldMap.containsKey("BuildVars#APP_HASH");
            String existingId = ctx.fieldMap.get("BuildVars#APP_ID");
            String existingHash = ctx.fieldMap.get("BuildVars#APP_HASH");
            String chosenId = null;
            String chosenHash = null;

            // 1. Direct adjacent (I|B|S|C, String) / (String, I|B|S|C) pair on BuildVars in onNextPressed
            List<DexScanner.FieldInfo> reads = scanner.getReadStaticFieldsInMethod(
                    phoneViewDesc, m.name, m.paramDescs, buildVarsDesc);
            List<DexScanner.FieldInfo> filteredReads = new java.util.ArrayList<>(reads.size());
            for (DexScanner.FieldInfo rf : reads) {
                if (isIgnoredBuildVarsField(rf.name) || safetyNetFields.contains(rf.name)) {
                    continue;
                }
                filteredReads.add(rf);
            }
            String fallbackPairId = null;
            String fallbackPairHash = null;
            for (int i = filteredReads.size() - 1; i >= 1; i--) {
                DexScanner.FieldInfo a = filteredReads.get(i - 1);
                DexScanner.FieldInfo b = filteredReads.get(i);
                boolean aInt = isIntLikePrimitive(a.typeDesc);
                boolean bInt = isIntLikePrimitive(b.typeDesc);
                boolean aStr = "Ljava/lang/String;".equals(a.typeDesc);
                boolean bStr = "Ljava/lang/String;".equals(b.typeDesc);
                if (aInt && bStr) {
                    if (fallbackPairId == null) {
                        fallbackPairId = a.name;
                        fallbackPairHash = b.name;
                    }
                    if ((!hasId || a.name.equals(existingId)) && (!hasHash || b.name.equals(existingHash))) {
                        chosenId = a.name;
                        chosenHash = b.name;
                        break;
                    }
                } else if (aStr && bInt) {
                    if (fallbackPairId == null) {
                        fallbackPairId = b.name;
                        fallbackPairHash = a.name;
                    }
                    if ((!hasId || b.name.equals(existingId)) && (!hasHash || a.name.equals(existingHash))) {
                        chosenId = b.name;
                        chosenHash = a.name;
                        break;
                    }
                }
            }
            if (chosenId == null && fallbackPairId != null) chosenId = fallbackPairId;
            if (chosenHash == null && fallbackPairHash != null) chosenHash = fallbackPairHash;

            // 2. 1-hop static getters called in onNextPressed (ExteraGram/AyuGram/Nagram/Momogram)
            if ((!hasId && chosenId == null) || (!hasHash && chosenHash == null)) {
                List<DexScanner.MethodRef> calls = scanner.getCalledMethodsInMethod(
                        phoneViewDesc, m.name, m.paramDescs, null);
                for (int i = calls.size() - 1; i >= 0; i--) {
                    DexScanner.MethodRef ref = calls.get(i);
                    if (ref.paramDescs.length != 0 || ref.ownerDesc == null
                            || ref.ownerDesc.startsWith("Ljava/") || ref.ownerDesc.startsWith("Landroid/")) {
                        continue;
                    }
                    boolean retInt = "I".equals(ref.returnDesc);
                    boolean retStr = "Ljava/lang/String;".equals(ref.returnDesc);
                    if (!retInt && !retStr) continue;
                    if (retInt && (hasId || chosenId != null)) continue;
                    if (retStr && (hasHash || chosenHash != null)) continue;
                    for (DexScanner.FieldInfo hf : scanner.getReadStaticFieldsInMethod(
                            ref.ownerDesc, ref.name, ref.paramDescs, buildVarsDesc)) {
                        if (isIgnoredBuildVarsField(hf.name) || safetyNetFields.contains(hf.name)) continue;
                        if (retInt && isIntLikePrimitive(hf.typeDesc)) {
                            chosenId = hf.name;
                            break;
                        } else if (retStr && "Ljava/lang/String;".equals(hf.typeDesc)) {
                            chosenHash = hf.name;
                            break;
                        }
                    }
                }
            }

            if (!hasId && chosenId != null) {
                ctx.addField("BuildVars", "APP_ID", chosenId);
            }
            if (!hasHash && chosenHash != null) {
                ctx.addField("BuildVars", "APP_HASH", chosenHash);
            }
            if (ctx.fieldMap.containsKey("BuildVars#APP_ID")
                    && ctx.fieldMap.containsKey("BuildVars#APP_HASH")) {
                break;
            }
        }
    }

    private static boolean hasLoginActivityCtor(List<DexScanner.MethodInfo> methods, String loginActDesc) {
        for (DexScanner.MethodInfo m : methods) {
            if ("<init>".equals(m.name) && m.paramDescs.length == 2
                    && loginActDesc.equals(m.paramDescs[0])
                    && "Landroid/content/Context;".equals(m.paramDescs[1])) {
                return true;
            }
        }
        return false;
    }
}
