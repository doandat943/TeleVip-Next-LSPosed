package com.magiii.televipnext.obfuscate.auto;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;

/** Stage and storage queues can be different classes within the same client. */
final class DispatchQueueMappingResolver {
    static final String CACHE_KEY = "dispatchQueueMappingRevision";
    static final int CACHE_REVISION = 1;
    private static final String RUNNABLE = "Ljava/lang/Runnable;";

    static boolean cacheCompatible(int revision) {
        return revision == CACHE_REVISION;
    }

    private DispatchQueueMappingResolver() {}

    static void resolveQueueTypes(MappingContext ctx, DexScanner scanner,
                                  String storageDesc, String utilitiesDesc) {
        Set<String> queueTypes = new LinkedHashSet<>();
        String resolved = ctx.resolvedDescOrRaw("org.telegram.messenger.DispatchQueue");
        if (resolved != null) queueTypes.add(resolved);
        collectQueueFields(scanner, utilitiesDesc, queueTypes);
        collectQueueFields(scanner, storageDesc, queueTypes);
        for (String type : queueTypes) {
            if (!scanner.isSubclassOf(type, "Ljava/lang/Thread;")) continue;
            String poster = resolvePostRunnable(scanner, type);
            if (poster != null) {
                ctx.addMethod("DispatchQueue:" + DexScanner.descToJava(type),
                        "postRunnable", poster);
            }
        }
    }

    private static void collectQueueFields(DexScanner scanner, String owner,
                                           Set<String> types) {
        if (owner == null) return;
        for (DexScanner.FieldInfo field : scanner.getFields(owner)) {
            if (field.typeDesc.startsWith("L")
                    && scanner.isSubclassOf(field.typeDesc, "Ljava/lang/Thread;")) {
                types.add(field.typeDesc);
            }
        }
    }

    static String resolvePostRunnable(DexScanner scanner, String queueDesc) {
        if (scanner == null || queueDesc == null) return null;
        List<DexScanner.MethodInfo> candidates = new ArrayList<>();
        for (DexScanner.MethodInfo method : scanner.getMethods(queueDesc)) {
            if (method.isStatic || method.paramDescs.length != 1
                    || !RUNNABLE.equals(method.paramDescs[0])
                    || (!"V".equals(method.returnDesc) && !"Z".equals(method.returnDesc))) {
                continue;
            }
            if ("postRunnable".equals(method.name)) return method.name;
            candidates.add(method);
        }

        String poster = null;
        for (DexScanner.MethodInfo candidate : candidates) {
            boolean invokesDelayedPost = false;
            for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                    queueDesc, candidate.name, candidate.paramDescs, null)) {
                if (isQueueDelayedPost(scanner, queueDesc, call)
                        || isHandlerPost(call)) {
                    invokesDelayedPost = true;
                    break;
                }
            }
            if (!invokesDelayedPost) continue;
            if (poster != null && !poster.equals(candidate.name)) return null;
            poster = candidate.name;
        }
        return poster;
    }

    private static boolean isQueueDelayedPost(DexScanner scanner, String queueDesc,
                                              DexScanner.MethodRef ref) {
        if (!Arrays.equals(ref.paramDescs, new String[]{RUNNABLE, "J"})
                || (!"V".equals(ref.returnDesc) && !"Z".equals(ref.returnDesc))
                || (!queueDesc.equals(ref.ownerDesc)
                    && !scanner.isSubclassOf(queueDesc, ref.ownerDesc))) return false;
        for (DexScanner.MethodInfo method : scanner.getMethods(ref.ownerDesc)) {
            if (!method.isStatic && method.name.equals(ref.name)
                    && method.returnDesc.equals(ref.returnDesc)
                    && Arrays.equals(method.paramDescs, ref.paramDescs)) return true;
        }
        return false;
    }

    private static boolean isHandlerPost(DexScanner.MethodRef ref) {
        return "Landroid/os/Handler;".equals(ref.ownerDesc)
                && "post".equals(ref.name)
                && "Z".equals(ref.returnDesc)
                && Arrays.equals(ref.paramDescs, new String[]{RUNNABLE});
    }
}
