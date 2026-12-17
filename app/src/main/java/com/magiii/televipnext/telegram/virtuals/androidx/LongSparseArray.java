package com.magiii.televipnext.telegram.virtuals.androidx;

import com.magiii.televipnext.telegram.obfuscate.Obfuscate;

import java.lang.reflect.Method;
import java.util.ArrayList;

import com.magiii.televipnext.xposed.ReflectHelper;

public class LongSparseArray {

    Object longSparseArray;

    public LongSparseArray(Object longSparseArray) {
        this.longSparseArray = longSparseArray;
    }

    @SuppressWarnings("unchecked")
    public ArrayList<Object> get(long id){
        if (longSparseArray == null) return null;
        Object val = ReflectHelper.callMethod(longSparseArray, Obfuscate.getMethodName("LongSparseArray", "get"), id);
        return val instanceof ArrayList ? (ArrayList<Object>) val : null;
    }

    public int size() {
        if (longSparseArray == null) return -1;
        Method m = findMethod("size");
        if (m == null) return -1;
        try {
            Object val = m.invoke(longSparseArray);
            return val instanceof Integer ? (Integer) val : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    public long keyAt(int index) {
        if (longSparseArray == null) return 0L;
        Method m = findMethod("keyAt", int.class);
        if (m == null) return 0L;
        try {
            Object val = m.invoke(longSparseArray, index);
            return val instanceof Number ? ((Number) val).longValue() : 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public Object valueAt(int index) {
        if (longSparseArray == null) return null;
        Method m = findMethod("valueAt", int.class);
        if (m == null) return null;
        try {
            return m.invoke(longSparseArray, index);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public boolean remove(long key) {
        if (longSparseArray == null) return false;
        Method m = findMethod("remove", long.class);
        if (m == null) {
            m = findMethod("delete", long.class);
        }
        if (m == null) return false;
        try {
            m.invoke(longSparseArray, key);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private Method findMethod(String rawName, Class<?>... paramTypes) {
        Class<?> cls = longSparseArray.getClass();
        String mapped = Obfuscate.getMethodName("LongSparseArray", rawName);
        Method m = (mapped != null && !mapped.isEmpty())
                ? ReflectHelper.findMethodExactIfExists(cls, mapped, (Object[]) paramTypes)
                : null;
        if (m == null && !rawName.equals(mapped)) {
            m = ReflectHelper.findMethodExactIfExists(cls, rawName, (Object[]) paramTypes);
        }
        if (m != null) {
            m.setAccessible(true);
        }
        return m;
    }
}
