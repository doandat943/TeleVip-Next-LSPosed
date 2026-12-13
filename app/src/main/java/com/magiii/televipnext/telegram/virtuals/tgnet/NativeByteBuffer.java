package com.magiii.televipnext.telegram.virtuals.tgnet;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.util.concurrent.ConcurrentHashMap;

public class NativeByteBuffer {

    private static final int MAX_READ_BYTES = 4 * 1024 * 1024;
    private static final Object MISSING_SENTINEL = new Object();
    private static final ConcurrentHashMap<Class<?>, Object> BUFFER_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Object> SIZE_CTOR_CACHE = new ConcurrentHashMap<>();

    public final Object nativeByteBuffer;

    public NativeByteBuffer(Object obj) {
        nativeByteBuffer = obj;
    }

    public void reuse() {
        if (nativeByteBuffer == null) return;
        Method m = MappedReflect.resolveMethod(nativeByteBuffer.getClass(), "NativeByteBuffer", "reuse");
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                m.invoke(nativeByteBuffer);
            } catch (Throwable ignored) {}
        }
    }

    public int readInt32(boolean exception) {
        if (nativeByteBuffer == null) return 0;
        Method m = MappedReflect.resolveMethod(nativeByteBuffer.getClass(), "NativeByteBuffer", "readInt32", boolean.class);
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                Object r = m.invoke(nativeByteBuffer, exception);
                if (r instanceof Number) return ((Number) r).intValue();
            } catch (Throwable ignored) {}
        }
        return 0;
    }

    public void position(int i) {
        if (nativeByteBuffer == null) return;
        Method m = MappedReflect.resolveMethod(nativeByteBuffer.getClass(), "NativeByteBuffer", "position", int.class);
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                m.invoke(nativeByteBuffer, i);
            } catch (Throwable ignored) {}
        }
    }

    public void writeInt32(int i) {
        if (nativeByteBuffer == null) return;
        Method m = MappedReflect.resolveMethod(nativeByteBuffer.getClass(), "NativeByteBuffer", "writeInt32", int.class);
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                m.invoke(nativeByteBuffer, i);
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Resolves the unique instance {@link ByteBuffer} field on Telegram's {@code NativeByteBuffer}
     * (verified across all 19 supported clients, including R8-obfuscated builds).
     */
    public static Field findByteBufferField(Class<?> cls) {
        if (cls == null) return null;
        Field direct = ReflectHelper.findFieldIfExists(cls, "buffer");
        if (direct != null && !Modifier.isStatic(direct.getModifiers())
                && ByteBuffer.class.isAssignableFrom(direct.getType())) {
            direct.setAccessible(true);
            return direct;
        }
        Field match = null;
        int count = 0;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())
                        && ByteBuffer.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    match = f;
                    count++;
                }
            }
        }
        return count == 1 ? match : null;
    }

    public ByteBuffer getByteBuffer() {
        if (nativeByteBuffer == null) return null;
        Class<?> cls = nativeByteBuffer.getClass();
        Object cached = BUFFER_FIELD_CACHE.get(cls);
        if (cached == null) {
            Field resolved = findByteBufferField(cls);
            Object val = resolved != null ? resolved : MISSING_SENTINEL;
            Object prev = BUFFER_FIELD_CACHE.putIfAbsent(cls, val);
            cached = prev != null ? prev : val;
        }
        Field f = cached == MISSING_SENTINEL ? null : (Field) cached;
        if (f == null) return null;
        try {
            Object val = f.get(nativeByteBuffer);
            return val instanceof ByteBuffer ? (ByteBuffer) val : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Reads all bytes {@code [0..limit)} into a fresh {@code byte[]} without modifying
     * this buffer's current position or limit.
     */
    public byte[] readAllBytes() {
        ByteBuffer bb = getByteBuffer();
        if (bb == null) return null;
        try {
            ByteBuffer dup = bb.duplicate();
            int len = dup.limit();
            if (len <= 0 || len > MAX_READ_BYTES) return null;
            dup.position(0);
            byte[] out = new byte[len];
            dup.get(out);
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Allocates a Telegram {@code NativeByteBuffer(int)} populated with {@code bytes}
     * positioned at {@code 0} with {@code limit = bytes.length}. Caller MUST invoke {@link #reuse()}.
     */
    public static NativeByteBuffer fromBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_READ_BYTES) return null;
        try {
            Class<?> cls = ClassLoad.getClass(ClassNames.NATIVE_BYTE_BUFFER);
            if (cls == null) return null;
            Object cachedCtor = SIZE_CTOR_CACHE.get(cls);
            if (cachedCtor == null) {
                Constructor<?> resolved = null;
                try {
                    resolved = cls.getDeclaredConstructor(int.class);
                    resolved.setAccessible(true);
                } catch (Throwable ignored) {}
                Object val = resolved != null ? resolved : MISSING_SENTINEL;
                Object prev = SIZE_CTOR_CACHE.putIfAbsent(cls, val);
                cachedCtor = prev != null ? prev : val;
            }
            Constructor<?> ctor = cachedCtor == MISSING_SENTINEL ? null : (Constructor<?>) cachedCtor;
            if (ctor == null) return null;
            Object raw = ctor.newInstance(bytes.length);
            if (raw == null) return null;
            NativeByteBuffer wrapped = new NativeByteBuffer(raw);
            ByteBuffer bb = wrapped.getByteBuffer();
            if (bb == null || bb.capacity() < bytes.length) {
                try { wrapped.reuse(); } catch (Throwable ignored) {}
                return null;
            }
            bb.position(0);
            bb.limit(bytes.length);
            bb.put(bytes);
            bb.position(0);
            return wrapped;
        } catch (Throwable ignored) {
            return null;
        }
    }

}
