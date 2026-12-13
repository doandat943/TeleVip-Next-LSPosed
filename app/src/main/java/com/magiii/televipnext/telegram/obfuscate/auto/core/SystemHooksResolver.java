package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolves obfuscated {@code FileLog} (disable logging) and {@code VoIPHelper} (call info / privacy) mappings.
 */
public final class SystemHooksResolver {

    private SystemHooksResolver() {}

    public static void resolveLoggingHooks(MappingContext ctx, DexScanner scanner) {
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

    public static void resolveVoIPHelper(MappingContext ctx, DexScanner scanner) {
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


    /**
     * Resolves {@code SecretChatHelper} ({@code sendScreenshotMessage}, {@code processUpdateEncryption},
     * {@code performSendEncryptedRequest}), {@code SharedConfig} privacy/UX symbols
     * ({@code getChatSwipeAction}, {@code appLocked}, {@code passcodeHash},
     * {@code saveConfig}), {@code NotificationsController#playInChatSound}, {@code MediaController}
     * playback symbols, {@code ChatMessageCell} declutter hooks, and {@code PhotoViewer#seekVideoOrWebTo}.
     */
}
