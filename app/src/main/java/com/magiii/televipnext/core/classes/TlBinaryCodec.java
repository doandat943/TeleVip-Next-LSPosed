package com.magiii.televipnext.core.classes;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public final class TlBinaryCodec {

    private static final ConcurrentHashMap<Class<?>, Method> SERIALIZE_METHOD_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Method> READ_PARAMS_METHOD_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Method> DESERIALIZE_METHOD_CACHE = new ConcurrentHashMap<>();

    private static volatile Constructor<?> cachedSdEmptyCtor;
    private static volatile Constructor<?> cachedSdBytesCtor;
    private static volatile Method cachedSdToByteArray;
    private static volatile Method cachedSdReadInt32;
    private static volatile Method cachedSdWriteInt32;
    private static volatile Method cachedSdCleanup;
    private static volatile boolean sdResolved = false;

    private TlBinaryCodec() {}

    public static String encodeBase64(byte[] raw) {
        if (raw == null || raw.length == 0) return "";
        return Base64.getEncoder().encodeToString(raw);
    }

    public static byte[] decodeBase64(String encoded) {
        if (encoded == null || encoded.isEmpty()) return null;
        try {
            return Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static byte[] serialize(Object tlObj) {
        if (tlObj == null) return null;
        Object sd = newOutputSerializedData();
        if (sd == null) return null;
        try {
            Method serM = resolveSerializeMethod(tlObj.getClass());
            if (serM == null) return null;
            serM.invoke(tlObj, sd);
            return extractBytes(sd);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        } finally {
            cleanupQuietly(sd);
        }
    }

    public static Object deserialize(byte[] bytes, String baseClassName, String ownerKey) {
        if (bytes == null || bytes.length < 4 || baseClassName == null) return null;
        Object sd = newInputSerializedData(bytes);
        if (sd == null) return null;
        try {
            int ctor = readInt32(sd);
            return invokeDeserialize(sd, ctor, baseClassName, ownerKey);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        } finally {
            cleanupQuietly(sd);
        }
    }

    public static byte[] serializeList(List<?> tlObjects) {
        if (tlObjects == null || tlObjects.isEmpty()) return null;
        Object sd = newOutputSerializedData();
        if (sd == null) return null;
        try {
            List<Object> nonNull = new ArrayList<>(tlObjects.size());
            for (Object item : tlObjects) {
                if (item != null) nonNull.add(item);
            }
            if (nonNull.isEmpty()) return null;
            writeInt32(sd, nonNull.size());
            for (Object item : nonNull) {
                Method serM = resolveSerializeMethod(item.getClass());
                if (serM == null) return null;
                serM.invoke(item, sd);
            }
            return extractBytes(sd);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        } finally {
            cleanupQuietly(sd);
        }
    }

    public static List<Object> deserializeList(byte[] bytes, String baseClassName, String ownerKey) {
        List<Object> result = new ArrayList<>();
        if (bytes == null || bytes.length < 4 || baseClassName == null) return result;
        Object sd = newInputSerializedData(bytes);
        if (sd == null) return result;
        try {
            int count = readInt32(sd);
            if (count <= 0 || count > 20_000) return result;
            for (int i = 0; i < count; i++) {
                int ctor = readInt32(sd);
                Object item = invokeDeserialize(sd, ctor, baseClassName, ownerKey);
                if (item == null) break;
                result.add(item);
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            cleanupQuietly(sd);
        }
        return result;
    }

    public static Object deserializeConcrete(byte[] bytes, String concreteClassName) {
        if (bytes == null || bytes.length < 4 || concreteClassName == null) return null;
        Object sd = newInputSerializedData(bytes);
        if (sd == null) return null;
        try {
            readInt32(sd);
            Object instance = ClassLoad.newTlInstance(concreteClassName);
            if (instance == null) return null;
            Method readM = resolveReadParamsMethod(instance.getClass());
            if (readM == null) return null;
            readM.invoke(instance, sd, false);
            return instance;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        } finally {
            cleanupQuietly(sd);
        }
    }

    private static Object invokeDeserialize(Object sd, int ctor, String baseClassName, String ownerKey) throws Throwable {
        Class<?> baseCls = ClassLoad.getClass(baseClassName, Utils.classLoader, false);
        if (baseCls == null) return null;
        Method deserM = resolveDeserializeMethod(baseCls, ownerKey);
        if (deserM == null) return null;
        return deserM.invoke(null, sd, ctor, false);
    }

    private static void ensureSerializedDataResolved() {
        if (sdResolved) return;
        Class<?> sdCls = ClassLoad.getClass(ClassNames.SERIALIZED_DATA, Utils.classLoader, false);
        if (sdCls == null) return;
        try {
            Constructor<?> emptyCtor = sdCls.getDeclaredConstructor();
            emptyCtor.setAccessible(true);
            Constructor<?> bytesCtor = sdCls.getDeclaredConstructor(byte[].class);
            bytesCtor.setAccessible(true);

            String toByteName = Obfuscate.getMethodName("SerializedData", "toByteArray");
            String readIntName = Obfuscate.getMethodName("SerializedData", "readInt32");
            String writeIntName = Obfuscate.getMethodName("SerializedData", "writeInt32");
            String cleanupName = Obfuscate.getMethodName("SerializedData", "cleanup");

            Method toByteM = null;
            Method readIntM = null;
            Method writeIntM = null;
            Method cleanupM = null;

            for (Method m : sdCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (m.getReturnType() == byte[].class && pt.length == 0) {
                    if (m.getName().equals(toByteName) || "toByteArray".equals(m.getName()) || toByteM == null) {
                        m.setAccessible(true);
                        toByteM = m;
                    }
                } else if (m.getReturnType() == int.class && pt.length == 1 && pt[0] == boolean.class) {
                    if (m.getName().equals(readIntName) || "readInt32".equals(m.getName())) {
                        m.setAccessible(true);
                        readIntM = m;
                    }
                } else if (m.getReturnType() == void.class && pt.length == 1 && pt[0] == int.class) {
                    if (m.getName().equals(writeIntName) || "writeInt32".equals(m.getName())) {
                        m.setAccessible(true);
                        writeIntM = m;
                    }
                } else if (m.getReturnType() == void.class && pt.length == 0) {
                    if (m.getName().equals(cleanupName) || "cleanup".equals(m.getName())) {
                        m.setAccessible(true);
                        cleanupM = m;
                    }
                }
            }

            cachedSdEmptyCtor = emptyCtor;
            cachedSdBytesCtor = bytesCtor;
            cachedSdToByteArray = toByteM;
            cachedSdReadInt32 = readIntM;
            cachedSdWriteInt32 = writeIntM;
            cachedSdCleanup = cleanupM;
            sdResolved = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Object newOutputSerializedData() {
        ensureSerializedDataResolved();
        Constructor<?> ctor = cachedSdEmptyCtor;
        if (ctor == null) return null;
        try {
            return ctor.newInstance();
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static Object newInputSerializedData(byte[] bytes) {
        ensureSerializedDataResolved();
        Constructor<?> ctor = cachedSdBytesCtor;
        if (ctor == null) return null;
        try {
            return ctor.newInstance((Object) bytes);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static byte[] extractBytes(Object sd) throws Throwable {
        Method toByteM = cachedSdToByteArray;
        if (toByteM != null) {
            Object res = toByteM.invoke(sd);
            if (res instanceof byte[]) return (byte[]) res;
        }
        Object outbuf = MappedReflect.getObjectOptional(sd, "SerializedData", "outbuf");
        if (outbuf instanceof ByteArrayOutputStream) {
            return ((ByteArrayOutputStream) outbuf).toByteArray();
        }
        return null;
    }

    private static int readInt32(Object sd) throws Throwable {
        Method m = cachedSdReadInt32;
        if (m == null) throw new IllegalStateException("SerializedData.readInt32 unavailable");
        return (Integer) m.invoke(sd, false);
    }

    private static void writeInt32(Object sd, int value) throws Throwable {
        Method m = cachedSdWriteInt32;
        if (m == null) throw new IllegalStateException("SerializedData.writeInt32 unavailable");
        m.invoke(sd, value);
    }

    private static void cleanupQuietly(Object sd) {
        Method m = cachedSdCleanup;
        if (m == null || sd == null) return;
        try {
            m.invoke(sd);
        } catch (Throwable ignored) {
        }
    }

    private static Method resolveSerializeMethod(Class<?> cls) {
        Method cached = SERIALIZE_METHOD_CACHE.get(cls);
        if (cached != null) return cached;
        String mapped = Obfuscate.getMethodName("TLObject", "serializeToStream");
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class
                        || m.getParameterCount() != 1) {
                    continue;
                }
                String n = m.getName();
                if (n.equals(mapped) || "serializeToStream".equals(n)) {
                    m.setAccessible(true);
                    SERIALIZE_METHOD_CACHE.put(cls, m);
                    return m;
                }
            }
        }
        return null;
    }

    private static Method resolveReadParamsMethod(Class<?> cls) {
        Method cached = READ_PARAMS_METHOD_CACHE.get(cls);
        if (cached != null) return cached;
        String mapped = Obfuscate.getMethodName("TLObject", "readParams");
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class
                        || m.getParameterCount() != 2 || m.getParameterTypes()[1] != boolean.class) {
                    continue;
                }
                String n = m.getName();
                if (n.equals(mapped) || "readParams".equals(n)) {
                    m.setAccessible(true);
                    READ_PARAMS_METHOD_CACHE.put(cls, m);
                    return m;
                }
            }
        }
        return null;
    }

    private static Method resolveDeserializeMethod(Class<?> baseCls, String ownerKey) {
        Method cached = DESERIALIZE_METHOD_CACHE.get(baseCls);
        if (cached != null) return cached;
        String mapped = ownerKey != null ? Obfuscate.getMethodName(ownerKey, "TLdeserialize") : "TLdeserialize";
        Method fallback = null;
        for (Method m : baseCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getParameterCount() != 3) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt[1] != int.class || pt[2] != boolean.class) continue;
            if (!baseCls.isAssignableFrom(m.getReturnType())) continue;
            m.setAccessible(true);
            if (m.getName().equals(mapped) || "TLdeserialize".equals(m.getName())) {
                DESERIALIZE_METHOD_CACHE.put(baseCls, m);
                return m;
            }
            if (fallback == null) fallback = m;
        }
        if (fallback != null) {
            DESERIALIZE_METHOD_CACHE.put(baseCls, fallback);
        }
        return fallback;
    }
}
