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
    private static final String ANCHOR_SMS_FEE_ALT = "SMSFeePurchaseTextDays";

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
        String found = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/ui/", baseFragmentDesc, ANCHOR_ON_AUTH_SUCCESS);
        if (found == null) {
            found = MappingContext.findClassByStringsWithFallback(
                    scanner, "Lorg/telegram/ui/", baseFragmentDesc, "saved_tokens_login");
        }
        return found;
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
        if (byStr == null) {
            byStr = scanner.findClassByStrings(null, superDesc, ANCHOR_SMS_FEE_ALT);
        }
        if (byStr != null && hasLoginActivityCtor(scanner.getMethods(byStr), loginActDesc)) {
            return byStr;
        }
        AtomicReference<String> matched = new AtomicReference<>();
        scanner.findClassByPredicate(null, superDesc, (desc, fields, methods) -> {
            if (!hasLoginActivityCtor(methods, loginActDesc)) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (m.usesString(ANCHOR_SMS_FEE) || m.usesString(ANCHOR_SMS_FEE_ALT)) {
                    matched.set(desc);
                    return true;
                }
            }
            return false;
        });
        return matched.get();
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

        String sendCodeDesc = ctx.resolvedDescOrRaw(ClassNames.TL_AUTH_SEND_CODE);
        for (DexScanner.MethodInfo m : scanner.getMethods(phoneViewDesc)) {
            if (m.isStatic) continue;
            if (scanner.getWrittenFieldsInMethod(phoneViewDesc, m.name, m.paramDescs, sendCodeDesc).isEmpty()) {
                continue;
            }
            List<DexScanner.FieldInfo> reads = scanner.getReadStaticFieldsInMethod(
                    phoneViewDesc, m.name, m.paramDescs, buildVarsDesc);
            List<DexScanner.FieldInfo> filteredReads = new java.util.ArrayList<>(reads.size());
            for (DexScanner.FieldInfo rf : reads) {
                if ("BUILD_VERSION".equals(rf.name)
                        || "BUILD_VERSION_STRING".equals(rf.name)
                        || "SMS_HASH".equals(rf.name)) {
                    continue;
                }
                filteredReads.add(rf);
            }
            if (filteredReads.isEmpty()) continue;

            boolean hasId = ctx.fieldMap.containsKey("BuildVars#APP_ID");
            boolean hasHash = ctx.fieldMap.containsKey("BuildVars#APP_HASH");
            String existingId = ctx.fieldMap.get("BuildVars#APP_ID");
            String existingHash = ctx.fieldMap.get("BuildVars#APP_HASH");
            String chosenId = null;
            String chosenHash = null;

            // Prefer adjacent (I|B|S, String) / (String, I|B|S) pair closest to TL_auth_sendCode writes (end of method).
            for (int i = filteredReads.size() - 1; i >= 1; i--) {
                DexScanner.FieldInfo a = filteredReads.get(i - 1);
                DexScanner.FieldInfo b = filteredReads.get(i);
                boolean aInt = "I".equals(a.typeDesc) || "B".equals(a.typeDesc) || "S".equals(a.typeDesc);
                boolean bInt = "I".equals(b.typeDesc) || "B".equals(b.typeDesc) || "S".equals(b.typeDesc);
                boolean aStr = "Ljava/lang/String;".equals(a.typeDesc);
                boolean bStr = "Ljava/lang/String;".equals(b.typeDesc);
                if (aInt && bStr) {
                    if ((!hasId || a.name.equals(existingId)) && (!hasHash || b.name.equals(existingHash))) {
                        chosenId = a.name;
                        chosenHash = b.name;
                        break;
                    }
                } else if (aStr && bInt) {
                    if ((!hasId || b.name.equals(existingId)) && (!hasHash || a.name.equals(existingHash))) {
                        chosenId = b.name;
                        chosenHash = a.name;
                        break;
                    }
                }
            }
            if (!hasId && chosenId == null) {
                for (int i = filteredReads.size() - 1; i >= 0; i--) {
                    DexScanner.FieldInfo rf = filteredReads.get(i);
                    if ("I".equals(rf.typeDesc) || "B".equals(rf.typeDesc) || "S".equals(rf.typeDesc)) {
                        chosenId = rf.name;
                        break;
                    }
                }
            }
            if (!hasHash && chosenHash == null) {
                for (int i = filteredReads.size() - 1; i >= 0; i--) {
                    DexScanner.FieldInfo rf = filteredReads.get(i);
                    if ("Ljava/lang/String;".equals(rf.typeDesc)) {
                        chosenHash = rf.name;
                        break;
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
