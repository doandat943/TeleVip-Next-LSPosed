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
            ctx.addMethod("SimpleTextView", "setTextForce",
                    scanner.findSingleMethod(simpleTextViewDesc, false, "Z", "Ljava/lang/CharSequence;", "Z"));
            if (getPaintM != null) {
                ctx.addMethod("SimpleTextView", "getTextPaint", getPaintM);
            }
            String textPaintFld = MappingContext.hasFieldNamed(scanner, simpleTextViewDesc, "textPaint")
                    ? "textPaint"
                    : scanner.findSingleField(simpleTextViewDesc, false, "Landroid/text/TextPaint;");
            if (textPaintFld != null) {
                ctx.addField("SimpleTextView", "textPaint", textPaintFld);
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
                            if (!onlineField.equals(sf.name)
                                    && !simpleTextViewDesc.equals(sf.typeDesc)
                                    && bestUpdateData.readsFieldNamed(sf.name)) {
                                nameField = sf.name;
                                break;
                            }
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
                String resolvedOnlineArr = arrNames.contains("onlineTextView") ? "onlineTextView" : null;
                String resolvedNameArr = arrNames.contains("nameTextView") ? "nameTextView" : null;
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

        resolveProfileMembersTargets(ctx, scanner, profileDesc, profileMethods);
    }

    /**
     * Resolves {@code ProfileActivity#updateOnlineCount(boolean)}, {@code sortedUsers},
     * {@code sharedMediaLayout}, {@code SharedMediaLayout#setChatInfo(ArrayList, ChatFull)},
     * and {@code participantsMap} for group member list reordering.
     */
    public static void resolveProfileMembersTargets(
            MappingContext ctx,
            DexScanner scanner,
            String profileDesc,
            List<DexScanner.MethodInfo> profileMethods) {
        if (profileDesc == null || profileMethods == null || profileMethods.isEmpty()) return;
        String chatFullDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT_FULL);

        DexScanner.MethodInfo updOnlineCount = null;
        DexScanner.MethodInfo uniqueSortAndClear = null;
        int sortAndClearCount = 0;
        for (DexScanner.MethodInfo m : profileMethods) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                    || !"Z".equals(m.paramDescs[0]) || m.codeOff == 0) {
                continue;
            }
            if ("updateOnlineCount".equals(m.name)) {
                updOnlineCount = m;
                break;
            }
            boolean callsSort = false;
            boolean callsClear = false;
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(profileDesc, m.name, m.paramDescs, null)) {
                if ("Ljava/util/Collections;".equals(mr.ownerDesc) && "sort".equals(mr.name)) {
                    callsSort = true;
                } else if ("Ljava/util/ArrayList;".equals(mr.ownerDesc) && "clear".equals(mr.name)
                        && mr.paramDescs.length == 0) {
                    callsClear = true;
                }
                if (callsSort && callsClear) break;
            }
            if (callsSort && callsClear) {
                sortAndClearCount++;
                uniqueSortAndClear = m;
                boolean readsChatFull = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        profileDesc, m.name, m.paramDescs, profileDesc)) {
                    if (chatFullDesc.equals(rf.typeDesc)) {
                        readsChatFull = true;
                        break;
                    }
                }
                if (readsChatFull
                        || m.readsFieldNamed("participants_count")
                        || m.readsFieldNamed("online_count")) {
                    updOnlineCount = m;
                    break;
                }
            }
        }
        if (updOnlineCount == null && sortAndClearCount == 1) {
            updOnlineCount = uniqueSortAndClear;
        }

        if (updOnlineCount != null) {
            ctx.addMethod("ProfileActivity", "updateOnlineCount", updOnlineCount.name);

            String sortedUsersField = MappingContext.hasFieldNamed(scanner, profileDesc, "sortedUsers")
                    ? "sortedUsers" : null;
            List<DexScanner.FieldInfo> readFields = scanner.getReadInstanceFieldsInMethod(
                    profileDesc, updOnlineCount.name, updOnlineCount.paramDescs, profileDesc);
            if (sortedUsersField == null) {
                Map<String, Integer> arrCounts = new HashMap<>();
                for (DexScanner.FieldInfo rf : readFields) {
                    if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                        arrCounts.put(rf.name, arrCounts.getOrDefault(rf.name, 0) + 1);
                    }
                }
                if (arrCounts.size() == 1) {
                    sortedUsersField = arrCounts.keySet().iterator().next();
                } else if (arrCounts.size() > 1) {
                    String best = null;
                    int bestCnt = 0;
                    boolean tied = false;
                    for (Map.Entry<String, Integer> e : arrCounts.entrySet()) {
                        int c = e.getValue();
                        if (c > bestCnt) {
                            best = e.getKey();
                            bestCnt = c;
                            tied = false;
                        } else if (c == bestCnt) {
                            tied = true;
                        }
                    }
                    if (!tied && bestCnt >= 2) {
                        sortedUsersField = best;
                    }
                }
            }
            if (sortedUsersField != null) {
                ctx.addField("ProfileActivity", "sortedUsers", sortedUsersField);
            }

            // SharedMediaLayout#setChatInfo(ArrayList, [ArrayList,] TLRPC$ChatFull)V called at the end of updateOnlineCount
            String setChatInfoOwner = null;
            String setChatInfoName = null;
            String setChatInfoChatFullDesc = chatFullDesc;
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                    profileDesc, updOnlineCount.name, updOnlineCount.paramDescs, null)) {
                boolean isTwoArg = mr.paramDescs.length == 2
                        && "Ljava/util/ArrayList;".equals(mr.paramDescs[0])
                        && chatFullDesc.equals(mr.paramDescs[1]);
                boolean isThreeArg = mr.paramDescs.length == 3
                        && "Ljava/util/ArrayList;".equals(mr.paramDescs[0])
                        && "Ljava/util/ArrayList;".equals(mr.paramDescs[1])
                        && chatFullDesc.equals(mr.paramDescs[2]);
                if ("V".equals(mr.returnDesc) && (isTwoArg || isThreeArg)) {
                    setChatInfoOwner = mr.ownerDesc;
                    setChatInfoName = mr.name;
                    setChatInfoChatFullDesc = mr.paramDescs[mr.paramDescs.length - 1];
                    break;
                }
            }
            if (setChatInfoName != null && setChatInfoOwner != null) {
                ctx.addMethod("SharedMediaLayout", "setChatInfo", setChatInfoName);
                String smlField = MappingContext.hasFieldNamed(scanner, profileDesc, "sharedMediaLayout")
                        ? "sharedMediaLayout" : null;
                if (smlField == null) {
                    for (DexScanner.FieldInfo rf : readFields) {
                        if (rf.typeDesc.startsWith("L") && !rf.typeDesc.startsWith("Ljava/")
                                && scanner.isSubclassOf(rf.typeDesc, setChatInfoOwner)) {
                            smlField = rf.name;
                            break;
                        }
                    }
                }
                if (smlField != null) {
                    ctx.addField("ProfileActivity", "sharedMediaLayout", smlField);
                }
                resolveMembersAdapterTargets(ctx, scanner, setChatInfoOwner, setChatInfoChatFullDesc);
            } else {
                // Fallback for forks (e.g. Telegraph) where updateOnlineCount doesn't call the 2-arg setChatInfo directly.
                String smlField = MappingContext.hasFieldNamed(scanner, profileDesc, "sharedMediaLayout")
                        ? "sharedMediaLayout" : null;
                String smlDesc = smlField != null ? null : ctx.resolvedDescOrRaw(ClassNames.SHARED_MEDIA_LAYOUT);
                if (smlField != null) {
                    for (DexScanner.FieldInfo f : scanner.getFields(profileDesc)) {
                        if (!f.isStatic && smlField.equals(f.name)) {
                            smlDesc = f.typeDesc;
                            break;
                        }
                    }
                }
                if (smlDesc != null && MappingContext.hasClass(scanner, smlDesc)) {
                    resolveMembersAdapterTargets(ctx, scanner, smlDesc, chatFullDesc);
                }
            }
        }

        // Resolve ProfileActivity#participantsMap (LongSparseArray) for deduplicating fetched contacts
        String partMapField = MappingContext.hasFieldNamed(scanner, profileDesc, "participantsMap")
                ? "participantsMap" : null;
        if (partMapField == null) {
            for (DexScanner.MethodInfo m : profileMethods) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                        || !"Z".equals(m.paramDescs[0]) || m.codeOff == 0) {
                    continue;
                }
                boolean loadsChannelParticipants = false;
                String getPartDesc = ctx.resolvedDescOrRaw(ClassNames.TL_CHANNELS_GET_PARTICIPANTS);
                if (m.instantiatesClass("Lorg/telegram/tgnet/TLRPC$TL_channelParticipantsRecent;")
                        || m.instantiatesClass("Lorg/telegram/tgnet/TLRPC$TL_channels_getParticipants;")
                        || m.instantiatesClass("Lorg/telegram/tlgen/TLMethod_channels_getParticipants;")
                        || (getPartDesc != null && m.instantiatesClass(getPartDesc))) {
                    loadsChannelParticipants = true;
                }
                if (!loadsChannelParticipants) {
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(profileDesc, m.name, m.paramDescs, null)) {
                        if ("<init>".equals(mr.name)
                                && ("Lorg/telegram/tgnet/TLRPC$TL_channelParticipantsRecent;".equals(mr.ownerDesc)
                                        || "Lorg/telegram/tgnet/TLRPC$TL_channels_getParticipants;".equals(mr.ownerDesc)
                                        || "Lorg/telegram/tlgen/TLMethod_channels_getParticipants;".equals(mr.ownerDesc)
                                        || (getPartDesc != null && getPartDesc.equals(mr.ownerDesc)))) {
                            loadsChannelParticipants = true;
                            break;
                        }
                    }
                }
                if (!loadsChannelParticipants) continue;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        profileDesc, m.name, m.paramDescs, profileDesc)) {
                    if (!rf.typeDesc.startsWith("L") || rf.typeDesc.startsWith("Ljava/")
                            || chatFullDesc.equals(rf.typeDesc)) {
                        continue;
                    }
                    if (hasLongObjectPutMethod(scanner, rf.typeDesc)) {
                        partMapField = rf.name;
                        break;
                    }
                }
                if (partMapField != null) break;
            }
        }
        if (partMapField != null) {
            ctx.addField("ProfileActivity", "participantsMap", partMapField);
        }
    }

    private static void resolveMembersAdapterTargets(
            MappingContext ctx, DexScanner scanner, String smlOwnerDesc, String chatFullDesc) {
        if (smlOwnerDesc == null || chatFullDesc == null) return;
        final String[] chatFullField = new String[1];
        final String[] countMethod = new String[1];
        final String[] typeMethod = new String[1];
        final String[] createMethod = new String[1];
        final String[] bindMethod = new String[1];
        final String[] enabledMethod = new String[1];

        String adapterDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            boolean hasSml = false;
            boolean hasChatFull = false;
            boolean hasArrayList = false;
            boolean hasContext = false;
            String cfField = null;
            for (DexScanner.FieldInfo f : fields) {
                if (f.isStatic) continue;
                if (smlOwnerDesc.equals(f.typeDesc)) hasSml = true;
                boolean matchesChatFull = chatFullDesc.equals(f.typeDesc)
                        || scanner.isAssignableTo(f.typeDesc, chatFullDesc);
                if (matchesChatFull) {
                    hasChatFull = true;
                    if (cfField == null) cfField = f.name;
                }
                if ("Ljava/util/ArrayList;".equals(f.typeDesc)) hasArrayList = true;
                if ("Landroid/content/Context;".equals(f.typeDesc)) hasContext = true;
            }
            if (!hasSml || !hasChatFull || !hasArrayList || !hasContext) return false;

            String mCount = null;
            String mType = null;
            String mCreate = null;
            DexScanner.MethodInfo bestBind = null;
            String mEnabled = null;
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic) continue;
                if ("I".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    if ("getItemCount".equals(m.name) || mCount == null) mCount = m.name;
                } else if ("I".equals(m.returnDesc) && m.paramDescs.length == 1
                        && "I".equals(m.paramDescs[0])) {
                    if ("getItemViewType".equals(m.name) || mType == null) mType = m.name;
                } else if (m.returnDesc.startsWith("L") && m.paramDescs.length == 2
                        && "Landroid/view/ViewGroup;".equals(m.paramDescs[0])
                        && "I".equals(m.paramDescs[1])) {
                    if ("onCreateViewHolder".equals(m.name) || mCreate == null) mCreate = m.name;
                } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && m.paramDescs[0].startsWith("L")
                        && "I".equals(m.paramDescs[1])
                        && m.getInsnsSize() > 40) {
                    if ("onBindViewHolder".equals(m.name)) {
                        bestBind = m;
                    } else if (bestBind == null
                            || (!"onBindViewHolder".equals(bestBind.name)
                                    && m.getInsnsSize() > bestBind.getInsnsSize())) {
                        bestBind = m;
                    }
                } else if ("Z".equals(m.returnDesc) && m.paramDescs.length == 1
                        && m.paramDescs[0].startsWith("L")) {
                    if ("isEnabled".equals(m.name) || mEnabled == null) mEnabled = m.name;
                }
            }
            if (bestBind == null) return false;
            chatFullField[0] = cfField;
            countMethod[0] = mCount;
            typeMethod[0] = mType;
            createMethod[0] = mCreate;
            bindMethod[0] = bestBind.name;
            enabledMethod[0] = mEnabled;
            return true;
        });
        if (adapterDesc == null) return;

        ctx.addClass("org.telegram.ui.Components.SharedMediaLayout$MembersAdapter", adapterDesc);
        if (chatFullField[0] != null) {
            ctx.addField("SharedMediaLayout$MembersAdapter", "chatInfo", chatFullField[0]);
        }
        if (countMethod[0] != null) {
            ctx.addMethod("SharedMediaLayout$MembersAdapter", "getItemCount", countMethod[0]);
        }
        if (typeMethod[0] != null) {
            ctx.addMethod("SharedMediaLayout$MembersAdapter", "getItemViewType", typeMethod[0]);
        }
        if (createMethod[0] != null) {
            ctx.addMethod("SharedMediaLayout$MembersAdapter", "onCreateViewHolder", createMethod[0]);
        }
        if (bindMethod[0] != null) {
            ctx.addMethod("SharedMediaLayout$MembersAdapter", "onBindViewHolder", bindMethod[0]);
        }
        if (enabledMethod[0] != null) {
            ctx.addMethod("SharedMediaLayout$MembersAdapter", "isEnabled", enabledMethod[0]);
        }

        String maFieldOnSml = null;
        for (DexScanner.FieldInfo sf : scanner.getFields(smlOwnerDesc)) {
            if (!sf.isStatic && adapterDesc.equals(sf.typeDesc)) {
                maFieldOnSml = sf.name;
                break;
            }
        }
        if (maFieldOnSml == null) return;
        ctx.addField("SharedMediaLayout", "chatUsersAdapter", maFieldOnSml);

        Set<String> maGetters = new HashSet<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(smlOwnerDesc)) {
            if (m.isStatic && adapterDesc.equals(m.returnDesc)
                    && m.paramDescs.length == 1 && smlOwnerDesc.equals(m.paramDescs[0])) {
                maGetters.add(m.name);
            }
        }

        final String fMaFieldOnSml = maFieldOnSml;
        List<String[]> clicks = new ArrayList<>();
        List<String[]> longs = new ArrayList<>();
        scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (m.codeOff == 0) continue;
                boolean isVoid = "V".equals(m.returnDesc);
                boolean isBool = "Z".equals(m.returnDesc);
                if (!isVoid && !isBool) continue;
                boolean hasView = false;
                boolean hasInt = false;
                for (String p : m.paramDescs) {
                    if ("Landroid/view/View;".equals(p)) hasView = true;
                    else if ("I".equals(p)) hasInt = true;
                }
                if (!hasView || !hasInt) continue;

                boolean usesMa = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        desc, m.name, m.paramDescs, smlOwnerDesc)) {
                    if (fMaFieldOnSml.equals(rf.name)) {
                        usesMa = true;
                        break;
                    }
                }
                if (!usesMa && !maGetters.isEmpty()) {
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            desc, m.name, m.paramDescs, smlOwnerDesc)) {
                        if (maGetters.contains(mr.name)) {
                            usesMa = true;
                            break;
                        }
                    }
                }
                if (!usesMa) continue;

                if (isVoid) {
                    clicks.add(new String[]{desc, m.name});
                } else {
                    longs.add(new String[]{desc, m.name});
                }
            }
            return false;
        });

        if (clicks.size() == 1) {
            ctx.addClass("org.telegram.ui.Components.SharedMediaLayout$MembersClickListener", clicks.get(0)[0]);
            ctx.addMethod("SharedMediaLayout$MembersClickListener", "onItemClick", clicks.get(0)[1]);
        }
        if (longs.size() == 1) {
            ctx.addClass("org.telegram.ui.Components.SharedMediaLayout$MembersLongClickListener", longs.get(0)[0]);
            ctx.addMethod("SharedMediaLayout$MembersLongClickListener", "onItemLongClick", longs.get(0)[1]);
        }
    }

    private static boolean hasLongObjectPutMethod(DexScanner scanner, String typeDesc) {
        if (typeDesc == null || !typeDesc.startsWith("L")) return false;
        for (DexScanner.MethodInfo m : scanner.getMethods(typeDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                    && "J".equals(m.paramDescs[0]) && "Ljava/lang/Object;".equals(m.paramDescs[1])) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves ProfileActivity row-management fields, ProfileActivity$ListAdapter,
     * TextDetailCell, and User/Chat photo dc_id fields for the Profile ID & DC card row.
     */
    public static void resolveProfileIdDc(MappingContext ctx, DexScanner scanner) {
        String profileDesc = DexScanner.javaToDesc(ClassNames.PROFILE_ACTIVITY);
        resolveProfileRowTargets(ctx, scanner, profileDesc);

        // 5. Resolve photo + dc_id on User / UserProfilePhoto and Chat / ChatPhoto
        resolveEntityPhotoDc(ctx, scanner, ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER), "TLRPC$User",
                ClassNames.TLRPC_USER_PROFILE_PHOTO, "TLRPC$UserProfilePhoto");
        String chatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT);
        resolveEntityPhotoDc(ctx, scanner, chatDesc, "TLRPC$Chat",
                ClassNames.TLRPC_CHAT_PHOTO, "TLRPC$ChatPhoto");
        TgnetStorageResolver.resolveChatTitleAndDate(ctx, scanner, chatDesc);
        resolveAboutLinkCell(ctx, scanner);
    }

    private static void resolveAboutLinkCell(MappingContext ctx, DexScanner scanner) {
        if (MappingContext.hasClass(scanner, "Lorg/telegram/ui/Cells/AboutLinkCell;")) {
            ctx.addClass(ClassNames.ABOUT_LINK_CELL, "Lorg/telegram/ui/Cells/AboutLinkCell;");
            return;
        }
        String aboutDesc = scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (desc, fields, methods) -> {
            int slCount = 0;
            int slArrCount = 0;
            int tvCount = 0;
            int flCount = 0;
            boolean hasSsb = false;
            for (DexScanner.FieldInfo f : fields) {
                if (f.isStatic) continue;
                if ("Landroid/text/StaticLayout;".equals(f.typeDesc)) slCount++;
                else if ("[Landroid/text/StaticLayout;".equals(f.typeDesc)) slArrCount++;
                else if ("Landroid/widget/TextView;".equals(f.typeDesc)) tvCount++;
                else if ("Landroid/widget/FrameLayout;".equals(f.typeDesc)) flCount++;
                else if ("Landroid/text/SpannableStringBuilder;".equals(f.typeDesc)) hasSsb = true;
            }
            return slCount >= 2 && slArrCount >= 1 && tvCount >= 1 && flCount >= 2 && hasSsb;
        });
        if (aboutDesc != null) {
            ctx.addClass(ClassNames.ABOUT_LINK_CELL, aboutDesc);
        }
    }

    public static void resolveUserCell(MappingContext ctx, DexScanner scanner) {
        if (MappingContext.hasClass(scanner, "Lorg/telegram/ui/Cells/UserCell;")) {
            ctx.addClass(ClassNames.USER_CELL, "Lorg/telegram/ui/Cells/UserCell;");
            return;
        }
        String adDesc = ctx.resolvedDescOrRaw(ClassNames.AVATAR_DRAWABLE);
        String stvDesc = ctx.resolvedDescOrRaw(ClassNames.SIMPLE_TEXT_VIEW);
        if (adDesc == null || stvDesc == null) return;
        String userCellDesc = scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (desc, fields, methods) -> {
            boolean hasAd = false;
            int stvCount = 0;
            int tvCount = 0;
            boolean hasCheckBoxSquare = false;
            int ivCount = 0;
            boolean hasLong = false;
            for (DexScanner.FieldInfo f : fields) {
                if (f.isStatic) continue;
                if (adDesc.equals(f.typeDesc)) hasAd = true;
                else if (stvDesc.equals(f.typeDesc)) stvCount++;
                else if ("Landroid/widget/TextView;".equals(f.typeDesc)) tvCount++;
                else if ("Lorg/telegram/ui/Components/CheckBoxSquare;".equals(f.typeDesc)) hasCheckBoxSquare = true;
                else if ("Landroid/widget/ImageView;".equals(f.typeDesc)) ivCount++;
                else if ("J".equals(f.typeDesc)) hasLong = true;
            }
            return hasAd && stvCount >= 2 && tvCount >= 2 && (hasCheckBoxSquare || (ivCount >= 2 && hasLong));
        });
        if (userCellDesc != null) {
            ctx.addClass(ClassNames.USER_CELL, userCellDesc);
        }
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

        // 1b. Resolve ProfileActivity#updateListAnimated(Z,Z) for smooth DiffUtil section updates
        if (!ctx.methodMap.containsKey("ProfileActivity#updateListAnimated")) {
            String updAnim = null;
            if (MappingContext.hasMethodNamed(scanner, profileDesc, "updateListAnimated")) {
                updAnim = "updateListAnimated";
            } else {
                for (DexScanner.MethodInfo m : scanner.getMethods(profileDesc)) {
                    if (m.codeOff == 0 || m.isStatic || !"V".equals(m.returnDesc)) continue;
                    if (m.paramDescs.length != 2
                            || !"Z".equals(m.paramDescs[0]) || !"Z".equals(m.paramDescs[1])) continue;
                    boolean callsUpdRows = false;
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            profileDesc, m.name, m.paramDescs, profileDesc)) {
                        if (updRows.equals(mr.name) && mr.paramDescs.length == 0) {
                            callsUpdRows = true;
                            break;
                        }
                    }
                    if (callsUpdRows) {
                        updAnim = m.name;
                        break;
                    }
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
            } else if (m.paramDescs.length == 2
                    && (("Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[0])
                            && ("Ljava/lang/CharSequence;".equals(m.paramDescs[1]) || "Ljava/lang/String;".equals(m.paramDescs[1])))
                        || (("Ljava/lang/CharSequence;".equals(m.paramDescs[0]) || "Ljava/lang/String;".equals(m.paramDescs[0]))
                            && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[1])))) {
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

    /**
     * Resolves group member menu hooks across {@code ProfileActivity#onMemberClick},
     * {@code ItemOptions#makeOptions}, {@code ChatUsersActivity#createMenuForParticipant},
     * {@code ChatUsersActivity} state fields, and {@code TLRPC$ChannelParticipant#peer}.
     */
    public static void resolveMemberMenuTargets(
            MappingContext ctx,
            DexScanner scanner,
            String baseFragmentDesc,
            String msgCtrlDesc) {
        if (baseFragmentDesc == null) return;
        String ioJava = ctx.classMap.get(ClassNames.ITEM_OPTIONS);
        String ioDesc = ioJava != null ? DexScanner.javaToDesc(ioJava) : null;
        if (ioDesc == null) return;

        String profileDesc = DexScanner.javaToDesc(ClassNames.PROFILE_ACTIVITY);
        String tlObjDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
        String tlChatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT);
        String peerDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$Peer");

        // 1. ProfileActivity#onMemberClick(ChatParticipant, Z, Z, View)Z + ItemOptions#makeOptions(BaseFragment, View)
        String onMemberClickM = null;
        String makeOptionsM = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(profileDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 4) continue;
            if (!"Z".equals(m.paramDescs[1]) || !"Z".equals(m.paramDescs[2])
                    || !"Landroid/view/View;".equals(m.paramDescs[3])) {
                continue;
            }
            if (!scanner.isSubclassOf(m.paramDescs[0], tlObjDesc)) continue;
            for (DexScanner.MethodRef r : scanner.getCalledMethodsInMethod(
                    profileDesc, m.name, m.paramDescs, ioDesc)) {
                if (ioDesc.equals(r.returnDesc) && r.paramDescs.length == 2
                        && baseFragmentDesc.equals(r.paramDescs[0])
                        && "Landroid/view/View;".equals(r.paramDescs[1])) {
                    onMemberClickM = m.name;
                    makeOptionsM = r.name;
                    break;
                }
            }
            if (onMemberClickM != null) break;
        }
        ctx.addMethod("ProfileActivity", "onMemberClick", onMemberClickM);
        ctx.addMethod("ItemOptions", "makeOptions", makeOptionsM);

        // 2. ChatUsersActivity + createMenuForParticipant(TLObject, Z, View)Z + state fields + ChannelParticipant#peer
        final String[] cuaHolder = new String[8];
        String getChatM = ctx.methodMap.get("MessagesController#getChat");
        scanner.findClassByPredicate(null, baseFragmentDesc, (desc, fs, ms) -> {
            for (DexScanner.MethodInfo m : ms) {
                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 3) continue;
                if (!tlObjDesc.equals(m.paramDescs[0])
                        || !"Z".equals(m.paramDescs[1])
                        || !"Landroid/view/View;".equals(m.paramDescs[2])) {
                    continue;
                }
                if (m.getInsnsSize() < 300) continue;
                boolean usesIo = false;
                for (DexScanner.MethodRef r : scanner.getCalledMethodsInMethod(desc, m.name, m.paramDescs, ioDesc)) {
                    usesIo = true;
                    break;
                }
                if (!usesIo) continue;

                cuaHolder[0] = desc;
                cuaHolder[1] = m.name;
                cuaHolder[2] = MappingContext.hasFieldNamed(scanner, desc, "currentChat")
                        ? "currentChat"
                        : scanner.findSingleField(desc, false, tlChatDesc);

                if (MappingContext.hasFieldNamed(scanner, desc, "chatId")) {
                    cuaHolder[3] = "chatId";
                } else if (msgCtrlDesc != null && getChatM != null) {
                    for (DexScanner.MethodInfo cm : ms) {
                        if (cm.codeOff == 0) continue;
                        String cf = scanner.findReadFieldBeforeCall(
                                desc, cm.name, cm.paramDescs, "J", msgCtrlDesc, getChatM);
                        if (cf != null) {
                            cuaHolder[3] = cf;
                            break;
                        }
                    }
                }

                List<DexScanner.FieldInfo> selfReads = scanner.getReadInstanceFieldsInMethod(
                        desc, m.name, m.paramDescs, desc);
                if (MappingContext.hasFieldNamed(scanner, desc, "isChannel")) {
                    cuaHolder[4] = "isChannel";
                } else {
                    Set<String> boolReads = new LinkedHashSet<>();
                    for (DexScanner.FieldInfo rf : selfReads) {
                        if ("Z".equals(rf.typeDesc)) boolReads.add(rf.name);
                    }
                    if (boolReads.size() == 1) {
                        cuaHolder[4] = boolReads.iterator().next();
                    }
                }

                if (MappingContext.hasFieldNamed(scanner, desc, "selectType")) {
                    cuaHolder[5] = "selectType";
                } else {
                    for (DexScanner.FieldInfo rf : selfReads) {
                        if ("I".equals(rf.typeDesc)) {
                            cuaHolder[5] = rf.name;
                            break;
                        }
                    }
                }

                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        desc, m.name, m.paramDescs, null)) {
                    if (peerDesc != null && peerDesc.equals(rf.typeDesc)) {
                        cuaHolder[6] = rf.ownerDesc;
                        cuaHolder[7] = rf.name;
                        break;
                    }
                }
                return true;
            }
            return false;
        });

        ctx.addClass(ClassNames.CHAT_USERS_ACTIVITY, cuaHolder[0]);
        ctx.addMethod("ChatUsersActivity", "createMenuForParticipant", cuaHolder[1]);
        ctx.addField("ChatUsersActivity", "currentChat", cuaHolder[2]);
        ctx.addField("ChatUsersActivity", "chatId", cuaHolder[3]);
        ctx.addField("ChatUsersActivity", "isChannel", cuaHolder[4]);
        ctx.addField("ChatUsersActivity", "selectType", cuaHolder[5]);
        if (cuaHolder[6] != null && cuaHolder[7] != null) {
            ctx.addClass(ClassNames.TLRPC_CHANNEL_PARTICIPANT, cuaHolder[6]);
            ctx.addField("TLRPC$ChannelParticipant", "peer", cuaHolder[7]);
        }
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
