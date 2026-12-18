package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.HashMap;
import java.util.Map;

/**
 * Resolves obfuscated {@code LocaleController} and {@code FastDateFormat} mappings.
 */
public final class LocaleResolver {

    private LocaleResolver() {}

    public static void resolveLocaleController(MappingContext ctx, DexScanner scanner, String chatActDesc) {
        String localeCtrlDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", null, "LanguageName");
        if (localeCtrlDesc == null) return;

        ctx.addClass(ClassNames.LOCALE_CONTROLLER, localeCtrlDesc);
        String localeGetInst = scanner.findSingleMethod(localeCtrlDesc, true, localeCtrlDesc);
        ctx.addMethod("LocaleController", "getInstance", localeGetInst);

        // LocaleController#getString: static (I) -> String (delegates to 2-arg getString(String, int) or (int, String))
        String localeGetString = null;
        String localeGetStringByKey = null;
        DexScanner.MethodInfo bestLocaleGetString = null;
        String bestTwoArgGetString = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
            if (!m.isStatic || !"Ljava/lang/String;".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"I".equals(m.paramDescs[0])
                    || m.name.startsWith("lambda$")) {
                continue;
            }
            String twoArgTarget = null;
            if (m.getInsnsSize() > 0) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        localeCtrlDesc, m.name, m.paramDescs, localeCtrlDesc)) {
                    if ("Ljava/lang/String;".equals(ref.returnDesc) && ref.paramDescs.length == 2
                            && (("I".equals(ref.paramDescs[0]) && "Ljava/lang/String;".equals(ref.paramDescs[1]))
                            || ("Ljava/lang/String;".equals(ref.paramDescs[0]) && "I".equals(ref.paramDescs[1])))) {
                        twoArgTarget = ref.name;
                        break;
                    }
                }
            }
            if ("getString".equals(m.name)) {
                localeGetString = m.name;
                localeGetStringByKey = twoArgTarget != null ? twoArgTarget : "getString";
                break;
            }
            if (twoArgTarget != null && (bestLocaleGetString == null
                    || m.getInsnsSize() < bestLocaleGetString.getInsnsSize())) {
                bestLocaleGetString = m;
                bestTwoArgGetString = twoArgTarget;
            }
        }
        if (localeGetString == null && bestLocaleGetString != null) {
            localeGetString = bestLocaleGetString.name;
            localeGetStringByKey = bestTwoArgGetString;
        }
        ctx.addMethod("LocaleController", "getString", localeGetString);
        if (localeGetStringByKey != null) {
            ctx.addMethod("LocaleController", "getStringByKey", localeGetStringByKey);
        }

        String isRtlField = scanner.findSingleField(localeCtrlDesc, true, "Z");
        if (isRtlField == null && chatActDesc != null) {
            Map<String, Integer> rtlReads = new HashMap<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                        chatActDesc, m.name, m.paramDescs, localeCtrlDesc)) {
                    if ("Z".equals(rf.typeDesc)) {
                        Integer c = rtlReads.get(rf.name);
                        rtlReads.put(rf.name, c == null ? 1 : c + 1);
                    }
                }
            }
            int bestCount = 0;
            for (Map.Entry<String, Integer> e : rtlReads.entrySet()) {
                if (e.getValue() > bestCount) {
                    bestCount = e.getValue();
                    isRtlField = e.getKey();
                }
            }
        }
        ctx.addField("LocaleController", "isRTL", isRtlField);

        String getCurLocale = MappingContext.hasZeroArgMethodNamed(scanner, localeCtrlDesc, "getCurrentLocale")
                ? "getCurrentLocale"
                : scanner.findSingleMethod(localeCtrlDesc, false, "Ljava/util/Locale;");
        if (getCurLocale != null) {
            ctx.addMethod("LocaleController", "getCurrentLocale", getCurLocale);
        }
        String curLocaleField = MappingContext.hasFieldNamed(scanner, localeCtrlDesc, "currentLocale")
                ? "currentLocale" : null;
        if (curLocaleField == null && getCurLocale != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    localeCtrlDesc, getCurLocale, new String[0], localeCtrlDesc)) {
                if ("Ljava/util/Locale;".equals(rf.typeDesc)) {
                    curLocaleField = rf.name;
                    break;
                }
            }
        }
        if (curLocaleField == null) {
            curLocaleField = scanner.findSingleField(localeCtrlDesc, false, "Ljava/util/Locale;");
        }
        if (curLocaleField == null) {
            Map<String, Integer> localeReads = new HashMap<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
                if (m.isStatic || m.codeOff == 0) continue;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        localeCtrlDesc, m.name, m.paramDescs, localeCtrlDesc)) {
                    if ("Ljava/util/Locale;".equals(rf.typeDesc)) {
                        localeReads.put(rf.name, localeReads.getOrDefault(rf.name, 0) + 1);
                    }
                }
            }
            int bestReads = 0;
            for (Map.Entry<String, Integer> e : localeReads.entrySet()) {
                if (e.getValue() > bestReads) {
                    bestReads = e.getValue();
                    curLocaleField = e.getKey();
                }
            }
        }
        ctx.addField("LocaleController", "currentLocale", curLocaleField);

        String fmtShort = scanner.findSingleMethod(localeCtrlDesc, true, "Ljava/lang/String;", "I", "[I");
        if (fmtShort == null) {
            fmtShort = scanner.findSingleMethod(localeCtrlDesc, true, "Ljava/lang/String;", "[I", "I");
        }
        ctx.addMethod("LocaleController", "formatShortNumber", fmtShort);

        for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
            if (m.isStatic && "Ljava/lang/String;".equals(m.returnDesc)
                    && m.paramDescs.length == 2 && "J".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                    && m.usesString(" ") && m.usesString("LOC_ERR")) {
                ctx.addMethod("LocaleController", "formatYearMont", m.name);
                break;
            }
        }

        // Prefer exact method names first (avoids mis-resolving getFormatterDayWithSeconds when both strings live in recreateFormatters)
        String fastDateFmtDesc = "Lorg/telegram/messenger/time/FastDateFormat;";
        String fmtDay = null;
        String fmtDaySec = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
            if (m.isStatic || m.paramDescs.length != 0) continue;
            if ("getFormatterDay".equals(m.name) && m.returnDesc.startsWith("L") && !m.returnDesc.startsWith("Ljava/")) {
                fmtDay = m.name;
                fastDateFmtDesc = m.returnDesc;
            } else if ("getFormatterDayWithSeconds".equals(m.name) && m.returnDesc.startsWith("L") && !m.returnDesc.startsWith("Ljava/")) {
                fmtDaySec = m.name;
                fastDateFmtDesc = m.returnDesc;
            }
        }
        if (fmtDay == null) {
            fmtDay = scanner.findMethodByString(localeCtrlDesc, "formatterDay24H", false, fastDateFmtDesc);
        }
        if (fmtDaySec == null) {
            fmtDaySec = scanner.findMethodByString(localeCtrlDesc, "formatterDayWithSeconds24H", false, fastDateFmtDesc);
        }
        if (fmtDay == null || fmtDaySec == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
                if (!m.isStatic && m.paramDescs.length == 0 && m.returnDesc.startsWith("L") && !m.returnDesc.startsWith("Ljava/")) {
                    if (fmtDay == null && m.usesString("formatterDay24H")) {
                        fmtDay = m.name;
                        fastDateFmtDesc = m.returnDesc;
                    } else if (fmtDaySec == null && !m.name.equals(fmtDay) && m.usesString("formatterDayWithSeconds24H")) {
                        fmtDaySec = m.name;
                        fastDateFmtDesc = m.returnDesc;
                    }
                }
            }
        }
        if (fmtDay != null) {
            ctx.addMethod("LocaleController", "getFormatterDay", fmtDay);
        }
        if (fmtDaySec != null && !fmtDaySec.equals(fmtDay)) {
            ctx.addMethod("LocaleController", "getFormatterDayWithSeconds", fmtDaySec);
        }
        if ((fmtDay != null || fmtDaySec != null) && !scanner.getMethods(fastDateFmtDesc).isEmpty()) {
            ctx.addClass(ClassNames.FAST_DATE_FORMAT, fastDateFmtDesc);
            String fmtMeth = scanner.findSingleMethod(fastDateFmtDesc, false, "Ljava/lang/String;", "J");
            if (fmtMeth != null) {
                ctx.addMethod("FastDateFormat", "format", fmtMeth);
            }
        }

        resolveStatusFormatters(ctx, scanner, localeCtrlDesc);
    }

    private static void resolveStatusFormatters(MappingContext ctx, DexScanner scanner, String localeCtrlDesc) {
        String userDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
        if (userDesc == null) return;

        DexScanner.MethodInfo formatUserStatus = null;
        int f4Count = 0;
        DexScanner.MethodInfo singleF4 = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
            if (!m.isStatic || !"Ljava/lang/String;".equals(m.returnDesc)) continue;
            if (m.paramDescs.length == 4
                    && "I".equals(m.paramDescs[0])
                    && userDesc.equals(m.paramDescs[1])
                    && "[Z".equals(m.paramDescs[2])
                    && "[Z".equals(m.paramDescs[3])) {
                singleF4 = m;
                f4Count++;
                if ("formatUserStatus".equals(m.name)) {
                    formatUserStatus = m;
                    break;
                }
                if (m.usesString("Online") && (m.usesString("Lately") || m.usesString("ALongTimeAgo"))) {
                    formatUserStatus = m;
                }
            }
        }
        if (formatUserStatus == null && f4Count == 1) {
            formatUserStatus = singleF4;
        }
        if (formatUserStatus != null) {
            ctx.addMethod("LocaleController", "formatUserStatus", formatUserStatus.name);
            String fmtDateOnline = null;
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                    localeCtrlDesc, formatUserStatus.name, formatUserStatus.paramDescs, localeCtrlDesc)) {
                if (!"Ljava/lang/String;".equals(mr.returnDesc) || mr.paramDescs.length != 2) continue;
                boolean normalOrder = "J".equals(mr.paramDescs[0]) && "[Z".equals(mr.paramDescs[1]);
                boolean swappedOrder = "[Z".equals(mr.paramDescs[0]) && "J".equals(mr.paramDescs[1]);
                if (normalOrder || swappedOrder) {
                    fmtDateOnline = mr.name;
                    if ("formatDateOnline".equals(mr.name)) break;
                }
            }
            if (fmtDateOnline == null) {
                fmtDateOnline = MappingContext.hasMethodNamed(scanner, localeCtrlDesc, "formatDateOnline")
                        ? "formatDateOnline"
                        : scanner.findSingleMethod(localeCtrlDesc, true, "Ljava/lang/String;", "J", "[Z");
                if (fmtDateOnline == null) {
                    fmtDateOnline = scanner.findSingleMethod(localeCtrlDesc, true, "Ljava/lang/String;", "[Z", "J");
                }
            }
            if (fmtDateOnline != null) {
                ctx.addMethod("LocaleController", "formatDateOnline", fmtDateOnline);
            }
        }
    }

}
