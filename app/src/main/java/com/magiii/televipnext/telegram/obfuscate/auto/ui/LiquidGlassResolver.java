package com.magiii.televipnext.telegram.obfuscate.auto.ui;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves Liquid Glass, blur, MessageDrawable, and ChatMessageCell background draw mappings.
 */
public final class LiquidGlassResolver {

    private LiquidGlassResolver() {}

    private static void resolveLiteModeGlass(MappingContext ctx, DexScanner scanner, String sharedConfigDesc) {
        String liteModeDesc = "Lorg/telegram/messenger/LiteMode;";
        if (!MappingContext.hasClass(scanner, liteModeDesc)) {
            liteModeDesc = MappingContext.findClassByStringsWithFallback(
                    scanner, "Lorg/telegram/messenger/", null, "lite_mode6", "lite_mode5");
        }
        if (liteModeDesc == null) {
            return;
        }
        ctx.addClass(ClassNames.LITE_MODE, liteModeDesc);

        String glassEngineDesc = null;
        String getCurrentGlassSettings = null;
        DexScanner.MethodInfo glassCheckMeth = null;

        // Locate LiteMode.onFlagsUpdate(int, int) and follow its call to GlassEngine.getCurrentGlassSettings().
        DexScanner.MethodInfo onFlagsUpdate = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(liteModeDesc)) {
            if (m.isStatic && "V".equals(m.returnDesc)
                    && m.paramDescs.length == 2
                    && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])
                    && m.containsConstInt(256) && m.containsConstInt(262144)) {
                onFlagsUpdate = m;
                break;
            }
        }
        if (onFlagsUpdate != null) {
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    liteModeDesc, onFlagsUpdate.name, onFlagsUpdate.paramDescs, null)) {
                if (ref.paramDescs.length != 0 || ref.returnDesc == null || !ref.returnDesc.startsWith("L")) {
                    continue;
                }
                if (liteModeDesc.equals(ref.ownerDesc)
                        || ref.ownerDesc.startsWith("Ljava/")
                        || ref.ownerDesc.startsWith("Landroid/")) {
                    continue;
                }
                DexScanner.MethodInfo targetMeth = findGlassSettingsMethod(scanner, ref.ownerDesc, ref.name);
                if (targetMeth == null) {
                    continue;
                }
                if (targetMeth.containsConstInt(256) && targetMeth.containsConstInt(262144)) {
                    glassEngineDesc = ref.ownerDesc;
                    getCurrentGlassSettings = ref.name;
                    glassCheckMeth = targetMeth;
                    break;
                }
                DexScanner.MethodInfo nestedCheck = findCalledGlassCheckMethod(scanner, ref.ownerDesc, targetMeth);
                if (nestedCheck != null) {
                    glassEngineDesc = ref.ownerDesc;
                    getCurrentGlassSettings = ref.name;
                    glassCheckMeth = nestedCheck;
                    break;
                }
            }
        }

        if (glassEngineDesc == null) {
            final String lmDesc = liteModeDesc;
            glassEngineDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic || m.paramDescs.length != 0 || m.returnDesc == null) continue;
                    if (!"V".equals(m.returnDesc) && !m.returnDesc.startsWith("L")) continue;
                    if (!m.containsConstInt(256) || !m.containsConstInt(262144)) continue;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(desc, m.name, m.paramDescs, lmDesc)) {
                        if (ref.paramDescs.length == 1 && "I".equals(ref.paramDescs[0]) && "Z".equals(ref.returnDesc)) {
                            return true;
                        }
                    }
                }
                return false;
            });
        }
        if (glassEngineDesc != null) {
            ctx.addClass(ClassNames.GLASS_ENGINE, glassEngineDesc);
        }

        if (glassCheckMeth == null && glassEngineDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(glassEngineDesc)) {
                if (m.isStatic && m.paramDescs.length == 0 && m.returnDesc != null
                        && ("V".equals(m.returnDesc) || m.returnDesc.startsWith("L"))
                        && m.containsConstInt(256) && m.containsConstInt(262144)) {
                    glassCheckMeth = m;
                    break;
                }
            }
        }

        String liteIsEnabled = null;
        if (glassCheckMeth != null) {
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    glassEngineDesc, glassCheckMeth.name, glassCheckMeth.paramDescs, liteModeDesc)) {
                if (ref.paramDescs.length == 1 && "I".equals(ref.paramDescs[0]) && "Z".equals(ref.returnDesc)) {
                    liteIsEnabled = ref.name;
                    break;
                }
            }
        }
        if (liteIsEnabled == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(liteModeDesc)) {
                if (m.isStatic && "isEnabled".equals(m.name)
                        && "Z".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                    liteIsEnabled = m.name;
                    break;
                }
            }
        }
        if (liteIsEnabled != null) {
            ctx.addMethod("LiteMode", "isEnabled", liteIsEnabled);
        }

        if (glassEngineDesc != null) {
            if (getCurrentGlassSettings == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(glassEngineDesc)) {
                    if (m.isStatic && m.paramDescs.length == 0
                            && m.returnDesc != null && m.returnDesc.startsWith("L")
                            && "getCurrentGlassSettings".equals(m.name)) {
                        getCurrentGlassSettings = m.name;
                        break;
                    }
                }
            }
            if (getCurrentGlassSettings == null && glassCheckMeth != null
                    && glassCheckMeth.returnDesc != null && glassCheckMeth.returnDesc.startsWith("L")) {
                getCurrentGlassSettings = glassCheckMeth.name;
            }
            if (getCurrentGlassSettings != null) {
                ctx.addMethod("GlassEngine", "getCurrentGlassSettings", getCurrentGlassSettings);
            }
            String genField = scanner.findSingleField(glassEngineDesc, true, "I");
            if (genField != null) {
                ctx.addField("GlassEngine", "glassSettingsGenerationId", genField);
            }
        }

        if (sharedConfigDesc != null) {
            String canBlurChat = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                if (m.isStatic && "canBlurChat".equals(m.name)
                        && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    canBlurChat = m.name;
                    break;
                }
            }
            if (canBlurChat == null && liteIsEnabled != null) {
                DexScanner.MethodInfo chatBlurMeth = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                    if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                    if (!m.containsConstInt(256)) continue;
                    boolean callsLiteIsEnabled = false;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            sharedConfigDesc, m.name, m.paramDescs, liteModeDesc)) {
                        if (liteIsEnabled.equals(ref.name) && ref.paramDescs.length == 1
                                && "I".equals(ref.paramDescs[0]) && "Z".equals(ref.returnDesc)) {
                            callsLiteIsEnabled = true;
                            break;
                        }
                    }
                    if (callsLiteIsEnabled) {
                        if (chatBlurMeth == null || m.getInsnsSize() < chatBlurMeth.getInsnsSize()) {
                            chatBlurMeth = m;
                        }
                    }
                }
                if (chatBlurMeth != null) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            sharedConfigDesc, chatBlurMeth.name, chatBlurMeth.paramDescs, sharedConfigDesc)) {
                        if (ref.paramDescs.length == 0 && "Z".equals(ref.returnDesc)) {
                            canBlurChat = ref.name;
                            break;
                        }
                    }
                }
            }
            if (canBlurChat != null) {
                ctx.addMethod("SharedConfig", "canBlurChat", canBlurChat);
            }
        }
    }

    public static void resolveLiquidGlass(MappingContext ctx, DexScanner scanner, String sharedConfigDesc) {
        resolveLiteModeGlass(ctx, scanner, sharedConfigDesc);

        String lgeDesc = scanner.findClassByStrings(
                null, null, "refract_intensity", "refract_index", "foreground_color_premultiplied");
        if (lgeDesc != null) {
            ctx.addClass(ClassNames.LIQUID_GLASS_EFFECT, lgeDesc);
            for (DexScanner.MethodInfo m : scanner.getMethods(lgeDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 15
                        && "I".equals(m.paramDescs[11]) && "I".equals(m.paramDescs[14])
                        && "F".equals(m.paramDescs[0]) && "F".equals(m.paramDescs[8])
                        && "F".equals(m.paramDescs[9]) && "F".equals(m.paramDescs[10])
                        && "F".equals(m.paramDescs[12]) && "F".equals(m.paramDescs[13])) {
                    ctx.addMethod("LiquidGlassEffect", "update", m.name);
                    break;
                }
            }
        }

        String bbdImplDesc = scanner.findClassByStrings(null, null, "BlurredNode", "BlurredFill");
        if (bbdImplDesc != null) {
            ctx.addClass(ClassNames.BLURRED_BACKGROUND_DRAWABLE_IMPL, bbdImplDesc);
            String implDrawBool = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(bbdImplDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 1
                        && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            bbdImplDesc, m.name, m.paramDescs, bbdImplDesc)) {
                        if ("Z".equals(rf.typeDesc)) {
                            implDrawBool = rf.name;
                            break;
                        }
                    }
                    if (implDrawBool != null) break;
                }
            }
            if (implDrawBool != null) {
                ctx.addField("BlurredBackgroundDrawable$ImplRenderNode", "invalidated", implDrawBool);
            }
            String bbdDesc = null;
            for (DexScanner.FieldInfo fi : scanner.getFields(bbdImplDesc)) {
                if (!fi.isStatic && fi.typeDesc != null && fi.typeDesc.startsWith("L")
                        && !fi.typeDesc.startsWith("Landroid/") && !fi.typeDesc.startsWith("Ljava/")
                        && !fi.typeDesc.equals(lgeDesc)
                        && scanner.isSubclassOf(fi.typeDesc, "Landroid/graphics/drawable/Drawable;")) {
                    for (DexScanner.MethodInfo om : scanner.getMethods(fi.typeDesc)) {
                        if ("draw".equals(om.name)) {
                            bbdDesc = fi.typeDesc;
                            break;
                        }
                    }
                    if (bbdDesc != null) break;
                }
            }
            if (bbdDesc != null) {
                ctx.addClass(ClassNames.BLURRED_BACKGROUND_DRAWABLE, bbdDesc);
                String implSuper = scanner.getSuperClass(bbdImplDesc);
                DexScanner.MethodInfo resolveImplMeth = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(bbdDesc)) {
                    if (!m.isStatic && m.paramDescs.length == 0 && implSuper != null && implSuper.equals(m.returnDesc)) {
                        if ("resolveImpl".equals(m.name)) {
                            resolveImplMeth = m;
                            break;
                        }
                        if (resolveImplMeth == null
                                || (m.containsConstInt(33) && !resolveImplMeth.containsConstInt(33))
                                || (m.containsConstInt(33) == resolveImplMeth.containsConstInt(33)
                                && m.getInsnsSize() > resolveImplMeth.getInsnsSize())) {
                            resolveImplMeth = m;
                        }
                    }
                }
                if (resolveImplMeth != null) {
                    ctx.addMethod("BlurredBackgroundDrawable", "resolveImpl", resolveImplMeth.name);
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            bbdDesc, resolveImplMeth.name, resolveImplMeth.paramDescs, bbdDesc)) {
                        if ("Z".equals(rf.typeDesc)) {
                            ctx.addField("BlurredBackgroundDrawable", "implInvalidated", rf.name);
                            break;
                        }
                    }
                }

                String allowedField = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(bbdDesc)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0 && m.containsConstInt(33)) {
                        java.util.Set<String> reads = new java.util.HashSet<>();
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                bbdDesc, m.name, m.paramDescs, bbdDesc)) {
                            if ("Z".equals(rf.typeDesc)) reads.add(rf.name);
                        }
                        if (reads.size() == 1) {
                            allowedField = reads.iterator().next();
                            break;
                        }
                    }
                }
                if (allowedField == null && resolveImplMeth != null) {
                    java.util.List<String> boolOrder = new java.util.ArrayList<>();
                    java.util.Map<String, Integer> boolCounts = new java.util.HashMap<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            bbdDesc, resolveImplMeth.name, resolveImplMeth.paramDescs, bbdDesc)) {
                        if ("Z".equals(rf.typeDesc)) {
                            boolOrder.add(rf.name);
                            boolCounts.put(rf.name, boolCounts.getOrDefault(rf.name, 0) + 1);
                        }
                    }
                    String firstBool = boolOrder.isEmpty() ? null : boolOrder.get(0);
                    for (String name : boolOrder) {
                        if (!name.equals(firstBool) && boolCounts.getOrDefault(name, 0) >= 2) {
                            allowedField = name;
                            break;
                        }
                    }
                }
                if (allowedField != null) {
                    ctx.addField("BlurredBackgroundDrawable", "liquidGlassEffectAllowed", allowedField);
                }
            }
        }
        resolveMessageDrawable(ctx, scanner);
    }

    private static void resolveMessageDrawable(MappingContext ctx, DexScanner scanner) {
        String mdDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (fields.size() < 25 || !scanner.isSubclassOf(desc, "Landroid/graphics/drawable/Drawable;")) {
                return false;
            }
            boolean hasPath = false;
            boolean hasMatrix = false;
            boolean hasPaint = false;
            for (DexScanner.FieldInfo fi : fields) {
                if (fi.isStatic) continue;
                if ("Landroid/graphics/Path;".equals(fi.typeDesc)) hasPath = true;
                else if ("Landroid/graphics/Matrix;".equals(fi.typeDesc)) hasMatrix = true;
                else if ("Landroid/graphics/Paint;".equals(fi.typeDesc)) hasPaint = true;
            }
            if (!hasPath || !hasMatrix || !hasPaint) return false;
            for (DexScanner.MethodInfo mi : methods) {
                if (!mi.isStatic && "V".equals(mi.returnDesc) && mi.paramDescs.length == 2
                        && "Landroid/graphics/Canvas;".equals(mi.paramDescs[0])
                        && "Landroid/graphics/Paint;".equals(mi.paramDescs[1])
                        && mi.getInsnsSize() > 150) {
                    return true;
                }
            }
            return false;
        });
        if (mdDesc == null) return;
        ctx.addClass(ClassNames.MESSAGE_DRAWABLE, mdDesc);

        DexScanner.MethodInfo bestDraw = null;
        for (DexScanner.MethodInfo mi : scanner.getMethods(mdDesc)) {
            if (!mi.isStatic && "V".equals(mi.returnDesc) && mi.paramDescs.length == 2
                    && "Landroid/graphics/Canvas;".equals(mi.paramDescs[0])
                    && "Landroid/graphics/Paint;".equals(mi.paramDescs[1])
                    && mi.getInsnsSize() > 150) {
                if (bestDraw == null || "draw".equals(mi.name)
                        || (!"draw".equals(bestDraw.name) && mi.getInsnsSize() > bestDraw.getInsnsSize())) {
                    bestDraw = mi;
                }
            }
        }
        if (bestDraw != null) {
            ctx.addMethod("MessageDrawable", "drawWithPaint", bestDraw.name);
        }

        if (MappingContext.hasFieldNamed(scanner, mdDesc, "alpha")) {
            ctx.addField("MessageDrawable", "alpha", "alpha");
        } else {
            String alphaFld = null;
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    mdDesc, "setAlpha", new String[]{"I"}, mdDesc)) {
                if ("I".equals(wf.typeDesc)) {
                    alphaFld = wf.name;
                    break;
                }
            }
            if (alphaFld == null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        mdDesc, "getAlpha", new String[0], mdDesc)) {
                    if ("I".equals(rf.typeDesc)) {
                        alphaFld = rf.name;
                        break;
                    }
                }
            }
            if (alphaFld != null) {
                ctx.addField("MessageDrawable", "alpha", alphaFld);
            }
        }

        // MessageDrawable#getPath() -> Path
        for (DexScanner.MethodInfo mi : scanner.getMethods(mdDesc)) {
            if (!mi.isStatic && mi.paramDescs.length == 0
                    && "Landroid/graphics/Path;".equals(mi.returnDesc)) {
                ctx.addMethod("MessageDrawable", "getPath", mi.name);
                if ("getPath".equals(mi.name)) break;
            }
        }

        // MessageDrawable transient per-draw state fields (saved/reset/restored during native shell draw)
        Set<String> ctorWrittenBools = new java.util.HashSet<>();
        Set<String> ctorWrittenInts = new java.util.HashSet<>();
        Set<String> setTopWrittenBools = new java.util.HashSet<>();
        for (DexScanner.MethodInfo mi : scanner.getMethods(mdDesc)) {
            if ("<init>".equals(mi.name)) {
                Map<String, List<DexScanner.FieldInfo>> wf =
                        scanner.getWrittenFieldsGroupedByOwner(mdDesc, mi.name, mi.paramDescs);
                List<DexScanner.FieldInfo> own = wf.get(mdDesc);
                if (own != null) {
                    for (DexScanner.FieldInfo f : own) {
                        if ("Z".equals(f.typeDesc)) ctorWrittenBools.add(f.name);
                        else if ("I".equals(f.typeDesc)) ctorWrittenInts.add(f.name);
                    }
                }
            } else if (!mi.isStatic && "V".equals(mi.returnDesc) && mi.paramDescs.length == 8
                    && "Z".equals(mi.paramDescs[6]) && "Z".equals(mi.paramDescs[7])) {
                Map<String, List<DexScanner.FieldInfo>> wf =
                        scanner.getWrittenFieldsGroupedByOwner(mdDesc, mi.name, mi.paramDescs);
                List<DexScanner.FieldInfo> own = wf.get(mdDesc);
                if (own != null) {
                    for (DexScanner.FieldInfo f : own) {
                        if ("Z".equals(f.typeDesc)) setTopWrittenBools.add(f.name);
                    }
                }
            }
        }

        List<String> genResetBools = new ArrayList<>();
        for (DexScanner.MethodInfo mi : scanner.getMethods(mdDesc)) {
            if (!mi.isStatic && "V".equals(mi.returnDesc) && mi.paramDescs.length == 10
                    && "Landroid/graphics/Path;".equals(mi.paramDescs[0])
                    && "Landroid/graphics/Rect;".equals(mi.paramDescs[1])) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        mdDesc, mi.name, mi.paramDescs, mdDesc)) {
                    if ("Z".equals(rf.typeDesc)
                            && !ctorWrittenBools.contains(rf.name)
                            && !setTopWrittenBools.contains(rf.name)
                            && !genResetBools.contains(rf.name)) {
                        genResetBools.add(rf.name);
                    }
                }
                break;
            }
        }
        if (MappingContext.hasFieldNamed(scanner, mdDesc, "drawFullBubble")) {
            ctx.addField("MessageDrawable", "drawFullBubble", "drawFullBubble");
        } else if (genResetBools.size() >= 1) {
            ctx.addField("MessageDrawable", "drawFullBubble", genResetBools.get(0));
        }
        if (MappingContext.hasFieldNamed(scanner, mdDesc, "botButtonsBottom")) {
            ctx.addField("MessageDrawable", "botButtonsBottom", "botButtonsBottom");
        } else if (genResetBools.size() >= 2) {
            ctx.addField("MessageDrawable", "botButtonsBottom", genResetBools.get(1));
        }

        if (MappingContext.hasFieldNamed(scanner, mdDesc, "overrideRoundRadius")) {
            ctx.addField("MessageDrawable", "overrideRoundRadius", "overrideRoundRadius");
        } else if (bestDraw != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    mdDesc, bestDraw.name, bestDraw.paramDescs, mdDesc)) {
                if ("I".equals(rf.typeDesc) && !ctorWrittenInts.contains(rf.name)) {
                    ctx.addField("MessageDrawable", "overrideRoundRadius", rf.name);
                    break;
                }
            }
        }

        if (MappingContext.hasFieldNamed(scanner, mdDesc, "overrideColor")) {
            ctx.addField("MessageDrawable", "overrideColor", "overrideColor");
        } else {
            String singleIntObj = scanner.findSingleField(mdDesc, false, "Ljava/lang/Integer;");
            if (singleIntObj != null) {
                ctx.addField("MessageDrawable", "overrideColor", singleIntObj);
            }
        }
    }

    public static void resolveChatMessageCellBgDrawMethods(
            MappingContext ctx, DexScanner scanner, String chatMsgCellDesc) {
        String mdDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE_DRAWABLE);
        if (chatMsgCellDesc == null || mdDesc == null) return;
        Set<String> bgMethods = new java.util.LinkedHashSet<>();
        for (DexScanner.MethodInfo mi : scanner.getMethods(chatMsgCellDesc)) {
            if (mi.isStatic) continue;
            if ("onDraw".equals(mi.name) || "draw".equals(mi.name) || "dispatchDraw".equals(mi.name)) {
                continue;
            }
            boolean takesCanvas = false;
            for (String pd : mi.paramDescs) {
                if ("Landroid/graphics/Canvas;".equals(pd)) {
                    takesCanvas = true;
                    break;
                }
            }
            if (!takesCanvas) continue;
            // Exclude drawInternal(Canvas) / full content draw methods that render message text
            boolean drawsTextLayout = false;
            for (DexScanner.MethodRef lref : scanner.getCalledMethodsInMethod(
                    chatMsgCellDesc, mi.name, mi.paramDescs, "Landroid/text/Layout;")) {
                if ("draw".equals(lref.name)) {
                    drawsTextLayout = true;
                    break;
                }
            }
            if (drawsTextLayout) continue;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    chatMsgCellDesc, mi.name, mi.paramDescs, mdDesc)) {
                boolean refTakesCanvas = false;
                for (String rpd : ref.paramDescs) {
                    if ("Landroid/graphics/Canvas;".equals(rpd)) {
                        refTakesCanvas = true;
                        break;
                    }
                }
                if (refTakesCanvas) {
                    bgMethods.add(mi.name);
                    break;
                }
            }
        }
        if (!bgMethods.isEmpty()) {
            ctx.addMethod("ChatMessageCell", "bgDrawMethods", String.join(",", bgMethods));
        }
    }

    private static DexScanner.MethodInfo findGlassSettingsMethod(
            DexScanner scanner, String classDesc, String methodName) {
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (m.isStatic && methodName.equals(m.name) && m.paramDescs.length == 0
                    && m.returnDesc != null && m.returnDesc.startsWith("L")) {
                return m;
            }
        }
        return null;
    }

    private static DexScanner.MethodInfo findCalledGlassCheckMethod(
            DexScanner scanner, String classDesc, DexScanner.MethodInfo caller) {
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                classDesc, caller.name, caller.paramDescs, classDesc)) {
            if (ref.paramDescs.length != 0 || !"V".equals(ref.returnDesc)) continue;
            for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
                if (m.isStatic && ref.name.equals(m.name) && m.paramDescs.length == 0
                        && "V".equals(m.returnDesc)
                        && m.containsConstInt(256) && m.containsConstInt(262144)) {
                    return m;
                }
            }
        }
        return null;
    }
}
