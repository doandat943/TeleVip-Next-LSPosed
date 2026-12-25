package com.magiii.televipnext.telegram.obfuscate.auto.tgnet;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Resolves SQLite, MessagesController extras, pinned dialogs, obfuscated chat flags, and sponsored messages mappings.
 */
public final class TgnetStorageResolver {

    private TgnetStorageResolver() {}

    public static void resolveObfuscatedChatFlags(MappingContext ctx, DexScanner scanner) {
        String chatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT);
        if (chatDesc == null) return;
        if (MappingContext.hasFieldNamed(scanner, chatDesc, "kicked")) {
            ctx.addField("TLRPC$Chat", "kicked", "kicked");
        }
        if (MappingContext.hasFieldNamed(scanner, chatDesc, "broadcast")
                || ctx.fieldMap.containsKey("TLRPC$Chat#noforwards")) {
            return;
        }
        final AtomicReference<List<String>> bestBools = new AtomicReference<>();
        final AtomicReference<List<String>> bestLongs = new AtomicReference<>();
        final AtomicReference<List<String>> bestStrings = new AtomicReference<>();
        final AtomicReference<List<String>> bestLists = new AtomicReference<>();
        final List<List<String>> shortBoolLists = new ArrayList<>();
        scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (!chatDesc.equals(desc) && !scanner.isSubclassOf(desc, chatDesc)) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc)
                        && m.paramDescs.length == 2 && "Z".equals(m.paramDescs[1])
                        && m.getInsnsSize() > 50) {
                    List<String> bools = new ArrayList<>();
                    List<String> longs = new ArrayList<>();
                    List<String> strings = new ArrayList<>();
                    List<String> lists = new ArrayList<>();
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(desc, m.name, m.paramDescs, chatDesc)) {
                        if ("Z".equals(wf.typeDesc) && !bools.contains(wf.name)) {
                            bools.add(wf.name);
                        } else if ("J".equals(wf.typeDesc) && !longs.contains(wf.name)) {
                            longs.add(wf.name);
                        } else if ("Ljava/lang/String;".equals(wf.typeDesc) && !strings.contains(wf.name)) {
                            strings.add(wf.name);
                        } else if ("Ljava/util/ArrayList;".equals(wf.typeDesc) && !lists.contains(wf.name)) {
                            lists.add(wf.name);
                        }
                    }
                    if (m.getInsnsSize() > 200) {
                        List<String> cur = bestBools.get();
                        if (bools.size() >= 20 && (cur == null || bools.size() > cur.size())) {
                            bestBools.set(bools);
                            bestLongs.set(longs);
                            bestStrings.set(strings);
                            bestLists.set(lists);
                        }
                    }
                    if (bools.size() >= 3 && bools.size() < 20) {
                        shortBoolLists.add(bools);
                    }
                }
            }
            return false;
        });
        List<String> bools = bestBools.get();
        if (bools != null && bools.size() > 4) {
            String creatorFld = bools.get(0);
            String leftFld = bools.get(1);
            ctx.addField("TLRPC$Chat", "creator", creatorFld);
            ctx.addField("TLRPC$Chat", "left", leftFld);
            ctx.addField("TLRPC$Chat", "broadcast", bools.get(2));
            ctx.addField("TLRPC$Chat", "megagroup", bools.get(4));
            if (bools.size() > 5) ctx.addField("TLRPC$Chat", "restricted", bools.get(5));
            if (bools.size() > 11) ctx.addField("TLRPC$Chat", "slowmode_enabled", bools.get(11));
            if (bools.size() > 15) ctx.addField("TLRPC$Chat", "gigagroup", bools.get(15));
            if (bools.size() > 16) ctx.addField("TLRPC$Chat", "noforwards", bools.get(16));
            if (bools.size() > 17) ctx.addField("TLRPC$Chat", "join_to_send", bools.get(17));
            if (bools.size() > 18) ctx.addField("TLRPC$Chat", "join_request", bools.get(18));
            if (bools.size() > 19) ctx.addField("TLRPC$Chat", "forum", bools.get(19));
            if (bools.size() > 26) ctx.addField("TLRPC$Chat", "monoforum", bools.get(26));
            if (!ctx.fieldMap.containsKey("TLRPC$Chat#kicked")) {
                for (List<String> sb : shortBoolLists) {
                    if (creatorFld.equals(sb.get(0)) && !leftFld.equals(sb.get(1)) && sb.contains(leftFld)) {
                        ctx.addField("TLRPC$Chat", "kicked", sb.get(1));
                        break;
                    }
                }
            }
        }
        List<String> longs = bestLongs.get();
        if (longs != null && !longs.isEmpty()) {
            ctx.addField("TLRPC$Chat", "id", longs.get(0));
            if (longs.size() >= 2) {
                ctx.addField("TLRPC$Chat", "access_hash", longs.get(1));
            }
            if (longs.size() > 3) {
                ctx.addField("TLRPC$Chat", "send_paid_messages_stars", longs.get(3));
            }
        }
        List<String> strings = bestStrings.get();
        if (strings != null && !strings.isEmpty()) {
            ctx.addField("TLRPC$Chat", "title", strings.get(0));
            if (strings.size() >= 2) {
                ctx.addField("TLRPC$Chat", "username", strings.get(1));
            }
        }
        List<String> lists = bestLists.get();
        if (lists != null && lists.size() >= 2) {
            ctx.addField("TLRPC$Chat", "usernames", lists.get(1));
        }

        if (!MappingContext.hasFieldNamed(scanner, chatDesc, "admin_rights")) {
            String tlObjDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
            Map<String, Integer> typeCounts = new HashMap<>();
            List<DexScanner.FieldInfo> rightsCands = new ArrayList<>();
            for (DexScanner.FieldInfo f : scanner.getFields(chatDesc)) {
                if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")) continue;
                if (tlObjDesc != null && !scanner.isSubclassOf(f.typeDesc, tlObjDesc)) continue;
                List<DexScanner.FieldInfo> subFs = scanner.getFields(f.typeDesc);
                if (subFs == null || subFs.size() < 10) continue;
                int bCnt = 0;
                int otherCnt = 0;
                for (DexScanner.FieldInfo sf : subFs) {
                    if (sf.isStatic) continue;
                    if ("Z".equals(sf.typeDesc)) bCnt++;
                    else if (!"I".equals(sf.typeDesc)) otherCnt++;
                }
                if (bCnt >= 10 && otherCnt == 0) {
                    typeCounts.merge(f.typeDesc, 1, Integer::sum);
                    rightsCands.add(f);
                }
            }
            for (DexScanner.FieldInfo f : rightsCands) {
                if (Integer.valueOf(1).equals(typeCounts.get(f.typeDesc))) {
                    ctx.addField("TLRPC$Chat", "admin_rights", f.name);
                    break;
                }
            }
        }
    }

    public static void resolveSQLite(MappingContext ctx, DexScanner scanner) {
        String dbDesc = "Lorg/telegram/SQLite/SQLiteDatabase;";
        String cursorDesc = "Lorg/telegram/SQLite/SQLiteCursor;";
        String stmtDesc = "Lorg/telegram/SQLite/SQLitePreparedStatement;";
        if (scanner.getMethods(dbDesc).isEmpty()) return;

        ctx.addMethod("SQLiteDatabase", "queryFinalized",
                scanner.findSingleMethod(dbDesc, false, cursorDesc, "Ljava/lang/String;", "[Ljava/lang/Object;"));
        ctx.addMethod("SQLiteDatabase", "executeFast",
                scanner.findSingleMethod(dbDesc, false, stmtDesc, "Ljava/lang/String;"));

        if (!scanner.getMethods(cursorDesc).isEmpty()) {
            ctx.addMethod("SQLiteCursor", "next", scanner.findSingleMethod(cursorDesc, false, "Z"));
            ctx.addMethod("SQLiteCursor", "byteBufferValue",
                    scanner.findSingleMethod(cursorDesc, false, "Lorg/telegram/tgnet/NativeByteBuffer;", "I"));

            String intValMeth = null;
            if (MappingContext.hasMethodNamed(scanner, cursorDesc, "intValue")) {
                intValMeth = "intValue";
            } else {
                for (DexScanner.MethodInfo m : scanner.getMethods(cursorDesc)) {
                    if (!m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(cursorDesc, m.name, m.paramDescs, cursorDesc)) {
                            if ("columnIntValue".equals(ref.name) && "I".equals(ref.returnDesc)
                                    && ref.paramDescs.length == 2 && "J".equals(ref.paramDescs[0]) && "I".equals(ref.paramDescs[1])) {
                                intValMeth = m.name;
                                break;
                            }
                        }
                        if (intValMeth != null) break;
                    }
                }
            }
            ctx.addMethod("SQLiteCursor", "intValue", intValMeth);
            ctx.addMethod("SQLiteCursor", "longValue", scanner.findSingleMethod(cursorDesc, false, "J", "I"));

            for (DexScanner.MethodInfo m : scanner.getMethods(cursorDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(cursorDesc, m.name, new String[0], stmtDesc)) {
                        if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                            ctx.addMethod("SQLiteCursor", "dispose", m.name);
                            ctx.addMethod("SQLitePreparedStatement", "dispose", ref.name);
                            break;
                        }
                    }
                }
            }
        }

        if (!scanner.getMethods(stmtDesc).isEmpty()) {
            ctx.addMethod("SQLitePreparedStatement", "bindByteBuffer",
                    scanner.findSingleMethod(stmtDesc, false, "V", "I", "Lorg/telegram/tgnet/NativeByteBuffer;"));
            ctx.addMethod("SQLitePreparedStatement", "bindInteger",
                    scanner.findSingleMethod(stmtDesc, false, "V", "I", "I"));
            ctx.addMethod("SQLitePreparedStatement", "bindLong",
                    scanner.findSingleMethod(stmtDesc, false, "V", "I", "J"));

            String requeryMeth = null;
            if (MappingContext.hasZeroArgMethodNamed(scanner, stmtDesc, "requery")) {
                requeryMeth = "requery";
            } else {
                for (DexScanner.MethodInfo m : scanner.getMethods(stmtDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(stmtDesc, m.name, new String[0], stmtDesc)) {
                            if ("reset".equals(ref.name) && ref.paramDescs.length == 1 && "J".equals(ref.paramDescs[0])) {
                                requeryMeth = m.name;
                                break;
                            }
                        }
                        if (requeryMeth != null) break;
                    }
                }
            }
            ctx.addMethod("SQLitePreparedStatement", "requery", requeryMeth);
            String stepMeth = MappingContext.hasZeroArgMethodNamed(scanner, stmtDesc, "step")
                    ? "step"
                    : scanner.findSingleMethod(stmtDesc, false, "I");
            if (stepMeth == null) {
                // Fallback when R8 changes step() return type to void (e.g. Nekogram)
                for (DexScanner.MethodInfo m : scanner.getMethods(stmtDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(stmtDesc, m.name, new String[0], stmtDesc)) {
                            if ("step".equals(ref.name) && ref.paramDescs.length == 1 && "J".equals(ref.paramDescs[0])) {
                                stepMeth = m.name;
                                break;
                            }
                        }
                        if (stepMeth != null) break;
                    }
                }
            }
            ctx.addMethod("SQLitePreparedStatement", "step", stepMeth);
        }
    }

    public static void resolveDialogMessageField(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String deleteMeth, String[] deleteParamDescs) {
        // 1. Mixed-mode raw field preservation
        for (DexScanner.FieldInfo f : scanner.getFields(msgCtrlDesc)) {
            if (!f.isStatic && "dialogMessage".equals(f.name)) {
                String getLong = findLongSparseArrayGet(scanner, f.typeDesc);
                if (getLong != null) {
                    ctx.addClass(ClassNames.LONG_SPARES_ARRAY, f.typeDesc);
                    ctx.addMethod("LongSparseArray", "get", getLong);
                    resolveLongSparseArrayHelperMethods(ctx, scanner, f.typeDesc);
                    ctx.addField("MessagesController", "dialogMessage", f.name);
                    return;
                }
            }
        }

        // 2. Map all candidate LongSparseArray fields on MessagesController
        Map<String, String> lsaFieldTypes = new HashMap<>();
        Map<String, String> lsaTypeGetMethod = new HashMap<>();
        for (DexScanner.FieldInfo f : scanner.getFields(msgCtrlDesc)) {
            if (!f.isStatic && !f.typeDesc.startsWith("Lorg/telegram/")
                    && !f.typeDesc.startsWith("Landroid/") && !f.typeDesc.startsWith("Ljava/")) {
                String getLong = lsaTypeGetMethod.get(f.typeDesc);
                if (getLong == null && !lsaTypeGetMethod.containsKey(f.typeDesc)) {
                    getLong = findLongSparseArrayGet(scanner, f.typeDesc);
                    lsaTypeGetMethod.put(f.typeDesc, getLong);
                }
                if (getLong != null) {
                    lsaFieldTypes.put(f.name, f.typeDesc);
                }
            }
        }
        if (lsaFieldTypes.isEmpty()) return;

        // 3. Find dialogMessage via 2-arg helper (J, ArrayList) or (ArrayList, J)
        Set<String> delCalledNames = new HashSet<>();
        if (deleteMeth != null) {
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(msgCtrlDesc, deleteMeth, deleteParamDescs, msgCtrlDesc)) {
                if (ref.paramDescs.length == 2
                        && (("J".equals(ref.paramDescs[0]) && "Ljava/util/ArrayList;".equals(ref.paramDescs[1]))
                        || ("Ljava/util/ArrayList;".equals(ref.paramDescs[0]) && "J".equals(ref.paramDescs[1])))) {
                    delCalledNames.add(ref.name);
                }
            }
        }

        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || m.paramDescs.length != 2 || !delCalledNames.contains(m.name)) continue;
            boolean isTwoArg = ("J".equals(m.paramDescs[0]) && "Ljava/util/ArrayList;".equals(m.paramDescs[1]))
                    || ("Ljava/util/ArrayList;".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1]));
            if (!isTwoArg) continue;
            int insns = m.getInsnsSize();
            if (insns < 20 || insns > 220) continue;

            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if (lsaFieldTypes.containsKey(rf.name)) {
                    String lsaType = lsaFieldTypes.get(rf.name);
                    ctx.addClass(ClassNames.LONG_SPARES_ARRAY, lsaType);
                    ctx.addMethod("LongSparseArray", "get", lsaTypeGetMethod.get(lsaType));
                    resolveLongSparseArrayHelperMethods(ctx, scanner, lsaType);
                    ctx.addField("MessagesController", "dialogMessage", rf.name);
                    return;
                }
            }
        }
    }

    public static String findLongSparseArrayGet(DexScanner scanner, String lsaDesc) {
        String fallback = null;
        for (DexScanner.MethodInfo lm : scanner.getMethods(lsaDesc)) {
            if (!lm.isStatic && "Ljava/lang/Object;".equals(lm.returnDesc)
                    && lm.paramDescs.length == 1 && "J".equals(lm.paramDescs[0])) {
                if ("get".equals(lm.name)) return "get";
                if (fallback == null) fallback = lm.name;
            }
        }
        return fallback;
    }

    private static void resolveLongSparseArrayHelperMethods(
            MappingContext ctx, DexScanner scanner, String lsaDesc) {
        String sizeM = MappingContext.hasZeroArgMethodNamed(scanner, lsaDesc, "size")
                ? "size"
                : scanner.findSingleMethod(lsaDesc, false, "I");
        if (sizeM != null) {
            ctx.addMethod("LongSparseArray", "size", sizeM);
        }
        String keyAtM = MappingContext.hasMethodNamed(scanner, lsaDesc, "keyAt")
                ? "keyAt"
                : scanner.findSingleMethod(lsaDesc, false, "J", "I");
        if (keyAtM != null) {
            ctx.addMethod("LongSparseArray", "keyAt", keyAtM);
        }
        String valueAtM = MappingContext.hasMethodNamed(scanner, lsaDesc, "valueAt")
                ? "valueAt"
                : scanner.findSingleMethod(lsaDesc, false, "Ljava/lang/Object;", "I");
        if (valueAtM != null) {
            ctx.addMethod("LongSparseArray", "valueAt", valueAtM);
        }
        String removeM = null;
        String fallbackVoidLong = null;
        for (DexScanner.MethodInfo lm : scanner.getMethods(lsaDesc)) {
            if (!lm.isStatic && "V".equals(lm.returnDesc)
                    && lm.paramDescs.length == 1 && "J".equals(lm.paramDescs[0])) {
                if ("remove".equals(lm.name) || "delete".equals(lm.name)) {
                    removeM = lm.name;
                    break;
                }
                if (fallbackVoidLong == null) {
                    fallbackVoidLong = lm.name;
                }
            }
        }
        if (removeM == null) {
            removeM = fallbackVoidLong;
        }
        if (removeM != null) {
            ctx.addMethod("LongSparseArray", "remove", removeM);
        }
    }

    public static void resolveMessagesControllerExtras(MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        String checkPromo = null;
        String[] checkPromoParams = null;
        String[] promoNeedles = {"proxyDialogAddress", "proxy_dialog", "nextPromoInfoCheckTime"};
        for (String needle : promoNeedles) {
            checkPromo = scanner.findMethodByString(msgCtrlDesc, needle, false, "V", "Z");
            if (checkPromo != null) {
                checkPromoParams = new String[]{"Z"};
                break;
            }
        }
        if (checkPromo == null) {
            for (String needle : promoNeedles) {
                checkPromo = scanner.findMethodByString(msgCtrlDesc, needle, true, "V", msgCtrlDesc, "Z");
                if (checkPromo != null) {
                    checkPromoParams = new String[]{msgCtrlDesc, "Z"};
                    break;
                }
            }
        }
        if (checkPromo == null) {
            for (String needle : new String[]{"proxyDialogAddress", "proxy_dialog"}) {
                checkPromo = scanner.findMethodByString(msgCtrlDesc, needle, false, "V");
                if (checkPromo != null) {
                    checkPromoParams = new String[0];
                    break;
                }
            }
        }
        if (checkPromo != null) {
            ctx.addMethod("MessagesController", "checkPromoInfoInternal", checkPromo);
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, checkPromo, checkPromoParams, msgCtrlDesc)) {
                if (mr.paramDescs.length == 0 && "Landroid/content/SharedPreferences;".equals(mr.returnDesc)) {
                    ctx.addMethod("MessagesController", "getGlobalMainSettings", mr.name);
                    break;
                }
            }
        }

        String promoDlgField = scanner.findSingleField(msgCtrlDesc, false,
                ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$Dialog"));
        if (promoDlgField != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0
                        || m.name.startsWith("lambda$")) continue;
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(msgCtrlDesc, m.name, new String[0], msgCtrlDesc)) {
                    if (promoDlgField.equals(wf.name)) {
                        ctx.addMethod("MessagesController", "removePromoDialog", m.name);
                        break;
                    }
                }
            }
        }

        // MessagesController#suggestedLangCode (read from SharedPreferences "suggestedLangCode" in <init>)
        if (MappingContext.hasFieldNamed(scanner, msgCtrlDesc, "suggestedLangCode")) {
            ctx.addField("MessagesController", "suggestedLangCode", "suggestedLangCode");
        } else {
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if (m.isStatic || !"<init>".equals(m.name) || m.codeOff == 0) continue;
                if (!m.usesString("suggestedLangCode")) continue;
                DexScanner.FieldInfo written = scanner.findInstanceFieldWrittenAfterString(
                        msgCtrlDesc, "<init>", m.paramDescs,
                        "suggestedLangCode", msgCtrlDesc, "Ljava/lang/String;", 5, false);
                if (written != null) {
                    ctx.addField("MessagesController", "suggestedLangCode", written.name);
                    break;
                }
            }
        }

        String userDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
        String storyEntitiesUser = null;
        String entitiesStrField = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                    && userDesc.equals(m.paramDescs[0])
                    && m.usesString("disabled") && m.usesString("premium") && m.usesString("enabled")) {
                storyEntitiesUser = m.name;
                break;
            }
        }
        if (storyEntitiesUser != null) {
            ctx.addMethod("MessagesController", "storyEntitiesAllowed2", storyEntitiesUser);
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, storyEntitiesUser, new String[]{userDesc}, msgCtrlDesc)) {
                if ("Ljava/lang/String;".equals(rf.typeDesc)) {
                    entitiesStrField = rf.name;
                    break;
                }
            }
        }
        List<DexScanner.MethodInfo> zeroArgStoryMethods = new ArrayList<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                    && m.usesString("disabled") && m.usesString("premium") && m.usesString("enabled")) {
                zeroArgStoryMethods.add(m);
            }
        }
        String entitiesZeroMethod = null;
        if (entitiesStrField != null) {
            for (DexScanner.MethodInfo m : zeroArgStoryMethods) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, m.name, new String[0], msgCtrlDesc)) {
                    if (entitiesStrField.equals(rf.name)) {
                        entitiesZeroMethod = m.name;
                        break;
                    }
                }
                if (entitiesZeroMethod != null) break;
            }
        } else if (storyEntitiesUser != null && !zeroArgStoryMethods.isEmpty()) {
            // In R8-inlined builds (e.g. Telegram 13.4.0), match the unique config-entry field read by both storyEntitiesAllowed(User) and storyEntitiesAllowed()
            Set<String> userFields = new HashSet<>();
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, storyEntitiesUser, new String[]{userDesc}, null)) {
                if (rf.typeDesc != null && rf.typeDesc.startsWith("L")
                        && !rf.typeDesc.startsWith("Ljava/") && !rf.typeDesc.equals(userDesc)) {
                    userFields.add(rf.name + ":" + rf.typeDesc);
                }
            }
            Map<String, List<String>> fieldToZeroMethods = new HashMap<>();
            for (DexScanner.MethodInfo m : zeroArgStoryMethods) {
                Set<String> seen = new HashSet<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, m.name, new String[0], null)) {
                    String key = rf.name + ":" + rf.typeDesc;
                    if (userFields.contains(key) && seen.add(key)) {
                        fieldToZeroMethods.computeIfAbsent(key, k -> new ArrayList<>()).add(m.name);
                    }
                }
            }
            int bestShareCount = Integer.MAX_VALUE;
            for (Map.Entry<String, List<String>> e : fieldToZeroMethods.entrySet()) {
                int cnt = e.getValue().size();
                if (cnt > 0 && cnt < bestShareCount) {
                    bestShareCount = cnt;
                    entitiesZeroMethod = e.getValue().get(0);
                }
            }
        }
        if (entitiesZeroMethod != null) {
            ctx.addMethod("MessagesController", "storyEntitiesAllowed", entitiesZeroMethod);
        }
        String storiesEnabledMethod = null;
        if (MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "storiesEnabled")) {
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if (!m.isStatic && "storiesEnabled".equals(m.name)
                        && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    storiesEnabledMethod = m.name;
                    break;
                }
            }
        }
        if (storiesEnabledMethod == null) {
            for (DexScanner.MethodInfo m : zeroArgStoryMethods) {
                if (m.name.equals(entitiesZeroMethod)) continue;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, m.name, new String[0], msgCtrlDesc)) {
                    if ("Ljava/lang/String;".equals(rf.typeDesc)) {
                        storiesEnabledMethod = m.name;
                        break;
                    }
                }
                if (storiesEnabledMethod != null) break;
            }
        }
        if (storiesEnabledMethod == null) {
            for (DexScanner.MethodInfo m : zeroArgStoryMethods) {
                if (!m.name.equals(entitiesZeroMethod)) {
                    storiesEnabledMethod = m.name;
                    break;
                }
            }
        }
        if (storiesEnabledMethod != null) {
            ctx.addMethod("MessagesController", "storiesEnabled", storiesEnabledMethod);
        }
    }

    private static void resolvePinnedDialogRequestFields(MappingContext ctx, DexScanner scanner) {
        String getDialogsDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_GET_DIALOGS);
        if (MappingContext.hasClass(scanner, getDialogsDesc)) {
            if (MappingContext.hasFieldNamed(scanner, getDialogsDesc, "folder_id")) {
                ctx.addField("TLRPC$TL_messages_getDialogs", "folder_id", "folder_id");
            } else {
                List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                        scanner, getDialogsDesc, getDialogsDesc, "I");
                if (ints.size() >= 5) {
                    ctx.addField("TLRPC$TL_messages_getDialogs", "folder_id", ints.get(1));
                }
            }
        }

        String getPinnedDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_GET_PINNED_DIALOGS);
        if (MappingContext.hasClass(scanner, getPinnedDesc)) {
            if (MappingContext.hasFieldNamed(scanner, getPinnedDesc, "folder_id")) {
                ctx.addField("TLRPC$TL_messages_getPinnedDialogs", "folder_id", "folder_id");
            } else {
                String folderFld = scanner.findSingleField(getPinnedDesc, false, "I");
                if (folderFld != null) {
                    ctx.addField("TLRPC$TL_messages_getPinnedDialogs", "folder_id", folderFld);
                }
            }
        }

        String reorderDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_REORDER_PINNED_DIALOGS);
        if (MappingContext.hasClass(scanner, reorderDesc)) {
            if (MappingContext.hasFieldNamed(scanner, reorderDesc, "folder_id")) {
                ctx.addField("TLRPC$TL_messages_reorderPinnedDialogs", "folder_id", "folder_id");
            } else {
                List<String> ints = TgnetConstructorResolver.collectDistinctReadFieldsInSerialize(
                        scanner, reorderDesc, reorderDesc, "I");
                if (ints.size() >= 2) {
                    ctx.addField("TLRPC$TL_messages_reorderPinnedDialogs", "folder_id", ints.get(1));
                }
            }
            if (MappingContext.hasFieldNamed(scanner, reorderDesc, "order")) {
                ctx.addField("TLRPC$TL_messages_reorderPinnedDialogs", "order", "order");
            } else {
                String orderFld = scanner.findSingleField(reorderDesc, false, "Ljava/util/ArrayList;");
                if (orderFld == null) {
                    orderFld = scanner.findSingleField(reorderDesc, false, "Ljava/lang/Object;");
                }
                if (orderFld != null) {
                    ctx.addField("TLRPC$TL_messages_reorderPinnedDialogs", "order", orderFld);
                }
            }
        }
    }

    private static void resolveDialogPinnedNumField(
            MappingContext ctx,
            DexScanner scanner,
            String controllerDesc,
            DexScanner.MethodInfo pinMethod) {
        String dialogDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_DIALOG);
        if (!MappingContext.hasClass(scanner, dialogDesc)) return;
        if (MappingContext.hasFieldNamed(scanner, dialogDesc, "pinnedNum")) {
            ctx.addField("TLRPC$Dialog", "pinnedNum", "pinnedNum");
            return;
        }

        // pinnedNum is client-local (never serialized in TL_dialog.serializeToStream).
        // Exclude any already-mapped TLRPC$Dialog fields so writes to flags/folder_id cannot collide.
        java.util.Set<String> knownDialogFields = new java.util.HashSet<>();
        for (java.util.Map.Entry<String, String> e : ctx.fieldMap.entrySet()) {
            if (e.getKey().startsWith("TLRPC$Dialog#") && e.getValue() != null) {
                knownDialogFields.add(e.getValue());
            }
        }
        java.util.Set<String> candidates = new java.util.HashSet<>();
        for (DexScanner.FieldInfo f : scanner.getWrittenFieldsInMethod(
                controllerDesc, pinMethod.name, pinMethod.paramDescs, dialogDesc)) {
            if ("I".equals(f.typeDesc) && !knownDialogFields.contains(f.name)) {
                candidates.add(f.name);
            }
        }
        if (candidates.size() == 1) {
            ctx.addField("TLRPC$Dialog", "pinnedNum", candidates.iterator().next());
        }
    }

    public static void resolvePinnedDialogsMappings(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String msgStorageDesc) {
        if (msgCtrlDesc == null) return;

        resolvePinnedDialogRequestFields(ctx, scanner);

        String togglePinDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_TOGGLE_DIALOG_PIN);
        String reorderPinDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_REORDER_PINNED_DIALOGS);
        String lsaDesc = ctx.resolvedDescOrRaw(ClassNames.LONG_SPARES_ARRAY);

        // 1. MessagesController#pinDialog(long, boolean, InputPeer, long) -> boolean
        DexScanner.MethodInfo pinDialogMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 4
                    && "J".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1]) && "J".equals(m.paramDescs[3])) {
                if ("pinDialog".equals(m.name)) {
                    pinDialogMethod = m;
                    break;
                }
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        msgCtrlDesc, m.name, m.paramDescs, togglePinDesc)) {
                    if ("<init>".equals(ref.name)) {
                        pinDialogMethod = m;
                        break;
                    }
                }
                if (pinDialogMethod != null) break;
            }
        }
        if (pinDialogMethod != null) {
            ctx.addMethod("MessagesController", "pinDialog", pinDialogMethod.name);
            resolveDialogPinnedNumField(ctx, scanner, msgCtrlDesc, pinDialogMethod);

            // dialogs_dict
            if (MappingContext.hasFieldNamed(scanner, msgCtrlDesc, "dialogs_dict")) {
                ctx.addField("MessagesController", "dialogs_dict", "dialogs_dict");
            } else {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        msgCtrlDesc, pinDialogMethod.name, pinDialogMethod.paramDescs, msgCtrlDesc)) {
                    if (lsaDesc.equals(rf.typeDesc)) {
                        ctx.addField("MessagesController", "dialogs_dict", rf.name);
                        break;
                    }
                }
            }

            // getDialogs(int) and sortDialogs(LongSparseArray)
            String getDialogsMeth = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getDialogs")
                    ? "getDialogs" : null;
            String sortDialogsMeth = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "sortDialogs")
                    ? "sortDialogs" : null;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, pinDialogMethod.name, pinDialogMethod.paramDescs, msgCtrlDesc)) {
                if (getDialogsMeth == null && "Ljava/util/ArrayList;".equals(ref.returnDesc)
                        && ref.paramDescs.length == 1 && "I".equals(ref.paramDescs[0])) {
                    getDialogsMeth = ref.name;
                } else if (sortDialogsMeth == null && "V".equals(ref.returnDesc)
                        && ref.paramDescs.length == 1 && lsaDesc.equals(ref.paramDescs[0])) {
                    sortDialogsMeth = ref.name;
                }
            }
            if (getDialogsMeth != null) ctx.addMethod("MessagesController", "getDialogs", getDialogsMeth);
            if (sortDialogsMeth != null) ctx.addMethod("MessagesController", "sortDialogs", sortDialogsMeth);
        }

        // 2. MessagesController#reorderPinnedDialogs(int, ArrayList, long) or (int, long, ArrayList)
        DexScanner.MethodInfo reorderMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 3) continue;
            if (!"I".equals(m.paramDescs[0])) continue;
            boolean pairMatch = ("Ljava/util/ArrayList;".equals(m.paramDescs[1]) && "J".equals(m.paramDescs[2]))
                    || ("J".equals(m.paramDescs[1]) && "Ljava/util/ArrayList;".equals(m.paramDescs[2]));
            if (!pairMatch) continue;
            if ("reorderPinnedDialogs".equals(m.name)) {
                reorderMethod = m;
                break;
            }
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, reorderPinDesc)) {
                if ("<init>".equals(ref.name)) {
                    reorderMethod = m;
                    break;
                }
            }
            if (reorderMethod != null) break;
        }
        if (reorderMethod != null) {
            ctx.addMethod("MessagesController", "reorderPinnedDialogs", reorderMethod.name);
        }

        // 3. MessagesStorage#setDialogsPinned & putDialogsInternal & unpinAllDialogsExceptNew
        if (msgStorageDesc != null) {
            if (MappingContext.hasMethodNamed(scanner, msgStorageDesc, "setDialogsPinned")) {
                ctx.addMethod("MessagesStorage", "setDialogsPinned", "setDialogsPinned");
            } else if (reorderMethod != null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        msgCtrlDesc, reorderMethod.name, reorderMethod.paramDescs, msgStorageDesc)) {
                    if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 2
                            && "Ljava/util/ArrayList;".equals(ref.paramDescs[0])
                            && "Ljava/util/ArrayList;".equals(ref.paramDescs[1])) {
                        ctx.addMethod("MessagesStorage", "setDialogsPinned", ref.name);
                        break;
                    }
                }
            }

            if (MappingContext.hasMethodNamed(scanner, msgStorageDesc, "putDialogsInternal")) {
                ctx.addMethod("MessagesStorage", "putDialogsInternal", "putDialogsInternal");
            } else {
                String tlDialogsRawDesc = DexScanner.javaToDesc(ClassNames.TL_MESSAGES_DIALOGS);
                DexScanner.MethodInfo fallbackPut3 = null;
                String fallbackDlgParam3 = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                    int len = m.paramDescs.length;
                    if (len != 2 && len != 3) continue;
                    if (!(m.usesString("REPLACE INTO dialog_settings VALUES(?, ?)")
                            || m.usesString("REPLACE INTO dialogs VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"))) {
                        continue;
                    }
                    String dlgParam = null;
                    int intCount = 0;
                    int boolCount = 0;
                    for (String pd : m.paramDescs) {
                        if ("I".equals(pd)) {
                            intCount++;
                        } else if ("Z".equals(pd)) {
                            boolCount++;
                        } else if (dlgParam == null && (tlDialogsRawDesc.equals(pd)
                                || (pd.startsWith("L") && !pd.startsWith("Ljava/") && !pd.startsWith("Landroid/")))) {
                            dlgParam = pd;
                        }
                    }
                    if (len == 2 && intCount == 1 && dlgParam != null) {
                        ctx.addMethod("MessagesStorage", "putDialogsInternal", m.name);
                        if (!tlDialogsRawDesc.equals(dlgParam)
                                && !ctx.classMap.containsKey(ClassNames.TL_MESSAGES_DIALOGS)) {
                            ctx.addClass(ClassNames.TL_MESSAGES_DIALOGS, dlgParam);
                        }
                        fallbackPut3 = null;
                        break;
                    } else if (len == 3 && intCount == 1 && boolCount == 1 && dlgParam != null
                            && fallbackPut3 == null) {
                        fallbackPut3 = m;
                        fallbackDlgParam3 = dlgParam;
                    }
                }
                if (fallbackPut3 != null && !ctx.methodMap.containsKey("MessagesStorage#putDialogsInternal")) {
                    ctx.addMethod("MessagesStorage", "putDialogsInternal", fallbackPut3.name);
                    if (!tlDialogsRawDesc.equals(fallbackDlgParam3)
                            && !ctx.classMap.containsKey(ClassNames.TL_MESSAGES_DIALOGS)) {
                        ctx.addClass(ClassNames.TL_MESSAGES_DIALOGS, fallbackDlgParam3);
                    }
                }
            }
        }

        // 4. Direct int limit fields on MessagesController (Telegram <= 13.3 & forks)
        resolveLegacyPinnedLimitFields(ctx, scanner, msgCtrlDesc);

        boolean needUnpin = false;
        if (msgStorageDesc != null) {
            if (MappingContext.hasMethodNamed(scanner, msgStorageDesc, "unpinAllDialogsExceptNew")) {
                ctx.addMethod("MessagesStorage", "unpinAllDialogsExceptNew", "unpinAllDialogsExceptNew");
            } else {
                String unpinMethod = findUnpinAllExceptNewMethod(scanner, msgStorageDesc);
                if (unpinMethod != null) {
                    ctx.addMethod("MessagesStorage", "unpinAllDialogsExceptNew", unpinMethod);
                } else {
                    needUnpin = true;
                }
            }
        }
        boolean needAppConfigInt = !ctx.fieldMap.containsKey("MessagesController#maxPinnedDialogsCountDefault");

        if (needAppConfigInt || needUnpin) {
            final boolean searchUnpinRunner = needUnpin;
            final String[] unpinRunnerHolder = new String[1];
            final String[] appConfigIntHolder = new String[1];
            scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (unpinRunnerHolder[0] == null && searchUnpinRunner) {
                    for (DexScanner.MethodInfo m : methods) {
                        if ("run".equals(m.name) && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                                && usesUnpinDialogsSql(m)) {
                            unpinRunnerHolder[0] = desc;
                            break;
                        }
                    }
                }
                if (appConfigIntHolder[0] == null && needAppConfigInt) {
                    for (DexScanner.MethodInfo m : methods) {
                        if (m.codeOff != 0 && m.usesString("pinned_dialogs_count_max_default")
                                && m.usesString("maxPinnedDialogsCountDefault")) {
                            DexScanner.FieldInfo fi = scanner.findInstanceFieldWrittenAfterString(
                                    desc, m.name, m.paramDescs, "maxPinnedDialogsCountDefault", desc, null, 12);
                            if (fi != null && fi.typeDesc != null && fi.typeDesc.startsWith("L")
                                    && !fi.typeDesc.startsWith("Ljava/") && !fi.typeDesc.startsWith("Landroid/")) {
                                appConfigIntHolder[0] = fi.typeDesc;
                                break;
                            }
                        }
                    }
                }
                boolean unpinDone = !searchUnpinRunner || unpinRunnerHolder[0] != null;
                boolean appCfgDone = !needAppConfigInt || appConfigIntHolder[0] != null;
                return unpinDone && appCfgDone;
            });

            if (searchUnpinRunner && unpinRunnerHolder[0] != null) {
                ctx.addClass(ClassNames.UNPIN_DIALOGS_RUNNABLE, unpinRunnerHolder[0]);
            }

            if (appConfigIntHolder[0] != null) {
                String intCfgDesc = resolveConcreteAppConfigIntDesc(scanner, appConfigIntHolder[0]);
                ctx.addClass(ClassNames.APP_CONFIG_INT, intCfgDesc);
                String getIntMeth = findUniqueConcreteZeroArgMethod(scanner, intCfgDesc, "I");
                if (getIntMeth != null) {
                    ctx.addMethod("AppConfigInt", "get", getIntMeth);
                }
                String superCfgDesc = scanner.getSuperClass(intCfgDesc);
                if (superCfgDesc != null && !"Ljava/lang/Object;".equals(superCfgDesc)) {
                    String getKeyMeth = null;
                    for (DexScanner.MethodInfo sm : scanner.getMethods(superCfgDesc)) {
                        if (!sm.isStatic && sm.codeOff != 0 && "Ljava/lang/String;".equals(sm.returnDesc)
                                && sm.paramDescs.length == 0 && !"toString".equals(sm.name)) {
                            if ("key".equals(sm.name)) {
                                getKeyMeth = sm.name;
                                break;
                            }
                            if (getKeyMeth == null) {
                                getKeyMeth = sm.name;
                            }
                        }
                    }
                    if (getKeyMeth != null) {
                        ctx.addMethod("AppConfigInt", "getKey", getKeyMeth);
                    }
                }
            }
        }

        resolveSavedMessagesController(ctx, scanner);
        resolveMediaDataControllerFaveStickers(ctx, scanner, msgCtrlDesc);
    }

    private static String resolveConcreteAppConfigIntDesc(DexScanner scanner, String candidateDesc) {
        if (findUniqueConcreteZeroArgMethod(scanner, candidateDesc, "I") != null) {
            return candidateDesc;
        }
        // Interface-based forks (e.g. ConfigInt -> ConfigIntImpl, Cherrygram, Nullgram) expose a static
        // builder() whose 1-arg build(...) method constructs the concrete implementation class.
        for (DexScanner.MethodInfo mi : scanner.getMethods(candidateDesc)) {
            if (!mi.isStatic || mi.paramDescs.length != 0 || !mi.returnDesc.startsWith("L")
                    || mi.returnDesc.startsWith("Ljava/")) {
                continue;
            }
            String builderDesc = mi.returnDesc;
            for (DexScanner.MethodInfo bm : scanner.getMethods(builderDesc)) {
                if (bm.isStatic || bm.codeOff == 0 || bm.paramDescs.length != 1
                        || !bm.returnDesc.startsWith("L") || bm.returnDesc.startsWith("Ljava/")) {
                    continue;
                }
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        builderDesc, bm.name, bm.paramDescs, null)) {
                    if ("<init>".equals(mr.name) && mr.paramDescs.length >= 4
                            && "Ljava/lang/String;".equals(mr.paramDescs[0])
                            && findUniqueConcreteZeroArgMethod(scanner, mr.ownerDesc, "I") != null) {
                        return mr.ownerDesc;
                    }
                }
            }
        }
        return candidateDesc;
    }

    private static String findUniqueConcreteZeroArgMethod(
            DexScanner scanner, String classDesc, String returnDesc) {
        String match = null;
        for (DexScanner.MethodInfo mi : scanner.getMethods(classDesc)) {
            if (!mi.isStatic && mi.codeOff != 0 && returnDesc.equals(mi.returnDesc)
                    && mi.paramDescs.length == 0) {
                if (match == null) {
                    match = mi.name;
                } else {
                    return null;
                }
            }
        }
        return match;
    }

    private static String findUnpinAllExceptNewMethod(
            DexScanner scanner, String msgStorageDesc) {
        if (msgStorageDesc == null) return null;
        Set<String> helperLambdas = new HashSet<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            if (usesUnpinDialogsSql(m)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2) {
                    boolean isSig = ("I".equals(m.paramDescs[0]) && "Ljava/util/ArrayList;".equals(m.paramDescs[1]))
                            || ("Ljava/util/ArrayList;".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1]));
                    if (isSig) {
                        return m.name;
                    }
                }
                helperLambdas.add(m.name);
            }
        }
        if (helperLambdas.isEmpty()) return null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2) continue;
            boolean isSig = ("I".equals(m.paramDescs[0]) && "Ljava/util/ArrayList;".equals(m.paramDescs[1]))
                    || ("Ljava/util/ArrayList;".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1]));
            if (!isSig || helperLambdas.contains(m.name)) continue;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgStorageDesc, m.name, m.paramDescs, msgStorageDesc)) {
                if (helperLambdas.contains(ref.name)) {
                    return m.name;
                }
            }
        }
        return null;
    }

    private static boolean usesUnpinDialogsSql(DexScanner.MethodInfo m) {
        return m.usesString("SELECT did, folder_id FROM dialogs WHERE pinned > 0 AND did NOT IN (")
                || m.usesString("SELECT did, folder_id FROM dialogs WHERE pinned > 0 AND did NOT IN (%s)");
    }

    private static void resolveLegacyPinnedLimitFields(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        String[] prefKeys = {
                "maxPinnedDialogsCountDefault",
                "maxPinnedDialogsCountPremium",
                "maxFolderPinnedDialogsCountDefault",
                "maxFolderPinnedDialogsCountPremium",
                "dialogFiltersPinnedLimitDefault",
                "dialogFiltersPinnedLimitPremium",
                "dialogFiltersLimitDefault",
                "dialogFiltersLimitPremium",
                "dialogFiltersChatsLimitDefault",
                "dialogFiltersChatsLimitPremium",
                "savedDialogsPinnedLimitDefault",
                "savedDialogsPinnedLimitPremium",
                "maxFaveStickersCount",
                "stickersFavedLimitDefault",
                "stickersFavedLimitPremium"
        };
        for (String key : prefKeys) {
            if (MappingContext.hasFieldNamed(scanner, msgCtrlDesc, key)) {
                ctx.addField("MessagesController", key, key);
            }
        }
        if (MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "applyAppConfig")) {
            ctx.addMethod("MessagesController", "applyAppConfig", "applyAppConfig");
        }
        if (MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "updateConfig")) {
            ctx.addMethod("MessagesController", "updateConfig", "updateConfig");
        }

        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || m.codeOff == 0) continue;
            if (!"<init>".equals(m.name) && !"V".equals(m.returnDesc)) continue;
            if (!m.usesString("maxPinnedDialogsCountDefault")
                    && !m.usesString("maxPinnedDialogsCountPremium")
                    && !m.usesString("maxFolderPinnedDialogsCountDefault")
                    && !m.usesString("dialogFiltersPinnedLimitDefault")
                    && !m.usesString("dialog_filters_pinned_limit_default")
                    && !m.usesString("savedDialogsPinnedLimitDefault")
                    && !m.usesString("maxFaveStickersCount")) {
                continue;
            }
            if (!"<init>".equals(m.name) && m.usesString("dialog_filters_pinned_limit_default")
                    && !ctx.methodMap.containsKey("MessagesController#applyAppConfig")) {
                ctx.addMethod("MessagesController", "applyAppConfig", m.name);
            }
            if (!"<init>".equals(m.name) && m.usesString("maxFolderPinnedDialogsCountDefault")
                    && !ctx.methodMap.containsKey("MessagesController#updateConfig")) {
                ctx.addMethod("MessagesController", "updateConfig", m.name);
            }
            for (String prefKey : prefKeys) {
                if (ctx.fieldMap.containsKey("MessagesController#" + prefKey)) continue;
                DexScanner.FieldInfo fi = scanner.findInstanceFieldWrittenAfterString(
                        msgCtrlDesc, m.name, m.paramDescs, prefKey, msgCtrlDesc, "I", 12);
                if (fi != null) {
                    ctx.addField("MessagesController", prefKey, fi.name);
                }
            }
        }
    }

    private static void resolveSavedMessagesController(MappingContext ctx, DexScanner scanner) {
        String reorderDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_REORDER_PINNED_SAVED_DIALOGS);
        if (reorderDesc == null || !MappingContext.hasClass(scanner, reorderDesc)) return;

        final String[] methodHolder = new String[3];
        String smcDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic || !"V".equals(m.returnDesc)
                        || m.paramDescs.length != 1 || !"Ljava/util/ArrayList;".equals(m.paramDescs[0])) {
                    continue;
                }
                boolean callsReorderInit = false;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(desc, m.name, m.paramDescs, reorderDesc)) {
                    if ("<init>".equals(mr.name)) {
                        callsReorderInit = true;
                        break;
                    }
                }
                if (!callsReorderInit) continue;
                methodHolder[0] = m.name;
                for (DexScanner.MethodRef inner : scanner.getCalledMethodsInMethod(desc, m.name, m.paramDescs, desc)) {
                    if ("Z".equals(inner.returnDesc) && inner.paramDescs.length == 2
                            && "Ljava/util/ArrayList;".equals(inner.paramDescs[0])
                            && "Ljava/util/ArrayList;".equals(inner.paramDescs[1])) {
                        methodHolder[1] = inner.name;
                        break;
                    }
                }
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, desc)) {
                    if ("I".equals(rf.typeDesc)) {
                        methodHolder[2] = rf.name;
                        break;
                    }
                }
                return true;
            }
            return false;
        });
        if (smcDesc == null || methodHolder[0] == null) return;
        ctx.addClass(ClassNames.SAVED_MESSAGES_CONTROLLER, smcDesc);
        ctx.addMethod("SavedMessagesController", "updatePinnedOrderToServer", methodHolder[0]);
        if (methodHolder[1] != null) {
            ctx.addMethod("SavedMessagesController", "updatePinnedOrder", methodHolder[1]);
        }
        if (methodHolder[2] != null) {
            ctx.addField("SavedMessagesController", "currentAccount", methodHolder[2]);
        }
    }

    private static void resolveMediaDataControllerFaveStickers(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        String faveReqDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_FAVE_STICKER);
        String docDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_DOCUMENT);
        if (faveReqDesc == null || docDesc == null
                || !MappingContext.hasClass(scanner, faveReqDesc)
                || !MappingContext.hasClass(scanner, docDesc)) {
            return;
        }

        final String[] holder = new String[3];
        String mdcDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 5) {
                    continue;
                }
                if (!"I".equals(m.paramDescs[0])
                        || !"Ljava/lang/Object;".equals(m.paramDescs[1])
                        || !docDesc.equals(m.paramDescs[2])
                        || !"I".equals(m.paramDescs[3])
                        || !"Z".equals(m.paramDescs[4])) {
                    continue;
                }
                boolean callsFaveInit = false;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(desc, m.name, m.paramDescs, faveReqDesc)) {
                    if ("<init>".equals(mr.name)) {
                        callsFaveInit = true;
                        break;
                    }
                }
                if (!callsFaveInit) continue;
                holder[0] = m.name;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, desc)) {
                    if ("[Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                        holder[1] = rf.name;
                        break;
                    }
                }
                if (msgCtrlDesc != null) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            desc, m.name, m.paramDescs, msgCtrlDesc)) {
                        if ("I".equals(rf.typeDesc) || "S".equals(rf.typeDesc) || "B".equals(rf.typeDesc)) {
                            holder[2] = rf.name;
                            break;
                        }
                    }
                }
                return true;
            }
            return false;
        });
        if (mdcDesc == null || holder[0] == null) return;

        ctx.addClass(ClassNames.MEDIA_DATA_CONTROLLER, mdcDesc);
        ctx.addMethod("MediaDataController", "addRecentSticker", holder[0]);
        if (holder[1] != null) {
            ctx.addField("MediaDataController", "recentStickers", holder[1]);
        }
        if (holder[2] != null && !ctx.fieldMap.containsKey("MessagesController#maxFaveStickersCount")) {
            ctx.addField("MessagesController", "maxFaveStickersCount", holder[2]);
        }

        if (MappingContext.hasFieldNamed(scanner, mdcDesc, "currentAccount")) {
            ctx.addField("MediaDataController", "currentAccount", "currentAccount");
        } else {
            String cur = scanner.getSuperClass(mdcDesc);
            for (int hop = 0; hop < 4 && cur != null && !"Ljava/lang/Object;".equals(cur); hop++) {
                if (MappingContext.hasFieldNamed(scanner, cur, "currentAccount")) {
                    ctx.addField("MediaDataController", "currentAccount", "currentAccount");
                    break;
                }
                String singleInt = null;
                int intCount = 0;
                for (DexScanner.FieldInfo f : scanner.getFields(cur)) {
                    if (!f.isStatic && "I".equals(f.typeDesc)) {
                        singleInt = f.name;
                        intCount++;
                    }
                }
                if (intCount == 1 && singleInt != null) {
                    ctx.addField("MediaDataController", "currentAccount", singleInt);
                    break;
                }
                cur = scanner.getSuperClass(cur);
            }
        }
    }

    public static void resolveSponsoredMessagesMethod(MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String reqDescHint) {
        if (msgCtrlDesc == null) return;
        String mappedReq = ctx.classMap.get(ClassNames.TL_MESSAGES_GET_SPONSORED_MESSAGES);
        String reqDesc = reqDescHint != null
                ? reqDescHint
                : (mappedReq != null
                    ? DexScanner.javaToDesc(mappedReq)
                    : DexScanner.javaToDesc(ClassNames.TL_MESSAGES_GET_SPONSORED_MESSAGES));
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])
                    || "V".equals(m.returnDesc) || m.returnDesc.length() <= 1) {
                continue;
            }
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(msgCtrlDesc, m.name, m.paramDescs, reqDesc)) {
                if ("<init>".equals(ref.name)) {
                    ctx.addMethod("MessagesController", "getSponsoredMessages", m.name);
                    return;
                }
            }
        }
    }

    public static void resolveChatTitleAndDate(MappingContext ctx, DexScanner scanner, String chatDesc) {
        if (chatDesc == null) return;
        String titleField = ctx.fieldMap.get("TLRPC$Chat#title");
        if (titleField == null && MappingContext.hasFieldNamed(scanner, chatDesc, "title")) titleField = "title";
        String dateField = ctx.fieldMap.get("TLRPC$Chat#date");
        if (dateField == null && MappingContext.hasFieldNamed(scanner, chatDesc, "date")) dateField = "date";
        String creatorField = ctx.fieldMap.get("TLRPC$Chat#creator");
        if (creatorField == null && MappingContext.hasFieldNamed(scanner, chatDesc, "creator")) creatorField = "creator";
        String leftField = ctx.fieldMap.get("TLRPC$Chat#left");
        if (leftField == null && MappingContext.hasFieldNamed(scanner, chatDesc, "left")) leftField = "left";

        if (titleField == null || dateField == null || creatorField == null || leftField == null) {
            final String photoField = ctx.fieldMap.get("TLRPC$Chat#photo");
            final String chatPhotoDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT_PHOTO);
            final int[] bestSize = {0};
            final String[] bestTitle = {null};
            final String[] bestDate = {null};
            final String[] bestCreator = {null};
            final String[] bestLeft = {null};

            scanner.findClassByPredicate(null, chatDesc, (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (m.isStatic || !"V".equals(m.returnDesc)
                            || m.paramDescs.length != 2 || !"Z".equals(m.paramDescs[1])) {
                        continue;
                    }
                    List<DexScanner.FieldInfo> writes = scanner.getWrittenFieldsInMethod(
                            desc, m.name, m.paramDescs, chatDesc);
                    if (writes.size() < 20 || writes.size() <= bestSize[0]) continue;

                    String firstStr = null;
                    String dateAfterPhoto = null;
                    String candCreator = null;
                    String candLeft = null;
                    boolean seenPhoto = false;
                    for (DexScanner.FieldInfo wf : writes) {
                        if ("Z".equals(wf.typeDesc)) {
                            if (candCreator == null) {
                                candCreator = wf.name;
                            } else if (candLeft == null) {
                                candLeft = wf.name;
                            }
                        } else if (firstStr == null && "Ljava/lang/String;".equals(wf.typeDesc)) {
                            firstStr = wf.name;
                        }
                        if ((photoField != null && photoField.equals(wf.name))
                                || (chatPhotoDesc != null && chatPhotoDesc.equals(wf.typeDesc))) {
                            seenPhoto = true;
                        } else if (seenPhoto && dateAfterPhoto == null && "I".equals(wf.typeDesc)) {
                            dateAfterPhoto = wf.name;
                        }
                    }
                    if (firstStr != null && dateAfterPhoto != null) {
                        bestSize[0] = writes.size();
                        bestTitle[0] = firstStr;
                        bestDate[0] = dateAfterPhoto;
                        bestCreator[0] = candCreator;
                        bestLeft[0] = candLeft;
                    }
                }
                return false;
            });

            if (titleField == null) titleField = bestTitle[0];
            if (dateField == null) dateField = bestDate[0];
            if (creatorField == null) creatorField = bestCreator[0];
            if (leftField == null) leftField = bestLeft[0];
        }

        if (titleField != null && !ctx.fieldMap.containsKey("TLRPC$Chat#title")) {
            ctx.addField("TLRPC$Chat", "title", titleField);
        }
        if (dateField != null && !ctx.fieldMap.containsKey("TLRPC$Chat#date")) {
            ctx.addField("TLRPC$Chat", "date", dateField);
        }
        if (creatorField != null && !ctx.fieldMap.containsKey("TLRPC$Chat#creator")) {
            ctx.addField("TLRPC$Chat", "creator", creatorField);
        }
        if (leftField != null && !ctx.fieldMap.containsKey("TLRPC$Chat#left")) {
            ctx.addField("TLRPC$Chat", "left", leftField);
        }
    }
}
