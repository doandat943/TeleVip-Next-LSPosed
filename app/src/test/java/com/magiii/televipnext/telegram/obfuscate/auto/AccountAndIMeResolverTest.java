package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ControllersResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.IMeAdsResolver;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.Assume;
import org.junit.Test;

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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.Adler32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AccountAndIMeResolverTest {

    // -------------------------------------------------------------------------
    // Minimal pure-JVM DEX-035 fixture builder
    // -------------------------------------------------------------------------

    private static final class ProtoSpec {
        final String ret;
        final String[] params;

        ProtoSpec(String ret, String... params) {
            this.ret = ret;
            this.params = params;
        }
    }

    private static final class FieldSpec {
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

    private static final class MethodSpec {
        final String owner;
        final String name;
        final ProtoSpec proto;
        final int access;
        final short[] insns;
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

    private static final class ClassSpec {
        final String desc;
        final String superDesc;
        final int access;
        final List<FieldSpec> fields = new ArrayList<>();
        final List<MethodSpec> methods = new ArrayList<>();

        ClassSpec(String desc, String superDesc, int access) {
            this.desc = desc;
            this.superDesc = superDesc;
            this.access = access;
        }
    }

    private static final class TinyDexFixture {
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

        ClassSpec addClass(String desc, String superDesc, int access) {
            ClassSpec c = new ClassSpec(desc, superDesc, access);
            classes.add(c);
            return c;
        }

        DexScanner buildAndOpen(List<MethodSpec> concreteMethods, List<short[]> resolvedInsns) throws Exception {
            byte[] dex = buildDex(concreteMethods, resolvedInsns);
            File tmp = File.createTempFile("televip_ime_acc_", ".zip");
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
            for (int i = 0; i < concreteMethods.size(); i++) {
                insnsByMethod.put(concreteMethods.get(i), resolvedInsns.get(i));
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
                out.putInt(0);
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

        private static String protoKey(ProtoSpec p) {
            return Arrays.toString(p.params) + "->" + p.ret;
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
            bos.write((v >> 8) & 0xFF);
        }

        private static void writeIntLE(ByteArrayOutputStream bos, int v) {
            bos.write(v & 0xFF);
            bos.write((v >> 8) & 0xFF);
            bos.write((v >> 16) & 0xFF);
            bos.write((v >> 24) & 0xFF);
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

    private static short[] insnsConstStrings(int[] strIndices, short retOpcode) {
        short[] out = new short[strIndices.length * 2 + 1];
        for (int i = 0; i < strIndices.length; i++) {
            out[i * 2] = 0x001a;
            out[i * 2 + 1] = (short) strIndices[i];
        }
        out[out.length - 1] = retOpcode;
        return out;
    }

    private static short[] voidStrings(int... strIndices) {
        return insnsConstStrings(strIndices, (short) 0x000e);
    }

    private static short[] boolStrings(int... strIndices) {
        short[] out = new short[strIndices.length * 2 + 2];
        for (int i = 0; i < strIndices.length; i++) {
            out[i * 2] = 0x001a;
            out[i * 2 + 1] = (short) strIndices[i];
        }
        out[out.length - 2] = 0x0012; // const/4 v0, 0
        out[out.length - 1] = 0x000f; // return v0
        return out;
    }

    private static short[] objStrings(int... strIndices) {
        short[] out = new short[strIndices.length * 2 + 2];
        for (int i = 0; i < strIndices.length; i++) {
            out[i * 2] = 0x001a;
            out[i * 2 + 1] = (short) strIndices[i];
        }
        out[out.length - 2] = 0x0012; // const/4 v0, 0
        out[out.length - 1] = 0x0011; // return-object v0
        return out;
    }

    // -------------------------------------------------------------------------
    // 1. UserConfig#Instance & UserConfig#hasPremiumOnAccounts (JVM fixtures)
    // -------------------------------------------------------------------------

    @Test
    public void resolvesUserConfigInstanceArrayAndHasPremiumOnAccountsOnObfuscatedBuilds() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseCtrl = "Lvc0;";
        String ucDesc = "La6c;";
        String ucArrDesc = "[La6c;";
        String userDesc = "Lorg/telegram/tgnet/TLRPC$User;";
        String tlObjDesc = "Lorg/telegram/tgnet/TLObject;";

        String sUserConfing = fix.addString("userconfing");
        String sOtherFlag = fix.addString("skipInactiveAccountsDisabled");

        fix.addClass(tlObjDesc, "Ljava/lang/Object;", 0x0401);
        fix.addClass(baseCtrl, "Ljava/lang/Object;", 0x0001);

        ClassSpec userCls = fix.addClass(userDesc, tlObjDesc, 0x0001);
        userCls.fields.add(new FieldSpec(userDesc, "C", "Z", 0x0001)); // obfuscated premium field
        for (int i = 0; i < 42; i++) {
            userCls.fields.add(new FieldSpec(userDesc, "f" + i, "I", 0x0001));
        }

        ClassSpec uc = fix.addClass(ucDesc, baseCtrl, 0x0011);
        uc.fields.add(new FieldSpec(ucDesc, "t0", "I", 0x0009));
        uc.fields.add(new FieldSpec(ucDesc, "u0", ucArrDesc, 0x0049));
        uc.fields.add(new FieldSpec(ucDesc, "a", "Ljava/lang/Object;", 0x0011));
        uc.fields.add(new FieldSpec(ucDesc, "c", userDesc, 0x0001));

        MethodSpec getInst = new MethodSpec(ucDesc, "h", new ProtoSpec(ucDesc, "I"), 0x0009, null, 2, 1);
        MethodSpec curUser = new MethodSpec(ucDesc, "g", new ProtoSpec(userDesc), 0x0001, null, 2, 1);
        MethodSpec isActivated = new MethodSpec(ucDesc, "o", new ProtoSpec("Z"), 0x0011, null, 2, 1);
        MethodSpec isPrem = new MethodSpec(ucDesc, "r", new ProtoSpec("Z"), 0x0011, null, 2, 1);
        MethodSpec distractorStatic = new MethodSpec(ucDesc, "t", new ProtoSpec("Z"), 0x0009, null, 2, 0);
        MethodSpec hasPrem = new MethodSpec(ucDesc, "p", new ProtoSpec("Z"), 0x0009, null, 3, 0);
        MethodSpec initPrefs = new MethodSpec(ucDesc, "m", new ProtoSpec("V"), 0x0001, null, 2, 1);
        uc.methods.addAll(Arrays.asList(getInst, curUser, isActivated, isPrem, distractorStatic, hasPrem, initPrefs));

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            int fUser = fix.fieldIdx.get(ucDesc + "#c:" + userDesc);
            int fLock = fix.fieldIdx.get(ucDesc + "#a:Ljava/lang/Object;");
            int mGetInst = fix.methIdx.get(ucDesc + "#h" + TinyDexFixture.protoKey(getInst.proto));
            int mIsPrem = fix.methIdx.get(ucDesc + "#r" + TinyDexFixture.protoKey(isPrem.proto));

            mList.add(getInst);
            cList.add(new short[]{0x0012, 0x0011});
            mList.add(curUser);
            cList.add(new short[]{0x0012, 0x0011});
            mList.add(isActivated);
            cList.add(new short[]{0x0054, (short) fLock, 0x0054, (short) fUser, 0x0012, 0x000f});
            mList.add(isPrem);
            cList.add(new short[]{0x0054, (short) fUser, 0x0012, 0x000f});
            mList.add(distractorStatic);
            cList.add(boolStrings(fix.strIdx.get(sOtherFlag)));
            mList.add(hasPrem);
            cList.add(new short[]{
                    0x0071, (short) mGetInst, 0x0000,
                    0x000c,
                    0x006e, (short) mIsPrem, 0x0000,
                    0x000a,
                    0x000f
            });
            mList.add(initPrefs);
            cList.add(voidStrings(fix.strIdx.get(sUserConfing)));
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.TL_OBJECT, tlObjDesc);

        ControllersResolver.resolveControllers(ctx, scanner, baseCtrl, null, null, null);

        assertEquals("u0", ctx.fieldMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.FIELD_INSTANCE)));
        assertEquals("r", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.METHOD_IS_PREMIUM)));
        assertEquals("p", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.METHOD_HAS_PREMIUM_ON_ACCOUNTS)));
    }

    @Test
    public void resolvesUserConfigSparseArrayInstanceAndNagramExtendedAccounts() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseCtrl = "Lorg/telegram/messenger/a;";
        String ucDesc = "Lxbd;";
        String saDesc = "Landroid/util/SparseArray;";
        String superRemoteDesc = "Lel0;";
        String extDesc = "Lak4;";
        String fakeNoRemoteDesc = "Lfake0;";

        String sUserConfing = fix.addString("userconfing");
        String sNekoRemote = fix.addString("nekoremoteconfig");
        String sHex64 = fix.addString("[a-fA-F0-9]{64}");
        String sExtended = fix.addString("extended");
        String sClipboard = fix.addString("clipboard");

        fix.addClass(saDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(baseCtrl, "Ljava/lang/Object;", 0x0001);

        ClassSpec uc = fix.addClass(ucDesc, baseCtrl, 0x0011);
        uc.fields.add(new FieldSpec(ucDesc, "t0", "I", 0x0009));
        uc.fields.add(new FieldSpec(ucDesc, "u0", saDesc, 0x0019));
        MethodSpec getInst = new MethodSpec(ucDesc, "h", new ProtoSpec(ucDesc, "I"), 0x0009, null, 2, 1);
        MethodSpec initPrefs = new MethodSpec(ucDesc, "r", new ProtoSpec("V"), 0x0001, null, 2, 1);
        uc.methods.addAll(Arrays.asList(getInst, initPrefs));

        // Split superclass + subclass pattern as on Nagram 13.4.6
        ClassSpec superRemote = fix.addClass(superRemoteDesc, "Ljava/lang/Object;", 0x0401);
        MethodSpec superClinit = new MethodSpec(superRemoteDesc, "<clinit>", new ProtoSpec("V"), 0x10008, null, 2, 0);
        superRemote.methods.add(superClinit);

        ClassSpec extCls = fix.addClass(extDesc, superRemoteDesc, 0x0011);
        MethodSpec extClinit = new MethodSpec(extDesc, "<clinit>", new ProtoSpec("V"), 0x10008, null, 2, 0);
        MethodSpec extKey = new MethodSpec(extDesc, "a", new ProtoSpec("Ljava/lang/String;"), 0x0011, null, 2, 1);
        MethodSpec extCheck = new MethodSpec(extDesc, "i", new ProtoSpec("Z", "Z"), 0x0011, null, 3, 2);
        extCls.methods.addAll(Arrays.asList(extClinit, extKey, extCheck));

        // Distractor lacking nekoremoteconfig anywhere in hierarchy
        ClassSpec fakeCls = fix.addClass(fakeNoRemoteDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec fakeM = new MethodSpec(fakeNoRemoteDesc, "z", new ProtoSpec("Z", "Z"), 0x0001, null, 2, 2);
        fakeCls.methods.add(fakeM);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            int fSparse = fix.fieldIdx.get(ucDesc + "#u0:" + saDesc);
            mList.add(getInst);
            cList.add(new short[]{0x0062, (short) fSparse, 0x0011});
            mList.add(initPrefs);
            cList.add(voidStrings(fix.strIdx.get(sUserConfing)));
            mList.add(superClinit);
            cList.add(voidStrings(fix.strIdx.get(sNekoRemote)));
            mList.add(extClinit);
            cList.add(voidStrings(fix.strIdx.get(sHex64)));
            mList.add(extKey);
            cList.add(objStrings(fix.strIdx.get(sExtended)));
            mList.add(extCheck);
            cList.add(boolStrings(fix.strIdx.get(sClipboard)));
            mList.add(fakeM);
            cList.add(boolStrings(fix.strIdx.get(sHex64), fix.strIdx.get(sExtended)));
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());

        ControllersResolver.resolveControllers(ctx, scanner, baseCtrl, null, null, null);

        assertEquals("u0", ctx.fieldMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.FIELD_INSTANCE)));
        assertEquals("ak4", ctx.classMap.get(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS));
        assertEquals("i", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, MappingKeys.METHOD_CHECK)));
    }

    // -------------------------------------------------------------------------
    // 2. IMeAdsResolver: Play-like, Web-like, R8-merged traps, & non-iMe guard
    // -------------------------------------------------------------------------

    @Test
    public void iMeAdsResolverHandlesPlayAndWebShiftsAndRejectsR8MergedFakes() throws Exception {
        assertIMeFixture(false);
        assertIMeFixture(true);
    }

    @Test
    public void iMeAdsResolverSkipsNonIMeClientsWithZeroMisses() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        fix.addClass("Lorg/telegram/messenger/UserConfig;", "Ljava/lang/Object;", 0x0001);
        DexScanner scanner = fix.buildAndOpen(Collections.emptyList(), Collections.emptyList());

        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        IMeAdsResolver.resolveIMeAds(ctx, scanner);

        assertTrue(ctx.classMap.isEmpty());
        assertTrue(ctx.methodMap.isEmpty());
        assertTrue(ctx.fieldMap.isEmpty());
        assertTrue(ctx.missedSymbols.isEmpty());
    }

    private static void assertIMeFixture(boolean webShift) throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String launchAct = "Lorg/telegram/ui/LaunchActivity;";
        String msgObj = "Lorg/telegram/messenger/MessageObject;";
        String frameLayout = "Landroid/widget/FrameLayout;";
        String adPlacement = "Lcom/iMe/storage/domain/model/advertisement/i;";
        String adsConfig = "Lcom/iMe/manager/ads/config/b;";
        String adsManager = "Lcom/iMe/manager/ads/u;";
        String adsLoader = webShift ? "Lcom/iMe/manager/ads/loader/k;" : "Lcom/iMe/manager/ads/loader/j;";
        String appOpen = webShift ? "Lcom/iMe/manager/ads/appopen/g;" : "Lcom/iMe/manager/ads/appopen/f;";
        String videoOverlay = "Lcom/iMe/manager/ads/videooverlay/g;";
        String adProfile = "Lcom/iMe/manager/ads/profile/m;";
        String miniBanner = "Lcom/iMe/manager/ads/helper/banner/i;";
        String bannerType = "Lcom/iMe/model/dialogs/e;";
        String bannerModel = "Lcom/iMe/model/dialogs/k;";
        String bannerView = "Lcom/iMe/ui/dialogs/banner/c;";
        String integrator = "Lcom/iMe/fork/integrator/DialogsActivityIntegrator;";
        String forkPref = "Lcom/iMe/storage/data/locale/prefs/impl/i;";
        String forkHelper = webShift ? "Lcom/iMe/utils/helper/n1;" : "Lcom/iMe/utils/helper/o1;";

        fix.addClass("Lcom/iMe/manager/ads/AdsRenderer;", "Ljava/lang/Object;", 0x0011);
        fix.addClass(launchAct, "Ljava/lang/Object;", 0x0001);
        fix.addClass(msgObj, "Ljava/lang/Object;", 0x0001);
        fix.addClass(frameLayout, "Landroid/view/ViewGroup;", 0x0001);
        fix.addClass("Lcom/iMe/storage/data/locale/prefs/impl/g;", "Ljava/lang/Object;", 0x0401);

        // Adversarial R8-merged traps (must NOT match!)
        ClassSpec fakeLoaderWrap = fix.addClass("Lcom/iMe/manager/ads/loader/a;", "Ljava/lang/Object;", 0x0011);
        MethodSpec flwInit = new MethodSpec("Lcom/iMe/manager/ads/loader/a;", "<init>", new ProtoSpec("V"), 0x10001, null, 1, 1);
        fakeLoaderWrap.methods.add(flwInit);

        ClassSpec fakeProfile = fix.addClass("Lcom/iMe/manager/ads/profile/h;", "Ljava/lang/Object;", 0x0011);
        MethodSpec fpClinit = new MethodSpec("Lcom/iMe/manager/ads/profile/h;", "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        fakeProfile.methods.add(fpClinit);

        ClassSpec fakeVoUi = fix.addClass("Lcom/iMe/ui/ads/j0;", "Ljava/lang/Object;", 0x0011);
        MethodSpec fvoInit = new MethodSpec("Lcom/iMe/ui/ads/j0;", "<init>", new ProtoSpec("V"), 0x10001, null, 1, 1);
        fakeVoUi.methods.add(fvoInit);

        ClassSpec fakeUiMerged = fix.addClass("Lorg/telegram/ui/dj1;", "Ljava/lang/Object;", 0x0011);
        MethodSpec fuRun = new MethodSpec("Lorg/telegram/ui/dj1;", "run", new ProtoSpec("V"), 0x0011, null, 1, 1);
        fakeUiMerged.methods.add(fuRun);

        ClassSpec fakeLambdaPref = fix.addClass("Lcom/iMe/domain/styled_profiles/g;", "Ljava/lang/Object;", 0x1011);
        MethodSpec flInvoke = new MethodSpec("Lcom/iMe/domain/styled_profiles/g;", "invoke",
                new ProtoSpec("Ljava/lang/Object;", "Ljava/lang/Object;"), 0x0011, null, 2, 2);
        fakeLambdaPref.methods.add(flInvoke);

        // Real iMe classes
        ClassSpec apCls = fix.addClass(adPlacement, "Ljava/lang/Enum;", 0x4011);
        MethodSpec apClinit = new MethodSpec(adPlacement, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        apCls.methods.add(apClinit);

        ClassSpec cfgCls = fix.addClass(adsConfig, "Ljava/lang/Object;", 0x0011);
        MethodSpec cfgToStr = new MethodSpec(adsConfig, "toString", new ProtoSpec("Ljava/lang/String;"), 0x0011, null, 1, 1);
        MethodSpec cfgEnabled = new MethodSpec(adsConfig, "c", new ProtoSpec("Z", adPlacement), 0x0011, null, 2, 2);
        cfgCls.methods.addAll(Arrays.asList(cfgToStr, cfgEnabled));

        ClassSpec mgrCls = fix.addClass(adsManager, "Ljava/lang/Object;", 0x0011);
        MethodSpec mgrClinit = new MethodSpec(adsManager, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        MethodSpec mgrCan = new MethodSpec(adsManager, "a", new ProtoSpec("Z", adPlacement, "J"), 0x0019, null, 4, 3);
        MethodSpec mgrLoad = new MethodSpec(adsManager, webShift ? "M" : "J", new ProtoSpec("V", adPlacement, "J"), 0x0019, null, 4, 3);
        MethodSpec mgrConsent = new MethodSpec(adsManager, webShift ? "A" : "z", new ProtoSpec("Z"), 0x0019, null, 1, 0);
        mgrCls.methods.addAll(Arrays.asList(mgrClinit, mgrCan, mgrLoad, mgrConsent));

        ClassSpec ldrCls = fix.addClass(adsLoader, "Ljava/lang/Object;", 0x0011);
        MethodSpec ldrInit = new MethodSpec(adsLoader, "<init>", new ProtoSpec("V"), 0x10001, null, 1, 1);
        MethodSpec ldrLoad = new MethodSpec(adsLoader, "z", new ProtoSpec("V", adPlacement, "J"), 0x0011, null, 4, 4);
        MethodSpec ldrRefill = new MethodSpec(adsLoader, "L", new ProtoSpec("V", adPlacement), 0x0011, null, 2, 2);
        ldrCls.methods.addAll(Arrays.asList(ldrInit, ldrLoad, ldrRefill));

        ClassSpec aoCls = fix.addClass(appOpen, "Ljava/lang/Object;", 0x0011);
        MethodSpec aoClinit = new MethodSpec(appOpen, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        MethodSpec aoGates = new MethodSpec(appOpen, "a", new ProtoSpec("Z"), 0x0009, null, 1, 0);
        MethodSpec aoLoad = new MethodSpec(appOpen, "d", new ProtoSpec("V", "Ljava/lang/String;"), 0x0009, null, 2, 1);
        MethodSpec aoConsume = new MethodSpec(appOpen, "o", new ProtoSpec("V", launchAct), 0x0009, null, 2, 1);
        aoCls.methods.addAll(Arrays.asList(aoClinit, aoGates, aoLoad, aoConsume));

        ClassSpec voCls = fix.addClass(videoOverlay, "Ljava/lang/Object;", 0x0011);
        MethodSpec voInit = new MethodSpec(videoOverlay, "<init>", new ProtoSpec("V", launchAct), 0x10001, null, 2, 2);
        MethodSpec voMedia = new MethodSpec(videoOverlay, "e", new ProtoSpec("V", msgObj), 0x0011, null, 2, 2);
        MethodSpec voSlot = new MethodSpec(videoOverlay, "f", new ProtoSpec("V"), 0x0011, null, 1, 1);
        voCls.methods.addAll(Arrays.asList(voInit, voMedia, voSlot));

        ClassSpec profCls = fix.addClass(adProfile, "Ljava/lang/Object;", 0x0011);
        MethodSpec profClinit = new MethodSpec(adProfile, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        MethodSpec profReason = new MethodSpec(adProfile, "b", new ProtoSpec("Ljava/lang/String;"), 0x0009, null, 1, 0);
        profCls.methods.addAll(Arrays.asList(profClinit, profReason));

        ClassSpec mbCls = fix.addClass(miniBanner, "Ljava/lang/Object;", 0x0011);
        MethodSpec mbInit = new MethodSpec(miniBanner, "<init>", new ProtoSpec("V"), 0x10001, null, 1, 1);
        MethodSpec mbLoad = new MethodSpec(miniBanner, "e", new ProtoSpec("V"), 0x0011, null, 1, 1);
        mbCls.methods.addAll(Arrays.asList(mbInit, mbLoad));

        ClassSpec btCls = fix.addClass(bannerType, "Ljava/lang/Enum;", 0x4011);
        btCls.fields.add(new FieldSpec(bannerType, "c", bannerType, 0x4019));
        btCls.fields.add(new FieldSpec(bannerType, "e", bannerType, 0x4019));
        btCls.fields.add(new FieldSpec(bannerType, "i", bannerType, 0x4019));
        MethodSpec btClinit = new MethodSpec(bannerType, "<clinit>", new ProtoSpec("V"), 0x10008, null, 2, 0);
        btCls.methods.add(btClinit);

        ClassSpec bmCls = fix.addClass(bannerModel, "Ljava/lang/Object;", 0x0401);
        bmCls.fields.add(new FieldSpec(bannerModel, "a", "Z", 0x0011));
        bmCls.fields.add(new FieldSpec(bannerModel, "b", "I", 0x0011));
        MethodSpec bmInit = new MethodSpec(bannerModel, "<init>", new ProtoSpec("V", bannerType, "Z"), 0x10001, null, 3, 3);
        bmCls.methods.add(bmInit);

        ClassSpec bvCls = fix.addClass(bannerView, frameLayout, 0x0011);
        bvCls.fields.add(new FieldSpec(bannerView, "k", bannerModel, 0x0001));
        MethodSpec bvBind = new MethodSpec(bannerView, "a", new ProtoSpec("V", bannerModel, "Z", "Ljava/lang/Object;"), 0x0011, null, 4, 4);
        bvCls.methods.add(bvBind);

        ClassSpec intCls = fix.addClass(integrator, "Ljava/lang/Object;", 0x0401);
        MethodSpec intShow = new MethodSpec(integrator, "Z3", new ProtoSpec("V", bannerModel), 0x0011, null, 2, 2);
        intCls.methods.add(intShow);

        ClassSpec prefCls = fix.addClass(forkPref, "Lcom/iMe/storage/data/locale/prefs/impl/g;", 0x0011);
        MethodSpec prefTier = new MethodSpec(forkPref, webShift ? "h" : "g", new ProtoSpec("Ljava/lang/String;"), 0x0011, null, 1, 1);
        MethodSpec prefIsPrem = new MethodSpec(forkPref, webShift ? "i" : "h", new ProtoSpec("Z"), 0x0011, null, 1, 1);
        MethodSpec prefLite = new MethodSpec(forkPref, webShift ? "j" : "i", new ProtoSpec("V", "Z"), 0x0011, null, 2, 2);
        prefCls.methods.addAll(Arrays.asList(prefTier, prefIsPrem, prefLite));

        ClassSpec helperCls = fix.addClass(forkHelper, "Ljava/lang/Object;", 0x0011);
        MethodSpec helperClinit = new MethodSpec(forkHelper, "<clinit>", new ProtoSpec("V"), 0x10008, null, 1, 0);
        MethodSpec helperAny = new MethodSpec(forkHelper, "j", new ProtoSpec("Z"), 0x0019, null, 1, 0);
        helperCls.methods.addAll(Arrays.asList(helperClinit, helperAny));

        String sStories = fix.addString("STORIES");
        String sInteprost = fix.addString("INTEPROST");
        String sVidOverlay = fix.addString("VIDEO_OVERLAY");
        String sAdsCfg = fix.addString("AdsConfig(adValidationLimit=1)");
        String sNoLim = fix.addString("is_no_limits");
        String sCasBlk = fix.addString("is_cas_blocked");
        String sOwnBlk = fix.addString("is_own_ad_blocked");
        String sTimeout = fix.addString("thirds_part_ads_timeout_limit_reached");
        String sRewarded = fix.addString("loadAd() | skipped, rewarded ad on screen | placement: ");
        String sConsent = fix.addString("force_show_consent_enabled");
        String sLdrWrap = fix.addString("Ads LOADER Wrapper");
        String sAdsLoader = fix.addString("Ads LOADER");
        String sLdrStart = fix.addString("loadAd() | start | placement: ");
        String sRefill = fix.addString("refillOwnPool() | start | placement: ");
        String sAppOpen = fix.addString("Ads APP_OPEN");
        String sGates = fix.addString(" canShowByGates() | blocked: placement disabled");
        String sLoadElig = fix.addString("loadIfEligible(cold)");
        String sConsume = fix.addString("tryConsumePendingShow() | state: READY");
        String sVoTag = fix.addString("Ads VIDEO_OVERLAY");
        String sVoMedia = fix.addString("onMediaChanged() | not eligible: ");
        String sVoSlot = fix.addString("runSlot() | dialogId: ");
        String sProfTag = fix.addString("Ads PROFILE");
        String sProfSub = fix.addString("fork subscriber sees no ads");
        String sMiniTag = fix.addString("MiniAppBannerController");
        String sMiniLoad = fix.addString("load() | casInitialized=");
        String sConnHint = fix.addString("CONNECTION_HINT");
        String sAds = fix.addString("ADS");
        String sPremGift = fix.addString("PREMIUM_GIFT");
        String sShowBanner = fix.addString("showBanner currentBanner:");
        String sTier = fix.addString("tier");
        String sLite = fix.addString("ime_lite_enabled");
        String sPremHelper = fix.addString("Premium Helper");
        String sAnyPrem = fix.addString("any account premium check | isPremium = ");

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(flwInit); cList.add(voidStrings(fix.strIdx.get(sLdrWrap)));
            mList.add(fpClinit); cList.add(voidStrings(fix.strIdx.get(sProfTag)));
            mList.add(fvoInit); cList.add(voidStrings(fix.strIdx.get(sVoTag)));
            mList.add(fuRun); cList.add(voidStrings(fix.strIdx.get(sNoLim)));
            mList.add(flInvoke); cList.add(objStrings(fix.strIdx.get(sLite)));

            mList.add(apClinit); cList.add(voidStrings(fix.strIdx.get(sStories), fix.strIdx.get(sInteprost), fix.strIdx.get(sVidOverlay)));
            mList.add(cfgToStr); cList.add(objStrings(fix.strIdx.get(sAdsCfg)));
            mList.add(cfgEnabled); cList.add(boolStrings());
            mList.add(mgrClinit); cList.add(voidStrings(fix.strIdx.get(sNoLim), fix.strIdx.get(sCasBlk), fix.strIdx.get(sOwnBlk)));
            mList.add(mgrCan); cList.add(boolStrings(fix.strIdx.get(sTimeout)));
            mList.add(mgrLoad); cList.add(voidStrings(fix.strIdx.get(sRewarded)));
            mList.add(mgrConsent); cList.add(boolStrings(fix.strIdx.get(sConsent)));
            mList.add(ldrInit); cList.add(voidStrings(fix.strIdx.get(sAdsLoader)));
            mList.add(ldrLoad); cList.add(voidStrings(fix.strIdx.get(sLdrStart)));
            mList.add(ldrRefill); cList.add(voidStrings(fix.strIdx.get(sRefill)));
            mList.add(aoClinit); cList.add(voidStrings(fix.strIdx.get(sAppOpen)));
            mList.add(aoGates); cList.add(boolStrings(fix.strIdx.get(sGates)));
            mList.add(aoLoad); cList.add(voidStrings(fix.strIdx.get(sLoadElig)));
            mList.add(aoConsume); cList.add(voidStrings(fix.strIdx.get(sConsume)));
            mList.add(voInit); cList.add(voidStrings(fix.strIdx.get(sVoTag)));
            mList.add(voMedia); cList.add(voidStrings(fix.strIdx.get(sVoMedia)));
            mList.add(voSlot); cList.add(voidStrings(fix.strIdx.get(sVoSlot)));
            mList.add(profClinit); cList.add(voidStrings(fix.strIdx.get(sProfTag)));
            mList.add(profReason); cList.add(objStrings(fix.strIdx.get(sProfSub)));
            mList.add(mbInit); cList.add(voidStrings(fix.strIdx.get(sMiniTag)));
            mList.add(mbLoad); cList.add(voidStrings(fix.strIdx.get(sMiniLoad)));

            int fConn = fix.fieldIdx.get(bannerType + "#c:" + bannerType);
            int fAds = fix.fieldIdx.get(bannerType + "#e:" + bannerType);
            int fGift = fix.fieldIdx.get(bannerType + "#i:" + bannerType);
            mList.add(btClinit);
            cList.add(new short[]{
                    0x001a, fix.strIdx.get(sConnHint).shortValue(),
                    0x0069, (short) fConn,
                    0x001a, fix.strIdx.get(sAds).shortValue(),
                    0x0069, (short) fAds,
                    0x001a, fix.strIdx.get(sPremGift).shortValue(),
                    0x0069, (short) fGift,
                    0x000e
            });
            mList.add(bmInit); cList.add(new short[]{0x000e});
            mList.add(bvBind); cList.add(new short[]{0x000e});
            mList.add(intShow); cList.add(voidStrings(fix.strIdx.get(sShowBanner)));
            mList.add(prefTier); cList.add(objStrings(fix.strIdx.get(sTier)));
            mList.add(prefIsPrem); cList.add(new short[]{0x0012, 0x000f});
            mList.add(prefLite); cList.add(voidStrings(fix.strIdx.get(sLite)));
            mList.add(helperClinit); cList.add(voidStrings(fix.strIdx.get(sPremHelper)));
            mList.add(helperAny); cList.add(boolStrings(fix.strIdx.get(sAnyPrem)));
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        IMeAdsResolver.resolveIMeAds(ctx, scanner);

        assertTrue("Expected zero missed symbols: " + ctx.missedSymbols, ctx.missedSymbols.isEmpty());

        String json = AutoMappingResolver.serializeMapsToJson(
                ctx.classMap, ctx.fieldMap, ctx.methodMap, ctx.tlDiscriminatorMap, ctx.missedSymbols);
        ClientObfuscationData parsed = ClientObfuscationData.parse(json);
        assertNotNull(parsed);

        assertEquals(DexScanner.descToJava(adPlacement), parsed.resolveClass(MappingKeys.OWNER_IME_AD_PLACEMENT));
        assertEquals("c", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_CONFIG, MappingKeys.METHOD_IME_IS_PLACEMENT_ENABLED));
        assertEquals("a", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_MANAGER, MappingKeys.METHOD_IME_CAN_REQUEST_OR_SHOW_AD));
        assertEquals(webShift ? "M" : "J", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_MANAGER, MappingKeys.METHOD_IME_LOAD_AD));
        assertEquals(webShift ? "A" : "z", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_MANAGER, MappingKeys.METHOD_IME_SHOULD_SHOW_CONSENT_DIALOG));
        assertEquals(DexScanner.descToJava(adsLoader), parsed.resolveClass(MappingKeys.OWNER_IME_ADS_LOADER));
        assertEquals("z", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_LOADER, MappingKeys.METHOD_IME_LOAD_AD));
        assertEquals("L", parsed.resolveMethod(MappingKeys.OWNER_IME_ADS_LOADER, MappingKeys.METHOD_IME_REFILL_OWN_POOL));
        assertEquals(DexScanner.descToJava(appOpen), parsed.resolveClass(MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER));
        assertEquals("a", parsed.resolveMethod(MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER, MappingKeys.METHOD_IME_CAN_SHOW_BY_GATES));
        assertEquals("d", parsed.resolveMethod(MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER, MappingKeys.METHOD_IME_LOAD_IF_ELIGIBLE));
        assertEquals("o", parsed.resolveMethod(MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER, MappingKeys.METHOD_IME_TRY_CONSUME_PENDING_SHOW));
        assertEquals("e", parsed.resolveMethod(MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER, MappingKeys.METHOD_IME_ON_MEDIA_CHANGED));
        assertEquals("f", parsed.resolveMethod(MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER, MappingKeys.METHOD_IME_RUN_SLOT));
        assertEquals(DexScanner.descToJava(adProfile), parsed.resolveClass(MappingKeys.OWNER_IME_AD_PROFILE_MANAGER));
        assertEquals("b", parsed.resolveMethod(MappingKeys.OWNER_IME_AD_PROFILE_MANAGER, MappingKeys.METHOD_IME_GET_BLOCKING_REASON));
        assertEquals("e", parsed.resolveMethod(MappingKeys.OWNER_IME_MINI_APP_BANNER_CONTROLLER, MappingKeys.METHOD_IME_LOAD));
        assertEquals("e", parsed.resolveField(MappingKeys.OWNER_IME_DIALOGS_BANNER_TYPE, MappingKeys.FIELD_IME_ADS));
        assertEquals("b", parsed.resolveField(MappingKeys.OWNER_IME_DIALOGS_BANNER_MODEL, MappingKeys.FIELD_IME_TYPE_ORDINAL));
        assertEquals("k", parsed.resolveField(MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW, MappingKeys.FIELD_IME_CURRENT_BANNER));
        assertEquals("a", parsed.resolveMethod(MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW, MappingKeys.METHOD_IME_BIND));
        assertEquals("Z3", parsed.resolveMethod(MappingKeys.OWNER_IME_DIALOGS_ACTIVITY_INTEGRATOR, MappingKeys.METHOD_IME_SHOW_BANNER));
        assertEquals(webShift ? "i" : "h", parsed.resolveMethod(MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE, MappingKeys.METHOD_IS_PREMIUM));
        assertEquals(DexScanner.descToJava(forkHelper), parsed.resolveClass(MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER));
        assertEquals("j", parsed.resolveMethod(MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER, MappingKeys.METHOD_IME_ANY_ACCOUNT_HAS_PREMIUM));
    }

    // -------------------------------------------------------------------------
    // 3. Real APK integration checks (gated by env vars)
    // -------------------------------------------------------------------------

    private static MappingContext resolveRealApk(String envVar) throws Exception {
        String path = System.getenv(envVar);
        Assume.assumeTrue("Set " + envVar + " to run real-APK test",
                path != null && !path.trim().isEmpty());
        File apk = new File(path.trim());
        assertTrue("APK not found: " + apk.getPath(), apk.isFile());

        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        DexScanner scanner = new DexScanner(apk.getAbsolutePath());
        MappingPipeline.resolveAll(ctx, scanner, AccountAndIMeResolverTest.class.getClassLoader());
        return ctx;
    }

    private static void assertUserConfigMembers(MappingContext ctx, String label) {
        String ucCls = ctx.classMap.get(ClassNames.USER_CONFIG);
        String inst = ctx.fieldMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.FIELD_INSTANCE));
        String getInst = ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.METHOD_GET_INSTANCE));
        String isPrem = ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.METHOD_IS_PREMIUM));
        String hasPrem = ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.METHOD_HAS_PREMIUM_ON_ACCOUNTS));
        System.out.println("REAL_UC[" + label + "]: class=" + ucCls + " Instance=" + inst
                + " getInstance=" + getInst + " isPremium=" + isPrem + " hasPremiumOnAccounts=" + hasPrem);
        assertNotNull(label + " UserConfig class", ucCls);
        assertNotNull(label + " UserConfig#Instance", inst);
        assertNotNull(label + " UserConfig#getInstance", getInst);
        assertNotNull(label + " UserConfig#isPremium", isPrem);
        assertNotNull(label + " UserConfig#hasPremiumOnAccounts", hasPrem);
    }

    private static void assertAllIMeMappings(MappingContext ctx, String label) {
        String[] owners = {
                MappingKeys.OWNER_IME_AD_PLACEMENT,
                MappingKeys.OWNER_IME_ADS_CONFIG,
                MappingKeys.OWNER_IME_ADS_MANAGER,
                MappingKeys.OWNER_IME_ADS_LOADER,
                MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER,
                MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER,
                MappingKeys.OWNER_IME_AD_PROFILE_MANAGER,
                MappingKeys.OWNER_IME_MINI_APP_BANNER_CONTROLLER,
                MappingKeys.OWNER_IME_DIALOGS_BANNER_TYPE,
                MappingKeys.OWNER_IME_DIALOGS_BANNER_MODEL,
                MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW,
                MappingKeys.OWNER_IME_DIALOGS_ACTIVITY_INTEGRATOR,
                MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE,
                MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER
        };
        for (String o : owners) {
            String resolved = ctx.classMap.get(o);
            System.out.println("REAL_IME[" + label + "] C:" + o + " -> " + resolved);
            assertNotNull(label + " class " + o, resolved);
        }

        String[][] methods = {
                {MappingKeys.OWNER_IME_ADS_CONFIG, MappingKeys.METHOD_IME_IS_PLACEMENT_ENABLED},
                {MappingKeys.OWNER_IME_ADS_MANAGER, MappingKeys.METHOD_IME_CAN_REQUEST_OR_SHOW_AD},
                {MappingKeys.OWNER_IME_ADS_MANAGER, MappingKeys.METHOD_IME_LOAD_AD},
                {MappingKeys.OWNER_IME_ADS_MANAGER, MappingKeys.METHOD_IME_SHOULD_SHOW_CONSENT_DIALOG},
                {MappingKeys.OWNER_IME_ADS_LOADER, MappingKeys.METHOD_IME_LOAD_AD},
                {MappingKeys.OWNER_IME_ADS_LOADER, MappingKeys.METHOD_IME_REFILL_OWN_POOL},
                {MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER, MappingKeys.METHOD_IME_CAN_SHOW_BY_GATES},
                {MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER, MappingKeys.METHOD_IME_LOAD_IF_ELIGIBLE},
                {MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER, MappingKeys.METHOD_IME_TRY_CONSUME_PENDING_SHOW},
                {MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER, MappingKeys.METHOD_IME_ON_MEDIA_CHANGED},
                {MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER, MappingKeys.METHOD_IME_RUN_SLOT},
                {MappingKeys.OWNER_IME_AD_PROFILE_MANAGER, MappingKeys.METHOD_IME_GET_BLOCKING_REASON},
                {MappingKeys.OWNER_IME_MINI_APP_BANNER_CONTROLLER, MappingKeys.METHOD_IME_LOAD},
                {MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW, MappingKeys.METHOD_IME_BIND},
                {MappingKeys.OWNER_IME_DIALOGS_ACTIVITY_INTEGRATOR, MappingKeys.METHOD_IME_SHOW_BANNER},
                {MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE, MappingKeys.METHOD_IS_PREMIUM},
                {MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER, MappingKeys.METHOD_IME_ANY_ACCOUNT_HAS_PREMIUM}
        };
        for (String[] pair : methods) {
            String k = MappingKeys.memberKey(pair[0], pair[1]);
            String resolved = ctx.methodMap.get(k);
            System.out.println("REAL_IME[" + label + "] M:" + k + " -> " + resolved);
            assertNotNull(label + " method " + k, resolved);
        }

        String[][] fields = {
                {MappingKeys.OWNER_IME_DIALOGS_BANNER_TYPE, MappingKeys.FIELD_IME_ADS},
                {MappingKeys.OWNER_IME_DIALOGS_BANNER_MODEL, MappingKeys.FIELD_IME_TYPE_ORDINAL},
                {MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW, MappingKeys.FIELD_IME_CURRENT_BANNER}
        };
        for (String[] pair : fields) {
            String k = MappingKeys.memberKey(pair[0], pair[1]);
            String resolved = ctx.fieldMap.get(k);
            System.out.println("REAL_IME[" + label + "] F:" + k + " -> " + resolved);
            assertNotNull(label + " field " + k, resolved);
        }
    }

    @Test
    public void verifiesRealTg1346Apk() throws Exception {
        MappingContext ctx = resolveRealApk("TELEVIP_TG_1346_APK");
        assertUserConfigMembers(ctx, "TG1346");
        assertNull(ctx.classMap.get(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS));
        assertNull(ctx.classMap.get(MappingKeys.OWNER_IME_ADS_MANAGER));
        assertFalse(ctx.missedSymbols.contains("C:" + MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS));
        assertFalse(ctx.missedSymbols.contains("C:" + MappingKeys.OWNER_IME_ADS_MANAGER));
    }

    @Test
    public void verifiesRealIMePlayApk() throws Exception {
        MappingContext ctx = resolveRealApk("TELEVIP_IME_APK");
        assertUserConfigMembers(ctx, "iMePlay1344");
        assertAllIMeMappings(ctx, "iMePlay1344");
        assertTypingActionsResolved(ctx, "iMePlay1344");
        assertNull(ctx.classMap.get(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS));
    }

    private static void assertTypingActionsResolved(MappingContext ctx, String label) {
        String[] keys = {
                ClassNames.TL_SEND_MESSAGE_TYPING_ACTION,
                ClassNames.TL_SEND_MESSAGE_CANCEL_ACTION,
                ClassNames.TL_SEND_MESSAGE_RECORD_AUDIO_ACTION,
                ClassNames.TL_SEND_MESSAGE_RECORD_VIDEO_ACTION,
                ClassNames.TL_SEND_MESSAGE_RECORD_ROUND_ACTION
        };
        for (String k : keys) {
            System.out.println("REAL_TYPING[" + label + "] " + k + " -> class=" + ctx.classMap.get(k) + " disc=" + ctx.tlDiscriminatorMap.get(k));
            assertNotNull(label + " missing typing action class " + k, ctx.classMap.get(k));
        }
    }

    @Test
    public void verifiesRealIMeWebApk() throws Exception {
        MappingContext ctx = resolveRealApk("TELEVIP_IME_WEB_APK");
        assertUserConfigMembers(ctx, "iMeWeb1346");
        assertAllIMeMappings(ctx, "iMeWeb1346");
        assertNull(ctx.classMap.get(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS));
    }

    @Test
    public void verifiesRealNagram1346Apk() throws Exception {
        MappingContext ctx = resolveRealApk("TELEVIP_NAGRAM_APK");
        assertUserConfigMembers(ctx, "Nagram1346");
        String extCls = ctx.classMap.get(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS);
        String extCheck = ctx.methodMap.get(MappingKeys.memberKey(
                MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, MappingKeys.METHOD_CHECK));
        System.out.println("REAL_NAGRAM_EXT: class=" + extCls + " check=" + extCheck);
        assertNotNull("NagramExtendedAccounts class", extCls);
        assertNotNull("NagramExtendedAccounts#check", extCheck);
    }

    @Test
    public void verifiesRealCherrygramNekogramPlusExteraGramApks() throws Exception {
        String[][] clients = {
                {"TELEVIP_CHERRYGRAM_APK", "Cherrygram1346"},
                {"TELEVIP_NEKOGRAM_APK", "Nekogram1346"},
                {"TELEVIP_PLUS_APK", "Plus1346"},
                {"TELEVIP_EXTERAGRAM_APK", "ExteraGram1322"}
        };
        boolean anySet = false;
        for (String[] entry : clients) {
            String path = System.getenv(entry[0]);
            if (path == null || path.trim().isEmpty()) continue;
            anySet = true;
            MappingContext ctx = resolveRealApk(entry[0]);
            assertUserConfigMembers(ctx, entry[1]);
            assertNull(ctx.classMap.get(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS));
            assertNull(ctx.classMap.get(MappingKeys.OWNER_IME_ADS_MANAGER));
        }
        Assume.assumeTrue("Set one of Cherrygram/Nekogram/Plus/ExteraGram env vars to run", anySet);
    }
}
