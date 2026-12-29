package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.ChatCellResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiChatResolver;

/**
 * Resolves obfuscated {@code ChatActivity} hooks, search, scroll, jump-to-date, and theme delegate mappings.
 */
public final class ChatActivityResolver {

    private ChatActivityResolver() {}

    public static void resolveChatActivity(
            MappingContext ctx,
            DexScanner scanner,
            String chatActDesc,
            String msgObjDesc,
            String baseFragmentDesc) {
        ctx.addClass(ClassNames.CHAT_ACTIVITY, chatActDesc);
        String chatCreateView = MappingContext.hasMethodNamed(scanner, chatActDesc, "createView")
                ? "createView"
                : scanner.findSingleMethod(chatActDesc, false, "Landroid/view/View;", "Landroid/content/Context;");
        ctx.addMethod("ChatActivity", "createView", chatCreateView);

        String scrollToMsg = resolveScrollToMessageIdMethod(scanner, chatActDesc);
        if (scrollToMsg != null) {
            ctx.addMethod("ChatActivity", "scrollToMessageId", scrollToMsg);
        }

        String fillMenuName = null;
        String[] fillMenuParams = null;
        if (msgObjDesc != null) {
            String[][] fillMenuVariants = new String[][]{
                    {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;"},
                    {msgObjDesc, msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;"},
                    {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/lang/CharSequence;"},
                    {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Landroid/view/View;"},
                    {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/HashMap;"},
                    {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;"}
            };
            for (String[] variant : fillMenuVariants) {
                fillMenuName = scanner.findSingleMethod(chatActDesc, false, "V", variant);
                if (fillMenuName != null) {
                    fillMenuParams = variant;
                    break;
                }
            }
            if (fillMenuName == null) {
                DexScanner.MethodInfo bestFillMenu = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length < 4
                            || !msgObjDesc.equals(m.paramDescs[0]) || m.getInsnsSize() <= 1000) {
                        continue;
                    }
                    int alCount = 0;
                    for (String p : m.paramDescs) {
                        if ("Ljava/util/ArrayList;".equals(p)) alCount++;
                    }
                    if (alCount >= 3 && (bestFillMenu == null || m.getInsnsSize() > bestFillMenu.getInsnsSize())) {
                        bestFillMenu = m;
                    }
                }
                if (bestFillMenu != null) {
                    fillMenuName = bestFillMenu.name;
                    fillMenuParams = bestFillMenu.paramDescs;
                }
            }
            ctx.addMethod("ChatActivity", "fillMessageMenu", fillMenuName);

            String getMsgTypeName = scanner.findMethodByString(chatActDesc, "attheme", false, "I", msgObjDesc);
            if (getMsgTypeName != null) {
                ctx.addMethod("ChatActivity", "getMessageType", getMsgTypeName);
            }
            boolean ttlObf = !MappingContext.hasFieldNamed(scanner, DexScanner.javaToDesc(ClassNames.MESSAGE), "ttl");
            for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                if ("V".equals(m.returnDesc)) continue;
                boolean nonStdRet = m.returnDesc.startsWith("L")
                        && !m.returnDesc.startsWith("Ljava/") && !m.returnDesc.startsWith("Landroid/");
                if (!m.isStatic) {
                    if (m.paramDescs.length == 2 && msgObjDesc.equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                            && ((m.readsFieldNamed("ttl") && m.readsFieldNamed("destroyTime"))
                                || (ttlObf && m.containsConstInt(0x7FFFFFFF) && nonStdRet))) {
                        ctx.addMethod("ChatActivity", "sendSecretMessageRead", m.name);
                    } else if (m.paramDescs.length == 1 && msgObjDesc.equals(m.paramDescs[0])
                            && m.containsConstInt(0x7FFFFFFF)
                            && (m.readsFieldNamed("ttl") || (ttlObf && nonStdRet))) {
                        ctx.addMethod("ChatActivity", "sendSecretMediaDelete", m.name);
                    }
                } else if (!ctx.methodMap.containsKey("ChatActivity#sendSecretMediaDelete")
                        && m.paramDescs.length == 2
                        && chatActDesc.equals(m.paramDescs[0])
                        && msgObjDesc.equals(m.paramDescs[1])
                        && m.containsConstInt(0x7FFFFFFF)
                        && (m.readsFieldNamed("ttl") || (ttlObf && nonStdRet))) {
                    ctx.addMethod("ChatActivity", "sendSecretMediaDelete", m.name);
                }
            }
        }

        DexScanner.MethodInfo bestOpt = null;
        DexScanner.MethodInfo bestHasNoforwards = null;
        boolean exactHasNoforwards = MappingContext.hasZeroArgMethodNamed(
                scanner, chatActDesc, "hasSelectedNoforwardsMessage");
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                if (bestOpt == null || m.getInsnsSize() > bestOpt.getInsnsSize()) {
                    bestOpt = m;
                }
            } else if (!exactHasNoforwards && !m.isStatic && "Z".equals(m.returnDesc)
                    && m.paramDescs.length == 0 && m.readsFieldNamed("noforwards")) {
                if (bestHasNoforwards == null || m.getInsnsSize() < bestHasNoforwards.getInsnsSize()) {
                    bestHasNoforwards = m;
                }
            }
        }
        if (exactHasNoforwards) {
            ctx.addMethod("ChatActivity", "hasSelectedNoforwardsMessage", "hasSelectedNoforwardsMessage");
        } else if (bestHasNoforwards != null) {
            ctx.addMethod("ChatActivity", "hasSelectedNoforwardsMessage", bestHasNoforwards.name);
        }
        if (bestOpt != null && bestOpt.getInsnsSize() > 500) {
            ctx.addMethod("ChatActivity", "processSelectedOption", bestOpt.name);
        }
        String closeMenuName = resolveCloseMenuMethod(scanner, chatActDesc, bestOpt);
        if (closeMenuName != null) {
            ctx.addMethod("ChatActivity", "closeMenu", closeMenuName);
        }

        if (msgObjDesc != null) {
            String probeMethod = fillMenuName != null ? fillMenuName : (bestOpt != null ? bestOpt.name : null);
            String[] probeParams = fillMenuName != null
                    ? fillMenuParams
                    : (bestOpt != null ? new String[]{"I"} : null);
            if (probeMethod != null && probeParams != null) {
                Map<String, Integer> moReads = new HashMap<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        chatActDesc, probeMethod, probeParams, chatActDesc)) {
                    if (msgObjDesc.equals(rf.typeDesc)) {
                        Integer c = moReads.get(rf.name);
                        moReads.put(rf.name, c == null ? 1 : c + 1);
                    }
                }
                String bestSelectedObj = null;
                int bestReads = 0;
                for (Map.Entry<String, Integer> e : moReads.entrySet()) {
                    if (e.getValue() > bestReads) {
                        bestReads = e.getValue();
                        bestSelectedObj = e.getKey();
                    }
                }
                if (bestSelectedObj != null) {
                    ctx.addField("ChatActivity", "selectedObject", bestSelectedObj);
                }
            }
        }

        String chatDialogIdFld = resolveChatActivityDialogIdField(scanner, chatActDesc);
        if (chatDialogIdFld != null) {
            ctx.addField("ChatActivity", "dialog_id", chatDialogIdFld);
        }

        UiChatResolver.resolveChatPinnedMessageView(ctx, scanner, chatActDesc);
        UiChatResolver.resolveChatPullUpTargets(ctx, scanner, chatActDesc, baseFragmentDesc);
        ChatCellResolver.resolveChatActivityFeedAdapter(ctx, scanner, chatActDesc);
    }

    private static String resolveCloseMenuMethod(
            DexScanner scanner, String chatActDesc, DexScanner.MethodInfo processOptMethod) {
        if (chatActDesc == null) return null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                    && "Z".equals(m.paramDescs[0]) && "closeMenu".equals(m.name)) {
                return m.name;
            }
        }
        if (processOptMethod == null || processOptMethod.codeOff == 0) return null;
        String candidate = null;
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                chatActDesc, processOptMethod.name, processOptMethod.paramDescs, chatActDesc)) {
            if (!"V".equals(ref.returnDesc) || ref.paramDescs.length != 1 || !"Z".equals(ref.paramDescs[0])) {
                continue;
            }
            if (methodCallsPopupDismiss(scanner, chatActDesc, ref.name)) {
                candidate = ref.name;
                break;
            }
        }
        return candidate;
    }

    private static boolean methodCallsPopupDismiss(DexScanner scanner, String chatActDesc, String methodName) {
        for (DexScanner.MethodRef sub : scanner.getCalledMethodsInMethod(
                chatActDesc, methodName, new String[]{"Z"}, null)) {
            if (!"dismiss".equals(sub.name) || sub.paramDescs.length != 0) continue;
            if ("Landroid/widget/PopupWindow;".equals(sub.ownerDesc)
                    || scanner.isSubclassOf(sub.ownerDesc, "Landroid/widget/PopupWindow;")) {
                return true;
            }
        }
        return false;
    }

    private static String resolveChatActivityDialogIdField(DexScanner scanner, String chatActDesc) {
        if (chatActDesc == null) return null;
        if (MappingContext.hasFieldNamed(scanner, chatActDesc, "dialog_id")) {
            return "dialog_id";
        }
        Set<String> encWrittenLongs = new HashSet<>();
        List<DexScanner.MethodInfo> chatMethods = scanner.getMethods(chatActDesc);
        for (DexScanner.MethodInfo m : chatMethods) {
            if (!m.isStatic && m.codeOff != 0 && m.usesString("enc_id") && m.usesString("chat_id")) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(chatActDesc, m.name, m.paramDescs, chatActDesc)) {
                    if ("J".equals(wf.typeDesc)) {
                        encWrittenLongs.add(wf.name);
                    }
                }
            }
        }
        Set<String> getterFields = new LinkedHashSet<>();
        for (DexScanner.MethodInfo m : chatMethods) {
            if (!m.isStatic && m.paramDescs.length == 0 && "J".equals(m.returnDesc) && m.getInsnsSize() <= 4) {
                List<DexScanner.FieldInfo> rf = scanner.getReadInstanceFieldsInMethod(chatActDesc, m.name, m.paramDescs, chatActDesc);
                if (rf.size() == 1 && "J".equals(rf.get(0).typeDesc)
                        && (encWrittenLongs.isEmpty() || encWrittenLongs.contains(rf.get(0).name))) {
                    getterFields.add(rf.get(0).name);
                }
            }
        }
        if (getterFields.isEmpty()) {
            getterFields.addAll(encWrittenLongs);
        }
        if (getterFields.size() == 1) {
            return getterFields.iterator().next();
        }
        if (getterFields.isEmpty()) return null;

        Map<String, Integer> readCounts = new HashMap<>();
        for (String cand : getterFields) {
            readCounts.put(cand, 0);
        }
        for (DexScanner.MethodInfo m : chatMethods) {
            if (m.isStatic || m.codeOff == 0) continue;
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(chatActDesc, m.name, m.paramDescs, chatActDesc)) {
                if ("J".equals(rf.typeDesc) && readCounts.containsKey(rf.name)) {
                    readCounts.put(rf.name, readCounts.get(rf.name) + 1);
                }
            }
        }
        String best = null;
        int bestCount = 0;
        for (Map.Entry<String, Integer> e : readCounts.entrySet()) {
            if (e.getValue() > bestCount) {
                bestCount = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    public static void resolveChatActivityTopicMembers(
            MappingContext ctx,
            DexScanner scanner,
            String chatActDesc,
            String msgObjDesc) {
        if (chatActDesc == null) return;
        String dialogIdFld = ctx.fieldMap.get("ChatActivity#dialog_id");
        String selectedObjFld = ctx.fieldMap.get("ChatActivity#selectedObject");

        String getTopicIdM = MappingContext.hasZeroArgMethodNamed(scanner, chatActDesc, "getTopicId")
                ? "getTopicId" : null;
        String topicIdFld = MappingContext.hasFieldNamed(scanner, chatActDesc, "topic_id")
                ? "topic_id"
                : (MappingContext.hasFieldNamed(scanner, chatActDesc, "threadMessageId") ? "threadMessageId" : null);
        String threadMsgFld = MappingContext.hasFieldNamed(scanner, chatActDesc, "threadMessageObject")
                ? "threadMessageObject" : null;
        String isTopicFld = ctx.fieldMap.get("ChatActivity#isTopic");

        if (getTopicIdM == null) {
            DexScanner.MethodInfo bestTopicMeth = null;
            DexScanner.MethodInfo fallbackTopicMeth = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                if (m.isStatic || !"J".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                boolean readsTopicLong = false;
                boolean readsKnownTopicFld = false;
                boolean readsThreadObj = false;
                boolean readsIsTopic = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(chatActDesc, m.name, m.paramDescs, chatActDesc)) {
                    if ("J".equals(rf.typeDesc) && !rf.name.equals(dialogIdFld)) {
                        readsTopicLong = true;
                        if (topicIdFld != null && topicIdFld.equals(rf.name)) {
                            readsKnownTopicFld = true;
                        }
                    } else if (msgObjDesc != null && msgObjDesc.equals(rf.typeDesc) && !rf.name.equals(selectedObjFld)) {
                        readsThreadObj = true;
                    } else if ("Z".equals(rf.typeDesc)
                            && ("isTopic".equals(rf.name) || (isTopicFld != null && isTopicFld.equals(rf.name)))) {
                        readsIsTopic = true;
                    }
                }
                if (readsTopicLong && (msgObjDesc == null || readsThreadObj)) {
                    if (bestTopicMeth == null || m.getInsnsSize() < bestTopicMeth.getInsnsSize()) {
                        bestTopicMeth = m;
                    }
                } else if (readsTopicLong && readsIsTopic && (readsKnownTopicFld || m.getInsnsSize() <= 40)) {
                    if (fallbackTopicMeth == null || m.getInsnsSize() < fallbackTopicMeth.getInsnsSize()) {
                        fallbackTopicMeth = m;
                    }
                }
            }
            if (bestTopicMeth != null) {
                getTopicIdM = bestTopicMeth.name;
            } else if (fallbackTopicMeth != null) {
                getTopicIdM = fallbackTopicMeth.name;
            }
        }
        if (getTopicIdM != null) {
            ctx.addMethod("ChatActivity", "getTopicId", getTopicIdM);
            if (topicIdFld == null || threadMsgFld == null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        chatActDesc, getTopicIdM, new String[0], chatActDesc)) {
                    if (topicIdFld == null && "J".equals(rf.typeDesc) && !rf.name.equals(dialogIdFld)) {
                        topicIdFld = rf.name;
                    } else if (threadMsgFld == null && msgObjDesc != null
                            && msgObjDesc.equals(rf.typeDesc) && !rf.name.equals(selectedObjFld)) {
                        threadMsgFld = rf.name;
                    }
                }
            }
        }
        if (topicIdFld != null) {
            ctx.addField("ChatActivity", "topic_id", topicIdFld);
        }
        if (threadMsgFld != null) {
            ctx.addField("ChatActivity", "threadMessageObject", threadMsgFld);
        }
    }

    public static void resolveChatActivitySearchMethods(
            MappingContext ctx,
            DexScanner scanner,
            String chatActDesc) {
        String userDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$User");
        String chatDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$Chat");

        String openUserM = findOpenSearchMethod(scanner, chatActDesc, userDesc, "openSearchWithUser");
        ctx.addMethod("ChatActivity", "openSearchWithUser", openUserM);

        String openChatM = findOpenSearchMethod(scanner, chatActDesc, chatDesc, "openSearchWithChat");
        ctx.addMethod("ChatActivity", "openSearchWithChat", openChatM);

        String showListM = findShowMessagesSearchListViewMethod(ctx, scanner, chatActDesc);
        ctx.addMethod("ChatActivity", "showMessagesSearchListView", showListM);
    }

    private static String findShowMessagesSearchListViewMethod(
            MappingContext ctx,
            DexScanner scanner,
            String chatActDesc) {
        if (chatActDesc == null) return null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (!m.isStatic && "showMessagesSearchListView".equals(m.name)
                    && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])) {
                return m.name;
            }
        }
        String msgObjDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE_OBJECT);
        String msgDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
        String msgOwnerFld = ctx.fieldMap.getOrDefault("MessageObject#messageOwner", "messageOwner");
        String msgIdFld = ctx.fieldMap.getOrDefault("TLRPC$Message#id", "id");
        String chatLvFld = ctx.fieldMap.get("ChatActivity#chatListView");

        String matched = null;
        int matchCount = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"Z".equals(m.paramDescs[0])) {
                continue;
            }
            int sz = m.getInsnsSize();
            if (sz < 100 || sz > 500) continue;

            boolean readsOwner = false;
            for (DexScanner.FieldInfo fi : scanner.getReadInstanceFieldsInMethod(
                    chatActDesc, m.name, m.paramDescs, msgObjDesc)) {
                if (msgOwnerFld.equals(fi.name)) {
                    readsOwner = true;
                    break;
                }
            }
            if (!readsOwner) continue;

            boolean readsMsgId = false;
            for (DexScanner.FieldInfo fi : scanner.getReadInstanceFieldsInMethod(
                    chatActDesc, m.name, m.paramDescs, msgDesc)) {
                if (msgIdFld.equals(fi.name)) {
                    readsMsgId = true;
                    break;
                }
            }
            if (!readsMsgId) continue;

            if (chatLvFld != null) {
                boolean readsChatLv = false;
                for (DexScanner.FieldInfo fi : scanner.getReadInstanceFieldsInMethod(
                        chatActDesc, m.name, m.paramDescs, chatActDesc)) {
                    if (chatLvFld.equals(fi.name)) {
                        readsChatLv = true;
                        break;
                    }
                }
                if (!readsChatLv) continue;
            }

            boolean callsGetHeight = false;
            boolean callsArrGet = false;
            boolean callsAdapterGetItem = false;
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                    chatActDesc, m.name, m.paramDescs, null)) {
                if ("getHeight".equals(mr.name) && mr.paramDescs.length == 0 && "I".equals(mr.returnDesc)) {
                    callsGetHeight = true;
                } else if ("Ljava/util/ArrayList;".equals(mr.ownerDesc) && "get".equals(mr.name)) {
                    callsArrGet = true;
                } else if (mr.paramDescs.length == 1 && "I".equals(mr.paramDescs[0])
                        && mr.returnDesc.startsWith("L")
                        && !mr.ownerDesc.startsWith("Ljava/") && !mr.ownerDesc.startsWith("Landroid/")) {
                    callsAdapterGetItem = true;
                }
            }
            if (callsGetHeight && callsArrGet && callsAdapterGetItem) {
                matched = m.name;
                matchCount++;
            }
        }
        return matchCount == 1 ? matched : null;
    }

    private static String findOpenSearchMethod(
            DexScanner scanner,
            String chatActDesc,
            String paramDesc,
            String rawName) {
        if (MappingContext.hasMethodNamed(scanner, chatActDesc, rawName)) {
            return rawName;
        }
        String single = scanner.findSingleMethod(chatActDesc, false, "V", paramDesc);
        if (single != null) {
            return single;
        }
        String bestName = null;
        int bestBoolWrites = 0;
        boolean tie = false;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !paramDesc.equals(m.paramDescs[0])
                    || m.getInsnsSize() < 100) {
                continue;
            }
            Set<String> boolFields = new HashSet<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    chatActDesc, m.name, m.paramDescs, chatActDesc)) {
                if ("Z".equals(wf.typeDesc)) {
                    boolFields.add(wf.name);
                }
            }
            int count = boolFields.size();
            if (count > bestBoolWrites) {
                bestBoolWrites = count;
                bestName = m.name;
                tie = false;
            } else if (count == bestBoolWrites && count > 0) {
                tie = true;
            }
        }
        return (!tie && bestBoolWrites >= 2) ? bestName : null;
    }

    public static void resolveChatActivityThemeDelegate(
            MappingContext ctx,
            DexScanner scanner,
            String chatActDesc) {
        Map<String, List<String>> candidateFields = new LinkedHashMap<>();
        for (DexScanner.FieldInfo f : scanner.getFields(chatActDesc)) {
            if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")) continue;
            if (f.typeDesc.startsWith("Ljava/") || f.typeDesc.startsWith("Landroid/")
                    || f.typeDesc.startsWith("Lorg/telegram/tgnet/")) {
                continue;
            }
            candidateFields.computeIfAbsent(f.typeDesc, k -> new ArrayList<>()).add(f.name);
        }

        String tlObjectDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
        boolean hasTlObject = tlObjectDesc != null && scanner.getSuperClass(tlObjectDesc) != null;
        String knownWpDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$WallPaper");
        boolean hasKnownWp = scanner.getSuperClass(knownWpDesc) != null
                || MappingContext.hasClass(scanner, knownWpDesc);

        String tdDesc = null;
        String thisFld = null;
        String curWpFld = null;
        String wpFld = null;
        String resolvedWpDesc = null;
        String getDrawableM = null;
        String setBgM = null;
        String loadWpM = null;
        String themeFldType = null;

        for (String cand : candidateFields.keySet()) {
            String fThis = scanner.findSingleField(cand, false, chatActDesc);
            if (fThis == null && MappingContext.hasFieldNamed(scanner, cand, "activity")) {
                // ExteraGram/AyuGram leak fix: WeakReference<ChatActivity> activity field
                for (DexScanner.FieldInfo f : scanner.getFields(cand)) {
                    if (!f.isStatic && "activity".equals(f.name) && "Ljava/lang/ref/WeakReference;".equals(f.typeDesc)) {
                        fThis = "activity";
                        break;
                    }
                }
            }
            String fCurWp = MappingContext.hasFieldNamed(scanner, cand, "backgroundDrawable")
                    ? "backgroundDrawable"
                    : scanner.findSingleField(cand, false, "Landroid/graphics/drawable/Drawable;");
            if (fThis == null || fCurWp == null) continue;

            String mGet = MappingContext.hasZeroArgMethodNamed(scanner, cand, "getWallpaperDrawable")
                    ? "getWallpaperDrawable"
                    : scanner.findSingleMethod(cand, false, "Landroid/graphics/drawable/Drawable;");
            String mSet = scanner.findSingleMethod(cand, false, "V", "Landroid/graphics/drawable/Drawable;");
            if (mGet == null || mSet == null) continue;

            DexScanner.MethodInfo exactNamed = null;
            DexScanner.MethodInfo bestLoad = null;
            DexScanner.MethodInfo bestLoad4 = null;
            int matchCount = 0;
            for (DexScanner.MethodInfo m : scanner.getMethods(cand)) {
                if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                boolean is3 = m.paramDescs.length == 3 && "Z".equals(m.paramDescs[2]);
                boolean is4 = m.paramDescs.length == 4 && "Z".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3]);
                if (!is3 && !is4) continue;
                String themeCand = m.paramDescs[0];
                String wpCand = m.paramDescs[1];
                if (hasKnownWp) {
                    if (!knownWpDesc.equals(wpCand)) continue;
                } else {
                    if (wpCand == null || !wpCand.startsWith("L")
                            || wpCand.startsWith("Ljava/") || wpCand.startsWith("Landroid/")) {
                        continue;
                    }
                    if (hasTlObject && !scanner.isSubclassOf(wpCand, tlObjectDesc)) continue;
                    if (!MappingContext.hasFieldNamed(scanner, cand, "wallpaper")
                            && scanner.findSingleField(cand, false, wpCand) == null) continue;
                    if (themeCand == null || !themeCand.startsWith("L")
                            || (!MappingContext.hasFieldNamed(scanner, cand, "chatTheme")
                                    && scanner.findSingleField(cand, false, themeCand) == null)) {
                        continue;
                    }
                }
                if (is3) {
                    matchCount++;
                    if ("loadWallpaper".equals(m.name)) {
                        exactNamed = m;
                        break;
                    }
                    if (bestLoad == null || m.getInsnsSize() > bestLoad.getInsnsSize()) {
                        bestLoad = m;
                    }
                } else if (is4) {
                    if ("setupChatTheme".equals(m.name)) {
                        bestLoad4 = m;
                    } else if (bestLoad4 == null
                            || (!"setupChatTheme".equals(bestLoad4.name) && m.getInsnsSize() > bestLoad4.getInsnsSize())) {
                        bestLoad4 = m;
                    }
                }
            }
            DexScanner.MethodInfo chosenLoad = exactNamed != null ? exactNamed
                    : (bestLoad != null ? bestLoad : bestLoad4);
            if (chosenLoad == null) continue;
            if (exactNamed == null && bestLoad != null && matchCount > 1 && chosenLoad.getInsnsSize() < 100) {
                continue;
            }
            String wpCand = chosenLoad.paramDescs[1];
            String fWp = MappingContext.hasFieldNamed(scanner, cand, "wallpaper")
                    ? "wallpaper"
                    : scanner.findSingleField(cand, false, wpCand);
            if (fWp == null) continue;

            tdDesc = cand;
            thisFld = fThis;
            curWpFld = fCurWp;
            wpFld = fWp;
            resolvedWpDesc = wpCand;
            getDrawableM = mGet;
            setBgM = mSet;
            loadWpM = chosenLoad.name;
            themeFldType = chosenLoad.paramDescs[0];
            break;
        }

        if (tdDesc == null) return;

        if (!hasKnownWp && resolvedWpDesc != null) {
            ctx.addClass("org.telegram.tgnet.TLRPC$WallPaper", resolvedWpDesc);
        }
        ctx.addClass(ClassNames.CHAT_ACTIVITY_THEME_DELEGATE, tdDesc);
        ctx.addField("ChatActivity$ThemeDelegate", "this$0", thisFld);
        ctx.addField("ChatActivity$ThemeDelegate", "currentWallpaper", curWpFld);
        ctx.addField("ChatActivity$ThemeDelegate", "wallpaper", wpFld);
        ctx.addMethod("ChatActivity$ThemeDelegate", "getWallpaperDrawable", getDrawableM);
        ctx.addMethod("ChatActivity$ThemeDelegate", "setBackgroundDrawable", setBgM);
        ctx.addMethod("ChatActivity$ThemeDelegate", "loadWallpaper", loadWpM);

        if (themeFldType != null && themeFldType.startsWith("L")) {
            String curThemeFld = MappingContext.hasFieldNamed(scanner, tdDesc, "chatTheme")
                    ? "chatTheme"
                    : scanner.findSingleField(tdDesc, false, themeFldType);
            if (curThemeFld != null) {
                ctx.addField("ChatActivity$ThemeDelegate", "currentTheme", curThemeFld);
            }
        }

        String themeDesc = ctx.resolvedDescOrRaw(ClassNames.THEME);
        String cachedWpM = ctx.methodMap.get("Theme#getCachedWallpaper");
        String reloadM = null;
        if (MappingContext.hasZeroArgMethodNamed(scanner, tdDesc, "reloadWallpaper")) {
            reloadM = "reloadWallpaper";
        } else {
            for (DexScanner.MethodInfo m : scanner.getMethods(tdDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                boolean callsSetBg = false;
                boolean callsCachedWp = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(tdDesc, m.name, m.paramDescs, null)) {
                    if (tdDesc.equals(ref.ownerDesc) && setBgM.equals(ref.name)
                            && ref.paramDescs.length == 1
                            && "Landroid/graphics/drawable/Drawable;".equals(ref.paramDescs[0])) {
                        callsSetBg = true;
                    } else if (themeDesc.equals(ref.ownerDesc)
                            && ((cachedWpM != null && cachedWpM.equals(ref.name))
                                    || ("Landroid/graphics/drawable/Drawable;".equals(ref.returnDesc)
                                            && ref.paramDescs.length == 0))) {
                        callsCachedWp = true;
                    }
                }
                if (callsSetBg && callsCachedWp) {
                    reloadM = m.name;
                    break;
                }
            }
        }
        if (reloadM != null) {
            ctx.addMethod("ChatActivity$ThemeDelegate", "reloadWallpaper", reloadM);
        }

        List<String> caFields = candidateFields.get(tdDesc);
        if (caFields != null && !caFields.isEmpty()) {
            String chosenField = null;
            if (caFields.contains("themeDelegate")) {
                chosenField = "themeDelegate";
            } else if (caFields.size() == 1) {
                chosenField = caFields.get(0);
            } else {
                Set<String> readInSetBg = new HashSet<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        tdDesc, setBgM, new String[]{"Landroid/graphics/drawable/Drawable;"}, chatActDesc)) {
                    readInSetBg.add(rf.name);
                }
                for (String fName : caFields) {
                    if (!readInSetBg.contains(fName)) {
                        chosenField = fName;
                        break;
                    }
                }
            }
            if (chosenField != null) {
                ctx.addField("ChatActivity", "themeDelegate", chosenField);
            }
        }
    }

    public static String resolveScrollToMessageIdMethod(DexScanner scanner, String chatActDesc) {
        if (MappingContext.hasMethodNamed(scanner, chatActDesc, "scrollToMessageId")) {
            return "scrollToMessageId";
        }
        String sixArg = scanner.findSingleMethod(chatActDesc, false, "V", "I", "I", "Z", "I", "Z", "I");
        if (sixArg != null) return sixArg;

        String reorderedSixArg = scanner.findSingleMethod(chatActDesc, false, "V", "I", "I", "I", "I", "Z", "Z");
        return reorderedSixArg;
    }

    public static String resolveJumpToDateMethod(DexScanner scanner, String chatActDesc, String msgCtrlDesc) {
        if (MappingContext.hasMethodNamed(scanner, chatActDesc, "jumpToDate")) {
            return "jumpToDate";
        }
        String match = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"I".equals(m.paramDescs[0])) {
                continue;
            }
            boolean callsLoadMessages = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    chatActDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if ("V".equals(ref.returnDesc) && ref.paramDescs.length >= 10) {
                    callsLoadMessages = true;
                    break;
                }
            }
            if (callsLoadMessages) {
                if (match != null && !match.equals(m.name)) {
                    return null;
                }
                match = m.name;
            }
        }
        return match;
    }

}
