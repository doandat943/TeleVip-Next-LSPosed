package com.magiii.televipnext.telegram.obfuscate.auto.ui;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetCoreResolver;

/**
 * Resolves DialogCell, ChatMessageCell overlays/headers/groups, and ChatActivity feed adapter mappings.
 */
public final class ChatCellResolver {

    private ChatCellResolver() {}

    public static void resolveDialogCell(MappingContext ctx, DexScanner scanner, String msgObjDesc) {
        String dialogCellDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Cells/DialogCell;")
                ? "Lorg/telegram/ui/Cells/DialogCell;"
                : null;
        // Primary (Telegram 13.4+ R8 & obfuscated forks): structural DialogCell match
        if (dialogCellDesc == null && msgObjDesc != null) {
            final String dialogsActDesc = ctx.resolvedDescOrRaw(ClassNames.DIALOGS_ACTIVITY);
            dialogCellDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (fields.size() < 100) return false;
                boolean hasMsgField = false;
                for (DexScanner.FieldInfo f : fields) {
                    if (!f.isStatic && msgObjDesc.equals(f.typeDesc)) {
                        hasMsgField = true;
                        break;
                    }
                }
                if (!hasMsgField) return false;
                boolean hasDialogsCtor = false;
                boolean hasBigLayout = false;
                for (DexScanner.MethodInfo m : methods) {
                    if ("<init>".equals(m.name) && m.paramDescs.length >= 2) {
                        boolean hasDa = false, hasCtx = false;
                        for (String p : m.paramDescs) {
                            if (dialogsActDesc.equals(p)) hasDa = true;
                            else if ("Landroid/content/Context;".equals(p)) hasCtx = true;
                        }
                        if (hasDa && hasCtx) hasDialogsCtor = true;
                    } else if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                            && m.getInsnsSize() >= 2000) {
                        hasBigLayout = true;
                    }
                }
                return hasDialogsCtor && hasBigLayout;
            });
        }
        // Fallback for forks with custom DialogCell constructors (e.g. iMe)
        if (dialogCellDesc == null) {
            dialogCellDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic && "setDialogCellDelegate".equals(m.name) && m.paramDescs.length == 1) {
                        return true;
                    }
                }
                return false;
            });
        }
        if (dialogCellDesc == null) return;
        ctx.addClass(ClassNames.DIALOG_CELL, dialogCellDesc);

        String avatarDrawableDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/AvatarDrawable;")
                ? "Lorg/telegram/ui/Components/AvatarDrawable;"
                : null;
        if (avatarDrawableDesc == null) {
            String userDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
            if (userDesc != null) {
                for (DexScanner.FieldInfo f : scanner.getFields(dialogCellDesc)) {
                    if (!f.isStatic && f.typeDesc != null && f.typeDesc.startsWith("L")
                            && scanner.isSubclassOf(f.typeDesc, "Landroid/graphics/drawable/Drawable;")) {
                        boolean takesUser = false;
                        for (DexScanner.MethodInfo m : scanner.getMethods(f.typeDesc)) {
                            if (!m.isStatic && m.paramDescs.length >= 2 && userDesc.equals(m.paramDescs[1])) {
                                takesUser = true;
                                break;
                            }
                        }
                        if (takesUser) {
                            avatarDrawableDesc = f.typeDesc;
                            break;
                        }
                    }
                }
            }
        }
        if (avatarDrawableDesc != null) {
            ctx.addClass(ClassNames.AVATAR_DRAWABLE, avatarDrawableDesc);
        }

        if (msgObjDesc != null) {
            String msgField = MappingContext.hasFieldNamed(scanner, dialogCellDesc, "message")
                    ? "message"
                    : scanner.findSingleField(dialogCellDesc, false, msgObjDesc);
            if (msgField != null) {
                ctx.addField("DialogCell", "message", msgField);
            }
        }
        if (MappingContext.hasZeroArgMethodNamed(scanner, dialogCellDesc, "buildLayout")) {
            ctx.addMethod("DialogCell", "buildLayout", "buildLayout");
        } else {
            DexScanner.MethodInfo best = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(dialogCellDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                        && m.getInsnsSize() >= 2000) {
                    if (best == null || m.getInsnsSize() > best.getInsnsSize()) {
                        best = m;
                    }
                }
            }
            if (best != null) {
                ctx.addMethod("DialogCell", "buildLayout", best.name);
            } else {
                // iMe/forks with buildLayout(boolean): find >=2000-insn (Z)V and its 0-arg wrapper ()V
                DexScanner.MethodInfo bestBool = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(dialogCellDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "Z".equals(m.paramDescs[0]) && m.getInsnsSize() >= 2000) {
                        if (bestBool == null || m.getInsnsSize() > bestBool.getInsnsSize()) {
                            bestBool = m;
                        }
                    }
                }
                if (bestBool != null) {
                    String wrapper0 = null;
                    for (DexScanner.MethodInfo m : scanner.getMethods(dialogCellDesc)) {
                        if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0
                                || m.getInsnsSize() > 20) {
                            continue;
                        }
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                dialogCellDesc, m.name, m.paramDescs, dialogCellDesc)) {
                            if (bestBool.name.equals(ref.name) && ref.paramDescs.length == 1
                                    && "Z".equals(ref.paramDescs[0])) {
                                wrapper0 = m.name;
                                break;
                            }
                        }
                        if (wrapper0 != null) break;
                    }
                    ctx.addMethod("DialogCell", "buildLayout", wrapper0 != null ? wrapper0 : bestBool.name);
                }
            }
        }

        String fadePaintField = MappingContext.hasFieldNamed(scanner, dialogCellDesc, "fadePaint")
                ? "fadePaint" : null;
        if (fadePaintField == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(dialogCellDesc)) {
                if (!m.isStatic && "onDraw".equals(m.name) && m.paramDescs.length == 1
                        && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])) {
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            dialogCellDesc, m.name, m.paramDescs, dialogCellDesc)) {
                        if ("Landroid/graphics/Paint;".equals(wf.typeDesc)) {
                            fadePaintField = wf.name;
                            break;
                        }
                    }
                    if (fadePaintField == null) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                dialogCellDesc, m.name, m.paramDescs, dialogCellDesc)) {
                            if ("Landroid/graphics/Paint;".equals(rf.typeDesc)) {
                                fadePaintField = rf.name;
                                break;
                            }
                        }
                    }
                    break;
                }
            }
        }
        if (fadePaintField != null) {
            ctx.addField("DialogCell", "fadePaint", fadePaintField);
        }

        // DialogCell#updateHelper + DialogUpdateHelper#lastDrawnDialogId (needed to force buildLayout rebuild)
        String updateHelperField = null;
        String updateHelperDesc = null;
        List<DexScanner.FieldInfo> dcFields = scanner.getFields(dialogCellDesc);
        for (DexScanner.FieldInfo f : dcFields) {
            if (!f.isStatic && "updateHelper".equals(f.name) && f.typeDesc.startsWith("L")) {
                updateHelperField = f.name;
                updateHelperDesc = f.typeDesc;
                break;
            }
        }
        if (updateHelperField == null) {
            for (DexScanner.FieldInfo f : dcFields) {
                if (f.isStatic || !f.typeDesc.startsWith("L")
                        || f.typeDesc.startsWith("Ljava/")
                        || f.typeDesc.startsWith("Landroid/")
                        || f.typeDesc.startsWith("Landroidx/")) {
                    continue;
                }
                if (!"Ljava/lang/Object;".equals(scanner.getSuperClass(f.typeDesc))) {
                    continue;
                }
                List<DexScanner.FieldInfo> hfList = scanner.getFields(f.typeDesc);
                if (hfList.size() < 6 || hfList.size() > 35) continue;
                boolean hasOuterRef = false;
                int longCount = 0;
                for (DexScanner.FieldInfo hf : hfList) {
                    if (hf.isStatic) continue;
                    if (dialogCellDesc.equals(hf.typeDesc)) hasOuterRef = true;
                    else if ("J".equals(hf.typeDesc)) longCount++;
                }
                if (!hasOuterRef || longCount < 3) continue;
                boolean hasUpdateBool = false;
                for (DexScanner.MethodInfo hm : scanner.getMethods(f.typeDesc)) {
                    if (!hm.isStatic && "Z".equals(hm.returnDesc) && hm.paramDescs.length == 0
                            && hm.getInsnsSize() >= 200) {
                        hasUpdateBool = true;
                        break;
                    }
                }
                if (hasUpdateBool) {
                    updateHelperField = f.name;
                    updateHelperDesc = f.typeDesc;
                    break;
                }
            }
        }
        if (updateHelperField != null && updateHelperDesc != null) {
            ctx.addField("DialogCell", "updateHelper", updateHelperField);
            String lastDrawnDidFld = MappingContext.hasFieldNamed(scanner, updateHelperDesc, "lastDrawnDialogId")
                    ? "lastDrawnDialogId" : null;
            if (lastDrawnDidFld == null) {
                DexScanner.MethodInfo updateM = null;
                for (DexScanner.MethodInfo hm : scanner.getMethods(updateHelperDesc)) {
                    if (!hm.isStatic && "Z".equals(hm.returnDesc) && hm.paramDescs.length == 0
                            && hm.getInsnsSize() >= 200) {
                        if (updateM == null || hm.getInsnsSize() > updateM.getInsnsSize()) {
                            updateM = hm;
                        }
                    }
                }
                if (updateM != null) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            updateHelperDesc, updateM.name, updateM.paramDescs, updateHelperDesc)) {
                        if ("J".equals(rf.typeDesc)) {
                            lastDrawnDidFld = rf.name;
                            break;
                        }
                    }
                }
            }
            if (lastDrawnDidFld != null) {
                ctx.addField("DialogUpdateHelper", "lastDrawnDialogId", lastDrawnDidFld);
            }
        }
    }

    public static void resolveChatMessageCellGroup(
            MappingContext ctx, DexScanner scanner, String chatMsgCellDesc, String msgObjDesc) {
        if (chatMsgCellDesc == null || msgObjDesc == null) return;
        String groupDesc = null;
        if (MappingContext.hasFieldNamed(scanner, chatMsgCellDesc, "currentMessagesGroup")) {
            ctx.addField("ChatMessageCell", "currentMessagesGroup", "currentMessagesGroup");
            for (DexScanner.FieldInfo f : scanner.getFields(chatMsgCellDesc)) {
                if (!f.isStatic && "currentMessagesGroup".equals(f.name)) {
                    groupDesc = f.typeDesc;
                    break;
                }
            }
        } else {
            // 1. Identify GroupedMessages descriptor from setMessageObject(MessageObject, GroupedMessages, Z, Z, ...)
            for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length < 5
                        || !msgObjDesc.equals(m.paramDescs[0])
                        || !"Z".equals(m.paramDescs[2]) || !"Z".equals(m.paramDescs[3])) {
                    continue;
                }
                String cand = m.paramDescs[1];
                if (cand != null && cand.startsWith("L") && !cand.startsWith("Ljava/") && !cand.startsWith("Landroid/")) {
                    groupDesc = cand;
                    break;
                }
            }
            // 2. Disambiguate via zero-arg getter returning GroupedMessages (e.g. getCurrentMessagesGroup())
            if (groupDesc != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                    if (!m.isStatic && m.paramDescs.length == 0 && groupDesc.equals(m.returnDesc)) {
                        List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(
                                chatMsgCellDesc, m.name, m.paramDescs, chatMsgCellDesc);
                        for (DexScanner.FieldInfo rf : reads) {
                            if (groupDesc.equals(rf.typeDesc)) {
                                ctx.addField("ChatMessageCell", "currentMessagesGroup", rf.name);
                                break;
                            }
                        }
                        if (ctx.fieldMap.containsKey("ChatMessageCell#currentMessagesGroup")) break;
                    }
                }
            }
        }

        if (groupDesc != null) {
            resolveGroupedMessagesMembers(ctx, scanner, groupDesc, msgObjDesc);
        }

        resolveGroupedMessagePosition(ctx, scanner, chatMsgCellDesc, msgObjDesc, groupDesc);
    }

    private static void resolveGroupedMessagesMembers(
            MappingContext ctx, DexScanner scanner, String groupDesc, String msgObjDesc) {
        if (!MappingContext.hasClass(scanner, groupDesc)) return;

        String captionMsg = findInstanceFieldNamed(scanner, groupDesc, "captionMessage", msgObjDesc);
        if (captionMsg == null && msgObjDesc != null) {
            captionMsg = scanner.findSingleField(groupDesc, false, msgObjDesc);
        }
        if (captionMsg != null) {
            ctx.addField("GroupedMessages", "captionMessage", captionMsg);
        }

        String messagesField = findInstanceFieldNamed(scanner, groupDesc, "messages", "Ljava/util/ArrayList;");
        if (messagesField == null && msgObjDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(groupDesc)) {
                if (m.isStatic || m.paramDescs.length != 1 || !"I".equals(m.paramDescs[0])
                        || !msgObjDesc.equals(m.returnDesc)) {
                    continue;
                }
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        groupDesc, m.name, m.paramDescs, groupDesc)) {
                    if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                        messagesField = rf.name;
                        break;
                    }
                }
                if (messagesField != null) break;
            }
        }
        if (messagesField != null) {
            ctx.addField("GroupedMessages", "messages", messagesField);
        }

        String isDocs = findInstanceFieldNamed(scanner, groupDesc, "isDocuments", "Z");
        if (isDocs != null) {
            ctx.addField("GroupedMessages", "isDocuments", isDocs);
        }
    }

    private static void resolveGroupedMessagePosition(
            MappingContext ctx,
            DexScanner scanner,
            String chatMsgCellDesc,
            String msgObjDesc,
            String groupDesc) {
        String posDesc = null;
        String posField = null;
        for (DexScanner.FieldInfo f : scanner.getFields(chatMsgCellDesc)) {
            if (!f.isStatic && "currentPosition".equals(f.name)) {
                posField = f.name;
                posDesc = f.typeDesc;
                break;
            }
        }
        if (posDesc == null && groupDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(groupDesc)) {
                if (!m.isStatic && m.paramDescs.length == 1 && msgObjDesc.equals(m.paramDescs[0])
                        && m.returnDesc != null && m.returnDesc.startsWith("L")
                        && !m.returnDesc.startsWith("Ljava/") && !m.returnDesc.startsWith("Landroid/")
                        && hasGroupedPositionSetMethod(scanner, m.returnDesc)) {
                    posDesc = m.returnDesc;
                    break;
                }
            }
        }
        if (posDesc == null) {
            for (DexScanner.FieldInfo f : scanner.getFields(chatMsgCellDesc)) {
                if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")
                        || f.typeDesc.startsWith("Ljava/") || f.typeDesc.startsWith("Landroid/")) {
                    continue;
                }
                if (hasGroupedPositionSetMethod(scanner, f.typeDesc)) {
                    posDesc = f.typeDesc;
                    break;
                }
            }
        }
        if (posDesc == null) return;

        if (posField == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                if (!m.isStatic && m.paramDescs.length == 0 && posDesc.equals(m.returnDesc)) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            chatMsgCellDesc, m.name, m.paramDescs, chatMsgCellDesc)) {
                        if (posDesc.equals(rf.typeDesc)) {
                            posField = rf.name;
                            break;
                        }
                    }
                    if (posField != null) break;
                }
            }
        }
        if (posField == null) {
            posField = scanner.findSingleField(chatMsgCellDesc, false, posDesc);
        }
        if (posField != null) {
            ctx.addField("ChatMessageCell", "currentPosition", posField);
        }

        if (MappingContext.hasFieldNamed(scanner, posDesc, "last")) {
            String lastField = findInstanceFieldNamed(scanner, posDesc, "last", "Z");
            if (lastField != null) {
                ctx.addField("GroupedMessagePosition", "last", lastField);
            }
        }
        if (MappingContext.hasFieldNamed(scanner, posDesc, "flags")) {
            ctx.addField("GroupedMessagePosition", "flags", "flags");
            return;
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(posDesc)) {
            if (isGroupedPositionSetMethod(m)) {
                List<String> intWrites = new ArrayList<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        posDesc, m.name, m.paramDescs, posDesc)) {
                    if ("I".equals(wf.typeDesc) && !intWrites.contains(wf.name)) {
                        intWrites.add(wf.name);
                    }
                }
                // GroupedMessagePosition.set writes pw, spanSize, and finally flags (all int fields)
                if (intWrites.size() >= 3) {
                    ctx.addField("GroupedMessagePosition", "flags", intWrites.get(intWrites.size() - 1));
                }
                break;
            }
        }
    }

    private static boolean hasGroupedPositionSetMethod(DexScanner scanner, String desc) {
        if (!MappingContext.hasClass(scanner, desc)) return false;
        for (DexScanner.MethodInfo m : scanner.getMethods(desc)) {
            if (isGroupedPositionSetMethod(m)) return true;
        }
        return false;
    }

    private static boolean isGroupedPositionSetMethod(DexScanner.MethodInfo m) {
        if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 7) return false;
        int ints = 0;
        int floats = 0;
        for (String p : m.paramDescs) {
            if ("I".equals(p)) ints++;
            else if ("F".equals(p)) floats++;
            else return false;
        }
        return ints == 6 && floats == 1;
    }

    public static void resolveChatMessageCellMediaOverlays(
            MappingContext ctx, DexScanner scanner, String chatMsgCellDesc, String msgObjDesc) {
        DexScanner.MethodInfo drawOverlaysMeth = findDrawOverlaysMethod(scanner, chatMsgCellDesc);
        if (drawOverlaysMeth != null) {
            ctx.addMethod("ChatMessageCell", "drawOverlays", drawOverlaysMeth.name);
        }

        String imageReceiverDesc = MappingContext.hasClass(scanner, "Lorg/telegram/messenger/ImageReceiver;")
                ? "Lorg/telegram/messenger/ImageReceiver;" : null;
        if (imageReceiverDesc == null && chatMsgCellDesc != null) {
            for (DexScanner.FieldInfo f : scanner.getFields(chatMsgCellDesc)) {
                if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")
                        || f.typeDesc.startsWith("Ljava/") || f.typeDesc.startsWith("Landroid/")) {
                    continue;
                }
                if (scanner.getFields(f.typeDesc).size() >= 40
                        && scanner.findSingleMethod(f.typeDesc, false, "V", "F", "F", "F", "F") != null
                        && scanner.findSingleMethod(f.typeDesc, false, "Z", "Landroid/graphics/Canvas;") != null) {
                    imageReceiverDesc = f.typeDesc;
                    break;
                }
            }
        }
        if (imageReceiverDesc != null) {
            ctx.addClass(ClassNames.IMAGE_RECEIVER, imageReceiverDesc);

            String photoImageField = null;
            for (DexScanner.FieldInfo f : scanner.getFields(chatMsgCellDesc)) {
                if (!f.isStatic && isImageReceiverOrSubclass(scanner, f.typeDesc, imageReceiverDesc)
                        && "photoImage".equals(f.name)) {
                    photoImageField = f.name;
                    break;
                }
            }
            if (photoImageField == null) {
                photoImageField = findPhotoImageFieldFromGetter(scanner, chatMsgCellDesc, imageReceiverDesc);
            }
            if (photoImageField != null) {
                ctx.addField("ChatMessageCell", "photoImage", photoImageField);
            }

            List<String> imageCoordsFields = resolveImageCoordsFields(scanner, imageReceiverDesc);
            if (imageCoordsFields != null) {
                ctx.addField("ImageReceiver", "imageX", imageCoordsFields.get(0));
                ctx.addField("ImageReceiver", "imageY", imageCoordsFields.get(1));
                ctx.addField("ImageReceiver", "imageW", imageCoordsFields.get(2));
                ctx.addField("ImageReceiver", "imageH", imageCoordsFields.get(3));
            }

            String isVisibleField = resolveImageReceiverVisibleField(scanner, imageReceiverDesc);
            if (isVisibleField != null) {
                ctx.addField("ImageReceiver", "isVisible", isVisibleField);
            }

            // ImageReceiver#setImageCoords(F,F,F,F)V, #getAlpha()F, #overrideAlpha
            String setCoordsM = MappingContext.hasMethodNamed(scanner, imageReceiverDesc, "setImageCoords")
                    ? "setImageCoords"
                    : scanner.findSingleMethod(imageReceiverDesc, false, "V", "F", "F", "F", "F");
            if (setCoordsM == null) {
                DexScanner.MethodInfo bestCoords = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(imageReceiverDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 4
                            || !"F".equals(m.paramDescs[0]) || !"F".equals(m.paramDescs[1])
                            || !"F".equals(m.paramDescs[2]) || !"F".equals(m.paramDescs[3])) {
                        continue;
                    }
                    Set<String> fWrites = new HashSet<>();
                    boolean writesBool = false;
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            imageReceiverDesc, m.name, m.paramDescs, imageReceiverDesc)) {
                        if ("F".equals(wf.typeDesc)) fWrites.add(wf.name);
                        else if ("Z".equals(wf.typeDesc)) writesBool = true;
                    }
                    if (fWrites.size() >= 4 && !writesBool) {
                        if (bestCoords == null || m.getInsnsSize() < bestCoords.getInsnsSize()) {
                            bestCoords = m;
                        }
                    }
                }
                if (bestCoords != null) {
                    setCoordsM = bestCoords.name;
                }
            }
            if (setCoordsM != null) {
                ctx.addMethod("ImageReceiver", "setImageCoords", setCoordsM);
            }
            String getAlphaM = MappingContext.hasZeroArgMethodNamed(scanner, imageReceiverDesc, "getAlpha")
                    ? "getAlpha" : null;
            if (getAlphaM == null) {
                String overrideHint = MappingContext.hasFieldNamed(scanner, imageReceiverDesc, "overrideAlpha")
                        ? "overrideAlpha" : null;
                DexScanner.MethodInfo bestAlphaM = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(imageReceiverDesc)) {
                    if (m.isStatic || !"F".equals(m.returnDesc) || m.paramDescs.length != 0
                            || m.getInsnsSize() > 10) {
                        continue;
                    }
                    List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(
                            imageReceiverDesc, m.name, m.paramDescs, imageReceiverDesc);
                    if (reads.size() == 1 && "F".equals(reads.get(0).typeDesc)) {
                        if (overrideHint != null && overrideHint.equals(reads.get(0).name)) {
                            bestAlphaM = m;
                            break;
                        }
                        if (bestAlphaM == null && ("setAlpha".equals(m.name) || "getAlpha".equals(m.name)
                                || m.getInsnsSize() <= 4)) {
                            bestAlphaM = m;
                        }
                    }
                }
                if (bestAlphaM != null) {
                    getAlphaM = bestAlphaM.name;
                }
            }
            if (getAlphaM != null) {
                ctx.addMethod("ImageReceiver", "getAlpha", getAlphaM);
            }
            String overrideAlphaField = MappingContext.hasFieldNamed(scanner, imageReceiverDesc, "overrideAlpha")
                    ? "overrideAlpha" : null;
            if (overrideAlphaField == null && getAlphaM != null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        imageReceiverDesc, getAlphaM, new String[0], imageReceiverDesc)) {
                    if ("F".equals(rf.typeDesc)) {
                        overrideAlphaField = rf.name;
                        break;
                    }
                }
            }
            if (overrideAlphaField != null) {
                ctx.addField("ImageReceiver", "overrideAlpha", overrideAlphaField);
            }

            String parentViewField = MappingContext.hasFieldNamed(scanner, imageReceiverDesc, "parentView")
                    ? "parentView"
                    : scanner.findSingleField(imageReceiverDesc, false, "Landroid/view/View;");
            if (parentViewField != null) {
                ctx.addField("ImageReceiver", "parentView", parentViewField);
            }

            String tlObjDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
            for (DexScanner.MethodInfo m : scanner.getMethods(imageReceiverDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 6
                        && (tlObjDesc == null || tlObjDesc.equals(m.paramDescs[0]))
                        && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[1])
                        && "Ljava/lang/Object;".equals(m.paramDescs[2])
                        && "Z".equals(m.paramDescs[3])
                        && "I".equals(m.paramDescs[4])
                        && "Z".equals(m.paramDescs[5])) {
                    ctx.addMethod("ImageReceiver", "setForUserOrChat", m.name);
                    break;
                }
            }

            String imgLocDesc = ctx.resolvedDescOrRaw(ClassNames.IMAGE_LOCATION);
            DexScanner.MethodInfo masterSetImageM = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(imageReceiverDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 11
                        && imgLocDesc.equals(m.paramDescs[0])
                        && "Ljava/lang/String;".equals(m.paramDescs[1])
                        && imgLocDesc.equals(m.paramDescs[2])
                        && "Ljava/lang/String;".equals(m.paramDescs[3])
                        && imgLocDesc.equals(m.paramDescs[4])
                        && "Ljava/lang/String;".equals(m.paramDescs[5])
                        && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[6])
                        && "J".equals(m.paramDescs[7])
                        && "Ljava/lang/String;".equals(m.paramDescs[8])
                        && "Ljava/lang/Object;".equals(m.paramDescs[9])
                        && "I".equals(m.paramDescs[10])) {
                    if (masterSetImageM == null || m.paramDescs.length > masterSetImageM.paramDescs.length) {
                        masterSetImageM = m;
                    }
                }
            }
            if (masterSetImageM != null) {
                ctx.addMethod("ImageReceiver", "setImage", masterSetImageM.name);
            }

            DexScanner.MethodInfo coreDrawM = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(imageReceiverDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length >= 2
                        && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])
                        && m.paramDescs[1].startsWith("L")) {
                    if (coreDrawM == null || m.paramDescs.length > coreDrawM.paramDescs.length) {
                        coreDrawM = m;
                    }
                }
            }
            if (coreDrawM == null) {
                // Telegram 13.4.7+ removed BackgroundThreadDrawHolder, leaving 1-arg draw(Canvas)Z as core
                for (DexScanner.MethodInfo m : scanner.getMethods(imageReceiverDesc)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])
                            && m.getInsnsSize() >= 200) {
                        if (coreDrawM == null || m.getInsnsSize() > coreDrawM.getInsnsSize()) {
                            coreDrawM = m;
                        }
                    }
                }
            }
            if (coreDrawM != null) {
                ctx.addMethod("ImageReceiver", "draw", coreDrawM.name);
            }

            // ChatMessageCell#getAvatarImage() -> ImageReceiver (guards hasAvatar, insns >= 5)
            String avatarMethod = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                if (m.isStatic || m.paramDescs.length != 0 || !imageReceiverDesc.equals(m.returnDesc)) {
                    continue;
                }
                if ("getAvatarImage".equals(m.name)) {
                    avatarMethod = m.name;
                    break;
                }
                if (m.getInsnsSize() >= 5 && avatarMethod == null) {
                    avatarMethod = m.name;
                }
            }
            if (avatarMethod != null) {
                ctx.addMethod("ChatMessageCell", "getAvatarImage", avatarMethod);
            }
        }

        resolveChatMessageCellAudioDuration(ctx, scanner, chatMsgCellDesc);
        resolveChatMessageCellVideoOverlays(ctx, scanner, chatMsgCellDesc);
    }

    private static String findPhotoImageFieldFromGetter(
            DexScanner scanner, String chatMsgCellDesc, String imageReceiverDesc) {
        String strictSubclassMatch = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (m.isStatic || m.paramDescs.length != 0) continue;
            if ("getPhotoImage".equals(m.name)) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        chatMsgCellDesc, m.name, m.paramDescs, chatMsgCellDesc)) {
                    if (isImageReceiverOrSubclass(scanner, rf.typeDesc, imageReceiverDesc)) {
                        return rf.name;
                    }
                }
            }
            if (strictSubclassMatch == null
                    && imageReceiverDesc.equals(m.returnDesc)
                    && m.getInsnsSize() <= 5) {
                List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(
                        chatMsgCellDesc, m.name, m.paramDescs, chatMsgCellDesc);
                if (reads.size() == 1) {
                    DexScanner.FieldInfo rf = reads.get(0);
                    if (!imageReceiverDesc.equals(rf.typeDesc)
                            && scanner.isSubclassOf(rf.typeDesc, imageReceiverDesc)) {
                        strictSubclassMatch = rf.name;
                    }
                }
            }
        }
        return strictSubclassMatch;
    }

    private static boolean isImageReceiverOrSubclass(
            DexScanner scanner, String typeDesc, String imageReceiverDesc) {
        if (typeDesc == null || imageReceiverDesc == null) return false;
        return imageReceiverDesc.equals(typeDesc) || scanner.isSubclassOf(typeDesc, imageReceiverDesc);
    }

    private static void resolveChatMessageCellAudioDuration(
            MappingContext ctx,
            DexScanner scanner,
            String chatMsgCellDesc) {
        if (chatMsgCellDesc == null) return;
        DexScanner.MethodInfo uPmpMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if ("updatePlayingMessageProgress".equals(m.name)) {
                uPmpMethod = m;
                break;
            }
            int insns = m.getInsnsSize();
            if (insns < 250 || insns > 1600) continue;
            int slCalls = 0;
            int ceilCalls = 0;
            int helperCalls = 0;
            for (DexScanner.MethodRef r : scanner.getCalledMethodsInMethod(chatMsgCellDesc, m.name, m.paramDescs, null)) {
                if ("Landroid/text/StaticLayout;".equals(r.ownerDesc) && "<init>".equals(r.name)) {
                    slCalls++;
                } else if ("Ljava/lang/Math;".equals(r.ownerDesc) && "ceil".equals(r.name)) {
                    ceilCalls++;
                } else if (chatMsgCellDesc.equals(r.ownerDesc)
                        && r.paramDescs.length == 2
                        && "Ljava/lang/String;".equals(r.paramDescs[0])
                        && "Landroid/text/TextPaint;".equals(r.paramDescs[1])) {
                    helperCalls++;
                }
            }
            if ((slCalls >= 3 && ceilCalls >= 3) || helperCalls >= 2) {
                uPmpMethod = m;
            }
        }
        if (uPmpMethod == null) return;
        ctx.addMethod("ChatMessageCell", "updatePlayingMessageProgress", uPmpMethod.name);

        Map<String, Integer> slWrites = new HashMap<>();
        Map<String, Integer> intWrites = new HashMap<>();
        String[] emptyParams = new String[0];
        collectDurationFieldWrites(scanner, chatMsgCellDesc, uPmpMethod.name, emptyParams, slWrites, intWrites);
        if (slWrites.isEmpty()) {
            for (DexScanner.MethodRef r : scanner.getCalledMethodsInMethod(chatMsgCellDesc, uPmpMethod.name, emptyParams, chatMsgCellDesc)) {
                if (r.paramDescs.length == 2
                        && "Ljava/lang/String;".equals(r.paramDescs[0])
                        && "Landroid/text/TextPaint;".equals(r.paramDescs[1])) {
                    collectDurationFieldWrites(scanner, chatMsgCellDesc, r.name, r.paramDescs, slWrites, intWrites);
                }
            }
        }

        String durationLayout = pickTopField(slWrites, 2, "durationLayout");
        if (durationLayout != null) {
            ctx.addField("ChatMessageCell", "durationLayout", durationLayout);
        }

        String timeWidthAudio = pickTopField(intWrites, 2, "timeWidthAudio");
        if (timeWidthAudio != null) {
            ctx.addField("ChatMessageCell", "timeWidthAudio", timeWidthAudio);
        }
    }

    private static void resolveChatMessageCellVideoOverlays(
            MappingContext ctx, DexScanner scanner, String chatMsgCellDesc) {
        if (chatMsgCellDesc == null) return;

        // 1. loadingProgressLayout: unique StaticLayout written in createLoadingProgressLayout(long, long)
        if (MappingContext.hasFieldNamed(scanner, chatMsgCellDesc, "loadingProgressLayout")) {
            ctx.addField("ChatMessageCell", "loadingProgressLayout", "loadingProgressLayout");
        } else {
            for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2
                        || !"J".equals(m.paramDescs[0]) || !"J".equals(m.paramDescs[1])) {
                    continue;
                }
                Set<String> sls = new HashSet<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        chatMsgCellDesc, m.name, m.paramDescs, chatMsgCellDesc)) {
                    if ("Landroid/text/StaticLayout;".equals(wf.typeDesc)) {
                        sls.add(wf.name);
                    }
                }
                if (sls.size() == 1) {
                    ctx.addField("ChatMessageCell", "loadingProgressLayout", sls.iterator().next());
                    break;
                }
            }
        }

        // 2. infoLayout: StaticLayout other than durationLayout written in updatePlayingMessageProgress()
        if (MappingContext.hasFieldNamed(scanner, chatMsgCellDesc, "infoLayout")) {
            ctx.addField("ChatMessageCell", "infoLayout", "infoLayout");
        } else {
            String uPmp = ctx.methodMap.get("ChatMessageCell#updatePlayingMessageProgress");
            String durationLayout = ctx.fieldMap.get("ChatMessageCell#durationLayout");
            if (uPmp != null) {
                Set<String> others = new HashSet<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        chatMsgCellDesc, uPmp, new String[0], chatMsgCellDesc)) {
                    if ("Landroid/text/StaticLayout;".equals(wf.typeDesc)
                            && !wf.name.equals(durationLayout)) {
                        others.add(wf.name);
                    }
                }
                if (others.size() == 1) {
                    ctx.addField("ChatMessageCell", "infoLayout", others.iterator().next());
                }
            }
        }

        // 3. autoPlayingMedia: unique boolean written in onSuccessDownload(String) (>200 insns)
        if (MappingContext.hasFieldNamed(scanner, chatMsgCellDesc, "autoPlayingMedia")) {
            ctx.addField("ChatMessageCell", "autoPlayingMedia", "autoPlayingMedia");
        } else {
            String autoPlay = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                        || !"Ljava/lang/String;".equals(m.paramDescs[0])
                        || m.getInsnsSize() <= 200) {
                    continue;
                }
                Set<String> bools = new HashSet<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        chatMsgCellDesc, m.name, m.paramDescs, chatMsgCellDesc)) {
                    if ("Z".equals(wf.typeDesc)) {
                        bools.add(wf.name);
                    }
                }
                if (bools.size() == 1) {
                    autoPlay = bools.iterator().next();
                    if ("onSuccessDownload".equals(m.name)) break;
                }
            }
            if (autoPlay != null) {
                ctx.addField("ChatMessageCell", "autoPlayingMedia", autoPlay);
            }
        }

        // 4. videoInfoLayout: inner field Y of the [X, Y, Y, X] StaticLayout sandwich in View.onLayout
        if (MappingContext.hasFieldNamed(scanner, chatMsgCellDesc, "videoInfoLayout")) {
            ctx.addField("ChatMessageCell", "videoInfoLayout", "videoInfoLayout");
        } else {
            List<String> slWrites = new ArrayList<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    chatMsgCellDesc, "onLayout", new String[]{"Z", "I", "I", "I", "I"}, chatMsgCellDesc)) {
                if ("Landroid/text/StaticLayout;".equals(wf.typeDesc)) {
                    slWrites.add(wf.name);
                }
            }
            String videoInfo = extractVideoInfoLayoutFromOnLayoutWrites(slWrites);
            if (videoInfo != null) {
                ctx.addField("ChatMessageCell", "videoInfoLayout", videoInfo);
            }
        }
    }

    public static String extractVideoInfoLayoutFromOnLayoutWrites(List<String> slWrites) {
        if (slWrites == null || slWrites.size() < 4) return null;
        for (int i = slWrites.size() - 4; i >= 0; i--) {
            String a = slWrites.get(i);
            String b = slWrites.get(i + 1);
            String c = slWrites.get(i + 2);
            String d = slWrites.get(i + 3);
            if (a != null && b != null && a.equals(d) && b.equals(c) && !a.equals(b)) {
                return b;
            }
        }
        return null;
    }

    private static void collectDurationFieldWrites(
            DexScanner scanner,
            String classDesc,
            String methodName,
            String[] paramDescs,
            Map<String, Integer> slWrites,
            Map<String, Integer> intWrites) {
        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(classDesc, methodName, paramDescs, classDesc)) {
            if ("Landroid/text/StaticLayout;".equals(wf.typeDesc)) {
                Integer c = slWrites.get(wf.name);
                slWrites.put(wf.name, c == null ? 1 : c + 1);
            } else if ("I".equals(wf.typeDesc)) {
                Integer c = intWrites.get(wf.name);
                intWrites.put(wf.name, c == null ? 1 : c + 1);
            }
        }
    }

    private static String pickTopField(Map<String, Integer> counts, int minCount, String preferredName) {
        if (preferredName != null && counts.containsKey(preferredName)) {
            return preferredName;
        }
        String bestName = null;
        int bestCount = 0;
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            int count = entry.getValue();
            if (count >= minCount && count > bestCount) {
                bestCount = count;
                bestName = entry.getKey();
            }
        }
        return bestName;
    }

    private static DexScanner.MethodInfo findDrawOverlaysMethod(DexScanner scanner, String chatMsgCellDesc) {
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                    && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])
                    && "drawOverlays".equals(m.name)) {
                return m;
            }
        }
        // Fallback for R8-obfuscated builds: drawOverlays is the unique large (Canvas)V method calling elapsedRealtime
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                    && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])
                    && !"onDraw".equals(m.name) && !"draw".equals(m.name)
                    && m.getInsnsSize() > 500) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        chatMsgCellDesc, m.name, m.paramDescs, "Landroid/os/SystemClock;")) {
                    if ("elapsedRealtime".equals(ref.name)) {
                        return m;
                    }
                }
            }
        }
        return null;
    }

    private static List<String> resolveImageCoordsFields(DexScanner scanner, String typeDesc) {
        if (typeDesc == null) return null;
        List<String> bestFields = null;
        int bestInsns = Integer.MAX_VALUE;
        for (DexScanner.MethodInfo m : scanner.getMethods(typeDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 4
                    && "F".equals(m.paramDescs[0]) && "F".equals(m.paramDescs[1])
                    && "F".equals(m.paramDescs[2]) && "F".equals(m.paramDescs[3])) {
                List<String> floatWrites = new ArrayList<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(typeDesc, m.name, m.paramDescs, typeDesc)) {
                    if ("F".equals(wf.typeDesc) && !floatWrites.contains(wf.name)) {
                        floatWrites.add(wf.name);
                    }
                }
                if (floatWrites.size() < 4) continue;
                if ("setImageCoords".equals(m.name)) {
                    return floatWrites;
                }
                if (m.getInsnsSize() < bestInsns) {
                    bestInsns = m.getInsnsSize();
                    bestFields = floatWrites;
                }
            }
        }
        return bestFields;
    }

    private static String resolveImageReceiverVisibleField(DexScanner scanner, String imageReceiverDesc) {
        for (DexScanner.FieldInfo f : scanner.getFields(imageReceiverDesc)) {
            if (!f.isStatic && "Z".equals(f.typeDesc) && "isVisible".equals(f.name)) {
                return f.name;
            }
        }
        DexScanner.MethodInfo setVisibleMeth = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(imageReceiverDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                    && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                if ("setVisible".equals(m.name)) {
                    setVisibleMeth = m;
                    break;
                }
                if (setVisibleMeth == null || m.getInsnsSize() > setVisibleMeth.getInsnsSize()) {
                    setVisibleMeth = m;
                }
            }
        }
        if (setVisibleMeth != null) {
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    imageReceiverDesc, setVisibleMeth.name, setVisibleMeth.paramDescs, imageReceiverDesc)) {
                if ("Z".equals(wf.typeDesc)) {
                    return wf.name;
                }
            }
        }
        return null;
    }

    public static void resolveChatMessageCellForwardHeader(
            MappingContext ctx,
            DexScanner scanner,
            String chatMsgCellDesc,
            String msgObjDesc) {
        if (chatMsgCellDesc == null || msgObjDesc == null) return;

        String slArrField = scanner.findSingleField(chatMsgCellDesc, false, "[Landroid/text/StaticLayout;");
        if (slArrField != null) {
            ctx.addField("ChatMessageCell", "forwardedNameLayout", slArrField);
        }

        DexScanner.MethodInfo fwdTextMeth = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (!m.isStatic && "Ljava/lang/String;".equals(m.returnDesc)
                    && m.paramDescs.length == 1 && msgObjDesc.equals(m.paramDescs[0])) {
                if (m.usesString("PsaMessage_") || m.usesString("PsaMessageDefault")
                        || "getForwardedMessageText".equals(m.name)) {
                    fwdTextMeth = m;
                    break;
                }
            }
        }
        if (fwdTextMeth == null) return;

        ctx.addMethod("ChatMessageCell", "getForwardedMessageText", fwdTextMeth.name);
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                chatMsgCellDesc, fwdTextMeth.name, fwdTextMeth.paramDescs, chatMsgCellDesc)) {
            if ("Z".equals(rf.typeDesc)) {
                ctx.addField("ChatMessageCell", "hasPsaHint", rf.name);
                break;
            }
        }

        String msgDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
        if (msgDesc != null) {
            List<DexScanner.FieldInfo> readMsgFields = scanner.getReadInstanceFieldsInMethod(
                    chatMsgCellDesc, fwdTextMeth.name, fwdTextMeth.paramDescs, msgDesc);
            if (!readMsgFields.isEmpty()) {
                DexScanner.FieldInfo fwdFromField = readMsgFields.get(0);
                String tlObjDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
                TgnetCoreResolver.resolveMessageFwdHeader(
                        ctx, scanner, msgDesc, tlObjDesc, fwdFromField.name, fwdFromField.typeDesc);
            }
        }
    }

    public static boolean readsMessageField(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m,
            String tlMsgDesc, String fieldA, String fieldB) {
        if (tlMsgDesc == null || (fieldA == null && fieldB == null)) return false;
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(ownerDesc, m.name, m.paramDescs, tlMsgDesc)) {
            if ((fieldA != null && fieldA.equals(rf.name)) || (fieldB != null && fieldB.equals(rf.name))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves {@code ChatActivity.chatAdapter}, {@code ChatActivity.messages},
     * {@code ChatActivity.endReached}, {@code ChatActivity$ChatActivityAdapter#getMessages()},
     * and {@code ChatActivity$ChatActivityAdapter#notifyDataSetChanged(boolean)} for true
     * data-level {@code MODE_HIDE} feed pruning across both unobfuscated forks and R8 builds.
     */
    public static void resolveChatActivityFeedAdapter(
            MappingContext ctx, DexScanner scanner, String chatActDesc) {
        if (chatActDesc == null) return;

        String adapterField = null;
        String adapterDesc = null;
        String getMessagesMethod = null;
        String messagesField = null;

        for (DexScanner.FieldInfo f : scanner.getFields(chatActDesc)) {
            if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")
                    || f.typeDesc.startsWith("Ljava/") || f.typeDesc.startsWith("Landroid/")) {
                continue;
            }
            List<DexScanner.FieldInfo> afs = scanner.getFields(f.typeDesc);
            if (afs == null || afs.isEmpty()) continue;

            boolean hasOuter = false;
            int arrayListCount = 0;
            for (DexScanner.FieldInfo af : afs) {
                if (af.isStatic) continue;
                if (chatActDesc.equals(af.typeDesc)) hasOuter = true;
                if ("Ljava/util/ArrayList;".equals(af.typeDesc)) arrayListCount++;
            }
            if (!hasOuter || arrayListCount < 2) continue;

            DexScanner.MethodInfo matchedGetMsgs = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(f.typeDesc)) {
                if (!m.isStatic && m.paramDescs.length == 0
                        && "Ljava/util/ArrayList;".equals(m.returnDesc)
                        && m.getInsnsSize() >= 10 && m.getInsnsSize() <= 35) {
                    matchedGetMsgs = m;
                    if ("getMessages".equals(m.name)) break;
                }
            }
            if (matchedGetMsgs == null) continue;

            adapterField = f.name;
            adapterDesc = f.typeDesc;
            getMessagesMethod = matchedGetMsgs.name;
            // Inside ChatActivityAdapter#getMessages(), the single instance field read on
            // ChatActivity is ChatActivity.messages (note: some forks subclass ArrayList).
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    adapterDesc, matchedGetMsgs.name, matchedGetMsgs.paramDescs, chatActDesc)) {
                if ("Ljava/util/ArrayList;".equals(rf.typeDesc)
                        || "Ljava/util/List;".equals(rf.typeDesc)
                        || scanner.isSubclassOf(rf.typeDesc, "Ljava/util/ArrayList;")) {
                    messagesField = rf.name;
                    break;
                }
            }
            break;
        }

        if (messagesField == null) {
            for (DexScanner.FieldInfo f : scanner.getFields(chatActDesc)) {
                if (!f.isStatic && "messages".equals(f.name)) {
                    messagesField = f.name;
                    break;
                }
            }
        }

        if (adapterField != null) {
            ctx.addField("ChatActivity", "chatAdapter", adapterField);
        }
        if (messagesField != null) {
            ctx.addField("ChatActivity", "messages", messagesField);
        }
        if (adapterDesc == null) return;

        if (getMessagesMethod != null) {
            ctx.addMethod("ChatActivityAdapter", "getMessages", getMessagesMethod);
        }

        DexScanner.MethodInfo ndscMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(adapterDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc)
                    && m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])
                    && m.getInsnsSize() >= 100 && m.getInsnsSize() <= 300) {
                ndscMethod = m;
                if ("notifyDataSetChanged".equals(m.name)) break;
            }
        }
        if (ndscMethod != null) {
            ctx.addMethod("ChatActivityAdapter", "notifyDataSetChangedBool", ndscMethod.name);
        }

        // Resolve ChatActivity.endReached ([Z): prefer literal field name on unobfuscated forks,
        // otherwise read the unique [Z field accessed on ChatActivity inside notifyDataSetChanged(Z).
        String endReachedField = null;
        for (DexScanner.FieldInfo ef : scanner.getFields(chatActDesc)) {
            if (!ef.isStatic && "endReached".equals(ef.name) && "[Z".equals(ef.typeDesc)) {
                endReachedField = ef.name;
                break;
            }
        }
        if (endReachedField == null && ndscMethod != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    adapterDesc, ndscMethod.name, ndscMethod.paramDescs, chatActDesc)) {
                if ("[Z".equals(rf.typeDesc)) {
                    endReachedField = rf.name;
                    break;
                }
            }
        }
        if (endReachedField != null) {
            ctx.addField("ChatActivity", "endReached", endReachedField);
        }
    }

    public static void resolveChatMessageCell(
            MappingContext ctx,
            DexScanner scanner,
            String chatActDesc,
            String msgObjDesc,
            String themeDesc) {
        String chatMsgCellDesc = UiCoreResolver.findChatMessageCell(scanner, msgObjDesc);
        if (chatMsgCellDesc == null) return;

        ctx.addClass(ClassNames.CHAT_MESSAGE_CELL, chatMsgCellDesc);
        if (msgObjDesc != null) {
            DexScanner.MethodInfo measureTimeMeth = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                        && msgObjDesc.equals(m.paramDescs[0]) && m.readsFieldNamed("date")) {
                    if ("measureTime".equals(m.name)) {
                        measureTimeMeth = m;
                        break;
                    }
                    if (m.getInsnsSize() > 200
                            && (measureTimeMeth == null || m.getInsnsSize() < measureTimeMeth.getInsnsSize())) {
                        measureTimeMeth = m;
                    }
                }
            }
            if (measureTimeMeth == null) {
                // Fallback when TLRPC$Message#date is obfuscated (e.g. Nekogram)
                for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && msgObjDesc.equals(m.paramDescs[0])
                            && m.getInsnsSize() > 200 && m.getInsnsSize() < 3500) {
                        boolean writesCs = false;
                        int intWrites = 0;
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                chatMsgCellDesc, m.name, m.paramDescs, chatMsgCellDesc)) {
                            if ("Ljava/lang/CharSequence;".equals(wf.typeDesc)
                                    || "Landroid/text/SpannableStringBuilder;".equals(wf.typeDesc)) {
                                writesCs = true;
                            } else if ("I".equals(wf.typeDesc)) intWrites++;
                        }
                        if (writesCs && intWrites >= 2) {
                            if (measureTimeMeth == null || m.getInsnsSize() < measureTimeMeth.getInsnsSize()) {
                                measureTimeMeth = m;
                            }
                        }
                    }
                }
            }
            if (measureTimeMeth != null) {
                ctx.addMethod("ChatMessageCell", "measureTime", measureTimeMeth.name);

                // Only infer Theme#chat_timePaint from measureTime when not already resolved
                if (themeDesc != null && !ctx.fieldMap.containsKey("Theme#chat_timePaint")) {
                    Map<String, Integer> paintReads = new HashMap<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                            chatMsgCellDesc, measureTimeMeth.name, new String[]{msgObjDesc}, themeDesc)) {
                        if ("Landroid/text/TextPaint;".equals(rf.typeDesc)
                                || scanner.isSubclassOf(rf.typeDesc, "Landroid/text/TextPaint;")) {
                            Integer c = paintReads.get(rf.name);
                            paintReads.put(rf.name, c == null ? 1 : c + 1);
                        }
                    }
                    String bestTimePaint = null;
                    int bestPaintCount = 0;
                    for (Map.Entry<String, Integer> pe : paintReads.entrySet()) {
                        if (pe.getValue() > bestPaintCount) {
                            bestPaintCount = pe.getValue();
                            bestTimePaint = pe.getKey();
                        }
                    }
                    if (bestTimePaint != null) {
                        ctx.addField("Theme", "chat_timePaint", bestTimePaint);
                    }
                }

                String timeStrField = MappingContext.hasFieldNamed(scanner, chatMsgCellDesc, "currentTimeString")
                        ? "currentTimeString" : null;
                List<String> intWriteSeq = new ArrayList<>();
                Map<String, Integer> intWriteCounts = new HashMap<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        chatMsgCellDesc, measureTimeMeth.name, new String[]{msgObjDesc}, chatMsgCellDesc)) {
                    if (("Ljava/lang/CharSequence;".equals(wf.typeDesc)
                            || "Landroid/text/SpannableStringBuilder;".equals(wf.typeDesc)) && timeStrField == null) {
                        timeStrField = wf.name;
                    } else if ("I".equals(wf.typeDesc)) {
                        Integer c = intWriteCounts.get(wf.name);
                        intWriteCounts.put(wf.name, c == null ? 1 : c + 1);
                        intWriteSeq.add(wf.name);
                    }
                }
                if (timeStrField != null) {
                    ctx.addField("ChatMessageCell", "currentTimeString", timeStrField);
                }
                String resolvedTimeWidth = MappingContext.hasFieldNamed(scanner, chatMsgCellDesc, "timeWidth")
                        ? "timeWidth" : null;
                if (resolvedTimeWidth == null) {
                    int bestTimeWidthWrites = 0;
                    for (String name : intWriteSeq) {
                        int cnt = intWriteCounts.get(name);
                        if (cnt > bestTimeWidthWrites) {
                            bestTimeWidthWrites = cnt;
                            resolvedTimeWidth = name;
                        }
                    }
                }
                String resolvedTimeTextWidth = MappingContext.hasFieldNamed(scanner, chatMsgCellDesc, "timeTextWidth")
                        ? "timeTextWidth" : null;
                if (resolvedTimeTextWidth == null && resolvedTimeWidth != null) {
                    int firstIdx = intWriteSeq.indexOf(resolvedTimeWidth);
                    String nextCand = (firstIdx >= 0 && firstIdx + 1 < intWriteSeq.size()
                            && !resolvedTimeWidth.equals(intWriteSeq.get(firstIdx + 1)))
                            ? intWriteSeq.get(firstIdx + 1) : null;
                    String prevCand = (firstIdx - 1 >= 0 && !resolvedTimeWidth.equals(intWriteSeq.get(firstIdx - 1)))
                            ? intWriteSeq.get(firstIdx - 1) : null;
                    if (nextCand != null && prevCand != null) {
                        int nextCnt = intWriteCounts.get(nextCand);
                        int prevCnt = intWriteCounts.get(prevCand);
                        resolvedTimeTextWidth = (prevCnt >= 2 && nextCnt < 2) ? prevCand : nextCand;
                    } else if (nextCand != null) {
                        resolvedTimeTextWidth = nextCand;
                    } else if (prevCand != null) {
                        resolvedTimeTextWidth = prevCand;
                    }
                }
                if (resolvedTimeTextWidth != null) {
                    ctx.addField("ChatMessageCell", "timeTextWidth", resolvedTimeTextWidth);
                }
                if (resolvedTimeWidth != null) {
                    ctx.addField("ChatMessageCell", "timeWidth", resolvedTimeWidth);
                }
            }

            DexScanner.MethodInfo getMsgObjM = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                if (!m.isStatic && m.paramDescs.length == 0 && msgObjDesc.equals(m.returnDesc)) {
                    if ("getMessageObject".equals(m.name)) {
                        getMsgObjM = m;
                        break;
                    }
                    if (getMsgObjM == null || m.getInsnsSize() < getMsgObjM.getInsnsSize()) {
                        getMsgObjM = m;
                    }
                }
            }
            if (getMsgObjM != null) {
                ctx.addMethod("ChatMessageCell", "getMessageObject", getMsgObjM.name);
                String curMsgField = MappingContext.hasFieldNamed(scanner, chatMsgCellDesc, "currentMessageObject")
                        ? "currentMessageObject" : null;
                if (curMsgField == null) {
                    List<String> getMsgReads = new ArrayList<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            chatMsgCellDesc, getMsgObjM.name, new String[0], chatMsgCellDesc)) {
                        if (msgObjDesc.equals(rf.typeDesc) && !getMsgReads.contains(rf.name)) {
                            getMsgReads.add(rf.name);
                        }
                    }
                    if (getMsgReads.size() == 1) {
                        curMsgField = getMsgReads.get(0);
                    } else if (getMsgReads.size() > 1) {
                        Map<String, Integer> readCounts = new HashMap<>();
                        for (String cand : getMsgReads) {
                            readCounts.put(cand, 0);
                        }
                        for (DexScanner.MethodInfo cm : scanner.getMethods(chatMsgCellDesc)) {
                            if (cm.isStatic || cm.codeOff == 0) continue;
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                    chatMsgCellDesc, cm.name, cm.paramDescs, chatMsgCellDesc)) {
                                if (msgObjDesc.equals(rf.typeDesc)) {
                                    Integer prev = readCounts.get(rf.name);
                                    if (prev != null) {
                                        readCounts.put(rf.name, prev + 1);
                                    }
                                }
                            }
                        }
                        String best = getMsgReads.get(getMsgReads.size() - 1);
                        int bestCount = readCounts.getOrDefault(best, 0);
                        for (String cand : getMsgReads) {
                            int cnt = readCounts.getOrDefault(cand, 0);
                            if (cnt > bestCount) {
                                bestCount = cnt;
                                best = cand;
                            }
                        }
                        curMsgField = best;
                    }
                }
                if (curMsgField != null) {
                    ctx.addField("ChatMessageCell", "currentMessageObject", curMsgField);
                }
            }
            resolveChatMessageCellGroup(ctx, scanner, chatMsgCellDesc, msgObjDesc);
        }

        resolveChatMessageCellMediaOverlays(ctx, scanner, chatMsgCellDesc, msgObjDesc);
        resolveChatMessageCellForwardHeader(ctx, scanner, chatMsgCellDesc, msgObjDesc);
        resolveChatMessageCellDelegate(ctx, scanner, chatActDesc, chatMsgCellDesc);
        LiquidGlassResolver.resolveChatMessageCellBgDrawMethods(ctx, scanner, chatMsgCellDesc);
        resolveChatMessageCellBubbleTranslateAndBounds(ctx, scanner, chatMsgCellDesc, msgObjDesc, themeDesc);
        resolveChatActionCell(ctx, scanner, chatMsgCellDesc, msgObjDesc);
    }

    private static void resolveChatActionCell(
            MappingContext ctx, DexScanner scanner, String chatMsgCellDesc, String msgObjDesc) {
        if (MappingContext.hasClass(scanner, "Lorg/telegram/ui/Cells/ChatActionCell;")) {
            ctx.addClass(ClassNames.CHAT_ACTION_CELL, "Lorg/telegram/ui/Cells/ChatActionCell;");
            return;
        }
        if (chatMsgCellDesc == null || msgObjDesc == null) return;
        String baseCellDesc = scanner.getSuperClass(chatMsgCellDesc);
        if (baseCellDesc == null || "Landroid/view/View;".equals(baseCellDesc)) return;
        String dialogCellDesc = ctx.resolvedDescOrRaw(ClassNames.DIALOG_CELL);
        String irDesc = "Lorg/telegram/messenger/ImageReceiver;";
        String actionDesc = scanner.findClassByPredicate(null, baseCellDesc, (desc, fields, methods) -> {
            if (desc.equals(chatMsgCellDesc) || desc.equals(dialogCellDesc)) return false;
            boolean hasMsgObj = false;
            boolean hasIr = false;
            int slCount = 0;
            for (DexScanner.FieldInfo f : fields) {
                if (f.isStatic) continue;
                if (msgObjDesc.equals(f.typeDesc)) hasMsgObj = true;
                else if (irDesc.equals(f.typeDesc)) hasIr = true;
                else if ("Landroid/text/StaticLayout;".equals(f.typeDesc)) slCount++;
            }
            return hasMsgObj && hasIr && slCount >= 2;
        });
        if (actionDesc == null) {
            // Telegram 13.5+ moved ImageReceiver/StaticLayout out of ChatActionCell into a delegate.
            // Match the remaining BaseCell subclass with MessageObject field(s), setMessageObject(MO, Z), onDraw, onMeasure.
            actionDesc = scanner.findClassByPredicate(null, baseCellDesc, (desc, fields, methods) -> {
                if (desc.equals(chatMsgCellDesc) || desc.equals(dialogCellDesc)) return false;
                boolean hasMsgObj = false;
                for (DexScanner.FieldInfo f : fields) {
                    if (!f.isStatic && msgObjDesc.equals(f.typeDesc)) {
                        hasMsgObj = true;
                        break;
                    }
                }
                if (!hasMsgObj) return false;
                boolean hasSetMsg2 = false;
                boolean hasOnDraw = false;
                boolean hasOnMeasure = false;
                for (DexScanner.MethodInfo m : methods) {
                    if (m.isStatic) continue;
                    if ("V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && msgObjDesc.equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                        hasSetMsg2 = true;
                    } else if ("onDraw".equals(m.name) && "V".equals(m.returnDesc)
                            && m.paramDescs.length == 1 && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])) {
                        hasOnDraw = true;
                    } else if ("onMeasure".equals(m.name) && "V".equals(m.returnDesc)
                            && m.paramDescs.length == 2 && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])) {
                        hasOnMeasure = true;
                    }
                }
                return hasSetMsg2 && hasOnDraw && hasOnMeasure;
            });
        }
        if (actionDesc != null) {
            ctx.addClass(ClassNames.CHAT_ACTION_CELL, actionDesc);
        }
    }

    private static void resolveChatMessageCellBubbleTranslateAndBounds(
            MappingContext ctx, DexScanner scanner, String chatMsgCellDesc, String msgObjDesc, String themeDesc) {
        if (chatMsgCellDesc == null) return;
        resolveSetMessageObject6Arg(ctx, scanner, chatMsgCellDesc, msgObjDesc);
        resolveMessageObjectForceUpdate(ctx, scanner, chatMsgCellDesc, msgObjDesc);
        resolveDrawMessageText(ctx, scanner, chatMsgCellDesc);
        resolveSideButtonAndCoords(ctx, scanner, chatMsgCellDesc, themeDesc);
        resolveBackgroundDrawableBounds(ctx, scanner, chatMsgCellDesc);
    }

    private static void resolveMessageObjectForceUpdate(
            MappingContext ctx, DexScanner scanner, String chatMsgCellDesc, String msgObjDesc) {
        if (msgObjDesc == null || ctx.fieldMap.containsKey("MessageObject#forceUpdate")) return;
        if (MappingContext.hasFieldNamed(scanner, msgObjDesc, "forceUpdate")) {
            ctx.addField("MessageObject", "forceUpdate", "forceUpdate");
            return;
        }
        DexScanner.MethodInfo bigM = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 6) continue;
            if (!msgObjDesc.equals(m.paramDescs[0]) || m.getInsnsSize() <= 1000) continue;
            if (bigM == null || m.getInsnsSize() > bigM.getInsnsSize()) {
                bigM = m;
            }
        }
        if (bigM == null) return;
        Set<String> writtenBools = new HashSet<>();
        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                chatMsgCellDesc, bigM.name, bigM.paramDescs, msgObjDesc)) {
            if ("Z".equals(wf.typeDesc)) {
                writtenBools.add(wf.name);
            }
        }
        if (writtenBools.isEmpty()) return;
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                chatMsgCellDesc, bigM.name, bigM.paramDescs, msgObjDesc)) {
            if ("Z".equals(rf.typeDesc) && writtenBools.contains(rf.name)) {
                ctx.addField("MessageObject", "forceUpdate", rf.name);
                return;
            }
        }
    }

    private static void resolveSetMessageObject6Arg(
            MappingContext ctx, DexScanner scanner, String chatMsgCellDesc, String msgObjDesc) {
        if (msgObjDesc == null) return;
        List<DexScanner.MethodInfo> sixArgCands = new ArrayList<>();
        String exactName = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 6) continue;
            if (!msgObjDesc.equals(m.paramDescs[0])
                    || !isAppTypeDesc(m.paramDescs[1])
                    || !"Z".equals(m.paramDescs[2]) || !"Z".equals(m.paramDescs[3])
                    || !"Z".equals(m.paramDescs[4]) || !"Z".equals(m.paramDescs[5])) {
                continue;
            }
            sixArgCands.add(m);
            if ("setMessageObject".equals(m.name) && m.getInsnsSize() <= 80) {
                exactName = m.name;
                break;
            }
        }
        String resolved = exactName;
        if (resolved == null) {
            DexScanner.MethodInfo bestWrapper = null;
            int bestInnerInsns = -1;
            for (DexScanner.MethodInfo w : sixArgCands) {
                if (w.getInsnsSize() > 80) continue;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        chatMsgCellDesc, w.name, w.paramDescs, chatMsgCellDesc)) {
                    if (!"V".equals(ref.returnDesc) || ref.paramDescs.length != 6
                            || !msgObjDesc.equals(ref.paramDescs[0])
                            || !w.paramDescs[1].equals(ref.paramDescs[1])) {
                        continue;
                    }
                    for (DexScanner.MethodInfo inner : sixArgCands) {
                        if (inner.name.equals(ref.name) && inner.getInsnsSize() > w.getInsnsSize()
                                && inner.getInsnsSize() > bestInnerInsns) {
                            bestInnerInsns = inner.getInsnsSize();
                            bestWrapper = w;
                        }
                    }
                }
            }
            if (bestWrapper != null) {
                resolved = bestWrapper.name;
            } else {
                List<DexScanner.MethodInfo> small = new ArrayList<>();
                for (DexScanner.MethodInfo m : sixArgCands) {
                    if ("setMessageObject".equals(m.name)) {
                        resolved = m.name;
                        break;
                    }
                    if (m.getInsnsSize() <= 80) small.add(m);
                }
                if (resolved == null && small.size() == 1) {
                    resolved = small.get(0).name;
                }
            }
        }
        if (resolved != null) {
            ctx.addMethod("ChatMessageCell", "setMessageObject", resolved);
        }
    }

    private static void resolveDrawMessageText(
            MappingContext ctx, DexScanner scanner, String chatMsgCellDesc) {
        List<DexScanner.MethodInfo> cands = new ArrayList<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (isDrawMessageText11Sig(m)) {
                cands.add(m);
            }
        }
        if (cands.isEmpty()) return;

        String tcDesc = ctx.resolvedDescOrRaw(ClassNames.TRANSLATE_CONTROLLER);
        String isTrDlg = ctx.methodMap.get("TranslateController#isTranslatingDialog");
        String resolved = null;
        if (tcDesc != null && isTrDlg != null) {
            for (DexScanner.MethodInfo m : cands) {
                boolean callsIsTrDlg = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        chatMsgCellDesc, m.name, m.paramDescs, tcDesc)) {
                    if (isTrDlg.equals(ref.name)) {
                        callsIsTrDlg = true;
                        break;
                    }
                }
                if (callsIsTrDlg) {
                    if ("drawMessageText".equals(m.name)) {
                        resolved = m.name;
                        break;
                    }
                    if (resolved == null) {
                        resolved = m.name;
                    }
                }
            }
        }
        if (resolved == null) {
            for (DexScanner.MethodInfo m : cands) {
                if ("drawMessageText".equals(m.name)) {
                    resolved = m.name;
                    break;
                }
            }
        }
        if (resolved == null && cands.size() == 1) {
            resolved = cands.get(0).name;
        }
        if (resolved != null) {
            ctx.addMethod("ChatMessageCell", "drawMessageText", resolved);
        }
    }

    private static boolean isDrawMessageText11Sig(DexScanner.MethodInfo m) {
        return !m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 11
                && "F".equals(m.paramDescs[0]) && "F".equals(m.paramDescs[1])
                && "Landroid/graphics/Canvas;".equals(m.paramDescs[2])
                && "Ljava/util/ArrayList;".equals(m.paramDescs[3])
                && "F".equals(m.paramDescs[4]) && "Z".equals(m.paramDescs[5])
                && "F".equals(m.paramDescs[6]) && "Z".equals(m.paramDescs[7])
                && "Z".equals(m.paramDescs[8]) && "Z".equals(m.paramDescs[9])
                && "Z".equals(m.paramDescs[10]);
    }

    private static void resolveSideButtonAndCoords(
            MappingContext ctx, DexScanner scanner, String chatMsgCellDesc, String themeDesc) {
        DexScanner.MethodInfo drawSideBtn = null;
        DexScanner.MethodInfo exactDrawSideBtn = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2) continue;
            if (!"Landroid/graphics/Canvas;".equals(m.paramDescs[0]) || !"Z".equals(m.paramDescs[1])) continue;
            if ("drawSideButton".equals(m.name)) {
                exactDrawSideBtn = m;
            }
            if (m.usesString("drawableShareIcon")) {
                drawSideBtn = m;
                if ("drawSideButton".equals(m.name)) break;
            }
        }
        if (drawSideBtn == null) {
            drawSideBtn = exactDrawSideBtn;
        }
        if (drawSideBtn != null) {
            ctx.addMethod("ChatMessageCell", "drawSideButton", drawSideBtn.name);
        }

        String sideButtonVisible = findInstanceFieldNamed(scanner, chatMsgCellDesc, "sideButtonVisible", "Z");
        if (sideButtonVisible == null && drawSideBtn != null) {
            Map<String, Integer> boolCounts = new LinkedHashMap<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    chatMsgCellDesc, drawSideBtn.name, drawSideBtn.paramDescs, chatMsgCellDesc)) {
                if ("Z".equals(wf.typeDesc)) {
                    Integer prev = boolCounts.get(wf.name);
                    boolCounts.put(wf.name, prev == null ? 1 : prev + 1);
                }
            }
            int bestCount = -1;
            int bestReaders = Integer.MAX_VALUE;
            for (Map.Entry<String, Integer> e : boolCounts.entrySet()) {
                int cnt = e.getValue();
                int readers = countCellMethodsReadingField(scanner, chatMsgCellDesc, e.getKey(), "Z");
                if (cnt > bestCount || (cnt == bestCount && readers < bestReaders)) {
                    bestCount = cnt;
                    bestReaders = readers;
                    sideButtonVisible = e.getKey();
                }
            }
        }
        if (sideButtonVisible != null) {
            ctx.addField("ChatMessageCell", "sideButtonVisible", sideButtonVisible);
        }

        String getSideX = null;
        String getSideY = null;
        String sideStartX = null;
        String sideStartY = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (m.isStatic || !"F".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if ("getSideButtonStartX".equals(m.name)) {
                getSideX = m.name;
                sideStartX = findSingleReadFloatField(scanner, chatMsgCellDesc, m);
            } else if ("getSideButtonStartY".equals(m.name)) {
                getSideY = m.name;
                sideStartY = findSingleReadFloatField(scanner, chatMsgCellDesc, m);
            }
        }
        if (sideStartX == null) {
            sideStartX = findInstanceFieldNamed(scanner, chatMsgCellDesc, "sideStartX", "F");
        }
        if (sideStartY == null) {
            sideStartY = findInstanceFieldNamed(scanner, chatMsgCellDesc, "sideStartY", "F");
        }
        if ((sideStartX == null || sideStartY == null) && drawSideBtn != null) {
            Map<String, Integer> floatCounts = new LinkedHashMap<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    chatMsgCellDesc, drawSideBtn.name, drawSideBtn.paramDescs, chatMsgCellDesc)) {
                if ("F".equals(wf.typeDesc)) {
                    Integer prev = floatCounts.get(wf.name);
                    floatCounts.put(wf.name, prev == null ? 1 : prev + 1);
                }
            }
            if (!floatCounts.isEmpty()) {
                if (sideStartY == null) {
                    int bestTenArg = -1;
                    int bestCount = -1;
                    int bestOrder = -1;
                    int order = 0;
                    for (Map.Entry<String, Integer> e : floatCounts.entrySet()) {
                        String fn = e.getKey();
                        if (fn.equals(sideStartX)) {
                            order++;
                            continue;
                        }
                        int tenArg = isFieldReadInTenArgMethod(scanner, chatMsgCellDesc, fn, "F") ? 1 : 0;
                        int cnt = e.getValue();
                        if (tenArg > bestTenArg
                                || (tenArg == bestTenArg && cnt > bestCount)
                                || (tenArg == bestTenArg && cnt == bestCount && order > bestOrder)) {
                            bestTenArg = tenArg;
                            bestCount = cnt;
                            bestOrder = order;
                            sideStartY = fn;
                        }
                        order++;
                    }
                }
                if (sideStartX == null) {
                    int bestCount = -1;
                    int bestReaders = -1;
                    int bestOrder = -1;
                    int order = 0;
                    for (Map.Entry<String, Integer> e : floatCounts.entrySet()) {
                        String fn = e.getKey();
                        if (fn.equals(sideStartY)) {
                            order++;
                            continue;
                        }
                        int cnt = e.getValue();
                        int readers = countCellMethodsReadingField(scanner, chatMsgCellDesc, fn, "F");
                        if (cnt > bestCount
                                || (cnt == bestCount && readers > bestReaders)
                                || (cnt == bestCount && readers == bestReaders && order > bestOrder)) {
                            bestCount = cnt;
                            bestReaders = readers;
                            bestOrder = order;
                            sideStartX = fn;
                        }
                        order++;
                    }
                }
            }
        }
        if (sideStartX != null) {
            ctx.addField("ChatMessageCell", "sideStartX", sideStartX);
        }
        if (sideStartY != null) {
            ctx.addField("ChatMessageCell", "sideStartY", sideStartY);
        }

        if (getSideX == null && sideStartX != null) {
            getSideX = findZeroArgFloatGetterForField(scanner, chatMsgCellDesc, sideStartX);
        }
        if (getSideY == null && sideStartY != null) {
            getSideY = findZeroArgFloatGetterForField(scanner, chatMsgCellDesc, sideStartY);
        }
        if (getSideX != null) {
            ctx.addMethod("ChatMessageCell", "getSideButtonStartX", getSideX);
        }
        if (getSideY != null) {
            ctx.addMethod("ChatMessageCell", "getSideButtonStartY", getSideY);
        }

        resolveNativeSideButtonRuntimeMembers(
                ctx, scanner, chatMsgCellDesc, themeDesc, drawSideBtn,
                sideButtonVisible, sideStartX, sideStartY);
    }

    private static void resolveNativeSideButtonRuntimeMembers(
            MappingContext ctx,
            DexScanner scanner,
            String chatMsgCellDesc,
            String themeDesc,
            DexScanner.MethodInfo drawSideBtn,
            String sideButtonVisible,
            String sideStartX,
            String sideStartY) {
        List<DexScanner.FieldInfo> cellReads = drawSideBtn != null
                ? scanner.getReadInstanceFieldsInMethod(
                        chatMsgCellDesc, drawSideBtn.name, drawSideBtn.paramDescs, chatMsgCellDesc)
                : java.util.Collections.emptyList();

        // 1. hideSideButtonByQuickShare (Z): first Z read on ChatMessageCell in drawSideButton
        String hideByQuickShare = findInstanceFieldNamed(scanner, chatMsgCellDesc, "hideSideButtonByQuickShare", "Z");
        if (hideByQuickShare == null) {
            for (DexScanner.FieldInfo rf : cellReads) {
                if ("Z".equals(rf.typeDesc)) {
                    hideByQuickShare = rf.name;
                    break;
                }
            }
        }
        if (hideByQuickShare != null) {
            ctx.addField("ChatMessageCell", "hideSideButtonByQuickShare", hideByQuickShare);
        }

        // 2. drawSideButton (I or R8-narrowed B): first I/B read on ChatMessageCell in drawSideButton
        String drawSideTypeField = findInstanceFieldNamedAnyType(scanner, chatMsgCellDesc, "drawSideButton", "I", "B");
        if (drawSideTypeField == null) {
            for (DexScanner.FieldInfo rf : cellReads) {
                if ("I".equals(rf.typeDesc) || "B".equals(rf.typeDesc)) {
                    drawSideTypeField = rf.name;
                    break;
                }
            }
        }
        if (drawSideTypeField != null) {
            ctx.addField("ChatMessageCell", "drawSideButton", drawSideTypeField);
        }

        // 3. drawSideButton2 (I or R8-narrowed B): last I/B read in drawSideButton when sponsored More exists
        String drawSideType2Field = findInstanceFieldNamedAnyType(scanner, chatMsgCellDesc, "drawSideButton2", "I", "B");
        if (drawSideType2Field == null && drawSideBtn != null && drawSideBtn.usesString("drawableMoreIcon")) {
            for (int i = cellReads.size() - 1; i >= 0; i--) {
                DexScanner.FieldInfo rf = cellReads.get(i);
                if (("I".equals(rf.typeDesc) || "B".equals(rf.typeDesc))
                        && !rf.name.equals(drawSideTypeField)) {
                    drawSideType2Field = rf.name;
                    break;
                }
            }
        }
        if (drawSideType2Field != null) {
            ctx.addField("ChatMessageCell", "drawSideButton2", drawSideType2Field);
        }

        // 4. applyServiceShaderMatrix()V & hasGradientService()Z from drawSideButton self-calls
        String applyShader = null;
        String hasGradient = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (m.isStatic || m.paramDescs.length != 0) continue;
            if ("applyServiceShaderMatrix".equals(m.name) && "V".equals(m.returnDesc)) {
                applyShader = m.name;
            } else if ("hasGradientService".equals(m.name) && "Z".equals(m.returnDesc)) {
                hasGradient = m.name;
            }
        }
        if ((applyShader == null || hasGradient == null) && drawSideBtn != null) {
            List<DexScanner.MethodRef> selfCalls = scanner.getCalledMethodsInMethod(
                    chatMsgCellDesc, drawSideBtn.name, drawSideBtn.paramDescs, chatMsgCellDesc);
            if (applyShader == null) {
                String uniqueVoid = null;
                boolean ambiguous = false;
                for (DexScanner.MethodRef ref : selfCalls) {
                    if (ref.paramDescs.length == 0 && "V".equals(ref.returnDesc)) {
                        if (uniqueVoid == null) {
                            uniqueVoid = ref.name;
                        } else if (!uniqueVoid.equals(ref.name)) {
                            ambiguous = true;
                            break;
                        }
                    }
                }
                if (!ambiguous && uniqueVoid != null) {
                    applyShader = uniqueVoid;
                }
            }
            if (hasGradient == null && applyShader != null) {
                boolean seenApply = false;
                for (DexScanner.MethodRef ref : selfCalls) {
                    if (applyShader.equals(ref.name) && ref.paramDescs.length == 0 && "V".equals(ref.returnDesc)) {
                        seenApply = true;
                        continue;
                    }
                    if (seenApply && ref.paramDescs.length == 0 && "Z".equals(ref.returnDesc)) {
                        hasGradient = ref.name;
                        break;
                    }
                }
                if (hasGradient == null && themeDesc != null) {
                    for (DexScanner.MethodRef ref : selfCalls) {
                        if (ref.paramDescs.length == 0 && "Z".equals(ref.returnDesc)
                                && !scanner.getCalledMethodsInMethod(
                                        chatMsgCellDesc, ref.name, ref.paramDescs, themeDesc).isEmpty()) {
                            hasGradient = ref.name;
                            break;
                        }
                    }
                }
            }
        }
        if (applyShader != null) {
            ctx.addMethod("ChatMessageCell", "applyServiceShaderMatrix", applyShader);
        }
        if (hasGradient != null) {
            ctx.addMethod("ChatMessageCell", "hasGradientService", hasGradient);
        }

        // 5. Theme#chat_actionBackgroundGradientDarkenPaint (unique static Paint read on Theme in drawSideButton)
        String resolvedThemeDesc = themeDesc != null ? themeDesc : ctx.resolvedDescOrRaw(ClassNames.THEME);
        if (resolvedThemeDesc != null && MappingContext.hasClass(scanner, resolvedThemeDesc)
                && !ctx.fieldMap.containsKey("Theme#chat_actionBackgroundGradientDarkenPaint")) {
            String darkenPaint = null;
            for (DexScanner.FieldInfo f : scanner.getFields(resolvedThemeDesc)) {
                if (f.isStatic && "chat_actionBackgroundGradientDarkenPaint".equals(f.name)
                        && "Landroid/graphics/Paint;".equals(f.typeDesc)) {
                    darkenPaint = f.name;
                    break;
                }
            }
            if (darkenPaint == null && drawSideBtn != null) {
                String uniquePaint = null;
                boolean ambiguous = false;
                for (DexScanner.FieldInfo sf : scanner.getReadStaticFieldsInMethod(
                        chatMsgCellDesc, drawSideBtn.name, drawSideBtn.paramDescs, resolvedThemeDesc)) {
                    if ("Landroid/graphics/Paint;".equals(sf.typeDesc)) {
                        if (uniquePaint == null) {
                            uniquePaint = sf.name;
                        } else if (!uniquePaint.equals(sf.name)) {
                            ambiguous = true;
                            break;
                        }
                    }
                }
                if (!ambiguous && uniquePaint != null) {
                    darkenPaint = uniquePaint;
                }
            }
            if (darkenPaint != null) {
                ctx.addField("Theme", "chat_actionBackgroundGradientDarkenPaint", darkenPaint);
            }
        }

        // 6. GroupedMessages#isDocuments & GroupedMessagePosition#last via drawSideButton reads
        if (drawSideBtn != null) {
            String groupFieldName = ctx.fieldMap.get("ChatMessageCell#currentMessagesGroup");
            String posFieldName = ctx.fieldMap.get("ChatMessageCell#currentPosition");
            String groupDesc = groupFieldName != null
                    ? findInstanceFieldTypeDesc(scanner, chatMsgCellDesc, groupFieldName) : null;
            String posDesc = posFieldName != null
                    ? findInstanceFieldTypeDesc(scanner, chatMsgCellDesc, posFieldName) : null;

            if (groupDesc != null && !ctx.fieldMap.containsKey("GroupedMessages#isDocuments")) {
                String isDocs = findUniqueReadBoolField(scanner, chatMsgCellDesc, drawSideBtn, groupDesc);
                if (isDocs != null) {
                    ctx.addField("GroupedMessages", "isDocuments", isDocs);
                }
            }
            if (posDesc != null && !ctx.fieldMap.containsKey("GroupedMessagePosition#last")) {
                String posLast = findUniqueReadBoolField(scanner, chatMsgCellDesc, drawSideBtn, posDesc);
                if (posLast != null) {
                    ctx.addField("GroupedMessagePosition", "last", posLast);
                }
            }
        }

        // 7. Native AI summarize button (drawSummarizeButton, summarizeButtonX, summarizeButtonY)
        resolveSummarizeButtonFields(
                ctx, scanner, chatMsgCellDesc,
                sideButtonVisible, hideByQuickShare, sideStartX, sideStartY);

        // 8. Native outbounds draw lifecycle (drawOutboundsContent, hasOutboundsContent, getPaddingTopAnimated)
        resolveOutboundsDrawMethods(ctx, scanner, chatMsgCellDesc, drawSideBtn);
    }

    private static void resolveOutboundsDrawMethods(
            MappingContext ctx,
            DexScanner scanner,
            String chatMsgCellDesc,
            DexScanner.MethodInfo drawSideBtn) {
        String drawOutbounds = null;
        String hasOutbounds = null;
        String paddingTopAnim = null;

        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (m.isStatic) continue;
            if ("drawOutboundsContent".equals(m.name)
                    && "V".equals(m.returnDesc)
                    && m.paramDescs.length == 1
                    && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])) {
                drawOutbounds = m.name;
            } else if ("hasOutboundsContent".equals(m.name)
                    && "Z".equals(m.returnDesc)
                    && m.paramDescs.length == 0) {
                hasOutbounds = m.name;
            } else if ("getPaddingTopAnimated".equals(m.name)
                    && ("F".equals(m.returnDesc) || "I".equals(m.returnDesc))
                    && m.paramDescs.length == 0) {
                paddingTopAnim = m.name;
            }
        }

        if (drawOutbounds == null && drawSideBtn != null) {
            DexScanner.MethodInfo directCaller = findUniqueCanvasCaller(
                    scanner, chatMsgCellDesc, drawSideBtn.name, drawSideBtn.paramDescs);
            if (directCaller != null) {
                if (directCaller.getInsnsSize() <= 10) {
                    // 1-arg wrapper drawSideButton(Canvas) -> drawSideButton(Canvas, false) (e.g. Cherrygram)
                    DexScanner.MethodInfo outer = findUniqueCanvasCaller(
                            scanner, chatMsgCellDesc, directCaller.name, directCaller.paramDescs);
                    drawOutbounds = outer != null ? outer.name : directCaller.name;
                } else {
                    drawOutbounds = directCaller.name;
                }
            }
        }

        if (drawOutbounds != null && (hasOutbounds == null || paddingTopAnim == null)) {
            final String obName = drawOutbounds;
            final String[] resolved = new String[]{hasOutbounds, paddingTopAnim};
            scanner.findClassByPredicate(null, (cls, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (m.isStatic || !"drawChild".equals(m.name) || m.paramDescs.length != 3) continue;
                    List<DexScanner.MethodRef> allCalls = scanner.getCalledMethodsInMethod(
                            cls, m.name, m.paramDescs, null);
                    for (int i = 0; i < allCalls.size(); i++) {
                        DexScanner.MethodRef r = allCalls.get(i);
                        if (!chatMsgCellDesc.equals(r.ownerDesc) || !obName.equals(r.name)
                                || r.paramDescs.length != 1
                                || !"Landroid/graphics/Canvas;".equals(r.paramDescs[0])) {
                            continue;
                        }
                        int translateIdx = -1;
                        for (int j = i - 1; j >= Math.max(0, i - 2); j--) {
                            DexScanner.MethodRef c = allCalls.get(j);
                            if ("Landroid/graphics/Canvas;".equals(c.ownerDesc)
                                    && "translate".equals(c.name) && c.paramDescs.length == 2) {
                                translateIdx = j;
                                break;
                            }
                        }
                        if (translateIdx < 0) continue;
                        int saveIdx = -1;
                        for (int j = translateIdx - 1; j >= Math.max(0, translateIdx - 6); j--) {
                            DexScanner.MethodRef c = allCalls.get(j);
                            if ("Landroid/graphics/Canvas;".equals(c.ownerDesc)
                                    && "save".equals(c.name) && c.paramDescs.length == 0) {
                                saveIdx = j;
                                break;
                            }
                            if (resolved[1] == null && chatMsgCellDesc.equals(c.ownerDesc)
                                    && c.paramDescs.length == 0
                                    && ("F".equals(c.returnDesc) || "I".equals(c.returnDesc))
                                    && !"getPaddingTop".equals(c.name)
                                    && !"getX".equals(c.name) && !"getY".equals(c.name)
                                    && !"getAlpha".equals(c.name)) {
                                resolved[1] = c.name;
                            }
                        }
                        if (saveIdx > 0 && resolved[0] == null) {
                            for (int j = saveIdx - 1; j >= Math.max(0, saveIdx - 2); j--) {
                                DexScanner.MethodRef c = allCalls.get(j);
                                if (chatMsgCellDesc.equals(c.ownerDesc)
                                        && c.paramDescs.length == 0 && "Z".equals(c.returnDesc)) {
                                    resolved[0] = c.name;
                                    break;
                                }
                            }
                        }
                    }
                }
                return resolved[0] != null && resolved[1] != null;
            });
            hasOutbounds = resolved[0];
            paddingTopAnim = resolved[1];
        }

        if (drawOutbounds != null) {
            ctx.addMethod("ChatMessageCell", "drawOutboundsContent", drawOutbounds);
        }
        if (hasOutbounds != null) {
            ctx.addMethod("ChatMessageCell", "hasOutboundsContent", hasOutbounds);
        }
        if (paddingTopAnim != null) {
            ctx.addMethod("ChatMessageCell", "getPaddingTopAnimated", paddingTopAnim);
        }
    }

    private static DexScanner.MethodInfo findUniqueCanvasCaller(
            DexScanner scanner, String classDesc, String targetName, String[] targetParams) {
        DexScanner.MethodInfo found = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                    || !"Landroid/graphics/Canvas;".equals(m.paramDescs[0])) {
                continue;
            }
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    classDesc, m.name, m.paramDescs, classDesc)) {
                if (targetName.equals(ref.name) && java.util.Arrays.equals(targetParams, ref.paramDescs)) {
                    if (found != null) {
                        return null;
                    }
                    found = m;
                    break;
                }
            }
        }
        return found;
    }

    private static void resolveSummarizeButtonFields(
            MappingContext ctx,
            DexScanner scanner,
            String chatMsgCellDesc,
            String sideButtonVisible,
            String hideByQuickShare,
            String sideStartX,
            String sideStartY) {
        String drawSum = findInstanceFieldNamed(scanner, chatMsgCellDesc, "drawSummarizeButton", "Z");
        String sumX = findInstanceFieldNamed(scanner, chatMsgCellDesc, "summarizeButtonX", "F");
        String sumY = findInstanceFieldNamed(scanner, chatMsgCellDesc, "summarizeButtonY", "F");

        if ((drawSum == null || sumX == null || sumY == null) && sideButtonVisible != null) {
            // In ChatMessageCell#onTouchEvent:
            //   sideButtonVisible && drawSummarizeButton
            //   && x >= summarizeButtonX - dp(4) && x <= summarizeButtonX + dp(40)
            //   && y >= summarizeButtonY - dp(4) && y <= summarizeButtonY + dp(40)
            List<DexScanner.FieldInfo> touchReads = scanner.getReadInstanceFieldsInMethod(
                    chatMsgCellDesc, "onTouchEvent", new String[]{"Landroid/view/MotionEvent;"}, chatMsgCellDesc);
            for (int i = 0; i + 5 < touchReads.size(); i++) {
                DexScanner.FieldInfo r0 = touchReads.get(i);
                DexScanner.FieldInfo r1 = touchReads.get(i + 1);
                DexScanner.FieldInfo r2 = touchReads.get(i + 2);
                DexScanner.FieldInfo r3 = touchReads.get(i + 3);
                DexScanner.FieldInfo r4 = touchReads.get(i + 4);
                DexScanner.FieldInfo r5 = touchReads.get(i + 5);
                if (!"Z".equals(r0.typeDesc) || !sideButtonVisible.equals(r0.name)) continue;
                if (!"Z".equals(r1.typeDesc) || sideButtonVisible.equals(r1.name)
                        || r1.name.equals(hideByQuickShare)) {
                    continue;
                }
                if (!"F".equals(r2.typeDesc) || !"F".equals(r3.typeDesc) || !r2.name.equals(r3.name)) continue;
                if (!"F".equals(r4.typeDesc) || !"F".equals(r5.typeDesc) || !r4.name.equals(r5.name)) continue;
                if (r2.name.equals(r4.name)) continue;
                if (r2.name.equals(sideStartX) || r2.name.equals(sideStartY)
                        || r4.name.equals(sideStartX) || r4.name.equals(sideStartY)) {
                    continue;
                }
                if (drawSum == null) drawSum = r1.name;
                if (sumX == null) sumX = r2.name;
                if (sumY == null) sumY = r4.name;
                break;
            }
        }

        if (drawSum != null) {
            ctx.addField("ChatMessageCell", "drawSummarizeButton", drawSum);
        }
        if (sumX != null) {
            ctx.addField("ChatMessageCell", "summarizeButtonX", sumX);
        }
        if (sumY != null) {
            ctx.addField("ChatMessageCell", "summarizeButtonY", sumY);
        }
    }

    private static String findInstanceFieldNamedAnyType(
            DexScanner scanner, String classDesc, String name, String typeA, String typeB) {
        for (DexScanner.FieldInfo f : scanner.getFields(classDesc)) {
            if (!f.isStatic && name.equals(f.name)
                    && (typeA.equals(f.typeDesc) || typeB.equals(f.typeDesc))) {
                return f.name;
            }
        }
        return null;
    }

    private static String findInstanceFieldTypeDesc(DexScanner scanner, String classDesc, String fieldName) {
        for (DexScanner.FieldInfo f : scanner.getFields(classDesc)) {
            if (!f.isStatic && fieldName.equals(f.name)) {
                return f.typeDesc;
            }
        }
        return null;
    }

    private static String findUniqueReadBoolField(
            DexScanner scanner, String callerDesc, DexScanner.MethodInfo method, String targetDesc) {
        String unique = null;
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                callerDesc, method.name, method.paramDescs, targetDesc)) {
            if (!"Z".equals(rf.typeDesc)) continue;
            if (unique == null) {
                unique = rf.name;
            } else if (!unique.equals(rf.name)) {
                return null;
            }
        }
        return unique;
    }

    private static void resolveBackgroundDrawableBounds(
            MappingContext ctx, DexScanner scanner, String chatMsgCellDesc) {
        String bgLeft = null;
        String bgTop = null;
        String bgRight = null;
        String bgBottom = null;

        Map<String, DexScanner.MethodInfo> zeroArgInt = new LinkedHashMap<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
            if (m.isStatic || m.paramDescs.length != 0 || !"I".equals(m.returnDesc)) continue;
            zeroArgInt.put(m.name, m);
            if ("getBackgroundDrawableLeft".equals(m.name)) bgLeft = m.name;
            else if ("getBackgroundDrawableTop".equals(m.name)) bgTop = m.name;
            else if ("getBackgroundDrawableRight".equals(m.name)) bgRight = m.name;
            else if ("getBackgroundDrawableBottom".equals(m.name)) bgBottom = m.name;
        }

        if (bgLeft == null || bgTop == null || bgRight == null || bgBottom == null) {
            Map<String, List<String>> selfICalls = new HashMap<>();
            for (DexScanner.MethodInfo m : zeroArgInt.values()) {
                List<String> calls = new ArrayList<>();
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        chatMsgCellDesc, m.name, m.paramDescs, chatMsgCellDesc)) {
                    if ("I".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                        calls.add(ref.name);
                    }
                }
                selfICalls.put(m.name, calls);
            }

            if (bgRight == null || bgLeft == null) {
                String[] rl = findBackgroundRightLeftPair(zeroArgInt, selfICalls);
                if (rl != null) {
                    if (bgRight == null) bgRight = rl[0];
                    if (bgLeft == null) bgLeft = rl[1];
                }
            }
            if (bgBottom == null || bgTop == null) {
                String[] bt = findBackgroundBottomTopPair(zeroArgInt, selfICalls, bgLeft, bgRight, true);
                if (bt == null) {
                    bt = findBackgroundBottomTopPair(zeroArgInt, selfICalls, bgLeft, bgRight, false);
                }
                if (bt != null) {
                    if (bgBottom == null) bgBottom = bt[0];
                    if (bgTop == null) bgTop = bt[1];
                }
            }
        }

        if (bgLeft != null) ctx.addMethod("ChatMessageCell", "getBackgroundDrawableLeft", bgLeft);
        if (bgTop != null) ctx.addMethod("ChatMessageCell", "getBackgroundDrawableTop", bgTop);
        if (bgRight != null) ctx.addMethod("ChatMessageCell", "getBackgroundDrawableRight", bgRight);
        if (bgBottom != null) ctx.addMethod("ChatMessageCell", "getBackgroundDrawableBottom", bgBottom);
    }

    private static String[] findBackgroundRightLeftPair(
            Map<String, DexScanner.MethodInfo> zeroArgInt, Map<String, List<String>> selfICalls) {
        List<String[]> hits = new ArrayList<>();
        for (DexScanner.MethodInfo r : zeroArgInt.values()) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (String target : selfICalls.get(r.name)) {
                Integer prev = counts.get(target);
                counts.put(target, prev == null ? 1 : prev + 1);
            }
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (e.getValue() < 2) continue;
                DexScanner.MethodInfo l = zeroArgInt.get(e.getKey());
                if (l != null && l.getInsnsSize() > r.getInsnsSize()) {
                    hits.add(new String[]{r.name, l.name});
                }
            }
        }
        return hits.size() == 1 ? hits.get(0) : null;
    }

    private static String[] findBackgroundBottomTopPair(
            Map<String, DexScanner.MethodInfo> zeroArgInt,
            Map<String, List<String>> selfICalls,
            String bgLeft,
            String bgRight,
            boolean strictSizeBand) {
        List<String[]> hits = new ArrayList<>();
        for (DexScanner.MethodInfo b : zeroArgInt.values()) {
            if (b.name.equals(bgLeft) || b.name.equals(bgRight)) continue;
            int bInsns = b.getInsnsSize();
            if (strictSizeBand && (bInsns < 80 || bInsns > 160)) continue;
            List<String> calls = selfICalls.get(b.name);
            if (calls.size() != 1) continue;
            String target = calls.get(0);
            if (target.equals(bgLeft) || target.equals(bgRight)) continue;
            DexScanner.MethodInfo t = zeroArgInt.get(target);
            if (t == null || !selfICalls.get(t.name).isEmpty()) continue;
            int tInsns = t.getInsnsSize();
            if (strictSizeBand && tInsns < 30) continue;
            if (tInsns < bInsns) {
                hits.add(new String[]{b.name, t.name});
            }
        }
        return hits.size() == 1 ? hits.get(0) : null;
    }

    private static boolean isAppTypeDesc(String desc) {
        return desc != null && desc.startsWith("L")
                && !desc.startsWith("Ljava/") && !desc.startsWith("Landroid/");
    }

    private static String findInstanceFieldNamed(
            DexScanner scanner, String classDesc, String fieldName, String typeDesc) {
        for (DexScanner.FieldInfo f : scanner.getFields(classDesc)) {
            if (!f.isStatic && fieldName.equals(f.name) && typeDesc.equals(f.typeDesc)) {
                return f.name;
            }
        }
        return null;
    }

    private static String findSingleReadFloatField(
            DexScanner scanner, String classDesc, DexScanner.MethodInfo m) {
        String match = null;
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                classDesc, m.name, m.paramDescs, classDesc)) {
            if ("F".equals(rf.typeDesc)) {
                if (match != null && !match.equals(rf.name)) return null;
                match = rf.name;
            }
        }
        return match;
    }

    private static String findZeroArgFloatGetterForField(
            DexScanner scanner, String classDesc, String fieldName) {
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (m.isStatic || !"F".equals(m.returnDesc) || m.paramDescs.length != 0
                    || m.getInsnsSize() > 10) {
                continue;
            }
            if (fieldName.equals(findSingleReadFloatField(scanner, classDesc, m))) {
                return m.name;
            }
        }
        return null;
    }

    private static int countCellMethodsReadingField(
            DexScanner scanner, String classDesc, String fieldName, String typeDesc) {
        int count = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    classDesc, m.name, m.paramDescs, classDesc)) {
                if (fieldName.equals(rf.name) && typeDesc.equals(rf.typeDesc)) {
                    count++;
                    break;
                }
            }
        }
        return count;
    }

    private static boolean isFieldReadInTenArgMethod(
            DexScanner scanner, String classDesc, String fieldName, String typeDesc) {
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (!m.isStatic && m.paramDescs.length == 10) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        classDesc, m.name, m.paramDescs, classDesc)) {
                    if (fieldName.equals(rf.name) && typeDesc.equals(rf.typeDesc)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static void resolveChatMessageCellDelegate(
            MappingContext ctx, DexScanner scanner, String chatActDesc, String chatMsgCellDesc) {
        if (scanner == null || chatMsgCellDesc == null) return;
        for (int pass = 0; pass < 2; pass++) {
            if (chatActDesc == null) break;
            for (DexScanner.FieldInfo f : scanner.getFields(chatActDesc)) {
                if (f.isStatic || f.typeDesc.startsWith("[") || f.typeDesc.length() <= 2) continue;
                boolean pkgOk = pass == 0
                        ? (f.typeDesc.startsWith("Lorg/telegram/ui/")
                           && !f.typeDesc.startsWith("Lorg/telegram/ui/Cells/")
                           && !f.typeDesc.startsWith("Lorg/telegram/ui/Components/")
                           && !f.typeDesc.startsWith("Lorg/telegram/ui/ActionBar/"))
                        : (!f.typeDesc.startsWith("Ljava/") && !f.typeDesc.startsWith("Landroid/"));
                if (!pkgOk) continue;
                DexScanner.MethodInfo bestMethod = findConcreteDidPressImageMethod(
                        scanner.getMethods(f.typeDesc), chatMsgCellDesc);
                if (bestMethod != null) {
                    ctx.addClass(ClassNames.CHAT_MESSAGE_CELL_DELEGATE, f.typeDesc);
                    ctx.addMethod("ChatActivity$ChatMessageCellDelegate", "didPressImage", bestMethod.name);
                    return;
                }
            }
        }
        String[] best = resolveConcreteDelegateByScan(scanner, chatActDesc, chatMsgCellDesc, "Lorg/telegram/ui/");
        if (best == null) {
            best = resolveConcreteDelegateByScan(scanner, chatActDesc, chatMsgCellDesc, null);
        }
        if (best != null) {
            ctx.addClass(ClassNames.CHAT_MESSAGE_CELL_DELEGATE, best[0]);
            ctx.addMethod("ChatActivity$ChatMessageCellDelegate", "didPressImage", best[1]);
        }
    }

    private static String[] resolveConcreteDelegateByScan(
            DexScanner scanner, String chatActDesc, String chatMsgCellDesc, String pkgPrefix) {
        final String[] bestDesc = {null};
        final String[] bestMethod = {null};
        final int[] bestInsns = {0};
        scanner.findClassByPredicate(pkgPrefix, (desc, fields, methods) -> {
            if (chatActDesc != null) {
                boolean hasChatActField = false;
                for (DexScanner.FieldInfo f : fields) {
                    if (!f.isStatic && chatActDesc.equals(f.typeDesc)) {
                        hasChatActField = true;
                        break;
                    }
                }
                if (!hasChatActField) return false;
            }
            DexScanner.MethodInfo m = findConcreteDidPressImageMethod(methods, chatMsgCellDesc);
            if (m != null && m.getInsnsSize() > bestInsns[0]) {
                bestInsns[0] = m.getInsnsSize();
                bestDesc[0] = desc;
                bestMethod[0] = m.name;
            }
            return false;
        });
        return bestDesc[0] != null ? new String[]{bestDesc[0], bestMethod[0]} : null;
    }

    private static DexScanner.MethodInfo findConcreteDidPressImageMethod(
            List<DexScanner.MethodInfo> methods, String chatMsgCellDesc) {
        DexScanner.MethodInfo best = null;
        int bestSize = 0;
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || m.codeOff == 0 || !"V".equals(m.returnDesc)) continue;
            int insns = m.getInsnsSize();
            if (insns <= 500) continue;
            boolean sigMatches = (m.paramDescs.length == 4
                    && chatMsgCellDesc.equals(m.paramDescs[0]) && "F".equals(m.paramDescs[1])
                    && "F".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3]))
                    || (m.paramDescs.length == 3
                    && chatMsgCellDesc.equals(m.paramDescs[0]) && "F".equals(m.paramDescs[1])
                    && "F".equals(m.paramDescs[2]));
            if (sigMatches && insns > bestSize) {
                bestSize = insns;
                best = m;
            }
        }
        return best;
    }
}
