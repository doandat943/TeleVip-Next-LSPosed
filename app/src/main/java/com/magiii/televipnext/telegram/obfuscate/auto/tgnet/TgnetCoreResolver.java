package com.magiii.televipnext.telegram.obfuscate.auto.tgnet;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Resolves base tgnet ConnectionsManager, User, Message, UserFull, and ForwardHeader mappings.
 */
public final class TgnetCoreResolver {

    private TgnetCoreResolver() {}

    public static String extractConnectionsManagerTypes(MappingContext ctx, DexScanner scanner) {
        String cmDesc = DexScanner.javaToDesc(ClassNames.CONNECTIONS_MANAGER);
        DexScanner.MethodInfo bestSendReq = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(cmDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 10
                    && "I".equals(m.paramDescs[5]) && "I".equals(m.paramDescs[6])
                    && "I".equals(m.paramDescs[7]) && "Z".equals(m.paramDescs[8]) && "I".equals(m.paramDescs[9])) {
                if ("sendRequestInternal".equals(m.name)) {
                    bestSendReq = m;
                    break;
                }
                if (bestSendReq == null || m.paramDescs.length > bestSendReq.paramDescs.length) {
                    bestSendReq = m;
                }
            }
        }
        if (bestSendReq == null) return null;
        String cmGetInst = MappingContext.hasMethodNamed(scanner, cmDesc, MappingKeys.METHOD_GET_INSTANCE)
                ? MappingKeys.METHOD_GET_INSTANCE
                : scanner.findSingleMethod(cmDesc, true, cmDesc, "I");
        if (cmGetInst != null) {
            ctx.addMethod(MappingKeys.OWNER_CONNECTIONS_MANAGER, MappingKeys.METHOD_GET_INSTANCE, cmGetInst);
        }
        ctx.addMethod("ConnectionsManager", "sendRequestInternal", bestSendReq.name);
        String tlObjDesc = bestSendReq.paramDescs[0];
        String reqDelDesc = bestSendReq.paramDescs[1];
        ctx.addClass(ClassNames.TL_OBJECT, tlObjDesc);
        ctx.addClass(ClassNames.REQUEST_DELEGATE, reqDelDesc);
        if (MappingContext.hasClass(scanner, bestSendReq.paramDescs[2])) {
            ctx.addClass(ClassNames.REQUEST_DELEGATE_TIMESTAMP, bestSendReq.paramDescs[2]);
        }
        if (MappingContext.hasClass(scanner, bestSendReq.paramDescs[3])) {
            ctx.addClass(ClassNames.QUICK_ACK_DELEGATE, bestSendReq.paramDescs[3]);
        }
        if (MappingContext.hasClass(scanner, bestSendReq.paramDescs[4])) {
            ctx.addClass(ClassNames.WRITE_TO_SOCKET_DELEGATE, bestSendReq.paramDescs[4]);
        }
        for (DexScanner.MethodInfo rm : scanner.getMethods(reqDelDesc)) {
            if (!rm.isStatic && "V".equals(rm.returnDesc) && rm.paramDescs.length == 2
                    && tlObjDesc.equals(rm.paramDescs[0])) {
                ctx.addMethod("RequestDelegate", "run", rm.name);
                break;
            }
        }
        String sendReq2 = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(cmDesc)) {
            if (!m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 2
                    && tlObjDesc.equals(m.paramDescs[0]) && reqDelDesc.equals(m.paramDescs[1])) {
                if ("sendRequest".equals(m.name)) {
                    sendReq2 = "sendRequest";
                    break;
                }
                if (sendReq2 == null) {
                    sendReq2 = m.name;
                }
            }
        }
        if (sendReq2 != null) {
            ctx.addMethod("ConnectionsManager", "sendRequest", sendReq2);
        }
        String getCurTimeM = MappingContext.hasZeroArgMethodNamed(scanner, cmDesc, "getCurrentTime")
                ? "getCurrentTime" : null;
        if (getCurTimeM == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(cmDesc)) {
                if (!m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(cmDesc, m.name, m.paramDescs, cmDesc)) {
                        if ("native_getCurrentTime".equals(ref.name)) {
                            getCurTimeM = m.name;
                            break;
                        }
                    }
                    if (getCurTimeM != null) break;
                }
            }
        }
        if (getCurTimeM != null) {
            ctx.addMethod("ConnectionsManager", "getCurrentTime", getCurTimeM);
        }
        String cancelReqM = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(cmDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                    && "I".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                if ("cancelRequest".equals(m.name)) {
                    cancelReqM = "cancelRequest";
                    break;
                }
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(cmDesc, m.name, m.paramDescs, cmDesc)) {
                    if ("native_cancelRequest".equals(ref.name)) {
                        cancelReqM = m.name;
                        break;
                    }
                }
                if (cancelReqM != null) break;
            }
        }
        if (cancelReqM != null) {
            ctx.addMethod("ConnectionsManager", "cancelRequest", cancelReqM);
        }
        return tlObjDesc;
    }

    public static void resolveUserStringFields(MappingContext ctx, DexScanner scanner, String userDesc) {
        if (userDesc == null) return;
        // TL_user.readParams writes String fields in fixed MTProto wire order:
        // [0]=first_name, [1]=last_name, [2]=username, [3]=phone
        final boolean[] resolved = {false};
        scanner.findClassByPredicate(null, userDesc, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && "Z".equals(m.paramDescs[1]) && m.getInsnsSize() > 250) {
                    List<String> strWrites = new ArrayList<>();
                    List<String> longWrites = new ArrayList<>();
                    List<String> listWrites = new ArrayList<>();
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(desc, m.name, m.paramDescs, userDesc)) {
                        if ("Ljava/lang/String;".equals(wf.typeDesc) && !strWrites.contains(wf.name)) {
                            strWrites.add(wf.name);
                        } else if ("J".equals(wf.typeDesc) && !longWrites.contains(wf.name)) {
                            longWrites.add(wf.name);
                        } else if ("Ljava/util/ArrayList;".equals(wf.typeDesc) && !listWrites.contains(wf.name)) {
                            listWrites.add(wf.name);
                        }
                    }
                    if (strWrites.size() >= 4) {
                        if (!longWrites.isEmpty()) {
                            ctx.addField("TLRPC$User", "id", longWrites.get(0));
                        }
                        if (longWrites.size() >= 2) {
                            ctx.addField("TLRPC$User", "access_hash", longWrites.get(1));
                        }
                        ctx.addField("TLRPC$User", "first_name", strWrites.get(0));
                        ctx.addField("TLRPC$User", "last_name", strWrites.get(1));
                        ctx.addField("TLRPC$User", "username", strWrites.get(2));
                        ctx.addField("TLRPC$User", "phone", strWrites.get(3));
                        if (listWrites.size() >= 2) {
                            ctx.addField("TLRPC$User", "usernames", listWrites.get(1));
                        }
                        resolved[0] = true;
                        return true;
                    }
                }
            }
            return false;
        });
        if (resolved[0]) return;

        // Fallback: serializeToStream always reads id/access_hash and first_name..phone in wire order
        scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (!userDesc.equals(scanner.getSuperClass(desc)) && !userDesc.equals(desc)) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && m.getInsnsSize() > 250) {
                    List<String> strReads = new ArrayList<>();
                    List<String> longReads = new ArrayList<>();
                    List<String> listReads = new ArrayList<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, userDesc)) {
                        if ("Ljava/lang/String;".equals(rf.typeDesc) && !strReads.contains(rf.name)) {
                            strReads.add(rf.name);
                        } else if ("J".equals(rf.typeDesc) && !longReads.contains(rf.name)) {
                            longReads.add(rf.name);
                        } else if ("Ljava/util/ArrayList;".equals(rf.typeDesc) && !listReads.contains(rf.name)) {
                            listReads.add(rf.name);
                        }
                    }
                    if (strReads.size() >= 4) {
                        if (!longReads.isEmpty()) {
                            ctx.addField("TLRPC$User", "id", longReads.get(0));
                        }
                        if (longReads.size() >= 2) {
                            ctx.addField("TLRPC$User", "access_hash", longReads.get(1));
                        }
                        ctx.addField("TLRPC$User", "first_name", strReads.get(0));
                        ctx.addField("TLRPC$User", "last_name", strReads.get(1));
                        ctx.addField("TLRPC$User", "username", strReads.get(2));
                        ctx.addField("TLRPC$User", "phone", strReads.get(3));
                        if (listReads.size() >= 2) {
                            ctx.addField("TLRPC$User", "usernames", listReads.get(1));
                        }
                        return true;
                    }
                }
            }
            return false;
        });
    }

    public static void resolveUserContactFields(MappingContext ctx, DexScanner scanner, String userDesc) {
        if (userDesc == null || MappingContext.hasFieldNamed(scanner, userDesc, "mutual_contact")) {
            return;
        }
        final AtomicReference<List<String>> bestBools = new AtomicReference<>();
        final AtomicReference<List<String>> bestLongs = new AtomicReference<>();
        final AtomicReference<List<String>> bestStrs = new AtomicReference<>();
        DexScanner.ClassPredicate userPred = (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && m.getInsnsSize() > 250) {
                    List<String> boolReads = new ArrayList<>();
                    List<String> longReads = new ArrayList<>();
                    List<String> strReads = new ArrayList<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, userDesc)) {
                        if ("Z".equals(rf.typeDesc) && !boolReads.contains(rf.name)) {
                            boolReads.add(rf.name);
                        } else if ("J".equals(rf.typeDesc) && !longReads.contains(rf.name)) {
                            longReads.add(rf.name);
                        } else if ("Ljava/lang/String;".equals(rf.typeDesc) && !strReads.contains(rf.name)) {
                            strReads.add(rf.name);
                        }
                    }
                    List<String> cur = bestBools.get();
                    if (boolReads.size() >= 5 && (cur == null || boolReads.size() > cur.size())) {
                        bestBools.set(boolReads);
                        bestLongs.set(longReads);
                        bestStrs.set(strReads);
                    }
                }
            }
            return false;
        };
        userPred.test(userDesc, scanner.getFields(userDesc), scanner.getMethods(userDesc));
        scanner.findClassByPredicate(null, userDesc, userPred);
        List<String> bools = bestBools.get();
        if (bools != null && bools.size() >= 5) {
            ctx.addField("TLRPC$User", "self", bools.get(0));
            ctx.addField("TLRPC$User", "contact", bools.get(1));
            ctx.addField("TLRPC$User", "mutual_contact", bools.get(2));
            ctx.addField("TLRPC$User", "deleted", bools.get(3));
            ctx.addField("TLRPC$User", "bot", bools.get(4));
            if (bools.size() > 5) ctx.addField("TLRPC$User", "bot_chat_history", bools.get(5));
            if (bools.size() > 6) ctx.addField("TLRPC$User", "bot_nochats", bools.get(6));
            if (bools.size() > 8) ctx.addField("TLRPC$User", "restricted", bools.get(8));
            if (bools.size() > 10) ctx.addField("TLRPC$User", "bot_inline_geo", bools.get(10));
            if (bools.size() > 11) ctx.addField("TLRPC$User", "support", bools.get(11));
            if (bools.size() > 16) ctx.addField("TLRPC$User", "premium", bools.get(16));
            if (bools.size() > 18) ctx.addField("TLRPC$User", "bot_can_edit", bools.get(18));
            if (bools.size() > 19) ctx.addField("TLRPC$User", "close_friend", bools.get(19));
            if (bools.size() > 22) ctx.addField("TLRPC$User", "contact_require_premium", bools.get(22));
            if (bools.size() > 23) ctx.addField("TLRPC$User", "bot_business", bools.get(23));
            if (bools.size() > 25) ctx.addField("TLRPC$User", "bot_forum_view", bools.get(25));
        }
        List<String> longs = bestLongs.get();
        if (longs != null && longs.size() > 3) {
            ctx.addField("TLRPC$User", "send_paid_messages_stars", longs.get(3));
        }
        List<String> strs = bestStrs.get();
        if (strs != null && strs.size() > 4) {
            ctx.addField("TLRPC$User", "bot_inline_placeholder", strs.get(4));
        }
    }

    public static String resolveObfuscatedUserFull(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String tlObjectDesc) {
        if (msgCtrlDesc == null) return null;
        String resolvedDesc = null;
        String resolvedMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])
                    || m.getInsnsSize() > 25 || m.returnDesc == null || !m.returnDesc.startsWith("L")
                    || m.returnDesc.startsWith("Ljava/") || m.returnDesc.startsWith("Landroid/")) {
                continue;
            }
            if (tlObjectDesc != null && !scanner.isSubclassOf(m.returnDesc, tlObjectDesc)) continue;
            List<DexScanner.FieldInfo> rfs = scanner.getFields(m.returnDesc);
            if (rfs == null || rfs.size() < 50 || rfs.size() > 72) continue;

            final String candDesc = m.returnDesc;
            final AtomicReference<List<String>> bestUfBools = new AtomicReference<>();
            scanner.findClassByPredicate(null, candDesc, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo sm : methods) {
                    if (!sm.isStatic && "V".equals(sm.returnDesc) && sm.paramDescs.length == 1
                            && sm.getInsnsSize() > 300) {
                        List<String> bools = new ArrayList<>();
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, sm.name, sm.paramDescs, candDesc)) {
                            if ("Z".equals(rf.typeDesc) && !bools.contains(rf.name)) {
                                bools.add(rf.name);
                            }
                        }
                        List<String> cur = bestUfBools.get();
                        if (bools.size() >= 18 && bools.size() <= 24 && (cur == null || bools.size() > cur.size())) {
                            bestUfBools.set(bools);
                        }
                    }
                }
                return false;
            });
            List<String> ufBools = bestUfBools.get();
            if (ufBools != null && ufBools.size() >= 19) {
                resolvedDesc = candDesc;
                resolvedMethod = m.name;
                ctx.addClass(ClassNames.TLRPC_USER_FULL, candDesc);
                ctx.addMethod("MessagesController", "getUserFull", resolvedMethod);
                if (!MappingContext.hasFieldNamed(scanner, candDesc, "voice_messages_forbidden")) {
                    ctx.addField("TLRPC$UserFull", "blocked", ufBools.get(0));
                    ctx.addField("TLRPC$UserFull", "voice_messages_forbidden", ufBools.get(6));
                    ctx.addField("TLRPC$UserFull", "contact_require_premium", ufBools.get(11));
                    ctx.addField("TLRPC$UserFull", "read_dates_private", ufBools.get(12));
                    if (!ctx.fieldMap.containsKey("TLRPC$UserFull#noforwards_peer_enabled")) {
                        ctx.addField("TLRPC$UserFull", "noforwards_peer_enabled", ufBools.get(18));
                    }
                }
                break;
            }
        }
        return resolvedDesc;
    }

    private static final int CTOR_CHANNEL_PARTICIPANT_CREATOR = 0x2fe601d3;
    private static final int CTOR_CHANNEL_PARTICIPANT_ADMIN   = 0x34c3bb53;
    private static final int CTOR_CHAT_PARTICIPANT_CREATOR    = 0xe46bcee4;
    private static final int CTOR_CHAT_PARTICIPANT_ADMIN      = 0xa0933f5b;

    public static void resolveGroupAdminMetadata(
            MappingContext ctx,
            DexScanner scanner,
            String msgCtrlDesc,
            String chatActDesc,
            String chatDesc) {
        String tlObjectDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
        String userDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
        String[] partDescs = findTlClassesByCtor(
                scanner,
                tlObjectDesc,
                new String[]{
                        ClassNames.TL_CHANNEL_PARTICIPANT_CREATOR,
                        ClassNames.TL_CHANNEL_PARTICIPANT_ADMIN,
                        ClassNames.TL_CHAT_PARTICIPANT_CREATOR,
                        ClassNames.TL_CHAT_PARTICIPANT_ADMIN
                },
                new int[]{
                        CTOR_CHANNEL_PARTICIPANT_CREATOR,
                        CTOR_CHANNEL_PARTICIPANT_ADMIN,
                        CTOR_CHAT_PARTICIPANT_CREATOR,
                        CTOR_CHAT_PARTICIPANT_ADMIN
                });
        String chCreator = partDescs[0];
        String chAdmin   = partDescs[1];
        String grCreator = partDescs[2];
        String grAdmin   = partDescs[3];

        if (chCreator != null) ctx.addClass(ClassNames.TL_CHANNEL_PARTICIPANT_CREATOR, chCreator);
        if (chAdmin != null)   ctx.addClass(ClassNames.TL_CHANNEL_PARTICIPANT_ADMIN, chAdmin);
        if (grCreator != null) ctx.addClass(ClassNames.TL_CHAT_PARTICIPANT_CREATOR, grCreator);
        if (grAdmin != null)   ctx.addClass(ClassNames.TL_CHAT_PARTICIPANT_ADMIN, grAdmin);

        if (msgCtrlDesc != null && chCreator != null && chAdmin != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if (m.isStatic || !"Ljava/lang/String;".equals(m.returnDesc)
                        || m.paramDescs.length != 2 || !"J".equals(m.paramDescs[0]) || !"J".equals(m.paramDescs[1])
                        || m.getInsnsSize() < 40 || m.getInsnsSize() > 260) {
                    continue;
                }
                if (!m.checksInstanceOf(chCreator) || !m.checksInstanceOf(chAdmin)) continue;

                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                    if (rf.typeDesc != null && rf.typeDesc.startsWith("L")
                            && !rf.typeDesc.startsWith("Ljava/") && !rf.typeDesc.startsWith("Landroid/")) {
                        ctx.addField("MessagesController", "channelAdmins", rf.name);
                        break;
                    }
                }

                String chatFullDesc = null;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                    if (mr.paramDescs.length == 1 && "J".equals(mr.paramDescs[0])
                            && mr.returnDesc != null && mr.returnDesc.startsWith("L")
                            && !mr.returnDesc.startsWith("Ljava/") && !mr.returnDesc.startsWith("Landroid/")
                            && !mr.returnDesc.equals(chatDesc) && !mr.returnDesc.equals(userDesc)) {
                        ctx.addMethod("MessagesController", "getChatFull", mr.name);
                        chatFullDesc = mr.returnDesc;
                        break;
                    }
                }

                if (chatFullDesc != null) {
                    if (!ctx.classMap.containsKey(ClassNames.TLRPC_CHAT_FULL)) {
                        ctx.addClass(ClassNames.TLRPC_CHAT_FULL, chatFullDesc);
                    }
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, m.name, m.paramDescs, chatFullDesc)) {
                        if (rf.typeDesc != null && rf.typeDesc.startsWith("L")
                                && !rf.typeDesc.startsWith("Ljava/") && !rf.typeDesc.startsWith("Landroid/")) {
                            ctx.addField("TLRPC$ChatFull", "participants", rf.name);
                            for (DexScanner.FieldInfo rf2 : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, m.name, m.paramDescs, rf.typeDesc)) {
                                if ("Ljava/util/ArrayList;".equals(rf2.typeDesc)) {
                                    ctx.addField("TLRPC$ChatParticipants", "participants", rf2.name);
                                    break;
                                }
                            }
                            break;
                        }
                    }
                }
                if (grCreator != null) {
                    String cur = scanner.getSuperClass(grCreator);
                    while (cur != null && !"Ljava/lang/Object;".equals(cur)) {
                        boolean foundUid = false;
                        for (DexScanner.FieldInfo rf3 : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, m.name, m.paramDescs, cur)) {
                            if ("J".equals(rf3.typeDesc)) {
                                ctx.addField("TLRPC$ChatParticipant", "user_id", rf3.name);
                                foundUid = true;
                                break;
                            }
                        }
                        if (foundUid) break;
                        cur = scanner.getSuperClass(cur);
                    }
                }
                break;
            }
        }

        if (chatActDesc != null && chatDesc != null) {
            String curChatField = null;
            if (MappingContext.hasFieldNamed(scanner, chatActDesc, "currentChat")) {
                curChatField = "currentChat";
            }
            if (curChatField == null) {
                String candidate = null;
                int count = 0;
                for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                    if (!m.isStatic && m.paramDescs.length == 0 && chatDesc.equals(m.returnDesc) && m.getInsnsSize() <= 10) {
                        List<DexScanner.FieldInfo> rfs = scanner.getReadInstanceFieldsInMethod(chatActDesc, m.name, m.paramDescs, chatActDesc);
                        if (rfs.size() == 1 && chatDesc.equals(rfs.get(0).typeDesc)) {
                            candidate = rfs.get(0).name;
                            count++;
                        }
                    }
                }
                if (count == 1) {
                    curChatField = candidate;
                }
            }
            if (curChatField == null && chCreator != null && chAdmin != null) {
                final String caD = chatActDesc;
                final String cD = chatDesc;
                final String chC = chCreator;
                final String chA = chAdmin;
                final String[] found = new String[1];
                scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                    for (DexScanner.MethodInfo m : methods) {
                        if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                                && "J".equals(m.paramDescs[0])
                                && m.checksInstanceOf(chC) && m.checksInstanceOf(chA)) {
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, caD)) {
                                if (cD.equals(rf.typeDesc)) {
                                    found[0] = rf.name;
                                    return true;
                                }
                            }
                        }
                    }
                    return false;
                });
                curChatField = found[0];
            }
            if (curChatField != null) {
                ctx.addField("ChatActivity", "currentChat", curChatField);
            }
        }

        if (chatActDesc != null) {
            String chatFullDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT_FULL);
            if (!MappingContext.hasClass(scanner, chatFullDesc)) {
                chatFullDesc = "Lorg/telegram/tgnet/TLRPC$ChatFull;";
            }
            String curChatInfoField = null;
            if (MappingContext.hasFieldNamed(scanner, chatActDesc, "chatInfo")) {
                curChatInfoField = "chatInfo";
            } else if (MappingContext.hasFieldNamed(scanner, chatActDesc, "currentChatInfo")) {
                curChatInfoField = "currentChatInfo";
            } else if (MappingContext.hasClass(scanner, chatFullDesc)) {
                curChatInfoField = scanner.findSingleField(chatActDesc, false, chatFullDesc);
            }
            if (curChatInfoField != null) {
                ctx.addField("ChatActivity", "currentChatInfo", curChatInfoField);
            }
        }
    }

    private static String[] findTlClassesByCtor(
            DexScanner scanner, String tlObjectDesc, String[] rawClassNames, int[] ctorConsts) {
        int n = rawClassNames.length;
        String[] result = new String[n];
        int remaining = 0;
        for (int i = 0; i < n; i++) {
            String rawDesc = DexScanner.javaToDesc(rawClassNames[i]);
            if (MappingContext.hasClass(scanner, rawDesc)) {
                result[i] = rawDesc;
            } else {
                remaining++;
            }
        }
        if (remaining == 0) return result;
        final int[] left = {remaining};
        scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (tlObjectDesc != null && !scanner.isSubclassOf(desc, tlObjectDesc)) return false;
            for (DexScanner.MethodInfo m : methods) {
                boolean candidate = "<clinit>".equals(m.name)
                        || (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1);
                if (!candidate) continue;
                m.forEachConstInt(val -> {
                    if (left[0] == 0) return;
                    for (int i = 0; i < n; i++) {
                        if (result[i] == null && val == ctorConsts[i]) {
                            result[i] = desc;
                            left[0]--;
                        }
                    }
                });
                if (left[0] == 0) return true;
            }
            return false;
        });
        return result;
    }

    public static void resolveObfuscatedTgnetBase(MappingContext ctx, DexScanner scanner, String msgObjDesc, String chatActDesc) {
        String tlObjectDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
        String rawMsgDesc = DexScanner.javaToDesc(ClassNames.MESSAGE);
        boolean needMsgResolve = !MappingContext.hasClass(scanner, rawMsgDesc) || !MappingContext.hasFieldNamed(scanner, rawMsgDesc, "flags");
        if (needMsgResolve && msgObjDesc != null && tlObjectDesc != null) {
            String bestMsgOwnerField = null;
            String bestMsgDesc = null;
            String bestDeserName = null;
            if (MappingContext.hasClass(scanner, rawMsgDesc)) {
                bestMsgDesc = rawMsgDesc;
                bestDeserName = MappingContext.hasMethodNamed(scanner, rawMsgDesc, "TLdeserialize") ? "TLdeserialize" : null;
            } else {
                int bestFieldCount = 0;
                for (DexScanner.FieldInfo f : scanner.getFields(msgObjDesc)) {
                    if (f.isStatic || !scanner.isSubclassOf(f.typeDesc, tlObjectDesc)) continue;
                    List<DexScanner.FieldInfo> tFields = scanner.getFields(f.typeDesc);
                    if (tFields.size() < 50 || tFields.size() <= bestFieldCount) continue;
                    for (DexScanner.MethodInfo tm : scanner.getMethods(f.typeDesc)) {
                        if (tm.isStatic && f.typeDesc.equals(tm.returnDesc) && tm.paramDescs.length == 3
                                && "I".equals(tm.paramDescs[1]) && "Z".equals(tm.paramDescs[2])) {
                            bestFieldCount = tFields.size();
                            bestMsgOwnerField = f.name;
                            bestMsgDesc = f.typeDesc;
                            bestDeserName = tm.name;
                            break;
                        }
                    }
                }
            }
            if (bestMsgDesc != null) {
                ctx.addClass(ClassNames.MESSAGE, bestMsgDesc);
                if (bestMsgOwnerField != null) {
                    ctx.addField("MessageObject", "messageOwner", bestMsgOwnerField);
                }
                if (bestDeserName != null) {
                    ctx.addMethod("TLRPC$Message", "TLdeserialize", bestDeserName);
                }
                if (!ctx.methodMap.containsKey("MessageObject#getDialogIdStatic")
                        || !ctx.fieldMap.containsKey("TLRPC$Message#dialog_id")) {
                    for (DexScanner.MethodInfo mm : scanner.getMethods(msgObjDesc)) {
                        if (mm.isStatic && "J".equals(mm.returnDesc) && mm.paramDescs.length == 1
                                && bestMsgDesc.equals(mm.paramDescs[0])) {
                            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(msgObjDesc, mm.name, mm.paramDescs, bestMsgDesc)) {
                                if ("J".equals(wf.typeDesc)) {
                                    ctx.addMethod("MessageObject", "getDialogIdStatic", mm.name);
                                    ctx.addField("TLRPC$Message", "dialog_id", wf.name);
                                    break;
                                }
                            }
                            if (ctx.fieldMap.containsKey("TLRPC$Message#dialog_id")) break;
                        }
                    }
                }

                // Resolve TLRPC$Message#attachPath from readAttachPath(?, J) -> V
                String attachPathCandidate = null;
                for (DexScanner.MethodInfo mm : scanner.getMethods(bestMsgDesc)) {
                    if (!mm.isStatic && "V".equals(mm.returnDesc) && mm.paramDescs.length == 2
                            && "J".equals(mm.paramDescs[1])) {
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(bestMsgDesc, mm.name, mm.paramDescs, bestMsgDesc)) {
                            if ("Ljava/lang/String;".equals(wf.typeDesc)) {
                                attachPathCandidate = wf.name;
                            }
                        }
                        break;
                    }
                }
                if (attachPathCandidate != null) {
                    ctx.addField("TLRPC$Message", "attachPath", attachPathCandidate);
                }

                // Resolve TLRPC$Message fields (flags, id, from_id, peer_id, date, message) from TL_message_secret readParams
                final String msgDescFinal = bestMsgDesc;
                final String tlObjFinal = tlObjectDesc;
                final String[] peerDescHolder = new String[1];
                for (DexScanner.FieldInfo f : scanner.getFields(msgDescFinal)) {
                    if (!f.isStatic && scanner.isSubclassOf(f.typeDesc, tlObjFinal)) {
                        List<DexScanner.FieldInfo> pfs = scanner.getFields(f.typeDesc);
                        int longs = 0;
                        for (DexScanner.FieldInfo pf : pfs) {
                            if (!pf.isStatic && "J".equals(pf.typeDesc)) longs++;
                        }
                        if (longs == 3 && pfs.size() <= 5) {
                            peerDescHolder[0] = f.typeDesc;
                            break;
                        }
                    }
                }
                if (peerDescHolder[0] != null) {
                    ctx.addClass("org.telegram.tgnet.TLRPC$Peer", peerDescHolder[0]);
                }

                scanner.findClassByPredicate(null, msgDescFinal, (desc, fields, methods) -> {
                    for (DexScanner.MethodInfo m : methods) {
                        if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                                && "Z".equals(m.paramDescs[1]) && m.getInsnsSize() >= 100 && m.getInsnsSize() <= 250) {
                            List<DexScanner.FieldInfo> wfs = scanner.getWrittenFieldsInMethod(desc, m.name, m.paramDescs, msgDescFinal);
                            List<String> ints = new ArrayList<>();
                            List<String> peers = new ArrayList<>();
                            String firstStr = null;
                            for (DexScanner.FieldInfo wf : wfs) {
                                if ("I".equals(wf.typeDesc) && !ints.contains(wf.name)) {
                                    ints.add(wf.name);
                                } else if (peerDescHolder[0] != null && peerDescHolder[0].equals(wf.typeDesc) && !peers.contains(wf.name)) {
                                    peers.add(wf.name);
                                } else if ("Ljava/lang/String;".equals(wf.typeDesc) && firstStr == null) {
                                    firstStr = wf.name;
                                }
                            }
                            if (ints.size() >= 3 && peers.size() >= 2 && firstStr != null) {
                                ctx.addField("TLRPC$Message", "flags", ints.get(0));
                                ctx.addField("TLRPC$Message", "id", ints.get(1));
                                ctx.addField("TLRPC$Message", "date", ints.get(2));
                                ctx.addField("TLRPC$Message", "from_id", peers.get(0));
                                ctx.addField("TLRPC$Message", "peer_id", peers.get(1));
                                ctx.addField("TLRPC$Message", "message", firstStr);
                                return true;
                            }
                        }
                    }
                    return false;
                });

                // Resolve TLRPC$Message#ttl via method containing 0x7FFFFFFF (Integer.MAX_VALUE)
                String ttlField = null;
                if (chatActDesc != null) {
                    for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                        if (!m.isStatic && m.paramDescs.length == 1 && msgObjDesc.equals(m.paramDescs[0])
                                && m.containsConstInt(0x7FFFFFFF)) {
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(chatActDesc, m.name, m.paramDescs, bestMsgDesc)) {
                                if ("I".equals(rf.typeDesc)) {
                                    ttlField = rf.name;
                                    break;
                                }
                            }
                            if (ttlField != null) break;
                        }
                    }
                }
                if (ttlField == null) {
                    for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                        if (m.containsConstInt(0x7FFFFFFF)) {
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(msgObjDesc, m.name, m.paramDescs, bestMsgDesc)) {
                                if ("I".equals(rf.typeDesc)) {
                                    ttlField = rf.name;
                                    break;
                                }
                            }
                            if (ttlField != null) break;
                        }
                    }
                }
                if (ttlField != null) {
                    ctx.addField("TLRPC$Message", "ttl", ttlField);
                }

                // Resolve TLRPC$Message#random_id via ChatActivity#sendSecretMessageRead (reads random_id J)
                String randomIdField = null;
                if (chatActDesc != null) {
                    String readSecretM = ctx.methodMap.get("ChatActivity#sendSecretMessageRead");
                    if (readSecretM != null) {
                        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                            if (!m.isStatic && readSecretM.equals(m.name) && m.paramDescs.length == 2
                                    && msgObjDesc.equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(chatActDesc, m.name, m.paramDescs, bestMsgDesc)) {
                                    if ("J".equals(rf.typeDesc)) {
                                        randomIdField = rf.name;
                                        break;
                                    }
                                }
                                if (randomIdField != null) break;
                            }
                        }
                    }
                }
                if (randomIdField != null) {
                    ctx.addField("TLRPC$Message", "random_id", randomIdField);
                }

                // Resolve TLRPC$Message#media + TLRPC$MessageMedia (unique >=40-field TLObject field != TLRPC$Message)
                for (DexScanner.FieldInfo f : scanner.getFields(bestMsgDesc)) {
                    if (!f.isStatic && !bestMsgDesc.equals(f.typeDesc)
                            && scanner.isSubclassOf(f.typeDesc, tlObjectDesc)
                            && scanner.getFields(f.typeDesc).size() >= 40) {
                        ctx.addField("TLRPC$Message", "media", f.name);
                        ctx.addClass("org.telegram.tgnet.TLRPC$MessageMedia", f.typeDesc);
                        break;
                    }
                }

                // Resolve TLRPC$Message fields (out, noforwards, via_bot_id, grouped_id, entities, post_author)
                // from the largest TL_message.readParams across all subclasses (including multi-hop subclasses under R8)
                final int[] bestMsgReadInsns = {0};
                final List<DexScanner.FieldInfo>[] bestMsgReadWrites = new List[1];
                scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                    if (!scanner.isSubclassOf(desc, msgDescFinal)) return false;
                    for (DexScanner.MethodInfo m : methods) {
                        if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                                && "Z".equals(m.paramDescs[1]) && m.getInsnsSize() > 300
                                && m.getInsnsSize() > bestMsgReadInsns[0]) {
                            List<DexScanner.FieldInfo> wfs = scanner.getWrittenFieldsInMethod(desc, m.name, m.paramDescs, msgDescFinal);
                            List<String> longs = new ArrayList<>();
                            List<String> bools = new ArrayList<>();
                            for (DexScanner.FieldInfo wf : wfs) {
                                if ("J".equals(wf.typeDesc) && !longs.contains(wf.name)) {
                                    longs.add(wf.name);
                                } else if ("Z".equals(wf.typeDesc) && !bools.contains(wf.name)) {
                                    bools.add(wf.name);
                                }
                            }
                            if (longs.size() >= 3 && bools.size() >= 10) {
                                bestMsgReadInsns[0] = m.getInsnsSize();
                                bestMsgReadWrites[0] = wfs;
                            }
                        }
                    }
                    return false;
                });
                if (bestMsgReadWrites[0] != null) {
                    List<String> longs = new ArrayList<>();
                    List<String> bools = new ArrayList<>();
                    String entitiesField = null;
                    String postAuthorField = null;
                    for (DexScanner.FieldInfo wf : bestMsgReadWrites[0]) {
                        if ("J".equals(wf.typeDesc) && !longs.contains(wf.name)) {
                            longs.add(wf.name);
                        } else if ("Z".equals(wf.typeDesc) && !bools.contains(wf.name)) {
                            bools.add(wf.name);
                        } else if (entitiesField == null && "Ljava/util/ArrayList;".equals(wf.typeDesc)) {
                            entitiesField = wf.name;
                        } else if (entitiesField != null && postAuthorField == null
                                && "Ljava/lang/String;".equals(wf.typeDesc)) {
                            postAuthorField = wf.name;
                        }
                    }
                    if (longs.size() >= 3) {
                        ctx.addField("TLRPC$Message", "via_bot_id", longs.get(0));
                        ctx.addField("TLRPC$Message", "grouped_id", longs.get(2));
                    }
                    if (bools.size() >= 10) {
                        ctx.addField("TLRPC$Message", "out", bools.get(0));
                        ctx.addField("TLRPC$Message", "noforwards", bools.get(9));
                    }
                    if (entitiesField != null) {
                        ctx.addField("TLRPC$Message", "entities", entitiesField);
                    }
                    if (postAuthorField != null) {
                        ctx.addField("TLRPC$Message", "post_author", postAuthorField);
                    }
                }

                resolveMessageFwdHeader(ctx, scanner, bestMsgDesc, tlObjectDesc, null, null);
            }
        }
    }

    public static void resolveMessageFwdHeader(
            MappingContext ctx,
            DexScanner scanner,
            String msgDesc,
            String tlObjectDesc,
            String fwdFromFieldHint,
            String fwdHeaderDescHint) {
        if (msgDesc == null) return;
        String resolvedFwdField = fwdFromFieldHint;
        String resolvedFwdDesc = fwdHeaderDescHint;

        if (resolvedFwdDesc == null) {
            for (DexScanner.FieldInfo f : scanner.getFields(msgDesc)) {
                if (f.isStatic) continue;
                if (resolvedFwdField != null && resolvedFwdField.equals(f.name)) {
                    resolvedFwdDesc = f.typeDesc;
                    break;
                }
                if (tlObjectDesc != null && !scanner.isSubclassOf(f.typeDesc, tlObjectDesc)) continue;
                List<DexScanner.FieldInfo> hfs = scanner.getFields(f.typeDesc);
                int ints = 0, strs = 0, peers = 0, bools = 0;
                for (DexScanner.FieldInfo hf : hfs) {
                    if (hf.isStatic) continue;
                    if ("I".equals(hf.typeDesc)) ints++;
                    else if ("Ljava/lang/String;".equals(hf.typeDesc)) strs++;
                    else if ("Z".equals(hf.typeDesc)) bools++;
                    else peers++;
                }
                if (ints >= 3 && strs >= 2 && peers >= 2 && bools >= 2) {
                    resolvedFwdField = f.name;
                    resolvedFwdDesc = f.typeDesc;
                    break;
                }
            }
        }

        if (resolvedFwdField != null) {
            ctx.addField("TLRPC$Message", "fwd_from", resolvedFwdField);
        }
        if (resolvedFwdDesc == null) return;
        ctx.addClass(ClassNames.MESSAGE_FWD_HEADER, resolvedFwdDesc);

        final String fwdDescFinal = resolvedFwdDesc;
        final String peerDescFinal = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$Peer");
        final String[] dateFieldHolder = new String[1];
        final String[] fromIdFieldHolder = new String[1];
        final String[] fromNameFieldHolder = new String[1];
        final String[] postAuthorFieldHolder = new String[1];
        scanner.findClassByPredicate(null, (sd, sfs, sms) -> {
            if (!fwdDescFinal.equals(sd) && !scanner.isSubclassOf(sd, fwdDescFinal)) return false;
            for (DexScanner.MethodInfo sm : sms) {
                if (!sm.isStatic && "V".equals(sm.returnDesc) && sm.paramDescs.length == 2
                        && "Z".equals(sm.paramDescs[1]) && sm.getInsnsSize() > 30) {
                    List<DexScanner.FieldInfo> wf = scanner.getWrittenFieldsInMethod(sd, sm.name, sm.paramDescs, fwdDescFinal);
                    List<String> wInts = new ArrayList<>();
                    List<String> wPeers = new ArrayList<>();
                    List<String> wStrs = new ArrayList<>();
                    for (DexScanner.FieldInfo wi : wf) {
                        if ("I".equals(wi.typeDesc) && !wInts.contains(wi.name)) {
                            wInts.add(wi.name);
                        } else if (peerDescFinal != null && peerDescFinal.equals(wi.typeDesc) && !wPeers.contains(wi.name)) {
                            wPeers.add(wi.name);
                        } else if ("Ljava/lang/String;".equals(wi.typeDesc) && !wStrs.contains(wi.name)) {
                            wStrs.add(wi.name);
                        }
                    }
                    if (wInts.size() >= 2) {
                        dateFieldHolder[0] = wInts.contains("date") ? "date" : wInts.get(1);
                        if (!wPeers.isEmpty()) {
                            fromIdFieldHolder[0] = wPeers.contains("from_id") ? "from_id" : wPeers.get(0);
                        }
                        if (!wStrs.isEmpty()) {
                            fromNameFieldHolder[0] = wStrs.contains("from_name") ? "from_name" : wStrs.get(0);
                        }
                        if (wStrs.size() >= 2) {
                            postAuthorFieldHolder[0] = wStrs.contains("post_author") ? "post_author" : wStrs.get(1);
                        }
                        return true;
                    }
                }
            }
            return false;
        });
        if (dateFieldHolder[0] == null) {
            for (DexScanner.FieldInfo hf : scanner.getFields(resolvedFwdDesc)) {
                if (!hf.isStatic && "I".equals(hf.typeDesc) && "date".equals(hf.name)) {
                    dateFieldHolder[0] = "date";
                    break;
                }
            }
        }
        if (dateFieldHolder[0] != null) {
            ctx.addField("TLRPC$MessageFwdHeader", "date", dateFieldHolder[0]);
        }
        if (fromIdFieldHolder[0] != null) {
            ctx.addField("TLRPC$MessageFwdHeader", "from_id", fromIdFieldHolder[0]);
        }
        if (fromNameFieldHolder[0] != null) {
            ctx.addField("TLRPC$MessageFwdHeader", "from_name", fromNameFieldHolder[0]);
        }
        if (postAuthorFieldHolder[0] != null) {
            ctx.addField("TLRPC$MessageFwdHeader", "post_author", postAuthorFieldHolder[0]);
        }
    }

}
