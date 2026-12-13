package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolves {@code DispatchQueue} and {@code MessagesStorage} database/queue/secret-cleanup mappings.
 */
public final class StorageAndQueueResolver {

    private StorageAndQueueResolver() {}

    public static String resolveMessagesStorageDatabaseField(DexScanner scanner, String msgStorageDesc) {
        final String dbDesc = "Lorg/telegram/SQLite/SQLiteDatabase;";
        if (MappingContext.hasFieldNamed(scanner, msgStorageDesc, "database")) {
            return "database";
        }
        String single = scanner.findSingleField(msgStorageDesc, false, dbDesc);
        if (single != null) {
            return single;
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            if (!m.isStatic && m.usesString("PRAGMA secure_delete = ON")) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        msgStorageDesc, m.name, m.paramDescs, msgStorageDesc)) {
                    if (dbDesc.equals(wf.typeDesc)) {
                        return wf.name;
                    }
                }
            }
        }
        return null;
    }

    public static void resolveDispatchQueueAndStorageQueue(
            MappingContext ctx, DexScanner scanner, String msgStorageDesc) {
        String dqDesc = null;

        // 1. Check non-inlined MessagesStorage#getStorageQueue() returning a Thread-backed queue
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            if (!m.isStatic && m.paramDescs.length == 0 && isDispatchQueueClass(scanner, m.returnDesc)) {
                ctx.addMethod("MessagesStorage", "getStorageQueue", m.name);
                dqDesc = m.returnDesc;
                break;
            }
        }

        // 2. Always map MessagesStorage#storageQueue field directly (essential when getStorageQueue() is R8-inlined)
        String storageQueueField = MappingContext.hasFieldNamed(scanner, msgStorageDesc, "storageQueue")
                ? "storageQueue" : null;
        for (DexScanner.FieldInfo f : scanner.getFields(msgStorageDesc)) {
            if (f.isStatic) continue;
            if (isDispatchQueueClass(scanner, f.typeDesc)) {
                if (storageQueueField == null || "storageQueue".equals(f.name)) {
                    storageQueueField = f.name;
                }
                if (dqDesc == null) {
                    dqDesc = f.typeDesc;
                }
                if ("storageQueue".equals(f.name)) break;
            }
        }
        if (storageQueueField != null) {
            ctx.addField("MessagesStorage", "storageQueue", storageQueueField);
        }

        // 3. Resolve Utilities#stageQueue directly via "stageQueue" literal in Utilities.<clinit>
        String utilDesc = DexScanner.javaToDesc(ClassNames.UTILITIES);
        String stageQueueField = MappingContext.hasFieldNamed(scanner, utilDesc, "stageQueue")
                ? "stageQueue" : null;
        DexScanner.FieldInfo stageWritten = scanner.findStaticFieldWrittenAfterString(
                utilDesc, "<clinit>", new String[0], "stageQueue", utilDesc, null, 12);
        if (stageWritten != null) {
            if (stageQueueField == null) {
                stageQueueField = stageWritten.name;
            }
            if (dqDesc == null && isDispatchQueueClass(scanner, stageWritten.typeDesc)) {
                dqDesc = stageWritten.typeDesc;
            }
        }

        if (dqDesc == null) return;

        ctx.addClass("org.telegram.messenger.DispatchQueue", dqDesc);
        String postRunName = resolveDispatchQueuePostRunnable(scanner, dqDesc);
        if (postRunName != null) {
            ctx.addMethod("DispatchQueue", "postRunnable", postRunName);
        }

        if (stageQueueField == null) {
            for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(utilDesc, "<clinit>", new String[0], utilDesc)) {
                if (dqDesc.equals(wf.typeDesc)
                        || scanner.isSubclassOf(wf.typeDesc, dqDesc)
                        || scanner.isSubclassOf(dqDesc, wf.typeDesc)) {
                    stageQueueField = wf.name;
                    break;
                }
            }
        }
        if (stageQueueField != null) {
            ctx.addField("Utilities", "stageQueue", stageQueueField);
        }
    }

    private static boolean isDispatchQueueClass(DexScanner scanner, String desc) {
        if (desc == null || !desc.startsWith("L") || desc.startsWith("Ljava/") || desc.startsWith("Landroid/")) {
            return false;
        }
        if (!scanner.isSubclassOf(desc, "Ljava/lang/Thread;")) {
            return false;
        }
        boolean has1 = false;
        boolean has2 = false;
        for (DexScanner.MethodInfo dm : scanner.getMethods(desc)) {
            if (dm.isStatic || !("Z".equals(dm.returnDesc) || "V".equals(dm.returnDesc))) continue;
            if (dm.paramDescs.length == 1 && "Ljava/lang/Runnable;".equals(dm.paramDescs[0])) {
                has1 = true;
            } else if (dm.paramDescs.length == 2
                    && "Ljava/lang/Runnable;".equals(dm.paramDescs[0])
                    && "J".equals(dm.paramDescs[1])) {
                has2 = true;
            }
            if (has1 && has2) return true;
        }
        return false;
    }

    private static String resolveDispatchQueuePostRunnable(DexScanner scanner, String dqDesc) {
        String delayedName = null;
        List<DexScanner.MethodInfo> singleArg = new ArrayList<>();
        for (DexScanner.MethodInfo dm : scanner.getMethods(dqDesc)) {
            if (dm.isStatic || !("Z".equals(dm.returnDesc) || "V".equals(dm.returnDesc))) continue;
            if (dm.paramDescs.length == 2
                    && "Ljava/lang/Runnable;".equals(dm.paramDescs[0])
                    && "J".equals(dm.paramDescs[1])) {
                delayedName = dm.name;
            } else if (dm.paramDescs.length == 1 && "Ljava/lang/Runnable;".equals(dm.paramDescs[0])) {
                if ("postRunnable".equals(dm.name)) {
                    return "postRunnable";
                }
                singleArg.add(dm);
            }
        }
        if (singleArg.isEmpty()) return null;
        if (delayedName != null) {
            for (DexScanner.MethodInfo dm : singleArg) {
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(dqDesc, dm.name, dm.paramDescs, dqDesc)) {
                    if (delayedName.equals(mr.name) && mr.paramDescs.length == 2
                            && "Ljava/lang/Runnable;".equals(mr.paramDescs[0])
                            && "J".equals(mr.paramDescs[1])) {
                        return dm.name;
                    }
                }
            }
        }
        DexScanner.MethodInfo shortest = singleArg.get(0);
        for (int i = 1; i < singleArg.size(); i++) {
            if (singleArg.get(i).getInsnsSize() < shortest.getInsnsSize()) {
                shortest = singleArg.get(i);
            }
        }
        return shortest.name;
    }

    public static void resolveMessagesStorageSecretMediaCleanup(
            MappingContext ctx, DexScanner scanner, String msgStorageDesc) {
        if (msgStorageDesc == null) return;

        // 1. MessagesStorage#createTaskForSecretMedia(long, SparseArray)
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2) continue;
            boolean sigOk = ("J".equals(m.paramDescs[0]) && "Landroid/util/SparseArray;".equals(m.paramDescs[1]))
                    || ("Landroid/util/SparseArray;".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1]));
            if (sigOk && m.usesString("REPLACE INTO enc_tasks_v4 VALUES(?, ?, ?, ?)")) {
                ctx.addMethod("MessagesStorage", "createTaskForSecretMedia", m.name);
                break;
            }
        }

        // 2. MessagesStorage#emptyMessagesMedia lambda (either on MessagesStorage or R8-extracted Runnable)
        String[] emptyQueries = new String[]{
                "SELECT data, mid, date, uid, custom_params FROM messages_v2 WHERE mid IN (%s) AND uid = %d",
                "SELECT data, mid, date, uid, custom_params FROM messages_v2 WHERE mid IN ("
        };
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            for (String q : emptyQueries) {
                if (m.usesString(q)) {
                    ctx.addMethod("MessagesStorage", "emptyMessagesMediaLambda", m.name);
                    return;
                }
            }
        }

        for (String q : emptyQueries) {
            String runnableDesc = scanner.findClassByStrings("", null, q);
            if (runnableDesc == null || msgStorageDesc.equals(runnableDesc)) continue;
            for (DexScanner.MethodInfo m : scanner.getMethods(runnableDesc)) {
                if (!m.isStatic && "run".equals(m.name) && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    String disc = m.findSwitchCaseForString(q);
                    if (disc != null) {
                        ctx.addClass(ClassNames.EMPTY_MESSAGES_MEDIA_RUNNABLE, runnableDesc);
                        int colon = disc.indexOf(':');
                        if (colon > 0 && colon < disc.length() - 1) {
                            try {
                                ctx.addTlDiscriminator(
                                        ClassNames.EMPTY_MESSAGES_MEDIA_RUNNABLE,
                                        disc.substring(0, colon),
                                        Integer.parseInt(disc.substring(colon + 1)));
                            } catch (NumberFormatException ignored) {}
                        }
                        return;
                    }
                }
            }
        }
    }
}
