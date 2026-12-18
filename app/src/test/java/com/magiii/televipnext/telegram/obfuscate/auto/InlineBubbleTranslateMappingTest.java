package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.core.MessageObjectResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.TranslateResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.ChatCellResolver;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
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

public class InlineBubbleTranslateMappingTest {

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

        ClassSpec addClass(String desc, String superDesc, int access) {
            ClassSpec c = new ClassSpec(desc, superDesc, access);
            classes.add(c);
            return c;
        }

        void addString(String s) {
            extraStrings.add(s);
        }

        void addType(String t) {
            extraTypes.add(t);
        }

        DexScanner buildAndOpen() throws Exception {
            byte[] dex = buildDex();
            File tmp = File.createTempFile("televip_unit2_", ".zip");
            tmp.deleteOnExit();
            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(tmp))) {
                zos.putNextEntry(new ZipEntry("classes.dex"));
                zos.write(dex);
                zos.closeEntry();
            }
            return new DexScanner(tmp.getAbsolutePath());
        }

        private byte[] buildDex() throws Exception {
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
                for (String param : p.params) writeShortLE(data, typeIdx.get(param));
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
                    short[] code = m.insns;
                    if (code == null) continue;
                    align4(data, dataOff);
                    codeOffs.put(m, dataOff + data.size());
                    writeShortLE(data, m.registers);
                    writeShortLE(data, m.ins);
                    writeShortLE(data, 0);
                    writeShortLE(data, 0);
                    writeIntLE(data, 0);
                    writeIntLE(data, code.length);
                    for (short s : code) writeShortLE(data, s & 0xFFFF);
                }
            }

            Map<ClassSpec, Integer> classDataOffs = new HashMap<>();
            for (ClassSpec c : classes) {
                if (c.fields.isEmpty() && c.methods.isEmpty()) continue;
                classDataOffs.put(c, dataOff + data.size());
                List<FieldSpec> sf = new ArrayList<>();
                List<FieldSpec> inf = new ArrayList<>();
                for (FieldSpec f : c.fields) {
                    if ((f.access & 0x0008) != 0) sf.add(f);
                    else inf.add(f);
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
            bos.write((v >>> 8) & 0xFF);
        }

        private static void writeIntLE(ByteArrayOutputStream bos, int v) {
            bos.write(v & 0xFF);
            bos.write((v >>> 8) & 0xFF);
            bos.write((v >>> 16) & 0xFF);
            bos.write((v >>> 24) & 0xFF);
        }

        private static void writeUleb128(ByteArrayOutputStream bos, int v) {
            while ((v & ~0x7F) != 0) {
                bos.write((v & 0x7F) | 0x80);
                v >>>= 7;
            }
            bos.write(v & 0x7F);
        }
    }

    private static short[] padInsns(short[] head, int totalLen) {
        short[] out = new short[Math.max(totalLen, head.length + 1)];
        System.arraycopy(head, 0, out, 0, head.length);
        out[out.length - 1] = 0x000e;
        return out;
    }

    // -------------------------------------------------------------------------
    // 1. Schema version check
    // -------------------------------------------------------------------------

    @Test
    public void schemaVersionIsAtLeast216() throws Exception {
        Field f = AutoMappingResolver.class.getDeclaredField("SCHEMA_VERSION");
        f.setAccessible(true);
        assertTrue("Expected SCHEMA_VERSION >= 216", f.getInt(null) >= 216);
    }

    // -------------------------------------------------------------------------
    // 2. Full obfuscated synthetic DEX test (TranslateController, MessageObject, ChatMessageCell)
    // -------------------------------------------------------------------------

    @Test
    public void resolvesObfuscatedTranslateControllerAndMessageObjectTargets() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseCtrlDesc = "Lbc0;";
        String tcDesc = "Lorg/telegram/messenger/tc0;";
        String ucDesc = "Luc0;";
        String msgDesc = "LtlMsg0;";
        String tweDesc = "LtlTwe0;";
        String msgMediaDesc = "LtlMedia0;";
        String tlUserDesc = "LtlUser0;";
        String moDesc = "Lmo0;";

        fix.addClass("Landroid/util/LongSparseArray;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/lang/Boolean;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/lang/CharSequence;", "Ljava/lang/Object;", 0x0401);
        fix.addClass("Ljava/lang/String;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(baseCtrlDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(tweDesc, "Ljava/lang/Object;", 0x0001);
        ClassSpec msgCls = fix.addClass(msgDesc, "Ljava/lang/Object;", 0x0001);
        msgCls.fields.add(new FieldSpec(msgDesc, "id", "I", 0x0001));
        msgCls.fields.add(new FieldSpec(msgDesc, "G0", "Ljava/lang/String;", 0x0001)); // originalLanguage
        msgCls.fields.add(new FieldSpec(msgDesc, "H0", "Ljava/lang/String;", 0x0001)); // translatedToLanguage
        msgCls.fields.add(new FieldSpec(msgDesc, "I0", tweDesc, 0x0001)); // translatedText
        msgCls.fields.add(new FieldSpec(msgDesc, "S0", "Ljava/lang/String;", 0x0001)); // translatedSummaryLanguage
        msgCls.fields.add(new FieldSpec(msgDesc, "T0", tweDesc, 0x0001)); // translatedSummaryText
        fix.addClass(msgMediaDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(tlUserDesc, "Ljava/lang/Object;", 0x0001);

        // UserConfig with getClientUserId()J
        ClassSpec uc = fix.addClass(ucDesc, baseCtrlDesc, 0x0001);
        MethodSpec getClientUid = new MethodSpec(ucDesc, "e", new ProtoSpec("J"), 0x0001,
                new short[]{0x0016, 0x0000, 0x0010}, 2, 1);
        uc.methods.add(getClientUid);

        // MessageObject
        ClassSpec mo = fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
        mo.fields.add(new FieldSpec(moDesc, "k", msgDesc, 0x0001));
        mo.fields.add(new FieldSpec(moDesc, "s1", "Z", 0x0001)); // summarized
        mo.fields.add(new FieldSpec(moDesc, "t1", "Z", 0x0001)); // translated
        mo.fields.add(new FieldSpec(moDesc, "cB", "Ljava/lang/Boolean;", 0x0001)); // isOutOwnerCached
        MethodSpec moGetMedia = new MethodSpec(moDesc, "n1", new ProtoSpec(msgMediaDesc, moDesc), 0x0009,
                new short[]{0x0012, 0x0011}, 2, 1);
        MethodSpec moApplyNewText = new MethodSpec(moDesc, "k", new ProtoSpec("V", "Ljava/lang/CharSequence;"), 0x0001,
                new short[]{0x000e}, 2, 2);
        MethodSpec moApplyTs = new MethodSpec(moDesc, "n", new ProtoSpec("V", "Ljava/lang/CharSequence;"), 0x0001,
                new short[]{0x000e}, 2, 2);
        MethodSpec moGenGame = new MethodSpec(moDesc, "m0", new ProtoSpec("V", tlUserDesc), 0x0001,
                padInsns(new short[]{0x000e}, 20), 2, 2);
        MethodSpec moGenLayout = new MethodSpec(moDesc, "n0", new ProtoSpec("V", tlUserDesc), 0x0001,
                padInsns(new short[]{0x000e}, 60), 2, 2);
        MethodSpec moVoiceTr = new MethodSpec(moDesc, "j2", new ProtoSpec("Ljava/lang/CharSequence;"), 0x0001, null, 2, 1);
        MethodSpec moUpdateTr = new MethodSpec(moDesc, "h6", new ProtoSpec("Z", "Z"), 0x0001, null, 3, 2);
        MethodSpec moIsOutOwner = new MethodSpec(moDesc, "P3", new ProtoSpec("Z"), 0x0001, null, 3, 1);
        MethodSpec moIsEmbed = new MethodSpec(moDesc, "b3", new ProtoSpec("Z"), 0x0001, null, 3, 1);
        MethodSpec moNeedShare = new MethodSpec(moDesc, "o5", new ProtoSpec("Z"), 0x0001, null, 3, 1);
        mo.methods.addAll(Arrays.asList(moGetMedia, moApplyNewText, moApplyTs, moGenGame,
                moGenLayout, moVoiceTr, moUpdateTr, moIsOutOwner, moIsEmbed, moNeedShare));

        // TranslateController
        ClassSpec tc = fix.addClass(tcDesc, baseCtrlDesc, 0x0001);
        tc.fields.add(new FieldSpec(tcDesc, "lsa", "Landroid/util/LongSparseArray;", 0x0001));
        tc.fields.add(new FieldSpec(tcDesc, "autotranslation", "Ljava/util/HashSet;", 0x0001));
        fix.addString("translating_dialog_languages2");
        fix.addString("nb");
        fix.addString("summary_from_language");
        fix.addString("und");
        MethodSpec tcIsTrDlg = new MethodSpec(tcDesc, "B", new ProtoSpec("Z", "J"), 0x0001, null, 4, 3);
        MethodSpec tcIsTrHidden = new MethodSpec(tcDesc, "z", new ProtoSpec("Z", "J"), 0x0001,
                new short[]{0x0012, 0x000f}, 4, 3);
        MethodSpec tcAutoDistractor = new MethodSpec(tcDesc, "q", new ProtoSpec("Z", "J"), 0x0001, null, 4, 3);
        MethodSpec tcIsTranslating = new MethodSpec(tcDesc, "A", new ProtoSpec("Z", moDesc), 0x0001, null, 3, 2);
        MethodSpec tcIsSummarizable = new MethodSpec(tcDesc, "x", new ProtoSpec("Z", moDesc), 0x0009, null, 3, 1);
        MethodSpec tcIsTranslatable = new MethodSpec(tcDesc, "y", new ProtoSpec("Z", moDesc), 0x0009, null, 3, 1);
        MethodSpec tcGetDetected = new MethodSpec(tcDesc, "d", new ProtoSpec("Ljava/lang/String;", "J"), 0x0001,
                padInsns(new short[]{0x0012, 0x000f}, 12), 4, 3);
        MethodSpec tcGetTranslateTo = new MethodSpec(tcDesc, "m", new ProtoSpec("Ljava/lang/String;", "J"), 0x0001, null, 4, 3);
        MethodSpec tcCheckDlgTr = new MethodSpec(tcDesc, "f", new ProtoSpec("V", moDesc), 0x0001, null, 3, 2);
        MethodSpec tcCheckTr = new MethodSpec(tcDesc, "h", new ProtoSpec("V", moDesc, "Z", "Z"), 0x0001, null, 4, 4);
        tc.methods.addAll(Arrays.asList(tcIsTrDlg, tcIsTrHidden, tcAutoDistractor, tcIsTranslating,
                tcIsSummarizable, tcIsTranslatable, tcGetDetected, tcGetTranslateTo, tcCheckDlgTr, tcCheckTr));

        fix.delayedCode.add(() -> {
            int fLsa = fix.fieldIdx.get(tcDesc + "#lsa:Landroid/util/LongSparseArray;");
            int fAuto = fix.fieldIdx.get(tcDesc + "#autotranslation:Ljava/util/HashSet;");
            int sTc = fix.strIdx.get("translating_dialog_languages2");
            int sNb = fix.strIdx.get("nb");
            int sSum = fix.strIdx.get("summary_from_language");
            int sUnd = fix.strIdx.get("und");
            int fG0 = fix.fieldIdx.get(msgDesc + "#G0:Ljava/lang/String;");
            int fH0 = fix.fieldIdx.get(msgDesc + "#H0:Ljava/lang/String;");
            int fI0 = fix.fieldIdx.get(msgDesc + "#I0:" + tweDesc);
            int mTcIsTrDlg = fix.methIdx.get(tcDesc + "#B" + TinyDexFixture.protoKey(tcIsTrDlg.proto));
            int mTcIsTrHidden = fix.methIdx.get(tcDesc + "#z" + TinyDexFixture.protoKey(tcIsTrHidden.proto));
            int mMoGetMedia = fix.methIdx.get(moDesc + "#n1" + TinyDexFixture.protoKey(moGetMedia.proto));

            tcIsTrDlg.insns = new short[]{
                    0x001a, (short) sTc,
                    0x0054, (short) fLsa,
                    0x0012, 0x000f
            };
            tcAutoDistractor.insns = new short[]{
                    0x0054, (short) fAuto,
                    0x0054, (short) fLsa,
                    0x0012, 0x000f
            };
            tcIsTranslating.insns = new short[]{
                    0x206e, (short) mTcIsTrDlg, 0x0000,
                    0x0012, 0x000f
            };
            tcIsSummarizable.insns = padInsns(new short[]{0x001a, (short) sSum, 0x0012, 0x000f}, 15);
            tcIsTranslatable.insns = padInsns(new short[]{0x1071, (short) mMoGetMedia, 0x0000, 0x0012, 0x000f}, 20);
            tcGetTranslateTo.insns = padInsns(new short[]{0x001a, (short) sNb, 0x0012, 0x0011}, 35);
            tcCheckDlgTr.insns = new short[]{
                    0x0054, (short) fG0,
                    0x001a, (short) sUnd,
                    0x000e
            };
            tcCheckTr.insns = new short[]{
                    0x0054, (short) fH0,
                    0x0054, (short) fI0,
                    0x005b, (short) fH0,
                    0x005b, (short) fI0,
                    0x000e
            };

            int fS1 = fix.fieldIdx.get(moDesc + "#s1:Z");
            int fT1 = fix.fieldIdx.get(moDesc + "#t1:Z");
            int fCb = fix.fieldIdx.get(moDesc + "#cB:Ljava/lang/Boolean;");
            int mApply = fix.methIdx.get(moDesc + "#k" + TinyDexFixture.protoKey(moApplyNewText.proto));
            int mGen = fix.methIdx.get(moDesc + "#n0" + TinyDexFixture.protoKey(moGenLayout.proto));
            int mClientUid = fix.methIdx.get(ucDesc + "#e" + TinyDexFixture.protoKey(getClientUid.proto));

            moVoiceTr.insns = new short[]{0x0055, (short) fT1, 0x0012, 0x0011};
            // Write s1 first, then t1 (and test reading t1 in moVoiceTr); also read H0/I0 in updateTranslation
            int fH0Read = fix.fieldIdx.get(msgDesc + "#H0:Ljava/lang/String;");
            int fI0Read = fix.fieldIdx.get(msgDesc + "#I0:" + tweDesc);
            moUpdateTr.insns = new short[]{
                    0x0054, (short) fH0Read,
                    0x0054, (short) fI0Read,
                    0x005c, (short) fS1,
                    0x005c, (short) fT1,
                    0x206e, (short) mTcIsTrDlg, 0x0000,
                    0x206e, (short) mTcIsTrHidden, 0x0000,
                    0x206e, (short) mApply, 0x0000,
                    0x206e, (short) mGen, 0x0000,
                    0x0012, 0x000f
            };
            moIsOutOwner.insns = new short[]{
                    0x0054, (short) fCb,
                    0x005b, (short) fCb,
                    0x106e, (short) mClientUid, 0x0000,
                    0x0012, 0x000f
            };
            moIsEmbed.insns = new short[]{
                    0x0054, (short) fCb,
                    0x005b, (short) fCb,
                    0x0012, 0x000f
            };
            moNeedShare.insns = new short[]{
                    0x106e, (short) mClientUid, 0x0000,
                    0x0012, 0x000f
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        ctx.addClass(ClassNames.TLRPC_USER, tlUserDesc);
        ctx.addClass(ClassNames.MESSAGE, msgDesc);
        ctx.addClass(ClassNames.TL_TEXT_WITH_ENTITIES, tweDesc);
        ctx.addClass(ClassNames.TLRPC_MESSAGE_MEDIA, msgMediaDesc);
        ctx.addClass(ClassNames.USER_CONFIG, ucDesc);
        ctx.addMethod("UserConfig", "getClientUserId", "e");

        // Stage 2 -> Stage 3 -> Stage 3B order from MappingPipeline
        MessageObjectResolver.resolveMessageObject(ctx, scanner, moDesc);
        TranslateResolver.resolveTranslateController(ctx, scanner, baseCtrlDesc, moDesc, ucDesc);
        MessageObjectResolver.resolveTgnetDependentMembers(ctx, scanner, moDesc);
        assertEquals("B", ctx.methodMap.get("TranslateController#isTranslatingDialog"));
        assertEquals("z", ctx.methodMap.get("TranslateController#isTranslateDialogHidden"));
        assertEquals("A", ctx.methodMap.get("TranslateController#isTranslating"));
        assertEquals("y", ctx.methodMap.get("TranslateController#isTranslatable"));
        assertEquals("m", ctx.methodMap.get("TranslateController#getDialogTranslateTo"));

        assertEquals("h6", ctx.methodMap.get("MessageObject#updateTranslation"));
        assertEquals("t1", ctx.fieldMap.get("MessageObject#translated"));
        assertEquals("k", ctx.methodMap.get("MessageObject#applyNewText"));
        assertEquals("n0", ctx.methodMap.get("MessageObject#generateLayout"));
        assertEquals("P3", ctx.methodMap.get("MessageObject#isOutOwner"));
        assertEquals("G0", ctx.fieldMap.get("TLRPC$Message#originalLanguage"));
        assertEquals("H0", ctx.fieldMap.get("TLRPC$Message#translatedToLanguage"));
        assertEquals("I0", ctx.fieldMap.get("TLRPC$Message#translatedText"));

        // Verify ClientObfuscationData JSON round-trip preserves all keys cleanly
        String json = AutoMappingResolver.serializeMapsToJson(
                ctx.classMap, ctx.fieldMap, ctx.methodMap, ctx.tlDiscriminatorMap, ctx.missedSymbols);
        ClientObfuscationData parsed = ClientObfuscationData.parse(json);
        assertNotNull(parsed);
        assertEquals("B", parsed.resolveMethod("TranslateController", "isTranslatingDialog"));
        assertEquals("t1", parsed.resolveField("MessageObject", "translated"));
        assertEquals("P3", parsed.resolveMethod("MessageObject", "isOutOwner"));
        assertEquals("I0", parsed.resolveField("TLRPC$Message", "translatedText"));
        assertEquals("H0", parsed.resolveField("TLRPC$Message", "translatedToLanguage"));
        assertEquals("G0", parsed.resolveField("TLRPC$Message", "originalLanguage"));
    }

    @Test
    public void resolvesChatMessageCellObfuscatedEndToEnd() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String tcDesc = "Ltc1;";
        String moDesc = "Lmo1;";
        String grpDesc = "Lmo1$grp;";
        String cellDesc = "Lorg/telegram/ui/Cells/cmc1;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/graphics/Canvas;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/util/ArrayList;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(grpDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec tc = fix.addClass(tcDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec tcIsTrDlg = new MethodSpec(tcDesc, "z", new ProtoSpec("Z", "J"), 0x0001,
                new short[]{0x0012, 0x000f}, 4, 3);
        tc.methods.add(tcIsTrDlg);

        ClassSpec cell = fix.addClass(cellDesc, "Landroid/view/ViewGroup;", 0x0001);
        cell.fields.add(new FieldSpec(cellDesc, "cmg", grpDesc, 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "vis", "Z", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "ex", "F", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "sx", "F", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "sy", "F", 0x0001));
        for (int i = 0; i < 305; i++) {
            cell.fields.add(new FieldSpec(cellDesc, "padF" + i, "I", 0x0001));
        }
        fix.addString("drawableShareIcon");

        MethodSpec cellGetGroup = new MethodSpec(cellDesc, "getCmg", new ProtoSpec(grpDesc), 0x0001, null, 2, 1);
        MethodSpec cellSetMsgBig = new MethodSpec(cellDesc, "v3",
                new ProtoSpec("V", moDesc, grpDesc, "Z", "Z", "Z", "Z"), 0x0001,
                padInsns(new short[]{0x000e}, 150), 8, 7);
        MethodSpec cellSetMsgWrap = new MethodSpec(cellDesc, "w3",
                new ProtoSpec("V", moDesc, grpDesc, "Z", "Z", "Z", "Z"), 0x0001, null, 8, 7);
        MethodSpec cellDrawMsgText10 = new MethodSpec(cellDesc, "d0",
                new ProtoSpec("V", "F", "F", "Landroid/graphics/Canvas;", "Ljava/util/ArrayList;",
                        "F", "Z", "F", "Z", "Z", "Z"), 0x0001,
                new short[]{0x000e}, 12, 11);
        MethodSpec cellDrawMsgText11 = new MethodSpec(cellDesc, "e1",
                new ProtoSpec("V", "F", "F", "Landroid/graphics/Canvas;", "Ljava/util/ArrayList;",
                        "F", "Z", "F", "Z", "Z", "Z", "Z"), 0x0001, null, 13, 12);
        MethodSpec cellDrawSideBtn = new MethodSpec(cellDesc, "w1",
                new ProtoSpec("V", "Landroid/graphics/Canvas;", "Z"), 0x0001, null, 4, 3);
        MethodSpec cellSetVisiblePart = new MethodSpec(cellDesc, "B3",
                new ProtoSpec("V", "F", "F", "F", "F", "Z", "Z", "Z", "Z", "I", "I"), 0x0001, null, 12, 11);
        MethodSpec cellGetSbX = new MethodSpec(cellDesc, "gx", new ProtoSpec("F"), 0x0001, null, 2, 1);
        MethodSpec cellGetSbY = new MethodSpec(cellDesc, "gy", new ProtoSpec("F"), 0x0001, null, 2, 1);
        MethodSpec cellBgLeft = new MethodSpec(cellDesc, "g2", new ProtoSpec("I"), 0x0001,
                padInsns(new short[]{0x0012, 0x000f}, 240), 2, 1);
        MethodSpec cellBgRight = new MethodSpec(cellDesc, "h2", new ProtoSpec("I"), 0x0001, null, 2, 1);
        MethodSpec cellBgTop = new MethodSpec(cellDesc, "i2", new ProtoSpec("I"), 0x0001,
                padInsns(new short[]{0x0012, 0x000f}, 46), 2, 1);
        MethodSpec cellBgBottom = new MethodSpec(cellDesc, "f2", new ProtoSpec("I"), 0x0001, null, 2, 1);
        cell.methods.addAll(Arrays.asList(cellGetGroup, cellSetMsgBig, cellSetMsgWrap,
                cellDrawMsgText10, cellDrawMsgText11, cellDrawSideBtn, cellSetVisiblePart,
                cellGetSbX, cellGetSbY, cellBgLeft, cellBgRight, cellBgTop, cellBgBottom));
        for (int i = 0; i < 200; i++) {
            cell.methods.add(new MethodSpec(cellDesc, "padM" + i, new ProtoSpec("V"), 0x0001,
                    new short[]{0x000e}, 1, 1));
        }

        fix.delayedCode.add(() -> {
            int mTcIsTrDlg = fix.methIdx.get(tcDesc + "#z" + TinyDexFixture.protoKey(tcIsTrDlg.proto));
            int fCmg = fix.fieldIdx.get(cellDesc + "#cmg:" + grpDesc);
            int fVis = fix.fieldIdx.get(cellDesc + "#vis:Z");
            int fEx = fix.fieldIdx.get(cellDesc + "#ex:F");
            int fSx = fix.fieldIdx.get(cellDesc + "#sx:F");
            int fSy = fix.fieldIdx.get(cellDesc + "#sy:F");
            int sShare = fix.strIdx.get("drawableShareIcon");
            int mBigSet = fix.methIdx.get(cellDesc + "#v3" + TinyDexFixture.protoKey(cellSetMsgBig.proto));
            int mBgLeft = fix.methIdx.get(cellDesc + "#g2" + TinyDexFixture.protoKey(cellBgLeft.proto));
            int mBgTop = fix.methIdx.get(cellDesc + "#i2" + TinyDexFixture.protoKey(cellBgTop.proto));

            cellGetGroup.insns = new short[]{0x0054, (short) fCmg, 0x0011};
            cellSetMsgWrap.insns = new short[]{0x006e, (short) mBigSet, 0x0000, 0x000e};
            cellDrawMsgText11.insns = new short[]{0x206e, (short) mTcIsTrDlg, 0x0000, 0x000e};
            cellDrawSideBtn.insns = new short[]{
                    0x001a, (short) sShare,
                    0x005c, (short) fVis,
                    0x0059, (short) fEx,
                    0x0059, (short) fSx,
                    0x0059, (short) fSx,
                    0x0059, (short) fSy,
                    0x0059, (short) fSy,
                    0x0059, (short) fSy,
                    0x000e
            };
            cellSetVisiblePart.insns = new short[]{0x0052, (short) fSy, 0x000e};
            cellGetSbX.insns = new short[]{0x0052, (short) fSx, 0x000f};
            cellGetSbY.insns = new short[]{0x0052, (short) fSy, 0x000f};
            cellBgRight.insns = padInsns(new short[]{
                    0x106e, (short) mBgLeft, 0x0000,
                    0x106e, (short) mBgLeft, 0x0000,
                    0x0012, 0x000f
            }, 116);
            cellBgBottom.insns = padInsns(new short[]{
                    0x106e, (short) mBgTop, 0x0000,
                    0x0012, 0x000f
            }, 102);
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        ctx.addClass(ClassNames.TRANSLATE_CONTROLLER, tcDesc);
        ctx.addMethod("TranslateController", "isTranslatingDialog", "z");

        ChatCellResolver.resolveChatMessageCell(ctx, scanner, null, moDesc, null);

        assertEquals("w3", ctx.methodMap.get("ChatMessageCell#setMessageObject"));
        assertEquals("e1", ctx.methodMap.get("ChatMessageCell#drawMessageText"));
        assertEquals("w1", ctx.methodMap.get("ChatMessageCell#drawSideButton"));
        assertEquals("vis", ctx.fieldMap.get("ChatMessageCell#sideButtonVisible"));
        assertEquals("sx", ctx.fieldMap.get("ChatMessageCell#sideStartX"));
        assertEquals("sy", ctx.fieldMap.get("ChatMessageCell#sideStartY"));
        assertEquals("gx", ctx.methodMap.get("ChatMessageCell#getSideButtonStartX"));
        assertEquals("gy", ctx.methodMap.get("ChatMessageCell#getSideButtonStartY"));
        assertEquals("g2", ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableLeft"));
        assertEquals("i2", ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableTop"));
        assertEquals("h2", ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableRight"));
        assertEquals("f2", ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableBottom"));
    }

    // -------------------------------------------------------------------------
    // 3. Nekogram variant: 2-arg isTranslatable, TL_messageMediaWidget, & inlined sideStart getters
    // -------------------------------------------------------------------------

    @Test
    public void resolvesNekogramTwoArgIsTranslatableWidgetFallbackAndInlinedSideGetters() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseCtrlDesc = "Lbc1;";
        String tcDesc = "Lkue0;";
        String moDesc = "Lia70;";
        String msgMediaDesc = "Lnnb0;";
        String widgetDesc = "Lorg/telegram/tgnet/TLRPC$TL_messageMediaWidget;";
        String cellDesc = "Lorg/telegram/ui/Cells/w82;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/graphics/Canvas;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/util/LongSparseArray;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(baseCtrlDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(msgMediaDesc, "Ljava/lang/Object;", 0x0001);
        fix.addType(widgetDesc);

        ClassSpec mo = fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec moGetMedia = new MethodSpec(moDesc, "m1", new ProtoSpec(msgMediaDesc, moDesc), 0x0009,
                new short[]{0x0012, 0x0011}, 2, 1);
        mo.methods.add(moGetMedia);

        ClassSpec tc = fix.addClass(tcDesc, baseCtrlDesc, 0x0001);
        tc.fields.add(new FieldSpec(tcDesc, "lsa", "Landroid/util/LongSparseArray;", 0x0001));
        fix.addString("translating_dialog_languages");
        fix.addString("voiceTranscriptionOpen");
        fix.addString("summary_from_language");

        // 1-arg isSummarizable distractor vs 2-arg Nekogram isTranslatable(MO, Z)Z
        MethodSpec tcIsSumm = new MethodSpec(tcDesc, "u", new ProtoSpec("Z", moDesc), 0x0009, null, 3, 1);
        MethodSpec tcIsTr2 = new MethodSpec(tcDesc, "v", new ProtoSpec("Z", moDesc, "Z"), 0x0009, null, 3, 2);
        // Outside-calling getDialogTranslateTo without literal "nb"
        MethodSpec tcGetTo = new MethodSpec(tcDesc, "m", new ProtoSpec("Ljava/lang/String;", "J"), 0x0001, null, 4, 3);
        tc.methods.addAll(Arrays.asList(tcIsSumm, tcIsTr2, tcGetTo));

        // ChatMessageCell with NO 0-arg ()F getters for sideStartX/Y (R8 inlined)
        ClassSpec cell = fix.addClass(cellDesc, "Landroid/view/ViewGroup;", 0x0001);
        cell.fields.add(new FieldSpec(cellDesc, "d9", "Z", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "l9", "F", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "m9", "F", 0x0001));
        for (int i = 0; i < 305; i++) cell.fields.add(new FieldSpec(cellDesc, "p" + i, "I", 0x0001));
        fix.addString("drawableShareIcon");

        MethodSpec cellDrawSide = new MethodSpec(cellDesc, "I1",
                new ProtoSpec("V", "Landroid/graphics/Canvas;", "Z"), 0x0001, null, 4, 3);
        MethodSpec cellSetVis = new MethodSpec(cellDesc, "o5",
                new ProtoSpec("V", "F", "F", "F", "F", "Z", "Z", "Z", "Z", "I", "I"), 0x0001, null, 12, 11);
        cell.methods.addAll(Arrays.asList(cellDrawSide, cellSetVis));
        for (int i = 0; i < 205; i++) {
            cell.methods.add(new MethodSpec(cellDesc, "m" + i, new ProtoSpec("V"), 0x0001,
                    new short[]{0x000e}, 1, 1));
        }

        fix.delayedCode.add(() -> {
            int sTc = fix.strIdx.get("translating_dialog_languages");
            int sSum = fix.strIdx.get("summary_from_language");
            int mMoGetMedia = fix.methIdx.get(moDesc + "#m1" + TinyDexFixture.protoKey(moGetMedia.proto));

            tcIsSumm.insns = new short[]{0x001a, (short) sSum, 0x0012, 0x000f};
            tcIsTr2.insns = new short[]{0x001a, (short) sTc, 0x1071, (short) mMoGetMedia, 0x0000, 0x0012, 0x000f};
            tcGetTo.insns = padInsns(new short[]{0x1071, (short) mMoGetMedia, 0x0000, 0x0012, 0x0011}, 30);

            int fD9 = fix.fieldIdx.get(cellDesc + "#d9:Z");
            int fL9 = fix.fieldIdx.get(cellDesc + "#l9:F");
            int fM9 = fix.fieldIdx.get(cellDesc + "#m9:F");
            int sShare = fix.strIdx.get("drawableShareIcon");
            cellDrawSide.insns = new short[]{
                    0x001a, (short) sShare,
                    0x005c, (short) fD9,
                    0x0059, (short) fL9,
                    0x0059, (short) fM9,
                    0x0059, (short) fM9,
                    0x000e
            };
            cellSetVis.insns = new short[]{0x0052, (short) fM9, 0x000e};
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        ctx.addClass(ClassNames.TLRPC_MESSAGE_MEDIA, msgMediaDesc);

        TranslateResolver.resolveTranslateController(ctx, scanner, baseCtrlDesc, moDesc, null);
        ChatCellResolver.resolveChatMessageCell(ctx, scanner, null, moDesc, null);

        assertEquals("v", ctx.methodMap.get("TranslateController#isTranslatable"));
        assertEquals("m", ctx.methodMap.get("TranslateController#getDialogTranslateTo"));
        assertEquals("I1", ctx.methodMap.get("ChatMessageCell#drawSideButton"));
        assertEquals("d9", ctx.fieldMap.get("ChatMessageCell#sideButtonVisible"));
        assertEquals("l9", ctx.fieldMap.get("ChatMessageCell#sideStartX"));
        assertEquals("m9", ctx.fieldMap.get("ChatMessageCell#sideStartY"));
        assertNull(ctx.methodMap.get("ChatMessageCell#getSideButtonStartX"));
        assertNull(ctx.methodMap.get("ChatMessageCell#getSideButtonStartY"));
        assertFalse(ctx.missedSymbols.contains("M:ChatMessageCell#getSideButtonStartX"));
        assertFalse(ctx.missedSymbols.contains("M:ChatMessageCell#getSideButtonStartY"));

        // Also test widget instanceof + "voiceTranscriptionOpen" fallback without getMedia
        TinyDexFixture wFix = new TinyDexFixture();
        wFix.addClass(baseCtrlDesc, "Ljava/lang/Object;", 0x0001);
        wFix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
        wFix.addType(widgetDesc);
        ClassSpec wTc = wFix.addClass(tcDesc, baseCtrlDesc, 0x0001);
        wFix.addString("translating_dialog_languages2");
        wFix.addString("voiceTranscriptionOpen");
        MethodSpec wIsTr = new MethodSpec(tcDesc, "k", new ProtoSpec("Z", moDesc), 0x0009, null, 3, 1);
        wTc.methods.add(wIsTr);
        wFix.delayedCode.add(() -> {
            int sTc = wFix.strIdx.get("translating_dialog_languages2");
            int sVoice = wFix.strIdx.get("voiceTranscriptionOpen");
            int tWidget = wFix.typeIdx.get(widgetDesc);
            wIsTr.insns = new short[]{
                    0x001a, (short) sTc,
                    0x001a, (short) sVoice,
                    0x0020, (short) tWidget,
                    0x0012, 0x000f
            };
        });
        DexScanner wScanner = wFix.buildAndOpen();
        MappingContext wCtx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        TranslateResolver.resolveTranslateController(wCtx, wScanner, baseCtrlDesc, moDesc, null);
        assertEquals("k", wCtx.methodMap.get("TranslateController#isTranslatable"));
    }

    // -------------------------------------------------------------------------
    // 4. Unobfuscated exact-name verification
    // -------------------------------------------------------------------------

    @Test
    public void preservesExactNamesOnUnobfuscatedClasses() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseCtrlDesc = "Lorg/telegram/messenger/BaseController;";
        String tcDesc = "Lorg/telegram/messenger/TranslateController;";
        String ucDesc = "Lorg/telegram/messenger/UserConfig;";
        String msgDesc = "Lorg/telegram/tgnet/TLRPC$Message;";
        String tweDesc = "Lorg/telegram/tgnet/TLRPC$TL_textWithEntities;";
        String tlUserDesc = "Lorg/telegram/tgnet/TLRPC$User;";
        String moDesc = "Lorg/telegram/messenger/MessageObject;";
        String grpDesc = "Lorg/telegram/messenger/MessageObject$GroupedMessages;";
        String cellDesc = "Lorg/telegram/ui/Cells/ChatMessageCell;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/graphics/Canvas;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/util/ArrayList;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(baseCtrlDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(ucDesc, baseCtrlDesc, 0x0001);
        fix.addClass(tweDesc, "Ljava/lang/Object;", 0x0001);
        ClassSpec msgCls = fix.addClass(msgDesc, "Ljava/lang/Object;", 0x0001);
        msgCls.fields.add(new FieldSpec(msgDesc, "id", "I", 0x0001));
        msgCls.fields.add(new FieldSpec(msgDesc, "originalLanguage", "Ljava/lang/String;", 0x0001));
        msgCls.fields.add(new FieldSpec(msgDesc, "translatedToLanguage", "Ljava/lang/String;", 0x0001));
        msgCls.fields.add(new FieldSpec(msgDesc, "translatedText", tweDesc, 0x0001));
        fix.addClass(tlUserDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(grpDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec tc = fix.addClass(tcDesc, baseCtrlDesc, 0x0001);
        fix.addString("translating_dialog_languages2");
        MethodSpec mDlg = new MethodSpec(tcDesc, "isTranslatingDialog", new ProtoSpec("Z", "J"), 0x0001, null, 3, 2);
        tc.methods.add(mDlg);
        tc.methods.add(new MethodSpec(tcDesc, "isTranslateDialogHidden", new ProtoSpec("Z", "J"), 0x0001,
                new short[]{0x0012, 0x000f}, 3, 2));
        tc.methods.add(new MethodSpec(tcDesc, "isTranslating", new ProtoSpec("Z", moDesc), 0x0001,
                new short[]{0x0012, 0x000f}, 2, 2));
        tc.methods.add(new MethodSpec(tcDesc, "isTranslatable", new ProtoSpec("Z", moDesc), 0x0009,
                new short[]{0x0012, 0x000f}, 2, 1));
        tc.methods.add(new MethodSpec(tcDesc, "getDialogTranslateTo", new ProtoSpec("Ljava/lang/String;", "J"), 0x0001,
                new short[]{0x0012, 0x0011}, 3, 2));

        ClassSpec mo = fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
        mo.fields.add(new FieldSpec(moDesc, "translated", "Z", 0x0001));
        mo.methods.add(new MethodSpec(moDesc, "updateTranslation", new ProtoSpec("Z", "Z"), 0x0001,
                new short[]{0x0012, 0x000f}, 2, 2));
        mo.methods.add(new MethodSpec(moDesc, "applyNewText", new ProtoSpec("V", "Ljava/lang/CharSequence;"), 0x0001,
                new short[]{0x000e}, 2, 2));
        mo.methods.add(new MethodSpec(moDesc, "generateLayout", new ProtoSpec("V", tlUserDesc), 0x0001,
                new short[]{0x000e}, 2, 2));
        mo.methods.add(new MethodSpec(moDesc, "isOutOwner", new ProtoSpec("Z"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1));

        ClassSpec cell = fix.addClass(cellDesc, "Landroid/view/ViewGroup;", 0x0001);
        cell.fields.add(new FieldSpec(cellDesc, "sideButtonVisible", "Z", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "sideStartX", "F", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "sideStartY", "F", 0x0001));
        for (int i = 0; i < 305; i++) cell.fields.add(new FieldSpec(cellDesc, "f" + i, "I", 0x0001));
        cell.methods.add(new MethodSpec(cellDesc, "setMessageObject",
                new ProtoSpec("V", moDesc, grpDesc, "Z", "Z", "Z", "Z"), 0x0001,
                new short[]{0x000e}, 7, 7));
        cell.methods.add(new MethodSpec(cellDesc, "drawMessageText",
                new ProtoSpec("V", "F", "F", "Landroid/graphics/Canvas;", "Ljava/util/ArrayList;",
                        "F", "Z", "F", "Z", "Z", "Z", "Z"), 0x0001,
                new short[]{0x000e}, 12, 12));
        cell.methods.add(new MethodSpec(cellDesc, "drawSideButton",
                new ProtoSpec("V", "Landroid/graphics/Canvas;", "Z"), 0x0001,
                new short[]{0x000e}, 3, 3));
        cell.methods.add(new MethodSpec(cellDesc, "getSideButtonStartX", new ProtoSpec("F"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1));
        cell.methods.add(new MethodSpec(cellDesc, "getSideButtonStartY", new ProtoSpec("F"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1));
        cell.methods.add(new MethodSpec(cellDesc, "getBackgroundDrawableLeft", new ProtoSpec("I"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1));
        cell.methods.add(new MethodSpec(cellDesc, "getBackgroundDrawableTop", new ProtoSpec("I"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1));
        cell.methods.add(new MethodSpec(cellDesc, "getBackgroundDrawableRight", new ProtoSpec("I"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1));
        cell.methods.add(new MethodSpec(cellDesc, "getBackgroundDrawableBottom", new ProtoSpec("I"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1));
        for (int i = 0; i < 200; i++) {
            cell.methods.add(new MethodSpec(cellDesc, "m" + i, new ProtoSpec("V"), 0x0001,
                    new short[]{0x000e}, 1, 1));
        }

        fix.delayedCode.add(() -> {
            int sTc = fix.strIdx.get("translating_dialog_languages2");
            mDlg.insns = new short[]{0x001a, (short) sTc, 0x0012, 0x000f};
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        TranslateResolver.resolveTranslateController(ctx, scanner, baseCtrlDesc, moDesc, ucDesc);
        MessageObjectResolver.resolveMessageObject(ctx, scanner, moDesc);
        MessageObjectResolver.resolveTgnetDependentMembers(ctx, scanner, moDesc);
        ChatCellResolver.resolveChatMessageCell(ctx, scanner, null, moDesc, null);

        assertEquals("isTranslatingDialog", ctx.methodMap.get("TranslateController#isTranslatingDialog"));
        assertEquals("isTranslateDialogHidden", ctx.methodMap.get("TranslateController#isTranslateDialogHidden"));
        assertEquals("isTranslating", ctx.methodMap.get("TranslateController#isTranslating"));
        assertEquals("isTranslatable", ctx.methodMap.get("TranslateController#isTranslatable"));
        assertEquals("getDialogTranslateTo", ctx.methodMap.get("TranslateController#getDialogTranslateTo"));
        assertEquals("updateTranslation", ctx.methodMap.get("MessageObject#updateTranslation"));
        assertEquals("translated", ctx.fieldMap.get("MessageObject#translated"));
        assertEquals("originalLanguage", ctx.fieldMap.get("TLRPC$Message#originalLanguage"));
        assertEquals("translatedToLanguage", ctx.fieldMap.get("TLRPC$Message#translatedToLanguage"));
        assertEquals("translatedText", ctx.fieldMap.get("TLRPC$Message#translatedText"));
        assertEquals("applyNewText", ctx.methodMap.get("MessageObject#applyNewText"));
        assertEquals("generateLayout", ctx.methodMap.get("MessageObject#generateLayout"));
        assertEquals("isOutOwner", ctx.methodMap.get("MessageObject#isOutOwner"));
        assertEquals("setMessageObject", ctx.methodMap.get("ChatMessageCell#setMessageObject"));
        assertEquals("drawMessageText", ctx.methodMap.get("ChatMessageCell#drawMessageText"));
        assertEquals("drawSideButton", ctx.methodMap.get("ChatMessageCell#drawSideButton"));
        assertEquals("sideButtonVisible", ctx.fieldMap.get("ChatMessageCell#sideButtonVisible"));
        assertEquals("sideStartX", ctx.fieldMap.get("ChatMessageCell#sideStartX"));
        assertEquals("sideStartY", ctx.fieldMap.get("ChatMessageCell#sideStartY"));
        assertEquals("getSideButtonStartX", ctx.methodMap.get("ChatMessageCell#getSideButtonStartX"));
        assertEquals("getSideButtonStartY", ctx.methodMap.get("ChatMessageCell#getSideButtonStartY"));
        assertEquals("getBackgroundDrawableLeft", ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableLeft"));
        assertEquals("getBackgroundDrawableTop", ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableTop"));
        assertEquals("getBackgroundDrawableRight", ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableRight"));
        assertEquals("getBackgroundDrawableBottom", ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableBottom"));
    }

    // -------------------------------------------------------------------------
    // 5. Real-APK integration verification across all 8 APKs (0 skips when unconfigured)
    // -------------------------------------------------------------------------

    @Test
    public void verifiesAllEightRealApksWhenConfigured() throws Exception {
        String propDir = System.getProperty("televip.realApksDir");
        String envDir = System.getenv("TELEVIP_REAL_APKS_DIR");
        String dir = (propDir != null && !propDir.trim().isEmpty())
                ? propDir.trim()
                : (envDir != null && !envDir.trim().isEmpty() ? envDir.trim() : null);

        String[][] specs = {
                {"org.telegram.messenger.apk", "TELEVIP_TG_1346_APK",
                        "B", "A", "y", "m",
                        "h6", "L2", "k", "n0", "P3",
                        "w3", "e1", "w1", "U8", "f9", "g9", "getSideButtonStartX", "getSideButtonStartY",
                        "getBackgroundDrawableLeft", "getBackgroundDrawableTop",
                        "getBackgroundDrawableRight", "getBackgroundDrawableBottom",
                        "translatedText", "translatedToLanguage", "originalLanguage", "z"},
                {"com.iMe.android.apk", "TELEVIP_IME_APK",
                        "C", "B", "z", "m",
                        "y6", "h3", "l", "s0", "Y3",
                        "U4", "B1", "V1", "sideButtonVisible", "sideStartX", "sideStartY",
                        "getSideButtonStartX", "getSideButtonStartY",
                        "getBackgroundDrawableLeft", "getBackgroundDrawableTop",
                        "getBackgroundDrawableRight", "getBackgroundDrawableBottom",
                        "J0", "I0", "H0", "A"},
                {"xyz.nextalone.nagram.apk", "TELEVIP_NAGRAM_APK",
                        "B", "A", "y", "m",
                        "e6", "B2", "k", "n0", "N3",
                        "w3", "d1", "v1", "N8", "V8", "W8", "getSideButtonStartX", "getSideButtonStartY",
                        "getBackgroundDrawableLeft", "getBackgroundDrawableTop",
                        "getBackgroundDrawableRight", "getBackgroundDrawableBottom",
                        "translatedText", "translatedToLanguage", "originalLanguage", "z"},
                {"tw.nekomimi.nekogram.apk", "TELEVIP_NEKOGRAM_APK",
                        "y", "x", "v", "m",
                        "g6", "L2", "k", "n0", "N3",
                        "e5", "p1", "I1", "d9", "l9", "m9", null, null,
                        "g2", "i2", "h2", "f2",
                        "I0", "H0", "G0", "w"},
                {"uz.unnarsx.cherrygram.apk", "TELEVIP_CHERRYGRAM_APK",
                        "\u2d2d", "\u0780", "\u3182", "\u39e6",
                        "\u0f43", "translated", "\u1a27", "\u1768", "\u11da",
                        "\u20b4", "\u39ec", "\u029b", "sideButtonVisible", "sideStartX", "sideStartY",
                        "getSideButtonStartX", "getSideButtonStartY",
                        "getBackgroundDrawableLeft", "getBackgroundDrawableTop",
                        "getBackgroundDrawableRight", "getBackgroundDrawableBottom",
                        "translatedText", "translatedToLanguage", "originalLanguage", "\u166f"},
                {"org.telegram.plus.apk", "TELEVIP_PLUS_APK",
                        "B", "A", "y", "m",
                        "p6", "N2", "k", "n0", "U3",
                        "y3", "e1", "w1", "p9", "y9", "z9", "getSideButtonStartX", "getSideButtonStartY",
                        "getBackgroundDrawableLeft", "getBackgroundDrawableTop",
                        "getBackgroundDrawableRight", "getBackgroundDrawableBottom",
                        "translatedText", "translatedToLanguage", "originalLanguage", "z"},
                {"com.exteragram.messenger.apk", "TELEVIP_EXTERAGRAM_APK",
                        "isTranslatingDialog", "isTranslating", "isTranslatable", "getDialogTranslateTo",
                        "updateTranslation", "translated", "applyNewText", "generateLayout", "isOutOwner",
                        "setMessageObject", "drawMessageText", "drawSideButton",
                        "sideButtonVisible", "sideStartX", "sideStartY",
                        "getSideButtonStartX", "getSideButtonStartY",
                        "getBackgroundDrawableLeft", "getBackgroundDrawableTop",
                        "getBackgroundDrawableRight", "getBackgroundDrawableBottom",
                        "translatedText", "translatedToLanguage", "originalLanguage", "isTranslateDialogHidden"},
                {"ir.ilmili.telegraph.apk", "TELEVIP_TELEGRAPH_APK",
                        "z", "y", "w", "l",
                        "updateTranslation", "translated", "applyNewText", "generateLayout", "isOutOwner",
                        "G3", "k1", "C1", "x8", "I8", "J8", "getSideButtonStartX", "getSideButtonStartY",
                        "getBackgroundDrawableLeft", "getBackgroundDrawableTop",
                        "getBackgroundDrawableRight", "getBackgroundDrawableBottom",
                        "translatedText", "translatedToLanguage", "originalLanguage", "x"}
        };

        int verifiedCount = 0;
        for (String[] sp : specs) {
            File apk = dir != null ? new File(dir, sp[0]) : null;
            if ((apk == null || !apk.isFile())) {
                String envApk = System.getenv(sp[1]);
                if (envApk != null && !envApk.trim().isEmpty()) {
                    apk = new File(envApk.trim());
                }
            }
            if (apk == null || !apk.isFile()) {
                continue;
            }
            verifiedCount++;
            MappingContext ctx = new MappingContext(
                    new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
            DexScanner scanner = new DexScanner(apk.getAbsolutePath());
            MappingPipeline.resolveAll(ctx, scanner, InlineBubbleTranslateMappingTest.class.getClassLoader());

            assertEquals(sp[0] + " TranslateController#isTranslatingDialog", sp[2],
                    ctx.methodMap.get("TranslateController#isTranslatingDialog"));
            assertEquals(sp[0] + " TranslateController#isTranslating", sp[3],
                    ctx.methodMap.get("TranslateController#isTranslating"));
            assertEquals(sp[0] + " TranslateController#isTranslatable", sp[4],
                    ctx.methodMap.get("TranslateController#isTranslatable"));
            assertEquals(sp[0] + " TranslateController#getDialogTranslateTo", sp[5],
                    ctx.methodMap.get("TranslateController#getDialogTranslateTo"));

            assertEquals(sp[0] + " MessageObject#updateTranslation", sp[6],
                    ctx.methodMap.get("MessageObject#updateTranslation"));
            assertEquals(sp[0] + " MessageObject#translated", sp[7],
                    ctx.fieldMap.get("MessageObject#translated"));
            assertEquals(sp[0] + " MessageObject#applyNewText", sp[8],
                    ctx.methodMap.get("MessageObject#applyNewText"));
            assertEquals(sp[0] + " MessageObject#generateLayout", sp[9],
                    ctx.methodMap.get("MessageObject#generateLayout"));
            assertEquals(sp[0] + " MessageObject#isOutOwner", sp[10],
                    ctx.methodMap.get("MessageObject#isOutOwner"));

            assertEquals(sp[0] + " ChatMessageCell#setMessageObject", sp[11],
                    ctx.methodMap.get("ChatMessageCell#setMessageObject"));
            assertEquals(sp[0] + " ChatMessageCell#drawMessageText", sp[12],
                    ctx.methodMap.get("ChatMessageCell#drawMessageText"));
            assertEquals(sp[0] + " ChatMessageCell#drawSideButton", sp[13],
                    ctx.methodMap.get("ChatMessageCell#drawSideButton"));
            assertEquals(sp[0] + " ChatMessageCell#sideButtonVisible", sp[14],
                    ctx.fieldMap.get("ChatMessageCell#sideButtonVisible"));
            assertEquals(sp[0] + " ChatMessageCell#sideStartX", sp[15],
                    ctx.fieldMap.get("ChatMessageCell#sideStartX"));
            assertEquals(sp[0] + " ChatMessageCell#sideStartY", sp[16],
                    ctx.fieldMap.get("ChatMessageCell#sideStartY"));
            assertEquals(sp[0] + " ChatMessageCell#getSideButtonStartX", sp[17],
                    ctx.methodMap.get("ChatMessageCell#getSideButtonStartX"));
            assertEquals(sp[0] + " ChatMessageCell#getSideButtonStartY", sp[18],
                    ctx.methodMap.get("ChatMessageCell#getSideButtonStartY"));
            assertEquals(sp[0] + " ChatMessageCell#getBackgroundDrawableLeft", sp[19],
                    ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableLeft"));
            assertEquals(sp[0] + " ChatMessageCell#getBackgroundDrawableTop", sp[20],
                    ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableTop"));
            assertEquals(sp[0] + " ChatMessageCell#getBackgroundDrawableRight", sp[21],
                    ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableRight"));
            assertEquals(sp[0] + " ChatMessageCell#getBackgroundDrawableBottom", sp[22],
                    ctx.methodMap.get("ChatMessageCell#getBackgroundDrawableBottom"));
            assertEquals(sp[0] + " TLRPC$Message#translatedText", sp[23],
                    ctx.fieldMap.get("TLRPC$Message#translatedText"));
            assertEquals(sp[0] + " TLRPC$Message#translatedToLanguage", sp[24],
                    ctx.fieldMap.get("TLRPC$Message#translatedToLanguage"));
            assertEquals(sp[0] + " TLRPC$Message#originalLanguage", sp[25],
                    ctx.fieldMap.get("TLRPC$Message#originalLanguage"));
            assertEquals(sp[0] + " TranslateController#isTranslateDialogHidden", sp[26],
                    ctx.methodMap.get("TranslateController#isTranslateDialogHidden"));
        }

        if (dir != null) {
            assertEquals("Expected all 8 real APKs in " + dir, 8, verifiedCount);
        }
    }
}
