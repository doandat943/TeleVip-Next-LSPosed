package com.magiii.televipnext.telegram.obfuscate.auto.features;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves StoriesController, StoryItemHolder, DialogStoriesCell, and Profile stories mappings.
 */
public final class StoriesResolver {

    private StoriesResolver() {}

    public static void resolveStoryItemHolder(MappingContext ctx, DexScanner scanner) {
        String storyItemDesc = "Lorg/telegram/tgnet/tl/TL_stories$StoryItem;";
        final String[] allowMethodHolder = new String[1];
        String holderDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            int storyItemFields = 0;
            for (DexScanner.FieldInfo f : fields) {
                if (!f.isStatic && storyItemDesc.equals(f.typeDesc)) {
                    storyItemFields++;
                }
            }
            if (storyItemFields < 2) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0 && m.readsFieldNamed("noforwards")) {
                    allowMethodHolder[0] = m.name;
                    return true;
                }
            }
            return false;
        });
        if (holderDesc == null) {
            String tlObjDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
            // Obfuscated StoryItem / StoryItem#noforwards fallback:
            // Class has 3..35 fields, 2..25 methods, holds >= 2 fields of the same TLObject subclass (>=15 fields),
            // and has a 40..59-insn ()Z method reading >= 2 Z fields & a J field (allowScreenshots).
            holderDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (methods.size() < 2 || methods.size() > 25 || fields.size() < 3 || fields.size() > 35) {
                    return false;
                }
                Map<String, Integer> tlCounts = new HashMap<>();
                for (DexScanner.FieldInfo f : fields) {
                    if (!f.isStatic && f.typeDesc.startsWith("L")
                            && !f.typeDesc.startsWith("Ljava/") && !f.typeDesc.startsWith("Landroid/")
                            && scanner.isSubclassOf(f.typeDesc, tlObjDesc)
                            && scanner.getFields(f.typeDesc).size() >= 15) {
                        tlCounts.merge(f.typeDesc, 1, Integer::sum);
                    }
                }
                if (tlCounts.isEmpty()) return false;
                for (Integer cnt : tlCounts.values()) {
                    if (cnt < 2) continue;
                    for (DexScanner.MethodInfo m : methods) {
                        int sz = m.getInsnsSize();
                        if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                                && sz >= 40 && sz <= 59) {
                            int zReads = 0, jReads = 0;
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                    desc, m.name, new String[0], null)) {
                                if ("Z".equals(rf.typeDesc)) zReads++;
                                else if ("J".equals(rf.typeDesc)) jReads++;
                            }
                            if (zReads >= 2 && jReads >= 1) {
                                allowMethodHolder[0] = m.name;
                                return true;
                            }
                        }
                    }
                }
                return false;
            });
        }
        if (holderDesc != null && allowMethodHolder[0] != null) {
            ctx.addClass(ClassNames.STORY_ITEM_HOLDER, holderDesc);
            ctx.addMethod("PeerStoriesView$StoryItemHolder", "allowScreenshots", allowMethodHolder[0]);
            resolvePeerStoriesSaveMenu(ctx, scanner, holderDesc, allowMethodHolder[0]);
        }
    }

    private static void resolvePeerStoriesSaveMenu(
            MappingContext ctx, DexScanner scanner, String holderDesc, String allowMethod) {
        String tlObjDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
        String storyItemDesc = null;
        String storyItemField = null;
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                holderDesc, allowMethod, new String[0], holderDesc)) {
            if ("Lorg/telegram/tgnet/tl/TL_stories$StoryItem;".equals(rf.typeDesc)) {
                storyItemField = rf.name;
                storyItemDesc = rf.typeDesc;
                break;
            }
        }
        if (storyItemField == null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    holderDesc, allowMethod, new String[0], holderDesc)) {
                if (rf.typeDesc.startsWith("L")
                        && !rf.typeDesc.startsWith("Ljava/") && !rf.typeDesc.startsWith("Landroid/")
                        && scanner.isSubclassOf(rf.typeDesc, tlObjDesc)
                        && scanner.getFields(rf.typeDesc).size() >= 15) {
                    storyItemField = rf.name;
                    storyItemDesc = rf.typeDesc;
                    break;
                }
            }
        }
        if (storyItemField != null) {
            ctx.addField("PeerStoriesView$StoryItemHolder", "storyItem", storyItemField);
        }
        if (storyItemDesc != null) {
            ctx.addClass("org.telegram.tgnet.tl.TL_stories$StoryItem", storyItemDesc);
            String mediaField = null;
            if (MappingContext.hasFieldNamed(scanner, storyItemDesc, "media")) {
                mediaField = "media";
            } else {
                String msgMediaDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$MessageMedia");
                if (msgMediaDesc != null) {
                    mediaField = scanner.findSingleField(storyItemDesc, false, msgMediaDesc);
                }
            }
            if (mediaField != null) {
                ctx.addField("TL_stories$StoryItem", "media", mediaField);
            }
        }

        final String[] updMethodHolder = new String[1];
        String psvDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                        && "Z".equals(m.paramDescs[0]) && m.getInsnsSize() > 1500) {
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            desc, m.name, m.paramDescs, holderDesc)) {
                        if (allowMethod.equals(mr.name) && mr.paramDescs.length == 0
                                && "Z".equals(mr.returnDesc)) {
                            updMethodHolder[0] = m.name;
                            return true;
                        }
                    }
                }
            }
            return false;
        });
        if (psvDesc == null) return;

        ctx.addClass(ClassNames.PEER_STORIES_VIEW, psvDesc);
        String currentStoryField = scanner.findSingleField(psvDesc, false, holderDesc);
        if (currentStoryField != null) {
            ctx.addField("PeerStoriesView", "currentStory", currentStoryField);
        }

        // PeerStoriesView#updatePosition writes allowShare three times in sequence:
        // base -> allowScreenshots && isPublic -> pinned || !isExpired.
        String allowShareField = null;
        if (updMethodHolder[0] != null) {
            List<String> zWrites = new ArrayList<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    psvDesc, updMethodHolder[0], new String[]{"Z"}, psvDesc)) {
                if ("Z".equals(wf.typeDesc)) {
                    zWrites.add(wf.name);
                }
            }
            for (int i = 0; i + 2 < zWrites.size(); i++) {
                String candidate = zWrites.get(i);
                if (candidate.equals(zWrites.get(i + 1)) && candidate.equals(zWrites.get(i + 2))) {
                    allowShareField = candidate;
                    break;
                }
            }
        }
        if (allowShareField == null && MappingContext.hasFieldNamed(scanner, psvDesc, "allowShare")) {
            allowShareField = "allowShare";
        }
        if (allowShareField != null) {
            ctx.addField("PeerStoriesView", "allowShare", allowShareField);
        }

        final String finalPsvDesc = psvDesc;
        final String[] menuPsvFieldHolder = new String[1];
        final String[] menuOnCreateHolder = new String[1];
        final String[] menuParamDescHolder = new String[1];
        String menuDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            String psvFld = null;
            for (DexScanner.FieldInfo f : fields) {
                if (!f.isStatic && finalPsvDesc.equals(f.typeDesc)) {
                    psvFld = f.name;
                    break;
                }
            }
            if (psvFld == null) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                        && m.getInsnsSize() > 1000
                        && scanner.isSubclassOf(m.paramDescs[0], "Landroid/widget/FrameLayout;")) {
                    menuPsvFieldHolder[0] = psvFld;
                    menuOnCreateHolder[0] = m.name;
                    menuParamDescHolder[0] = m.paramDescs[0];
                    return true;
                }
            }
            return false;
        });
        if (menuDesc != null && menuOnCreateHolder[0] != null) {
            ctx.addClass(ClassNames.PEER_STORIES_VIEW_MENU, menuDesc);
            ctx.addField("PeerStoriesView$8", "this$0", menuPsvFieldHolder[0]);
            ctx.addMethod("PeerStoriesView$8", "onCreate", menuOnCreateHolder[0]);
            ctx.addClass(ClassNames.ACTION_BAR_POPUP_WINDOW_LAYOUT, menuParamDescHolder[0]);

            // Optional: PeerStoriesView#createStealthModeItem(ActionBarPopupWindowLayout)V
            // Distinguishes Stealth Mode from createQualityItem by checking currentStory read + UserConfig#isPremium().
            String ucDesc = ctx.resolvedDescOrRaw(ClassNames.USER_CONFIG);
            String isPremMethod = ctx.methodMap.getOrDefault("UserConfig#isPremium", "isPremium");
            if (currentStoryField != null && ucDesc != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(psvDesc)) {
                    boolean inst1 = !m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && menuParamDescHolder[0].equals(m.paramDescs[0]);
                    boolean stat2 = m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && psvDesc.equals(m.paramDescs[0])
                            && menuParamDescHolder[0].equals(m.paramDescs[1]);
                    if (!inst1 && !stat2) {
                        continue;
                    }
                    if (!m.readsFieldNamed(currentStoryField)) continue;
                    boolean callsPrem = false;
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            psvDesc, m.name, m.paramDescs, ucDesc)) {
                        if (isPremMethod.equals(mr.name) && mr.paramDescs.length == 0
                                && "Z".equals(mr.returnDesc)) {
                            callsPrem = true;
                            break;
                        }
                    }
                    if (callsPrem) {
                        ctx.addMethod("PeerStoriesView", "createStealthModeItem", m.name);
                        if (inst1) break;
                    }
                }
            }
        }
    }

    public static void resolveStoriesController(MappingContext ctx, DexScanner scanner) {
        String storiesCtrlDesc = scanner.findClassByStrings(null, null, "StoriesController loadAllStoriesForDialog ");
        if (storiesCtrlDesc == null) return;

        ctx.addClass(ClassNames.STORIES_CONTROLLER, storiesCtrlDesc);
        List<DexScanner.MethodInfo> scMethods = scanner.getMethods(storiesCtrlDesc);
        List<String> hasZeroMethods = new ArrayList<>();
        List<String> peerVoidMethods = new ArrayList<>();
        List<String> getPeerMethods = new ArrayList<>();
        Set<String> getPeerSet = new HashSet<>();
        DexScanner.MethodInfo bestHasForDialog = null;
        String storiesListDesc = null;
        String smlDesc = null;

        String chatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT);
        String storyItemDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.tl.TL_stories$StoryItem");
        String tlPeerDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$Peer");
        String tlObjDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
        String ucDesc = ctx.resolvedDescOrRaw(ClassNames.USER_CONFIG);
        String exactCanPostLong = null;
        String fallbackCanPostLong = null;
        String exactCanPostChat = null;
        List<DexScanner.MethodInfo> canPostChatCands = new ArrayList<>();
        DexScanner.MethodInfo fallbackHasSelf = null;
        DexScanner.MethodInfo fallbackHasForDialog = null;

        for (DexScanner.MethodInfo m : scMethods) {
            if (m.isStatic) continue;
            if (isPeerStoriesDesc(ctx, scanner, m.returnDesc) && m.paramDescs.length == 1 && "J".equals(m.paramDescs[0])) {
                getPeerMethods.add(m.name);
                getPeerSet.add(m.name);
            }
        }

        for (DexScanner.MethodInfo m : scMethods) {
            if (m.isStatic) continue;
            int sz = m.getInsnsSize();
            if ("Z".equals(m.returnDesc)) {
                if (m.paramDescs.length == 0) {
                    boolean readsList = false;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(storiesCtrlDesc, m.name, new String[0], storiesCtrlDesc)) {
                        if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                            readsList = true;
                            break;
                        }
                    }
                    boolean readsStories = m.readsFieldNamed("stories");
                    if (readsList) {
                        ctx.addMethod("StoriesController", "hasStories", m.name);
                        hasZeroMethods.add(m.name);
                    } else if (readsStories) {
                        ctx.addMethod("StoriesController", "hasSelfStories", m.name);
                        hasZeroMethods.add(m.name);
                    } else {
                        if (ucDesc != null && fallbackHasSelf == null && sz >= 25 && sz <= 90) {
                            boolean readsUcLong = false;
                            boolean readsPeerStoriesList = false;
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(storiesCtrlDesc, m.name, new String[0], null)) {
                                if (ucDesc.equals(rf.ownerDesc) && "J".equals(rf.typeDesc)) {
                                    readsUcLong = true;
                                } else if ("Ljava/util/ArrayList;".equals(rf.typeDesc)
                                        && isPeerStoriesDesc(ctx, scanner, rf.ownerDesc)) {
                                    readsPeerStoriesList = true;
                                }
                            }
                            if (readsUcLong && readsPeerStoriesList) {
                                fallbackHasSelf = m;
                            }
                        }
                        if (sz >= 40) {
                            hasZeroMethods.add(m.name);
                        }
                    }
                } else if (m.paramDescs.length == 1 && "J".equals(m.paramDescs[0])) {
                    if ("canPostStories".equals(m.name)) {
                        exactCanPostLong = m.name;
                    } else if (m.readsFieldNamed("stories")
                            && !m.checksInstanceOf("Lorg/telegram/tgnet/TLRPC$TL_messageMediaVideoStream;")) {
                        if (bestHasForDialog == null || sz < bestHasForDialog.getInsnsSize()) {
                            bestHasForDialog = m;
                        }
                    } else {
                        boolean callsGetPeer = false;
                        int selfLongBoolCalls = 0;
                        if (!getPeerSet.isEmpty()) {
                            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(storiesCtrlDesc, m.name, m.paramDescs, storiesCtrlDesc)) {
                                if (getPeerSet.contains(mr.name)) {
                                    callsGetPeer = true;
                                } else if ("Z".equals(mr.returnDesc) && mr.paramDescs.length == 1 && "J".equals(mr.paramDescs[0])
                                        && !m.name.equals(mr.name)) {
                                    selfLongBoolCalls++;
                                }
                            }
                        }
                        if (callsGetPeer && selfLongBoolCalls >= 2) {
                            // Obfuscated PeerStories#stories fallback (e.g. iMe, Nekogram)
                            boolean readsPeerStoriesList = false;
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(storiesCtrlDesc, m.name, m.paramDescs, null)) {
                                if ("Ljava/util/ArrayList;".equals(rf.typeDesc) && isPeerStoriesDesc(ctx, scanner, rf.ownerDesc)) {
                                    readsPeerStoriesList = true;
                                    break;
                                }
                            }
                            if (readsPeerStoriesList
                                    && (fallbackHasForDialog == null || sz < fallbackHasForDialog.getInsnsSize())) {
                                fallbackHasForDialog = m;
                            }
                        } else if (exactCanPostLong == null && fallbackCanPostLong == null && !getPeerSet.isEmpty()
                                && sz >= 60 && sz <= 90 && !m.readsFieldNamed("stories") && !callsGetPeer) {
                            fallbackCanPostLong = m.name;
                        }
                    }
                } else if (m.paramDescs.length == 1
                        && (chatDesc.equals(m.paramDescs[0]) || "Lorg/telegram/tgnet/TLRPC$Chat;".equals(m.paramDescs[0]))) {
                    if ("canPostStories".equals(m.name)) {
                        exactCanPostChat = m.name;
                    } else {
                        canPostChatCands.add(m);
                    }
                }
            } else if ("V".equals(m.returnDesc)) {
                if (m.paramDescs.length == 4
                        && m.paramDescs[0].startsWith("L")
                        && "Z".equals(m.paramDescs[1])
                        && "Z".equals(m.paramDescs[2])
                        && "Z".equals(m.paramDescs[3])
                        && sz > 200) {
                    ctx.addMethod("StoriesController", "processAllStoriesResponse", m.name);
                    Set<String> scLists = new LinkedHashSet<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(storiesCtrlDesc, m.name, m.paramDescs, storiesCtrlDesc)) {
                        if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                            scLists.add(rf.name);
                        }
                    }
                    if (!scLists.isEmpty()) {
                        ctx.addField("StoriesController", "storyListFields", String.join(",", scLists));
                    }
                } else if (m.paramDescs.length == 3
                        && "J".equals(m.paramDescs[0])
                        && (storyItemDesc.equals(m.paramDescs[1]) || "Lorg/telegram/tgnet/tl/TL_stories$StoryItem;".equals(m.paramDescs[1]))
                        && m.paramDescs[2].startsWith("L")
                        && !m.paramDescs[2].startsWith("Ljava/")
                        && !m.paramDescs[2].startsWith("Lorg/telegram/tgnet/")) {
                    ctx.addMethod("StoriesController", "sendReaction", m.name);
                } else if (m.paramDescs.length == 1
                        && (m.paramDescs[0].contains("TL_updateStory")
                                || isUpdateStoryDesc(scanner, m.paramDescs[0], tlObjDesc, tlPeerDesc, storyItemDesc))) {
                    ctx.addMethod("StoriesController", "processUpdate", m.name);
                } else if (m.paramDescs.length == 1 && isPeerStoriesDesc(ctx, scanner, m.paramDescs[0])
                        && sz >= 40 && sz <= 300) {
                    boolean readsList = false;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(storiesCtrlDesc, m.name, m.paramDescs, storiesCtrlDesc)) {
                        if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                            readsList = true;
                            break;
                        }
                    }
                    if (readsList) {
                        peerVoidMethods.add(m.name);
                    }
                }
            } else if (m.paramDescs.length == 4 && sz > 100 && m.returnDesc.startsWith("L")) {
                int nJ = 0, nI = 0, nZ = 0;
                for (String p : m.paramDescs) {
                    if ("J".equals(p)) nJ++;
                    else if ("I".equals(p)) nI++;
                    else if ("Z".equals(p)) nZ++;
                }
                if (nJ == 1 && nI == 2 && nZ == 1) {
                    storiesListDesc = m.returnDesc;
                }
            }
        }
        if (!ctx.methodMap.containsKey("StoriesController#hasSelfStories") && fallbackHasSelf != null) {
            ctx.addMethod("StoriesController", "hasSelfStories", fallbackHasSelf.name);
            if (!hasZeroMethods.contains(fallbackHasSelf.name)) {
                hasZeroMethods.add(fallbackHasSelf.name);
            }
        }
        if (bestHasForDialog == null && fallbackHasForDialog != null) {
            bestHasForDialog = fallbackHasForDialog;
        }

        String chosenCanPostLong = exactCanPostLong != null ? exactCanPostLong : fallbackCanPostLong;
        if (chosenCanPostLong != null) {
            ctx.addMethod("StoriesController", "canPostStories", chosenCanPostLong);
        }
        String chosenCanPostChat = exactCanPostChat;
        if (chosenCanPostChat == null && chosenCanPostLong != null) {
            for (DexScanner.MethodInfo cand : canPostChatCands) {
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        storiesCtrlDesc, cand.name, cand.paramDescs, storiesCtrlDesc)) {
                    if (chosenCanPostLong.equals(mr.name) && "Z".equals(mr.returnDesc)
                            && mr.paramDescs.length == 1 && "J".equals(mr.paramDescs[0])) {
                        chosenCanPostChat = cand.name;
                        break;
                    }
                }
                if (chosenCanPostChat != null) break;
            }
        }
        if (chosenCanPostChat == null && canPostChatCands.size() == 1) {
            chosenCanPostChat = canPostChatCands.get(0).name;
        }
        if (chosenCanPostChat != null) {
            ctx.addMethod("StoriesController", "canPostStoriesChat", chosenCanPostChat);
        }

        if (bestHasForDialog != null) {
            ctx.addMethod("StoriesController", "hasStoriesForDialog", bestHasForDialog.name);
        }
        if (!hasZeroMethods.isEmpty()) {
            ctx.addMethod("StoriesController", "hasStoriesAll", String.join(",", new LinkedHashSet<>(hasZeroMethods)));
        }
        if (!peerVoidMethods.isEmpty()) {
            ctx.addMethod("StoriesController", "peerListAddMethods", String.join(",", new LinkedHashSet<>(peerVoidMethods)));
        }
        if (!getPeerMethods.isEmpty()) {
            ctx.addMethod("StoriesController", "getPeerStoriesMethods", String.join(",", new LinkedHashSet<>(getPeerMethods)));
        }

        if (storiesListDesc != null) {
            ctx.addClass(ClassNames.STORIES_LIST, storiesListDesc);
            for (DexScanner.MethodInfo m : scanner.getMethods(storiesListDesc)) {
                if (m.isStatic) continue;
                int sz = m.getInsnsSize();
                if ("Z".equals(m.returnDesc) && m.paramDescs.length == 3 && sz > 100) {
                    int nZ = 0, nI = 0, nL = 0;
                    for (String p : m.paramDescs) {
                        if ("Z".equals(p)) nZ++;
                        else if ("I".equals(p)) nI++;
                        else if ("Ljava/util/List;".equals(p)) nL++;
                    }
                    if (nZ == 1 && nI == 1 && nL == 1) {
                        ctx.addMethod("StoriesList", "load", m.name);
                    }
                } else if ("I".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    List<DexScanner.FieldInfo> rfs = scanner.getReadInstanceFieldsInMethod(storiesListDesc, m.name, new String[0], storiesListDesc);
                    int nBool = 0, nInt = 0, nArr = 0;
                    boolean readsSet = false;
                    for (DexScanner.FieldInfo rf : rfs) {
                        if ("Z".equals(rf.typeDesc)) nBool++;
                        else if ("I".equals(rf.typeDesc)) nInt++;
                        else if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) nArr++;
                        if (rf.typeDesc.contains("Set;")) readsSet = true;
                    }
                    if (nBool >= 2 && nInt >= 1 && nArr >= 1) {
                        ctx.addMethod("StoriesList", "getCount", m.name);
                    } else if (sz <= 12 && readsSet) {
                        ctx.addMethod("StoriesList", "getLoadedCount", m.name);
                    }
                }
            }

            final String finalSlDesc = storiesListDesc;
            smlDesc = scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (desc, fields, methods) -> {
                if (methods.size() < 40) return false;
                for (DexScanner.FieldInfo f : fields) {
                    if (finalSlDesc.equals(f.typeDesc)) return true;
                }
                return false;
            });
            if (smlDesc != null) {
                ctx.addClass(ClassNames.SHARED_MEDIA_LAYOUT, smlDesc);
                if (MappingContext.hasZeroArgMethodNamed(scanner, smlDesc, "includeStories")) {
                    ctx.addMethod("SharedMediaLayout", "includeStories", "includeStories");
                } else {
                    String matchedIncludeStories = null;
                    for (int pass = 0; pass < 2 && matchedIncludeStories == null; pass++) {
                        int maxZc = pass == 0 ? 15 : 25;
                        for (DexScanner.MethodInfo m : scanner.getMethods(smlDesc)) {
                            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                                    || !"Z".equals(m.paramDescs[0]) || m.getInsnsSize() <= 1000) continue;
                            List<String> zc = new ArrayList<>();
                            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(smlDesc, m.name, m.paramDescs, smlDesc)) {
                                if ("Z".equals(mr.returnDesc) && mr.paramDescs.length == 0) {
                                    zc.add(mr.name);
                                }
                            }
                            if (zc.size() >= 8 && zc.size() <= maxZc) {
                                String m0 = zc.get(0);
                                String m1 = zc.get(1);
                                if (!m0.equals(m1) && !zc.get(2).equals(m0)) {
                                    int m0Count = 0;
                                    for (String z : zc) if (m0.equals(z)) m0Count++;
                                    boolean repeatedPair = false;
                                    for (int i = 3; i + 1 < zc.size(); i++) {
                                        if (m0.equals(zc.get(i)) && m1.equals(zc.get(i + 1))) {
                                            repeatedPair = true;
                                            break;
                                        }
                                    }
                                    if (m0Count >= 4 && repeatedPair) {
                                        matchedIncludeStories = m1;
                                        break;
                                    }
                                }
                            }
                        }
                    }
                    if (matchedIncludeStories != null) {
                        ctx.addMethod("SharedMediaLayout", "includeStories", matchedIncludeStories);
                    }
                }

                String fallbackApm = null;
                boolean resolvedPostText = false;
                for (DexScanner.MethodInfo m : scanner.getMethods(smlDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                            || !"Z".equals(m.paramDescs[0]) || m.getInsnsSize() <= 900) continue;
                    String apm = null, bc = null, bst = null;
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(smlDesc, m.name, m.paramDescs, null)) {
                        if (smlDesc.equals(mr.ownerDesc) && mr.paramDescs.length == 0
                                && ("Ljava/lang/CharSequence;".equals(mr.returnDesc)
                                || "Landroid/text/SpannableStringBuilder;".equals(mr.returnDesc))) {
                            apm = mr.name;
                        } else if (!smlDesc.equals(mr.ownerDesc) && "V".equals(mr.returnDesc)
                                && mr.paramDescs.length == 2
                                && "Ljava/lang/CharSequence;".equals(mr.paramDescs[0])
                                && "Z".equals(mr.paramDescs[1])) {
                            bc = mr.ownerDesc;
                            bst = mr.name;
                        }
                    }
                    if (apm != null && bc != null) {
                        ctx.addMethod("SharedMediaLayout", "addPostText", apm);
                        ctx.addClass(ClassNames.BUTTON_WITH_COUNTER_VIEW, bc);
                        ctx.addMethod("ButtonWithCounterView", "setText", bst);
                        resolvedPostText = true;
                        break;
                    }
                    if (fallbackApm == null && apm != null) {
                        fallbackApm = apm;
                    }
                }
                if (!resolvedPostText && fallbackApm != null) {
                    ctx.addMethod("SharedMediaLayout", "addPostText", fallbackApm);
                }
            }
        }

        final String finalStoriesCtrlDesc = storiesCtrlDesc;
        String dscDesc = scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (desc, fields, methods) -> {
            if (methods.size() < 20) return false;
            boolean hasSc = false, hasUpd = false;
            for (DexScanner.FieldInfo f : fields) {
                if (finalStoriesCtrlDesc.equals(f.typeDesc)) {
                    hasSc = true;
                    break;
                }
            }
            if (!hasSc) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1]) && m.getInsnsSize() > 200) {
                    hasUpd = true;
                    break;
                }
            }
            return hasUpd;
        });

        if (dscDesc != null) {
            ctx.addClass(ClassNames.DIALOG_STORIES_CELL, dscDesc);
            String dscSetOverscroll = null;
            String dscUpdateItems = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(dscDesc)) {
                if (m.isStatic) continue;
                if ("V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1]) && m.getInsnsSize() > 200) {
                    dscUpdateItems = m.name;
                    ctx.addMethod("DialogStoriesCell", "updateItems", m.name);
                } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 1 && "F".equals(m.paramDescs[0])) {
                    if ("setOverscroll".equals(m.name)) {
                        dscSetOverscroll = "setOverscroll";
                    } else if (dscSetOverscroll == null
                            && !isAndroidViewFloatOverride(m.name)
                            && m.getInsnsSize() >= 10
                            && callsInvalidate(scanner, dscDesc, m)) {
                        dscSetOverscroll = m.name;
                    }
                }
            }
            if (dscSetOverscroll != null) {
                ctx.addMethod("DialogStoriesCell", "setOverscroll", dscSetOverscroll);
            }

            String daJava = ctx.classMap.get(ClassNames.DIALOGS_ACTIVITY);
            if (daJava == null) daJava = ClassNames.DIALOGS_ACTIVITY;
            String daDesc = DexScanner.javaToDesc(daJava);

            String parentFragFld = scanner.findSingleField(dscDesc, false, daDesc);
            if (parentFragFld != null) {
                ctx.addField("DialogStoriesCell", "parentFragment", parentFragFld);
            }
            if (dscUpdateItems != null) {
                String currentTitleFld = MappingContext.hasFieldNamed(scanner, dscDesc, "currentTitle")
                        ? "currentTitle" : null;
                if (currentTitleFld == null) {
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            dscDesc, dscUpdateItems, new String[]{"Z", "Z"}, dscDesc)) {
                        if ("Ljava/lang/CharSequence;".equals(wf.typeDesc)) {
                            currentTitleFld = wf.name;
                            break;
                        }
                    }
                }
                if (currentTitleFld != null) {
                    ctx.addField("DialogStoriesCell", "currentTitle", currentTitleFld);
                }

                String titleViewFld = MappingContext.hasFieldNamed(scanner, dscDesc, "titleView")
                        ? "titleView" : null;
                String animSetValueMethod = null;
                String animFloatFld = null;
                List<DexScanner.MethodRef> dscSelfHelpers = new ArrayList<>();
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        dscDesc, dscUpdateItems, new String[]{"Z", "Z"}, null)) {
                    if (dscDesc.equals(mr.ownerDesc)) {
                        if ("V".equals(mr.returnDesc)
                                && ((mr.paramDescs.length == 2 && "Ljava/lang/CharSequence;".equals(mr.paramDescs[0]) && "Z".equals(mr.paramDescs[1]))
                                        || (mr.paramDescs.length == 1 && "Z".equals(mr.paramDescs[0])))) {
                            dscSelfHelpers.add(mr);
                        }
                        continue;
                    }
                    boolean isSetText3 = "V".equals(mr.returnDesc) && mr.paramDescs.length == 3
                            && "Ljava/lang/CharSequence;".equals(mr.paramDescs[0])
                            && "Z".equals(mr.paramDescs[1])
                            && "Z".equals(mr.paramDescs[2]);
                    boolean isSetText2 = "V".equals(mr.returnDesc) && mr.paramDescs.length == 2
                            && "Ljava/lang/CharSequence;".equals(mr.paramDescs[0])
                            && "Z".equals(mr.paramDescs[1]);
                    if (isSetText3 || isSetText2) {
                        if (isSetText3 || !ctx.methodMap.containsKey("AnimatedTextView#setText")) {
                            ctx.addMethod("AnimatedTextView", "setText", mr.name);
                        }
                        if (titleViewFld == null) {
                            titleViewFld = scanner.findSingleField(dscDesc, false, mr.ownerDesc);
                            if (titleViewFld == null) {
                                Set<String> readMatches = new LinkedHashSet<>();
                                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                        dscDesc, dscUpdateItems, new String[]{"Z", "Z"}, dscDesc)) {
                                    if (mr.ownerDesc.equals(rf.typeDesc)) {
                                        readMatches.add(rf.name);
                                    }
                                }
                                if (readMatches.size() == 1) {
                                    titleViewFld = readMatches.iterator().next();
                                }
                            }
                        }
                    } else if (animFloatFld == null && "V".equals(mr.returnDesc)
                            && mr.paramDescs.length == 2
                            && "Z".equals(mr.paramDescs[0])
                            && "Z".equals(mr.paramDescs[1])) {
                        String candFld = scanner.findSingleField(dscDesc, false, mr.ownerDesc);
                        if (candFld != null) {
                            animFloatFld = candFld;
                            animSetValueMethod = mr.name;
                        }
                    }
                }
                if (animFloatFld == null && !dscSelfHelpers.isEmpty()) {
                    // 1-hop helper fallback (e.g. Turrit DialogStoriesCell#updateTitleVisibility)
                    for (DexScanner.MethodRef helper : dscSelfHelpers) {
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                dscDesc, helper.name, helper.paramDescs, null)) {
                            if (dscDesc.equals(mr.ownerDesc)) continue;
                            if ("V".equals(mr.returnDesc) && mr.paramDescs.length == 2
                                    && "Z".equals(mr.paramDescs[0]) && "Z".equals(mr.paramDescs[1])
                                    && mr.ownerDesc.startsWith("L")
                                    && !mr.ownerDesc.startsWith("Landroid/") && !mr.ownerDesc.startsWith("Ljava/")) {
                                String candFld = scanner.findSingleField(dscDesc, false, mr.ownerDesc);
                                if (candFld != null) {
                                    animFloatFld = candFld;
                                    animSetValueMethod = mr.name;
                                    break;
                                }
                            }
                        }
                        if (animFloatFld != null) break;
                    }
                }
                if (titleViewFld != null) {
                    ctx.addField("DialogStoriesCell", "titleView", titleViewFld);
                }
                if (animFloatFld != null && animSetValueMethod != null) {
                    ctx.addField("DialogStoriesCell", "titleAnimatedFloat", animFloatFld);
                    ctx.addMethod("BoolAnimator", "setValue", animSetValueMethod);
                }

                String setTitleOverlayName = null;
                String[] setTitleOverlayParams = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(daDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 3) continue;
                    boolean hasStr = false, hasInt = false, hasRun = false;
                    for (String p : m.paramDescs) {
                        if ("Ljava/lang/String;".equals(p)) hasStr = true;
                        else if ("I".equals(p)) hasInt = true;
                        else if ("Ljava/lang/Runnable;".equals(p)) hasRun = true;
                    }
                    if (!hasStr || !hasInt || !hasRun) continue;
                    if ("setTitleOverlayText".equals(m.name)) {
                        setTitleOverlayName = m.name;
                        setTitleOverlayParams = m.paramDescs;
                        break;
                    }
                    if (setTitleOverlayName == null) {
                        boolean touchesDsc = !scanner.getWrittenFieldsInMethod(
                                daDesc, m.name, m.paramDescs, dscDesc).isEmpty();
                        if (!touchesDsc && !scanner.getCalledMethodsInMethod(
                                daDesc, m.name, m.paramDescs, dscDesc).isEmpty()) {
                            touchesDsc = true;
                        }
                        if (touchesDsc) {
                            setTitleOverlayName = m.name;
                            setTitleOverlayParams = m.paramDescs;
                        }
                    }
                }
                if (setTitleOverlayName != null) {
                    ctx.addMethod("DialogsActivity", "setTitleOverlayText", setTitleOverlayName);
                }

                String hasOverlayFld = MappingContext.hasFieldNamed(scanner, dscDesc, "hasOverlayText")
                        ? "hasOverlayText" : null;
                if (hasOverlayFld == null && setTitleOverlayName != null && setTitleOverlayParams != null) {
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            daDesc, setTitleOverlayName, setTitleOverlayParams, dscDesc)) {
                        if ("Z".equals(wf.typeDesc)) {
                            hasOverlayFld = wf.name;
                            break;
                        }
                    }
                }
                if (hasOverlayFld == null && dscUpdateItems != null) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            dscDesc, dscUpdateItems, new String[]{"Z", "Z"}, dscDesc)) {
                        if ("Z".equals(rf.typeDesc)) {
                            hasOverlayFld = rf.name;
                            break;
                        }
                    }
                }
                if (hasOverlayFld != null) {
                    ctx.addField("DialogStoriesCell", "hasOverlayText", hasOverlayFld);
                }
            }
            for (DexScanner.FieldInfo f : scanner.getFields(daDesc)) {
                if (!f.isStatic && scanner.isSubclassOf(f.typeDesc, dscDesc)) {
                    String daDscField = f.name;
                    ctx.addField("DialogsActivity", "dialogStoriesCell", daDscField);
                    String visMethodName = null;
                    String autoMethodName = null;
                    String[] autoParamDescs = null;

                    for (DexScanner.MethodInfo m : scanner.getMethods(daDesc)) {
                        if (!m.readsFieldNamed(daDscField)) continue;
                        int sz = m.getInsnsSize();
                        if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                                && "Z".equals(m.paramDescs[0]) && sz > 250 && sz < 900) {
                            visMethodName = m.name;
                            ctx.addMethod("DialogsActivity", "updateStoriesVisibility", m.name);
                        } else {
                            int p0 = m.isStatic ? 1 : 0;
                            if (m.isStatic && (m.paramDescs.length < 1 || !daDesc.equals(m.paramDescs[0]))) continue;
                            if ("V".equals(m.returnDesc) && m.paramDescs.length == p0 + 2
                                    && m.paramDescs[p0].startsWith("L") && "F".equals(m.paramDescs[p0 + 1])
                                    && sz > 30 && sz < 150) {
                                ctx.addMethod("DialogsActivity", "setStoriesOvercroll", m.name);
                            } else if ("Z".equals(m.returnDesc) && m.paramDescs.length == p0 + 1
                                    && m.paramDescs[p0].startsWith("L")
                                    && sz > 50 && sz < 200) {
                                autoMethodName = m.name;
                                autoParamDescs = m.paramDescs;
                                ctx.addMethod("DialogsActivity", "checkAutoscrollToStories", m.name);
                            }
                        }
                    }

                    if (visMethodName != null) {
                        String getSc = null;
                        String maxScroll = null;
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(daDesc, visMethodName, new String[]{"Z"}, daDesc)) {
                            if (getSc == null && storiesCtrlDesc.equals(mr.returnDesc) && mr.paramDescs.length == 0) {
                                getSc = mr.name;
                            } else if (maxScroll == null && "I".equals(mr.returnDesc) && mr.paramDescs.length == 0) {
                                maxScroll = mr.name;
                            }
                        }
                        if (getSc == null) {
                            getSc = scanner.findSingleMethod(daDesc, false, storiesCtrlDesc);
                        }
                        if (getSc != null) {
                            ctx.addMethod("DialogsActivity", "getStoriesController", getSc);
                        }

                        if (autoMethodName == null && maxScroll != null) {
                            // Classic-UI forks (e.g. Nullgram): checkAutoscrollToStories does not read dialogStoriesCell directly
                            for (DexScanner.MethodInfo m : scanner.getMethods(daDesc)) {
                                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 1
                                        || !m.paramDescs[0].startsWith("L")) continue;
                                int sz = m.getInsnsSize();
                                if (sz <= 50 || sz >= 200) continue;
                                boolean callsMax = false;
                                boolean callsCanScroll = false;
                                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(daDesc, m.name, m.paramDescs, null)) {
                                    if (daDesc.equals(mr.ownerDesc) && maxScroll.equals(mr.name)
                                            && mr.paramDescs.length == 0 && "I".equals(mr.returnDesc)) {
                                        callsMax = true;
                                    } else if ("canScrollVertically".equals(mr.name) && mr.paramDescs.length == 1
                                            && "I".equals(mr.paramDescs[0]) && "Z".equals(mr.returnDesc)) {
                                        callsCanScroll = true;
                                    }
                                }
                                if (callsMax && callsCanScroll) {
                                    autoMethodName = m.name;
                                    autoParamDescs = m.paramDescs;
                                    ctx.addMethod("DialogsActivity", "checkAutoscrollToStories", m.name);
                                    break;
                                }
                            }
                        }

                        String maxScrollNoSearch = null;
                        if (autoMethodName != null && autoParamDescs != null) {
                            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(daDesc, autoMethodName, autoParamDescs, daDesc)) {
                                if ("I".equals(mr.returnDesc) && mr.paramDescs.length == 0 && !mr.name.equals(maxScroll)) {
                                    maxScrollNoSearch = mr.name;
                                    break;
                                }
                            }
                        }
                        if (maxScrollNoSearch == null && maxScroll != null) {
                            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(daDesc, maxScroll, new String[0], daDesc)) {
                                if ("I".equals(mr.returnDesc) && mr.paramDescs.length == 0 && !mr.name.equals(maxScroll)) {
                                    maxScrollNoSearch = mr.name;
                                    break;
                                }
                            }
                        }
                        if (maxScrollNoSearch == null && maxScroll != null && autoMethodName != null) {
                            maxScrollNoSearch = maxScroll;
                        }

                        String hasStFld = null;
                        if (maxScrollNoSearch != null) {
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(daDesc, maxScrollNoSearch, new String[0], daDesc)) {
                                if ("Z".equals(rf.typeDesc)) {
                                    hasStFld = rf.name;
                                    break;
                                }
                            }
                            if (hasStFld != null) {
                                ctx.addMethod("DialogsActivity", "getMaxScrollYOffsetWithoutSearch", maxScrollNoSearch);
                                ctx.addField("DialogsActivity", "hasStories", hasStFld);
                            }
                        }
                        if (hasStFld == null && maxScroll != null) {
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(daDesc, maxScroll, new String[0], daDesc)) {
                                if ("Z".equals(rf.typeDesc)) {
                                    hasStFld = rf.name;
                                    break;
                                }
                            }
                            if (hasStFld != null) {
                                ctx.addField("DialogsActivity", "hasStories", hasStFld);
                            }
                        }
                        if (hasStFld == null) {
                            for (DexScanner.FieldInfo df : scanner.getFields(daDesc)) {
                                if (!df.isStatic && "Z".equals(df.typeDesc) && "hasStories".equals(df.name)) {
                                    ctx.addField("DialogsActivity", "hasStories", "hasStories");
                                    break;
                                }
                            }
                        }
                    }
                    break;
                }
            }

            // Resolve floatingButtonStories, updateFloatingButtonVisibility(Z)V, FragmentFloatingButton.setButtonVisible(Z,Z)V
            for (DexScanner.MethodInfo m : scanner.getMethods(daDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                        || !"Z".equals(m.paramDescs[0])) continue;
                int sz = m.getInsnsSize();
                if (sz <= 20 || sz >= 180) continue;

                Map<String, Integer> zzCounts = new HashMap<>();
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(daDesc, m.name, m.paramDescs, null)) {
                    if ("V".equals(mr.returnDesc) && mr.paramDescs.length == 2
                            && "Z".equals(mr.paramDescs[0]) && "Z".equals(mr.paramDescs[1])) {
                        String key = mr.ownerDesc + "#" + mr.name;
                        zzCounts.put(key, zzCounts.getOrDefault(key, 0) + 1);
                    }
                }

                boolean foundFab = false;
                for (Map.Entry<String, Integer> e : zzCounts.entrySet()) {
                    if (e.getValue() < 2) continue;
                    String[] parts = e.getKey().split("#", 2);
                    String fabTypeDesc = parts[0];
                    String setVisName = parts[1];
                    List<String> flds = new ArrayList<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(daDesc, m.name, m.paramDescs, daDesc)) {
                        if (fabTypeDesc.equals(rf.typeDesc) && !flds.contains(rf.name)) {
                            flds.add(rf.name);
                        }
                    }
                    if (flds.size() >= 2) {
                        String fabStoriesField = flds.contains("floatingButtonStories") ? "floatingButtonStories" : flds.get(1);
                        String fabField = flds.contains("floatingButton3")
                                ? "floatingButton3"
                                : (flds.get(0).equals(fabStoriesField) ? flds.get(1) : flds.get(0));
                        ctx.addField("DialogsActivity", "floatingButton3", fabField);
                        ctx.addField("DialogsActivity", "floatingButtonStories", fabStoriesField);
                        ctx.addMethod("DialogsActivity", "updateFloatingButtonVisibility", m.name);
                        ctx.addMethod("FragmentFloatingButton", "setButtonVisible", setVisName);
                        foundFab = true;
                        break;
                    }
                }
                if (foundFab) break;
            }
        }

        String psvDesc = DexScanner.javaToDesc(ClassNames.PROFILE_STORIES_VIEW);
        List<DexScanner.MethodInfo> psvMethods = scanner.getMethods(psvDesc);
        if (!psvMethods.isEmpty()) {
            ctx.addClass(ClassNames.PROFILE_STORIES_VIEW, psvDesc);
            for (DexScanner.MethodInfo m : psvMethods) {
                if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                if (m.paramDescs.length == 2 && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                        && m.getInsnsSize() > 300) {
                    ctx.addMethod("ProfileStoriesView", "updateStories", m.name);
                } else if (m.paramDescs.length == 1 && isPeerStoriesDesc(ctx, scanner, m.paramDescs[0])) {
                    ctx.addMethod("ProfileStoriesView", "setStories", m.name);
                }
            }
        }

        String suDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 5
                        && "J".equals(m.paramDescs[0])
                        && "Landroid/graphics/Canvas;".equals(m.paramDescs[1])
                        && m.paramDescs[2].startsWith("L")
                        && "Z".equals(m.paramDescs[3])
                        && m.paramDescs[4].startsWith("L")
                        && m.getInsnsSize() > 200) {
                    return true;
                }
            }
            return false;
        });
        if (suDesc == null) {
            // Fork-extended drawAvatarWithStory (e.g. iMe 8-arg with boolean + ProfileMark + float)
            suDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length > 5
                            && "J".equals(m.paramDescs[0])
                            && "Landroid/graphics/Canvas;".equals(m.paramDescs[1])
                            && m.paramDescs[2].startsWith("L")
                            && "Z".equals(m.paramDescs[3])
                            && m.paramDescs[4].startsWith("L")
                            && m.getInsnsSize() > 200) {
                        return true;
                    }
                }
                return false;
            });
        }
        if (suDesc != null) {
            ctx.addClass(ClassNames.STORIES_UTILITIES, suDesc);
            String paramsDesc = null;
            String drawAvatarName = null;
            String[] drawAvatarParams = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(suDesc)) {
                if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 5
                        && "J".equals(m.paramDescs[0])
                        && "Landroid/graphics/Canvas;".equals(m.paramDescs[1])
                        && m.paramDescs[2].startsWith("L")
                        && "Z".equals(m.paramDescs[3])
                        && m.paramDescs[4].startsWith("L")
                        && m.getInsnsSize() > 200) {
                    ctx.addMethod("StoriesUtilities", "drawAvatarWithStory", m.name);
                    drawAvatarName = m.name;
                    drawAvatarParams = m.paramDescs;
                    paramsDesc = m.paramDescs[4];
                    ctx.addClass(ClassNames.AVATAR_STORY_PARAMS, paramsDesc);
                    List<String> zOrder = new ArrayList<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(suDesc, m.name, m.paramDescs, paramsDesc)) {
                        if ("Z".equals(rf.typeDesc) && !zOrder.contains(rf.name)) {
                            zOrder.add(rf.name);
                        }
                    }
                    String isDsc = zOrder.contains("isDialogStoriesCell")
                            ? "isDialogStoriesCell"
                            : (zOrder.size() >= 2 ? zOrder.get(1) : null);
                    if (isDsc != null) {
                        ctx.addField("AvatarStoryParams", "isDialogStoriesCell", isDsc);
                    }
                    break;
                }
            }
            if (paramsDesc != null) {
                String origRectField = MappingContext.hasFieldNamed(scanner, paramsDesc, "originalAvatarRect")
                        ? "originalAvatarRect"
                        : scanner.findSingleField(paramsDesc, false, "Landroid/graphics/RectF;");
                if (origRectField != null) {
                    ctx.addField("AvatarStoryParams", "originalAvatarRect", origRectField);
                }
                String alphaFld = MappingContext.hasFieldNamed(scanner, paramsDesc, "alpha")
                        ? "alpha"
                        : scanner.findSingleField(paramsDesc, false, "F");
                if (alphaFld == null && drawAvatarName != null && drawAvatarParams != null) {
                    alphaFld = scanner.findReadFieldBeforeCall(
                            suDesc, drawAvatarName, drawAvatarParams,
                            paramsDesc, "F", "Landroid/graphics/Paint;", "setAlpha");
                }
                if (alphaFld == null && drawAvatarName != null && drawAvatarParams != null) {
                    Set<String> readFloats = new LinkedHashSet<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            suDesc, drawAvatarName, drawAvatarParams, paramsDesc)) {
                        if ("F".equals(rf.typeDesc)) {
                            readFloats.add(rf.name);
                        }
                    }
                    if (readFloats.size() == 1) {
                        alphaFld = readFloats.iterator().next();
                    }
                }
                if (alphaFld != null) {
                    ctx.addField("AvatarStoryParams", "alpha", alphaFld);
                }
                for (DexScanner.MethodInfo tm : scanner.getMethods(paramsDesc)) {
                    if (!tm.isStatic && "Z".equals(tm.returnDesc) && tm.paramDescs.length == 2) {
                        boolean hasME = "Landroid/view/MotionEvent;".equals(tm.paramDescs[0])
                                || "Landroid/view/MotionEvent;".equals(tm.paramDescs[1]);
                        boolean hasV = "Landroid/view/View;".equals(tm.paramDescs[0])
                                || "Landroid/view/View;".equals(tm.paramDescs[1]);
                        if (hasME && hasV) {
                            ctx.addMethod("AvatarStoryParams", "checkOnTouchEvent", tm.name);
                            break;
                        }
                    }
                }
            }
        }

        resolveProfileStoriesRows(ctx, scanner, smlDesc);
    }

    public static void resolveProfileStoriesRows(MappingContext ctx, DexScanner scanner, String smlDesc) {
        String profileDesc = DexScanner.javaToDesc(ClassNames.PROFILE_ACTIVITY);
        String updRows = ctx.methodMap.get("ProfileActivity#updateRowsIds");

        for (DexScanner.MethodInfo m : scanner.getMethods(profileDesc)) {
            if ("V".equals(m.returnDesc) && m.usesString("HideStoriesFromAlbum") && m.usesString("ArchiveStories")) {
                ctx.addMethod("ProfileActivity", "checkStoriesButtonText", m.name);
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(profileDesc, m.name, m.paramDescs, profileDesc)) {
                    if (rf.typeDesc.startsWith("[L")) {
                        ctx.addField("ProfileActivity", "bottomButton", rf.name);
                        break;
                    }
                }
                break;
            }
        }

        String smRow = null;
        String onBackPressedName = ctx.methodMap.getOrDefault("BaseFragment#onBackPressed", "onBackPressed");
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(profileDesc, onBackPressedName, new String[]{"Z"}, profileDesc)) {
            if ("I".equals(rf.typeDesc)) {
                smRow = rf.name;
                break;
            }
        }
        if (smRow == null) {
            String profSwipeBack = scanner.findSingleMethod(profileDesc, false, "Z", "Landroid/view/MotionEvent;");
            if (profSwipeBack == null) profSwipeBack = ctx.methodMap.get("BaseFragment#isSwipeBackEnabled");
            if (profSwipeBack != null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(profileDesc, profSwipeBack, new String[]{"Landroid/view/MotionEvent;"}, profileDesc)) {
                    if ("I".equals(rf.typeDesc)) {
                        smRow = rf.name;
                        break;
                    }
                }
            }
        }
        if (smRow != null) {
            ctx.addField("ProfileActivity", "sharedMediaRow", smRow);
        }

        if (updRows != null && smRow != null) {
            List<DexScanner.FieldInfo> wf = scanner.getWrittenFieldsInMethod(profileDesc, updRows, new String[0], profileDesc);
            Map<String, Integer> counts = new HashMap<>();
            int lastSmIdx = -1;
            for (int i = 0; i < wf.size(); i++) {
                DexScanner.FieldInfo f = wf.get(i);
                if ("I".equals(f.typeDesc)) {
                    counts.put(f.name, counts.getOrDefault(f.name, 0) + 1);
                    if (smRow.equals(f.name)) lastSmIdx = i;
                }
            }
            String rowCountFld = null;
            int maxCnt = 0;
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (e.getValue() > maxCnt) {
                    maxCnt = e.getValue();
                    rowCountFld = e.getKey();
                }
            }
            if (lastSmIdx >= 0) {
                for (int i = lastSmIdx + 1; i < wf.size(); i++) {
                    DexScanner.FieldInfo f = wf.get(i);
                    if ("I".equals(f.typeDesc) && !f.name.equals(rowCountFld) && !f.name.equals(smRow)) {
                        ctx.addField("ProfileActivity", "bottomPaddingRow", f.name);
                        break;
                    }
                }
            }
        }

        if (MappingContext.hasFieldNamed(scanner, profileDesc, "myProfile")) {
            ctx.addField("ProfileActivity", "myProfile", "myProfile");
            return;
        }
        if (smlDesc != null) {
            final String fsml = smlDesc;
            String subSml = null;
            for (DexScanner.FieldInfo f : scanner.getFields(profileDesc)) {
                if (!f.isStatic && !f.typeDesc.equals(fsml) && scanner.isSubclassOf(f.typeDesc, fsml)) {
                    subSml = f.typeDesc;
                    break;
                }
            }
            if (subSml == null) {
                subSml = scanner.findClassByPredicate("Lorg/telegram/ui/", fsml, (desc, fields, methods) -> {
                    for (DexScanner.FieldInfo f : fields) {
                        if (profileDesc.equals(f.typeDesc)) return true;
                    }
                    return false;
                });
            }
            if (subSml == null) {
                subSml = scanner.findClassByPredicate(null, fsml, (desc, fields, methods) -> {
                    for (DexScanner.FieldInfo f : fields) {
                        if (profileDesc.equals(f.typeDesc)) return true;
                    }
                    return false;
                });
            }
            if (subSml != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(subSml)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0 && m.getInsnsSize() <= 10) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(subSml, m.name, new String[0], profileDesc)) {
                            if ("Z".equals(rf.typeDesc)) {
                                ctx.addField("ProfileActivity", "myProfile", rf.name);
                                return;
                            }
                        }
                    }
                }
            }
        }
    }

    public static void resolveStoryPostingGuard(MappingContext ctx, DexScanner scanner) {
        String ucDesc = ctx.resolvedDescOrRaw(ClassNames.USER_CONFIG);
        String isPremMethod = ctx.methodMap.getOrDefault("UserConfig#isPremium", "isPremium");
        if (ucDesc == null || isPremMethod == null) return;

        // 1. StoriesController#checkStoryLimit()StoryLimit
        String scDesc = ctx.resolvedDescOrRaw(ClassNames.STORIES_CONTROLLER);
        if (scDesc != null) {
            String checkLimitMethod = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(scDesc)) {
                if (!m.isStatic && m.paramDescs.length == 0 && m.returnDesc.startsWith("L")) {
                    if ("checkStoryLimit".equals(m.name)) {
                        checkLimitMethod = m.name;
                        break;
                    }
                    if (checkLimitMethod == null && callsZeroArgBoolean(scanner, scDesc, m, ucDesc, isPremMethod)) {
                        checkLimitMethod = m.name;
                    }
                }
            }
            if (checkLimitMethod != null) {
                ctx.addMethod("StoriesController", "checkStoryLimit", checkLimitMethod);
            }
        }

        // 2. StoryPrivacySelector#applySaved(int, StoryEntry)V + StoryEntry#setupMultipleStoriesSelector()V
        final String[] savedMethodHolder = new String[1];
        final String[] storyEntryDescHolder = new String[1];
        String privacySelDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && "I".equals(m.paramDescs[0]) && m.paramDescs[1].startsWith("L")
                        && m.usesString("story_period")
                        && callsZeroArgBoolean(scanner, desc, m, ucDesc, isPremMethod)) {
                    savedMethodHolder[0] = m.name;
                    storyEntryDescHolder[0] = m.paramDescs[1];
                    return true;
                }
            }
            return false;
        });
        if (privacySelDesc != null && savedMethodHolder[0] != null) {
            ctx.addClass(ClassNames.STORY_PRIVACY_SELECTOR, privacySelDesc);
            ctx.addMethod("StoryPrivacySelector", "applySaved", savedMethodHolder[0]);
        }
        if (storyEntryDescHolder[0] != null) {
            String seDesc = storyEntryDescHolder[0];
            ctx.addClass(ClassNames.STORY_ENTRY, seDesc);
            String setupMultiMethod = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(seDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    if ("setupMultipleStoriesSelector".equals(m.name)) {
                        setupMultiMethod = m.name;
                        break;
                    }
                    if (setupMultiMethod == null && callsZeroArgBoolean(scanner, seDesc, m, ucDesc, isPremMethod)) {
                        setupMultiMethod = m.name;
                    }
                }
            }
            if (setupMultiMethod != null) {
                ctx.addMethod("StoryEntry", "setupMultipleStoriesSelector", setupMultiMethod);
            }
        }

        // 3. StoriesController$UploadingStory#sendUploadedRequest(TLRPC$InputFile)V
        String sendStoryDesc = ctx.resolvedDescOrRaw(ClassNames.TL_STORIES_SEND_STORY);
        if (sendStoryDesc != null) {
            final String[] sendReqMethodHolder = new String[1];
            String upStoryDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (sendStoryDesc.equals(desc)) return false;
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && m.paramDescs[0].startsWith("L") && m.getInsnsSize() > 400
                            && !scanner.getWrittenFieldsInMethod(desc, m.name, m.paramDescs, sendStoryDesc).isEmpty()) {
                        sendReqMethodHolder[0] = m.name;
                        return true;
                    }
                }
                return false;
            });
            if (upStoryDesc != null && sendReqMethodHolder[0] != null) {
                ctx.addClass(ClassNames.UPLOADING_STORY, upStoryDesc);
                ctx.addMethod("StoriesController$UploadingStory", "sendUploadedRequest", sendReqMethodHolder[0]);
            }
        }

        // 4. CaptionStory period popup + CaptionStory + CaptionContainerView#getCaptionLimit()I
        final String[] periodClickMethodHolder = new String[1];
        String periodClickDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (m.usesString("StoryPeriodHint")
                        && callsZeroArgBoolean(scanner, desc, m, ucDesc, isPremMethod)) {
                    periodClickMethodHolder[0] = m.name;
                    return true;
                }
            }
            return false;
        });
        if (periodClickDesc != null && periodClickMethodHolder[0] != null) {
            ctx.addClass(ClassNames.CAPTION_STORY_PERIOD_CLICK, periodClickDesc);
            ctx.addMethod("CaptionStory$PeriodClick", "onClick", periodClickMethodHolder[0]);

            String captionStoryDesc = null;
            if (scanner.isSubclassOf(periodClickDesc, "Landroid/widget/FrameLayout;")) {
                captionStoryDesc = periodClickDesc;
            } else {
                final String targetClickDesc = periodClickDesc;
                captionStoryDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                    if (fields.size() < 25 || !scanner.isSubclassOf(desc, "Landroid/widget/FrameLayout;")) {
                        return false;
                    }
                    String sup = scanner.getSuperClass(desc);
                    if (sup == null || "Landroid/widget/FrameLayout;".equals(sup)) return false;
                    boolean callsClickCtor = false;
                    for (DexScanner.MethodInfo m : methods) {
                        if ("<init>".equals(m.name)) {
                            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                    desc, m.name, m.paramDescs, targetClickDesc)) {
                                if ("<init>".equals(mr.name)) {
                                    callsClickCtor = true;
                                    break;
                                }
                            }
                            if (callsClickCtor) break;
                        }
                    }
                    if (!callsClickCtor) return false;
                    return findCaptionLimitMethod(scanner, sup, ucDesc, isPremMethod) != null;
                });
            }
            if (captionStoryDesc != null) {
                ctx.addClass(ClassNames.CAPTION_STORY, captionStoryDesc);
                String ccvDesc = scanner.getSuperClass(captionStoryDesc);
                if (ccvDesc != null) {
                    String capLimitMethod = findCaptionLimitMethod(scanner, ccvDesc, ucDesc, isPremMethod);
                    if (capLimitMethod != null) {
                        ctx.addClass(ClassNames.CAPTION_CONTAINER_VIEW, ccvDesc);
                        ctx.addMethod("CaptionContainerView", "getCaptionLimit", capLimitMethod);
                    }
                }
            }
        }

        // 5. PaintView$22#canClickWidget + PaintView + PaintView link widget click handler
        final String[] canClickMethodHolder = new String[1];
        String widgetDelegateDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                        && m.usesString("StoryPremiumWidgets2")
                        && callsZeroArgBoolean(scanner, desc, m, ucDesc, isPremMethod)) {
                    canClickMethodHolder[0] = m.name;
                    return true;
                }
            }
            return false;
        });
        if (widgetDelegateDesc != null && canClickMethodHolder[0] != null) {
            ctx.addClass(ClassNames.STORY_PAINT_WIDGET_DELEGATE, widgetDelegateDesc);
            ctx.addMethod("PaintView$22", "canClickWidget", canClickMethodHolder[0]);
            for (DexScanner.FieldInfo f : scanner.getFields(widgetDelegateDesc)) {
                if (!f.isStatic && f.typeDesc.startsWith("L")
                        && !f.typeDesc.startsWith("Ljava/") && !f.typeDesc.startsWith("Landroid/")
                        && scanner.getFields(f.typeDesc).size() >= 50) {
                    ctx.addClass(ClassNames.STORY_PAINT_VIEW, f.typeDesc);
                    break;
                }
            }
        }

        final String[] linkClickMethodHolder = new String[1];
        String linkClickDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (m.paramDescs.length >= 1
                        && m.usesString("StoryLinkLimitMessage")
                        && callsZeroArgBoolean(scanner, desc, m, ucDesc, isPremMethod)) {
                    linkClickMethodHolder[0] = m.name;
                    return true;
                }
            }
            return false;
        });
        if (linkClickDesc != null && linkClickMethodHolder[0] != null) {
            ctx.addClass(ClassNames.STORY_PAINT_LINK_CLICK, linkClickDesc);
            ctx.addMethod("PaintView$LinkClick", "run", linkClickMethodHolder[0]);
        }

        // 6. PremiumFeatureBottomSheet (8-arg primary ctor: BaseFragment, Context, int, boolean, int, boolean, SubscriptionTier, ResourcesProvider)
        String pfbRaw = DexScanner.javaToDesc(ClassNames.PREMIUM_FEATURE_BOTTOM_SHEET);
        String pfbDesc = MappingContext.hasClass(scanner, pfbRaw) ? pfbRaw : null;
        if (pfbDesc == null) {
            String bfDesc = ctx.resolvedDescOrRaw(ClassNames.BASE_FRAGMENT);
            if (bfDesc != null) {
                pfbDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                    for (DexScanner.MethodInfo m : methods) {
                        if ("<init>".equals(m.name) && m.paramDescs.length == 8
                                && bfDesc.equals(m.paramDescs[0])
                                && "Landroid/content/Context;".equals(m.paramDescs[1])
                                && "I".equals(m.paramDescs[2])
                                && "Z".equals(m.paramDescs[3])
                                && "I".equals(m.paramDescs[4])
                                && "Z".equals(m.paramDescs[5])) {
                            return true;
                        }
                    }
                    return false;
                });
            }
        }
        if (pfbDesc != null) {
            ctx.addClass(ClassNames.PREMIUM_FEATURE_BOTTOM_SHEET, pfbDesc);
        }
    }

    private static boolean isAndroidViewFloatOverride(String name) {
        return "setTranslationY".equals(name)
                || "setTranslationX".equals(name)
                || "setAlpha".equals(name)
                || "setScaleX".equals(name)
                || "setScaleY".equals(name)
                || "setRotation".equals(name)
                || "setElevation".equals(name)
                || "setMenuItemsOffset".equals(name);
    }

    private static boolean callsInvalidate(DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m) {
        if (m.codeOff == 0) return false;
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, null)) {
            if ("invalidate".equals(ref.name) && "V".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean isUpdateStoryDesc(
            DexScanner scanner, String desc, String tlObjDesc, String peerDesc, String storyItemDesc) {
        if (desc == null || !desc.startsWith("L") || desc.startsWith("Ljava/") || desc.startsWith("Landroid/")) {
            return false;
        }
        if (tlObjDesc == null || peerDesc == null || storyItemDesc == null) return false;
        if (!scanner.isSubclassOf(desc, tlObjDesc)) return false;
        int peerCnt = 0, storyCnt = 0, other = 0;
        for (DexScanner.FieldInfo f : scanner.getFields(desc)) {
            if (f.isStatic) continue;
            if (peerDesc.equals(f.typeDesc)) peerCnt++;
            else if (storyItemDesc.equals(f.typeDesc)) storyCnt++;
            else other++;
        }
        return peerCnt == 1 && storyCnt == 1 && other == 0;
    }

    private static boolean isPeerStoriesDesc(MappingContext ctx, DexScanner scanner, String desc) {
        if (desc == null || !desc.startsWith("L") || desc.startsWith("Ljava/") || desc.startsWith("Landroid/")) {
            return false;
        }
        if (desc.contains("PeerStories")) {
            return true;
        }
        String tlObjDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
        if (!scanner.isSubclassOf(desc, tlObjDesc)) {
            return false;
        }
        String peerDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$Peer");
        boolean hasArrayList = false;
        boolean hasPeer = false;
        for (DexScanner.FieldInfo f : scanner.getFields(desc)) {
            if (f.isStatic) continue;
            if ("Ljava/util/ArrayList;".equals(f.typeDesc)) {
                hasArrayList = true;
            } else if (peerDesc.equals(f.typeDesc) || "Lorg/telegram/tgnet/TLRPC$Peer;".equals(f.typeDesc)) {
                hasPeer = true;
            }
            if (hasArrayList && hasPeer) {
                return true;
            }
        }
        return false;
    }

    private static String findCaptionLimitMethod(
            DexScanner scanner, String ccvDesc, String ucDesc, String isPremMethod) {
        String fallback = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(ccvDesc)) {
            if (!m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 0) {
                if ("getCaptionLimit".equals(m.name)) {
                    return m.name;
                }
                if (fallback == null && callsZeroArgBoolean(scanner, ccvDesc, m, ucDesc, isPremMethod)) {
                    fallback = m.name;
                }
            }
        }
        return fallback;
    }

    private static boolean callsZeroArgBoolean(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo method,
            String targetOwnerDesc, String targetMethodName) {
        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                ownerDesc, method.name, method.paramDescs, targetOwnerDesc)) {
            if (targetMethodName.equals(mr.name) && mr.paramDescs.length == 0
                    && "Z".equals(mr.returnDesc)) {
                return true;
            }
        }
        return false;
    }

}
