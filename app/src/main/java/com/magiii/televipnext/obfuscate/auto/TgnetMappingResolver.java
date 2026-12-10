package com.magiii.televipnext.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves base tgnet ConnectionsManager, User, Message, and ForwardHeader mappings
 * and delegates TL constructor and SQLite/MessagesController extras resolution.
 */
final class TgnetMappingResolver {

    private TgnetMappingResolver() {}

    static String extractConnectionsManagerTypes(MappingContext ctx, DexScanner scanner) {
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
        ctx.addMethod("ConnectionsManager", "sendRequestInternal", bestSendReq.name);
        ctx.addClass(ClassNames.TL_OBJECT, bestSendReq.paramDescs[0]);
        ctx.addClass(ClassNames.REQUEST_DELEGATE, bestSendReq.paramDescs[1]);
        ctx.addClass(ClassNames.REQUEST_DELEGATE_TIMESTAMP, bestSendReq.paramDescs[2]);
        ctx.addClass(ClassNames.QUICK_ACK_DELEGATE, bestSendReq.paramDescs[3]);
        ctx.addClass(ClassNames.WRITE_TO_SOCKET_DELEGATE, bestSendReq.paramDescs[4]);
        for (DexScanner.MethodInfo rm : scanner.getMethods(bestSendReq.paramDescs[1])) {
            if (!rm.isStatic && "V".equals(rm.returnDesc) && rm.paramDescs.length == 2
                    && bestSendReq.paramDescs[0].equals(rm.paramDescs[0])) {
                ctx.addMethod("RequestDelegate", "run", rm.name);
                break;
            }
        }
        return bestSendReq.paramDescs[0];
    }

    static void resolveUserStringFields(MappingContext ctx, DexScanner scanner, String userDesc) {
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

    static void resolveUserContactFields(MappingContext ctx, DexScanner scanner, String userDesc) {
        if (userDesc == null || MappingContext.hasFieldNamed(scanner, userDesc, "mutual_contact")) {
            return;
        }
        scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (!userDesc.equals(scanner.getSuperClass(desc)) && !userDesc.equals(desc)) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && m.getInsnsSize() > 250) {
                    List<String> boolReads = new ArrayList<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, userDesc)) {
                        if ("Z".equals(rf.typeDesc) && !boolReads.contains(rf.name)) {
                            boolReads.add(rf.name);
                        }
                    }
                    if (boolReads.size() >= 5) {
                        ctx.addField("TLRPC$User", "self", boolReads.get(0));
                        ctx.addField("TLRPC$User", "contact", boolReads.get(1));
                        ctx.addField("TLRPC$User", "mutual_contact", boolReads.get(2));
                        ctx.addField("TLRPC$User", "deleted", boolReads.get(3));
                        ctx.addField("TLRPC$User", "bot", boolReads.get(4));
                        return true;
                    }
                }
            }
            return false;
        });
    }

    static void resolveObfuscatedTgnetBase(MappingContext ctx, DexScanner scanner, String msgObjDesc, String chatActDesc) {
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
                if (!ctx.methodMap.containsKey("MessageObject#getDialogId")) {
                    for (DexScanner.MethodInfo mm : scanner.getMethods(msgObjDesc)) {
                        if (mm.isStatic && "J".equals(mm.returnDesc) && mm.paramDescs.length == 1
                                && bestMsgDesc.equals(mm.paramDescs[0])) {
                            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(msgObjDesc, mm.name, mm.paramDescs, bestMsgDesc)) {
                                if ("J".equals(wf.typeDesc)) {
                                    ctx.addMethod("MessageObject", "getDialogId", mm.name);
                                    ctx.addField("TLRPC$Message", "dialog_id", wf.name);
                                    break;
                                }
                            }
                            if (ctx.methodMap.containsKey("MessageObject#getDialogId")) break;
                        }
                    }
                }

                // TLRPC$Message#readAttachPath: instance (?, J) -> V (writes message="", then attachPath=trim())
                String attachPathCandidate = null;
                for (DexScanner.MethodInfo mm : scanner.getMethods(bestMsgDesc)) {
                    if (!mm.isStatic && "V".equals(mm.returnDesc) && mm.paramDescs.length == 2
                            && "J".equals(mm.paramDescs[1])) {
                        ctx.addMethod("TLRPC$Message", "readAttachPath", mm.name);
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

    static void resolveMessageFwdHeader(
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

    static String resolveObfuscatedTgnetConstructors(MappingContext ctx, DexScanner scanner, String tlObjectDesc) {
        return TgnetConstructorMappingResolver.resolveObfuscatedTgnetConstructors(ctx, scanner, tlObjectDesc);
    }

    static void resolveObfuscatedChatFlags(MappingContext ctx, DexScanner scanner) {
        TgnetStorageAndExtrasMappingResolver.resolveObfuscatedChatFlags(ctx, scanner);
    }

    static void resolveSQLite(MappingContext ctx, DexScanner scanner) {
        TgnetStorageAndExtrasMappingResolver.resolveSQLite(ctx, scanner);
    }

    static void resolveDialogMessageField(MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String deleteMeth) {
        TgnetStorageAndExtrasMappingResolver.resolveDialogMessageField(ctx, scanner, msgCtrlDesc, deleteMeth);
    }

    static void resolveMessagesControllerExtras(MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        TgnetStorageAndExtrasMappingResolver.resolveMessagesControllerExtras(ctx, scanner, msgCtrlDesc);
    }

    static void resolvePinnedDialogsMappings(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String msgStorageDesc) {
        TgnetStorageAndExtrasMappingResolver.resolvePinnedDialogsMappings(ctx, scanner, msgCtrlDesc, msgStorageDesc);
    }

    static void resolveSponsoredMessagesMethod(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String reqDescHint) {
        TgnetStorageAndExtrasMappingResolver.resolveSponsoredMessagesMethod(ctx, scanner, msgCtrlDesc, reqDescHint);
    }
}
