package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.FieldSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.core.PrivacyExtrasResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.ClientNativeSettingsResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.LocalPremiumResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.ProfileResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetConstructorResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetCoreResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.ChatCellResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiDialogsResolver;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class ClientAudit20261224RegressionTest {

    private static short[] padInsns(short[] head, int totalLen) {
        short[] out = new short[Math.max(totalLen, head.length + 1)];
        System.arraycopy(head, 0, out, 0, head.length);
        out[out.length - 1] = 0x000e;
        return out;
    }

    private static MappingContext emptyCtx() {
        return new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
    }

    @Test
    public void schemaVersionIsAtLeast266() throws Exception {
        Field f = AutoMappingResolver.class.getDeclaredField("SCHEMA_VERSION");
        f.setAccessible(true);
        assertTrue("Expected SCHEMA_VERSION >= 266", f.getInt(null) >= 266);
    }

    @Test
    public void tgnetCoreResolverMapsTlObjectSuperclassWhenSendRequestTakesTlMethod() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String tlObjectDesc = "Lorg/telegram/tgnet/TLObject;";
        String tlMethodDesc = "Lorg/telegram/tgnet/TLMethod;";
        String tlErrorDesc = "Lorg/telegram/tgnet/TLRPC$TL_error;";
        String reqDelDesc = "Lorg/telegram/tgnet/rd0;";
        String reqTsDesc = "Lorg/telegram/tgnet/rts0;";
        String quickAckDesc = "Lorg/telegram/tgnet/qa0;";
        String writeSockDesc = "Lorg/telegram/tgnet/ws0;";
        String cmDesc = "Lorg/telegram/tgnet/ConnectionsManager;";

        fix.addClass(tlObjectDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(tlMethodDesc, tlObjectDesc, 0x0001);
        fix.addClass(tlErrorDesc, tlObjectDesc, 0x0001);
        fix.addClass(reqTsDesc, "Ljava/lang/Object;", 0x0401);
        fix.addClass(quickAckDesc, "Ljava/lang/Object;", 0x0401);
        fix.addClass(writeSockDesc, "Ljava/lang/Object;", 0x0401);

        ClassSpec reqDel = fix.addClass(reqDelDesc, "Ljava/lang/Object;", 0x0401);
        reqDel.methods.add(new MethodSpec(reqDelDesc, "r",
                new ProtoSpec("V", tlObjectDesc, tlErrorDesc), 0x0401, null, 0, 0));

        ClassSpec cm = fix.addClass(cmDesc, "Ljava/lang/Object;", 0x0001);
        cm.methods.add(new MethodSpec(cmDesc, "g", new ProtoSpec(cmDesc, "I"), 0x0009,
                new short[]{0x0012, 0x0011}, 2, 1));
        cm.methods.add(new MethodSpec(cmDesc, "sr2",
                new ProtoSpec("I", tlMethodDesc, reqDelDesc), 0x0001,
                new short[]{0x0012, 0x000f}, 3, 3));
        cm.methods.add(new MethodSpec(cmDesc, "sri",
                new ProtoSpec("V", tlMethodDesc, reqDelDesc, reqTsDesc, quickAckDesc, writeSockDesc,
                        "I", "I", "I", "Z", "I"), 0x0001,
                new short[]{0x000e}, 11, 11));

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = emptyCtx();

        String resolvedTlObj = TgnetCoreResolver.extractConnectionsManagerTypes(ctx, scanner);
        assertEquals(tlObjectDesc, resolvedTlObj);
        assertEquals("org.telegram.tgnet.TLObject", ctx.classMap.get(ClassNames.TL_OBJECT));
        assertEquals("r", ctx.methodMap.get("RequestDelegate#run"));
        assertEquals("sr2", ctx.methodMap.get("ConnectionsManager#sendRequest"));
        assertEquals("sri", ctx.methodMap.get("ConnectionsManager#sendRequestInternal"));
    }

    @Test
    public void tgnetConstructorResolverMapsTlgenMethodClassesAndContactsBlock() throws Exception {
        Method toTlgen = TgnetConstructorResolver.class.getDeclaredMethod("toTlgenMethodDesc", String.class);
        toTlgen.setAccessible(true);
        assertEquals("Lorg/telegram/tlgen/TLMethod_contacts_block;",
                toTlgen.invoke(null, "org.telegram.tgnet.TLRPC$TL_contacts_block"));
        assertEquals("Lorg/telegram/tlgen/TLMethod_channels_getParticipants;",
                toTlgen.invoke(null, ClassNames.TL_CHANNELS_GET_PARTICIPANTS));
        assertEquals("Lorg/telegram/tlgen/TLMethod_messages_sendVote;",
                toTlgen.invoke(null, "org.telegram.tgnet.tl.TL_messages$sendVote"));
        assertEquals("Lorg/telegram/tlgen/TLMethod_stories_sendReaction;",
                toTlgen.invoke(null, "org.telegram.tgnet.tl.TL_stories$TL_stories_sendReaction"));

        TinyDexFixture fix = new TinyDexFixture();
        String tlObjectDesc = "Lorg/telegram/tgnet/TLObject;";
        String tlMethodDesc = "Lorg/telegram/tgnet/TLMethod;";
        String blockDesc = "Lorg/telegram/tlgen/TLMethod_contacts_block;";
        String getPartDesc = "Lorg/telegram/tlgen/TLMethod_channels_getParticipants;";

        fix.addClass(tlObjectDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(tlMethodDesc, tlObjectDesc, 0x0001);
        fix.addClass(blockDesc, tlMethodDesc, 0x0001);
        fix.addClass(getPartDesc, tlMethodDesc, 0x0001);

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = emptyCtx();
        TgnetConstructorResolver.resolveObfuscatedTgnetConstructors(ctx, scanner, tlObjectDesc);

        assertEquals("org.telegram.tlgen.TLMethod_contacts_block",
                ctx.classMap.get("org.telegram.tgnet.TLRPC$TL_contacts_block"));
        assertEquals("org.telegram.tlgen.TLMethod_channels_getParticipants",
                ctx.classMap.get(ClassNames.TL_CHANNELS_GET_PARTICIPANTS));
    }

    @Test
    public void clientNativeSettingsSkipsNonBaseFragmentForGhostModeActivity() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseFragDesc = "Lbf0;";
        String baseNekoDesc = "Ltw/nekomimi/nekogram/settings/BaseNekoXSettingsActivity;";
        String fakeHelperDesc = "Ltw/nekomimi/nekogram/settings/ac8;";
        String realGhostDesc = "Ltw/nekomimi/nekogram/settings/vc8;";

        fix.addClass(baseFragDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(baseNekoDesc, baseFragDesc, 0x0001);
        fix.addString("sendReadMessagePackets");
        fix.addString("sendOnlinePackets");
        fix.addString("sendUploadProgress");

        ClassSpec fake = fix.addClass(fakeHelperDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec fakeM = new MethodSpec(fakeHelperDesc, "init", new ProtoSpec("V"), 0x0001, null, 2, 1);
        fake.methods.add(fakeM);

        ClassSpec real = fix.addClass(realGhostDesc, baseFragDesc, 0x0001);
        MethodSpec realM = new MethodSpec(realGhostDesc, "create", new ProtoSpec("V"), 0x0001, null, 2, 1);
        real.methods.add(realM);

        fix.delayedCode.add(() -> {
            int s1 = fix.strIdx.get("sendReadMessagePackets");
            int s2 = fix.strIdx.get("sendOnlinePackets");
            int s3 = fix.strIdx.get("sendUploadProgress");
            short[] code = new short[]{
                    0x001a, (short) s1,
                    0x001a, (short) s2,
                    0x001a, (short) s3,
                    0x000e
            };
            fakeM.insns = code;
            realM.insns = code;
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = emptyCtx();
        ClientNativeSettingsResolver.resolveClientNativeSettings(ctx, scanner, baseFragDesc);

        assertEquals("tw.nekomimi.nekogram.settings.vc8",
                ctx.classMap.get("tw.nekomimi.nekogram.settings.GhostModeActivity"));
    }

    @Test
    public void chatCellResolverMatchesDelegateRefactoredActionCellAndPreApplyHasGradientService() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseCellDesc = "Lbc0;";
        String moDesc = "Lmo0;";
        String themeDesc = "Lth0;";
        String actionCellDesc = "Lim1;";
        String msgCellDesc = "Lorg/telegram/ui/Cells/cmc0;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/graphics/Canvas;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/graphics/Paint;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(baseCellDesc, "Landroid/view/ViewGroup;", 0x0001);
        fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec theme = fix.addClass(themeDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec themeHelper = new MethodSpec(themeDesc, "hasGrad", new ProtoSpec("Z"), 0x0009,
                new short[]{0x0012, 0x000f}, 1, 0);
        theme.methods.add(themeHelper);

        // Delegate-refactored ChatActionCell (no ImageReceiver or StaticLayout fields)
        ClassSpec actionCell = fix.addClass(actionCellDesc, baseCellDesc, 0x0001);
        actionCell.fields.add(new FieldSpec(actionCellDesc, "mo", moDesc, 0x0001));
        actionCell.methods.add(new MethodSpec(actionCellDesc, "s",
                new ProtoSpec("V", moDesc, "Z"), 0x0001, new short[]{0x000e}, 3, 3));
        actionCell.methods.add(new MethodSpec(actionCellDesc, "onDraw",
                new ProtoSpec("V", "Landroid/graphics/Canvas;"), 0x0001, new short[]{0x000e}, 2, 2));
        actionCell.methods.add(new MethodSpec(actionCellDesc, "onMeasure",
                new ProtoSpec("V", "I", "I"), 0x0001, new short[]{0x000e}, 3, 3));

        // ChatMessageCell where hasGradientService (B2) is called BEFORE applyServiceShaderMatrix (O3)
        ClassSpec msgCell = fix.addClass(msgCellDesc, baseCellDesc, 0x0001);
        msgCell.fields.add(new FieldSpec(msgCellDesc, "vis", "Z", 0x0001));
        for (int i = 0; i < 305; i++) {
            msgCell.fields.add(new FieldSpec(msgCellDesc, "f" + i, "I", 0x0001));
        }
        fix.addString("drawableShareIcon");
        MethodSpec hasGrad = new MethodSpec(msgCellDesc, "B2", new ProtoSpec("Z"), 0x0001, null, 2, 1);
        MethodSpec applyShader = new MethodSpec(msgCellDesc, "O3", new ProtoSpec("V"), 0x0001,
                new short[]{0x000e}, 1, 1);
        MethodSpec drawSide = new MethodSpec(msgCellDesc, "w1",
                new ProtoSpec("V", "Landroid/graphics/Canvas;", "Z"), 0x0001, null, 4, 3);
        msgCell.methods.addAll(Arrays.asList(hasGrad, applyShader, drawSide));
        for (int i = 0; i < 200; i++) {
            msgCell.methods.add(new MethodSpec(msgCellDesc, "m" + i, new ProtoSpec("V"), 0x0001,
                    new short[]{0x000e}, 1, 1));
        }

        fix.delayedCode.add(() -> {
            int mThemeHelper = fix.methIdx.get(themeDesc + "#hasGrad" + TinyDexFixture.protoKey(themeHelper.proto));
            int mHasGrad = fix.methIdx.get(msgCellDesc + "#B2" + TinyDexFixture.protoKey(hasGrad.proto));
            int mApply = fix.methIdx.get(msgCellDesc + "#O3" + TinyDexFixture.protoKey(applyShader.proto));
            int fVis = fix.fieldIdx.get(msgCellDesc + "#vis:Z");
            int sShare = fix.strIdx.get("drawableShareIcon");
            hasGrad.insns = new short[]{0x0071, (short) mThemeHelper, 0x0000, 0x0012, 0x000f};
            drawSide.insns = new short[]{
                    0x005c, (short) fVis,
                    0x106e, (short) mHasGrad, 0x0000,
                    0x106e, (short) mApply, 0x0000,
                    0x001a, (short) sShare,
                    0x000e
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = emptyCtx();

        ChatCellResolver.resolveChatMessageCell(ctx, scanner, null, moDesc, themeDesc);

        assertEquals("im1", ctx.classMap.get(ClassNames.CHAT_ACTION_CELL));
        assertEquals("O3", ctx.methodMap.get("ChatMessageCell#applyServiceShaderMatrix"));
        assertEquals("B2", ctx.methodMap.get("ChatMessageCell#hasGradientService"));
    }

    @Test
    public void privacyExtrasResolverMatchesChatGreetingsViewViaAddColorKeys() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String greetDesc = "Lyb2;";
        String docDesc = "Lorg/telegram/tgnet/TLRPC$Document;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/widget/LinearLayout;", "Landroid/view/ViewGroup;", 0x0001);
        fix.addClass("Landroid/widget/FrameLayout;", "Landroid/view/ViewGroup;", 0x0001);
        fix.addClass("Landroid/widget/TextView;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/animation/AnimatorSet;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/util/HashSet;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/lang/String;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(docDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec greet = fix.addClass(greetDesc, "Landroid/widget/LinearLayout;", 0x0001);
        greet.fields.add(new FieldSpec(greetDesc, "a", "Landroid/animation/AnimatorSet;", 0x0001));
        greet.fields.add(new FieldSpec(greetDesc, "b", "Landroid/widget/FrameLayout;", 0x0001));
        greet.fields.add(new FieldSpec(greetDesc, "t1", "Landroid/widget/TextView;", 0x0001));
        greet.fields.add(new FieldSpec(greetDesc, "t2", "Landroid/widget/TextView;", 0x0001));
        greet.methods.add(new MethodSpec(greetDesc, "addColorKeys",
                new ProtoSpec("V", "Ljava/util/HashSet;"), 0x0001, new short[]{0x000e}, 2, 2));
        greet.methods.add(new MethodSpec(greetDesc, "setSticker",
                new ProtoSpec("V", "Ljava/lang/String;"), 0x0001, new short[]{0x000e}, 2, 2));
        greet.methods.add(new MethodSpec(greetDesc, "setSticker",
                new ProtoSpec("V", docDesc), 0x0001, new short[]{0x000e}, 2, 2));

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = emptyCtx();
        PrivacyExtrasResolver.resolvePrivacyExtras(
                ctx, scanner, null, null, null, null, null, null, null, null);

        assertEquals("yb2", ctx.classMap.get(ClassNames.CHAT_GREETINGS_VIEW));
    }

    @Test
    public void localPremiumResolverMatchesTwoArgShowPremiumFloodWaitBulletin() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String ucDesc = "Luc0;";
        String sdcDesc = "Lw6a;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/widget/FrameLayout;", "Landroid/view/ViewGroup;", 0x0001);
        ClassSpec sysCls = fix.addClass("Ljava/lang/System;", "Ljava/lang/Object;", 0x0001);
        MethodSpec curTime = new MethodSpec("Ljava/lang/System;", "currentTimeMillis",
                new ProtoSpec("J"), 0x0009, new short[]{0x0016, 0x0000, 0x0010}, 2, 0);
        sysCls.methods.add(curTime);

        ClassSpec uc = fix.addClass(ucDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec isPrem = new MethodSpec(ucDesc, "isPrem", new ProtoSpec("Z"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1);
        uc.methods.add(isPrem);

        ClassSpec sdc = fix.addClass(sdcDesc, "Landroid/widget/FrameLayout;", 0x0001);
        MethodSpec flood = new MethodSpec(sdcDesc, "c", new ProtoSpec("V", "Z", "Z"), 0x0001, null, 3, 3);
        sdc.methods.add(flood);
        for (int i = 0; i < 12; i++) {
            sdc.methods.add(new MethodSpec(sdcDesc, "m" + i, new ProtoSpec("V"), 0x0001,
                    new short[]{0x000e}, 1, 1));
        }

        fix.delayedCode.add(() -> {
            int mIsPrem = fix.methIdx.get(ucDesc + "#isPrem" + TinyDexFixture.protoKey(isPrem.proto));
            int mNow = fix.methIdx.get("Ljava/lang/System;#currentTimeMillis" + TinyDexFixture.protoKey(curTime.proto));
            flood.insns = padInsns(new short[]{
                    0x106e, (short) mIsPrem, 0x0000,
                    0x0071, (short) mNow, 0x0000
            }, 120);
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = emptyCtx();
        ctx.addClass(ClassNames.USER_CONFIG, ucDesc);
        ctx.addMethod("UserConfig", "isPremium", "isPrem");

        LocalPremiumResolver.resolveLocalPremiumAllowlist(ctx, scanner);

        assertEquals("w6a", ctx.classMap.get(ClassNames.SEARCH_DOWNLOADS_CONTAINER));
        assertEquals("c", ctx.methodMap.get("SearchDownloadsContainer#showPremiumFloodWaitBulletin"));
    }

    @Test
    public void uiDialogsResolverRejectsActionBarMenuItemAndAcceptsSubItemWithoutDrawable() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseFragDesc = "Lbf0;";
        String abDesc = "Lab0;";
        String abmDesc = "Labm0;";
        String menuItemDesc = "Lq6;";
        String subItemDesc = "Lz8;";
        String dialogsDesc = "Lo13;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/widget/LinearLayout;", "Landroid/view/ViewGroup;", 0x0001);
        fix.addClass("Landroid/widget/FrameLayout;", "Landroid/view/ViewGroup;", 0x0001);
        fix.addClass("Landroid/graphics/drawable/Drawable;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/lang/CharSequence;", "Ljava/lang/Object;", 0x0401);
        fix.addClass("Ljava/lang/String;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(baseFragDesc, "Ljava/lang/Object;", 0x0001);

        // ActionBarMenuItem mimicking Telegraph Lq6;: cs=3, dr=1
        ClassSpec menuItem = fix.addClass(menuItemDesc, "Landroid/widget/FrameLayout;", 0x0001);
        menuItem.methods.add(new MethodSpec(menuItemDesc, "s1",
                new ProtoSpec("V", "Ljava/lang/CharSequence;"), 0x0001, new short[]{0x000e}, 2, 2));
        menuItem.methods.add(new MethodSpec(menuItemDesc, "s2",
                new ProtoSpec("V", "Ljava/lang/CharSequence;"), 0x0001, new short[]{0x000e}, 2, 2));
        menuItem.methods.add(new MethodSpec(menuItemDesc, "s3",
                new ProtoSpec("V", "Ljava/lang/CharSequence;"), 0x0001, new short[]{0x000e}, 2, 2));
        menuItem.methods.add(new MethodSpec(menuItemDesc, "d1",
                new ProtoSpec("V", "Landroid/graphics/drawable/Drawable;"), 0x0001, new short[]{0x000e}, 2, 2));

        // ActionBarMenuSubItem mimicking Nekogram Lz8;: cs=2, dr=0, (I, CharSequence)->V
        ClassSpec subItem = fix.addClass(subItemDesc, "Landroid/widget/FrameLayout;", 0x0001);
        subItem.methods.add(new MethodSpec(subItemDesc, "r",
                new ProtoSpec("V", "Ljava/lang/CharSequence;"), 0x0001, new short[]{0x000e}, 2, 2));
        subItem.methods.add(new MethodSpec(subItemDesc, "t",
                new ProtoSpec("V", "Ljava/lang/CharSequence;"), 0x0001, new short[]{0x000e}, 2, 2));
        subItem.methods.add(new MethodSpec(subItemDesc, "u",
                new ProtoSpec("V", "I", "Ljava/lang/CharSequence;"), 0x0001, new short[]{0x000e}, 3, 3));

        ClassSpec abm = fix.addClass(abmDesc, "Landroid/widget/LinearLayout;", 0x0001);
        abm.methods.add(new MethodSpec(abmDesc, "addItem",
                new ProtoSpec(menuItemDesc, "I", "Landroid/graphics/drawable/Drawable;"), 0x0001,
                new short[]{0x0012, 0x0011}, 3, 3));

        ClassSpec ab = fix.addClass(abDesc, "Landroid/widget/FrameLayout;", 0x0001);
        ab.methods.add(new MethodSpec(abDesc, "createMenu",
                new ProtoSpec(abmDesc), 0x0001, padInsns(new short[]{0x0012, 0x0011}, 20), 2, 1));

        ClassSpec dialogs = fix.addClass(dialogsDesc, baseFragDesc, 0x0001);
        dialogs.fields.add(new FieldSpec(dialogsDesc, "W", menuItemDesc, 0x0001));
        dialogs.fields.add(new FieldSpec(dialogsDesc, "Y", subItemDesc, 0x0001));
        fix.addString("dialogsType");
        fix.addString("proxy_enabled");
        fix.addString("archivehint");
        MethodSpec showOverflow = new MethodSpec(dialogsDesc, "L4", new ProtoSpec("V"), 0x0001, null, 2, 1);
        MethodSpec updProxy = new MethodSpec(dialogsDesc, "i5", new ProtoSpec("V", "Z", "Z"), 0x0001, null, 3, 3);
        dialogs.methods.addAll(Arrays.asList(showOverflow, updProxy));

        fix.delayedCode.add(() -> {
            int sDt = fix.strIdx.get("dialogsType");
            int sPx = fix.strIdx.get("proxy_enabled");
            int sAh = fix.strIdx.get("archivehint");
            int fW = fix.fieldIdx.get(dialogsDesc + "#W:" + menuItemDesc);
            int fY = fix.fieldIdx.get(dialogsDesc + "#Y:" + subItemDesc);
            showOverflow.insns = new short[]{
                    0x001a, (short) sDt,
                    0x001a, (short) sPx,
                    0x001a, (short) sAh,
                    0x000e
            };
            updProxy.insns = new short[]{
                    0x0054, (short) fW,
                    0x0054, (short) fY,
                    0x000e
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = emptyCtx();
        ctx.addMethod("DialogsActivity", "updateProxyButton", "i5");
        UiDialogsResolver.resolveDialogsActivityProxy(ctx, scanner, baseFragDesc, abDesc, null);

        assertEquals("q6", ctx.classMap.get(ClassNames.ACTION_BAR_MENU_ITEM));
        assertNotEquals("W", ctx.fieldMap.get("DialogsActivity#proxySubItem"));
        assertEquals("Y", ctx.fieldMap.get("DialogsActivity#proxySubItem"));
    }

    @Test
    public void profileResolverSupportsThreeArgSetChatInfoAndMembersAdapter() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String profileDesc = "Lorg/telegram/ui/ProfileActivity;";
        String chatFullDesc = "Lorg/telegram/tgnet/TLRPC$ChatFull;";
        String smlDesc = "Lorg/telegram/ui/Components/v9;";
        String maDesc = "Lorg/telegram/ui/Components/h9;";

        fix.addClass("Landroid/content/Context;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/util/ArrayList;", "Ljava/lang/Object;", 0x0001);
        ClassSpec coll = fix.addClass("Ljava/util/Collections;", "Ljava/lang/Object;", 0x0001);
        MethodSpec sortM = new MethodSpec("Ljava/util/Collections;", "sort",
                new ProtoSpec("V", "Ljava/util/List;"), 0x0009, new short[]{0x000e}, 2, 1);
        coll.methods.add(sortM);
        ClassSpec al = fix.addClass("Ljava/util/ArrayList;", "Ljava/lang/Object;", 0x0001);
        MethodSpec clearM = new MethodSpec("Ljava/util/ArrayList;", "clear",
                new ProtoSpec("V"), 0x0001, new short[]{0x000e}, 1, 1);
        al.methods.add(clearM);

        fix.addClass(chatFullDesc, "Ljava/lang/Object;", 0x0001);
        ClassSpec sml = fix.addClass(smlDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec setChatInfo3 = new MethodSpec(smlDesc, "u1",
                new ProtoSpec("V", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", chatFullDesc),
                0x0001, new short[]{0x000e}, 4, 4);
        sml.methods.add(setChatInfo3);

        ClassSpec ma = fix.addClass(maDesc, "Ljava/lang/Object;", 0x0001);
        ma.fields.add(new FieldSpec(maDesc, "i", "Landroid/content/Context;", 0x0001));
        ma.fields.add(new FieldSpec(maDesc, "j", chatFullDesc, 0x0001));
        ma.fields.add(new FieldSpec(maDesc, "k", "Ljava/util/ArrayList;", 0x0001));
        ma.fields.add(new FieldSpec(maDesc, "m", smlDesc, 0x0001));
        ma.methods.add(new MethodSpec(maDesc, "getItemCount", new ProtoSpec("I"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1));
        ma.methods.add(new MethodSpec(maDesc, "getItemViewType", new ProtoSpec("I", "I"), 0x0001,
                new short[]{0x0012, 0x000f}, 2, 2));
        ma.methods.add(new MethodSpec(maDesc, "onCreateViewHolder",
                new ProtoSpec("Ljava/lang/Object;", "Landroid/view/ViewGroup;", "I"), 0x0001,
                new short[]{0x0012, 0x0011}, 3, 3));
        ma.methods.add(new MethodSpec(maDesc, "onBindViewHolder",
                new ProtoSpec("V", "Ljava/lang/Object;", "I"), 0x0001,
                padInsns(new short[]{0x000e}, 60), 3, 3));
        ma.methods.add(new MethodSpec(maDesc, "isEnabled",
                new ProtoSpec("Z", "Ljava/lang/Object;"), 0x0001,
                new short[]{0x0012, 0x000f}, 2, 2));
        sml.fields.add(new FieldSpec(smlDesc, "J", maDesc, 0x0001));

        ClassSpec prof = fix.addClass(profileDesc, "Ljava/lang/Object;", 0x0001);
        prof.fields.add(new FieldSpec(profileDesc, "cf", chatFullDesc, 0x0001));
        prof.fields.add(new FieldSpec(profileDesc, "su", "Ljava/util/ArrayList;", 0x0001));
        prof.fields.add(new FieldSpec(profileDesc, "t", smlDesc, 0x0001));
        MethodSpec updOnline = new MethodSpec(profileDesc, "e6", new ProtoSpec("V", "Z"), 0x0001, null, 4, 2);
        prof.methods.add(updOnline);

        fix.delayedCode.add(() -> {
            int fCf = fix.fieldIdx.get(profileDesc + "#cf:" + chatFullDesc);
            int fSu = fix.fieldIdx.get(profileDesc + "#su:Ljava/util/ArrayList;");
            int fT = fix.fieldIdx.get(profileDesc + "#t:" + smlDesc);
            int mSort = fix.methIdx.get("Ljava/util/Collections;#sort" + TinyDexFixture.protoKey(sortM.proto));
            int mClear = fix.methIdx.get("Ljava/util/ArrayList;#clear" + TinyDexFixture.protoKey(clearM.proto));
            int mSetChatInfo = fix.methIdx.get(smlDesc + "#u1" + TinyDexFixture.protoKey(setChatInfo3.proto));
            updOnline.insns = new short[]{
                    0x0054, (short) fCf,
                    0x0054, (short) fSu,
                    0x0054, (short) fT,
                    0x0071, (short) mSort, 0x0000,
                    0x106e, (short) mClear, 0x0000,
                    0x406e, (short) mSetChatInfo, 0x0000,
                    0x000e
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = emptyCtx();
        ProfileResolver.resolveProfileMembersTargets(ctx, scanner, profileDesc, scanner.getMethods(profileDesc));

        assertEquals("e6", ctx.methodMap.get("ProfileActivity#updateOnlineCount"));
        assertEquals("u1", ctx.methodMap.get("SharedMediaLayout#setChatInfo"));
        assertEquals("t", ctx.fieldMap.get("ProfileActivity#sharedMediaLayout"));
        assertEquals("org.telegram.ui.Components.h9",
                ctx.classMap.get("org.telegram.ui.Components.SharedMediaLayout$MembersAdapter"));
        assertEquals("j", ctx.fieldMap.get("SharedMediaLayout$MembersAdapter#chatInfo"));
        assertEquals("J", ctx.fieldMap.get("SharedMediaLayout#chatUsersAdapter"));
        assertNotNull(ctx.methodMap.get("SharedMediaLayout$MembersAdapter#onBindViewHolder"));
    }
}
