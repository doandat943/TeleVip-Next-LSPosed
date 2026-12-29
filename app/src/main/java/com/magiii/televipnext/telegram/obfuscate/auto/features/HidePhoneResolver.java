package com.magiii.televipnext.telegram.obfuscate.auto.features;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolves HidePhone UI targets (SettingsActivity#setInfo/subtitleView, SpoilersTextView, TextStyleSpan).
 */
public final class HidePhoneResolver {

    private HidePhoneResolver() {}

    public static void resolveHidePhoneTargets(MappingContext ctx, DexScanner scanner) {
        String userDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
        resolveSettingsActivityHidePhone(ctx, scanner, userDesc);
        resolveUserInfoActivityHidePhone(ctx, scanner);
        resolveSpoilersTextViewAndCell(ctx, scanner);
        resolveTextStyleSpan(ctx, scanner);
    }

    private static void resolveUserInfoActivityHidePhone(MappingContext ctx, DexScanner scanner) {
        String userInfoDesc = "Lorg/telegram/ui/UserInfoActivity;";
        if (!MappingContext.hasClass(scanner, userInfoDesc)) {
            return;
        }
        ctx.addClass(ClassNames.USER_INFO_ACTIVITY, userInfoDesc);

        String uaDesc = ctx.classMap.containsKey(ClassNames.UNIVERSAL_ADAPTER)
                ? DexScanner.javaToDesc(ctx.classMap.get(ClassNames.UNIVERSAL_ADAPTER))
                : null;
        DexScanner.MethodInfo bestFill = findUserInfoFillItems(scanner, userInfoDesc, uaDesc);
        if (bestFill == null && uaDesc != null) {
            bestFill = findUserInfoFillItems(scanner, userInfoDesc, null);
        }
        if (bestFill != null) {
            ctx.addMethod("UserInfoActivity", "fillItems", bestFill.name);
        }
    }

    private static DexScanner.MethodInfo findUserInfoFillItems(
            DexScanner scanner, String userInfoDesc, String requiredAdapterDesc) {
        DexScanner.MethodInfo best = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(userInfoDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2) continue;
            if (!"Ljava/util/ArrayList;".equals(m.paramDescs[0])) continue;
            String p1 = m.paramDescs[1];
            if (p1 == null || !p1.startsWith("L")) continue;
            if (requiredAdapterDesc != null && !requiredAdapterDesc.equals(p1)) continue;
            if ("fillItems".equals(m.name)) {
                return m;
            }
            if (m.getInsnsSize() >= 200 && (best == null || m.getInsnsSize() > best.getInsnsSize())) {
                best = m;
            }
        }
        return best;
    }

    private static void resolveSettingsActivityHidePhone(
            MappingContext ctx, DexScanner scanner, String userDesc) {
        String settingsDesc = null;
        if (ctx.classMap.containsKey(ClassNames.SETTINGS_ACTIVITY)) {
            settingsDesc = DexScanner.javaToDesc(ctx.classMap.get(ClassNames.SETTINGS_ACTIVITY));
        } else if (MappingContext.hasClass(scanner, "Lorg/telegram/ui/SettingsActivity;")) {
            settingsDesc = "Lorg/telegram/ui/SettingsActivity;";
            ctx.addClass(ClassNames.SETTINGS_ACTIVITY, settingsDesc);
        }
        if (settingsDesc == null || userDesc == null) return;

        DexScanner.MethodInfo setInfoMeth = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(settingsDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                    && userDesc.equals(m.paramDescs[0])) {
                if ("setInfo".equals(m.name)) {
                    setInfoMeth = m;
                    break;
                }
                if (setInfoMeth == null || m.getInsnsSize() > setInfoMeth.getInsnsSize()) {
                    setInfoMeth = m;
                }
            }
        }
        if (setInfoMeth == null) return;

        ctx.addMethod("SettingsActivity", "setInfo", setInfoMeth.name);
        for (DexScanner.MethodInfo m : scanner.getMethods(settingsDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if ("<init>".equals(m.name) || "<clinit>".equals(m.name)
                    || "onResume".equals(m.name) || "onPause".equals(m.name)
                    || "onFragmentDestroy".equals(m.name) || m.getInsnsSize() > 24) {
                continue;
            }
            boolean callsSetInfo = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    settingsDesc, m.name, m.paramDescs, settingsDesc)) {
                if (setInfoMeth.name.equals(ref.name) && ref.paramDescs.length == 1
                        && userDesc.equals(ref.paramDescs[0])) {
                    callsSetInfo = true;
                    break;
                }
            }
            if (callsSetInfo) {
                if ("setInfo".equals(m.name)) {
                    ctx.addMethod("SettingsActivity", "setInfo0", m.name);
                    break;
                }
                if (!ctx.methodMap.containsKey("SettingsActivity#setInfo0")) {
                    ctx.addMethod("SettingsActivity", "setInfo0", m.name);
                }
            }
        }

        String subtitleField = null;
        for (DexScanner.FieldInfo f : scanner.getFields(settingsDesc)) {
            if (!f.isStatic && isTextViewOrSubclass(scanner, f.typeDesc)
                    && "subtitleView".equals(f.name)) {
                subtitleField = f.name;
                break;
            }
        }
        if (subtitleField == null) {
            List<String> tvReads = new ArrayList<>();
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    settingsDesc, setInfoMeth.name, setInfoMeth.paramDescs, settingsDesc)) {
                if (isTextViewOrSubclass(scanner, rf.typeDesc) && !tvReads.contains(rf.name)) {
                    tvReads.add(rf.name);
                }
            }
            if (tvReads.size() >= 2) {
                subtitleField = tvReads.get(1);
            }
        }
        if (subtitleField != null) {
            ctx.addField("SettingsActivity", "subtitleView", subtitleField);
        }
    }

    private static boolean isTextViewOrSubclass(DexScanner scanner, String typeDesc) {
        return "Landroid/widget/TextView;".equals(typeDesc)
                || (typeDesc != null && scanner.isSubclassOf(typeDesc, "Landroid/widget/TextView;"));
    }

    private static void resolveSpoilersTextViewAndCell(MappingContext ctx, DexScanner scanner) {
        String spoilersDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/spoilers/SpoilersTextView;")
                ? "Lorg/telegram/ui/Components/spoilers/SpoilersTextView;" : null;
        String tdcDesc = ctx.classMap.containsKey(ClassNames.TEXT_DETAIL_CELL)
                ? DexScanner.javaToDesc(ctx.classMap.get(ClassNames.TEXT_DETAIL_CELL))
                : (MappingContext.hasClass(scanner, "Lorg/telegram/ui/Cells/TextDetailCell;")
                        ? "Lorg/telegram/ui/Cells/TextDetailCell;"
                        : null);
        if (spoilersDesc == null && tdcDesc != null) {
            for (DexScanner.FieldInfo f : scanner.getFields(tdcDesc)) {
                if (f.isStatic || !isSpoilersTextViewClass(scanner, f.typeDesc)) {
                    continue;
                }
                if (hasContextOneArgConstructor(scanner, f.typeDesc)) {
                    spoilersDesc = f.typeDesc;
                    break;
                }
            }
        }
        if (spoilersDesc == null) {
            spoilersDesc = scanner.findClassByPredicate("Lorg/telegram/ui/", null,
                    (desc, fields, methods) -> isSpoilersTextViewClass(scanner, desc)
                            && hasContextOneArgConstructor(scanner, desc));
            if (spoilersDesc == null) {
                spoilersDesc = scanner.findClassByPredicate(null, null,
                        (desc, fields, methods) -> isSpoilersTextViewClass(scanner, desc)
                                && hasContextOneArgConstructor(scanner, desc));
            }
        }
        if (spoilersDesc != null) {
            ctx.addClass(ClassNames.SPOILERS_TEXT_VIEW, spoilersDesc);
        }

        if (tdcDesc != null) {
            String textViewField = null;
            if (spoilersDesc != null) {
                String firstMatch = null;
                for (DexScanner.FieldInfo f : scanner.getFields(tdcDesc)) {
                    if (!f.isStatic && spoilersDesc.equals(f.typeDesc)) {
                        if ("textView".equals(f.name)) {
                            textViewField = f.name;
                            break;
                        }
                        if (firstMatch == null) {
                            firstMatch = f.name;
                        }
                    }
                }
                if (textViewField == null) {
                    textViewField = firstMatch;
                }
            }
            if (textViewField != null) {
                ctx.addField("TextDetailCell", "textView", textViewField);
            }
        }
    }

    private static void resolveTextStyleSpan(MappingContext ctx, DexScanner scanner) {
        String tssDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/TextStyleSpan;")
                ? "Lorg/telegram/ui/Components/TextStyleSpan;" : null;
        String runDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/TextStyleSpan$TextStyleRun;")
                ? "Lorg/telegram/ui/Components/TextStyleSpan$TextStyleRun;" : null;
        String msgEntityDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$MessageEntity");
        if (tssDesc == null || runDesc == null) {
            final String[] found = new String[2];
            scanner.findClassByPredicate(null, "Landroid/text/style/MetricAffectingSpan;", (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (!"<init>".equals(m.name) || m.paramDescs.length < 1 || m.paramDescs.length > 3) continue;
                    String candRun = m.paramDescs[0];
                    if (candRun == null || !candRun.startsWith("L")
                            || candRun.startsWith("Ljava/") || candRun.startsWith("Landroid/")) {
                        continue;
                    }
                    boolean restInts = true;
                    for (int pi = 1; pi < m.paramDescs.length; pi++) {
                        if (!"I".equals(m.paramDescs[pi])) {
                            restInts = false;
                            break;
                        }
                    }
                    if (!restInts) continue;

                    int intCount = 0;
                    boolean hasMsgEntityField = false;
                    for (DexScanner.FieldInfo rf : scanner.getFields(candRun)) {
                        if (rf.isStatic) continue;
                        if ("I".equals(rf.typeDesc)) {
                            intCount++;
                        } else if (msgEntityDesc.equals(rf.typeDesc)) {
                            hasMsgEntityField = true;
                        }
                    }
                    if (intCount < 3) continue;
                    boolean hasFontString = false;
                    if (!hasMsgEntityField) {
                        for (DexScanner.MethodInfo rm : scanner.getMethods(candRun)) {
                            if (rm.usesString("fonts/mw_bold.ttf")
                                    || rm.usesString("fonts/ritalic.ttf")
                                    || rm.usesString("fonts/rmediumitalic.ttf")) {
                                hasFontString = true;
                                break;
                            }
                        }
                    }
                    if (hasMsgEntityField || hasFontString) {
                        found[0] = desc;
                        found[1] = candRun;
                        return true;
                    }
                }
                return false;
            });
            if (tssDesc == null) tssDesc = found[0];
            if (runDesc == null) runDesc = found[1];
        }
        if (tssDesc != null && runDesc != null) {
            ctx.addClass(ClassNames.TEXT_STYLE_SPAN, tssDesc);
            ctx.addClass(ClassNames.TEXT_STYLE_RUN, runDesc);
            String flagsField = null;
            for (DexScanner.FieldInfo f : scanner.getFields(runDesc)) {
                if (!f.isStatic && "I".equals(f.typeDesc) && "flags".equals(f.name)) {
                    flagsField = f.name;
                    break;
                }
            }
            if (flagsField == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(runDesc)) {
                    if ("<init>".equals(m.name) && m.paramDescs.length == 1
                            && runDesc.equals(m.paramDescs[0])) {
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                runDesc, "<init>", m.paramDescs, runDesc)) {
                            if ("I".equals(wf.typeDesc)) {
                                flagsField = wf.name;
                                break;
                            }
                        }
                        break;
                    }
                }
            }
            if (flagsField != null) {
                ctx.addField("TextStyleRun", "flags", flagsField);
            }
        }
    }

    private static boolean hasContextOneArgConstructor(DexScanner scanner, String desc) {
        for (DexScanner.MethodInfo m : scanner.getMethods(desc)) {
            if ("<init>".equals(m.name) && m.paramDescs.length == 1
                    && "Landroid/content/Context;".equals(m.paramDescs[0])) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSpoilersTextViewClass(DexScanner scanner, String desc) {
        if (desc == null || "Landroid/widget/TextView;".equals(desc)
                || !scanner.isSubclassOf(desc, "Landroid/widget/TextView;")) {
            return false;
        }
        boolean hasStack = false;
        boolean hasPath = false;
        for (DexScanner.FieldInfo f : scanner.getFields(desc)) {
            if (f.isStatic) continue;
            if ("Ljava/util/Stack;".equals(f.typeDesc)) hasStack = true;
            else if ("Landroid/graphics/Path;".equals(f.typeDesc)) hasPath = true;
            if (hasStack && hasPath) return true;
        }
        return false;
    }
}
