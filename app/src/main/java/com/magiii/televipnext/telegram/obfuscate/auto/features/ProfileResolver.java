package com.magiii.televipnext.telegram.obfuscate.auto.features;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.config.NativeFeatureRegistry;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetStorageResolver;

/**
 * Resolves ProfileActivity, SimpleTextView, Profile ID/DC row, and entity photo dc_id mappings.
 */
public final class ProfileResolver {

    private static final int NICEGRAM_ID_VIEW_TYPE = 100001;

    private ProfileResolver() {}

    public static void resolveProfileActivity(MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        DexScanner.ClassPredicate simpleTvPred = (desc, fields, methods) -> {
            boolean hasTextPaintField = false;
            for (DexScanner.FieldInfo f : fields) {
                if (!f.isStatic && "Landroid/text/TextPaint;".equals(f.typeDesc)) {
                    hasTextPaintField = true;
                    break;
                }
            }
            if (!hasTextPaintField) return false;
            boolean hasGetText = false, hasSetText1 = false, hasSetText2 = false, hasVoidInt = false;
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic) continue;
                if ("Ljava/lang/CharSequence;".equals(m.returnDesc) && m.paramDescs.length == 0) hasGetText = true;
                else if ("Z".equals(m.returnDesc) && m.paramDescs.length == 1 && "Ljava/lang/CharSequence;".equals(m.paramDescs[0])) hasSetText1 = true;
                else if ("Z".equals(m.returnDesc) && m.paramDescs.length == 2 && "Ljava/lang/CharSequence;".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) hasSetText2 = true;
                else if ("V".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) hasVoidInt = true;
            }
            return hasGetText && hasSetText1 && hasSetText2 && hasVoidInt;
        };
        String simpleTextViewDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/ActionBar/SimpleTextView;")
                ? "Lorg/telegram/ui/ActionBar/SimpleTextView;"
                : scanner.findClassByPredicate("Lorg/telegram/ui/ActionBar/", "Landroid/view/View;", simpleTvPred);
        if (simpleTextViewDesc == null) {
            simpleTextViewDesc = scanner.findClassByPredicate(null, "Landroid/view/View;", simpleTvPred);
        }

        if (simpleTextViewDesc != null) {
            ctx.addClass("org.telegram.ui.ActionBar.SimpleTextView", simpleTextViewDesc);
            String getTextM = null;
            String getPaintM = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(simpleTextViewDesc)) {
                if (m.isStatic) continue;
                if (getTextM == null && "getText".equals(m.name) && "Ljava/lang/CharSequence;".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    getTextM = m.name;
                }
                if ("Landroid/text/TextPaint;".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    if ("getTextPaint".equals(m.name)) {
                        getPaintM = m.name;
                    } else if (getPaintM == null || "getPaint".equals(m.name)) {
                        getPaintM = m.name;
                    }
                }
            }
            if (getTextM == null) {
                getTextM = scanner.findSingleMethod(simpleTextViewDesc, false, "Ljava/lang/CharSequence;");
            }
            ctx.addMethod("SimpleTextView", "getText", getTextM);
            ctx.addMethod("SimpleTextView", "setText",
                    scanner.findSingleMethod(simpleTextViewDesc, false, "Z", "Ljava/lang/CharSequence;"));
            if (getPaintM != null) {
                ctx.addMethod("SimpleTextView", "getTextPaint", getPaintM);
            }
        }

        String profileDesc = DexScanner.javaToDesc(ClassNames.PROFILE_ACTIVITY);
        List<DexScanner.MethodInfo> profileMethods = scanner.getMethods(profileDesc);
        String profCreateView = MappingContext.hasMethodNamed(scanner, profileDesc, "createView")
                ? "createView"
                : scanner.findSingleMethod(profileDesc, false, "Landroid/view/View;", "Landroid/content/Context;");
        if (profCreateView != null) {
            ctx.addMethod("ProfileActivity", "createView", profCreateView);
        }
        ctx.addField("ProfileActivity", "userInfo",
                scanner.findSingleField(profileDesc, false, ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER_FULL)));
        ctx.addField("ProfileActivity", "chatInfo",
                scanner.findSingleField(profileDesc, false, ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT_FULL)));

        DexScanner.MethodInfo bestUpdateData = null;
        for (DexScanner.MethodInfo m : profileMethods) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1 || !"Z".equals(m.paramDescs[0])) continue;
            if (m.readsFieldNamed("participants_count")) {
                if (bestUpdateData == null || m.getInsnsSize() > bestUpdateData.getInsnsSize()) {
                    bestUpdateData = m;
                }
            }
        }
        if (bestUpdateData == null && msgCtrlDesc != null) {
            String getUserM = ctx.methodMap.get("MessagesController#getUser");
            String getChatM = ctx.methodMap.get("MessagesController#getChat");
            if (getUserM != null && getChatM != null) {
                for (DexScanner.MethodInfo m : profileMethods) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                            || !"Z".equals(m.paramDescs[0]) || m.getInsnsSize() < 200) {
                        continue;
                    }
                    String uFld = scanner.findReadFieldBeforeCall(profileDesc, m.name, m.paramDescs, "J", msgCtrlDesc, getUserM);
                    String cFld = scanner.findReadFieldBeforeCall(profileDesc, m.name, m.paramDescs, "J", msgCtrlDesc, getChatM);
                    if (uFld != null && cFld != null) {
                        if (bestUpdateData == null || m.getInsnsSize() > bestUpdateData.getInsnsSize()) {
                            bestUpdateData = m;
                        }
                    }
                }
            }
        }
        if (bestUpdateData != null) {
            ctx.addMethod("ProfileActivity", "updateProfileData", bestUpdateData.name);
            if (msgCtrlDesc != null) {
                String getUserM = ctx.methodMap.get("MessagesController#getUser");
                if (getUserM != null) {
                    ctx.addField("ProfileActivity", "userId",
                            scanner.findReadFieldBeforeCall(profileDesc, bestUpdateData.name, new String[]{"Z"}, "J", msgCtrlDesc, getUserM));
                }
                String getChatM = ctx.methodMap.get("MessagesController#getChat");
                if (getChatM != null) {
                    ctx.addField("ProfileActivity", "chatId",
                            scanner.findReadFieldBeforeCall(profileDesc, bestUpdateData.name, new String[]{"Z"}, "J", msgCtrlDesc, getChatM));
                }
            }
        }

        if (simpleTextViewDesc != null) {
            List<DexScanner.FieldInfo> stvFields = new ArrayList<>();
            for (DexScanner.FieldInfo f : scanner.getFields(profileDesc)) {
                if (!f.isStatic && scanner.isSubclassOf(f.typeDesc, simpleTextViewDesc)) {
                    stvFields.add(f);
                }
            }
            String onlineField = null;
            String updateOnlineMethod = null;
            String needLayoutMethod = null;
            if (!stvFields.isEmpty()) {
                for (DexScanner.MethodInfo m : profileMethods) {
                    if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                    boolean okSig = m.paramDescs.length == 0
                            || (m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0]));
                    if (!okSig) continue;
                    int sz = m.getInsnsSize();
                    if (sz <= 0 || sz >= 150) continue;

                    List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(profileDesc, m.name, m.paramDescs, profileDesc);
                    DexScanner.FieldInfo matchedField = null;
                    for (DexScanner.FieldInfo rf : reads) {
                        for (DexScanner.FieldInfo sf : stvFields) {
                            if (sf.name.equals(rf.name)) {
                                matchedField = sf;
                                break;
                            }
                        }
                        if (matchedField != null) break;
                    }
                    if (matchedField == null) continue;

                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(profileDesc, m.name, m.paramDescs, null)) {
                        if ("Z".equals(mr.returnDesc) && mr.paramDescs.length == 2
                                && "Ljava/lang/CharSequence;".equals(mr.paramDescs[0]) && "Z".equals(mr.paramDescs[1])
                                && scanner.isSubclassOf(matchedField.typeDesc, mr.ownerDesc)) {
                            onlineField = matchedField.name;
                            updateOnlineMethod = m.name;
                            int bestNeedLayoutSize = 1000;
                            for (DexScanner.MethodRef mr2 : scanner.getCalledMethodsInMethod(profileDesc, m.name, m.paramDescs, profileDesc)) {
                                if ("V".equals(mr2.returnDesc) && mr2.paramDescs.length == 1 && "Z".equals(mr2.paramDescs[0])
                                        && !mr2.name.equals(m.name)) {
                                    for (DexScanner.MethodInfo pm : profileMethods) {
                                        if (!pm.isStatic && pm.name.equals(mr2.name)
                                                && "V".equals(pm.returnDesc) && pm.paramDescs.length == 1 && "Z".equals(pm.paramDescs[0])) {
                                            int pmSize = pm.getInsnsSize();
                                            if (pmSize > bestNeedLayoutSize) {
                                                bestNeedLayoutSize = pmSize;
                                                needLayoutMethod = pm.name;
                                            }
                                            break;
                                        }
                                    }
                                }
                            }
                            break;
                        }
                    }
                    if (onlineField != null) break;
                }
                if (onlineField != null) {
                    ctx.addField("ProfileActivity", "onlineTextView", onlineField);
                    ctx.addMethod("ProfileActivity", "updateOnlineTextView", updateOnlineMethod);
                    String statusTextField = resolveProfileStatusTextField(scanner, profileDesc, profileMethods, updateOnlineMethod);
                    if (statusTextField != null) {
                        ctx.addField("ProfileActivity", "profileStatusText", statusTextField);
                    }
                    String nameField = null;
                    for (DexScanner.FieldInfo sf : stvFields) {
                        if (!onlineField.equals(sf.name) && "nameTextView".equals(sf.name)) {
                            nameField = sf.name;
                            break;
                        }
                    }
                    if (nameField == null && bestUpdateData != null) {
                        for (DexScanner.FieldInfo sf : stvFields) {
                            if (!onlineField.equals(sf.name) && bestUpdateData.readsFieldNamed(sf.name)) {
                                nameField = sf.name;
                                break;
                            }
                        }
                    }
                    if (nameField == null) {
                        for (DexScanner.FieldInfo sf : stvFields) {
                            if (!onlineField.equals(sf.name)) {
                                nameField = sf.name;
                                break;
                            }
                        }
                    }
                    if (nameField != null) {
                        ctx.addField("ProfileActivity", "nameTextView", nameField);
                    }
                }
            }
            if (onlineField == null) {
                String arrDesc = "[" + simpleTextViewDesc;
                List<String> arrNames = new ArrayList<>();
                for (DexScanner.FieldInfo f : scanner.getFields(profileDesc)) {
                    if (!f.isStatic && arrDesc.equals(f.typeDesc)) {
                        arrNames.add(f.name);
                    }
                }
                for (DexScanner.MethodInfo m : profileMethods) {
                    if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                    boolean okSig = m.paramDescs.length == 0
                            || (m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0]));
                    if (!okSig) continue;
                    int sz = m.getInsnsSize();
                    if (sz <= 0 || sz >= 350) continue;

                    String matchedArr = null;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            profileDesc, m.name, m.paramDescs, profileDesc)) {
                        if (arrDesc.equals(rf.typeDesc)) {
                            matchedArr = rf.name;
                            break;
                        }
                    }
                    if (matchedArr == null) continue;
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(profileDesc, m.name, m.paramDescs, null)) {
                        boolean isSetText = "Z".equals(mr.returnDesc)
                                && ((mr.paramDescs.length == 2
                                        && "Ljava/lang/CharSequence;".equals(mr.paramDescs[0])
                                        && "Z".equals(mr.paramDescs[1]))
                                    || (mr.paramDescs.length == 1
                                        && "Ljava/lang/CharSequence;".equals(mr.paramDescs[0])))
                                && scanner.isSubclassOf(simpleTextViewDesc, mr.ownerDesc);
                        if (isSetText) {
                            onlineField = matchedArr;
                            updateOnlineMethod = m.name;
                            break;
                        }
                    }
                    if (updateOnlineMethod != null) {
                        ctx.addMethod("ProfileActivity", "updateOnlineTextView", updateOnlineMethod);
                        break;
                    }
                }
                if (updateOnlineMethod == null && MappingContext.hasMethodNamed(scanner, profileDesc, "updateOnlineText")) {
                    ctx.addMethod("ProfileActivity", "updateOnlineTextView", "updateOnlineText");
                }
                String resolvedOnlineArr = arrNames.contains("onlineTextView") ? "onlineTextView" : onlineField;
                String resolvedNameArr = null;
                if (arrNames.contains("nameTextView")) {
                    resolvedNameArr = "nameTextView";
                } else if (resolvedOnlineArr != null) {
                    if (arrNames.size() == 2) {
                        resolvedNameArr = resolvedOnlineArr.equals(arrNames.get(0)) ? arrNames.get(1) : arrNames.get(0);
                    } else if (bestUpdateData != null) {
                        for (String cand : arrNames) {
                            if (!resolvedOnlineArr.equals(cand) && bestUpdateData.readsFieldNamed(cand)) {
                                resolvedNameArr = cand;
                                break;
                            }
                        }
                    }
                }
                // Classic / Forkgram fallback: nameTextView[] is uniquely the SimpleTextView[] queried for
                // right-drawable badge coordinates (getRightDrawableX / getRightDrawableWidth).
                if (resolvedNameArr == null && arrNames.size() >= 2) {
                    for (DexScanner.MethodInfo m : profileMethods) {
                        if (m.codeOff == 0 || m.isStatic) continue;
                        boolean callsRightDrawable = false;
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                profileDesc, m.name, m.paramDescs, simpleTextViewDesc)) {
                            if ("getRightDrawableX".equals(mr.name) || "getRightDrawableWidth".equals(mr.name)) {
                                callsRightDrawable = true;
                                break;
                            }
                        }
                        if (!callsRightDrawable) continue;
                        Set<String> readArrs = new HashSet<>();
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                profileDesc, m.name, m.paramDescs, profileDesc)) {
                            if (arrDesc.equals(rf.typeDesc)) {
                                readArrs.add(rf.name);
                            }
                        }
                        if (readArrs.size() == 1) {
                            resolvedNameArr = readArrs.iterator().next();
                            break;
                        }
                    }
                }
                if (resolvedOnlineArr == null && resolvedNameArr != null && arrNames.size() == 2) {
                    resolvedOnlineArr = resolvedNameArr.equals(arrNames.get(0)) ? arrNames.get(1) : arrNames.get(0);
                }
                if (resolvedOnlineArr != null) {
                    ctx.addField("ProfileActivity", "onlineTextView", resolvedOnlineArr);
                }
                if (resolvedNameArr != null) {
                    ctx.addField("ProfileActivity", "nameTextView", resolvedNameArr);
                }
            }
            if (needLayoutMethod == null && bestUpdateData != null) {
                int bestSize = 1000;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(profileDesc, bestUpdateData.name, new String[]{"Z"}, profileDesc)) {
                    if ("V".equals(mr.returnDesc) && mr.paramDescs.length == 1 && "Z".equals(mr.paramDescs[0])) {
                        for (DexScanner.MethodInfo pm : profileMethods) {
                            if (!pm.isStatic && pm.name.equals(mr.name) && pm.paramDescs.length == 1 && "Z".equals(pm.paramDescs[0])) {
                                int sz = pm.getInsnsSize();
                                if (sz > bestSize) {
                                    bestSize = sz;
                                    needLayoutMethod = pm.name;
                                }
                                break;
                            }
                        }
                    }
                }
            }
            if (needLayoutMethod == null && MappingContext.hasMethodNamed(scanner, profileDesc, "needLayout")) {
                needLayoutMethod = "needLayout";
            }
            if (needLayoutMethod != null) {
                ctx.addMethod("ProfileActivity", "needLayout", needLayoutMethod);
            }
        }

        // Resolve ProfileActivity#getHeaderOnlyExtraHeight() -> ()I containing dp(168f) & dp(152f)
        int c168 = Float.floatToIntBits(168f);
        int c152 = Float.floatToIntBits(152f);
        for (DexScanner.MethodInfo m : profileMethods) {
            if (!m.isStatic && m.paramDescs.length == 0 && "I".equals(m.returnDesc)
                    && m.getInsnsSize() >= 5 && m.getInsnsSize() <= 45
                    && m.containsConstInt(c168) && m.containsConstInt(c152)) {
                ctx.addMethod("ProfileActivity", "getHeaderOnlyExtraHeight", m.name);
                break;
            }
        }
    }

    /**
     * Resolves ProfileActivity row-management fields, ProfileActivity$ListAdapter,
     * TextDetailCell, and User/Chat photo dc_id fields for the Profile ID & DC card row.
     */
    public static void resolveProfileIdDc(MappingContext ctx, DexScanner scanner) {
        String profileDesc = DexScanner.javaToDesc(ClassNames.PROFILE_ACTIVITY);
        resolveProfileRowTargets(ctx, scanner, profileDesc);
        resolveTextDetailCellFallback(ctx, scanner);

        // 5. Resolve photo + dc_id on User / UserProfilePhoto and Chat / ChatPhoto
        resolveEntityPhotoDc(ctx, scanner, ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER), "TLRPC$User",
                ClassNames.TLRPC_USER_PROFILE_PHOTO, "TLRPC$UserProfilePhoto");
        String chatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT);
        resolveEntityPhotoDc(ctx, scanner, chatDesc, "TLRPC$Chat",
                ClassNames.TLRPC_CHAT_PHOTO, "TLRPC$ChatPhoto");
        TgnetStorageResolver.resolveChatTitleAndDate(ctx, scanner, chatDesc);
    }

    private static void resolveProfileRowTargets(MappingContext ctx, DexScanner scanner, String profileDesc) {

        // 1. Resolve ProfileActivity#updateRowsIds once (stories anchor first, else max unique int field writes)
        String updRows = ctx.methodMap.get("ProfileActivity#updateRowsIds");
        if (updRows == null) {
            List<DexScanner.MethodInfo> methods = scanner.getMethods(profileDesc);
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                        && m.readsFieldNamed("common_chats_count")
                        && m.readsFieldNamed("stories_pinned_available")) {
                    updRows = m.name;
                    break;
                }
            }
            if (updRows == null) {
                int bestWrites = 59;
                for (DexScanner.MethodInfo m : methods) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0 || m.getInsnsSize() <= 300) {
                        continue;
                    }
                    Set<String> intFields = new HashSet<>();
                    for (DexScanner.FieldInfo fi : scanner.getWrittenFieldsInMethod(profileDesc, m.name, new String[0], profileDesc)) {
                        if ("I".equals(fi.typeDesc)) {
                            intFields.add(fi.name);
                        }
                    }
                    if (intFields.size() > bestWrites) {
                        bestWrites = intFields.size();
                        updRows = m.name;
                    }
                }
            }
            if (updRows != null) {
                ctx.addMethod("ProfileActivity", "updateRowsIds", updRows);
            }
        }
        if (updRows == null) return;

        // 1b. Resolve ProfileActivity#updateListAnimated(Z,Z) or (Z) for smooth DiffUtil section updates
        if (!ctx.methodMap.containsKey("ProfileActivity#updateListAnimated")) {
            String updAnim = null;
            if (MappingContext.hasMethodNamed(scanner, profileDesc, "updateListAnimated")) {
                updAnim = "updateListAnimated";
            } else {
                String fallbackSingle = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(profileDesc)) {
                    if (m.codeOff == 0 || m.isStatic || !"V".equals(m.returnDesc)) continue;
                    boolean isTwoBool = m.paramDescs.length == 2
                            && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1]);
                    boolean isOneBool = m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0]);
                    if (!isTwoBool && !isOneBool) continue;
                    boolean callsUpdRows = false;
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            profileDesc, m.name, m.paramDescs, profileDesc)) {
                        if (updRows.equals(mr.name) && mr.paramDescs.length == 0) {
                            callsUpdRows = true;
                            break;
                        }
                    }
                    if (!callsUpdRows) continue;
                    if (isTwoBool) {
                        updAnim = m.name;
                        break;
                    } else if (fallbackSingle == null) {
                        fallbackSingle = m.name;
                    }
                }
                if (updAnim == null) {
                    updAnim = fallbackSingle;
                }
            }
            if (updAnim != null) {
                ctx.addMethod("ProfileActivity", "updateListAnimated", updAnim);
            }
        }

        // 2. Resolve ProfileActivity#rowCount (most frequently incremented int field in updateRowsIds) & rowFields
        Map<String, Integer> writeCounts = new HashMap<>();
        List<DexScanner.FieldInfo> writtenInUpd = scanner.getWrittenFieldsInMethod(profileDesc, updRows, new String[0], profileDesc);
        for (DexScanner.FieldInfo fi : writtenInUpd) {
            if ("I".equals(fi.typeDesc)) {
                writeCounts.put(fi.name, writeCounts.getOrDefault(fi.name, 0) + 1);
            }
        }
        String rowCountField = null;
        int maxCount = 0;
        for (Map.Entry<String, Integer> e : writeCounts.entrySet()) {
            if (e.getValue() > maxCount) {
                maxCount = e.getValue();
                rowCountField = e.getKey();
            }
        }
        if (rowCountField == null || maxCount < 20) return;
        ctx.addField("ProfileActivity", "rowCount", rowCountField);

        Set<String> rowFieldSet = new LinkedHashSet<>(writeCounts.keySet());
        rowFieldSet.remove(rowCountField);
        if (!rowFieldSet.isEmpty()) {
            ctx.addField("ProfileActivity", "rowFields", String.join(",", rowFieldSet));
        }

        // 3. Resolve ProfileActivity$ListAdapter and its holding field on ProfileActivity
        String laDesc = null;
        String laFieldOnProfile = null;
        for (DexScanner.FieldInfo f : scanner.getFields(profileDesc)) {
            if (f.isStatic || f.typeDesc.startsWith("[") || f.typeDesc.length() <= 2) continue;
            if (hasProfileListAdapterShape(scanner, f.typeDesc, profileDesc, rowCountField)) {
                laDesc = f.typeDesc;
                laFieldOnProfile = f.name;
                break;
            }
        }
        if (laDesc == null) return;

        ctx.addClass(ClassNames.PROFILE_LIST_ADAPTER, laDesc);
        if (laFieldOnProfile != null) {
            ctx.addField("ProfileActivity", "listAdapter", laFieldOnProfile);
        }

        resolveProfileDiffCallback(ctx, scanner, profileDesc);

        // Resolve outer ProfileActivity reference field(s) on ListAdapter
        String outerField = scanner.findSingleField(laDesc, false, profileDesc);
        if (outerField == null) {
            for (DexScanner.FieldInfo lf : scanner.getFields(laDesc)) {
                if (!lf.isStatic && "Ljava/lang/Object;".equals(lf.typeDesc)) {
                    outerField = outerField == null ? lf.name : outerField + "," + lf.name;
                }
            }
        }
        if (outerField != null) {
            ctx.addField("ProfileActivity$ListAdapter", "this$0", outerField);
        }

        // 4. Resolve ListAdapter methods + TextDetailCell
        DexScanner.MethodInfo getTypeCandidate = null;
        String mIsEnabled = null;
        DexScanner.MethodInfo bindCandidate = null;
        String tdcDesc = null;
        String tdcSetTV = null;

        for (DexScanner.MethodInfo m : scanner.getMethods(laDesc)) {
            if (m.isStatic) continue;
            if ("I".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0]) && m.getInsnsSize() > 50) {
                if (getTypeCandidate == null || "getItemViewType".equals(m.name)) {
                    getTypeCandidate = m;
                }
            } else if ("Z".equals(m.returnDesc) && m.paramDescs.length == 1
                    && m.paramDescs[0].startsWith("L") && m.getInsnsSize() > 20) {
                if (mIsEnabled == null || "isEnabled".equals(m.name)) {
                    mIsEnabled = m.name;
                }
            } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 2
                    && m.paramDescs[0].startsWith("L") && "I".equals(m.paramDescs[1]) && m.getInsnsSize() > 300) {
                // Check if this method calls TextDetailCell#setTextAndValue
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(laDesc, m.name, m.paramDescs, null)) {
                    if ("V".equals(mr.returnDesc) && mr.paramDescs.length == 3
                            && "Ljava/lang/CharSequence;".equals(mr.paramDescs[0])
                            && "Ljava/lang/CharSequence;".equals(mr.paramDescs[1])
                            && "Z".equals(mr.paramDescs[2])
                            && isTextDetailCell(scanner, mr.ownerDesc)) {
                        tdcDesc = mr.ownerDesc;
                        tdcSetTV = mr.name;
                        bindCandidate = m;
                        break;
                    }
                }
                if (bindCandidate == null) {
                    bindCandidate = m;
                }
            }
        }

        if (getTypeCandidate != null) ctx.addMethod("ProfileActivity$ListAdapter", "getItemViewType", getTypeCandidate.name);
        if (mIsEnabled != null) ctx.addMethod("ProfileActivity$ListAdapter", "isEnabled", mIsEnabled);
        if (bindCandidate != null) ctx.addMethod("ProfileActivity$ListAdapter", "onBindViewHolder", bindCandidate.name);

        Map<String, String> syntheticRowGetters = null;
        String phoneRowField = null;
        if (rowFieldSet.contains("phoneRow")) {
            phoneRowField = "phoneRow";
        } else if (bindCandidate != null) {
            syntheticRowGetters = buildSyntheticRowGetters(scanner, profileDesc, rowFieldSet);
            phoneRowField = scanner.findReadRowFieldBeforeString(
                    laDesc, bindCandidate.name, bindCandidate.paramDescs,
                    profileDesc, rowFieldSet, syntheticRowGetters, "888\\d{8}");
        }
        if (phoneRowField != null) {
            ctx.addField("ProfileActivity", "phoneRow", phoneRowField);
        }

        if (tdcDesc != null) {
            resolveTextDetailCellDetails(ctx, scanner, tdcDesc, tdcSetTV);
        }

        // 6. Resolve automatic (non-toggleable) native ID/DC targets only
        //    (toggleable clients are delegated via NativeFeatureRegistry + Experimental mode)
        resolveAutomaticNativeIdDc(
                ctx, scanner, profileDesc, laDesc, rowFieldSet,
                bindCandidate, getTypeCandidate, syntheticRowGetters);
    }

    private static void resolveTextDetailCellFallback(MappingContext ctx, DexScanner scanner) {
        if (ctx.classMap.containsKey(ClassNames.TEXT_DETAIL_CELL)) {
            return;
        }
        String rawTdc = "Lorg/telegram/ui/Cells/TextDetailCell;";
        if (!MappingContext.hasClass(scanner, rawTdc)) {
            return;
        }
        String setTv = MappingContext.hasMethodNamed(scanner, rawTdc, "setTextAndValue")
                ? "setTextAndValue"
                : scanner.findSingleMethod(rawTdc, false, "V",
                        "Ljava/lang/CharSequence;", "Ljava/lang/CharSequence;", "Z");
        resolveTextDetailCellDetails(ctx, scanner, rawTdc, setTv);
    }

    private static void resolveTextDetailCellDetails(
            MappingContext ctx, DexScanner scanner, String tdcDesc, String tdcSetTV) {
        ctx.addClass(ClassNames.TEXT_DETAIL_CELL, tdcDesc);
        if (tdcSetTV != null) {
            ctx.addMethod("TextDetailCell", "setTextAndValue", tdcSetTV);
        }
        String imageViewField = scanner.findSingleField(tdcDesc, false, "Landroid/widget/ImageView;");
        if (imageViewField != null) {
            ctx.addField("TextDetailCell", "imageView", imageViewField);
        }
        String mSetImg1 = null;
        String mSetImg2 = null;
        String mSetImgClick = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(tdcDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length == 1 && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[0])) {
                if (mSetImg1 == null || "setImage".equals(m.name)) mSetImg1 = m.name;
            } else if (m.paramDescs.length == 2 && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[0])
                    && ("Ljava/lang/CharSequence;".equals(m.paramDescs[1]) || "Ljava/lang/String;".equals(m.paramDescs[1]))) {
                if (mSetImg2 == null || "setImage".equals(m.name)) mSetImg2 = m.name;
            } else if (m.paramDescs.length == 1 && "Landroid/view/View$OnClickListener;".equals(m.paramDescs[0])
                    && !"setOnClickListener".equals(m.name)) {
                if (mSetImgClick == null || "setImageClickListener".equals(m.name)) mSetImgClick = m.name;
            }
        }
        if (mSetImg1 != null) ctx.addMethod("TextDetailCell", "setImage1", mSetImg1);
        if (mSetImg2 != null) ctx.addMethod("TextDetailCell", "setImage2", mSetImg2);
        if (mSetImgClick != null) ctx.addMethod("TextDetailCell", "setImageClickListener", mSetImgClick);
    }

    private static void resolveAutomaticNativeIdDc(
            MappingContext ctx,
            DexScanner scanner,
            String profileDesc,
            String laDesc,
            Set<String> rowFieldSet,
            DexScanner.MethodInfo bindCandidate,
            DexScanner.MethodInfo getTypeCandidate,
            Map<String, String> syntheticRowGetters) {
        ClientManager.Client current = ClientManager.getCurrent();
        if (current != null
                && (current.isOfficial() || NativeFeatureRegistry.resolve(current, Keys.ShowUserID) != null)) {
            return;
        }
        String nativeIdRow = null;
        if (rowFieldSet.contains("idRow")) {
            nativeIdRow = "idRow";
        } else if (rowFieldSet.contains("tuIdRow")) {
            nativeIdRow = "tuIdRow";
        }
        // Forkgram family & Mercurygram: obfuscated TextDetailCell row bound with literal subtitle "ID"
        if (nativeIdRow == null && bindCandidate != null
                && (current == null || ClientManager.isForkgramFamily(current)
                || current == ClientManager.Client.Mercurygram)) {
            if (syntheticRowGetters == null) {
                syntheticRowGetters = buildSyntheticRowGetters(scanner, profileDesc, rowFieldSet);
            }
            nativeIdRow = scanner.findReadRowFieldBeforeString(
                    laDesc, bindCandidate.name, bindCandidate.paramDescs,
                    profileDesc, rowFieldSet, syntheticRowGetters, "ID");
        }
        // Nicegram: obfuscated Compose GodsEye ID cell with fixed viewType 100001 (0x186a1)
        if (nativeIdRow == null && getTypeCandidate != null
                && (current == null || current == ClientManager.Client.Nicegram)
                && getTypeCandidate.containsConstInt(NICEGRAM_ID_VIEW_TYPE)) {
            if (syntheticRowGetters == null) {
                syntheticRowGetters = buildSyntheticRowGetters(scanner, profileDesc, rowFieldSet);
            }
            nativeIdRow = scanner.findReadRowFieldBeforeIntConst(
                    laDesc, getTypeCandidate.name, getTypeCandidate.paramDescs,
                    profileDesc, rowFieldSet, syntheticRowGetters, NICEGRAM_ID_VIEW_TYPE);
        }
        if (nativeIdRow != null) {
            ctx.addField("ProfileActivity", "nativeIdRow", nativeIdRow);
        }
        if (rowFieldSet.contains("tuDCRow")) {
            ctx.addField("ProfileActivity", "nativeDcRow", "tuDCRow");
        }
        if (current == null || current == ClientManager.Client.Telegraph) {
            resolveTelegraphInlineDc(ctx, scanner, profileDesc);
        }
        if (current == null || current == ClientManager.Client.Nullgram) {
            resolveNullgramInlineId(ctx, scanner, profileDesc);
        }
    }

    private static Map<String, String> buildSyntheticRowGetters(
            DexScanner scanner, String profileDesc, Set<String> rowFieldSet) {
        Map<String, String> syntheticRowGetters = new HashMap<>();
        for (DexScanner.MethodInfo pm : scanner.getMethods(profileDesc)) {
            if (pm.isStatic && "I".equals(pm.returnDesc) && pm.paramDescs.length == 1
                    && profileDesc.equals(pm.paramDescs[0]) && pm.getInsnsSize() <= 6) {
                List<DexScanner.FieldInfo> rf = scanner.getReadInstanceFieldsInMethod(
                        profileDesc, pm.name, pm.paramDescs, profileDesc);
                if (rf.size() == 1 && "I".equals(rf.get(0).typeDesc)
                        && rowFieldSet.contains(rf.get(0).name)) {
                    syntheticRowGetters.put(pm.name, rf.get(0).name);
                }
            }
        }
        return syntheticRowGetters;
    }

    private static void resolveTelegraphInlineDc(MappingContext ctx, DexScanner scanner, String profileDesc) {
        for (DexScanner.MethodInfo m : scanner.getMethods(profileDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length == 0 && m.usesString("DC: ") && !m.usesString(", DC: ")) {
                String dcViewField = null;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        profileDesc, m.name, m.paramDescs, profileDesc)) {
                    if (!rf.typeDesc.startsWith("L") || rf.typeDesc.startsWith("Ljava/")) continue;
                    if ("Lorg/telegram/ui/ActionBar/SimpleTextView;".equals(rf.typeDesc)
                            || ("Landroid/view/View;".equals(scanner.getSuperClass(rf.typeDesc))
                            && hasCharSeqGetterAndSetter(scanner, rf.typeDesc))) {
                        dcViewField = rf.name;
                        break;
                    }
                }
                if (dcViewField != null) {
                    ctx.addMethod("ProfileActivity", "telegraphDcUpdate", m.name);
                    ctx.addField("ProfileActivity", "telegraphDcView", dcViewField);
                    return;
                }
            }
        }
    }

    private static void resolveNullgramInlineId(MappingContext ctx, DexScanner scanner, String profileDesc) {
        for (DexScanner.MethodInfo m : scanner.getMethods(profileDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length != 2
                    || !"Z".equals(m.paramDescs[0])
                    || !"Z".equals(m.paramDescs[1])) {
                continue;
            }
            if (!m.usesString("ID: ") || !m.usesString(", DC: ")) continue;
            String idViewField = null;
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    profileDesc, m.name, m.paramDescs, profileDesc)) {
                if (isAndroidViewDesc(scanner, rf.typeDesc)) {
                    idViewField = rf.name;
                    break;
                }
            }
            if (idViewField != null) {
                ctx.addMethod("ProfileActivity", "nullgramIdUpdate", m.name);
                ctx.addField("ProfileActivity", "nullgramIdView", idViewField);
                return;
            }
        }
    }

    private static boolean isAndroidViewDesc(DexScanner scanner, String typeDesc) {
        if (typeDesc == null || !typeDesc.startsWith("L") || typeDesc.startsWith("Ljava/")) return false;
        String cur = typeDesc;
        for (int hop = 0; hop < 8 && cur != null; hop++) {
            if ("Landroid/view/View;".equals(cur)
                    || "Landroid/view/ViewGroup;".equals(cur)
                    || "Landroid/widget/FrameLayout;".equals(cur)
                    || "Landroid/widget/ViewAnimator;".equals(cur)
                    || "Landroid/widget/ViewSwitcher;".equals(cur)
                    || "Landroid/widget/TextView;".equals(cur)) {
                return true;
            }
            cur = scanner.getSuperClass(cur);
        }
        return false;
    }

    public static boolean hasCharSeqGetterAndSetter(DexScanner scanner, String clsDesc) {
        boolean hasGetter = false;
        boolean hasSetter = false;
        for (DexScanner.MethodInfo vm : scanner.getMethods(clsDesc)) {
            if (vm.isStatic) continue;
            if (!hasGetter && "Ljava/lang/CharSequence;".equals(vm.returnDesc) && vm.paramDescs.length == 0) {
                hasGetter = true;
            }
            if (!hasSetter && ("V".equals(vm.returnDesc) || "Z".equals(vm.returnDesc))
                    && vm.paramDescs.length == 1 && "Ljava/lang/CharSequence;".equals(vm.paramDescs[0])) {
                hasSetter = true;
            }
            if (hasGetter && hasSetter) return true;
        }
        return false;
    }

    public static void resolveEntityPhotoDc(MappingContext ctx, DexScanner scanner, String entityDesc, String entityKey,
                                      String photoClassName, String photoKey) {
        String stdPhotoDesc = DexScanner.javaToDesc(photoClassName);
        String photoField = null;
        String resolvedPhotoDesc = null;

        if (entityDesc != null) {
            for (DexScanner.FieldInfo f : scanner.getFields(entityDesc)) {
                if (f.isStatic) continue;
                if ("photo".equals(f.name) || stdPhotoDesc.equals(f.typeDesc)) {
                    photoField = f.name;
                    resolvedPhotoDesc = f.typeDesc;
                    break;
                }
            }
            // R8 fallback: field whose struct contains two reference FileLocation-like fields + BitmapDrawable (UserProfilePhoto)
            if (photoField == null) {
                for (DexScanner.FieldInfo f : scanner.getFields(entityDesc)) {
                    if (f.isStatic || !f.typeDesc.startsWith("L")) continue;
                    boolean hasBitmapDrawable = false;
                    int byteArr = 0, ints = 0;
                    for (DexScanner.FieldInfo sf : scanner.getFields(f.typeDesc)) {
                        if ("Landroid/graphics/drawable/BitmapDrawable;".equals(sf.typeDesc)) hasBitmapDrawable = true;
                        else if ("[B".equals(sf.typeDesc)) byteArr++;
                        else if ("I".equals(sf.typeDesc)) ints++;
                    }
                    if (hasBitmapDrawable && byteArr >= 1 && ints == 2) {
                        photoField = f.name;
                        resolvedPhotoDesc = f.typeDesc;
                        break;
                    }
                }
            }
        }
        if (photoField != null) {
            ctx.addField(entityKey, "photo", photoField);
        }
        if (resolvedPhotoDesc != null) {
            ctx.addClass(photoClassName, resolvedPhotoDesc);
            String dcField = resolveDcIdField(scanner, resolvedPhotoDesc);
            if (dcField != null) {
                ctx.addField(photoKey, "dc_id", dcField);
            }
        }
    }

    public static String resolveDcIdField(DexScanner scanner, String photoDesc) {
        if (MappingContext.hasFieldNamed(scanner, photoDesc, "dc_id")) {
            return "dc_id";
        }
        // In UserProfilePhoto/ChatPhoto, subclass readParams writes `flags` then `dc_id` (both I).
        String fPhotoDesc = photoDesc;
        String found = null;
        for (DexScanner.FieldInfo f : scanner.getFields(photoDesc)) {
            if (!f.isStatic && "I".equals(f.typeDesc) && !"flags".equals(f.name)) {
                found = f.name;
            }
        }
        final String[] subDc = {null};
        scanner.findClassByPredicate(null, fPhotoDesc, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length < 2) continue;
                List<DexScanner.FieldInfo> writes = scanner.getWrittenFieldsInMethod(desc, m.name, m.paramDescs, fPhotoDesc);
                List<String> intWrites = new ArrayList<>();
                for (DexScanner.FieldInfo w : writes) {
                    if ("I".equals(w.typeDesc)) intWrites.add(w.name);
                }
                if (intWrites.size() >= 2 && !intWrites.get(0).equals(intWrites.get(intWrites.size() - 1))) {
                    subDc[0] = intWrites.get(intWrites.size() - 1);
                    return true;
                }
            }
            return false;
        });
        return subDc[0] != null ? subDc[0] : found;
    }

    /**
     * Resolves {@code ProfileActivity$DiffCallback} and its {@code fillPositions(SparseIntArray)}
     * method so injected rows can register stable DiffUtil IDs and avoid remove/insert flicker.
     */
    private static void resolveProfileDiffCallback(MappingContext ctx, DexScanner scanner, String profileDesc) {
        final String[] fillMethod = new String[1];
        String diffDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            String superDesc = scanner.getSuperClass(desc);
            if (superDesc == null || "Ljava/lang/Object;".equals(superDesc)) return false;
            boolean hasProfField = false;
            int sparseCount = 0;
            for (DexScanner.FieldInfo f : fields) {
                if (!f.isStatic && profileDesc.equals(f.typeDesc)) hasProfField = true;
                if (!f.isStatic && "Landroid/util/SparseIntArray;".equals(f.typeDesc)) sparseCount++;
            }
            if (!hasProfField || sparseCount < 2) return false;
            String candidateFill = null;
            boolean hasIIZ = false;
            boolean hasI = false;
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic) continue;
                if ("V".equals(m.returnDesc) && m.paramDescs.length == 1
                        && "Landroid/util/SparseIntArray;".equals(m.paramDescs[0])
                        && m.getInsnsSize() > 50) {
                    candidateFill = m.name;
                } else if ("Z".equals(m.returnDesc) && m.paramDescs.length == 2
                        && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])) {
                    hasIIZ = true;
                } else if ("I".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    hasI = true;
                }
            }
            if (candidateFill != null && hasIIZ && hasI) {
                fillMethod[0] = candidateFill;
                return true;
            }
            return false;
        });
        if (diffDesc == null || fillMethod[0] == null) return;
        ctx.addClass(ClassNames.PROFILE_DIFF_CALLBACK, diffDesc);
        ctx.addMethod("ProfileActivity$DiffCallback", "fillPositions", fillMethod[0]);
        String outerField = scanner.findSingleField(diffDesc, false, profileDesc);
        if (outerField == null) {
            for (DexScanner.FieldInfo f : scanner.getFields(diffDesc)) {
                if (!f.isStatic && profileDesc.equals(f.typeDesc)) {
                    outerField = f.name;
                    break;
                }
            }
        }
        if (outerField != null) {
            ctx.addField("ProfileActivity$DiffCallback", "this$0", outerField);
        }
    }

    public static boolean hasProfileListAdapterShape(DexScanner scanner, String clsDesc, String paDesc, String rowCountFld) {
        boolean readsRowCount = false;
        boolean hasGetType = false;
        boolean hasBind = false;
        for (DexScanner.MethodInfo m : scanner.getMethods(clsDesc)) {
            if (m.isStatic) continue;
            if (!readsRowCount && "I".equals(m.returnDesc) && m.paramDescs.length == 0 && m.getInsnsSize() <= 100) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(clsDesc, m.name, new String[0], paDesc)) {
                    if (rowCountFld.equals(rf.name)) {
                        readsRowCount = true;
                        break;
                    }
                }
                if (!readsRowCount) {
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(clsDesc, m.name, new String[0], paDesc)) {
                        if ("I".equals(mr.returnDesc) && mr.paramDescs.length == 1 && paDesc.equals(mr.paramDescs[0])) {
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(paDesc, mr.name, mr.paramDescs, paDesc)) {
                                if (rowCountFld.equals(rf.name)) {
                                    readsRowCount = true;
                                    break;
                                }
                            }
                        }
                        if (readsRowCount) break;
                    }
                }
            } else if ("I".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0]) && m.getInsnsSize() > 50) {
                hasGetType = true;
            } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 2 && m.paramDescs[0].startsWith("L") && "I".equals(m.paramDescs[1]) && m.getInsnsSize() > 300) {
                hasBind = true;
            }
        }
        return readsRowCount && hasGetType && hasBind;
    }

    public static boolean isTextDetailCell(DexScanner scanner, String desc) {
        if ("Lorg/telegram/ui/Cells/TextDetailCell;".equals(desc)) return true;
        boolean hasImgView = false;
        for (DexScanner.FieldInfo fi : scanner.getFields(desc)) {
            if ("Landroid/widget/ImageView;".equals(fi.typeDesc)) {
                hasImgView = true;
                break;
            }
        }
        if (!hasImgView) return false;
        for (DexScanner.MethodInfo m : scanner.getMethods(desc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if ((m.paramDescs.length == 1 && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[0]))
                    || (m.paramDescs.length == 2 && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[0])
                        && ("Ljava/lang/CharSequence;".equals(m.paramDescs[1])
                            || "Ljava/lang/String;".equals(m.paramDescs[1])))) {
                return true;
            }
        }
        return false;
    }

    private static String resolveProfileStatusTextField(
            DexScanner scanner,
            String profileDesc,
            List<DexScanner.MethodInfo> profileMethods,
            String updateOnlineMethod) {
        if (MappingContext.hasFieldNamed(scanner, profileDesc, "profileStatusText")) {
            return "profileStatusText";
        }
        if (updateOnlineMethod == null) return null;
        String lastCharSeqField = null;
        for (DexScanner.MethodInfo m : profileMethods) {
            if (m.isStatic || !updateOnlineMethod.equals(m.name) || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length > 1 || (m.paramDescs.length == 1 && !"Z".equals(m.paramDescs[0]))) continue;
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    profileDesc, m.name, m.paramDescs, profileDesc)) {
                if ("Ljava/lang/CharSequence;".equals(rf.typeDesc)) {
                    lastCharSeqField = rf.name;
                }
            }
            if (lastCharSeqField != null) break;
        }
        return lastCharSeqField;
    }

}
