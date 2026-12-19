package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;

import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.FieldSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ControllersResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.CoreUtilitiesResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ChatActivityResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.LocaleResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.MediaResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.MessageObjectResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.SharedConfigResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.ClientNativeSettingsResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.HiddenChatsResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.LoginAuthResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.ProfileResolver;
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
        assertTrue(ClientNativeSettingsResolver.hasNativeSettingsMappings(ClientManager.Client.Hihigram));
        assertTrue(ClientNativeSettingsResolver.hasNativeSettingsMappings(ClientManager.Client.Nullgram));
        assertTrue(ClientNativeSettingsResolver.hasNativeSettingsMappings(ClientManager.Client.Nicegram));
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
    public void voiceTranscribeResolver_resolvesFiveArgIMeAndAvoidsPremiumFalsePositiveWhenInitSkipsPremium() throws Exception {
        // Case A: iMe-style 5-arg transcribePressed + DictationAsr#isLocalTranscription
        {
            TinyDexFixture fix = new TinyDexFixture();
            String tbDesc = "Lorg/telegram/ui/Components/lf1;";
            String moDesc = "Lorg/telegram/messenger/MessageObject;";
            String cellDesc = "Lorg/telegram/ui/Cells/s2;";
            String delDesc = "Lorg/telegram/ui/Cells/m2;";
            String waveDesc = "Lorg/telegram/ui/Components/dy0;";
            String ucDesc = "Lorg/telegram/messenger/UserConfig;";
            String cmDesc = "Lorg/telegram/tgnet/ConnectionsManager;";
            String asrDesc = "Lorg/telegram/ui/Dictation/DictationAsr;";

            fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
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
            assertEquals("org.telegram.ui.Dictation.DictationAsr", ctx.classMap.get(ClassNames.DICTATION_ASR));
            assertEquals("E", ctx.methodMap.get("DictationAsr#isLocalTranscription"));
            assertEquals("r", ctx.fieldMap.get("TranscribeButton#parent"));
            assertEquals("x", ctx.fieldMap.get("TranscribeButton#premium"));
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

    @Test
    public void sharedConfigAndNotificationCenterResolveLinkedListProxyListProxyDataAndProxySettingsChanged() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String scDesc = "Lorg/telegram/messenger/feb;";
        String piDesc = "Leeb;";
        String pdDesc = "Lnv9;";
        String cmDesc = "Lorg/telegram/tgnet/ConnectionsManager;";
        String ncDesc = "Lzk7;";
        String plaDesc = "Lorg/telegram/ui/ProxyListActivity;";

        fix.addString("mainconfig");
        fix.addString("saveIncomingPhotos");
        fix.addString("addObserver allowed only in MAIN thread");

        // ProxyData (nv9): static parse(Uri), static fromPrefs(SharedPreferences), short getter + long getLink()
        ClassSpec pd = fix.addClass(pdDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec pdParse = new MethodSpec(pdDesc, "d", new ProtoSpec(pdDesc, "Landroid/net/Uri;"), 0x0009, null, 2, 1);
        MethodSpec pdFromPrefs = new MethodSpec(pdDesc, "c", new ProtoSpec(pdDesc, "Landroid/content/SharedPreferences;"), 0x0009, null, 2, 1);
        MethodSpec pdShortGetter = new MethodSpec(pdDesc, "a", new ProtoSpec("Ljava/lang/String;"), 0x0001, null, 2, 1);
        MethodSpec pdGetLink = new MethodSpec(pdDesc, "e", new ProtoSpec("Ljava/lang/String;"), 0x0001, null, 2, 1);
        pd.methods.addAll(Arrays.asList(pdParse, pdFromPrefs, pdShortGetter, pdGetLink));

        // ProxyInfo (eeb): field a:Lnv9;, ctor(Lnv9;)
        ClassSpec pi = fix.addClass(piDesc, "Ljava/lang/Object;", 0x0001);
        pi.fields.add(new FieldSpec(piDesc, "a", pdDesc, 0x0001));
        pi.methods.add(new MethodSpec(piDesc, "<init>", new ProtoSpec("V", pdDesc), 0x10001, null, 2, 2));

        // SharedConfig (feb): LinkedList proxyList (Nagram style), currentProxy, addProxy(eeb)->eeb,
        // PLUS two static (ProxyInfo)->V methods: E (setCurrentProxy) and i (deleteProxy calling LinkedList.remove)
        ClassSpec sc = fix.addClass(scDesc, "Ljava/lang/Object;", 0x0001);
        sc.fields.add(new FieldSpec(scDesc, "w1", "Ljava/util/LinkedList;", 0x0009));
        sc.fields.add(new FieldSpec(scDesc, "y1", piDesc, 0x0009));
        MethodSpec scMarker = new MethodSpec(scDesc, "m", new ProtoSpec("V"), 0x0009, null, 2, 0);
        MethodSpec scAdd = new MethodSpec(scDesc, "a", new ProtoSpec(piDesc, piDesc), 0x0009, null, 3, 1);
        MethodSpec scSetCur = new MethodSpec(scDesc, "E", new ProtoSpec("V", piDesc), 0x0009, null, 2, 1);
        MethodSpec scDel = new MethodSpec(scDesc, "i", new ProtoSpec("V", piDesc), 0x0009, null, 3, 1);
        sc.methods.addAll(Arrays.asList(scMarker, scAdd, scSetCur, scDel));
        ClassSpec llStub = fix.addClass("Ljava/util/LinkedList;", "Ljava/lang/Object;", 0x0001);
        llStub.methods.add(new MethodSpec("Ljava/util/LinkedList;", "remove", new ProtoSpec("Z", "Ljava/lang/Object;"), 0x0001, null, 2, 2));

        // ConnectionsManager: setProxySettings(Z, Lnv9;)V
        ClassSpec cm = fix.addClass(cmDesc, "Ljava/lang/Object;", 0x0001);
        cm.methods.add(new MethodSpec(cmDesc, "setProxySettings", new ProtoSpec("V", "Z", pdDesc), 0x0009, null, 2, 2));

        // NotificationCenter (zk7): getGlobalInstance() e(), getInstance(I) f(I), postNotificationName k(I,[Obj;)V, F4/G4
        ClassSpec nc = fix.addClass(ncDesc, "Ljava/lang/Object;", 0x0001);
        nc.fields.add(new FieldSpec(ncDesc, "F4", "I", 0x0009));
        nc.fields.add(new FieldSpec(ncDesc, "G4", "I", 0x0009));
        for (int k = 0; k < 100; k++) {
            nc.fields.add(new FieldSpec(ncDesc, "c" + k, "I", 0x0009));
        }
        MethodSpec ncMarker = new MethodSpec(ncDesc, "b", new ProtoSpec("V"), 0x0001, null, 2, 1);
        MethodSpec ncGlob = new MethodSpec(ncDesc, "e", new ProtoSpec(ncDesc), 0x0009, null, 1, 0);
        MethodSpec ncInst = new MethodSpec(ncDesc, "f", new ProtoSpec(ncDesc, "I"), 0x0009, null, 2, 1);
        MethodSpec ncPost = new MethodSpec(ncDesc, "k", new ProtoSpec("V", "I", "[Ljava/lang/Object;"), 0x0001, null, 4, 3);
        nc.methods.addAll(Arrays.asList(ncMarker, ncGlob, ncInst, ncPost));

        // ProxyListActivity: lambda posting F4 (proxySettingsChanged) + check callback taking ProxyInfo posting G4 (proxyCheckDone)
        ClassSpec pla = fix.addClass(plaDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec plaToggle = new MethodSpec(plaDesc, "g0", new ProtoSpec("V"), 0x0001, null, 4, 1);
        MethodSpec plaCheckCb = new MethodSpec(plaDesc, "cb", new ProtoSpec("V", piDesc, "J"), 0x0009, null, 4, 3);
        pla.methods.addAll(Arrays.asList(plaToggle, plaCheckCb));

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(pdShortGetter);
            cList.add(new short[]{0x0012, 0x0011}); // 2 insns
            mList.add(pdGetLink);
            short[] longLink = new short[24];
            longLink[23] = 0x0011; // return-object
            cList.add(longLink);
            mList.add(scMarker);
            cList.add(insnsConstStrings(new int[]{fix.strIdx.get("mainconfig"), fix.strIdx.get("saveIncomingPhotos")}));
            mList.add(scAdd);
            cList.add(new short[]{
                    0x0062, (short) (int) fix.fieldIdx.get(scDesc + "#w1:Ljava/util/LinkedList;"),
                    0x0011
            });
            mList.add(scSetCur);
            cList.add(new short[]{
                    0x0069, (short) (int) fix.fieldIdx.get(scDesc + "#y1:" + piDesc),
                    0x000e
            });
            int llRemoveIdx = fix.methIdx.get("Ljava/util/LinkedList;#remove[Ljava/lang/Object;]->Z");
            mList.add(scDel);
            cList.add(new short[]{
                    0x0062, (short) (int) fix.fieldIdx.get(scDesc + "#w1:Ljava/util/LinkedList;"),
                    0x006e, (short) llRemoveIdx, 0x0000,
                    0x000e
            });
            mList.add(ncMarker);
            cList.add(insnsConstStrings(new int[]{fix.strIdx.get("addObserver allowed only in MAIN thread")}));
            mList.add(ncPost);
            cList.add(bigNopBody(5));
            int postIdx = fix.methIdx.get(ncDesc + "#k[I, [Ljava/lang/Object;]->V");
            mList.add(plaToggle);
            cList.add(new short[]{
                    0x0060, (short) (int) fix.fieldIdx.get(ncDesc + "#F4:I"),
                    0x006e, (short) postIdx, 0x0000,
                    0x000e
            });
            mList.add(plaCheckCb);
            cList.add(new short[]{
                    0x0060, (short) (int) fix.fieldIdx.get(ncDesc + "#G4:I"),
                    0x006e, (short) postIdx, 0x0000,
                    0x000e
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        SharedConfigResolver.resolveSharedConfigAndBrowser(ctx, scanner, null);
        CoreUtilitiesResolver.resolveCoreUtilities(ctx, scanner);

        assertEquals("eeb", ctx.classMap.get(ClassNames.PROXY_INFO));
        assertEquals("nv9", ctx.classMap.get(ClassNames.PROXY_DATA));
        assertEquals("w1", ctx.fieldMap.get("SharedConfig#proxyList"));
        assertEquals("y1", ctx.fieldMap.get("SharedConfig#currentProxy"));
        assertEquals("a", ctx.methodMap.get("SharedConfig#addProxy"));
        assertEquals("i", ctx.methodMap.get("SharedConfig#deleteProxy"));
        assertEquals("a", ctx.fieldMap.get("ProxyInfo#proxy"));
        assertEquals("d", ctx.methodMap.get("ProxyData#parse"));
        assertEquals("c", ctx.methodMap.get("ProxyData#fromSharedPreferences"));
        assertEquals("e", ctx.methodMap.get("ProxyData#getLink"));
        assertEquals("setProxySettings", ctx.methodMap.get("ConnectionsManager#setProxySettings"));
        assertEquals("e", ctx.methodMap.get("NotificationCenter#getGlobalInstance"));
        assertEquals("F4", ctx.fieldMap.get("NotificationCenter#proxySettingsChanged"));
    }

    @Test
    public void sharedConfigResolverFindsExteraProxyControllerWhenSharedConfigDelegates() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String scDesc = "Lorg/telegram/messenger/SharedConfig;";
        String piDesc = "Lorg/telegram/messenger/SharedConfig$ProxyInfo;";
        String pcDesc = "Lcom/exteragram/messenger/proxy/ProxyController;";

        fix.addString("mainconfig");
        fix.addString("saveIncomingPhotos");

        ClassSpec pi = fix.addClass(piDesc, "Ljava/lang/Object;", 0x0001);
        pi.fields.add(new FieldSpec(piDesc, "checking", "Z", 0x0001));
        pi.fields.add(new FieldSpec(piDesc, "available", "Z", 0x0001));
        pi.fields.add(new FieldSpec(piDesc, "availableCheckTime", "J", 0x0001));

        // SharedConfig has proxyList & currentProxy, but NO addProxy or deleteProxy (ExteraGram/AyuGram layout)
        ClassSpec sc = fix.addClass(scDesc, "Ljava/lang/Object;", 0x0001);
        sc.fields.add(new FieldSpec(scDesc, "proxyList", "Ljava/util/ArrayList;", 0x0009));
        sc.fields.add(new FieldSpec(scDesc, "currentProxy", piDesc, 0x0009));
        MethodSpec scLoad = new MethodSpec(scDesc, "loadProxyList", new ProtoSpec("V"), 0x0009, null, 2, 0);
        sc.methods.add(scLoad);

        // ProxyController singleton with addProxy, removeProxy (metadata-only), and deleteProxy
        ClassSpec pc = fix.addClass(pcDesc, "Ljava/lang/Object;", 0x0001);
        pc.methods.add(new MethodSpec(pcDesc, "getInstance", new ProtoSpec(pcDesc), 0x0009, null, 1, 0));
        pc.methods.add(new MethodSpec(pcDesc, "addProxy", new ProtoSpec(piDesc, piDesc), 0x0001, null, 2, 2));
        pc.methods.add(new MethodSpec(pcDesc, "removeProxy", new ProtoSpec("V", piDesc), 0x0001, null, 2, 2));
        pc.methods.add(new MethodSpec(pcDesc, "deleteProxy", new ProtoSpec("V", piDesc), 0x0001, null, 2, 2));

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(scLoad);
            cList.add(insnsConstStrings(new int[]{fix.strIdx.get("mainconfig"), fix.strIdx.get("saveIncomingPhotos")}));
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        SharedConfigResolver.resolveSharedConfigAndBrowser(ctx, scanner, null);

        assertEquals("org.telegram.messenger.SharedConfig$ProxyInfo", ctx.classMap.get(ClassNames.PROXY_INFO));
        assertEquals("proxyList", ctx.fieldMap.get("SharedConfig#proxyList"));
        assertEquals("currentProxy", ctx.fieldMap.get("SharedConfig#currentProxy"));
        assertNull(ctx.methodMap.get("SharedConfig#addProxy"));
        assertNull(ctx.methodMap.get("SharedConfig#deleteProxy"));
        assertEquals("com.exteragram.messenger.proxy.ProxyController", ctx.classMap.get(ClassNames.PROXY_CONTROLLER));
        assertEquals("getInstance", ctx.methodMap.get("ProxyController#getInstance"));
        assertEquals("addProxy", ctx.methodMap.get("ProxyController#addProxy"));
        assertEquals("deleteProxy", ctx.methodMap.get("ProxyController#deleteProxy"));
    }

    @Test
    public void localeAndProfileResolversFindStatusFormattersSwappedDateAndProfileStatusText() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String lcDesc = "Ljw5;";
        String userDesc = "Lorg/telegram/tgnet/TLRPC$User;";
        String stvDesc = "Lorg/telegram/ui/ActionBar/SimpleTextView;";
        String animStvDesc = "Lkn8;";
        String paDesc = "Lorg/telegram/ui/ProfileActivity;";

        fix.addString("LanguageName");
        fix.addString("Online");
        fix.addString("Lately");
        fix.addClass(userDesc, "Ljava/lang/Object;", 0x0001);

        // LocaleController (Telegraph-style swapped formatDateOnline([Z, J) + Cherrygram-style dual formatUserStatus)
        ClassSpec lc = fix.addClass(lcDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec lcInst = new MethodSpec(lcDesc, "D0", new ProtoSpec(lcDesc), 0x0009, null, 1, 0);
        MethodSpec lcMarker = new MethodSpec(lcDesc, "m0", new ProtoSpec("V"), 0x0001, null, 2, 1);
        MethodSpec lcFmtDate = new MethodSpec(lcDesc, "u", new ProtoSpec("Ljava/lang/String;", "[Z", "J"), 0x0009, null, 4, 3);
        MethodSpec lcFmtStatusAlt = new MethodSpec(lcDesc, "c0", new ProtoSpec("Ljava/lang/String;", "I", userDesc, "[Z", "[Z"), 0x0009, null, 5, 4);
        MethodSpec lcFmtStatusMain = new MethodSpec(lcDesc, "b0", new ProtoSpec("Ljava/lang/String;", "I", userDesc, "[Z", "[Z"), 0x0009, null, 5, 4);
        lc.methods.addAll(Arrays.asList(lcInst, lcMarker, lcFmtDate, lcFmtStatusAlt, lcFmtStatusMain));

        // SimpleTextView + Animated subclass + ProfileActivity with [t6, S6, R6] CharSequence reads in n4()
        ClassSpec stv = fix.addClass(stvDesc, "Landroid/view/View;", 0x0001);
        stv.fields.add(new FieldSpec(stvDesc, "textPaint", "Landroid/text/TextPaint;", 0x0001));
        stv.methods.add(new MethodSpec(stvDesc, "getText", new ProtoSpec("Ljava/lang/CharSequence;"), 0x0001, null, 1, 1));
        stv.methods.add(new MethodSpec(stvDesc, "setText", new ProtoSpec("Z", "Ljava/lang/CharSequence;"), 0x0001, null, 2, 2));
        stv.methods.add(new MethodSpec(stvDesc, "setTextColor", new ProtoSpec("V", "I"), 0x0001, null, 2, 2));

        ClassSpec animStv = fix.addClass(animStvDesc, stvDesc, 0x0001);
        MethodSpec animSet = new MethodSpec(animStvDesc, "o", new ProtoSpec("Z", "Ljava/lang/CharSequence;", "Z"), 0x0001, null, 3, 3);
        animStv.methods.add(animSet);

        ClassSpec pa = fix.addClass(paDesc, "Ljava/lang/Object;", 0x0001);
        pa.fields.add(new FieldSpec(paDesc, "r", animStvDesc, 0x0001));
        pa.fields.add(new FieldSpec(paDesc, "t6", "Ljava/lang/CharSequence;", 0x0001));
        pa.fields.add(new FieldSpec(paDesc, "S6", "Ljava/lang/CharSequence;", 0x0001));
        pa.fields.add(new FieldSpec(paDesc, "R6", "Ljava/lang/CharSequence;", 0x0001));
        MethodSpec paUpdOnline = new MethodSpec(paDesc, "n4", new ProtoSpec("V"), 0x0001, null, 4, 1);
        pa.methods.add(paUpdOnline);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(lcMarker);
            cList.add(insnsConstStrings(new int[]{fix.strIdx.get("LanguageName")}));
            int uIdx = fix.methIdx.get(lcDesc + "#u[[Z, J]->Ljava/lang/String;");
            mList.add(lcFmtStatusMain);
            cList.add(new short[]{
                    0x001a, (short) (int) fix.strIdx.get("Online"),
                    0x001a, (short) (int) fix.strIdx.get("Lately"),
                    0x0071, (short) uIdx, 0x0000,
                    0x0011
            });
            int animSetIdx = fix.methIdx.get(animStvDesc + "#o[Ljava/lang/CharSequence;, Z]->Z");
            mList.add(paUpdOnline);
            cList.add(new short[]{
                    0x0054, (short) (int) fix.fieldIdx.get(paDesc + "#r:" + animStvDesc),
                    0x0054, (short) (int) fix.fieldIdx.get(paDesc + "#t6:Ljava/lang/CharSequence;"),
                    0x0054, (short) (int) fix.fieldIdx.get(paDesc + "#S6:Ljava/lang/CharSequence;"),
                    0x0054, (short) (int) fix.fieldIdx.get(paDesc + "#R6:Ljava/lang/CharSequence;"),
                    0x006e, (short) animSetIdx, 0x0000,
                    0x000e
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        LocaleResolver.resolveLocaleController(ctx, scanner, null);
        ProfileResolver.resolveProfileActivity(ctx, scanner, null);

        assertEquals("b0", ctx.methodMap.get("LocaleController#formatUserStatus"));
        assertEquals("u", ctx.methodMap.get("LocaleController#formatDateOnline"));
        assertEquals("r", ctx.fieldMap.get("ProfileActivity#onlineTextView"));
        assertEquals("n4", ctx.methodMap.get("ProfileActivity#updateOnlineTextView"));
        assertEquals("R6", ctx.fieldMap.get("ProfileActivity#profileStatusText"));
    }

    @Test
    public void resolvesFileTransferGuardsAndR8InlinedMergedPriorityQueue() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String bcDesc = "Lpg0;";
        String ucDesc = "Lnic;";
        String flDesc = "Lze4;";
        String floDesc = "Lje4;";
        String fuoDesc = "Lqg4;";
        String pqDesc = "Lbf4;";
        String runDesc = "Laf4;";
        String utilDesc = "Lorg/telegram/messenger/Utilities;";
        String dqDesc = "Lvq3;";
        String tlMsgDesc = "Lorg/telegram/tgnet/TLRPC$Message;";
        String tlObjDesc = "Lorg/telegram/tgnet/TLObject;";

        fix.addString("create load operation fileName=");
        fix.addString("_uploaded");
        fix.addString("_size");

        fix.addClass(bcDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(tlMsgDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(tlObjDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(dqDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec util = fix.addClass(utilDesc, "Ljava/lang/Object;", 0x0001);
        util.fields.add(new FieldSpec(utilDesc, "d", dqDesc, 0x0009));

        ClassSpec uc = fix.addClass(ucDesc, bcDesc, 0x0001);
        MethodSpec ucIsPrem = new MethodSpec(ucDesc, "p", new ProtoSpec("Z"), 0x0001, null, 2, 1);
        uc.methods.add(ucIsPrem);

        // FileLoader (ze4) with checkUploadFileSize(IJ)Z = n and [Lbf4; queue array
        ClassSpec fl = fix.addClass(flDesc, bcDesc, 0x0001);
        fl.fields.add(new FieldSpec(flDesc, "b", "[" + pqDesc, 0x0001));
        MethodSpec flInst = new MethodSpec(flDesc, "H", new ProtoSpec(flDesc, "I"), 0x0009, null, 2, 1);
        MethodSpec flMarker = new MethodSpec(flDesc, "m0", new ProtoSpec("V"), 0x0001, null, 2, 1);
        MethodSpec flCheckSize = new MethodSpec(flDesc, "n", new ProtoSpec("Z", "I", "J"), 0x0009, null, 4, 3);
        fl.methods.addAll(Arrays.asList(flInst, flMarker, flCheckSize));

        // FileLoadOperation (je4): >=15 ints, >=4 Files, >=20 methods, pause() = j()V
        ClassSpec flo = fix.addClass(floDesc, "Ljava/lang/Object;", 0x0001);
        for (int i = 0; i < 16; i++) {
            flo.fields.add(new FieldSpec(floDesc, "i" + i, "I", 0x0001));
        }
        for (int i = 0; i < 4; i++) {
            flo.fields.add(new FieldSpec(floDesc, "f" + i, "Ljava/io/File;", 0x0001));
        }
        flo.fields.add(new FieldSpec(floDesc, "Z", "Z", 0x0001));
        flo.fields.add(new FieldSpec(floDesc, "g1", "J", 0x0001));
        MethodSpec floPause = new MethodSpec(floDesc, "j", new ProtoSpec("V"), 0x0001, null, 4, 1);
        flo.methods.add(floPause);
        for (int i = 0; i < 20; i++) {
            flo.methods.add(new MethodSpec(floDesc, "dummy" + i, new ProtoSpec("V", "I"), 0x0001, null, 2, 2));
        }

        // FileUploadOperation (qg4): startUploadRequest() = d()V (>400 insns)
        ClassSpec fuo = fix.addClass(fuoDesc, "Ljava/lang/Object;", 0x0001);
        fuo.fields.add(new FieldSpec(fuoDesc, "h", "I", 0x0001));
        MethodSpec fuoMarker = new MethodSpec(fuoDesc, "f", new ProtoSpec("V"), 0x0001, null, 2, 1);
        MethodSpec fuoStart = new MethodSpec(fuoDesc, "d", new ProtoSpec("V"), 0x0001, null, 2, 1);
        fuo.methods.addAll(Arrays.asList(fuoMarker, fuoStart));

        // R8 horizontally merged FileLoaderPriorityQueue (bf4) with widened Object fields
        ClassSpec pq = fix.addClass(pqDesc, "Ljava/lang/Object;", 0x0001);
        pq.fields.add(new FieldSpec(pqDesc, "d", "Ljava/lang/Object;", 0x0001)); // allOperations
        pq.fields.add(new FieldSpec(pqDesc, "f", "Ljava/lang/Object;", 0x0001)); // workerQueue
        pq.fields.add(new FieldSpec(pqDesc, "g", "Ljava/lang/Object;", 0x0001)); // checkVisibleStoryRunnable
        pq.fields.add(new FieldSpec(pqDesc, "h", "Ljava/lang/Object;", 0x0001)); // checkOperationsRunnable
        MethodSpec pqAdd = new MethodSpec(pqDesc, "a", new ProtoSpec("V", floDesc), 0x0001, null, 3, 2);
        MethodSpec pqCheckOps = new MethodSpec(pqDesc, "b", new ProtoSpec("V", "Z"), 0x0001, null, 3, 2);
        pq.methods.addAll(Arrays.asList(pqAdd, pqCheckOps));

        // R8-inlined CheckOperationsRunnable (af4)
        ClassSpec runner = fix.addClass(runDesc, "Ljava/lang/Object;", 0x0001);
        runner.fields.add(new FieldSpec(runDesc, "a", "B", 0x0001));
        runner.fields.add(new FieldSpec(runDesc, "b", pqDesc, 0x0001));
        MethodSpec runnerRun = new MethodSpec(runDesc, "run", new ProtoSpec("V"), 0x0001, null, 3, 1);
        runner.methods.add(runnerRun);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(flMarker);
            cList.add(insnsConstStrings(new int[]{fix.strIdx.get("create load operation fileName=")}));

            mList.add(flCheckSize);
            cList.add(new short[]{
                    0x006e, (short) (int) fix.methIdx.get(ucDesc + "#p[]->Z"), 0x0000,
                    0x000f
            });

            // pause() body: reads Utilities.d, writes Z (Z) and g1 (J), 12 code units
            mList.add(floPause);
            cList.add(new short[]{
                    0x0062, (short) (int) fix.fieldIdx.get(utilDesc + "#d:" + dqDesc),
                    0x005c, (short) (int) fix.fieldIdx.get(floDesc + "#Z:Z"),
                    0x005a, (short) (int) fix.fieldIdx.get(floDesc + "#g1:J"),
                    0x0000, 0x0000, 0x0000, 0x0000, 0x0000,
                    0x000e
            });

            mList.add(fuoMarker);
            cList.add(insnsConstStrings(new int[]{fix.strIdx.get("_uploaded"), fix.strIdx.get("_size")}));

            mList.add(fuoStart);
            cList.add(bigNopBody(420));

            // pq.a(FileLoadOperation) reads ONLY d (allOperations)
            mList.add(pqAdd);
            cList.add(new short[]{
                    0x0054, (short) (int) fix.fieldIdx.get(pqDesc + "#d:Ljava/lang/Object;"),
                    0x000e
            });

            // pq.b(Z) reads f (workerQueue) and h (checkOperationsRunnable) and invokes af4.run()
            mList.add(pqCheckOps);
            cList.add(new short[]{
                    0x0054, (short) (int) fix.fieldIdx.get(pqDesc + "#f:Ljava/lang/Object;"),
                    0x0054, (short) (int) fix.fieldIdx.get(pqDesc + "#h:Ljava/lang/Object;"),
                    0x006e, (short) (int) fix.methIdx.get(runDesc + "#run[]->V"), 0x0000,
                    0x000e
            });

            // af4.run() reads b, queue.d, queue.f, queue.g (NOT queue.h) and invokes je4.j()
            mList.add(runnerRun);
            cList.add(new short[]{
                    0x0054, (short) (int) fix.fieldIdx.get(runDesc + "#b:" + pqDesc),
                    0x0054, (short) (int) fix.fieldIdx.get(pqDesc + "#d:Ljava/lang/Object;"),
                    0x0054, (short) (int) fix.fieldIdx.get(pqDesc + "#f:Ljava/lang/Object;"),
                    0x0054, (short) (int) fix.fieldIdx.get(pqDesc + "#g:Ljava/lang/Object;"),
                    0x006e, (short) (int) fix.methIdx.get(floDesc + "#j[]->V"), 0x0000,
                    0x000e
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.USER_CONFIG, ucDesc);
        ctx.addMethod("UserConfig", "isPremium", "p");

        ControllersResolver.resolveControllers(ctx, scanner, bcDesc, null, null, null);
        CoreUtilitiesResolver.resolveCoreUtilities(ctx, scanner);
        MediaResolver.resolveFileUploadOperation(ctx, scanner);

        assertEquals("n", ctx.methodMap.get("FileLoader#checkUploadFileSize"));
        assertEquals("d", ctx.methodMap.get("FileUploadOperation#startUploadRequest"));
        assertEquals("j", ctx.methodMap.get("FileLoadOperation#pause"));
        assertEquals("bf4", ctx.classMap.get(ClassNames.FILE_LOADER_PRIORITY_QUEUE));
        assertEquals("d", ctx.fieldMap.get("FileLoaderPriorityQueue#allOperations"));
        assertEquals("af4", ctx.classMap.get(ClassNames.FILE_LOADER_PRIORITY_QUEUE_RUNNABLE));
        assertEquals("b", ctx.fieldMap.get("FileLoaderPriorityQueue$CheckOperationsRunnable#queue"));
        assertEquals("h", ctx.fieldMap.get("FileLoaderPriorityQueue#checkOperationsRunnable"));
    }

    @Test
    public void resolveNullgramGeneralSettingActivitySkipsEarlierConfigClassShadow() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String sHidePhone = fix.addString("hidePhone");
        String sShowExact = fix.addString("showExactNumber");
        String sHideStories = fix.addString("hideStories");

        String bfDesc = "Lorg/telegram/ui/ActionBar/BaseFrag;";
        String baseActDesc = "Lbase/NullBase;";
        // Lny2; sorts BEFORE Lpq5; and carries the exact same strings without extending BaseFragment
        String cfgDesc = "Lny2;";
        String genDesc = "Lpq5;";

        fix.addClass(bfDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(baseActDesc, bfDesc, 0x0001);
        ClassSpec cfgCls = fix.addClass(cfgDesc, "Ljava/lang/Object;", 0x0001);
        ClassSpec genCls = fix.addClass(genDesc, baseActDesc, 0x0001);

        MethodSpec cfgInit = new MethodSpec(cfgDesc, "<clinit>", new ProtoSpec("V"), 0x10008, null, 2, 0);
        MethodSpec genRows = new MethodSpec(genDesc, "a", new ProtoSpec("V"), 0x0001, null, 2, 1);
        cfgCls.methods.add(cfgInit);
        genCls.methods.add(genRows);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            int[] idx = new int[]{
                    fix.strIdx.get(sHidePhone),
                    fix.strIdx.get(sShowExact),
                    fix.strIdx.get(sHideStories)
            };
            mList.add(cfgInit);
            cList.add(insnsConstStrings(idx));
            mList.add(genRows);
            cList.add(insnsConstStrings(idx));
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        String savedPkg = com.magiii.televipnext.core.utils.Utils.pkgName;
        try {
            com.magiii.televipnext.core.utils.Utils.pkgName = "top.qwq2333.nullgram";
            ClientNativeSettingsResolver.resolveClientNativeSettings(ctx, scanner, bfDesc);
        } finally {
            com.magiii.televipnext.core.utils.Utils.pkgName = savedPkg;
        }

        assertEquals("pq5", ctx.classMap.get("top.qwq2333.nullgram.activity.GeneralSettingActivity"));
    }

    @Test
    public void schemaVersionBumpedFor25ClientAuditFixes() throws Exception {
        java.lang.reflect.Field f = AutoMappingResolver.class.getDeclaredField("SCHEMA_VERSION");
        f.setAccessible(true);
        assertTrue("Expected SCHEMA_VERSION >= 243", f.getInt(null) >= 243);
    }

    @Test
    public void mappingContextHasClassAcceptsEmptyR8StrippedInterface() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String emptyIface = "Lj99;";
        fix.addClass(emptyIface, "Ljava/lang/Object;", 0x0601);
        DexScanner scanner = fix.buildAndOpen(new ArrayList<>(), new ArrayList<>());
        assertTrue(MappingContext.hasClass(scanner, emptyIface));
        assertFalse(MappingContext.hasClass(scanner, "Lmissing/NoSuchClass;"));
    }

    @Test
    public void loginAuthResolverRejectsSafetyNetKeyAndSupportsCharAppIdAndOneHopGetter() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseFrag = "Lorg/telegram/ui/ActionBar/BaseFragment;";
        String loginAct = "Lorg/telegram/ui/LoginActivity;";
        String payView = "Lorg/telegram/ui/LoginActivity$LoginActivitySmsView;";
        String phoneView = "Lorg/telegram/ui/LoginActivity$PhoneView;";
        String buildVars = "Lorg/telegram/messenger/BuildVars;";
        String sendCode = "Lorg/telegram/tgnet/TLRPC$TL_auth_sendCode;";

        fix.addClass(baseFrag, "Ljava/lang/Object;", 0x0001);
        ClassSpec la = fix.addClass(loginAct, baseFrag, 0x0001);
        MethodSpec laCtor = new MethodSpec(loginAct, "<init>", new ProtoSpec("V"), 0x10001, new short[]{0x000e}, 1, 1);
        la.methods.add(laCtor);
        ClassSpec pv = fix.addClass(payView, "Landroid/widget/LinearLayout;", 0x0001);
        MethodSpec pvCtor = new MethodSpec(payView, "<init>", new ProtoSpec("V", loginAct, "Landroid/content/Context;"), 0x10001, new short[]{0x000e}, 3, 3);
        pv.methods.add(pvCtor);
        ClassSpec ph = fix.addClass(phoneView, "Landroid/widget/LinearLayout;", 0x0001);
        MethodSpec phCtor = new MethodSpec(phoneView, "<init>", new ProtoSpec("V", loginAct, "Landroid/content/Context;"), 0x10001, new short[]{0x000e}, 3, 3);
        ph.methods.add(phCtor);

        ClassSpec bv = fix.addClass(buildVars, "Ljava/lang/Object;", 0x0001);
        bv.fields.add(new FieldSpec(buildVars, "SAFETYNET_KEY", "Ljava/lang/String;", 0x0009));
        bv.fields.add(new FieldSpec(buildVars, "c", "C", 0x0009));
        bv.fields.add(new FieldSpec(buildVars, "d", "Ljava/lang/String;", 0x0009));

        ClassSpec sc = fix.addClass(sendCode, "Ljava/lang/Object;", 0x0001);
        sc.fields.add(new FieldSpec(sendCode, "api_id", "I", 0x0001));

        // Only reads SAFETYNET_KEY + char c + String d, writes TL_auth_sendCode.api_id
        MethodSpec onNext = new MethodSpec(phoneView, "onNextPressed", new ProtoSpec("V"), 0x0001, null, 2, 1);
        ph.methods.add(onNext);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(laCtor); cList.add(laCtor.insns);
            mList.add(pvCtor); cList.add(pvCtor.insns);
            mList.add(phCtor); cList.add(phCtor.insns);
            int fSafety = fix.fieldIdx.get(buildVars + "#SAFETYNET_KEY:Ljava/lang/String;");
            int fC = fix.fieldIdx.get(buildVars + "#c:C");
            int fD = fix.fieldIdx.get(buildVars + "#d:Ljava/lang/String;");
            int fApiId = fix.fieldIdx.get(sendCode + "#api_id:I");
            mList.add(onNext);
            cList.add(new short[]{
                    0x0062, (short) fSafety,
                    0x0065, (short) fC,
                    0x0062, (short) fD,
                    0x1059, (short) fApiId,
                    0x000e
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.TL_AUTH_SEND_CODE, sendCode);
        LoginAuthResolver.resolveLoginAndAuth(ctx, scanner, baseFrag, buildVars);
        assertEquals("c", ctx.fieldMap.get("BuildVars#APP_ID"));
        assertEquals("d", ctx.fieldMap.get("BuildVars#APP_HASH"));
    }

    @Test
    public void chatPinnedMessageViewAnchorsFromUpdateAndIgnoresEarlierFalseFrameLayout() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String chatAct = "Lorg/telegram/ui/ChatActivity;";
        String fakeFl = "Lorg/telegram/ui/FakeFrame;";
        String pinnedFl = "Lorg/telegram/ui/PinnedFrame;";
        fix.addClass(fakeFl, "Landroid/widget/FrameLayout;", 0x0001);
        fix.addClass(pinnedFl, "Landroid/widget/FrameLayout;", 0x0001);
        ClassSpec ca = fix.addClass(chatAct, "Ljava/lang/Object;", 0x0001);
        ca.fields.add(new FieldSpec(chatAct, "hashtagHistoryView", fakeFl, 0x0002));
        ca.fields.add(new FieldSpec(chatAct, "pinnedMessageView", pinnedFl, 0x0002));

        // Alphabetically earlier method writing hashtagHistoryView
        MethodSpec fakeCreate = new MethodSpec(chatAct, "a", new ProtoSpec("V"), 0x0002, null, 2, 1);
        // Real createPinnedMessageView called by updatePinnedMessageView
        MethodSpec realCreate = new MethodSpec(chatAct, "z", new ProtoSpec("V"), 0x0002, null, 2, 1);
        MethodSpec upd = new MethodSpec(chatAct, "updatePinnedMessageView", new ProtoSpec("V", "Z", "I"), 0x0002, null, 3, 3);
        ca.methods.add(fakeCreate);
        ca.methods.add(realCreate);
        ca.methods.add(upd);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            int fFake = fix.fieldIdx.get(chatAct + "#hashtagHistoryView:" + fakeFl);
            int fPinned = fix.fieldIdx.get(chatAct + "#pinnedMessageView:" + pinnedFl);
            int mRealCreate = fix.methIdx.get(chatAct + "#z" + TinyDexFixture.protoKey(realCreate.proto));
            mList.add(fakeCreate);
            cList.add(new short[]{0x105b, (short) fFake, 0x000e});
            mList.add(realCreate);
            cList.add(new short[]{0x105b, (short) fPinned, 0x000e});
            mList.add(upd);
            cList.add(new short[]{
                    0x1054, (short) fPinned,
                    0x1070, (short) mRealCreate, 0x0000,
                    0x000e
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        com.magiii.televipnext.telegram.obfuscate.auto.ui.UiChatResolver.resolveChatPinnedMessageView(ctx, scanner, chatAct);
        assertEquals("updatePinnedMessageView", ctx.methodMap.get("ChatActivity#updatePinnedMessageView"));
        assertEquals("z", ctx.methodMap.get("ChatActivity#createPinnedMessageView"));
        assertEquals("pinnedMessageView", ctx.fieldMap.get("ChatActivity#pinnedMessageView"));
    }
}
