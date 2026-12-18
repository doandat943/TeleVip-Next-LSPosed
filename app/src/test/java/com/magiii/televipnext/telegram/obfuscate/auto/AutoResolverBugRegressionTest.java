package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;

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
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ControllersResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ChatActivityResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.MessageObjectResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.ClientNativeSettingsResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.HiddenChatsResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.LoginAuthResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.VoiceTranscribeResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetConstructorResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetCoreResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.ChatCellResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.LiquidGlassResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiCoreResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiMainTabsResolver;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;
import java.util.LinkedHashMap;

public class AutoResolverBugRegressionTest {

    // -------------------------------------------------------------------------
    // Local minimal DEX-035 fixture builder (pure JVM, zero external APK needed)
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
        final List<String> interfaces = new ArrayList<>();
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

        final List<Runnable> delayedCode = new ArrayList<>();

        DexScanner buildAndOpen(List<MethodSpec> concreteMethods, List<short[]> resolvedInsns) throws Exception {
            byte[] dex = buildDex(concreteMethods, resolvedInsns);
            File tmp = File.createTempFile("televip_regression_", ".zip");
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

            // Add shorties & type descriptors into string table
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

            // Resolve delayed instruction arrays now that string/field indices exist
            for (Runnable r : delayedCode) r.run();
            Map<MethodSpec, short[]> insnsByMethod = new HashMap<>();
            for (int i = 0; i < concreteMethods.size(); i++) {
                insnsByMethod.put(concreteMethods.get(i), resolvedInsns.get(i));
            }

            // Lay out DEX sections
            int headerSz = 0x70;
            int stringIdsOff = headerSz;
            int typeIdsOff = stringIdsOff + sortedStrings.size() * 4;
            int protoIdsOff = typeIdsOff + sortedTypes.size() * 4;
            int fieldIdsOff = protoIdsOff + uniqProtos.size() * 12;
            int methIdsOff = fieldIdsOff + allFields.size() * 8;
            int classDefsOff = methIdsOff + allMethods.size() * 8;
            int dataOff = classDefsOff + classes.size() * 32;

            ByteArrayOutputStream data = new ByteArrayOutputStream();

            // TypeLists for protos with params (4-byte aligned at dataOff)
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

            // TypeLists for class interfaces (4-byte aligned at dataOff)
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

            // String data items
            int[] stringDataOffs = new int[sortedStrings.size()];
            for (int i = 0; i < sortedStrings.size(); i++) {
                stringDataOffs[i] = dataOff + data.size();
                byte[] utf = sortedStrings.get(i).getBytes(StandardCharsets.UTF_8);
                writeUleb128(data, sortedStrings.get(i).length());
                data.write(utf, 0, utf.length);
                data.write(0);
            }

            // Code items (4-byte aligned)
            Map<MethodSpec, Integer> codeOffs = new HashMap<>();
            for (ClassSpec c : classes) {
                for (MethodSpec m : c.methods) {
                    short[] code = insnsByMethod.getOrDefault(m, m.insns);
                    if (code == null) continue;
                    align4(data, dataOff);
                    codeOffs.put(m, dataOff + data.size());
                    writeShortLE(data, m.registers);
                    writeShortLE(data, m.ins);
                    writeShortLE(data, 0); // outs
                    writeShortLE(data, 0); // tries
                    writeIntLE(data, 0);   // debug_info_off
                    writeIntLE(data, code.length);
                    for (short s : code) {
                        writeShortLE(data, s & 0xFFFF);
                    }
                }
            }

            // class_data_items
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
            writeIntLE(data, 1); // minimal valid map count (unused by DexScanner)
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

    private static short[] insnsConstStrings(int[] strIndices) {
        short[] out = new short[strIndices.length * 2 + 1];
        for (int i = 0; i < strIndices.length; i++) {
            out[i * 2] = 0x001a; // const-string v0
            out[i * 2 + 1] = (short) strIndices[i];
        }
        out[out.length - 1] = 0x000e; // return-void
        return out;
    }

    private static short[] bigNopBody(int nops) {
        short[] out = new short[nops + 1];
        out[nops] = 0x000e;
        return out;
    }

    @Test
    public void resolveMarkMessagesAsDeletedMaxIdRejectsMarkReactionsAsReadAndAcceptsDelete() throws Exception {
        // Case 1: Only nb7.T1(JIZZ)V exists (markReactionsAsRead using unread_reactions & unread_poll_votes)
        TinyDexFixture reactionsOnly = new TinyDexFixture();
        String sReact = reactionsOnly.addString("unread_reactions");
        String sVotes = reactionsOnly.addString("unread_poll_votes");
        ClassSpec nb7 = reactionsOnly.addClass("Lnb7;", "Ljava/lang/Object;", 0x0001);
        MethodSpec t1 = new MethodSpec("Lnb7;", "T1", new ProtoSpec("V", "J", "I", "Z", "Z"), 0x0011, null, 7, 6);
        nb7.methods.add(t1);
        List<MethodSpec> mList1 = new ArrayList<>();
        List<short[]> code1 = new ArrayList<>();
        reactionsOnly.delayedCode.add(() -> {
            mList1.add(t1);
            code1.add(insnsConstStrings(new int[]{reactionsOnly.strIdx.get(sReact), reactionsOnly.strIdx.get(sVotes)}));
        });
        DexScanner scanner1 = reactionsOnly.buildAndOpen(mList1, code1);
        assertNull("Must reject markReactionsAsRead(JIZZ) even when it is the sole (JIZZ) method",
                ControllersResolver.resolveMarkMessagesAsDeletedMaxId(scanner1, "Lnb7;"));

        // Case 2: Obfuscated (JIZZ)V with actual DELETE FROM messages_v2 evidence IS resolved
        TinyDexFixture withDelete = new TinyDexFixture();
        String dReact = withDelete.addString("unread_reactions");
        String dDelSql = withDelete.addString("DELETE FROM messages_v2 WHERE uid = ");
        ClassSpec ms = withDelete.addClass("Lnb8;", "Ljava/lang/Object;", 0x0001);
        MethodSpec reactM = new MethodSpec("Lnb8;", "T1", new ProtoSpec("V", "J", "I", "Z", "Z"), 0x0011, null, 7, 6);
        MethodSpec delM = new MethodSpec("Lnb8;", "z0", new ProtoSpec("V", "J", "I", "Z", "Z"), 0x0001, null, 7, 6);
        ms.methods.add(reactM);
        ms.methods.add(delM);
        List<MethodSpec> mList2 = new ArrayList<>();
        List<short[]> code2 = new ArrayList<>();
        withDelete.delayedCode.add(() -> {
            mList2.add(reactM);
            code2.add(insnsConstStrings(new int[]{withDelete.strIdx.get(dReact)}));
            mList2.add(delM);
            code2.add(insnsConstStrings(new int[]{withDelete.strIdx.get(dDelSql)}));
        });
        DexScanner scanner2 = withDelete.buildAndOpen(mList2, code2);
        assertEquals("z0",
                ControllersResolver.resolveMarkMessagesAsDeletedMaxId(scanner2, "Lnb8;"));

        // Case 3: Unobfuscated markMessagesAsDeleted(JIZZ) returns directly
        TinyDexFixture unobf = new TinyDexFixture();
        ClassSpec rawMs = unobf.addClass("Lorg/telegram/messenger/MessagesStorage;", "Ljava/lang/Object;", 0x0001);
        MethodSpec rawM = new MethodSpec(
                "Lorg/telegram/messenger/MessagesStorage;", "markMessagesAsDeleted",
                new ProtoSpec("Ljava/util/ArrayList;", "J", "I", "Z", "Z"), 0x0001, new short[]{0x0012, 0x0011}, 7, 6);
        rawMs.methods.add(rawM);
        DexScanner scanner3 = unobf.buildAndOpen(Collections.singletonList(rawM), Collections.singletonList(rawM.insns));
        assertEquals("markMessagesAsDeleted",
                ControllersResolver.resolveMarkMessagesAsDeletedMaxId(
                        scanner3, "Lorg/telegram/messenger/MessagesStorage;"));
    }

    @Test
    public void resolveChatMessageCellDelegateSkipsAbstractInterfaceAndFindsConcreteImpl() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String chatActDesc = "Lorg/telegram/ui/ChatActivity;";
        String cellDesc = "Lorg/telegram/ui/Cells/ChatMessageCell;";
        String ifaceDesc = "Lorg/telegram/ui/Cells/l1;";
        String concreteDesc = "Lorg/telegram/ui/ChatActivity$DelegateImpl;";

        fix.addClass(chatActDesc, "Ljava/lang/Object;", 0x0001);

        // Interface on ChatMessageCell (abstract method -> codeOff == 0!)
        ClassSpec iface = fix.addClass(ifaceDesc, "Ljava/lang/Object;", 0x0601);
        iface.methods.add(new MethodSpec(
                ifaceDesc, "didPressImage", new ProtoSpec("V", cellDesc, "F", "F", "Z"), 0x0401, null, 0, 0));

        ClassSpec cell = fix.addClass(cellDesc, "Landroid/view/View;", 0x0001);
        cell.fields.add(new FieldSpec(cellDesc, "delegate", ifaceDesc, 0x0001));

        // Concrete inner class holding this$0 -> ChatActivity and concrete didPressImage (>500 insns)
        ClassSpec concrete = fix.addClass(concreteDesc, "Ljava/lang/Object;", 0x0001);
        concrete.fields.add(new FieldSpec(concreteDesc, "this$0", chatActDesc, 0x0010));
        MethodSpec implMethod = new MethodSpec(
                concreteDesc, "didPressImage", new ProtoSpec("V", cellDesc, "F", "F", "Z"),
                0x0001, bigNopBody(520), 6, 5);
        concrete.methods.add(implMethod);

        DexScanner scanner = fix.buildAndOpen(
                Collections.singletonList(implMethod), Collections.singletonList(implMethod.insns));
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ChatCellResolver.resolveChatMessageCellDelegate(ctx, scanner, chatActDesc, cellDesc);

        assertEquals("org.telegram.ui.ChatActivity$DelegateImpl",
                ctx.classMap.get(ClassNames.CHAT_MESSAGE_CELL_DELEGATE));
        assertFalse(ctx.classMap.containsValue("org.telegram.ui.Cells.l1"));
        assertEquals("didPressImage", ctx.methodMap.get("ChatActivity$ChatMessageCellDelegate#didPressImage"));
    }

    @Test
    public void resolveTgnetResolvesFolderOrderConstructorsAndWireOrderedSendPeer() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String tlObj = "Lorg/telegram/tgnet/TLObject;";
        String outStream = "Lorg/telegram/tgnet/OutputSerializedData;";
        String inputPeer = "Lorg/telegram/tgnet/InputPeerBase;";
        fix.addClass(tlObj, "Ljava/lang/Object;", 0x0401);
        fix.addClass(inputPeer, tlObj, 0x0401);
        fix.extraTypes.add(outStream);

        // 1. TL_messages_sendMessage with send_as ('a') declared BEFORE peer ('b'),
        //    but serializeToStream reads 'b' (peer) before 'a' (send_as).
        String sendMsgDesc = "Lorg/telegram/tgnet/a1;";
        ClassSpec sendMsg = fix.addClass(sendMsgDesc, tlObj, 0x0001);
        sendMsg.fields.add(new FieldSpec(sendMsgDesc, "a", inputPeer, 0x0001)); // send_as declared first!
        sendMsg.fields.add(new FieldSpec(sendMsgDesc, "b", inputPeer, 0x0001)); // real peer declared second!
        MethodSpec sendSer = new MethodSpec(sendMsgDesc, "a", new ProtoSpec("V", outStream), 0x0001, null, 3, 2);
        sendMsg.methods.add(sendSer);

        // 2. Folder order TL classes (Nekogram / R8 style)
        String getFiltersDesc = "Lorg/telegram/tgnet/f1;";
        ClassSpec getFilters = fix.addClass(getFiltersDesc, tlObj, 0x0001);
        MethodSpec gfSer = new MethodSpec(getFiltersDesc, "a", new ProtoSpec("V", outStream), 0x0001, null, 2, 2);
        getFilters.methods.add(gfSer);

        String updOrderDesc = "Lorg/telegram/tgnet/f2;";
        ClassSpec updOrder = fix.addClass(updOrderDesc, tlObj, 0x0001);
        updOrder.fields.add(new FieldSpec(updOrderDesc, "v", "Ljava/util/ArrayList;", 0x0001));
        MethodSpec uoSer = new MethodSpec(updOrderDesc, "a", new ProtoSpec("V", outStream), 0x0001, null, 2, 2);
        updOrder.methods.add(uoSer);

        String respFiltersDesc = "Lorg/telegram/tgnet/f3;";
        ClassSpec respFilters = fix.addClass(respFiltersDesc, tlObj, 0x0001);
        respFilters.fields.add(new FieldSpec(respFiltersDesc, "w", "Ljava/util/ArrayList;", 0x0001));
        MethodSpec rfSer = new MethodSpec(respFiltersDesc, "a", new ProtoSpec("V", outStream), 0x0001, null, 2, 2);
        respFilters.methods.add(rfSer);

        String defFilterDesc = "Lorg/telegram/tgnet/f4;";
        ClassSpec defFilter = fix.addClass(defFilterDesc, tlObj, 0x0001);
        MethodSpec dfSer = new MethodSpec(defFilterDesc, "a", new ProtoSpec("V", outStream), 0x0001, null, 2, 2);
        defFilter.methods.add(dfSer);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            int fSendAs = fix.fieldIdx.get(sendMsgDesc + "#a:" + inputPeer);
            int fPeer = fix.fieldIdx.get(sendMsgDesc + "#b:" + inputPeer);
            // const v0, 0xfef48f62; iget-object v0, v1, b (peer); iget-object v0, v1, a (send_as); return-void
            mList.add(sendSer);
            cList.add(new short[]{
                    0x0014, (short) (0xfef48f62 & 0xFFFF), (short) ((0xfef48f62 >>> 16) & 0xFFFF),
                    0x1054, (short) fPeer,
                    0x1054, (short) fSendAs,
                    0x000e
            });

            mList.add(gfSer);
            cList.add(constIntMethod(0xefd48c89));
            mList.add(uoSer);
            cList.add(constIntMethod(0xc563c1e4));
            mList.add(rfSer);
            cList.add(constIntMethod(0x2ad93719));
            mList.add(dfSer);
            cList.add(constIntMethod(0x363293ae));
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass("org.telegram.tgnet.TLRPC$InputPeer", inputPeer);

        TgnetConstructorResolver.resolveObfuscatedTgnetConstructors(ctx, scanner, tlObj);

        assertEquals("org.telegram.tgnet.f1", ctx.classMap.get(ClassNames.TL_MESSAGES_GET_DIALOG_FILTERS));
        assertEquals("org.telegram.tgnet.f2", ctx.classMap.get(ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTERS_ORDER));
        assertEquals("org.telegram.tgnet.f3", ctx.classMap.get(ClassNames.TL_MESSAGES_DIALOG_FILTERS));
        assertEquals("org.telegram.tgnet.f4", ctx.classMap.get(ClassNames.TL_DIALOG_FILTER_DEFAULT));
        assertEquals("v", ctx.fieldMap.get("TLRPC$TL_messages_updateDialogFiltersOrder#order"));
        assertEquals("w", ctx.fieldMap.get("TLRPC$TL_messages_dialogFilters#filters"));

        // Must pick 'b' (serialized first = peer), NOT 'a' (declared first = send_as)!
        assertEquals("b", ctx.fieldMap.get("TLRPC$TL_messages_sendMessage#peer"));
    }

    private static short[] constIntMethod(int val) {
        return new short[]{0x0014, (short) (val & 0xFFFF), (short) ((val >>> 16) & 0xFFFF), 0x000e};
    }

    @Test
    public void resolveChatActivityThemeDelegateResolvesR8FieldsAndMethods() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String chatActDesc = "Lvr1;";
        String tdDesc = "Ltr1;";
        String wpDesc = "Lorg/telegram/tgnet/TLRPC$WallPaper;";
        String emojiThemesDesc = "Lnu3;";
        String drawableDesc = "Landroid/graphics/drawable/Drawable;";
        String themeDesc = "Lorg/telegram/ui/ActionBar/Theme;";

        fix.addClass(wpDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(emojiThemesDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(drawableDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec themeCls = fix.addClass(themeDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec cachedWp = new MethodSpec(
                themeDesc, "s0", new ProtoSpec(drawableDesc), 0x0009, new short[]{0x0012, 0x0011}, 2, 0);
        themeCls.methods.add(cachedWp);

        ClassSpec ca = fix.addClass(chatActDesc, "Ljava/lang/Object;", 0x0001);
        ca.fields.add(new FieldSpec(chatActDesc, "Ba", tdDesc, 0x0001)); // parentThemeDelegate (read inside setBg)
        ca.fields.add(new FieldSpec(chatActDesc, "Da", tdDesc, 0x0001)); // themeDelegate (actual!)

        ClassSpec td = fix.addClass(tdDesc, "Ljava/lang/Object;", 0x0001);
        td.fields.add(new FieldSpec(tdDesc, "G", chatActDesc, 0x0010));
        td.fields.add(new FieldSpec(tdDesc, "f", emojiThemesDesc, 0x0001));
        td.fields.add(new FieldSpec(tdDesc, "g", wpDesc, 0x0001));
        td.fields.add(new FieldSpec(tdDesc, "h", drawableDesc, 0x0001));

        MethodSpec getM = new MethodSpec(tdDesc, "m", new ProtoSpec(drawableDesc), 0x0001, null, 2, 1);
        MethodSpec setBgM = new MethodSpec(tdDesc, "p", new ProtoSpec("V", drawableDesc), 0x0001, null, 3, 2);
        MethodSpec loadM = new MethodSpec(tdDesc, "s", new ProtoSpec("V", emojiThemesDesc, wpDesc, "Z"), 0x0001, null, 4, 4);
        MethodSpec reloadM = new MethodSpec(tdDesc, "t", new ProtoSpec("V"), 0x0001, null, 2, 1);
        td.methods.add(getM);
        td.methods.add(setBgM);
        td.methods.add(loadM);
        td.methods.add(reloadM);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            int fThis = fix.fieldIdx.get(tdDesc + "#G:" + chatActDesc);
            int fParent = fix.fieldIdx.get(chatActDesc + "#Ba:" + tdDesc);
            int mSetBgIdx = fix.methIdx.get(tdDesc + "#p" + TinyDexFixture.protoKey(setBgM.proto));
            int mCachedWpIdx = fix.methIdx.get(themeDesc + "#s0" + TinyDexFixture.protoKey(cachedWp.proto));

            mList.add(cachedWp);
            cList.add(cachedWp.insns);

            mList.add(getM);
            cList.add(new short[]{0x0012, 0x0011});

            // setBackgroundDrawable reads this$0.Ba (parentThemeDelegate)
            mList.add(setBgM);
            cList.add(new short[]{
                    0x1054, (short) fThis,
                    0x0054, (short) fParent,
                    0x000e
            });

            mList.add(loadM);
            cList.add(new short[]{0x000e});

            // reloadWallpaper calls Theme.s0() and this.p(drawable)
            mList.add(reloadM);
            cList.add(new short[]{
                    0x0071, (short) mCachedWpIdx, 0x0000,
                    0x000c,
                    0x106e, (short) mSetBgIdx, 0x0001,
                    0x000e
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addMethod("Theme", "getCachedWallpaper", "s0");

        ChatActivityResolver.resolveChatActivityThemeDelegate(ctx, scanner, chatActDesc);

        assertEquals("tr1", ctx.classMap.get(ClassNames.CHAT_ACTIVITY_THEME_DELEGATE));
        assertEquals("Da", ctx.fieldMap.get("ChatActivity#themeDelegate"));
        assertEquals("G", ctx.fieldMap.get("ChatActivity$ThemeDelegate#this$0"));
        assertEquals("h", ctx.fieldMap.get("ChatActivity$ThemeDelegate#currentWallpaper"));
        assertEquals("g", ctx.fieldMap.get("ChatActivity$ThemeDelegate#wallpaper"));
        assertEquals("f", ctx.fieldMap.get("ChatActivity$ThemeDelegate#currentTheme"));
        assertEquals("m", ctx.methodMap.get("ChatActivity$ThemeDelegate#getWallpaperDrawable"));
        assertEquals("p", ctx.methodMap.get("ChatActivity$ThemeDelegate#setBackgroundDrawable"));
        assertEquals("s", ctx.methodMap.get("ChatActivity$ThemeDelegate#loadWallpaper"));
        assertEquals("t", ctx.methodMap.get("ChatActivity$ThemeDelegate#reloadWallpaper"));
    }

    @Test
    public void resolveChatActivitySearchMethodsFindsObfuscatedR8Methods() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String chatActDesc = "Lvr1;";
        String userDesc = "Lorg/telegram/tgnet/TLRPC$User;";
        String chatDesc = "Lorg/telegram/tgnet/TLRPC$Chat;";

        fix.addClass(userDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(chatDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec ca = fix.addClass(chatActDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec openUser = new MethodSpec(chatActDesc, "Ca", new ProtoSpec("V", userDesc), 0x0001, null, 4, 2);
        MethodSpec openChat = new MethodSpec(chatActDesc, "Aa", new ProtoSpec("V", chatDesc), 0x0001, null, 2, 2);
        ca.methods.add(openUser);
        ca.methods.add(openChat);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(openUser);
            cList.add(new short[]{0x000e});
            mList.add(openChat);
            cList.add(new short[]{0x000e});
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ChatActivityResolver.resolveChatActivitySearchMethods(ctx, scanner, chatActDesc);

        assertEquals("Ca", ctx.methodMap.get("ChatActivity#openSearchWithUser"));
        assertEquals("Aa", ctx.methodMap.get("ChatActivity#openSearchWithChat"));
    }

    @Test
    public void dexScannerSkipsCorruptAndTruncatedDexEntries() throws Exception {
        TinyDexFixture validFix = new TinyDexFixture();
        ClassSpec sample = validFix.addClass("Lorg/valid/Sample;", "Ljava/lang/Object;", 0x0001);
        sample.fields.add(new FieldSpec("Lorg/valid/Sample;", "ok", "I", 0x0001));
        byte[] validDex = validFix.buildDex(new ArrayList<>(), new ArrayList<>());

        // Truncated header + forged oversized string table
        byte[] truncatedDex = new byte[40];
        byte[] forgedTableDex = new byte[120];
        System.arraycopy("dex\n035\0".getBytes(StandardCharsets.US_ASCII), 0, forgedTableDex, 0, 8);
        ByteBuffer.wrap(forgedTableDex).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(40, 0x12345678)
                .putInt(56, 0x7FFFFFFF) // stringIdsSize overflow
                .putInt(60, 112);

        File apk = File.createTempFile("corrupt_dex_test", ".apk");
        apk.deleteOnExit();
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(apk))) {
            zos.putNextEntry(new ZipEntry("classes.dex"));
            zos.write(truncatedDex);
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("classes2.dex"));
            zos.write(forgedTableDex);
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("classes3.dex"));
            zos.write(validDex);
            zos.closeEntry();
        }

        DexScanner scanner = new DexScanner(apk.getAbsolutePath());
        assertTrue("Valid classes3.dex should still be indexed after skipping corrupt DEX entries",
                MappingContext.hasClass(scanner, "Lorg/valid/Sample;"));
    }

    @Test
    public void serializeMapsToJsonRoundTripsWithClientObfuscationDataAndDetectsEmpty() {
        ClientObfuscationData empty = ClientObfuscationData.parse("{}");
        assertNotNull(empty);
        assertTrue(empty.isEmpty());

        Map<String, String> classMap = new LinkedHashMap<>();
        classMap.put(ClassNames.MESSAGE_OBJECT, "a.b");
        Map<String, String> fieldMap = new LinkedHashMap<>();
        fieldMap.put("TLRPC$Message#dialog_id", "x1");
        Map<String, String> methodMap = new LinkedHashMap<>();
        methodMap.put("MessageObject#getDialogId", "m1");
        methodMap.put("MessageObject#getDialogIdStatic", "m2");
        Map<String, String> tlDiscMap = new LinkedHashMap<>();
        tlDiscMap.put(ClassNames.TL_MESSAGES_SEND_MESSAGE, "f:123");

        String json = AutoMappingResolver.serializeMapsToJson(
                classMap, fieldMap, methodMap, tlDiscMap, new LinkedHashSet<>());
        ClientObfuscationData parsed = ClientObfuscationData.parse(json);
        assertNotNull(parsed);
        assertFalse(parsed.isEmpty());
        assertEquals("a.b", parsed.resolveClass(ClassNames.MESSAGE_OBJECT));
        assertEquals("x1", parsed.resolveField("TLRPC$Message", "dialog_id"));
        assertEquals("m1", parsed.resolveMethod("MessageObject", "getDialogId"));
        assertEquals("m2", parsed.resolveMethod("MessageObject", "getDialogIdStatic"));
    }

    @Test
    public void messageObjectAndTgnetCoreKeepInstanceAndStaticGetDialogIdDistinct() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String tlObjDesc = "Ltl0;";
        String msgDesc = "Lmsg0;";
        String moDesc = "Lmo0;";
        String nbbDesc = "Lnbb0;";

        fix.addClass(tlObjDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(nbbDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec msgCls = fix.addClass(msgDesc, tlObjDesc, 0x0001);
        msgCls.fields.add(new FieldSpec(msgDesc, "d", "J", 0x0001));
        for (int i = 0; i < 52; i++) {
            msgCls.fields.add(new FieldSpec(msgDesc, "f" + i, "I", 0x0001));
        }
        MethodSpec deser = new MethodSpec(msgDesc, "c", new ProtoSpec(msgDesc, nbbDesc, "I", "Z"), 0x0009, null, 4, 3);
        msgCls.methods.add(deser);

        ClassSpec moCls = fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
        moCls.fields.add(new FieldSpec(moDesc, "own", msgDesc, 0x0001));
        MethodSpec instGetDialogId = new MethodSpec(moDesc, "a", new ProtoSpec("J"), 0x0001, null, 2, 1);
        MethodSpec staticGetDialogId = new MethodSpec(moDesc, "b", new ProtoSpec("J", msgDesc), 0x0009, null, 4, 1);
        moCls.methods.add(instGetDialogId);
        moCls.methods.add(staticGetDialogId);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            int fDialogId = fix.fieldIdx.get(msgDesc + "#d:J");
            mList.add(deser);
            cList.add(new short[]{0x0012, 0x0011});
            mList.add(instGetDialogId);
            cList.add(new short[]{0x0012, 0x0011});
            // Static b(Lmsg0;)J writes msg.d and returns 0L
            mList.add(staticGetDialogId);
            cList.add(new short[]{
                    0x0012,
                    0x205c, (short) fDialogId, // iput-wide v0, v2, fDialogId
                    0x0016, 0x0000,            // const-wide/16 v0, 0
                    0x0010                     // return-wide v0
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.TL_OBJECT, tlObjDesc);

        MessageObjectResolver.resolveMessageObject(ctx, scanner, moDesc);
        assertEquals("a", ctx.methodMap.get("MessageObject#getDialogId"));

        // Must resolve TLRPC$Message#dialog_id and MessageObject#getDialogIdStatic WITHOUT overwriting MessageObject#getDialogId
        TgnetCoreResolver.resolveObfuscatedTgnetBase(ctx, scanner, moDesc, null);
        MessageObjectResolver.resolveTgnetDependentMembers(ctx, scanner, moDesc);

        assertEquals("a", ctx.methodMap.get("MessageObject#getDialogId"));
        assertEquals("b", ctx.methodMap.get("MessageObject#getDialogIdStatic"));
        assertEquals("d", ctx.fieldMap.get("TLRPC$Message#dialog_id"));
    }

    @Test
    public void uiMainTabsResolverIgnoresAndroidViewTouchOverrides() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseFrag = "Lorg/telegram/ui/ActionBar/BaseFragment;";
        String vpaDesc = "Lvpa0;";
        String mainTabsDesc = "Lorg/telegram/ui/MainTabsActivity;";
        String frameLayout = "Landroid/widget/FrameLayout;";
        String vpLayoutDesc = "Lvpl0;";
        String vpFixedDesc = "Lvpf0;";

        fix.addClass(baseFrag, "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass(frameLayout, "Landroid/view/ViewGroup;", 0x0001);

        ClassSpec vpFixed = fix.addClass(vpFixedDesc, frameLayout, 0x0001);
        MethodSpec onIntercept = new MethodSpec(vpFixedDesc, "onInterceptTouchEvent",
                new ProtoSpec("Z", "Landroid/view/MotionEvent;"), 0x0001,
                new short[]{0x0012, 0x000f}, 2, 2);
        MethodSpec onTouch = new MethodSpec(vpFixedDesc, "onTouchEvent",
                new ProtoSpec("Z", "Landroid/view/MotionEvent;"), 0x0001,
                new short[]{0x0012, 0x000f}, 2, 2);
        MethodSpec canBack = new MethodSpec(vpFixedDesc, "sb",
                new ProtoSpec("Z", "Landroid/view/MotionEvent;"), 0x0001,
                new short[]{0x0012, 0x000f}, 2, 2);
        MethodSpec canFwd = new MethodSpec(vpFixedDesc, "sf",
                new ProtoSpec("Z", "Landroid/view/MotionEvent;"), 0x0001,
                new short[]{0x0012, 0x000f}, 2, 2);
        vpFixed.methods.add(onIntercept);
        vpFixed.methods.add(onTouch);
        vpFixed.methods.add(canBack);
        vpFixed.methods.add(canFwd);

        ClassSpec vpLayout = fix.addClass(vpLayoutDesc, frameLayout, 0x0001);
        vpLayout.fields.add(new FieldSpec(vpLayoutDesc, "p", vpFixedDesc, 0x0001));

        ClassSpec vpa = fix.addClass(vpaDesc, baseFrag, 0x0001);
        vpa.fields.add(new FieldSpec(vpaDesc, "l", vpLayoutDesc, 0x0001));
        vpa.fields.add(new FieldSpec(vpaDesc, "p", vpFixedDesc, 0x0001));

        ClassSpec mainTabs = fix.addClass(mainTabsDesc, vpaDesc, 0x0001);
        MethodSpec backM = new MethodSpec(mainTabsDesc, "obfBack", new ProtoSpec("Z", "Z"), 0x0001, null, 3, 2);
        mainTabs.methods.add(backM);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(onIntercept);
            cList.add(onIntercept.insns);
            mList.add(onTouch);
            cList.add(onTouch.insns);
            mList.add(canBack);
            cList.add(canBack.insns);
            mList.add(canFwd);
            cList.add(canFwd.insns);

            int mBack = fix.methIdx.get(vpFixedDesc + "#sb" + TinyDexFixture.protoKey(canBack.proto));
            int mFwd = fix.methIdx.get(vpFixedDesc + "#sf" + TinyDexFixture.protoKey(canFwd.proto));
            mList.add(backM);
            cList.add(new short[]{
                    0x206e, (short) mBack, 0x0010,
                    0x206e, (short) mFwd, 0x0010,
                    0x0012, 0x000f
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addMethod("BaseFragment", "onBackPressed", "obfBack");

        UiMainTabsResolver.resolveMainTabs(ctx, scanner, null);

        String resolvedBack = ctx.methodMap.get("ViewPagerFixed#canScrollBackward");
        String resolvedFwd = ctx.methodMap.get("ViewPagerFixed#canScrollForward");
        assertFalse("onTouchEvent".equals(resolvedBack));
        assertFalse("onInterceptTouchEvent".equals(resolvedBack));
        assertFalse("onTouchEvent".equals(resolvedFwd));
        assertFalse("onInterceptTouchEvent".equals(resolvedFwd));
    }

    @Test
    public void uiCoreResolverRecoversRealSettingsActivityFromFillItemsLambda() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseFrag = "Lorg/telegram/ui/ActionBar/BaseFragment;";
        String factoryDesc = "Lorg/telegram/ui/fac0;";
        String uItemDesc = "Lorg/telegram/ui/Components/uitem0;";
        String realSettingsDesc = "Lorg/telegram/ui/set0;";
        String lambdaDesc = "Lorg/telegram/ui/set0$FillLambda;";

        fix.addClass(baseFrag, "Ljava/lang/Object;", 0x0001);
        fix.addClass(uItemDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(realSettingsDesc, baseFrag, 0x0001);

        ClassSpec factoryCls = fix.addClass(factoryDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec ofMethod = new MethodSpec(factoryDesc, "of",
                new ProtoSpec(uItemDesc, "I", "I", "I", "I",
                        "Ljava/lang/CharSequence;", "Ljava/lang/CharSequence;", "Ljava/lang/Runnable;"),
                0x0009, new short[]{0x0012, 0x0011}, 8, 7);
        factoryCls.methods.add(ofMethod);

        ClassSpec lambdaCls = fix.addClass(lambdaDesc, "Ljava/lang/Object;", 0x0001);
        lambdaCls.fields.add(new FieldSpec(lambdaDesc, "f$0", realSettingsDesc, 0x0010));
        MethodSpec fillMethod = new MethodSpec(lambdaDesc, "a",
                new ProtoSpec("V", "Ljava/util/ArrayList;", "Ljava/lang/Object;"),
                0x0001, null, 3, 3);
        lambdaCls.methods.add(fillMethod);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(ofMethod);
            cList.add(ofMethod.insns);

            int mOf = fix.methIdx.get(factoryDesc + "#of" + TinyDexFixture.protoKey(ofMethod.proto));
            short[] body = new short[16 * 3 + 1];
            for (int i = 0; i < 16; i++) {
                body[i * 3] = 0x0071;
                body[i * 3 + 1] = (short) mOf;
                body[i * 3 + 2] = 0x0000;
            }
            body[16 * 3] = 0x000e;
            mList.add(fillMethod);
            cList.add(body);
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.BASE_FRAGMENT, baseFrag);

        UiCoreResolver.resolveSettingsClasses(ctx, scanner);

        assertEquals("org.telegram.ui.set0", ctx.classMap.get(ClassNames.SETTINGS_ACTIVITY));
        assertFalse("org.telegram.ui.set0$FillLambda".equals(ctx.classMap.get(ClassNames.SETTINGS_ACTIVITY)));
    }

    @Test
    public void hiddenChatsResolverKeepsTouchHelperOutOfDialogsAdapter() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String dialogsActDesc = "Ldact0;";
        String rvAdapterDesc = "Landroidx/recyclerview/widget/RecyclerView$Adapter;";
        String collectionsDesc = "Ljava/util/Collections;";
        String touchHelperDesc = "Lorg/telegram/ui/DialogsActivity$th0;";

        fix.addClass(rvAdapterDesc, "Ljava/lang/Object;", 0x0401);

        ClassSpec collections = fix.addClass(collectionsDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec swapMethod = new MethodSpec(collectionsDesc, "swap",
                new ProtoSpec("V", "Ljava/util/List;", "I", "I"),
                0x0009, new short[]{0x000e}, 3, 3);
        collections.methods.add(swapMethod);

        ClassSpec da = fix.addClass(dialogsActDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec getDialogs = new MethodSpec(dialogsActDesc, "gd",
                new ProtoSpec("Ljava/util/ArrayList;", "I", "I", "I", "Z"),
                0x0001, new short[]{0x0012, 0x0011}, 5, 5);
        da.methods.add(getDialogs);

        ClassSpec th = fix.addClass(touchHelperDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec onMove = new MethodSpec(touchHelperDesc, "onMove",
                new ProtoSpec("V", "I", "I"), 0x0001, null, 6, 3);
        th.methods.add(onMove);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(swapMethod);
            cList.add(swapMethod.insns);
            mList.add(getDialogs);
            cList.add(getDialogs.insns);

            int mSwap = fix.methIdx.get(collectionsDesc + "#swap" + TinyDexFixture.protoKey(swapMethod.proto));
            int mGetDialogs = fix.methIdx.get(dialogsActDesc + "#gd" + TinyDexFixture.protoKey(getDialogs.proto));
            short[] moveBody = new short[42];
            moveBody[0] = 0x0071; moveBody[1] = (short) mSwap; moveBody[2] = 0x0000;
            moveBody[3] = 0x506e; moveBody[4] = (short) mGetDialogs; moveBody[5] = 0x0000;
            moveBody[41] = 0x000e;
            mList.add(onMove);
            cList.add(moveBody);
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.RECYCLER_VIEW_ADAPTER, rvAdapterDesc);

        HiddenChatsResolver.resolveHiddenChatsUiTargets(ctx, scanner, dialogsActDesc, null);

        assertEquals("org.telegram.ui.DialogsActivity$th0", ctx.classMap.get(ClassNames.DIALOGS_MOVE_OWNER));
        assertEquals("onMove", ctx.methodMap.get("DialogsMoveOwner#moveDialogs"));
        assertNull(ctx.classMap.get(ClassNames.DIALOGS_ADAPTER));
        assertNull(ctx.methodMap.get("DialogsAdapter#moveDialogs"));
    }

    @Test
    public void loginAuthResolverSkipsBuildVersionAndPreservesExistingAppCredentials() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseFrag = "Lorg/telegram/ui/ActionBar/BaseFragment;";
        String slideViewDesc = "Lorg/telegram/ui/Components/SlideView;";
        String loginDesc = "Lorg/telegram/ui/LoginActivity;";
        String payViewDesc = "Lorg/telegram/ui/LoginActivity$LoginPayView;";
        String phoneViewDesc = "Lorg/telegram/ui/LoginActivity$PhoneView;";
        String sendCodeDesc = "Lsc0;";
        String buildVarsDesc = "Lbv0;";

        fix.addClass(baseFrag, "Ljava/lang/Object;", 0x0001);
        fix.addClass(slideViewDesc, "Landroid/widget/LinearLayout;", 0x0001);
        ClassSpec loginAct = fix.addClass(loginDesc, baseFrag, 0x0001);
        MethodSpec loginCtor = new MethodSpec(loginDesc, "<init>", new ProtoSpec("V"), 0x0001, new short[]{0x000e}, 1, 1);
        loginAct.methods.add(loginCtor);

        ClassSpec payView = fix.addClass(payViewDesc, slideViewDesc, 0x0001);
        payView.methods.add(new MethodSpec(payViewDesc, "<init>",
                new ProtoSpec("V", loginDesc, "Landroid/content/Context;"), 0x0001, new short[]{0x000e}, 3, 3));

        ClassSpec sendCode = fix.addClass(sendCodeDesc, "Ljava/lang/Object;", 0x0001);
        sendCode.fields.add(new FieldSpec(sendCodeDesc, "api_id", "I", 0x0001));

        ClassSpec buildVars = fix.addClass(buildVarsDesc, "Ljava/lang/Object;", 0x0001);
        buildVars.fields.add(new FieldSpec(buildVarsDesc, "BUILD_VERSION", "I", 0x0009));
        buildVars.fields.add(new FieldSpec(buildVarsDesc, "BUILD_VERSION_STRING", "Ljava/lang/String;", 0x0009));
        buildVars.fields.add(new FieldSpec(buildVarsDesc, "SMS_HASH", "Ljava/lang/String;", 0x0009));
        buildVars.fields.add(new FieldSpec(buildVarsDesc, "x", "I", 0x0009));
        buildVars.fields.add(new FieldSpec(buildVarsDesc, "y", "Ljava/lang/String;", 0x0009));

        ClassSpec phoneView = fix.addClass(phoneViewDesc, slideViewDesc, 0x0001);
        phoneView.methods.add(new MethodSpec(phoneViewDesc, "<init>",
                new ProtoSpec("V", loginDesc, "Landroid/content/Context;"), 0x0001, new short[]{0x000e}, 3, 3));
        MethodSpec nextPressed = new MethodSpec(phoneViewDesc, "onNextPressed",
                new ProtoSpec("V", "Ljava/lang/String;"), 0x0001, null, 3, 2);
        phoneView.methods.add(nextPressed);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(loginCtor);
            cList.add(loginCtor.insns);
            for (ClassSpec cs : Arrays.asList(payView, phoneView)) {
                mList.add(cs.methods.get(0));
                cList.add(cs.methods.get(0).insns);
            }
            int fBv = fix.fieldIdx.get(buildVarsDesc + "#BUILD_VERSION:I");
            int fBvs = fix.fieldIdx.get(buildVarsDesc + "#BUILD_VERSION_STRING:Ljava/lang/String;");
            int fSms = fix.fieldIdx.get(buildVarsDesc + "#SMS_HASH:Ljava/lang/String;");
            int fAppId = fix.fieldIdx.get(buildVarsDesc + "#x:I");
            int fAppHash = fix.fieldIdx.get(buildVarsDesc + "#y:Ljava/lang/String;");
            int fSendApiId = fix.fieldIdx.get(sendCodeDesc + "#api_id:I");

            mList.add(nextPressed);
            cList.add(new short[]{
                    0x0060, (short) fBv,
                    0x0062, (short) fBvs,
                    0x0062, (short) fSms,
                    0x0060, (short) fAppId,
                    0x0062, (short) fAppHash,
                    0x1059, (short) fSendApiId,
                    0x000e
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);

        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.TL_AUTH_SEND_CODE, sendCodeDesc);
        LoginAuthResolver.resolveLoginAndAuth(ctx, scanner, baseFrag, buildVarsDesc);
        assertEquals("x", ctx.fieldMap.get("BuildVars#APP_ID"));
        assertEquals("y", ctx.fieldMap.get("BuildVars#APP_HASH"));

        MappingContext prePopulated = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        prePopulated.addClass(ClassNames.TL_AUTH_SEND_CODE, sendCodeDesc);
        prePopulated.addField("BuildVars", "APP_ID", "preId");
        LoginAuthResolver.resolveLoginAndAuth(prePopulated, scanner, baseFrag, buildVarsDesc);
        assertEquals("preId", prePopulated.fieldMap.get("BuildVars#APP_ID"));
        assertEquals("y", prePopulated.fieldMap.get("BuildVars#APP_HASH"));
    }

    @Test
    public void clientNativeSettingsResolverSupportsNagramXFamily() {
        assertTrue(ClientNativeSettingsResolver.hasNativeSettingsMappings(ClientManager.Client.NagramXF));
        assertTrue(ClientNativeSettingsResolver.hasNativeSettingsMappings(ClientManager.Client.NagramXTurbo));
        assertTrue(ClientNativeSettingsResolver.hasNativeSettingsMappings(ClientManager.Client.iMe));
        assertTrue(ClientNativeSettingsResolver.hasNativeSettingsMappings(ClientManager.Client.iMeWeb));
        assertFalse(ClientNativeSettingsResolver.hasNativeSettingsMappings(null));
        assertFalse(ClientNativeSettingsResolver.hasNativeSettingsMappings(ClientManager.Client.Telegram));
    }

    @Test
    public void resolveActionBarGlassHandlesInterfacesFluentSettersInlinedMenuBackSubclassAndTwoArgSearch() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String abDesc = "Lorg/telegram/ui/ActionBar/ActionBar;";
        String abmDesc = "Lorg/telegram/ui/ActionBar/ActionBarMenu;";
        String daDesc = "Lorg/telegram/ui/DialogsActivity;";
        String cvDesc = "Lorg/telegram/ui/DialogsActivity$ContentView;";
        String bfDesc = "Lorg/telegram/ui/ActionBar/BaseFragment;";
        String rpDesc = "Lorg/telegram/ui/ActionBar/Theme$ResourcesProvider;";
        String facDesc = "Lorg/telegram/ui/Components/blur3/BlurredBackgroundDrawableViewFactory;";
        String bbdDesc = "Lorg/telegram/ui/Components/blur3/drawable/BlurredBackgroundDrawable;";
        String cpIface = "Lorg/telegram/ui/Components/blur3/drawable/color/BlurredBackgroundColorProvider;";
        String provIface = "Lorg/telegram/ui/Components/blur3/drawable/color/BlurredBackgroundProvider;";
        String provImpl = "Lorg/telegram/ui/Components/blur3/drawable/color/impl/BlurredBackgroundProviderImpl;";
        String builderBase = "Lorg/telegram/ui/Components/blur3/drawable/color/BlurredBackgroundProviderBuilder;";
        String builderSub = "Lorg/telegram/ui/Components/blur3/drawable/color/impl/BlurredBackgroundProviderImpl$1;";
        String backSubDesc = "Lorg/telegram/ui/Components/CustomBackImageView;";
        String srcDesc = "Lorg/telegram/ui/Components/blur3/source/GlassSource;";

        ClassSpec cpCls = fix.addClass(cpIface, "Ljava/lang/Object;", 0x0601);
        ClassSpec provIfaceCls = fix.addClass(provIface, "Ljava/lang/Object;", 0x0601);
        provIfaceCls.interfaces.add(cpIface);

        ClassSpec bBase = fix.addClass(builderBase, "Ljava/lang/Object;", 0x0001);
        MethodSpec bBaseInit = new MethodSpec(builderBase, "<init>", new ProtoSpec("V", rpDesc), 0x0001, new short[]{0x000e}, 2, 2);
        bBase.methods.add(bBaseInit);

        ClassSpec bSub = fix.addClass(builderSub, builderBase, 0x0001);
        MethodSpec bSubInit = new MethodSpec(builderSub, "<init>", new ProtoSpec("V", rpDesc), 0x0001, new short[]{0x000e}, 2, 2);
        bSub.methods.add(bSubInit);

        ClassSpec pImplCls = fix.addClass(provImpl, "Ljava/lang/Object;", 0x0001);
        MethodSpec checkBlur = new MethodSpec(provImpl, "checkBlurEnabled", new ProtoSpec("Z", "I", rpDesc), 0x0009, new short[]{0x000f}, 3, 2);
        MethodSpec mOther = new MethodSpec(provImpl, "a", new ProtoSpec(provIface, rpDesc), 0x0009, null, 2, 1);
        MethodSpec mTop = new MethodSpec(provImpl, "z", new ProtoSpec(provIface, rpDesc), 0x0009, null, 2, 1);
        pImplCls.methods.add(checkBlur);
        pImplCls.methods.add(mOther);
        pImplCls.methods.add(mTop);

        ClassSpec facCls = fix.addClass(facDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec facCreate1 = new MethodSpec(facDesc, "create", new ProtoSpec(bbdDesc, "Landroid/view/View;"), 0x0001, new short[]{0x000f}, 2, 2);
        facCls.methods.add(facCreate1);

        ClassSpec bbdCls = fix.addClass(bbdDesc, "Landroid/graphics/drawable/Drawable;", 0x0001);
        MethodSpec bbdSetCp = new MethodSpec(bbdDesc, "setColorProvider", new ProtoSpec(bbdDesc, cpIface), 0x0001, new short[]{0x000f}, 2, 2);
        MethodSpec bbdSetPad = new MethodSpec(bbdDesc, "setPadding", new ProtoSpec(bbdDesc, "I"), 0x0001, new short[]{0x000f}, 2, 2);
        MethodSpec bbdSetRad = new MethodSpec(bbdDesc, "setRadius", new ProtoSpec(bbdDesc, "F"), 0x0001, new short[]{0x000f}, 2, 2);
        bbdCls.methods.add(bbdSetCp);
        bbdCls.methods.add(bbdSetPad);
        bbdCls.methods.add(bbdSetRad);

        ClassSpec abmCls = fix.addClass(abmDesc, "Landroid/widget/LinearLayout;", 0x0001);
        abmCls.fields.add(new FieldSpec(abmDesc, "n", "Z", 0x0001));

        ClassSpec backSubCls = fix.addClass(backSubDesc, "Landroid/widget/ImageView;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001)
                .methods.add(new MethodSpec("Landroid/view/ViewGroup;", "setClipChildren", new ProtoSpec("V", "Z"), 0x0001, new short[]{0x000e}, 2, 2));

        ClassSpec abCls = fix.addClass(abDesc, "Landroid/widget/FrameLayout;", 0x0001);
        abCls.fields.add(new FieldSpec(abDesc, "glassMode", "Z", 0x0001));
        abCls.fields.add(new FieldSpec(abDesc, "glassDrawable", bbdDesc, 0x0001));
        abCls.fields.add(new FieldSpec(abDesc, "glassDrawableBack", bbdDesc, 0x0001));
        abCls.fields.add(new FieldSpec(abDesc, "glassDrawableMenu", bbdDesc, 0x0001));
        abCls.fields.add(new FieldSpec(abDesc, "menu", abmDesc, 0x0001));
        abCls.fields.add(new FieldSpec(abDesc, "backBtn", backSubDesc, 0x0001));
        MethodSpec setupGlass = new MethodSpec(abDesc, "setupGlass", new ProtoSpec("V", facDesc, cpIface, "Z"), 0x0001, null, 5, 4);
        MethodSpec onAttach = new MethodSpec(abDesc, "onAttachedToWindow", new ProtoSpec("V"), 0x0001, null, 2, 1);
        abCls.methods.add(setupGlass);
        abCls.methods.add(onAttach);

        ClassSpec bfCls = fix.addClass(bfDesc, "Ljava/lang/Object;", 0x0001);
        bfCls.fields.add(new FieldSpec(bfDesc, "resourceProvider", rpDesc, 0x0001));

        ClassSpec srcCls = fix.addClass(srcDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec srcDraw = new MethodSpec(srcDesc, "draw", new ProtoSpec("V", "Landroid/graphics/Canvas;", "F", "F", "F", "F"), 0x0001, new short[]{0x000e}, 6, 6);
        srcCls.methods.add(srcDraw);

        ClassSpec daCls = fix.addClass(daDesc, bfDesc, 0x0001);
        daCls.fields.add(new FieldSpec(daDesc, "iBlur3FactoryLiquidGlass", facDesc, 0x0001));
        daCls.fields.add(new FieldSpec(daDesc, "slideFragmentProgress", "F", 0x0001));
        daCls.fields.add(new FieldSpec(daDesc, "scrollYOffset", "F", 0x0001));
        daCls.fields.add(new FieldSpec(daDesc, "searchAnimationProgress", "F", 0x0001));
        MethodSpec daInit = new MethodSpec(daDesc, "<init>", new ProtoSpec("V"), 0x0001, null, 2, 1);
        MethodSpec setSlide = new MethodSpec(daDesc, "setSlideTransitionProgress", new ProtoSpec("V", "F"), 0x0001, null, 3, 2);
        MethodSpec setScroll = new MethodSpec(daDesc, "setScrollY", new ProtoSpec("V", "F"), 0x0001, null, 3, 2);
        MethodSpec setSearch2 = new MethodSpec(daDesc, "setSearchAnimationProgress", new ProtoSpec("V", "F", "Z"), 0x0001, null, 4, 3);
        daCls.methods.add(daInit);
        daCls.methods.add(setSlide);
        daCls.methods.add(setScroll);
        daCls.methods.add(setSearch2);

        ClassSpec cvCls = fix.addClass(cvDesc, "Landroid/widget/FrameLayout;", 0x0001);
        cvCls.fields.add(new FieldSpec(cvDesc, "this$0", daDesc, 0x0001));
        MethodSpec drawBlur = new MethodSpec(cvDesc, "drawBlurRect",
                new ProtoSpec("V", "Landroid/graphics/Canvas;", "F", "Landroid/graphics/Rect;", "Landroid/graphics/Paint;"),
                0x0001, null, 6, 5);
        MethodSpec cvDispatch = new MethodSpec(cvDesc, "dispatchDraw", new ProtoSpec("V", "Landroid/graphics/Canvas;"), 0x0001, null, 3, 2);
        cvCls.methods.add(drawBlur);
        cvCls.methods.add(cvDispatch);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            for (MethodSpec ms : Arrays.asList(bBaseInit, bSubInit, checkBlur, facCreate1, bbdSetCp, bbdSetPad, bbdSetRad, srcDraw)) {
                mList.add(ms);
                cList.add(ms.insns);
            }
            mList.add(mOther);
            cList.add(new short[]{
                    0x0070, (short) (int) fix.methIdx.get(builderBase + "#<init>[" + rpDesc + "]->V"), 0x0000,
                    0x0011
            });
            mList.add(mTop);
            cList.add(new short[]{
                    0x0070, (short) (int) fix.methIdx.get(builderSub + "#<init>[" + rpDesc + "]->V"), 0x0000,
                    0x0011
            });
            int mSetClip = fix.methIdx.get("Landroid/view/ViewGroup;#setClipChildren[Z]->V");
            int mFacCreate = fix.methIdx.get(facDesc + "#create[Landroid/view/View;]->" + bbdDesc);
            int mSetCp = fix.methIdx.get(bbdDesc + "#setColorProvider[" + cpIface + "]->" + bbdDesc);
            int mSetPad = fix.methIdx.get(bbdDesc + "#setPadding[I]->" + bbdDesc);
            int mSetRad = fix.methIdx.get(bbdDesc + "#setRadius[F]->" + bbdDesc);
            int fGlassMode = fix.fieldIdx.get(abDesc + "#glassMode:Z");
            int fTitle = fix.fieldIdx.get(abDesc + "#glassDrawable:" + bbdDesc);
            int fBack = fix.fieldIdx.get(abDesc + "#glassDrawableBack:" + bbdDesc);
            int fMenuDr = fix.fieldIdx.get(abDesc + "#glassDrawableMenu:" + bbdDesc);
            int fMenu = fix.fieldIdx.get(abDesc + "#menu:" + abmDesc);
            int fBackBtn = fix.fieldIdx.get(abDesc + "#backBtn:" + backSubDesc);
            int fAbmGlass = fix.fieldIdx.get(abmDesc + "#n:Z");

            mList.add(setupGlass);
            cList.add(new short[]{
                    0x006e, (short) mSetClip, 0x0000,
                    0x006e, (short) mFacCreate, 0x0000,
                    0x006e, (short) mSetCp, 0x0000,
                    0x006e, (short) mSetPad, 0x0000,
                    0x006e, (short) mSetRad, 0x0000,
                    0x005b, (short) fTitle,
                    0x005b, (short) fBack,
                    0x005b, (short) fMenuDr,
                    0x005c, (short) fGlassMode,
                    0x0054, (short) fMenu,
                    0x005c, (short) fAbmGlass,
                    0x0054, (short) fBackBtn,
                    0x000e
            });
            mList.add(onAttach);
            cList.add(new short[]{0x0055, (short) fGlassMode, 0x000e});

            mList.add(daInit);
            cList.add(new short[]{0x005b, (short) (int) fix.fieldIdx.get(daDesc + "#iBlur3FactoryLiquidGlass:" + facDesc), 0x000e});

            short[] slideBody = new short[20];
            slideBody[0] = 0x0014;
            slideBody[1] = (short) 0x8000;
            slideBody[2] = 0x0000;
            slideBody[3] = 0x0059;
            slideBody[4] = (short) (int) fix.fieldIdx.get(daDesc + "#slideFragmentProgress:F");
            slideBody[19] = 0x000e;
            mList.add(setSlide);
            cList.add(slideBody);

            mList.add(setScroll);
            cList.add(new short[]{0x0059, (short) (int) fix.fieldIdx.get(daDesc + "#scrollYOffset:F"), 0x000e});

            mList.add(setSearch2);
            cList.add(new short[]{
                    0x0014, (short) 0x8000, 0x0000,
                    0x0059, (short) (int) fix.fieldIdx.get(daDesc + "#searchAnimationProgress:F"),
                    0x000e
            });

            mList.add(drawBlur);
            cList.add(new short[]{
                    0x0013, 216,
                    0x0071, (short) (int) fix.methIdx.get(provImpl + "#checkBlurEnabled[I, " + rpDesc + "]->Z"), 0x0000,
                    0x006e, (short) (int) fix.methIdx.get(srcDesc + "#draw[Landroid/graphics/Canvas;, F, F, F, F]->V"), 0x0000,
                    0x000e
            });
            mList.add(cvDispatch);
            cList.add(new short[]{0x0052, (short) (int) fix.fieldIdx.get(daDesc + "#scrollYOffset:F"), 0x000e});
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.ACTION_BAR, abDesc);
        ctx.addClass(ClassNames.ACTION_BAR_MENU, abmDesc);
        ctx.addClass(ClassNames.DIALOGS_ACTIVITY, daDesc);
        ctx.addClass(ClassNames.BASE_FRAGMENT, bfDesc);
        ctx.addClass(ClassNames.BLURRED_BACKGROUND_DRAWABLE, bbdDesc);

        LiquidGlassResolver.resolveLiquidGlass(ctx, scanner, null);

        assertEquals("setupGlass", ctx.methodMap.get("ActionBar#setupGlass"));
        assertEquals("z", ctx.methodMap.get("BlurredBackgroundProviderImpl#actionBarGlass"));
        assertEquals("create", ctx.methodMap.get("BlurredBackgroundDrawableViewFactory#create"));
        assertEquals("setColorProvider", ctx.methodMap.get("BlurredBackgroundDrawable#setColorProvider"));
        assertEquals("setPadding", ctx.methodMap.get("BlurredBackgroundDrawable#setPadding"));
        assertEquals("setRadius", ctx.methodMap.get("BlurredBackgroundDrawable#setRadius"));
        assertEquals("backBtn", ctx.fieldMap.get("ActionBar#backButtonImageView"));
        assertEquals("n", ctx.fieldMap.get("ActionBarMenu#glassMode"));
        assertEquals("searchAnimationProgress", ctx.fieldMap.get("DialogsActivity#searchProgress"));
        assertEquals("iBlur3FactoryLiquidGlass", ctx.fieldMap.get("DialogsActivity#iBlur3FactoryGlass"));
    }

    @Test
    public void resolveActionBarGlassSupportsFourArgSetupGlassAndFourBbdDrawables() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String abDesc = "Lorg/telegram/ui/ActionBar/ActionBar;";
        String facDesc = "Lorg/telegram/ui/Components/blur3/Factory;";
        String cpDesc = "Lorg/telegram/ui/Components/blur3/ColorProvider;";
        String bbdDesc = "Lorg/telegram/ui/Components/blur3/Bbd;";

        fix.addClass(facDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(cpDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(bbdDesc, "Landroid/graphics/drawable/Drawable;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001)
                .methods.add(new MethodSpec("Landroid/view/ViewGroup;", "setClipChildren", new ProtoSpec("V", "Z"), 0x0001, new short[]{0x000e}, 2, 2));

        ClassSpec abCls = fix.addClass(abDesc, "Landroid/widget/FrameLayout;", 0x0001);
        abCls.fields.add(new FieldSpec(abDesc, "glassMode", "Z", 0x0001));
        abCls.fields.add(new FieldSpec(abDesc, "d", bbdDesc, 0x0001));
        abCls.fields.add(new FieldSpec(abDesc, "e", bbdDesc, 0x0001));
        abCls.fields.add(new FieldSpec(abDesc, "f", bbdDesc, 0x0001));
        abCls.fields.add(new FieldSpec(abDesc, "g", bbdDesc, 0x0001));
        MethodSpec setup4 = new MethodSpec(abDesc, "setupGlass", new ProtoSpec("V", facDesc, cpDesc, "Z", "Z"), 0x0001, null, 6, 5);
        abCls.methods.add(setup4);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(setup4);
            cList.add(new short[]{
                    0x006e, (short) (int) fix.methIdx.get("Landroid/view/ViewGroup;#setClipChildren[Z]->V"), 0x0000,
                    0x005b, (short) (int) fix.fieldIdx.get(abDesc + "#d:" + bbdDesc),
                    0x005b, (short) (int) fix.fieldIdx.get(abDesc + "#e:" + bbdDesc),
                    0x005b, (short) (int) fix.fieldIdx.get(abDesc + "#f:" + bbdDesc),
                    0x005b, (short) (int) fix.fieldIdx.get(abDesc + "#g:" + bbdDesc),
                    0x005c, (short) (int) fix.fieldIdx.get(abDesc + "#glassMode:Z"),
                    0x000e
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.ACTION_BAR, abDesc);
        ctx.addClass(ClassNames.BLURRED_BACKGROUND_DRAWABLE, bbdDesc);

        LiquidGlassResolver.resolveLiquidGlass(ctx, scanner, null);

        assertEquals("setupGlass", ctx.methodMap.get("ActionBar#setupGlass"));
        assertEquals("d", ctx.fieldMap.get("ActionBar#glassTitleDrawable"));
        assertEquals("e", ctx.fieldMap.get("ActionBar#glassBackDrawable"));
        assertEquals("f", ctx.fieldMap.get("ActionBar#glassMenuDrawable"));
        assertEquals("g", ctx.fieldMap.get("ActionBar#glassExtraDrawables"));
    }

    @Test
    public void tlMessagesTranscribedAudio_resolvesFlagsAcrossThreeIntFieldsViaReadParams() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String tlObjDesc = "Lorg/telegram/tgnet/TLObject;";
        String streamDesc = "Lorg/telegram/tgnet/InputSerializedData;";
        String respDesc = "Lhuc;";

        fix.addClass(tlObjDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(streamDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec respCls = fix.addClass(respDesc, tlObjDesc, 0x0001);
        respCls.fields.add(new FieldSpec(respDesc, "a", "I", 0x0001));
        respCls.fields.add(new FieldSpec(respDesc, "b", "Z", 0x0001));
        respCls.fields.add(new FieldSpec(respDesc, "c", "J", 0x0001));
        respCls.fields.add(new FieldSpec(respDesc, "d", "Ljava/lang/String;", 0x0001));
        respCls.fields.add(new FieldSpec(respDesc, "e", "I", 0x0001));
        respCls.fields.add(new FieldSpec(respDesc, "f", "I", 0x0001));
        MethodSpec serialize = new MethodSpec(respDesc, "serializeToStream", new ProtoSpec("V", streamDesc), 0x0001, null, 2, 2);
        MethodSpec readParams = new MethodSpec(respDesc, "readParams", new ProtoSpec("V", streamDesc, "Z"), 0x0001, null, 4, 3);
        respCls.methods.add(serialize);
        respCls.methods.add(readParams);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(serialize);
            cList.add(constIntMethod(0xcfb9d957));
            mList.add(readParams);
            cList.add(new short[]{
                    0x0059, (short) (int) fix.fieldIdx.get(respDesc + "#a:I"),
                    0x005c, (short) (int) fix.fieldIdx.get(respDesc + "#b:Z"),
                    0x005a, (short) (int) fix.fieldIdx.get(respDesc + "#c:J"),
                    0x005b, (short) (int) fix.fieldIdx.get(respDesc + "#d:Ljava/lang/String;"),
                    0x0059, (short) (int) fix.fieldIdx.get(respDesc + "#e:I"),
                    0x0059, (short) (int) fix.fieldIdx.get(respDesc + "#f:I"),
                    0x000e
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());

        TgnetConstructorResolver.resolveObfuscatedTgnetConstructors(ctx, scanner, tlObjDesc);

        assertEquals("huc", ctx.classMap.get(ClassNames.TL_MESSAGES_TRANSCRIBED_AUDIO));
        assertEquals("a", ctx.fieldMap.get("TL_messages_transcribedAudio#flags"));
        assertEquals("b", ctx.fieldMap.get("TL_messages_transcribedAudio#pending"));
        assertEquals("c", ctx.fieldMap.get("TL_messages_transcribedAudio#transcription_id"));
        assertEquals("d", ctx.fieldMap.get("TL_messages_transcribedAudio#text"));
    }

    @Test
    public void voiceTranscribeResolver_resolvesFiveArgIMeAndAvoidsPremiumFalsePositiveWhenInitSkipsPremium() throws Exception {
        // Case A: iMe-style 5-arg transcribePressed + obfuscated TLRPC$Message voice fields
        {
            TinyDexFixture fix = new TinyDexFixture();
            String tbDesc = "Lorg/telegram/ui/Components/lf1;";
            String moDesc = "Lorg/telegram/messenger/MessageObject;";
            String tlMsgDesc = "Lorg/telegram/tgnet/TLRPC$Message;";
            String cellDesc = "Lorg/telegram/ui/Cells/s2;";
            String delDesc = "Lorg/telegram/ui/Cells/m2;";
            String waveDesc = "Lorg/telegram/ui/Components/dy0;";
            String ucDesc = "Lorg/telegram/messenger/UserConfig;";
            String cmDesc = "Lorg/telegram/tgnet/ConnectionsManager;";
            String asrDesc = "Lorg/telegram/ui/Dictation/DictationAsr;";

            fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
            ClassSpec tlMsg = fix.addClass(tlMsgDesc, "Ljava/lang/Object;", 0x0001);
            tlMsg.fields.add(new FieldSpec(tlMsgDesc, "y0", "Ljava/lang/String;", 0x0001));
            tlMsg.fields.add(new FieldSpec(tlMsgDesc, "B0", "Z", 0x0001));
            fix.addClass(cellDesc, "Landroid/view/View;", 0x0001);
            fix.addClass(delDesc, "Ljava/lang/Object;", 0x0001);
            fix.addClass(waveDesc, "Ljava/lang/Object;", 0x0001);
            fix.addClass(ucDesc, "Ljava/lang/Object;", 0x0001)
                    .methods.add(new MethodSpec(ucDesc, "p", new ProtoSpec("Z"), 0x0001, new short[]{0x0012, 0x000f}, 2, 1));
            fix.addClass(cmDesc, "Ljava/lang/Object;", 0x0001)
                    .methods.add(new MethodSpec(cmDesc, "t", new ProtoSpec("I"), 0x0001, new short[]{0x0012, 0x000f}, 2, 1));

            fix.addString("sending Transcription request, msg_id=");
            fix.addString("asr_local_premium");

            ClassSpec asr = fix.addClass(asrDesc, "Ljava/lang/Object;", 0x0001);
            MethodSpec asrLocal = new MethodSpec(asrDesc, "E", new ProtoSpec("Z", "I"), 0x0009, null, 3, 1);
            asr.methods.add(asrLocal);

            ClassSpec tb = fix.addClass(tbDesc, "Ljava/lang/Object;", 0x0001);
            tb.fields.add(new FieldSpec(tbDesc, "r", cellDesc, 0x0001));
            tb.fields.add(new FieldSpec(tbDesc, "z", "Z", 0x0001));
            tb.fields.add(new FieldSpec(tbDesc, "x", "Z", 0x0001));
            MethodSpec init = new MethodSpec(tbDesc, "<init>", new ProtoSpec("V", cellDesc, waveDesc), 0x10001, null, 4, 3);
            MethodSpec tp = new MethodSpec(tbDesc, "W", new ProtoSpec("V", moDesc, "Z", delDesc, "Z", cellDesc), 0x0009, null, 6, 5);
            MethodSpec onTap = new MethodSpec(tbDesc, "G", new ProtoSpec("V", "Z"), 0x0001, null, 6, 2);
            MethodSpec lock = new MethodSpec(tbDesc, "R", new ProtoSpec("Z", moDesc), 0x0009, null, 3, 1);
            MethodSpec stale = new MethodSpec(tbDesc, "s", new ProtoSpec("Z", moDesc), 0x0009, null, 3, 1);
            MethodSpec useLocal = new MethodSpec(tbDesc, "X", new ProtoSpec("Z", moDesc), 0x0009, null, 3, 1);
            tb.methods.addAll(Arrays.asList(init, tp, onTap, lock, stale, useLocal));

            List<MethodSpec> mList = new ArrayList<>();
            List<short[]> cList = new ArrayList<>();
            fix.delayedCode.add(() -> {
                mList.add(asrLocal);
                cList.add(new short[]{
                        0x006e, (short) (int) fix.methIdx.get(ucDesc + "#p[]->Z"), 0x0000,
                        0x001a, (short) (int) fix.strIdx.get("asr_local_premium"),
                        0x0012, 0x000f
                });
                mList.add(init);
                cList.add(new short[]{
                        0x005c, (short) (int) fix.fieldIdx.get(tbDesc + "#z:Z"),
                        0x006e, (short) (int) fix.methIdx.get(ucDesc + "#p[]->Z"), 0x0000,
                        0x005c, (short) (int) fix.fieldIdx.get(tbDesc + "#x:Z"),
                        0x000e
                });
                mList.add(tp);
                cList.add(new short[]{
                        0x001a, (short) (int) fix.strIdx.get("sending Transcription request, msg_id="),
                        0x0054, (short) (int) fix.fieldIdx.get(tlMsgDesc + "#y0:Ljava/lang/String;"),
                        0x0055, (short) (int) fix.fieldIdx.get(tlMsgDesc + "#B0:Z"),
                        0x000e
                });
                mList.add(onTap);
                cList.add(new short[]{
                        0x0071, (short) (int) fix.methIdx.get(tbDesc + "#W[" + moDesc + ", Z, " + delDesc + ", Z, " + cellDesc + "]->V"), 0x0000,
                        0x000e
                });
                mList.add(lock);
                cList.add(new short[]{
                        0x006e, (short) (int) fix.methIdx.get(ucDesc + "#p[]->Z"), 0x0000,
                        0x006e, (short) (int) fix.methIdx.get(cmDesc + "#t[]->I"), 0x0000,
                        0x0012, 0x000f
                });
                mList.add(stale);
                cList.add(new short[]{
                        0x006e, (short) (int) fix.methIdx.get(ucDesc + "#p[]->Z"), 0x0000,
                        0x0012, 0x000f
                });
                mList.add(useLocal);
                cList.add(new short[]{
                        0x0071, (short) (int) fix.methIdx.get(asrDesc + "#E[I]->Z"), 0x0000,
                        0x0012, 0x000f
                });
            });

            DexScanner scanner = fix.buildAndOpen(mList, cList);
            MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
            ctx.addClass(ClassNames.MESSAGE_OBJECT, moDesc);
            ctx.addClass(ClassNames.MESSAGE, tlMsgDesc);
            ctx.addClass(ClassNames.CHAT_MESSAGE_CELL, cellDesc);
            ctx.addClass(ClassNames.USER_CONFIG, ucDesc);
            ctx.addMethod("UserConfig", "isPremium", "p");
            ctx.addClass(ClassNames.CONNECTIONS_MANAGER, cmDesc);

            VoiceTranscribeResolver.resolveTranscribeButton(ctx, scanner);

            assertEquals("org.telegram.ui.Components.lf1", ctx.classMap.get(ClassNames.TRANSCRIBE_BUTTON));
            assertEquals("W", ctx.methodMap.get("TranscribeButton#transcribePressed"));
            assertEquals("G", ctx.methodMap.get("TranscribeButton#onTap"));
            assertEquals("R", ctx.methodMap.get("TranscribeButton#showTranscribeLock"));
            assertEquals("s", ctx.methodMap.get("TranscribeButton#isLocalStale"));
            assertEquals("X", ctx.methodMap.get("TranscribeButton#useLocal"));
            assertEquals("org.telegram.ui.Dictation.DictationAsr", ctx.classMap.get(ClassNames.DICTATION_ASR));
            assertEquals("E", ctx.methodMap.get("DictationAsr#isLocalTranscription"));
            assertEquals("r", ctx.fieldMap.get("TranscribeButton#parent"));
            assertEquals("x", ctx.fieldMap.get("TranscribeButton#premium"));
            assertEquals("y0", ctx.fieldMap.get("TLRPC$Message#voiceTranscription"));
            assertEquals("B0", ctx.fieldMap.get("TLRPC$Message#voiceTranscriptionFinal"));
        }

        // Case B: entinygram-style TranscribeButton whose <init> does NOT call UserConfig#isPremium
        // must NOT falsely map shouldBeOpen as TranscribeButton#premium
        {
            TinyDexFixture fix = new TinyDexFixture();
            String tbDesc = "Lorg/telegram/ui/Components/TranscribeButton;";
            String cellDesc = "Lorg/telegram/ui/Cells/ChatMessageCell;";
            String waveDesc = "Lorg/telegram/ui/Components/SeekBarWaveform;";
            String ucDesc = "Lorg/telegram/messenger/UserConfig;";

            fix.addClass(cellDesc, "Landroid/view/View;", 0x0001);
            fix.addClass(waveDesc, "Ljava/lang/Object;", 0x0001);
            fix.addClass(ucDesc, "Ljava/lang/Object;", 0x0001);
            fix.addString("sending Transcription request, msg_id=");

            ClassSpec tb = fix.addClass(tbDesc, "Ljava/lang/Object;", 0x0001);
            tb.fields.add(new FieldSpec(tbDesc, "parent", cellDesc, 0x0001));
            tb.fields.add(new FieldSpec(tbDesc, "shouldBeOpen", "Z", 0x0001));
            MethodSpec init = new MethodSpec(tbDesc, "<init>", new ProtoSpec("V", cellDesc, waveDesc), 0x10001, null, 4, 3);
            MethodSpec marker = new MethodSpec(tbDesc, "marker", new ProtoSpec("V"), 0x0009, null, 2, 0);
            tb.methods.addAll(Arrays.asList(init, marker));

            List<MethodSpec> mList = new ArrayList<>();
            List<short[]> cList = new ArrayList<>();
            fix.delayedCode.add(() -> {
                mList.add(init);
                cList.add(new short[]{
                        0x005c, (short) (int) fix.fieldIdx.get(tbDesc + "#shouldBeOpen:Z"),
                        0x000e
                });
                mList.add(marker);
                cList.add(new short[]{
                        0x001a, (short) (int) fix.strIdx.get("sending Transcription request, msg_id="),
                        0x000e
                });
            });

            DexScanner scanner = fix.buildAndOpen(mList, cList);
            MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
            ctx.addClass(ClassNames.CHAT_MESSAGE_CELL, cellDesc);
            ctx.addClass(ClassNames.USER_CONFIG, ucDesc);

            VoiceTranscribeResolver.resolveTranscribeButton(ctx, scanner);

            assertNull("Must not map shouldBeOpen as TranscribeButton#premium",
                    ctx.fieldMap.get("TranscribeButton#premium"));
        }
    }
}
