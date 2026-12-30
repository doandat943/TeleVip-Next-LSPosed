package com.magiii.televipnext.telegram.obfuscate.auto.ui;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves ChatActivity UI targets: pinned message view, forward panel, pull-up, spoilers, confirm hooks, and auto-split.
 */
public final class UiChatResolver {

    private UiChatResolver() {}

    public static void resolveChatPinnedMessageView(MappingContext ctx, DexScanner scanner, String chatActDesc) {
        // Resolve updatePinnedMessageView first: unique ~3600-3800 insn (I,Z)V or (Z,I)V method on ChatActivity.
        DexScanner.MethodInfo bestUpdate = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2) continue;
            boolean matchSig = ("I".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1]))
                    || ("Z".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1]));
            if (!matchSig) continue;
            if ("updatePinnedMessageView".equals(m.name)) {
                bestUpdate = m;
                break;
            }
            if (m.getInsnsSize() >= 1000
                    && (bestUpdate == null || m.getInsnsSize() > bestUpdate.getInsnsSize())) {
                bestUpdate = m;
            }
        }
        if (bestUpdate == null) return;

        ctx.addMethod("ChatActivity", "updatePinnedMessageView", bestUpdate.name);

        Set<String> updFlReads = new LinkedHashSet<>();
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                chatActDesc, bestUpdate.name, bestUpdate.paramDescs, chatActDesc)) {
            if (!rf.isStatic && scanner.isSubclassOf(rf.typeDesc, "Landroid/widget/FrameLayout;")) {
                updFlReads.add(rf.name);
            }
        }

        Set<String> upd0VCalls = new LinkedHashSet<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                chatActDesc, bestUpdate.name, bestUpdate.paramDescs, chatActDesc)) {
            if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                upd0VCalls.add(ref.name);
            }
        }

        String createPinnedName = null;
        String pinnedFieldName = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if (!upd0VCalls.contains(m.name)) continue;
            String matchedField = null;
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(chatActDesc, m.name, new String[0], chatActDesc)) {
                if (updFlReads.contains(wf.name)) {
                    if ("pinnedMessageView".equals(wf.name)) {
                        matchedField = wf.name;
                        break;
                    }
                    if (matchedField == null) {
                        matchedField = wf.name;
                    }
                }
            }
            if (matchedField != null) {
                boolean preferThis = createPinnedName == null
                        || "createPinnedMessageView".equals(m.name)
                        || ("pinnedMessageView".equals(matchedField) && !"pinnedMessageView".equals(pinnedFieldName));
                if (preferThis) {
                    createPinnedName = m.name;
                    pinnedFieldName = matchedField;
                    if ("createPinnedMessageView".equals(m.name) && "pinnedMessageView".equals(matchedField)) {
                        break;
                    }
                }
            }
        }

        if (createPinnedName != null) {
            ctx.addMethod("ChatActivity", "createPinnedMessageView", createPinnedName);
        }
        if (pinnedFieldName != null) {
            ctx.addField("ChatActivity", "pinnedMessageView", pinnedFieldName);
        }
    }

    public static void resolveChatForwardPanelTargets(MappingContext ctx, DexScanner scanner, String chatActDesc) {
        if (chatActDesc == null) return;
        DexScanner.MethodInfo showPanel = findChatShowFieldPanelMethod(scanner, chatActDesc);
        if (showPanel == null || showPanel.dex == null || showPanel.codeOff == 0) return;

        DexScanner.DexPart dex = showPanel.dex;
        ByteBuffer buf = dex.buf;
        int insnsSize = showPanel.getInsnsSize();
        int insnsOff = showPanel.codeOff + 16;
        int ansStrIdx = dex.findStringIndex("answered_");
        if (ansStrIdx < 0) return;

        int k = 0;
        int afterAnsIdx = -1;
        String fieldPanelShownFld = null;
        while (k < insnsSize) {
            int op = buf.getShort(insnsOff + k * 2) & 0xFF;
            int w = DexScanner.insnWidth(buf, insnsOff, k, insnsSize);
            if ((op == 0x1a || op == 0x1b) && k + 1 < insnsSize) {
                int sIdx = op == 0x1a
                        ? (buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF)
                        : buf.getInt(insnsOff + (k + 1) * 2);
                if (sIdx == ansStrIdx) {
                    afterAnsIdx = k + w;
                    break;
                }
            } else if ((op == 0x59 || op == 0x5d || op == 0x5f) && k + 1 < insnsSize) {
                String[] f = readDexField(dex, buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF);
                if (f != null && chatActDesc.equals(f[0])
                        && ("I".equals(f[1]) || "B".equals(f[1]) || "S".equals(f[1]))) {
                    fieldPanelShownFld = f[2];
                }
            }
            k += w;
        }
        if (afterAnsIdx < 0) return;

        String previewParamsFld = null;
        String enterViewFld = null;
        String setForceSendM = null;
        String waitingFld = null;
        String hideTopViewM = null;
        String topViewWasVisibleFld = null;

        String lastEnterViewCandidate = null;
        DexScanner.MethodRef lastChatSelfCallBeforeForceSend = null;
        String webPageDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_WEB_PAGE);
        k = afterAnsIdx;
        int steps = 0;
        while (k < insnsSize && steps < 90) {
            int op = buf.getShort(insnsOff + k * 2) & 0xFF;
            int w = DexScanner.insnWidth(buf, insnsOff, k, insnsSize);
            if (op == 0x5b && k + 1 < insnsSize) {
                String[] f = readDexField(dex, buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF);
                if (setForceSendM == null && f != null && chatActDesc.equals(f[0])
                        && lastChatSelfCallBeforeForceSend != null
                        && !webPageDesc.equals(f[1])) {
                    previewParamsFld = f[2];
                }
            } else if (op == 0x54 && k + 1 < insnsSize) {
                String[] f = readDexField(dex, buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF);
                if (f != null && chatActDesc.equals(f[0])) {
                    lastEnterViewCandidate = f[2];
                }
            } else if (op == 0x55 && k + 1 < insnsSize) {
                String[] f = readDexField(dex, buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF);
                if (waitingFld == null && setForceSendM != null && f != null && chatActDesc.equals(f[0])) {
                    waitingFld = f[2];
                }
            } else if ((op == 0x59 || op == 0x5d || op == 0x5f) && k + 1 < insnsSize) {
                String[] f = readDexField(dex, buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF);
                if (topViewWasVisibleFld == null && hideTopViewM != null && f != null
                        && chatActDesc.equals(f[0])
                        && ("I".equals(f[1]) || "B".equals(f[1]) || "S".equals(f[1]))) {
                    topViewWasVisibleFld = f[2];
                }
            } else if ((op == 0x6e || op == 0x70 || op == 0x71 || op == 0x74 || op == 0x76 || op == 0x77)
                    && k + 1 < insnsSize) {
                DexScanner.MethodRef ref = readDexMethod(dex, buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF);
                if (ref != null && "V".equals(ref.returnDesc)) {
                    if (setForceSendM == null && chatActDesc.equals(ref.ownerDesc) && ref.paramDescs.length >= 4) {
                        lastChatSelfCallBeforeForceSend = ref;
                    } else if (setForceSendM == null && !chatActDesc.equals(ref.ownerDesc)
                            && ref.paramDescs.length == 2
                            && "Z".equals(ref.paramDescs[0]) && "Z".equals(ref.paramDescs[1])) {
                        setForceSendM = ref.name;
                        enterViewFld = lastEnterViewCandidate;
                    } else if (hideTopViewM == null && waitingFld != null
                            && !chatActDesc.equals(ref.ownerDesc)
                            && ref.paramDescs.length == 1 && "Z".equals(ref.paramDescs[0])) {
                        hideTopViewM = ref.name;
                    }
                }
            }
            k += w;
            steps++;
        }

        if (previewParamsFld == null && lastChatSelfCallBeforeForceSend != null) {
            previewParamsFld = findPreviewParamsInForwardHelper(scanner, chatActDesc, lastChatSelfCallBeforeForceSend);
        }

        ctx.addMethod("ChatActivity", "showFieldPanel", showPanel.name);
        if (fieldPanelShownFld != null) ctx.addField("ChatActivity", "fieldPanelShown", fieldPanelShownFld);
        if (previewParamsFld != null) ctx.addField("ChatActivity", "messagePreviewParams", previewParamsFld);
        if (enterViewFld != null) ctx.addField("ChatActivity", "chatActivityEnterView", enterViewFld);
        if (waitingFld != null) ctx.addField("ChatActivity", "waitingForSendingMessageLoad", waitingFld);
        if (topViewWasVisibleFld != null) ctx.addField("ChatActivity", "topViewWasVisible", topViewWasVisibleFld);
        if (setForceSendM != null) ctx.addMethod("ChatActivityEnterView", "setForceShowSendButton", setForceSendM);
        if (hideTopViewM != null) ctx.addMethod("ChatActivityEnterView", "hideTopView", hideTopViewM);
    }

    public static void resolveChatPullUpTargets(
            MappingContext ctx, DexScanner scanner, String chatActDesc, String baseFragmentDesc) {
        if (chatActDesc == null) return;

        // 1. Resolve ChatPullingDownDrawable via its unique 7-param constructor:
        //    (int account, View fragmentView, long dialogId, int folderId, int filterId, long topicId, ResourcesProvider)
        String pullDrawDesc = "Lorg/telegram/ui/ChatPullingDownDrawable;";
        if (!MappingContext.hasClass(scanner, pullDrawDesc)) {
            pullDrawDesc = scanner.findClassByPredicate(null, (desc, fs, ms) -> {
                for (DexScanner.MethodInfo m : ms) {
                    if ("<init>".equals(m.name) && m.paramDescs.length == 7
                            && "I".equals(m.paramDescs[0])
                            && "Landroid/view/View;".equals(m.paramDescs[1])
                            && "J".equals(m.paramDescs[2])
                            && "I".equals(m.paramDescs[3])
                            && "I".equals(m.paramDescs[4])
                            && "J".equals(m.paramDescs[5])
                            && m.paramDescs[6].startsWith("L")) {
                        return true;
                    }
                }
                return false;
            });
        }
        String pullDrawFld = null;
        if (pullDrawDesc != null) {
            pullDrawFld = MappingContext.hasFieldNamed(scanner, chatActDesc, "pullingDownDrawable")
                    ? "pullingDownDrawable"
                    : scanner.findSingleField(chatActDesc, false, pullDrawDesc);
        }

        // 2. Resolve ChatActivity's GridLayoutManagerFixed inner class and scrollVerticallyBy(int, Recycler, State) -> int
        final String resolvedPullDrawDesc = pullDrawDesc;
        final String[] lmCls = new String[1];
        final String[] scrollMth = new String[1];
        final String[] thisFld = new String[1];
        final String[] offsetFld = new String[1];
        final String[] listViewFld = new String[1];
        final String[] isTopicFld = new String[1];
        final String[] visAnimFld = new String[1];
        final String[] visAnimSetM = new String[1];

        scanner.findClassByPredicate(null, (desc, fs, ms) -> {
            String outerFld = null;
            for (DexScanner.FieldInfo f : fs) {
                if (!f.isStatic && chatActDesc.equals(f.typeDesc)) {
                    outerFld = f.name;
                    break;
                }
            }
            if (outerFld == null) return false;
            for (DexScanner.MethodInfo m : ms) {
                if (m.isStatic || !"I".equals(m.returnDesc) || m.paramDescs.length != 3) continue;
                if (!"I".equals(m.paramDescs[0])
                        || !m.paramDescs[1].startsWith("L")
                        || !m.paramDescs[2].startsWith("L")) {
                    continue;
                }
                if (m.getInsnsSize() < 120) continue;
                boolean callsOverScroll = false;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        desc, m.name, m.paramDescs, "Landroid/view/View;")) {
                    if ("setOverScrollMode".equals(mr.name)) {
                        callsOverScroll = true;
                        break;
                    }
                }
                if (!callsOverScroll) continue;

                lmCls[0] = desc;
                scrollMth[0] = m.name;
                thisFld[0] = outerFld;

                // ChatActivity#pullingDownOffset (float field written directly or via synthetic accessor)
                if (MappingContext.hasFieldNamed(scanner, chatActDesc, "pullingDownOffset")) {
                    offsetFld[0] = "pullingDownOffset";
                } else {
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            desc, m.name, m.paramDescs, chatActDesc)) {
                        if ("F".equals(wf.typeDesc)) {
                            offsetFld[0] = wf.name;
                            break;
                        }
                    }
                    if (offsetFld[0] == null) {
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                desc, m.name, m.paramDescs, chatActDesc)) {
                            if (("V".equals(mr.returnDesc) || "F".equals(mr.returnDesc))
                                    && mr.paramDescs.length == 2
                                    && chatActDesc.equals(mr.paramDescs[0])
                                    && "F".equals(mr.paramDescs[1])) {
                                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                        chatActDesc, mr.name, mr.paramDescs, chatActDesc)) {
                                    if ("F".equals(wf.typeDesc)) {
                                        offsetFld[0] = wf.name;
                                        break;
                                    }
                                }
                                if (offsetFld[0] != null) break;
                            }
                        }
                    }
                }

                // ChatActivity#chatListView (ViewGroup subclass read directly or via synthetic accessor)
                if (MappingContext.hasFieldNamed(scanner, chatActDesc, "chatListView")) {
                    listViewFld[0] = "chatListView";
                } else {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            desc, m.name, m.paramDescs, chatActDesc)) {
                        if (rf.typeDesc.startsWith("L")
                                && scanner.isSubclassOf(rf.typeDesc, "Landroid/view/ViewGroup;")) {
                            listViewFld[0] = rf.name;
                            break;
                        }
                    }
                    if (listViewFld[0] == null) {
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                desc, m.name, m.paramDescs, chatActDesc)) {
                            if (mr.paramDescs.length == 1
                                    && chatActDesc.equals(mr.paramDescs[0])
                                    && mr.returnDesc.startsWith("L")
                                    && scanner.isSubclassOf(mr.returnDesc, "Landroid/view/ViewGroup;")) {
                                List<DexScanner.FieldInfo> sr = scanner.getReadInstanceFieldsInMethod(
                                        chatActDesc, mr.name, mr.paramDescs, chatActDesc);
                                if (!sr.isEmpty()) {
                                    listViewFld[0] = sr.get(0).name;
                                    break;
                                }
                            }
                        }
                    }
                }

                // Ordered bytecode scan for ChatActivity#isTopic and optional BoolAnimator visibility field
                if (MappingContext.hasFieldNamed(scanner, chatActDesc, "isTopic")) {
                    isTopicFld[0] = "isTopic";
                }
                if (m.dex != null && m.codeOff != 0) {
                    DexScanner.DexPart dex = m.dex;
                    ByteBuffer buf = dex.buf;
                    int insnsSize = m.getInsnsSize();
                    int insnsOff = m.codeOff + 16;
                    boolean sawSuper = false;
                    boolean sawOverScroll = false;
                    String lastZAfterSuper = null;
                    String visCandidateFld = null;
                    String visCandidateType = null;
                    int k = 0;
                    while (k < insnsSize) {
                        int op = buf.getShort(insnsOff + k * 2) & 0xFF;
                        int w = DexScanner.insnWidth(buf, insnsOff, k, insnsSize);
                        if (op == 0x6f || op == 0x75) {
                            sawSuper = true;
                        } else if (op == 0x55 && k + 1 < insnsSize && sawSuper && !sawOverScroll) {
                            String[] f = readDexField(dex, buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF);
                            if (f != null && chatActDesc.equals(f[0]) && "Z".equals(f[1])) {
                                lastZAfterSuper = f[2];
                            }
                        } else if (op == 0x54 && k + 1 < insnsSize && sawOverScroll) {
                            String[] f = readDexField(dex, buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF);
                            if (f != null && chatActDesc.equals(f[0])
                                    && f[1].startsWith("L")
                                    && !f[1].equals(resolvedPullDrawDesc)
                                    && !f[2].equals(listViewFld[0])
                                    && !scanner.isSubclassOf(f[1], "Landroid/view/ViewGroup;")
                                    && !scanner.isSubclassOf(f[1], "Landroid/view/View;")) {
                                visCandidateFld = f[2];
                                visCandidateType = f[1];
                            }
                        } else if ((op == 0x6e || op == 0x70 || op == 0x71 || op == 0x74 || op == 0x76 || op == 0x77)
                                && k + 1 < insnsSize) {
                            DexScanner.MethodRef ref = readDexMethod(dex, buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF);
                            if (ref != null) {
                                if ("Landroid/view/View;".equals(ref.ownerDesc)
                                        && "setOverScrollMode".equals(ref.name)) {
                                    sawOverScroll = true;
                                } else if (sawSuper && !sawOverScroll && isTopicFld[0] == null
                                        && resolvedPullDrawDesc != null
                                        && resolvedPullDrawDesc.equals(ref.ownerDesc)
                                        && "V".equals(ref.returnDesc) && ref.paramDescs.length == 0
                                        && lastZAfterSuper != null) {
                                    isTopicFld[0] = lastZAfterSuper;
                                } else if (sawOverScroll && chatActDesc.equals(ref.ownerDesc)
                                        && ref.paramDescs.length == 1
                                        && chatActDesc.equals(ref.paramDescs[0])
                                        && ref.returnDesc.startsWith("L")
                                        && !ref.returnDesc.equals(resolvedPullDrawDesc)
                                        && !scanner.isSubclassOf(ref.returnDesc, "Landroid/view/ViewGroup;")
                                        && !scanner.isSubclassOf(ref.returnDesc, "Landroid/view/View;")) {
                                    List<DexScanner.FieldInfo> sr = scanner.getReadInstanceFieldsInMethod(
                                            chatActDesc, ref.name, ref.paramDescs, chatActDesc);
                                    if (!sr.isEmpty()) {
                                        visCandidateFld = sr.get(0).name;
                                        visCandidateType = sr.get(0).typeDesc;
                                    }
                                } else if (sawOverScroll && "V".equals(ref.returnDesc)
                                        && ref.paramDescs.length == 2
                                        && "Z".equals(ref.paramDescs[0])
                                        && "Z".equals(ref.paramDescs[1])
                                        && visCandidateFld != null
                                        && ref.ownerDesc.equals(visCandidateType)) {
                                    visAnimFld[0] = visCandidateFld;
                                    visAnimSetM[0] = ref.name;
                                }
                            }
                        }
                        k += w;
                    }
                    if (isTopicFld[0] == null && lastZAfterSuper != null) {
                        isTopicFld[0] = lastZAfterSuper;
                    }
                }
                return true;
            }
            return false;
        });

        if (lmCls[0] != null) {
            ctx.addClass(ClassNames.CHAT_LAYOUT_MANAGER, lmCls[0]);
            if (scrollMth[0] != null) {
                ctx.addMethod("ChatActivity$ChatLayoutManager", "scrollVerticallyBy", scrollMth[0]);
            }
            if (thisFld[0] != null) {
                ctx.addField("ChatActivity$ChatLayoutManager", "this$0", thisFld[0]);
            }
        }
        if (offsetFld[0] != null) {
            ctx.addField("ChatActivity", "pullingDownOffset", offsetFld[0]);
        }
        if (listViewFld[0] != null) {
            ctx.addField("ChatActivity", "chatListView", listViewFld[0]);
            resolveRecyclerViewInvalidateItemDecorations(ctx, scanner, chatActDesc, listViewFld[0]);
        }
        if (isTopicFld[0] != null) {
            ctx.addField("ChatActivity", "isTopic", isTopicFld[0]);
        }
        if (visAnimFld[0] != null && visAnimSetM[0] != null) {
            ctx.addField("ChatActivity", "animatorPullingDownContainerVisibility", visAnimFld[0]);
            ctx.addMethod("ChatPullingDownVisAnimator", "setValue", visAnimSetM[0]);
        }

        // 3. Optional secondary guard: ChatActivity#animateToNextChat()V
        if (pullDrawFld != null && baseFragmentDesc != null) {
            String animMth = null;
            if (MappingContext.hasZeroArgMethodNamed(scanner, chatActDesc, "animateToNextChat")) {
                animMth = "animateToNextChat";
            } else {
                for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                    boolean isInst0 = !m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0;
                    boolean isStatic1 = m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && chatActDesc.equals(m.paramDescs[0]);
                    if (!isInst0 && !isStatic1) continue;
                    boolean readsPull = false;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            chatActDesc, m.name, m.paramDescs, chatActDesc)) {
                        if (pullDrawFld.equals(rf.name)) {
                            readsPull = true;
                            break;
                        }
                    }
                    if (!readsPull) continue;
                    boolean callsPresent = false;
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            chatActDesc, m.name, m.paramDescs, null)) {
                        if ("Z".equals(mr.returnDesc) && mr.paramDescs.length == 2
                                && baseFragmentDesc.equals(mr.paramDescs[0])
                                && "Z".equals(mr.paramDescs[1])) {
                            callsPresent = true;
                            break;
                        }
                    }
                    if (callsPresent) {
                        animMth = m.name;
                        if (isInst0) break;
                    }
                }
            }
            if (animMth != null) {
                ctx.addMethod("ChatActivity", "animateToNextChat", animMth);
            }
        }
    }

    private static void resolveRecyclerViewInvalidateItemDecorations(
            MappingContext ctx, DexScanner scanner, String chatActDesc, String chatListViewField) {
        if (chatActDesc == null || chatListViewField == null) return;
        String listTypeDesc = null;
        for (DexScanner.FieldInfo f : scanner.getFields(chatActDesc)) {
            if (!f.isStatic && chatListViewField.equals(f.name)) {
                listTypeDesc = f.typeDesc;
                break;
            }
        }
        String cur = listTypeDesc;
        for (int hop = 0; hop < 8 && cur != null; hop++) {
            if (MappingContext.hasZeroArgMethodNamed(scanner, cur, "invalidateItemDecorations")) {
                ctx.addMethod("RecyclerView", "invalidateItemDecorations", "invalidateItemDecorations");
                return;
            }
            String m = scanner.findMethodByString(
                    cur, "Cannot invalidate item decorations during a scroll or layout", false, "V");
            if (m != null) {
                ctx.addMethod("RecyclerView", "invalidateItemDecorations", m);
                return;
            }
            cur = scanner.getSuperClass(cur);
        }
    }

    private static DexScanner.MethodInfo findChatShowFieldPanelMethod(DexScanner scanner, String chatActDesc) {
        DexScanner.MethodInfo best = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length < 8) continue;
            if (!"Z".equals(m.paramDescs[0])) continue;
            boolean hasList = false;
            for (String p : m.paramDescs) {
                if ("Ljava/util/ArrayList;".equals(p)) {
                    hasList = true;
                    break;
                }
            }
            if (!hasList || !m.usesString("answered_")) continue;
            if (best == null || m.getInsnsSize() > best.getInsnsSize()) {
                best = m;
            }
        }
        return best;
    }

    private static String findPreviewParamsInForwardHelper(
            DexScanner scanner, String chatActDesc, DexScanner.MethodRef helperRef) {
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (!m.name.equals(helperRef.name) || !Arrays.equals(m.paramDescs, helperRef.paramDescs)) continue;
            if (m.dex == null || m.codeOff == 0) continue;
            DexScanner.DexPart dex = m.dex;
            ByteBuffer buf = dex.buf;
            int insnsSize = m.getInsnsSize();
            if (insnsSize <= 0) continue;
            int insnsOff = m.codeOff + 16;
            int k = 0;
            boolean sawFwd = false;
            while (k < insnsSize) {
                int op = buf.getShort(insnsOff + k * 2) & 0xFF;
                int w = DexScanner.insnWidth(buf, insnsOff, k, insnsSize);
                if (!sawFwd && (op == 0x6e || op == 0x70 || op == 0x71 || op == 0x74 || op == 0x76 || op == 0x77)
                        && k + 1 < insnsSize) {
                    DexScanner.MethodRef ref = readDexMethod(dex, buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF);
                    if (ref != null && chatActDesc.equals(ref.ownerDesc) && ref.paramDescs.length >= 4
                            && "Ljava/util/ArrayList;".equals(ref.paramDescs[0])) {
                        sawFwd = true;
                    }
                } else if (sawFwd && op == 0x5b && k + 1 < insnsSize) {
                    String[] f = readDexField(dex, buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF);
                    if (f != null && chatActDesc.equals(f[0])) {
                        return f[2];
                    }
                }
                k += w;
            }
        }
        return null;
    }

    private static DexScanner.MethodRef readDexMethod(DexScanner.DexPart part, int mIdx) {
        if (mIdx < 0 || mIdx >= part.methSz) return null;
        int cIdx = part.buf.getShort(part.methOff + mIdx * 8) & 0xFFFF;
        int pIdx = part.buf.getShort(part.methOff + mIdx * 8 + 2) & 0xFFFF;
        int nIdx = part.buf.getInt(part.methOff + mIdx * 8 + 4);
        return new DexScanner.MethodRef(part.getType(cIdx), part.getString(nIdx),
                part.getProtoParams(pIdx), part.getProtoReturn(pIdx));
    }

    private static String[] readDexField(DexScanner.DexPart part, int fIdx) {
        if (fIdx < 0 || fIdx >= part.fieldSz) return null;
        int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
        int tIdx = part.buf.getShort(part.fieldOff + fIdx * 8 + 2) & 0xFFFF;
        int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
        return new String[]{part.getType(cIdx), part.getType(tIdx), part.getString(nIdx)};
    }

    public static void resolveSpoilerTargets(MappingContext ctx, DexScanner scanner) {
        // 1. SpoilerEffect + master 8-arg addSpoilers(View, Layout, int, int, Spanned, Stack, List|ArrayList, ArrayList)
        String seDesc = null;
        String addSpoilersMethod = null;
        String stvName = ctx.classMap.get(ClassNames.SPOILERS_TEXT_VIEW);
        if (stvName != null) {
            String stvDesc = DexScanner.javaToDesc(stvName);
            outerSe:
            for (DexScanner.MethodInfo m : scanner.getMethods(stvDesc)) {
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(stvDesc, m.name, m.paramDescs, null)) {
                    if (mr.paramDescs.length == 8 && "Ljava/util/Stack;".equals(mr.paramDescs[5])) {
                        for (DexScanner.MethodInfo sm : scanner.getMethods(mr.ownerDesc)) {
                            if (isMasterAddSpoilersSignature(sm)) {
                                seDesc = mr.ownerDesc;
                                addSpoilersMethod = sm.name;
                                break outerSe;
                            }
                        }
                    }
                }
            }
        }
        if (seDesc == null) {
            final String[] found = new String[2];
            scanner.findClassByPredicate(null, (desc, fs, ms) -> {
                for (DexScanner.MethodInfo m : ms) {
                    if (isMasterAddSpoilersSignature(m)) {
                        found[0] = desc;
                        found[1] = m.name;
                        return true;
                    }
                }
                return false;
            });
            seDesc = found[0];
            addSpoilersMethod = found[1];
        }
        if (seDesc != null) {
            ctx.addClass(ClassNames.SPOILER_EFFECT, seDesc);
            if (addSpoilersMethod != null) {
                ctx.addMethod("SpoilerEffect", "addSpoilers", addSpoilersMethod);
            }
        }

        // 2. MessageObject: hasMediaSpoilers(), needDrawBluredPreview(), isHiddenSensitive(), TLRPC$MessageMedia.spoiler
        String moDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE_OBJECT);
        String mediaDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$MessageMedia");
        String mcDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
        String hmsMethod = null;
        if (moDesc != null && mediaDesc != null && mcDesc != null) {
            List<DexScanner.MethodInfo> moMethods = scanner.getMethods(moDesc);
            Map<String, DexScanner.MethodInfo> zeroBoolMethods = new HashMap<>();
            for (DexScanner.MethodInfo m : moMethods) {
                if (!m.isStatic && m.paramDescs.length == 0 && "Z".equals(m.returnDesc)) {
                    zeroBoolMethods.put(m.name, m);
                }
            }
            for (DexScanner.MethodInfo m : zeroBoolMethods.values()) {
                int sz = m.getInsnsSize();
                if (sz < 20 || sz > 120) continue;
                List<DexScanner.FieldInfo> rf = scanner.getReadInstanceFieldsInMethod(moDesc, m.name, m.paramDescs, mediaDesc);
                String zField = null;
                for (DexScanner.FieldInfo f : rf) {
                    if ("Z".equals(f.typeDesc)) {
                        if ("spoiler".equals(f.name)) {
                            zField = f.name;
                            break;
                        }
                        if (zField == null) zField = f.name;
                    }
                }
                if (zField == null) continue;
                String blurMethod = null;
                String sensMethod = null;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(moDesc, m.name, m.paramDescs, moDesc)) {
                    if (mr.paramDescs.length != 0 || !"Z".equals(mr.returnDesc)) continue;
                    DexScanner.MethodInfo callee = zeroBoolMethods.get(mr.name);
                    if (callee == null) continue;
                    if (blurMethod == null && callsMathMaxRecursive(scanner, moDesc, moMethods, callee, 1)) {
                        blurMethod = callee.name;
                    }
                    if (sensMethod == null && callee.getInsnsSize() <= 45
                            && !scanner.getCalledMethodsInMethod(moDesc, callee.name, callee.paramDescs, mcDesc).isEmpty()) {
                        sensMethod = callee.name;
                    }
                }
                if (blurMethod != null && sensMethod != null) {
                    hmsMethod = m.name;
                    ctx.addMethod("MessageObject", "hasMediaSpoilers", hmsMethod);
                    ctx.addMethod("MessageObject", "needDrawBluredPreview", blurMethod);
                    ctx.addMethod("MessageObject", "isHiddenSensitive", sensMethod);
                    ctx.addField("TLRPC$MessageMedia", "spoiler", zField);

                    // tgnet-obfuscated fallback (e.g. Nekogram): resolve TLRPC$MessageMedia#ttl_seconds
                    // from needDrawBluredPreview() and MessageObject#isSecretMedia() from ttl + ttl_seconds.
                    String ttlSec = ctx.fieldMap.get("TLRPC$MessageMedia#ttl_seconds");
                    if (ttlSec == null) {
                        Set<String> blurMediaInts = new HashSet<>();
                        for (DexScanner.FieldInfo fi : scanner.getReadInstanceFieldsInMethod(
                                moDesc, blurMethod, new String[0], mediaDesc)) {
                            if ("I".equals(fi.typeDesc)) {
                                blurMediaInts.add(fi.name);
                            }
                        }
                        if (blurMediaInts.size() == 1) {
                            ttlSec = blurMediaInts.iterator().next();
                            ctx.addField("TLRPC$MessageMedia", "ttl_seconds", ttlSec);
                        }
                    }
                    if (ttlSec != null && !ctx.methodMap.containsKey("MessageObject#isSecretMedia")) {
                        String msgDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
                        String msgTtl = ctx.fieldMap.get("TLRPC$Message#ttl");
                        DexScanner.MethodInfo bestSecMedia = null;
                        for (DexScanner.MethodInfo cand : zeroBoolMethods.values()) {
                            if (blurMethod.equals(cand.name)) continue;
                            boolean readsTtlSec = false;
                            for (DexScanner.FieldInfo fi : scanner.getReadInstanceFieldsInMethod(
                                    moDesc, cand.name, cand.paramDescs, mediaDesc)) {
                                if (ttlSec.equals(fi.name) && "I".equals(fi.typeDesc)) {
                                    readsTtlSec = true;
                                    break;
                                }
                            }
                            if (!readsTtlSec) continue;
                            boolean readsMsgTtl = false;
                            if (msgDesc != null && msgTtl != null) {
                                for (DexScanner.FieldInfo fi : scanner.getReadInstanceFieldsInMethod(
                                        moDesc, cand.name, cand.paramDescs, msgDesc)) {
                                    if (msgTtl.equals(fi.name) && "I".equals(fi.typeDesc)) {
                                        readsMsgTtl = true;
                                        break;
                                    }
                                }
                            }
                            if (readsMsgTtl && (bestSecMedia == null || cand.getInsnsSize() < bestSecMedia.getInsnsSize())) {
                                bestSecMedia = cand;
                            }
                        }
                        if (bestSecMedia != null) {
                            ctx.addMethod("MessageObject", "isSecretMedia", bestSecMedia.name);
                        }
                    }
                    break;
                }
            }
        }

        // 3. SendMessagesHelper.retrySendMessage & ChatActivityEnterView (decoupled from hmsMethod/doneEditingMessage)
        if (hmsMethod != null && moDesc != null) {
            String smhDesc = ctx.resolvedDescOrRaw(ClassNames.SEND_MESSAGES_HELPER);
            if (smhDesc != null) {
                outerRetry:
                for (DexScanner.MethodInfo m : scanner.getMethods(smhDesc)) {
                    if (!isRetrySendMessageSignature(m, moDesc)) {
                        continue;
                    }
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(smhDesc, m.name, m.paramDescs, moDesc)) {
                        if (hmsMethod.equals(mr.name) && mr.paramDescs.length == 0 && "Z".equals(mr.returnDesc)) {
                            ctx.addMethod("SendMessagesHelper", "retrySendMessage", m.name);
                            break outerRetry;
                        }
                    }
                }
            }
        }

        List<String> enterViewCandidates = new ArrayList<>();
        if (MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/ChatActivityEnterView;")) {
            enterViewCandidates.add("Lorg/telegram/ui/Components/ChatActivityEnterView;");
        }
        String caDesc = ctx.resolvedDescOrRaw(ClassNames.CHAT_ACTIVITY);
        String evField = ctx.fieldMap.get("ChatActivity#chatActivityEnterView");
        if (caDesc != null && evField != null) {
            for (DexScanner.FieldInfo f : scanner.getFields(caDesc)) {
                if (evField.equals(f.name)) {
                    String cur = f.typeDesc;
                    for (int hop = 0; hop < 3 && cur != null && !cur.startsWith("Landroid/"); hop++) {
                        if (!enterViewCandidates.contains(cur)) enterViewCandidates.add(cur);
                        cur = scanner.getSuperClass(cur);
                    }
                    break;
                }
            }
        }
        String resolvedEnterViewDesc = null;
        if (hmsMethod != null && moDesc != null) {
            outerEv:
            for (String cand : enterViewCandidates) {
                for (DexScanner.MethodInfo m : scanner.getMethods(cand)) {
                    if (!m.isStatic && "V".equals(m.returnDesc)
                            && (m.paramDescs.length == 0 || (m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])))
                            && m.getInsnsSize() >= 200) {
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(cand, m.name, m.paramDescs, moDesc)) {
                            if (hmsMethod.equals(mr.name) && mr.paramDescs.length == 0 && "Z".equals(mr.returnDesc)) {
                                resolvedEnterViewDesc = cand;
                                ctx.addMethod("ChatActivityEnterView", "doneEditingMessage", m.name);
                                break outerEv;
                            }
                        }
                    }
                }
            }
        }
        if (resolvedEnterViewDesc == null && !enterViewCandidates.isEmpty()) {
            for (String cand : enterViewCandidates) {
                if (!scanner.getMethods(cand).isEmpty()) {
                    resolvedEnterViewDesc = cand;
                    break;
                }
            }
        }
        if (resolvedEnterViewDesc != null) {
            ctx.addClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW, resolvedEnterViewDesc);
            resolveChatEnterViewConfirmHooks(ctx, scanner, resolvedEnterViewDesc);
            resolveChatEnterViewReplaceWithText(ctx, scanner, resolvedEnterViewDesc);
        }

        // 4. NotificationsController.replaceSpoilers(MessageObject) -> String
        String ncDesc = ctx.resolvedDescOrRaw(ClassNames.NOTIFICATIONS_CONTROLLER);
        if (ncDesc != null && moDesc != null) {
            List<DexScanner.MethodInfo> ncMethods = scanner.getMethods(ncDesc);
            for (DexScanner.MethodInfo m : ncMethods) {
                if (m.paramDescs.length == 1 && moDesc.equals(m.paramDescs[0])
                        && "Ljava/lang/String;".equals(m.returnDesc)) {
                    int sz = m.getInsnsSize();
                    if (sz >= 10 && sz <= 200 && usesStringBuilderReplaceRecursive(scanner, ncDesc, ncMethods, m, 1)) {
                        ctx.addMethod("NotificationsController", "replaceSpoilers", m.name);
                        break;
                    }
                }
            }
        }
    }

    private static boolean isRetrySendMessageSignature(DexScanner.MethodInfo m, String moDesc) {
        if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 3) return false;
        boolean hasLong = false;
        boolean hasBool = false;
        boolean hasMsgObj = false;
        for (String p : m.paramDescs) {
            if ("J".equals(p)) hasLong = true;
            else if ("Z".equals(p)) hasBool = true;
            else if (moDesc.equals(p)) hasMsgObj = true;
        }
        return hasLong && hasBool && hasMsgObj;
    }

    private static boolean isMasterAddSpoilersSignature(DexScanner.MethodInfo m) {
        if (!m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 8) return false;
        return "Landroid/view/View;".equals(m.paramDescs[0])
                && "Landroid/text/Layout;".equals(m.paramDescs[1])
                && "I".equals(m.paramDescs[2])
                && "I".equals(m.paramDescs[3])
                && "Landroid/text/Spanned;".equals(m.paramDescs[4])
                && "Ljava/util/Stack;".equals(m.paramDescs[5])
                && ("Ljava/util/List;".equals(m.paramDescs[6]) || "Ljava/util/ArrayList;".equals(m.paramDescs[6]))
                && "Ljava/util/ArrayList;".equals(m.paramDescs[7]);
    }

    private static boolean callsMathMaxRecursive(
            DexScanner scanner,
            String ownerDesc,
            List<DexScanner.MethodInfo> ownerMethods,
            DexScanner.MethodInfo m,
            int depth) {
        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, "Ljava/lang/Math;")) {
            if ("max".equals(mr.name)) return true;
        }
        if (depth > 0) {
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, ownerDesc)) {
                if ("Z".equals(mr.returnDesc) && mr.paramDescs.length <= 1) {
                    for (DexScanner.MethodInfo sub : ownerMethods) {
                        if (sub.name.equals(mr.name)
                                && java.util.Arrays.equals(sub.paramDescs, mr.paramDescs)
                                && "Z".equals(sub.returnDesc)
                                && callsMathMaxRecursive(scanner, ownerDesc, ownerMethods, sub, depth - 1)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean usesStringBuilderReplaceRecursive(
            DexScanner scanner,
            String ownerDesc,
            List<DexScanner.MethodInfo> ownerMethods,
            DexScanner.MethodInfo m,
            int depth) {
        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, "Ljava/lang/StringBuilder;")) {
            if ("replace".equals(mr.name) || "setCharAt".equals(mr.name)) return true;
        }
        if (depth > 0) {
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, ownerDesc)) {
                if ("Ljava/lang/String;".equals(mr.returnDesc)) {
                    for (DexScanner.MethodInfo sub : ownerMethods) {
                        if (sub.name.equals(mr.name)
                                && java.util.Arrays.equals(sub.paramDescs, mr.paramDescs)
                                && "Ljava/lang/String;".equals(sub.returnDesc)
                                && usesStringBuilderReplaceRecursive(scanner, ownerDesc, ownerMethods, sub, depth - 1)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static void resolveChatEnterViewConfirmHooks(
            MappingContext ctx, DexScanner scanner, String enterViewDesc) {
        if (enterViewDesc == null) return;

        String docDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_DOCUMENT);
        DexScanner.MethodInfo stickerMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(enterViewDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)
                    || m.name.startsWith("lambda$") || m.name.startsWith("$r8$lambda")) {
                continue;
            }
            int len = m.paramDescs.length;
            if (len != 7 && len != 8 && len != 9) continue;
            if (docDesc.equals(m.paramDescs[0])
                    && "Ljava/lang/String;".equals(m.paramDescs[1])
                    && "Ljava/lang/Object;".equals(m.paramDescs[2])
                    && "Z".equals(m.paramDescs[4])
                    && "Z".equals(m.paramDescs[5])
                    && "I".equals(m.paramDescs[6])
                    && (len == 7 || ("I".equals(m.paramDescs[7]) && (len == 8 || "Z".equals(m.paramDescs[8]))))) {
                if (stickerMethod == null || "onStickerSelected".equals(m.name)
                        || (len > stickerMethod.paramDescs.length && !"onStickerSelected".equals(stickerMethod.name))) {
                    stickerMethod = m;
                }
                if ("onStickerSelected".equals(m.name)) break;
            }
        }
        if (stickerMethod != null) {
            ctx.addMethod("ChatActivityEnterView", "onStickerSelected", stickerMethod.name);
        }

        // ChatActivityEnterView#setCommand(MessageObject, String, boolean, boolean)V
        String msgObjDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE_OBJECT);
        if (msgObjDesc != null) {
            DexScanner.MethodInfo setCmdMethod = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(enterViewDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc)
                        || m.name.startsWith("lambda$") || m.name.startsWith("$r8$lambda")) {
                    continue;
                }
                if (m.paramDescs.length == 4
                        && msgObjDesc.equals(m.paramDescs[0])
                        && "Ljava/lang/String;".equals(m.paramDescs[1])
                        && "Z".equals(m.paramDescs[2])
                        && "Z".equals(m.paramDescs[3])) {
                    setCmdMethod = m;
                    if ("setCommand".equals(m.name)) break;
                }
            }
            if (setCmdMethod != null) {
                ctx.addMethod("ChatActivityEnterView", "setCommand", setCmdMethod.name);
            }
        }

        // ChatActivityEnterView#dialog_id (long)
        String dialogIdField = MappingContext.hasFieldNamed(scanner, enterViewDesc, "dialog_id")
                ? "dialog_id" : null;
        if (dialogIdField == null && stickerMethod != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    enterViewDesc, stickerMethod.name, stickerMethod.paramDescs, enterViewDesc)) {
                if ("J".equals(rf.typeDesc)) {
                    dialogIdField = rf.name;
                    break;
                }
            }
        }
        if (dialogIdField != null) {
            ctx.addField("ChatActivityEnterView", "dialog_id", dialogIdField);
        }

        // ChatActivityEnterView's EmojiViewDelegate inner class + onGifSelected (leaf 9/10-arg preferred)
        final String[] foundDelegate = new String[1];
        final String[] foundOuterField = new String[1];
        final String[] foundGifMethod = new String[1];
        scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (desc.equals(enterViewDesc)) return false;
            String outerFld = null;
            for (DexScanner.FieldInfo f : fields) {
                if (!f.isStatic && enterViewDesc.equals(f.typeDesc)) {
                    outerFld = f.name;
                    break;
                }
            }
            if (outerFld == null) return false;

            DexScanner.MethodInfo bestLeaf = null;
            DexScanner.MethodInfo fallback6 = null;
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic || !"V".equals(m.returnDesc)
                        || m.name.startsWith("lambda$") || m.name.startsWith("$r8$lambda")
                        || m.name.contains("AddCaption")) {
                    continue;
                }
                int len = m.paramDescs.length;
                if (len != 6 && len != 9 && len != 10) continue;
                if (!"Landroid/view/View;".equals(m.paramDescs[0])
                        || !"Ljava/lang/Object;".equals(m.paramDescs[1])
                        || !"Ljava/lang/String;".equals(m.paramDescs[2])
                        || !"Ljava/lang/Object;".equals(m.paramDescs[3])
                        || !"Z".equals(m.paramDescs[4])
                        || !"I".equals(m.paramDescs[5])) {
                    continue;
                }
                if (len == 6) {
                    if (fallback6 == null || "onGifSelected".equals(m.name)
                            || (!"onGifSelected".equals(fallback6.name) && m.getInsnsSize() > fallback6.getInsnsSize())) {
                        fallback6 = m;
                    }
                    continue;
                }
                if (!"I".equals(m.paramDescs[6])) continue;
                boolean isLeaf9 = (len == 9 && m.paramDescs[7].startsWith("L") && "Z".equals(m.paramDescs[8]));
                boolean isLeaf10 = (len == 10 && "Z".equals(m.paramDescs[7])
                        && m.paramDescs[8].startsWith("L") && "Z".equals(m.paramDescs[9]));
                if (isLeaf9 || isLeaf10) {
                    if (bestLeaf == null || "onGifSelected".equals(m.name)
                            || (len > bestLeaf.paramDescs.length && !"onGifSelected".equals(bestLeaf.name))) {
                        bestLeaf = m;
                    }
                }
            }
            if (bestLeaf != null) {
                foundDelegate[0] = desc;
                foundOuterField[0] = outerFld;
                foundGifMethod[0] = bestLeaf.name;
                return true;
            }
            if (fallback6 != null && foundDelegate[0] == null) {
                foundDelegate[0] = desc;
                foundOuterField[0] = outerFld;
                foundGifMethod[0] = fallback6.name;
            }
            return false;
        });

        if (foundDelegate[0] != null) {
            ctx.addClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW_EMOJI_DELEGATE, foundDelegate[0]);
            ctx.addField("ChatActivityEnterView$EmojiViewDelegate", "outerEnterView", foundOuterField[0]);
            ctx.addMethod("ChatActivityEnterView$EmojiViewDelegate", "onGifSelected", foundGifMethod[0]);
        }
    }

    private static void resolveChatEnterViewReplaceWithText(
            MappingContext ctx, DexScanner scanner, String enterViewDesc) {
        if (enterViewDesc == null) return;
        DexScanner.MethodInfo best = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(enterViewDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 4 || m.codeOff == 0) {
                continue;
            }
            boolean standardSig = "I".equals(m.paramDescs[0])
                    && "I".equals(m.paramDescs[1])
                    && "Ljava/lang/CharSequence;".equals(m.paramDescs[2])
                    && "Z".equals(m.paramDescs[3]);
            boolean reorderedSig = "Ljava/lang/CharSequence;".equals(m.paramDescs[0])
                    && "I".equals(m.paramDescs[1])
                    && "I".equals(m.paramDescs[2])
                    && "Z".equals(m.paramDescs[3]);
            if (!standardSig && !reorderedSig) continue;

            boolean callsSsbReplace = false;
            boolean callsSetText = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    enterViewDesc, m.name, m.paramDescs, null)) {
                if ("Landroid/text/SpannableStringBuilder;".equals(ref.ownerDesc)
                        && "replace".equals(ref.name)) {
                    callsSsbReplace = true;
                } else if ("Landroid/widget/TextView;".equals(ref.ownerDesc)
                        && "setText".equals(ref.name)) {
                    callsSetText = true;
                }
                if (callsSsbReplace && callsSetText) break;
            }
            if (!callsSsbReplace || !callsSetText) continue;

            if ("replaceWithText".equals(m.name) && standardSig) {
                best = m;
                break;
            }
            if (best == null || (standardSig && !"I".equals(best.paramDescs[0]))) {
                best = m;
            }
        }
        if (best != null) {
            ctx.addMethod("ChatActivityEnterView", "replaceWithText", best.name);
            String msgEditTextField = MappingContext.hasFieldNamed(scanner, enterViewDesc, "messageEditText")
                    ? "messageEditText" : null;
            if (msgEditTextField == null) {
                String candidate = null;
                boolean ambiguous = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        enterViewDesc, best.name, best.paramDescs, enterViewDesc)) {
                    if (rf.isStatic || rf.typeDesc == null) continue;
                    if ("Landroid/widget/EditText;".equals(rf.typeDesc)
                            || scanner.isSubclassOf(rf.typeDesc, "Landroid/widget/EditText;")) {
                        if (candidate == null) {
                            candidate = rf.name;
                        } else if (!candidate.equals(rf.name)) {
                            ambiguous = true;
                            break;
                        }
                    }
                }
                if (!ambiguous) {
                    msgEditTextField = candidate;
                }
            }
            if (msgEditTextField != null) {
                ctx.addField("ChatActivityEnterView", "messageEditText", msgEditTextField);
            }
        }
    }

    /**
     * Resolves Auto-Split Long Messages targets across supported Telegram clients:
     * <ul>
     *     <li>{@code ChatActivityEnterView$SplitOwner} + {@code #splitMethod} (standalone
     *     {@code processSendingText}, R8-inlined {@code sendMessageInternal}, or synthetic Runnable)</li>
     *     <li>{@code ChatActivityEnterView#supportsSendingNewEntities}</li>
     *     <li>{@code MessagesController#getMaxMessageLength} + {@code #maxMessageLength}</li>
     *     <li>{@code SendMessageParams#effect_id}, {@code payStars}, {@code replyQuote}, {@code replyToStoryItem}</li>
     * </ul>
     */
    public static void resolveAutoSplitTargets(MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        String enterViewDesc = ctx.resolvedDescOrRaw(ClassNames.CHAT_ACTIVITY_ENTER_VIEW);
        String paramsDesc = ctx.resolvedDescOrRaw(ClassNames.SEND_MESSAGE_PARAMS);
        String tlObjDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
        if (enterViewDesc == null || paramsDesc == null) return;

        // 1. SendMessageParams#replyQuote & #replyToStoryItem via applyStoryToSendMessageParams(SendMessageParams)->V
        if (MappingContext.hasFieldNamed(scanner, paramsDesc, "replyQuote")) {
            ctx.addField("SendMessageParams", "replyQuote", "replyQuote");
        }
        if (MappingContext.hasFieldNamed(scanner, paramsDesc, "replyToStoryItem")) {
            ctx.addField("SendMessageParams", "replyToStoryItem", "replyToStoryItem");
        }
        if (!ctx.fieldMap.containsKey("SendMessageParams#replyQuote")
                || !ctx.fieldMap.containsKey("SendMessageParams#replyToStoryItem")) {
            for (DexScanner.MethodInfo m : scanner.getMethods(enterViewDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                        || !paramsDesc.equals(m.paramDescs[0]) || m.codeOff == 0) {
                    continue;
                }
                String storyField = null;
                String quoteField = null;
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        enterViewDesc, m.name, m.paramDescs, paramsDesc)) {
                    if (!wf.typeDesc.startsWith("L") || wf.typeDesc.startsWith("Ljava/")) continue;
                    if (tlObjDesc != null && scanner.isSubclassOf(wf.typeDesc, tlObjDesc)) {
                        if (storyField == null) storyField = wf.name;
                    } else {
                        if (quoteField == null) quoteField = wf.name;
                    }
                }
                if (storyField != null && quoteField != null) {
                    ctx.addField("SendMessageParams", "replyToStoryItem", storyField);
                    ctx.addField("SendMessageParams", "replyQuote", quoteField);
                    break;
                }
            }
        }

        // 2. Locate splitOwner & splitMethod: method with const 300 + subSequence + isWhitespace + SendMessageParams.ofText
        String ofTextName = ctx.methodMap.get("SendMessageParams#ofText");
        String splitOwnerDesc = null;
        DexScanner.MethodInfo splitMethod = null;

        for (DexScanner.MethodInfo m : scanner.getMethods(enterViewDesc)) {
            if (isAutoSplitMethod(scanner, enterViewDesc, m, paramsDesc, ofTextName)) {
                if (splitMethod == null || m.getInsnsSize() > splitMethod.getInsnsSize()) {
                    splitOwnerDesc = enterViewDesc;
                    splitMethod = m;
                }
            }
        }

        // Fallback (Nekogram): synthetic Runnable run()V holding a ChatActivityEnterView field
        if (splitMethod == null) {
            final String[] foundOwner = new String[1];
            final DexScanner.MethodInfo[] foundMethod = new DexScanner.MethodInfo[1];
            scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                boolean hasEnterViewField = false;
                for (DexScanner.FieldInfo f : fields) {
                    if (!f.isStatic && enterViewDesc.equals(f.typeDesc)) {
                        hasEnterViewField = true;
                        break;
                    }
                }
                if (!hasEnterViewField) return false;
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                            && isAutoSplitMethod(scanner, desc, m, paramsDesc, ofTextName)) {
                        foundOwner[0] = desc;
                        foundMethod[0] = m;
                        return true;
                    }
                }
                return false;
            });
            splitOwnerDesc = foundOwner[0];
            splitMethod = foundMethod[0];
        }

        if (splitOwnerDesc != null && splitMethod != null) {
            ctx.addClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW_SPLIT_OWNER, splitOwnerDesc);
            ctx.addMethod("ChatActivityEnterViewSplitOwner", "splitMethod", splitMethod.name);

            // 3. SendMessageParams#effect_id & #payStars: 1st & 2nd long fields written on paramsDesc inside splitMethod
            if (MappingContext.hasFieldNamed(scanner, paramsDesc, "effect_id")) {
                ctx.addField("SendMessageParams", "effect_id", "effect_id");
            }
            if (MappingContext.hasFieldNamed(scanner, paramsDesc, "payStars")) {
                ctx.addField("SendMessageParams", "payStars", "payStars");
            }
            if (!ctx.fieldMap.containsKey("SendMessageParams#effect_id")
                    || !ctx.fieldMap.containsKey("SendMessageParams#payStars")) {
                List<String> longs = new ArrayList<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        splitOwnerDesc, splitMethod.name, splitMethod.paramDescs, paramsDesc)) {
                    if ("J".equals(wf.typeDesc) && !longs.contains(wf.name)) {
                        longs.add(wf.name);
                    }
                }
                if (longs.size() >= 1 && !ctx.fieldMap.containsKey("SendMessageParams#effect_id")) {
                    ctx.addField("SendMessageParams", "effect_id", longs.get(0));
                }
                if (longs.size() >= 2 && !ctx.fieldMap.containsKey("SendMessageParams#payStars")) {
                    ctx.addField("SendMessageParams", "payStars", longs.get(1));
                }
            }

            // 4. ChatActivityEnterView#supportsSendingNewEntities: first CAEV.()Z called 1..4 calls after
            //    Emoji.parseEmojis(CharSequence, [I)->ArrayList inside splitMethod
            if (MappingContext.hasMethodNamed(scanner, enterViewDesc, "supportsSendingNewEntities")) {
                ctx.addMethod("ChatActivityEnterView", "supportsSendingNewEntities", "supportsSendingNewEntities");
            } else {
                List<DexScanner.MethodRef> allCalls = scanner.getCalledMethodsInMethod(
                        splitOwnerDesc, splitMethod.name, splitMethod.paramDescs, null);
                for (int i = 0; i < allCalls.size(); i++) {
                    DexScanner.MethodRef mr = allCalls.get(i);
                    if ("Ljava/util/ArrayList;".equals(mr.returnDesc)
                            && mr.paramDescs.length == 2
                            && "Ljava/lang/CharSequence;".equals(mr.paramDescs[0])
                            && "[I".equals(mr.paramDescs[1])) {
                        for (int j = i + 1; j < Math.min(allCalls.size(), i + 30); j++) {
                            DexScanner.MethodRef next = allCalls.get(j);
                            if (enterViewDesc.equals(next.ownerDesc)
                                    && next.paramDescs.length == 0
                                    && "Z".equals(next.returnDesc)) {
                                ctx.addMethod("ChatActivityEnterView", "supportsSendingNewEntities", next.name);
                                break;
                            }
                        }
                        if (ctx.methodMap.containsKey("ChatActivityEnterView#supportsSendingNewEntities")) {
                            break;
                        }
                    }
                }
            }

            // 5. MessagesController#getMaxMessageLength & #maxMessageLength
            if (msgCtrlDesc != null) {
                if (MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getMaxMessageLength")) {
                    ctx.addMethod("MessagesController", "getMaxMessageLength", "getMaxMessageLength");
                } else {
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            splitOwnerDesc, splitMethod.name, splitMethod.paramDescs, msgCtrlDesc)) {
                        if (mr.paramDescs.length == 0 && "I".equals(mr.returnDesc)) {
                            ctx.addMethod("MessagesController", "getMaxMessageLength", mr.name);
                            break;
                        }
                    }
                }

                if (MappingContext.hasFieldNamed(scanner, msgCtrlDesc, "maxMessageLength")) {
                    ctx.addField("MessagesController", "maxMessageLength", "maxMessageLength");
                } else {
                    String maxLenField = null;
                    for (DexScanner.MethodInfo mm : scanner.getMethods(msgCtrlDesc)) {
                        if (!mm.isStatic && mm.codeOff != 0 && mm.usesString("maxMessageLength")) {
                            DexScanner.FieldInfo fi = scanner.findInstanceFieldWrittenAfterString(
                                    msgCtrlDesc, mm.name, mm.paramDescs, "maxMessageLength", msgCtrlDesc, "I", 12);
                            if (fi != null) {
                                maxLenField = fi.name;
                                break;
                            }
                        }
                    }
                    if (maxLenField == null) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                splitOwnerDesc, splitMethod.name, splitMethod.paramDescs, msgCtrlDesc)) {
                            if ("I".equals(rf.typeDesc)) {
                                maxLenField = rf.name;
                                break;
                            }
                        }
                    }
                    if (maxLenField != null) {
                        ctx.addField("MessagesController", "maxMessageLength", maxLenField);
                    }
                }
            }
        }
    }

    private static boolean isAutoSplitMethod(
            DexScanner scanner,
            String ownerDesc,
            DexScanner.MethodInfo m,
            String paramsDesc,
            String ofTextName) {
        if (m.isStatic || m.codeOff == 0 || m.getInsnsSize() < 150) {
            return false;
        }
        boolean has300 = m.containsConstInt(300);
        boolean callsSubSeq = false;
        boolean callsWhitespace = false;
        boolean callsOfText = false;
        List<DexScanner.MethodRef> selfHelpers = null;
        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, null)) {
            if (!callsSubSeq && "subSequence".equals(mr.name)) {
                callsSubSeq = true;
            } else if (!callsWhitespace && "Ljava/lang/Character;".equals(mr.ownerDesc)
                    && "isWhitespace".equals(mr.name)) {
                callsWhitespace = true;
            } else if (!callsOfText && paramsDesc.equals(mr.ownerDesc)
                    && (ofTextName != null ? ofTextName.equals(mr.name) : "of".equals(mr.name))) {
                callsOfText = true;
            } else if (ownerDesc.equals(mr.ownerDesc) && "I".equals(mr.returnDesc)
                    && mr.paramDescs.length >= 2 && "Ljava/lang/CharSequence;".equals(mr.paramDescs[0])) {
                if (selfHelpers == null) selfHelpers = new ArrayList<>();
                selfHelpers.add(mr);
            }
            if (has300 && callsSubSeq && callsWhitespace && callsOfText) {
                return true;
            }
        }
        if (callsSubSeq && callsOfText && selfHelpers != null) {
            for (DexScanner.MethodRef h : selfHelpers) {
                for (DexScanner.MethodInfo hm : scanner.getMethods(ownerDesc)) {
                    if (!hm.name.equals(h.name) || !Arrays.equals(hm.paramDescs, h.paramDescs) || hm.codeOff == 0) {
                        continue;
                    }
                    boolean h300 = has300 || hm.containsConstInt(300);
                    boolean hWs = callsWhitespace;
                    if (!hWs) {
                        for (DexScanner.MethodRef hmr : scanner.getCalledMethodsInMethod(
                                ownerDesc, hm.name, hm.paramDescs, "Ljava/lang/Character;")) {
                            if ("isWhitespace".equals(hmr.name)) {
                                hWs = true;
                                break;
                            }
                        }
                    }
                    if (h300 && hWs) return true;
                }
            }
        }
        return false;
    }
}
