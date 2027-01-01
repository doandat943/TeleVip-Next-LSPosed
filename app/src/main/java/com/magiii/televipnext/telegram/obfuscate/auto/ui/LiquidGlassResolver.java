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
        DexScanner.MethodInfo onFlagsFallback256 = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(liteModeDesc)) {
            if (m.isStatic && "V".equals(m.returnDesc)
                    && m.paramDescs.length == 2
                    && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])
                    && m.containsConstInt(256)) {
                if (m.containsConstInt(262144)) {
                    onFlagsUpdate = m;
                    break;
                }
                if (onFlagsFallback256 == null || "onFlagsUpdate".equals(m.name)) {
                    onFlagsFallback256 = m;
                }
            }
        }
        boolean has262144 = onFlagsUpdate != null;
        if (onFlagsUpdate == null) {
            onFlagsUpdate = onFlagsFallback256;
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
                if (targetMeth.containsConstInt(256)
                        && (targetMeth.containsConstInt(262144)
                                || (!has262144 && callsLiteModeIsEnabled(scanner, ref.ownerDesc, targetMeth, liteModeDesc)))) {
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
            String genField = null;
            if (MappingContext.hasFieldNamed(scanner, glassEngineDesc, "glassSettingsGenerationId")) {
                genField = "glassSettingsGenerationId";
            } else {
                genField = scanner.findSingleField(glassEngineDesc, true, "I");
            }
            if (genField == null) {
                for (DexScanner.MethodInfo gm : scanner.getMethods(glassEngineDesc)) {
                    for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(
                            glassEngineDesc, gm.name, gm.paramDescs, glassEngineDesc)) {
                        if ("I".equals(wf.typeDesc)) {
                            genField = wf.name;
                            break;
                        }
                    }
                    if (genField != null) break;
                }
            }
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

    private static boolean callsLiteModeIsEnabled(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m, String liteModeDesc) {
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, liteModeDesc)) {
            if (ref.paramDescs.length == 1 && "I".equals(ref.paramDescs[0]) && "Z".equals(ref.returnDesc)) {
                return true;
            }
        }
        return false;
    }

    public static void resolveLiquidGlass(MappingContext ctx, DexScanner scanner, String sharedConfigDesc) {
        resolveLiteModeGlass(ctx, scanner, sharedConfigDesc);

        String lgeDesc = scanner.findClassByStrings(
                null, null, "refract_intensity", "refract_index", "foreground_color_premultiplied");
        String lgeUpdateName = null;
        if (lgeDesc != null) {
            ctx.addClass(ClassNames.LIQUID_GLASS_EFFECT, lgeDesc);
            for (DexScanner.MethodInfo m : scanner.getMethods(lgeDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 15
                        && "I".equals(m.paramDescs[11]) && "I".equals(m.paramDescs[14])
                        && "F".equals(m.paramDescs[0]) && "F".equals(m.paramDescs[8])
                        && "F".equals(m.paramDescs[9]) && "F".equals(m.paramDescs[10])
                        && "F".equals(m.paramDescs[12]) && "F".equals(m.paramDescs[13])) {
                    lgeUpdateName = m.name;
                    ctx.addMethod("LiquidGlassEffect", "update", m.name);
                    break;
                }
            }
        }

        String bbdImplDesc = scanner.findClassByStrings(null, null, "BlurredNode", "BlurredFill");
        if (bbdImplDesc == null) {
            bbdImplDesc = scanner.findClassByStrings(null, null, "BlurredNode");
        }
        if (bbdImplDesc != null) {
            ctx.addClass(ClassNames.BLURRED_BACKGROUND_DRAWABLE_IMPL, bbdImplDesc);
            if (lgeDesc != null && lgeUpdateName != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(bbdImplDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                        boolean callsLgeUpdate = false;
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                bbdImplDesc, m.name, m.paramDescs, lgeDesc)) {
                            if (lgeUpdateName.equals(ref.name)) {
                                callsLgeUpdate = true;
                                break;
                            }
                        }
                        if (callsLgeUpdate) {
                            ctx.addMethod("BlurredBackgroundDrawable$ImplRenderNode", "record", m.name);
                            break;
                        }
                    }
                }
            }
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
            if (bbdDesc == null) {
                // Pre-13.4 hierarchy (e.g. AyuGram): BlurredBackgroundDrawableRenderNode extends BlurredBackgroundDrawable
                String implSuperCand = scanner.getSuperClass(bbdImplDesc);
                if (implSuperCand != null && !implSuperCand.startsWith("Landroid/") && !implSuperCand.startsWith("Ljava/")
                        && scanner.isSubclassOf(implSuperCand, "Landroid/graphics/drawable/Drawable;")) {
                    bbdDesc = implSuperCand;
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
                    if (m.containsConstInt(33)) {
                        Set<String> reads = new HashSet<>();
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
                    List<String> boolOrder = new ArrayList<>();
                    Map<String, Integer> boolCounts = new HashMap<>();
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

                DexScanner.MethodInfo updateColorsMeth = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(bbdDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                            && "updateColors".equals(m.name)) {
                        updateColorsMeth = m;
                        break;
                    }
                }
                if (updateColorsMeth == null) {
                    for (DexScanner.MethodInfo m : scanner.getMethods(bbdDesc)) {
                        if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                            int intWrites = 0;
                            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                    bbdDesc, m.name, m.paramDescs, bbdDesc)) {
                                if ("I".equals(wf.typeDesc)) intWrites++;
                            }
                            if (intWrites >= 4) {
                                updateColorsMeth = m;
                                break;
                            }
                        }
                    }
                }
                if (updateColorsMeth != null) {
                    ctx.addMethod("BlurredBackgroundDrawable", "updateColors", updateColorsMeth.name);
                }

                if (resolveImplMeth != null) {
                    Set<String> updatedInts = new HashSet<>();
                    if (updateColorsMeth != null) {
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                bbdDesc, updateColorsMeth.name, updateColorsMeth.paramDescs, bbdDesc)) {
                            if ("I".equals(wf.typeDesc)) updatedInts.add(wf.name);
                        }
                    }
                    String bgField = null;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            bbdDesc, resolveImplMeth.name, resolveImplMeth.paramDescs, bbdDesc)) {
                        if ("I".equals(rf.typeDesc)) {
                            if (bgField == null) bgField = rf.name;
                            if (updatedInts.contains(rf.name)) {
                                bgField = rf.name;
                                break;
                            }
                        }
                    }
                    if (bgField != null) {
                        ctx.addField("BlurredBackgroundDrawable", "backgroundColor", bgField);
                    }
                }
            }
        }
        resolveBlurNodes(ctx, scanner);
        String rpDesc = resolveDialogsHeaderBlur(ctx, scanner);
        resolveActionBarGlass(ctx, scanner, rpDesc);
        resolveItemOptionsGlass(ctx, scanner);
        resolveMessageDrawable(ctx, scanner);
    }

    private static void resolveItemOptionsGlass(MappingContext ctx, DexScanner scanner) {
        String ioDesc = ctx.resolvedDescOrRaw(ClassNames.ITEM_OPTIONS);
        String showName = ctx.methodMap.get("ItemOptions#show");
        String facDesc = ctx.resolvedDescOrRaw(ClassNames.BLURRED_BACKGROUND_FACTORY);
        if (ioDesc == null || showName == null || facDesc == null) {
            return;
        }

        Set<String> sourceFieldTypes = new HashSet<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(ioDesc, showName, new String[0], facDesc)) {
            if (!"<init>".equals(ref.name) || ref.paramDescs.length < 1) {
                continue;
            }
            for (DexScanner.FieldInfo fi : scanner.getFields(ioDesc)) {
                if (!fi.isStatic && fi.typeDesc != null && fi.typeDesc.startsWith("L")
                        && scanner.isAssignableTo(fi.typeDesc, ref.paramDescs[0])) {
                    sourceFieldTypes.add(fi.typeDesc);
                }
            }
        }
        if (sourceFieldTypes.isEmpty()) {
            return;
        }

        List<DexScanner.FieldInfo> showReads =
                scanner.getReadInstanceFieldsInMethod(ioDesc, showName, new String[0], ioDesc);

        String blurForMenu = MappingContext.hasFieldNamed(scanner, ioDesc, "blurForMenu") ? "blurForMenu" : null;
        if (blurForMenu == null) {
            for (int i = 1; i < showReads.size(); i++) {
                if (sourceFieldTypes.contains(showReads.get(i).typeDesc)
                        && "Z".equals(showReads.get(i - 1).typeDesc)) {
                    blurForMenu = showReads.get(i - 1).name;
                }
            }
        }

        String scrimView = MappingContext.hasFieldNamed(scanner, ioDesc, "scrimView") ? "scrimView" : null;
        if (scrimView == null) {
            for (DexScanner.MethodInfo initM : scanner.getMethods(ioDesc)) {
                if (!"<init>".equals(initM.name) || initM.codeOff == 0) {
                    continue;
                }
                boolean hasViewParam = false;
                for (String p : initM.paramDescs) {
                    if ("Landroid/view/View;".equals(p)) {
                        hasViewParam = true;
                        break;
                    }
                }
                if (!hasViewParam) {
                    continue;
                }
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        ioDesc, initM.name, initM.paramDescs, ioDesc)) {
                    if ("Landroid/view/View;".equals(wf.typeDesc)) {
                        scrimView = wf.name;
                        break;
                    }
                }
                if (scrimView != null) {
                    break;
                }
            }
        }

        String layoutField = MappingContext.hasFieldNamed(scanner, ioDesc, "layout") ? "layout" : null;
        if (layoutField == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(ioDesc)) {
                if (m.isStatic || m.codeOff == 0) {
                    continue;
                }
                if (m.paramDescs.length == 3
                        && facDesc.equals(m.paramDescs[0])
                        && "Z".equals(m.paramDescs[2])) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            ioDesc, m.name, m.paramDescs, ioDesc)) {
                        if ("Landroid/view/ViewGroup;".equals(rf.typeDesc)) {
                            layoutField = rf.name;
                            break;
                        }
                    }
                }
                if (layoutField != null) {
                    break;
                }
            }
        }
        if (layoutField == null) {
            boolean sawSource = false;
            for (DexScanner.FieldInfo rf : showReads) {
                if (sourceFieldTypes.contains(rf.typeDesc)) {
                    sawSource = true;
                } else if (sawSource && "Landroid/view/ViewGroup;".equals(rf.typeDesc)) {
                    layoutField = rf.name;
                    break;
                }
            }
        }

        if (blurForMenu != null) ctx.addField("ItemOptions", "blurForMenu", blurForMenu);
        if (scrimView != null) ctx.addField("ItemOptions", "scrimView", scrimView);
        if (layoutField != null) ctx.addField("ItemOptions", "layout", layoutField);
    }

    private static void resolveBlurNodes(MappingContext ctx, DexScanner scanner) {
        final String renderNodeDesc = "Landroid/graphics/RenderNode;";
        final String renderNodeArrDesc = "[Landroid/graphics/RenderNode;";
        final String renderEffectDesc = "Landroid/graphics/RenderEffect;";

        scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            boolean hasRn = false;
            boolean hasRnArr = false;
            boolean hasArrayList = false;
            for (DexScanner.FieldInfo f : fields) {
                if (!f.isStatic) {
                    if (renderNodeDesc.equals(f.typeDesc)) hasRn = true;
                    else if (renderNodeArrDesc.equals(f.typeDesc)) hasRnArr = true;
                    else if ("Ljava/util/ArrayList;".equals(f.typeDesc)) hasArrayList = true;
                }
            }
            if (!hasRn && hasRnArr && hasArrayList) {
                String drawMeth = null;
                String drawInlineMeth = null;
                for (DexScanner.MethodInfo m : methods) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2) continue;
                    if (!"Landroid/graphics/Canvas;".equals(m.paramDescs[0]) || !"I".equals(m.paramDescs[1])) continue;
                    boolean readsRnArr = false;
                    boolean readsList = false;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, desc)) {
                        if (renderNodeArrDesc.equals(rf.typeDesc)) readsRnArr = true;
                        else if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) readsList = true;
                    }
                    if (readsRnArr && !readsList) {
                        if (drawMeth == null || "draw".equals(m.name)) drawMeth = m.name;
                    } else if (readsList && !readsRnArr) {
                        if (drawInlineMeth == null || "drawInline".equals(m.name)) drawInlineMeth = m.name;
                    }
                }
                if (drawMeth != null && drawInlineMeth != null) {
                    ctx.addClass(ClassNames.NOISE_SUPPRESSOR, desc);
                    ctx.addMethod("DownscaleScrollableNoiseSuppressor", "draw", drawMeth);
                    ctx.addMethod("DownscaleScrollableNoiseSuppressor", "drawInline", drawInlineMeth);
                }
            }
            if (!hasRn) return false;

            DexScanner.MethodInfo oneArgBlur = null;
            DexScanner.MethodInfo twoArgBlur = null;
            DexScanner.MethodInfo setDownsamplesMeth = null;
            List<DexScanner.MethodInfo> match1Candidates = new ArrayList<>();

            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                boolean match1 = m.paramDescs.length == 1 && "F".equals(m.paramDescs[0]);
                boolean match2 = m.paramDescs.length == 2 && "F".equals(m.paramDescs[0])
                        && renderEffectDesc.equals(m.paramDescs[1]);
                boolean match3 = m.paramDescs.length == 3 && "I".equals(m.paramDescs[0])
                        && "I".equals(m.paramDescs[1]) && "I".equals(m.paramDescs[2]);
                if (!match1 && !match2 && !match3) continue;
                if (match1) match1Candidates.add(m);

                boolean callsCreateBlur = callsCreateBlurEffect(scanner, desc, m, renderEffectDesc);
                if (!callsCreateBlur) continue;
                if (match1 && oneArgBlur == null) oneArgBlur = m;
                else if (match2 && twoArgBlur == null) twoArgBlur = m;
                else if (match3 && setDownsamplesMeth == null) setDownsamplesMeth = m;
            }

            if (oneArgBlur == null && twoArgBlur != null) {
                for (DexScanner.MethodInfo cand : match1Candidates) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            desc, cand.name, cand.paramDescs, desc)) {
                        if (twoArgBlur.name.equals(ref.name)
                                && ref.paramDescs.length == 2
                                && "F".equals(ref.paramDescs[0])
                                && renderEffectDesc.equals(ref.paramDescs[1])) {
                            oneArgBlur = cand;
                            break;
                        }
                    }
                    if (oneArgBlur != null) break;
                }
            }

            if (hasRnArr && oneArgBlur != null && twoArgBlur != null) {
                ctx.addClass(ClassNames.DOWNSCALED_RENDER_NODE, desc);
                ctx.addMethod("DownscaleScrollableNoiseSuppressor$DownscaledRenderNode",
                        "setPrimaryEffectBlur", oneArgBlur.name);
                ctx.addMethod("DownscaleScrollableNoiseSuppressor$DownscaledRenderNode",
                        "setPrimaryEffectBlur2", twoArgBlur.name);
            } else if (!hasRnArr && oneArgBlur != null && twoArgBlur != null) {
                ctx.addClass(ClassNames.GLASS_SOURCE_RENDER_NODE, desc);
                ctx.addMethod("GlassSourceRenderNode", "setBlur", oneArgBlur.name);
                ctx.addMethod("GlassSourceRenderNode", "setBlur2", twoArgBlur.name);
            }

            if (setDownsamplesMeth != null) {
                ctx.addClass(ClassNames.GLASS_CAPTURE_POSITION, desc);
                ctx.addMethod("GlassCaptureSourceCanvas$Position", "setDownsamples", setDownsamplesMeth.name);
                List<String> writtenDownsamples = new ArrayList<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        desc, setDownsamplesMeth.name, setDownsamplesMeth.paramDescs, desc)) {
                    if (("I".equals(wf.typeDesc) || "B".equals(wf.typeDesc))
                            && !writtenDownsamples.contains(wf.name)) {
                        writtenDownsamples.add(wf.name);
                        if (writtenDownsamples.size() == 2) break;
                    }
                }
                if (writtenDownsamples.size() >= 2) {
                    ctx.addField("GlassCaptureSourceCanvas$Position", "glassDownsample", writtenDownsamples.get(0));
                    ctx.addField("GlassCaptureSourceCanvas$Position", "frostedGlassDownsample", writtenDownsamples.get(1));
                }
            }
            return false;
        });
    }

    private static String resolveDialogsHeaderBlur(MappingContext ctx, DexScanner scanner) {
        String daDesc = ctx.resolvedDescOrRaw(ClassNames.DIALOGS_ACTIVITY);
        if (daDesc == null) return null;
        String[] rpOut = new String[1];
        if (!scanDialogsHeaderBlur(ctx, scanner, daDesc, true, rpOut)) {
            scanDialogsHeaderBlur(ctx, scanner, daDesc, false, rpOut);
        }
        resolveDialogsSearchProgress(ctx, scanner, daDesc, ctx.resolvedDescOrRaw(ClassNames.DIALOGS_CONTENT_VIEW));
        return rpOut[0];
    }

    private static void resolveDialogsSearchProgress(
            MappingContext ctx, DexScanner scanner, String daDesc, String cvDesc) {
        if (daDesc == null) return;
        if (MappingContext.hasFieldNamed(scanner, daDesc, "searchAnimationProgress")) {
            ctx.addField("DialogsActivity", "searchProgress", "searchAnimationProgress");
            return;
        }
        Set<String> cvReadFloats = new HashSet<>();
        if (cvDesc != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    cvDesc, "dispatchDraw", new String[]{"Landroid/graphics/Canvas;"}, daDesc)) {
                if ("F".equals(rf.typeDesc)) {
                    cvReadFloats.add(rf.name);
                }
            }
        }
        String bestCvWithConst = null;
        int bestCvWithConstSize = Integer.MAX_VALUE;
        String bestAnyWithConst = null;
        int bestAnyWithConstSize = Integer.MAX_VALUE;
        String bestCvSmallest = null;
        int bestCvSmallestSize = Integer.MAX_VALUE;
        for (DexScanner.MethodInfo m : scanner.getMethods(daDesc)) {
            boolean oneArgF = m.paramDescs.length == 1 && "F".equals(m.paramDescs[0]);
            boolean twoArgFZ = m.paramDescs.length == 2
                    && "F".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1]);
            if (m.isStatic || !"V".equals(m.returnDesc) || (!oneArgF && !twoArgFZ)) {
                continue;
            }
            Set<String> writtenFloats = new HashSet<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    daDesc, m.name, m.paramDescs, daDesc)) {
                if ("F".equals(wf.typeDesc)) {
                    writtenFloats.add(wf.name);
                }
            }
            if (writtenFloats.size() != 1) continue;
            String field = writtenFloats.iterator().next();
            int size = m.getInsnsSize();
            if (size <= 0) continue;
            boolean inCv = cvReadFloats.isEmpty() || cvReadFloats.contains(field);
            if (m.containsConstInt(32768)) {
                if (inCv && size < bestCvWithConstSize) {
                    bestCvWithConstSize = size;
                    bestCvWithConst = field;
                }
                if (size < bestAnyWithConstSize) {
                    bestAnyWithConstSize = size;
                    bestAnyWithConst = field;
                }
            } else if (inCv && size < bestCvSmallestSize) {
                bestCvSmallestSize = size;
                bestCvSmallest = field;
            }
        }
        String resolved = bestCvWithConst != null ? bestCvWithConst
                : (bestAnyWithConst != null ? bestAnyWithConst : bestCvSmallest);
        if (resolved != null) {
            ctx.addField("DialogsActivity", "searchProgress", resolved);
        }
    }

    private static boolean scanDialogsHeaderBlur(
            MappingContext ctx, DexScanner scanner, String daDesc, boolean require216Const, String[] rpOut) {
        String matched = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            String daField = null;
            for (DexScanner.FieldInfo f : fields) {
                if (!f.isStatic && daDesc.equals(f.typeDesc)) {
                    daField = f.name;
                    break;
                }
            }
            if (daField == null) return false;

            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                if (m.paramDescs.length != 4 && m.paramDescs.length != 5) continue;
                if (!"Landroid/graphics/Canvas;".equals(m.paramDescs[0])
                        || !"F".equals(m.paramDescs[1])
                        || !"Landroid/graphics/Rect;".equals(m.paramDescs[2])
                        || !"Landroid/graphics/Paint;".equals(m.paramDescs[3])) {
                    continue;
                }
                if (m.paramDescs.length == 5 && !"Z".equals(m.paramDescs[4])) continue;
                if (require216Const && !m.containsConstInt(216)) continue;

                String srcType = null;
                String blurProviderOwner = null;
                String blurProviderMethod = null;
                String blurProviderRpDesc = null;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(desc, m.name, m.paramDescs, null)) {
                    if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 2
                            && "I".equals(ref.paramDescs[0])
                            && ref.paramDescs[1] != null && ref.paramDescs[1].startsWith("L")
                            && !daDesc.equals(ref.ownerDesc)) {
                        blurProviderOwner = ref.ownerDesc;
                        blurProviderMethod = ref.name;
                        blurProviderRpDesc = ref.paramDescs[1];
                    }
                    if (srcType == null && "V".equals(ref.returnDesc) && ref.paramDescs.length == 5) {
                        boolean cf4 = "Landroid/graphics/Canvas;".equals(ref.paramDescs[0])
                                && "F".equals(ref.paramDescs[1]) && "F".equals(ref.paramDescs[2])
                                && "F".equals(ref.paramDescs[3]) && "F".equals(ref.paramDescs[4]);
                        boolean f4c = "F".equals(ref.paramDescs[0]) && "F".equals(ref.paramDescs[1])
                                && "F".equals(ref.paramDescs[2]) && "F".equals(ref.paramDescs[3])
                                && "Landroid/graphics/Canvas;".equals(ref.paramDescs[4]);
                        if ((cf4 || f4c) && !ref.ownerDesc.startsWith("Landroid/") && !ref.ownerDesc.startsWith("Ljava/")) {
                            srcType = ref.ownerDesc;
                        }
                    }
                }
                if (!require216Const && srcType == null) {
                    continue;
                }

                ctx.addClass(ClassNames.DIALOGS_CONTENT_VIEW, desc);
                ctx.addMethod("DialogsActivity$ContentView", "drawBlurRect", m.name);
                ctx.addField("DialogsActivity$ContentView", "this$0", daField);
                if (blurProviderOwner != null) {
                    ctx.addClass(ClassNames.BLURRED_BACKGROUND_PROVIDER_IMPL, blurProviderOwner);
                    ctx.addMethod("BlurredBackgroundProviderImpl", "checkBlurEnabled", blurProviderMethod);
                    rpOut[0] = blurProviderRpDesc;
                }
                if (srcType != null && !ctx.classMap.containsKey(ClassNames.GLASS_SOURCE_RENDER_NODE)) {
                    ctx.addClass(ClassNames.GLASS_SOURCE_RENDER_NODE, srcType);
                }
                return true;
            }
            return false;
        });
        return matched != null;
    }

    private static boolean callsCreateBlurEffect(
            DexScanner scanner, String desc, DexScanner.MethodInfo m, String renderEffectDesc) {
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(desc, m.name, m.paramDescs, null)) {
            if (renderEffectDesc.equals(ref.ownerDesc) && "createBlurEffect".equals(ref.name)) {
                return true;
            }
            // R8 API-31 outlining (e.g. Nullgram, Turrit): 1-hop static helper returning RenderEffect
            if (renderEffectDesc.equals(ref.returnDesc)
                    && !ref.ownerDesc.startsWith("Landroid/") && !ref.ownerDesc.startsWith("Ljava/")
                    && ref.paramDescs.length >= 2
                    && "F".equals(ref.paramDescs[0]) && "F".equals(ref.paramDescs[1])) {
                for (DexScanner.MethodRef inner : scanner.getCalledMethodsInMethod(
                        ref.ownerDesc, ref.name, ref.paramDescs, renderEffectDesc)) {
                    if ("createBlurEffect".equals(inner.name)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void resolveActionBarGlass(MappingContext ctx, DexScanner scanner, String rpDescHint) {
        String bfDescEarly = ctx.resolvedDescOrRaw(ClassNames.BASE_FRAGMENT);
        if (bfDescEarly != null && !ctx.fieldMap.containsKey("BaseFragment#resourceProvider")) {
            if (MappingContext.hasFieldNamed(scanner, bfDescEarly, "resourceProvider")) {
                ctx.addField("BaseFragment", "resourceProvider", "resourceProvider");
            } else if (rpDescHint != null) {
                String rpFieldEarly = scanner.findSingleField(bfDescEarly, false, rpDescHint);
                if (rpFieldEarly != null) {
                    ctx.addField("BaseFragment", "resourceProvider", rpFieldEarly);
                }
            }
        }

        String abDesc = ctx.resolvedDescOrRaw(ClassNames.ACTION_BAR);
        String bbdDesc = ctx.resolvedDescOrRaw(ClassNames.BLURRED_BACKGROUND_DRAWABLE);
        if (abDesc == null || bbdDesc == null) return;

        DexScanner.MethodInfo setupMeth = null;
        List<String> writtenBbdFields = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(abDesc)) {
            boolean threeArg = m.paramDescs.length == 3 && "Z".equals(m.paramDescs[2]);
            boolean fourArg = m.paramDescs.length == 4
                    && "Z".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3]);
            if (m.isStatic || !"V".equals(m.returnDesc) || (!threeArg && !fourArg)) continue;
            String p0 = m.paramDescs[0];
            String p1 = m.paramDescs[1];
            if (p0 == null || p1 == null || !p0.startsWith("L") || !p1.startsWith("L")) continue;
            if (p0.startsWith("Landroid/") || p0.startsWith("Ljava/")
                    || p1.startsWith("Landroid/") || p1.startsWith("Ljava/")) {
                continue;
            }

            boolean callsSetClipChildren = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(abDesc, m.name, m.paramDescs, null)) {
                if ("setClipChildren".equals(ref.name) && ref.paramDescs.length == 1 && "Z".equals(ref.paramDescs[0])) {
                    callsSetClipChildren = true;
                    break;
                }
            }
            if (!callsSetClipChildren) continue;

            List<String> bbds = new ArrayList<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(abDesc, m.name, m.paramDescs, abDesc)) {
                if (bbdDesc.equals(wf.typeDesc) && !bbds.contains(wf.name)) {
                    bbds.add(wf.name);
                }
            }
            if (bbds.size() >= 3) {
                if (setupMeth == null || (threeArg && setupMeth.paramDescs.length == 4)) {
                    setupMeth = m;
                    writtenBbdFields = bbds;
                    if (threeArg) break;
                }
            }
        }
        if (setupMeth == null) {
            // Forks with BlurredBackgroundDrawable but without ActionBar#setupGlass (e.g. Nullgram):
            // resolve BBD setPadding/setRadius/setColorProvider and Factory#create directly from bbdDesc.
            resolveStandaloneBbdMethods(ctx, scanner, bbdDesc);
            return;
        }

        String factoryDesc = setupMeth.paramDescs[0];
        String colorProviderDesc = setupMeth.paramDescs[1];
        ctx.addClass(ClassNames.BLURRED_BACKGROUND_FACTORY, factoryDesc);
        ctx.addClass(ClassNames.BLURRED_BACKGROUND_COLOR_PROVIDER, colorProviderDesc);
        ctx.addMethod("ActionBar", "setupGlass", setupMeth.name);
        ctx.addField("ActionBar", "glassTitleDrawable", writtenBbdFields.get(0));
        ctx.addField("ActionBar", "glassBackDrawable", writtenBbdFields.get(1));
        ctx.addField("ActionBar", "glassMenuDrawable", writtenBbdFields.get(2));
        if (writtenBbdFields.size() > 3) {
            ctx.addField("ActionBar", "glassExtraDrawables",
                    String.join(",", writtenBbdFields.subList(3, writtenBbdFields.size())));
        }

        String factoryCreate3 = null;
        String factoryCreate1 = null;
        String bbdSetColorProvider = null;
        String bbdSetPadding = null;
        String bbdSetRadius = null;
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                abDesc, setupMeth.name, setupMeth.paramDescs, null)) {
            if (factoryDesc.equals(ref.ownerDesc) && bbdDesc.equals(ref.returnDesc)) {
                if (factoryCreate3 == null && ref.paramDescs.length == 3
                        && "Landroid/view/View;".equals(ref.paramDescs[0])
                        && "Z".equals(ref.paramDescs[2])) {
                    factoryCreate3 = ref.name;
                } else if (factoryCreate1 == null && ref.paramDescs.length == 1
                        && "Landroid/view/View;".equals(ref.paramDescs[0])) {
                    factoryCreate1 = ref.name;
                }
            } else if (bbdDesc.equals(ref.ownerDesc)
                    && ("V".equals(ref.returnDesc) || bbdDesc.equals(ref.returnDesc))
                    && ref.paramDescs.length == 1) {
                String p0 = ref.paramDescs[0];
                if (bbdSetPadding == null && "I".equals(p0)) {
                    bbdSetPadding = ref.name;
                } else if (bbdSetRadius == null && "F".equals(p0)) {
                    bbdSetRadius = ref.name;
                } else if (bbdSetColorProvider == null && p0 != null && p0.startsWith("L")
                        && !p0.startsWith("Landroid/") && !p0.startsWith("Ljava/")) {
                    bbdSetColorProvider = ref.name;
                }
            }
        }
        String factoryCreate = factoryCreate3 != null ? factoryCreate3 : factoryCreate1;
        if (factoryCreate != null) {
            ctx.addMethod("BlurredBackgroundDrawableViewFactory", "create", factoryCreate);
        }
        if (bbdSetColorProvider != null) {
            ctx.addMethod("BlurredBackgroundDrawable", "setColorProvider", bbdSetColorProvider);
        }
        if (bbdSetPadding != null) {
            ctx.addMethod("BlurredBackgroundDrawable", "setPadding", bbdSetPadding);
        }
        if (bbdSetRadius != null) {
            ctx.addMethod("BlurredBackgroundDrawable", "setRadius", bbdSetRadius);
        }

        List<String> writtenBools = new ArrayList<>();
        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                abDesc, setupMeth.name, setupMeth.paramDescs, abDesc)) {
            if ("Z".equals(wf.typeDesc) && !writtenBools.contains(wf.name)) {
                writtenBools.add(wf.name);
            }
        }

        String glassEnabledField = null;
        if (!writtenBools.isEmpty()) {
            Set<String> attachedBools = new HashSet<>();
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    abDesc, "onAttachedToWindow", new String[0], abDesc)) {
                if ("Z".equals(rf.typeDesc)) attachedBools.add(rf.name);
            }
            for (String b : writtenBools) {
                if (attachedBools.contains(b)) {
                    glassEnabledField = b;
                    break;
                }
            }
            if (glassEnabledField == null) {
                glassEnabledField = writtenBools.get(0);
            }
            ctx.addField("ActionBar", "glassEnabled", glassEnabledField);
        }

        String abmDesc = ctx.resolvedDescOrRaw(ClassNames.ACTION_BAR_MENU);
        String menuField = null;
        String backBtnField = null;
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                abDesc, setupMeth.name, setupMeth.paramDescs, abDesc)) {
            if (menuField == null && abmDesc != null && abmDesc.equals(rf.typeDesc)) {
                menuField = rf.name;
            } else if (backBtnField == null && scanner.isSubclassOf(rf.typeDesc, "Landroid/widget/ImageView;")) {
                backBtnField = rf.name;
            }
        }
        if (menuField != null) ctx.addField("ActionBar", "menu", menuField);
        if (backBtnField != null) ctx.addField("ActionBar", "backButtonImageView", backBtnField);

        if (abmDesc != null) {
            String setGlassModeMethod = null;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    abDesc, setupMeth.name, setupMeth.paramDescs, abmDesc)) {
                if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 1 && "Z".equals(ref.paramDescs[0])) {
                    setGlassModeMethod = ref.name;
                    break;
                }
            }
            if (setGlassModeMethod != null) {
                ctx.addMethod("ActionBarMenu", "setGlassMode", setGlassModeMethod);
            } else {
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        abDesc, setupMeth.name, setupMeth.paramDescs, abmDesc)) {
                    if ("Z".equals(wf.typeDesc)) {
                        ctx.addField("ActionBarMenu", "glassMode", wf.name);
                        break;
                    }
                }
            }

            String getItemsWidthMethod = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(abmDesc)) {
                if (m.isStatic || m.paramDescs.length != 0 || !"I".equals(m.returnDesc)) continue;
                if ("getItemsWidth".equals(m.name)) {
                    getItemsWidthMethod = m.name;
                    break;
                }
                if (getItemsWidthMethod == null) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            abmDesc, m.name, m.paramDescs, "Landroid/view/View;")) {
                        if ("getX".equals(ref.name) && ref.paramDescs.length == 0 && "F".equals(ref.returnDesc)) {
                            getItemsWidthMethod = m.name;
                            break;
                        }
                    }
                }
            }
            if (getItemsWidthMethod != null) {
                ctx.addMethod("ActionBarMenu", "getItemsWidth", getItemsWidthMethod);
            }
        }

        String bbdUpdateColors = ctx.methodMap.get("BlurredBackgroundDrawable#updateColors");
        String abUpdateColors = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(abDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if ("updateColors".equals(m.name)) {
                abUpdateColors = m.name;
                break;
            }
            if (bbdUpdateColors != null && abUpdateColors == null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(abDesc, m.name, m.paramDescs, bbdDesc)) {
                    if (bbdUpdateColors.equals(ref.name)) {
                        abUpdateColors = m.name;
                        break;
                    }
                }
            }
        }
        if (abUpdateColors != null) {
            ctx.addMethod("ActionBar", "updateColors", abUpdateColors);
        }

        String providerImplDesc = ctx.resolvedDescOrRaw(ClassNames.BLURRED_BACKGROUND_PROVIDER_IMPL);
        String rpDesc = rpDescHint;
        if (providerImplDesc != null) {
            String actionBarGlassMethod = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(providerImplDesc)) {
                if (!m.isStatic || m.paramDescs.length != 1) continue;
                if (rpDesc != null && !rpDesc.equals(m.paramDescs[0])) continue;
                if (m.returnDesc != null && !m.returnDesc.equals(colorProviderDesc)
                        && scanner.isSubclassOf(m.returnDesc, colorProviderDesc)) {
                    actionBarGlassMethod = m.name;
                    if (rpDesc == null) rpDesc = m.paramDescs[0];
                    break;
                }
            }
            if (actionBarGlassMethod == null) {
                String namedTopPanel = null;
                String subclassBuilderTopPanel = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(providerImplDesc)) {
                    if (!m.isStatic || m.paramDescs.length != 1) continue;
                    if (rpDesc != null && !rpDesc.equals(m.paramDescs[0])) continue;
                    if (m.returnDesc == null || !scanner.isAssignableTo(m.returnDesc, colorProviderDesc)) continue;
                    if (rpDesc == null) rpDesc = m.paramDescs[0];
                    if ("topPanelChatActivity".equals(m.name)) {
                        namedTopPanel = m.name;
                        break;
                    }
                    if (subclassBuilderTopPanel == null) {
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                providerImplDesc, m.name, m.paramDescs, null)) {
                            if (!"<init>".equals(ref.name) || ref.ownerDesc == null) continue;
                            if (ref.ownerDesc.startsWith("Ljava/") || ref.ownerDesc.startsWith("Landroid/")) continue;
                            String sup = scanner.getSuperClass(ref.ownerDesc);
                            if (sup != null && !"Ljava/lang/Object;".equals(sup)
                                    && !sup.startsWith("Ljava/") && !sup.startsWith("Landroid/")) {
                                subclassBuilderTopPanel = m.name;
                                break;
                            }
                        }
                    }
                }
                actionBarGlassMethod = namedTopPanel != null ? namedTopPanel : subclassBuilderTopPanel;
            }
            if (actionBarGlassMethod == null) {
                String chatDesc = ctx.resolvedDescOrRaw(ClassNames.CHAT_ACTIVITY);
                if (chatDesc != null) {
                    for (DexScanner.MethodInfo cm : scanner.getMethods(chatDesc)) {
                        if (cm.isStatic) continue;
                        boolean callsSetupGlass = false;
                        String calledProvider = null;
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                chatDesc, cm.name, cm.paramDescs, null)) {
                            if (abDesc.equals(ref.ownerDesc) && setupMeth.name.equals(ref.name)
                                    && (ref.paramDescs.length == 3 || ref.paramDescs.length == 4)
                                    && factoryDesc.equals(ref.paramDescs[0])) {
                                callsSetupGlass = true;
                            } else if (providerImplDesc.equals(ref.ownerDesc) && ref.paramDescs.length == 1
                                    && scanner.isAssignableTo(ref.returnDesc, colorProviderDesc)) {
                                calledProvider = ref.name;
                                if (rpDesc == null) rpDesc = ref.paramDescs[0];
                            }
                        }
                        if (callsSetupGlass && calledProvider != null) {
                            actionBarGlassMethod = calledProvider;
                            break;
                        }
                    }
                }
            }
            if (actionBarGlassMethod != null) {
                ctx.addMethod("BlurredBackgroundProviderImpl", "actionBarGlass", actionBarGlassMethod);
            }
        }

        String bfDesc = ctx.resolvedDescOrRaw(ClassNames.BASE_FRAGMENT);
        if (bfDesc != null && !ctx.fieldMap.containsKey("BaseFragment#resourceProvider")) {
            String rpField = null;
            if (MappingContext.hasFieldNamed(scanner, bfDesc, "resourceProvider")) {
                rpField = "resourceProvider";
            } else if (rpDesc != null) {
                rpField = scanner.findSingleField(bfDesc, false, rpDesc);
            }
            if (rpField != null) {
                ctx.addField("BaseFragment", "resourceProvider", rpField);
            }
        }

        String daDesc = ctx.resolvedDescOrRaw(ClassNames.DIALOGS_ACTIVITY);
        if (daDesc != null) {
            String factoryGlassField = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(daDesc)) {
                if (!"<init>".equals(m.name)) continue;
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(daDesc, m.name, m.paramDescs, daDesc)) {
                    if (factoryDesc.equals(wf.typeDesc)) {
                        factoryGlassField = wf.name;
                        break;
                    }
                }
                if (factoryGlassField != null) break;
            }
            if (factoryGlassField != null) {
                ctx.addField("DialogsActivity", "iBlur3FactoryGlass", factoryGlassField);
            }
        }
    }

    private static void resolveStandaloneBbdMethods(MappingContext ctx, DexScanner scanner, String bbdDesc) {
        final String fBbd = bbdDesc;
        final String[] foundFactory = new String[2];
        final String[] foundColorProv = new String[1];
        scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (desc.equals(fBbd)) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && fBbd.equals(m.returnDesc) && m.paramDescs.length == 3
                        && "Landroid/view/View;".equals(m.paramDescs[0])
                        && "Z".equals(m.paramDescs[2])
                        && m.paramDescs[1].startsWith("L")
                        && !m.paramDescs[1].startsWith("Landroid/") && !m.paramDescs[1].startsWith("Ljava/")) {
                    foundFactory[0] = desc;
                    foundFactory[1] = m.name;
                    foundColorProv[0] = m.paramDescs[1];
                    return true;
                }
            }
            return false;
        });
        if (foundFactory[0] != null) {
            ctx.addClass(ClassNames.BLURRED_BACKGROUND_FACTORY, foundFactory[0]);
            ctx.addMethod("BlurredBackgroundDrawableViewFactory", "create", foundFactory[1]);
        }
        if (foundColorProv[0] != null) {
            ctx.addClass(ClassNames.BLURRED_BACKGROUND_COLOR_PROVIDER, foundColorProv[0]);
            for (DexScanner.MethodInfo m : scanner.getMethods(bbdDesc)) {
                if (m.isStatic || m.paramDescs.length != 1) continue;
                if (!"V".equals(m.returnDesc) && !bbdDesc.equals(m.returnDesc)) continue;
                if (foundColorProv[0].equals(m.paramDescs[0])) {
                    ctx.addMethod("BlurredBackgroundDrawable", "setColorProvider", m.name);
                    break;
                }
            }
        }
        String setPadding = MappingContext.hasMethodNamed(scanner, bbdDesc, "setPadding") ? "setPadding" : null;
        String setRadius = MappingContext.hasMethodNamed(scanner, bbdDesc, "setRadius") ? "setRadius" : null;
        for (DexScanner.MethodInfo m : scanner.getMethods(bbdDesc)) {
            if (m.isStatic || m.paramDescs.length != 1) continue;
            if (!"V".equals(m.returnDesc) && !bbdDesc.equals(m.returnDesc)) continue;
            if (setPadding == null && "I".equals(m.paramDescs[0]) && m.getInsnsSize() >= 4 && m.getInsnsSize() <= 25
                    && !"setAlpha".equals(m.name)) {
                setPadding = m.name;
            } else if (setRadius == null && "F".equals(m.paramDescs[0]) && m.getInsnsSize() >= 4 && m.getInsnsSize() <= 25) {
                setRadius = m.name;
            }
        }
        if (setPadding != null) ctx.addMethod("BlurredBackgroundDrawable", "setPadding", setPadding);
        if (setRadius != null) ctx.addMethod("BlurredBackgroundDrawable", "setRadius", setRadius);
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
        Set<String> ctorWrittenBools = new HashSet<>();
        Set<String> ctorWrittenInts = new HashSet<>();
        Set<String> setTopWrittenBools = new HashSet<>();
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
