package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.telegram.obfuscate.MappingKeys;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Shared mapping state and DEX helper utilities used by AutoMappingResolver collaborators.
 */
public final class MappingContext {

    public final Map<String, String> classMap;
    public final Map<String, String> fieldMap;
    public final Map<String, String> methodMap;
    public final Map<String, String> tlDiscriminatorMap;
    public final Set<String> missedSymbols = new LinkedHashSet<>();

    public MappingContext(
            Map<String, String> classMap,
            Map<String, String> fieldMap,
            Map<String, String> methodMap,
            Map<String, String> tlDiscriminatorMap) {
        this.classMap = classMap;
        this.fieldMap = fieldMap;
        this.methodMap = methodMap;
        this.tlDiscriminatorMap = tlDiscriminatorMap != null ? tlDiscriminatorMap : new HashMap<>();
    }

    public void recordMiss(String symbol) {
        if (symbol != null && !symbol.isEmpty()) {
            missedSymbols.add(symbol);
        }
    }

    public void addClass(String original, String resolvedDesc) {
        if (original == null) return;
        String missKey = "C:" + original;
        if (resolvedDesc != null) {
            classMap.put(original, DexScanner.descToJava(resolvedDesc));
            missedSymbols.remove(missKey);
        } else {
            recordMiss(missKey);
        }
    }

    public void addMethod(String simpleClass, String originalMethod, String resolvedMethod) {
        if (simpleClass == null || originalMethod == null) return;
        String key = MappingKeys.memberKey(simpleClass, originalMethod);
        String missKey = "M:" + key;
        if (resolvedMethod != null) {
            methodMap.put(key, resolvedMethod);
            missedSymbols.remove(missKey);
        } else {
            recordMiss(missKey);
        }
    }

    public void addField(String simpleClass, String originalField, String resolvedField) {
        if (simpleClass == null || originalField == null) return;
        String key = MappingKeys.memberKey(simpleClass, originalField);
        String missKey = "F:" + key;
        if (resolvedField != null) {
            fieldMap.put(key, resolvedField);
            missedSymbols.remove(missKey);
        } else {
            recordMiss(missKey);
        }
    }

    public void addTlDiscriminator(String originalClass, String fieldName, int value) {
        if (originalClass != null && fieldName != null) {
            tlDiscriminatorMap.put(originalClass, fieldName + ":" + value);
        }
    }

    public String resolvedDescOrRaw(String className) {
        String mapped = classMap.get(className);
        return DexScanner.javaToDesc(mapped != null ? mapped : className);
    }

    public static String findClassByStringsWithFallback(DexScanner scanner, String pkgPrefix, String superDesc, String... requiredStrings) {
        String found = scanner.findClassByStrings(pkgPrefix, superDesc, requiredStrings);
        if (found == null && pkgPrefix != null) {
            found = scanner.findClassByStrings(null, superDesc, requiredStrings);
        }
        return found;
    }

    public static String findFirstReadLongField(DexScanner scanner, String subDesc, String ownerDesc) {
        if (subDesc == null || ownerDesc == null) return null;
        for (DexScanner.MethodInfo m : scanner.getMethods(subDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(subDesc, m.name, m.paramDescs, ownerDesc)) {
                    if ("J".equals(rf.typeDesc)) {
                        return rf.name;
                    }
                }
            }
        }
        return null;
    }

    public static boolean instantiatesOrCallsInit(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m, String targetDesc) {
        if (scanner == null || ownerDesc == null || m == null || targetDesc == null) return false;
        if (m.instantiatesClass(targetDesc)) return true;
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                ownerDesc, m.name, m.paramDescs, targetDesc)) {
            if ("<init>".equals(ref.name)) return true;
        }
        return false;
    }

    public static boolean hasClass(DexScanner scanner, String desc) {
        return scanner.getSuperClass(desc) != null
                || !scanner.getMethods(desc).isEmpty()
                || !scanner.getFields(desc).isEmpty();
    }

    public static boolean hasFieldNamed(DexScanner scanner, String classDesc, String fieldName) {
        for (DexScanner.FieldInfo f : scanner.getFields(classDesc)) {
            if (fieldName.equals(f.name)) return true;
        }
        return false;
    }

    public static boolean hasMethodNamed(DexScanner scanner, String classDesc, String methodName) {
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (methodName.equals(m.name)) return true;
        }
        return false;
    }

    public static boolean hasZeroArgMethodNamed(DexScanner scanner, String classDesc, String methodName) {
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (!m.isStatic && methodName.equals(m.name) && m.paramDescs.length == 0) return true;
        }
        return false;
    }

    public static boolean hasStaticZeroArgMethodNamed(DexScanner scanner, String classDesc, String methodName) {
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (m.isStatic && methodName.equals(m.name) && m.paramDescs.length == 0) return true;
        }
        return false;
    }

    public static boolean hasStaticFieldOfType(DexScanner scanner, String classDesc, String typeDesc) {
        for (DexScanner.FieldInfo f : scanner.getFields(classDesc)) {
            if (f.isStatic && typeDesc.equals(f.typeDesc)) return true;
        }
        return false;
    }

    public static boolean isViewSubclass(DexScanner scanner, String classDesc) {
        if (classDesc == null || !classDesc.startsWith("L")
                || classDesc.startsWith("Ljava/")
                || classDesc.startsWith("Landroid/")
                || classDesc.startsWith("Landroidx/")) {
            return false;
        }
        return scanner.isSubclassOf(classDesc, "Landroid/widget/LinearLayout;")
                || scanner.isSubclassOf(classDesc, "Landroid/widget/FrameLayout;")
                || scanner.isSubclassOf(classDesc, "Landroid/view/ViewGroup;")
                || scanner.isSubclassOf(classDesc, "Landroid/view/View;");
    }

    public static String findUniqueWrittenLongField(
            DexScanner scanner, String callerDesc, DexScanner.MethodInfo method, String targetDesc) {
        if (callerDesc == null || method == null || targetDesc == null) return null;
        String match = null;
        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                callerDesc, method.name, method.paramDescs, targetDesc)) {
            if ("J".equals(wf.typeDesc)) {
                if (match != null && !match.equals(wf.name)) {
                    return null;
                }
                match = wf.name;
            }
        }
        return match;
    }

    public static String getSuperDesc(ClassLoader classLoader, String className) {
        try {
            Class<?> cls = Class.forName(className, false, classLoader);
            Class<?> sup = cls.getSuperclass();
            if (sup != null) {
                return DexScanner.javaToDesc(sup.getName());
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
