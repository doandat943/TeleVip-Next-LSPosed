package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.FieldSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ChatActivityResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ThemeResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.ProfileResolver;

import org.junit.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Synthetic obfuscated-DEX verification for Unit E AutoMapping targets:
 * {@code ChatActivity#showMessagesSearchListView}, {@code ProfileActivity#onMemberClick},
 * {@code ItemOptions#makeOptions}, {@code ChatUsersActivity} + fields,
 * {@code TLRPC$ChannelParticipant#peer}, and {@code BaseFragment#removeSelfFromStackBool}.
 */
public class SenderFilterMappingTest {

    @Test
    public void resolvesShowMessagesSearchListViewAndSearchTriggersInObfuscatedChatActivity() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String chatActDesc = "Lvr1;";
        String userDesc = "Lusr0;";
        String chatDesc = "Lcht0;";
        String msgObjDesc = "Ls07;";
        String msgDesc = "Lmsg0;";
        String listViewDesc = "Lrn1;";
        String searchAdapterDesc = "Lb97;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/util/ArrayList;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(userDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(chatDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec viewCls = fix.classes.get(0);
        MethodSpec viewGetHeight = new MethodSpec("Landroid/view/View;", "getHeight", new ProtoSpec("I"), 0x0001,
                new short[]{0x0012, 0x000f}, 2, 1);
        viewCls.methods.add(viewGetHeight);

        ClassSpec arrList = fix.classes.get(1);
        MethodSpec arrGet = new MethodSpec("Ljava/util/ArrayList;", "get", new ProtoSpec("Ljava/lang/Object;", "I"), 0x0001,
                new short[]{0x0012, 0x0011}, 2, 2);
        arrList.methods.add(arrGet);

        ClassSpec msgCls = fix.addClass(msgDesc, "Ljava/lang/Object;", 0x0001);
        msgCls.fields.add(new FieldSpec(msgDesc, "mId", "I", 0x0001));

        ClassSpec moCls = fix.addClass(msgObjDesc, "Ljava/lang/Object;", 0x0001);
        moCls.fields.add(new FieldSpec(msgObjDesc, "k", msgDesc, 0x0001));

        fix.addClass(listViewDesc, "Landroid/view/View;", 0x0001);

        ClassSpec adapterCls = fix.addClass(searchAdapterDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec adapterGetItem = new MethodSpec(searchAdapterDesc, "E", new ProtoSpec("Ljava/lang/Object;", "I"), 0x0001,
                new short[]{0x0012, 0x0011}, 2, 2);
        adapterCls.methods.add(adapterGetItem);

        ClassSpec ca = fix.addClass(chatActDesc, "Ljava/lang/Object;", 0x0001);
        ca.fields.add(new FieldSpec(chatActDesc, "A0", listViewDesc, 0x0001));
        ca.fields.add(new FieldSpec(chatActDesc, "b4", searchAdapterDesc, 0x0001));

        MethodSpec openUser = new MethodSpec(chatActDesc, "Ca", new ProtoSpec("V", userDesc), 0x0001,
                new short[]{0x000e}, 2, 2);
        MethodSpec openChat = new MethodSpec(chatActDesc, "Aa", new ProtoSpec("V", chatDesc), 0x0001,
                new short[]{0x000e}, 2, 2);
        MethodSpec showList = new MethodSpec(chatActDesc, "oc", new ProtoSpec("V", "Z"), 0x0001, null, 4, 2);
        // Decoy (Z)V of similar size that lacks chatListView + Message.id reads
        MethodSpec decoy = new MethodSpec(chatActDesc, "zz", new ProtoSpec("V", "Z"), 0x0001, null, 4, 2);
        ca.methods.add(openUser);
        ca.methods.add(openChat);
        ca.methods.add(showList);
        ca.methods.add(decoy);

        fix.delayedCode.add(() -> {
            int fChatLv = fix.fieldIdx.get(chatActDesc + "#A0:" + listViewDesc);
            int fMoOwner = fix.fieldIdx.get(msgObjDesc + "#k:" + msgDesc);
            int fMsgId = fix.fieldIdx.get(msgDesc + "#mId:I");
            int mGetHeight = fix.methIdx.get("Landroid/view/View;#getHeight" + TinyDexFixture.protoKey(viewGetHeight.proto));
            int mArrGet = fix.methIdx.get("Ljava/util/ArrayList;#get" + TinyDexFixture.protoKey(arrGet.proto));
            int mAdapterGet = fix.methIdx.get(searchAdapterDesc + "#E" + TinyDexFixture.protoKey(adapterGetItem.proto));

            short[] code = new short[130];
            int p = 0;
            code[p++] = 0x0054; code[p++] = (short) fChatLv;
            code[p++] = 0x0054; code[p++] = (short) fMoOwner;
            code[p++] = 0x0052; code[p++] = (short) fMsgId;
            code[p++] = 0x106e; code[p++] = (short) mGetHeight; code[p++] = 0x0000;
            code[p++] = 0x206e; code[p++] = (short) mArrGet; code[p++] = 0x0010;
            code[p++] = 0x206e; code[p++] = (short) mAdapterGet; code[p++] = 0x0010;
            // Pad with nop (0x0000) to reach realistic 130-unit size, ending with return-void (0x000e)
            code[code.length - 1] = 0x000e;
            showList.insns = code;

            short[] decoyCode = new short[130];
            decoyCode[decoyCode.length - 1] = 0x000e;
            decoy.insns = decoyCode;
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        ctx.addClass(ClassNames.TLRPC_USER, userDesc);
        ctx.addClass(ClassNames.TLRPC_CHAT, chatDesc);
        ctx.addClass(ClassNames.MESSAGE_OBJECT, msgObjDesc);
        ctx.addClass(ClassNames.MESSAGE, msgDesc);
        ctx.addField("MessageObject", "messageOwner", "k");
        ctx.addField("TLRPC$Message", "id", "mId");
        ctx.addField("ChatActivity", "chatListView", "A0");

        ChatActivityResolver.resolveChatActivitySearchMethods(ctx, scanner, chatActDesc);

        assertEquals("Ca", ctx.methodMap.get("ChatActivity#openSearchWithUser"));
        assertEquals("Aa", ctx.methodMap.get("ChatActivity#openSearchWithChat"));
        assertEquals("oc", ctx.methodMap.get("ChatActivity#showMessagesSearchListView"));
        assertTrue(ctx.missedSymbols.isEmpty());
    }

    @Test
    public void resolvesMemberMenuAndStackRemovalTargetsInObfuscatedDex() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String bfDesc = "Lre0;";
        String ablDesc = "Lorg/telegram/ui/ActionBar/ActionBarLayout;";
        String navIfaceDesc = "Lfm5;";
        String dlgSubDesc = "Ldv0;";
        String tlObjDesc = "Lxkb;";
        String peerDesc = "Lxnb;";
        String chatDesc = "Lcht1;";
        String chatPartDesc = "Lnlb;";
        String chanPartDesc = "Lhlb;";
        String ioDesc = "Loq5;";
        String mcDesc = "Lmc0;";
        String profDesc = "Lorg/telegram/ui/ProfileActivity;";
        String cuaDesc = "Lld2;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/app/Dialog;", "Ljava/lang/Object;", 0x0001);
        ClassSpec dlgSub = fix.addClass(dlgSubDesc, "Landroid/app/Dialog;", 0x0001);
        MethodSpec dlgDismiss = new MethodSpec(dlgSubDesc, "dismiss", new ProtoSpec("V"), 0x0001,
                new short[]{0x000e}, 1, 1);
        dlgSub.methods.add(dlgDismiss);

        fix.addClass(tlObjDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(peerDesc, tlObjDesc, 0x0001);
        fix.addClass(chatDesc, tlObjDesc, 0x0001);
        fix.addClass(chatPartDesc, tlObjDesc, 0x0001);

        ClassSpec chanPart = fix.addClass(chanPartDesc, tlObjDesc, 0x0001);
        chanPart.fields.add(new FieldSpec(chanPartDesc, "a", peerDesc, 0x0001));

        ClassSpec navIface = fix.addClass(navIfaceDesc, "Ljava/lang/Object;", 0x0601);
        MethodSpec navRemove = new MethodSpec(navIfaceDesc, "j0", new ProtoSpec("V", bfDesc, "Z"), 0x0401,
                null, 0, 0);
        navIface.methods.add(navRemove);

        ClassSpec abl = fix.addClass(ablDesc, "Ljava/lang/Object;", 0x0001);
        abl.interfaces.add(navIfaceDesc);
        MethodSpec ablRemove = new MethodSpec(ablDesc, "j0", new ProtoSpec("V", bfDesc, "Z"), 0x0001,
                new short[]{0x000e}, 3, 3);
        abl.methods.add(ablRemove);

        ClassSpec bf = fix.addClass(bfDesc, "Ljava/lang/Object;", 0x0001);
        bf.fields.add(new FieldSpec(bfDesc, "s", navIfaceDesc, 0x0001));
        bf.fields.add(new FieldSpec(bfDesc, "P", dlgSubDesc, 0x0001));
        MethodSpec remSelf = new MethodSpec(bfDesc, "h2", new ProtoSpec("V", "Z"), 0x0001, null, 3, 2);
        bf.methods.add(remSelf);

        ClassSpec io = fix.addClass(ioDesc, "Ljava/lang/Object;", 0x0001);
        // Two static (BaseFragment, View) -> ItemOptions factories; ProfileActivity#onMemberClick calls K
        MethodSpec ioMake = new MethodSpec(ioDesc, "K", new ProtoSpec(ioDesc, bfDesc, "Landroid/view/View;"), 0x0009,
                new short[]{0x0012, 0x0011}, 2, 2);
        MethodSpec ioMakeSwipe = new MethodSpec(ioDesc, "L", new ProtoSpec(ioDesc, bfDesc, "Landroid/view/View;"), 0x0009,
                new short[]{0x0012, 0x0011}, 2, 2);
        MethodSpec ioShow = new MethodSpec(ioDesc, "c0", new ProtoSpec(ioDesc), 0x0001,
                new short[]{0x0011}, 1, 1);
        io.methods.add(ioMake);
        io.methods.add(ioMakeSwipe);
        io.methods.add(ioShow);

        ClassSpec mc = fix.addClass(mcDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec mcGetChat = new MethodSpec(mcDesc, "gC", new ProtoSpec(chatDesc, "Ljava/lang/Long;"), 0x0001,
                new short[]{0x0012, 0x0011}, 2, 2);
        mc.methods.add(mcGetChat);

        ClassSpec prof = fix.addClass(profDesc, bfDesc, 0x0001);
        MethodSpec onMemberClick = new MethodSpec(profDesc, "q",
                new ProtoSpec("Z", chatPartDesc, "Z", "Z", "Landroid/view/View;"), 0x0001, null, 5, 5);
        prof.methods.add(onMemberClick);

        ClassSpec cua = fix.addClass(cuaDesc, bfDesc, 0x0001);
        cua.fields.add(new FieldSpec(cuaDesc, "n", chatDesc, 0x0001));
        cua.fields.add(new FieldSpec(cuaDesc, "N", "J", 0x0001));
        cua.fields.add(new FieldSpec(cuaDesc, "s", "Z", 0x0001));
        cua.fields.add(new FieldSpec(cuaDesc, "e1", "I", 0x0001));
        cua.fields.add(new FieldSpec(cuaDesc, "O", "I", 0x0001));
        MethodSpec cuaCreate = new MethodSpec(cuaDesc, "onF", new ProtoSpec("Z"), 0x0001, null, 4, 1);
        MethodSpec cuaMenu = new MethodSpec(cuaDesc, "i0",
                new ProtoSpec("Z", tlObjDesc, "Z", "Landroid/view/View;"), 0x0001, null, 5, 4);
        cua.methods.add(cuaCreate);
        cua.methods.add(cuaMenu);

        fix.delayedCode.add(() -> {
            int fBfPl = fix.fieldIdx.get(bfDesc + "#s:" + navIfaceDesc);
            int fBfDlg = fix.fieldIdx.get(bfDesc + "#P:" + dlgSubDesc);
            int mDlgDismiss = fix.methIdx.get(dlgSubDesc + "#dismiss" + TinyDexFixture.protoKey(dlgDismiss.proto));
            int mAblRem = fix.methIdx.get(ablDesc + "#j0" + TinyDexFixture.protoKey(ablRemove.proto));
            int mIoMake = fix.methIdx.get(ioDesc + "#K" + TinyDexFixture.protoKey(ioMake.proto));
            int mIoShow = fix.methIdx.get(ioDesc + "#c0" + TinyDexFixture.protoKey(ioShow.proto));
            int mMcGetChat = fix.methIdx.get(mcDesc + "#gC" + TinyDexFixture.protoKey(mcGetChat.proto));
            int fCuaChatId = fix.fieldIdx.get(cuaDesc + "#N:J");
            int fCuaSel = fix.fieldIdx.get(cuaDesc + "#e1:I");
            int fCuaType = fix.fieldIdx.get(cuaDesc + "#O:I");
            int fCuaChan = fix.fieldIdx.get(cuaDesc + "#s:Z");
            int fChanPeer = fix.fieldIdx.get(chanPartDesc + "#a:" + peerDesc);

            // BaseFragment#h2(Z)V: 14 units, calls dismiss() on Dialog subclass + ActionBarLayout.j0(BaseFragment, Z)V
            short[] remInsns = new short[14];
            int p = 0;
            remInsns[p++] = 0x0054; remInsns[p++] = (short) fBfPl;
            remInsns[p++] = 0x0054; remInsns[p++] = (short) fBfDlg;
            remInsns[p++] = 0x106e; remInsns[p++] = (short) mDlgDismiss; remInsns[p++] = 0x0000;
            remInsns[p++] = 0x306e; remInsns[p++] = (short) mAblRem; remInsns[p++] = 0x0210;
            remInsns[remInsns.length - 1] = 0x000e;
            remSelf.insns = remInsns;

            // ProfileActivity#q(ChatParticipant, Z, Z, View)Z: calls ItemOptions.K(BaseFragment, View)
            onMemberClick.insns = new short[]{
                    0x2071, (short) mIoMake, 0x0010,
                    0x0012, 0x000f
            };

            // ChatUsersActivity#onF: reads N (chatId) before MessagesController.getChat(Long)
            cuaCreate.insns = new short[]{
                    0x0053, (short) fCuaChatId,
                    0x206e, (short) mMcGetChat, 0x0010,
                    0x0012, 0x000f
            };

            // ChatUsersActivity#i0(TLObject, Z, View)Z: >= 300 units, reads selectType (e1) BEFORE type (O),
            // reads isChannel (s), reads ChannelParticipant.peer (a), calls ItemOptions.show()
            short[] menuInsns = new short[320];
            int q = 0;
            menuInsns[q++] = 0x0052; menuInsns[q++] = (short) fCuaSel;
            menuInsns[q++] = 0x0054; menuInsns[q++] = (short) fChanPeer;
            menuInsns[q++] = 0x0052; menuInsns[q++] = (short) fCuaType;
            menuInsns[q++] = 0x0055; menuInsns[q++] = (short) fCuaChan;
            menuInsns[q++] = 0x106e; menuInsns[q++] = (short) mIoShow; menuInsns[q++] = 0x0000;
            menuInsns[menuInsns.length - 2] = 0x0012;
            menuInsns[menuInsns.length - 1] = 0x000f;
            cuaMenu.insns = menuInsns;
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.BASE_FRAGMENT, bfDesc);
        ctx.addClass(ClassNames.TL_OBJECT, tlObjDesc);
        ctx.addClass("org.telegram.tgnet.TLRPC$Peer", peerDesc);
        ctx.addClass(ClassNames.TLRPC_CHAT, chatDesc);
        ctx.addClass(ClassNames.ITEM_OPTIONS, ioDesc);
        ctx.addMethod("MessagesController", "getChat", "gC");

        ProfileResolver.resolveMemberMenuTargets(ctx, scanner, bfDesc, mcDesc);
        ThemeResolver.resolveThemeBind(ctx, scanner, null, bfDesc, null);

        assertEquals("q", ctx.methodMap.get("ProfileActivity#onMemberClick"));
        assertEquals("K", ctx.methodMap.get("ItemOptions#makeOptions"));
        assertEquals("ld2", ctx.classMap.get(ClassNames.CHAT_USERS_ACTIVITY));
        assertEquals("i0", ctx.methodMap.get("ChatUsersActivity#createMenuForParticipant"));
        assertEquals("n", ctx.fieldMap.get("ChatUsersActivity#currentChat"));
        assertEquals("N", ctx.fieldMap.get("ChatUsersActivity#chatId"));
        assertEquals("s", ctx.fieldMap.get("ChatUsersActivity#isChannel"));
        assertEquals("e1", ctx.fieldMap.get("ChatUsersActivity#selectType"));
        assertEquals("hlb", ctx.classMap.get(ClassNames.TLRPC_CHANNEL_PARTICIPANT));
        assertEquals("a", ctx.fieldMap.get("TLRPC$ChannelParticipant#peer"));
        assertEquals("h2", ctx.methodMap.get("BaseFragment#removeSelfFromStackBool"));
        assertTrue(ctx.missedSymbols.isEmpty());
    }
}
