package com.magiii.televipnext.telegram.obfuscate.auto;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.Adler32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Shared minimal DEX-035 fixture builder for pure-JVM {@link DexScanner} resolver tests.
 */
final class TinyDexFixture {

    static final class ProtoSpec {
        final String ret;
        final String[] params;

        ProtoSpec(String ret, String... params) {
            this.ret = ret;
            this.params = params;
        }
    }

    static final class FieldSpec {
        final String owner;
        final String name;
        final String type;
        final int access;

        FieldSpec(String owner, String name, String type, int access) {
            this.owner = owner;
            this.name = name;
            this.type = type;
            this.access = access;
        }
    }

    static final class MethodSpec {
        final String owner;
        final String name;
        final ProtoSpec proto;
        final int access;
        short[] insns;
        final int registers;
        final int ins;

        MethodSpec(String owner, String name, ProtoSpec proto, int access, short[] insns, int registers, int ins) {
            this.owner = owner;
            this.name = name;
            this.proto = proto;
            this.access = access;
            this.insns = insns;
            this.registers = registers;
            this.ins = ins;
        }
    }

    static final class ClassSpec {
        final String desc;
        final String superDesc;
        final int access;
        final List<String> interfaces = new ArrayList<>();
        final List<FieldSpec> fields = new ArrayList<>();
        final List<MethodSpec> methods = new ArrayList<>();

        ClassSpec(String desc, String superDesc, int access) {
            this.desc = desc;
            this.superDesc = superDesc;
            this.access = access;
        }
    }

    final List<ClassSpec> classes = new ArrayList<>();
    final Set<String> extraStrings = new LinkedHashSet<>();
    final Set<String> extraTypes = new LinkedHashSet<>();
    final List<Runnable> delayedCode = new ArrayList<>();

    final Map<String, Integer> strIdx = new HashMap<>();
    final Map<String, Integer> typeIdx = new HashMap<>();
    final Map<String, Integer> protoIdx = new HashMap<>();
    final Map<String, Integer> fieldIdx = new HashMap<>();
    final Map<String, Integer> methIdx = new HashMap<>();

    String addString(String s) {
        extraStrings.add(s);
        return s;
    }

    String addType(String t) {
        extraTypes.add(t);
        return t;
    }

    ClassSpec addClass(String desc, String superDesc, int access) {
        ClassSpec c = new ClassSpec(desc, superDesc, access);
        classes.add(c);
        return c;
    }

    DexScanner buildAndOpen() throws Exception {
        return buildAndOpen(Collections.emptyList(), Collections.emptyList());
    }

    DexScanner buildAndOpen(List<MethodSpec> concreteMethods, List<short[]> resolvedInsns) throws Exception {
        byte[] dex = buildDex(concreteMethods, resolvedInsns);
        File tmp = File.createTempFile("televip_dex_fixture_", ".zip");
        tmp.deleteOnExit();
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(tmp))) {
            zos.putNextEntry(new ZipEntry("classes.dex"));
            zos.write(dex);
            zos.closeEntry();
        }
        return new DexScanner(tmp.getAbsolutePath());
    }

    byte[] buildDex(List<MethodSpec> concreteMethods, List<short[]> resolvedInsns) throws Exception {
        Set<String> allStrings = new LinkedHashSet<>(extraStrings);
        Set<String> allTypes = new LinkedHashSet<>(extraTypes);
        List<ProtoSpec> allProtos = new ArrayList<>();
        List<FieldSpec> allFields = new ArrayList<>();
        List<MethodSpec> allMethods = new ArrayList<>();

        for (ClassSpec c : classes) {
            allTypes.add(c.desc);
            if (c.superDesc != null) allTypes.add(c.superDesc);
            allTypes.addAll(c.interfaces);
            for (FieldSpec f : c.fields) {
                allStrings.add(f.name);
                allTypes.add(f.owner);
                allTypes.add(f.type);
                allFields.add(f);
            }
            for (MethodSpec m : c.methods) {
                allStrings.add(m.name);
                allTypes.add(m.owner);
                allTypes.add(m.proto.ret);
                for (String p : m.proto.params) allTypes.add(p);
                allMethods.add(m);
                allProtos.add(m.proto);
            }
        }

        for (String t : allTypes) allStrings.add(t);
        Map<String, String> protoKeys = new HashMap<>();
        List<ProtoSpec> uniqProtos = new ArrayList<>();
        for (ProtoSpec p : allProtos) {
            String k = protoKey(p);
            if (!protoKeys.containsKey(k)) {
                protoKeys.put(k, k);
                uniqProtos.add(p);
                allStrings.add(shorty(p));
            }
        }

        List<String> sortedStrings = new ArrayList<>(allStrings);
        Collections.sort(sortedStrings);
        for (int i = 0; i < sortedStrings.size(); i++) strIdx.put(sortedStrings.get(i), i);

        List<String> sortedTypes = new ArrayList<>(allTypes);
        sortedTypes.sort(Comparator.comparingInt(strIdx::get));
        for (int i = 0; i < sortedTypes.size(); i++) typeIdx.put(sortedTypes.get(i), i);

        uniqProtos.sort((a, b) -> {
            int cmp = Integer.compare(typeIdx.get(a.ret), typeIdx.get(b.ret));
            if (cmp != 0) return cmp;
            int min = Math.min(a.params.length, b.params.length);
            for (int i = 0; i < min; i++) {
                int pc = Integer.compare(typeIdx.get(a.params[i]), typeIdx.get(b.params[i]));
                if (pc != 0) return pc;
            }
            return Integer.compare(a.params.length, b.params.length);
        });
        for (int i = 0; i < uniqProtos.size(); i++) protoIdx.put(protoKey(uniqProtos.get(i)), i);

        allFields.sort((a, b) -> {
            int c = Integer.compare(typeIdx.get(a.owner), typeIdx.get(b.owner));
            if (c != 0) return c;
            c = Integer.compare(strIdx.get(a.name), strIdx.get(b.name));
            if (c != 0) return c;
            return Integer.compare(typeIdx.get(a.type), typeIdx.get(b.type));
        });
        for (int i = 0; i < allFields.size(); i++) {
            FieldSpec f = allFields.get(i);
            fieldIdx.put(f.owner + "#" + f.name + ":" + f.type, i);
        }

        allMethods.sort((a, b) -> {
            int c = Integer.compare(typeIdx.get(a.owner), typeIdx.get(b.owner));
            if (c != 0) return c;
            c = Integer.compare(strIdx.get(a.name), strIdx.get(b.name));
            if (c != 0) return c;
            return Integer.compare(protoIdx.get(protoKey(a.proto)), protoIdx.get(protoKey(b.proto)));
        });
        for (int i = 0; i < allMethods.size(); i++) {
            MethodSpec m = allMethods.get(i);
            methIdx.put(m.owner + "#" + m.name + protoKey(m.proto), i);
        }

        for (Runnable r : delayedCode) r.run();
        Map<MethodSpec, short[]> insnsByMethod = new HashMap<>();
        if (concreteMethods != null && resolvedInsns != null) {
            for (int i = 0; i < concreteMethods.size(); i++) {
                insnsByMethod.put(concreteMethods.get(i), resolvedInsns.get(i));
            }
        }

        int headerSz = 0x70;
        int stringIdsOff = headerSz;
        int typeIdsOff = stringIdsOff + sortedStrings.size() * 4;
        int protoIdsOff = typeIdsOff + sortedTypes.size() * 4;
        int fieldIdsOff = protoIdsOff + uniqProtos.size() * 12;
        int methIdsOff = fieldIdsOff + allFields.size() * 8;
        int classDefsOff = methIdsOff + allMethods.size() * 8;
        int dataOff = classDefsOff + classes.size() * 32;

        ByteArrayOutputStream data = new ByteArrayOutputStream();

        Map<String, Integer> protoParamOffs = new HashMap<>();
        for (ProtoSpec p : uniqProtos) {
            if (p.params.length == 0) continue;
            align4(data, dataOff);
            protoParamOffs.put(protoKey(p), dataOff + data.size());
            writeIntLE(data, p.params.length);
            for (String param : p.params) {
                writeShortLE(data, typeIdx.get(param));
            }
        }

        Map<ClassSpec, Integer> classInterfacesOffs = new HashMap<>();
        for (ClassSpec c : classes) {
            if (c.interfaces.isEmpty()) continue;
            align4(data, dataOff);
            classInterfacesOffs.put(c, dataOff + data.size());
            writeIntLE(data, c.interfaces.size());
            for (String iface : c.interfaces) {
                writeShortLE(data, typeIdx.get(iface));
            }
        }

        int[] stringDataOffs = new int[sortedStrings.size()];
        for (int i = 0; i < sortedStrings.size(); i++) {
            stringDataOffs[i] = dataOff + data.size();
            byte[] utf = sortedStrings.get(i).getBytes(StandardCharsets.UTF_8);
            writeUleb128(data, sortedStrings.get(i).length());
            data.write(utf, 0, utf.length);
            data.write(0);
        }

        Map<MethodSpec, Integer> codeOffs = new HashMap<>();
        for (ClassSpec c : classes) {
            for (MethodSpec m : c.methods) {
                short[] code = insnsByMethod.getOrDefault(m, m.insns);
                if (code == null) continue;
                align4(data, dataOff);
                codeOffs.put(m, dataOff + data.size());
                writeShortLE(data, m.registers);
                writeShortLE(data, m.ins);
                writeShortLE(data, 0);
                writeShortLE(data, 0);
                writeIntLE(data, 0);
                writeIntLE(data, code.length);
                for (short s : code) {
                    writeShortLE(data, s & 0xFFFF);
                }
            }
        }

        Map<ClassSpec, Integer> classDataOffs = new HashMap<>();
        for (ClassSpec c : classes) {
            if (c.fields.isEmpty() && c.methods.isEmpty()) continue;
            classDataOffs.put(c, dataOff + data.size());
            List<FieldSpec> sf = new ArrayList<>();
            List<FieldSpec> inf = new ArrayList<>();
            for (FieldSpec f : c.fields) {
                if ((f.access & 0x0008) != 0) sf.add(f); else inf.add(f);
            }
            List<MethodSpec> dm = new ArrayList<>();
            List<MethodSpec> vm = new ArrayList<>();
            for (MethodSpec m : c.methods) {
                if ((m.access & 0x0008) != 0 || (m.access & 0x0002) != 0 || "<init>".equals(m.name)) {
                    dm.add(m);
                } else {
                    vm.add(m);
                }
            }
            sf.sort(Comparator.comparingInt(f -> fieldIdx.get(f.owner + "#" + f.name + ":" + f.type)));
            inf.sort(Comparator.comparingInt(f -> fieldIdx.get(f.owner + "#" + f.name + ":" + f.type)));
            dm.sort(Comparator.comparingInt(m -> methIdx.get(m.owner + "#" + m.name + protoKey(m.proto))));
            vm.sort(Comparator.comparingInt(m -> methIdx.get(m.owner + "#" + m.name + protoKey(m.proto))));

            writeUleb128(data, sf.size());
            writeUleb128(data, inf.size());
            writeUleb128(data, dm.size());
            writeUleb128(data, vm.size());
            int prev = 0;
            for (FieldSpec f : sf) {
                int idx = fieldIdx.get(f.owner + "#" + f.name + ":" + f.type);
                writeUleb128(data, idx - prev);
                writeUleb128(data, f.access);
                prev = idx;
            }
            prev = 0;
            for (FieldSpec f : inf) {
                int idx = fieldIdx.get(f.owner + "#" + f.name + ":" + f.type);
                writeUleb128(data, idx - prev);
                writeUleb128(data, f.access);
                prev = idx;
            }
            prev = 0;
            for (MethodSpec m : dm) {
                int idx = methIdx.get(m.owner + "#" + m.name + protoKey(m.proto));
                writeUleb128(data, idx - prev);
                writeUleb128(data, m.access);
                writeUleb128(data, codeOffs.getOrDefault(m, 0));
                prev = idx;
            }
            prev = 0;
            for (MethodSpec m : vm) {
                int idx = methIdx.get(m.owner + "#" + m.name + protoKey(m.proto));
                writeUleb128(data, idx - prev);
                writeUleb128(data, m.access);
                writeUleb128(data, codeOffs.getOrDefault(m, 0));
                prev = idx;
            }
        }

        align4(data, dataOff);
        int mapOff = dataOff + data.size();
        writeIntLE(data, 1);
        writeShortLE(data, 0);
        writeShortLE(data, 0);
        writeIntLE(data, 1);
        writeIntLE(data, 0);

        int totalSize = dataOff + data.size();
        byte[] dex = new byte[totalSize];
        ByteBuffer out = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN);
        out.put("dex\n035\0".getBytes(StandardCharsets.US_ASCII));
        out.position(32);
        out.putInt(totalSize);
        out.putInt(headerSz);
        out.putInt(0x12345678);
        out.putInt(0);
        out.putInt(0);
        out.putInt(mapOff);
        out.putInt(sortedStrings.size());
        out.putInt(stringIdsOff);
        out.putInt(sortedTypes.size());
        out.putInt(typeIdsOff);
        out.putInt(uniqProtos.size());
        out.putInt(protoIdsOff);
        out.putInt(allFields.size());
        out.putInt(fieldIdsOff);
        out.putInt(allMethods.size());
        out.putInt(methIdsOff);
        out.putInt(classes.size());
        out.putInt(classDefsOff);
        out.putInt(data.size());
        out.putInt(dataOff);

        out.position(stringIdsOff);
        for (int off : stringDataOffs) out.putInt(off);
        out.position(typeIdsOff);
        for (String t : sortedTypes) out.putInt(strIdx.get(t));
        out.position(protoIdsOff);
        for (ProtoSpec p : uniqProtos) {
            out.putInt(strIdx.get(shorty(p)));
            out.putInt(typeIdx.get(p.ret));
            out.putInt(p.params.length == 0 ? 0 : protoParamOffs.get(protoKey(p)));
        }
        out.position(fieldIdsOff);
        for (FieldSpec f : allFields) {
            out.putShort(typeIdx.get(f.owner).shortValue());
            out.putShort(typeIdx.get(f.type).shortValue());
            out.putInt(strIdx.get(f.name));
        }
        out.position(methIdsOff);
        for (MethodSpec m : allMethods) {
            out.putShort(typeIdx.get(m.owner).shortValue());
            out.putShort(protoIdx.get(protoKey(m.proto)).shortValue());
            out.putInt(strIdx.get(m.name));
        }
        out.position(classDefsOff);
        for (ClassSpec c : classes) {
            out.putInt(typeIdx.get(c.desc));
            out.putInt(c.access);
            out.putInt(c.superDesc != null ? typeIdx.get(c.superDesc) : -1);
            out.putInt(classInterfacesOffs.getOrDefault(c, 0));
            out.putInt(-1);
            out.putInt(0);
            out.putInt(classDataOffs.getOrDefault(c, 0));
            out.putInt(0);
        }
        byte[] dataBytes = data.toByteArray();
        System.arraycopy(dataBytes, 0, dex, dataOff, dataBytes.length);

        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        sha1.update(dex, 32, totalSize - 32);
        System.arraycopy(sha1.digest(), 0, dex, 12, 20);

        Adler32 adler = new Adler32();
        adler.update(dex, 12, totalSize - 12);
        out.putInt(8, (int) adler.getValue());
        return dex;
    }

    static String protoKey(ProtoSpec p) {
        return Arrays.toString(p.params) + "->" + p.ret;
    }

    static short[] voidStrings(int... strIndices) {
        short[] out = new short[strIndices.length * 2 + 1];
        for (int i = 0; i < strIndices.length; i++) {
            out[i * 2] = 0x001a;
            out[i * 2 + 1] = (short) strIndices[i];
        }
        out[out.length - 1] = 0x000e;
        return out;
    }

    static short[] boolStrings(int... strIndices) {
        short[] out = new short[strIndices.length * 2 + 2];
        for (int i = 0; i < strIndices.length; i++) {
            out[i * 2] = 0x001a;
            out[i * 2 + 1] = (short) strIndices[i];
        }
        out[out.length - 2] = 0x0012;
        out[out.length - 1] = 0x000f;
        return out;
    }

    static short[] objStrings(int... strIndices) {
        short[] out = new short[strIndices.length * 2 + 2];
        for (int i = 0; i < strIndices.length; i++) {
            out[i * 2] = 0x001a;
            out[i * 2 + 1] = (short) strIndices[i];
        }
        out[out.length - 2] = 0x0012;
        out[out.length - 1] = 0x0011;
        return out;
    }

    private static String shorty(ProtoSpec p) {
        StringBuilder sb = new StringBuilder();
        sb.append(shortyChar(p.ret));
        for (String s : p.params) sb.append(shortyChar(s));
        return sb.toString();
    }

    private static char shortyChar(String d) {
        char c = d.charAt(0);
        return (c == 'L' || c == '[') ? 'L' : c;
    }

    private static void align4(ByteArrayOutputStream bos, int baseOff) {
        while (((baseOff + bos.size()) & 3) != 0) bos.write(0);
    }

    private static void writeShortLE(ByteArrayOutputStream bos, int v) {
        bos.write(v & 0xFF);
        bos.write((v >>> 8) & 0xFF);
    }

    private static void writeIntLE(ByteArrayOutputStream bos, int v) {
        bos.write(v & 0xFF);
        bos.write((v >>> 8) & 0xFF);
        bos.write((v >>> 16) & 0xFF);
        bos.write((v >>> 24) & 0xFF);
    }

    private static void writeUleb128(ByteArrayOutputStream bos, int v) {
        int val = v;
        do {
            int b = val & 0x7F;
            val >>>= 7;
            if (val != 0) b |= 0x80;
            bos.write(b);
        } while (val != 0);
    }
}
