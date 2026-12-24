package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.FieldSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.core.MessageObjectResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.TranslateResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.ChatCellResolver;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class InlineBubbleTranslateMappingTest {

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
    public void schemaVersionIsAtLeast231() throws Exception {
        Field f = AutoMappingResolver.class.getDeclaredField("SCHEMA_VERSION");
        f.setAccessible(true);
        assertTrue("Expected SCHEMA_VERSION >= 231", f.getInt(null) >= 231);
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
        String posDesc = "Lmo1$pos;";
        String themeDesc = "Lth1;";
        String cellDesc = "Lorg/telegram/ui/Cells/cmc1;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/view/MotionEvent;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/graphics/Canvas;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/graphics/Paint;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/util/ArrayList;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec posCls = fix.addClass(posDesc, "Ljava/lang/Object;", 0x0001);
        posCls.fields.add(new FieldSpec(posDesc, "pw", "I", 0x0001));
        posCls.fields.add(new FieldSpec(posDesc, "sp", "I", 0x0001));
        posCls.fields.add(new FieldSpec(posDesc, "fl", "I", 0x0001));
        posCls.fields.add(new FieldSpec(posDesc, "ls", "Z", 0x0001));
        MethodSpec posSet = new MethodSpec(posDesc, "a",
                new ProtoSpec("V", "I", "I", "I", "I", "I", "F", "I"), 0x0001, null, 9, 8);
        posCls.methods.add(posSet);

        ClassSpec grpCls = fix.addClass(grpDesc, "Ljava/lang/Object;", 0x0001);
        grpCls.fields.add(new FieldSpec(grpDesc, "ms", "Ljava/util/ArrayList;", 0x0001));
        grpCls.fields.add(new FieldSpec(grpDesc, "cm", moDesc, 0x0001));
        grpCls.fields.add(new FieldSpec(grpDesc, "dc", "Z", 0x0001));
        MethodSpec grpGetPos = new MethodSpec(grpDesc, "gp", new ProtoSpec(posDesc, moDesc), 0x0001,
                new short[]{0x0012, 0x0011}, 2, 2);
        MethodSpec grpFindByFlags = new MethodSpec(grpDesc, "fb", new ProtoSpec(moDesc, "I"), 0x0001, null, 2, 2);
        grpCls.methods.addAll(Arrays.asList(grpGetPos, grpFindByFlags));

        ClassSpec themeCls = fix.addClass(themeDesc, "Ljava/lang/Object;", 0x0001);
        themeCls.fields.add(new FieldSpec(themeDesc, "dp", "Landroid/graphics/Paint;", 0x0009));

        ClassSpec tc = fix.addClass(tcDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec tcIsTrDlg = new MethodSpec(tcDesc, "z", new ProtoSpec("Z", "J"), 0x0001,
                new short[]{0x0012, 0x000f}, 4, 3);
        tc.methods.add(tcIsTrDlg);

        ClassSpec cell = fix.addClass(cellDesc, "Landroid/view/ViewGroup;", 0x0001);
        cell.fields.add(new FieldSpec(cellDesc, "cmg", grpDesc, 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "cpos", posDesc, 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "hq", "Z", 0x0001)); // hideSideButtonByQuickShare
        cell.fields.add(new FieldSpec(cellDesc, "sb1", "B", 0x0001)); // R8-narrowed drawSideButton
        cell.fields.add(new FieldSpec(cellDesc, "sb2", "B", 0x0001)); // R8-narrowed drawSideButton2
        cell.fields.add(new FieldSpec(cellDesc, "vis", "Z", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "ds", "Z", 0x0001)); // drawSummarizeButton
        cell.fields.add(new FieldSpec(cellDesc, "ex", "F", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "sx", "F", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "sy", "F", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "ux", "F", 0x0001)); // summarizeButtonX
        cell.fields.add(new FieldSpec(cellDesc, "uy", "F", 0x0001)); // summarizeButtonY
        for (int i = 0; i < 305; i++) {
            cell.fields.add(new FieldSpec(cellDesc, "padF" + i, "I", 0x0001));
        }
        fix.addString("drawableShareIcon");
        fix.addString("drawableMoreIcon");

        MethodSpec cellGetGroup = new MethodSpec(cellDesc, "getCmg", new ProtoSpec(grpDesc), 0x0001, null, 2, 1);
        MethodSpec cellGetPos = new MethodSpec(cellDesc, "getCpos", new ProtoSpec(posDesc), 0x0001, null, 2, 1);
        MethodSpec cellApplyShader = new MethodSpec(cellDesc, "as", new ProtoSpec("V"), 0x0001,
                new short[]{0x000e}, 1, 1);
        MethodSpec cellHasGrad = new MethodSpec(cellDesc, "hg", new ProtoSpec("Z"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1);
        MethodSpec cellOnTouch = new MethodSpec(cellDesc, "onTouchEvent",
                new ProtoSpec("Z", "Landroid/view/MotionEvent;"), 0x0001, null, 3, 2);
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
        cell.methods.addAll(Arrays.asList(cellGetGroup, cellGetPos, cellApplyShader, cellHasGrad, cellOnTouch,
                cellSetMsgBig, cellSetMsgWrap, cellDrawMsgText10, cellDrawMsgText11, cellDrawSideBtn,
                cellSetVisiblePart, cellGetSbX, cellGetSbY, cellBgLeft, cellBgRight, cellBgTop, cellBgBottom));
        for (int i = 0; i < 200; i++) {
            cell.methods.add(new MethodSpec(cellDesc, "padM" + i, new ProtoSpec("V"), 0x0001,
                    new short[]{0x000e}, 1, 1));
        }

        fix.delayedCode.add(() -> {
            int mTcIsTrDlg = fix.methIdx.get(tcDesc + "#z" + TinyDexFixture.protoKey(tcIsTrDlg.proto));
            int fPosPw = fix.fieldIdx.get(posDesc + "#pw:I");
            int fPosSp = fix.fieldIdx.get(posDesc + "#sp:I");
            int fPosFl = fix.fieldIdx.get(posDesc + "#fl:I");
            int fPosLs = fix.fieldIdx.get(posDesc + "#ls:Z");
            int fGrpMs = fix.fieldIdx.get(grpDesc + "#ms:Ljava/util/ArrayList;");
            int fGrpDc = fix.fieldIdx.get(grpDesc + "#dc:Z");
            int fThemeDp = fix.fieldIdx.get(themeDesc + "#dp:Landroid/graphics/Paint;");

            int fCmg = fix.fieldIdx.get(cellDesc + "#cmg:" + grpDesc);
            int fCpos = fix.fieldIdx.get(cellDesc + "#cpos:" + posDesc);
            int fHq = fix.fieldIdx.get(cellDesc + "#hq:Z");
            int fSb1 = fix.fieldIdx.get(cellDesc + "#sb1:B");
            int fSb2 = fix.fieldIdx.get(cellDesc + "#sb2:B");
            int fVis = fix.fieldIdx.get(cellDesc + "#vis:Z");
            int fDs = fix.fieldIdx.get(cellDesc + "#ds:Z");
            int fEx = fix.fieldIdx.get(cellDesc + "#ex:F");
            int fSx = fix.fieldIdx.get(cellDesc + "#sx:F");
            int fSy = fix.fieldIdx.get(cellDesc + "#sy:F");
            int fUx = fix.fieldIdx.get(cellDesc + "#ux:F");
            int fUy = fix.fieldIdx.get(cellDesc + "#uy:F");
            int sShare = fix.strIdx.get("drawableShareIcon");
            int sMore = fix.strIdx.get("drawableMoreIcon");
            int mApplyShader = fix.methIdx.get(cellDesc + "#as" + TinyDexFixture.protoKey(cellApplyShader.proto));
            int mHasGrad = fix.methIdx.get(cellDesc + "#hg" + TinyDexFixture.protoKey(cellHasGrad.proto));
            int mBigSet = fix.methIdx.get(cellDesc + "#v3" + TinyDexFixture.protoKey(cellSetMsgBig.proto));
            int mBgLeft = fix.methIdx.get(cellDesc + "#g2" + TinyDexFixture.protoKey(cellBgLeft.proto));
            int mBgTop = fix.methIdx.get(cellDesc + "#i2" + TinyDexFixture.protoKey(cellBgTop.proto));

            posSet.insns = new short[]{
                    0x0059, (short) fPosPw,
                    0x0059, (short) fPosSp,
                    0x0059, (short) fPosFl,
                    0x000e
            };
            grpFindByFlags.insns = new short[]{0x0054, (short) fGrpMs, 0x0012, 0x0011};
            cellGetGroup.insns = new short[]{0x0054, (short) fCmg, 0x0011};
            cellGetPos.insns = new short[]{0x0054, (short) fCpos, 0x0011};
            cellSetMsgWrap.insns = new short[]{0x006e, (short) mBigSet, 0x0000, 0x000e};
            cellDrawMsgText11.insns = new short[]{0x206e, (short) mTcIsTrDlg, 0x0000, 0x000e};
            cellDrawSideBtn.insns = new short[]{
                    0x0055, (short) fHq,
                    0x0056, (short) fSb1,
                    0x0055, (short) fGrpDc,
                    0x0055, (short) fPosLs,
                    0x005c, (short) fVis,
                    0x0059, (short) fEx,
                    0x0059, (short) fSx,
                    0x0059, (short) fSx,
                    0x0059, (short) fSy,
                    0x0059, (short) fSy,
                    0x0059, (short) fSy,
                    0x106e, (short) mApplyShader, 0x0000,
                    0x106e, (short) mHasGrad, 0x0000,
                    0x0062, (short) fThemeDp,
                    0x0056, (short) fSb2,
                    0x001a, (short) sMore,
                    0x001a, (short) sShare,
                    0x000e
            };
            cellOnTouch.insns = new short[]{
                    0x0055, (short) fVis,
                    0x0055, (short) fDs,
                    0x0052, (short) fUx,
                    0x0052, (short) fUx,
                    0x0052, (short) fUy,
                    0x0052, (short) fUy,
                    0x0012, 0x000f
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

        ChatCellResolver.resolveChatMessageCell(ctx, scanner, null, moDesc, themeDesc);

        assertEquals("w3", ctx.methodMap.get("ChatMessageCell#setMessageObject"));
        assertEquals("e1", ctx.methodMap.get("ChatMessageCell#drawMessageText"));
        assertEquals("w1", ctx.methodMap.get("ChatMessageCell#drawSideButton"));
        assertEquals("vis", ctx.fieldMap.get("ChatMessageCell#sideButtonVisible"));
        assertEquals("hq", ctx.fieldMap.get("ChatMessageCell#hideSideButtonByQuickShare"));
        assertEquals("sb1", ctx.fieldMap.get("ChatMessageCell#drawSideButton"));
        assertEquals("sb2", ctx.fieldMap.get("ChatMessageCell#drawSideButton2"));
        assertEquals("as", ctx.methodMap.get("ChatMessageCell#applyServiceShaderMatrix"));
        assertEquals("hg", ctx.methodMap.get("ChatMessageCell#hasGradientService"));
        assertEquals("dp", ctx.fieldMap.get("Theme#chat_actionBackgroundGradientDarkenPaint"));
        assertEquals("ds", ctx.fieldMap.get("ChatMessageCell#drawSummarizeButton"));
        assertEquals("ux", ctx.fieldMap.get("ChatMessageCell#summarizeButtonX"));
        assertEquals("uy", ctx.fieldMap.get("ChatMessageCell#summarizeButtonY"));
        assertEquals("dc", ctx.fieldMap.get("GroupedMessages#isDocuments"));
        assertEquals("cm", ctx.fieldMap.get("GroupedMessages#captionMessage"));
        assertEquals("ms", ctx.fieldMap.get("GroupedMessages#messages"));
        assertEquals("fl", ctx.fieldMap.get("GroupedMessagePosition#flags"));
        assertEquals("ls", ctx.fieldMap.get("GroupedMessagePosition#last"));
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
        fix.addString("translating_dialog_languages2");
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
            int sTc = fix.strIdx.get("translating_dialog_languages2");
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

    @Test
    public void resolvesObfuscatedOutboundsDrawHasOutboundsAndPaddingTopAnimated() throws Exception {
        Field schemaF = AutoMappingResolver.class.getDeclaredField("SCHEMA_VERSION");
        schemaF.setAccessible(true);
        assertTrue("Expected SCHEMA_VERSION >= 235", schemaF.getInt(null) >= 235);

        TinyDexFixture fix = new TinyDexFixture();
        String cellDesc = "Lf92;";
        String moDesc = "Ls07;";
        String grpDesc = "Ln07;";
        String listViewDesc = "Lrn1;";

        ClassSpec viewCls = fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        MethodSpec viewGetX = new MethodSpec("Landroid/view/View;", "getX", new ProtoSpec("F"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1);
        MethodSpec viewGetY = new MethodSpec("Landroid/view/View;", "getY", new ProtoSpec("F"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1);
        viewCls.methods.addAll(Arrays.asList(viewGetX, viewGetY));

        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        ClassSpec canvasCls = fix.addClass("Landroid/graphics/Canvas;", "Ljava/lang/Object;", 0x0001);
        MethodSpec canvasSave = new MethodSpec("Landroid/graphics/Canvas;", "save", new ProtoSpec("I"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1);
        MethodSpec canvasTranslate = new MethodSpec("Landroid/graphics/Canvas;", "translate", new ProtoSpec("V", "F", "F"), 0x0001,
                new short[]{0x000e}, 3, 3);
        canvasCls.methods.addAll(Arrays.asList(canvasSave, canvasTranslate));

        fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(grpDesc, "Ljava/lang/Object;", 0x0001);
        fix.addString("drawableShareIcon");

        ClassSpec cell = fix.addClass(cellDesc, "Landroid/view/ViewGroup;", 0x0001);
        for (int i = 0; i < 305; i++) cell.fields.add(new FieldSpec(cellDesc, "f" + i, "I", 0x0001));
        MethodSpec measureTime = new MethodSpec(cellDesc, "X2",
                new ProtoSpec("V", moDesc), 0x0001, padInsns(new short[]{0x000e}, 1050), 2, 2);
        MethodSpec setMsg = new MethodSpec(cellDesc, "w3",
                new ProtoSpec("V", moDesc, grpDesc, "Z", "Z", "Z", "Z"), 0x0001,
                new short[]{0x000e}, 7, 7);
        MethodSpec drawSide = new MethodSpec(cellDesc, "w1",
                new ProtoSpec("V", "Landroid/graphics/Canvas;", "Z"), 0x0001, null, 3, 3);
        // 1-arg tiny wrapper (Cherrygram style) -> called by real drawOutboundsContent
        MethodSpec drawSideWrap = new MethodSpec(cellDesc, "s0",
                new ProtoSpec("V", "Landroid/graphics/Canvas;"), 0x0001, null, 3, 2);
        MethodSpec drawOutbounds = new MethodSpec(cellDesc, "h1",
                new ProtoSpec("V", "Landroid/graphics/Canvas;"), 0x0001, null, 3, 2);
        MethodSpec hasOutbounds = new MethodSpec(cellDesc, "k2", new ProtoSpec("Z"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1);
        MethodSpec padTopAnim = new MethodSpec(cellDesc, "q3", new ProtoSpec("I"), 0x0001,
                new short[]{0x0012, 0x000f}, 1, 1);
        cell.methods.addAll(Arrays.asList(measureTime, setMsg, drawSide, drawSideWrap, drawOutbounds, hasOutbounds, padTopAnim));
        for (int i = 0; i < 200; i++) {
            cell.methods.add(new MethodSpec(cellDesc, "m" + i, new ProtoSpec("V"), 0x0001,
                    new short[]{0x000e}, 1, 1));
        }

        ClassSpec listView = fix.addClass(listViewDesc, "Landroid/view/ViewGroup;", 0x0001);
        MethodSpec drawChild = new MethodSpec(listViewDesc, "drawChild",
                new ProtoSpec("Z", "Landroid/graphics/Canvas;", "Landroid/view/View;", "J"), 0x0001,
                null, 6, 5);
        listView.methods.add(drawChild);

        fix.delayedCode.add(() -> {
            int sShare = fix.strIdx.get("drawableShareIcon");
            int mDrawSide = fix.methIdx.get(cellDesc + "#w1" + TinyDexFixture.protoKey(drawSide.proto));
            int mDrawSideWrap = fix.methIdx.get(cellDesc + "#s0" + TinyDexFixture.protoKey(drawSideWrap.proto));
            int mDrawOb = fix.methIdx.get(cellDesc + "#h1" + TinyDexFixture.protoKey(drawOutbounds.proto));
            int mHasOb = fix.methIdx.get(cellDesc + "#k2" + TinyDexFixture.protoKey(hasOutbounds.proto));
            int mPadTop = fix.methIdx.get(cellDesc + "#q3" + TinyDexFixture.protoKey(padTopAnim.proto));
            int mSave = fix.methIdx.get("Landroid/graphics/Canvas;#save" + TinyDexFixture.protoKey(canvasSave.proto));
            int mTrans = fix.methIdx.get("Landroid/graphics/Canvas;#translate" + TinyDexFixture.protoKey(canvasTranslate.proto));
            int mGetX = fix.methIdx.get("Landroid/view/View;#getX" + TinyDexFixture.protoKey(viewGetX.proto));
            int mGetY = fix.methIdx.get("Landroid/view/View;#getY" + TinyDexFixture.protoKey(viewGetY.proto));

            drawSide.insns = padInsns(new short[]{0x001a, (short) sShare}, 20);
            drawSideWrap.insns = new short[]{0x306e, (short) mDrawSide, 0x0000, 0x000e};
            drawOutbounds.insns = padInsns(new short[]{0x206e, (short) mDrawSideWrap, 0x0000}, 24);
            drawChild.insns = new short[]{
                    0x106e, (short) mHasOb, 0x0000,
                    0x106e, (short) mSave, 0x0000,
                    0x106e, (short) mGetX, 0x0000,
                    0x106e, (short) mGetY, 0x0000,
                    0x106e, (short) mPadTop, 0x0000,
                    0x306e, (short) mTrans, 0x0000,
                    0x206e, (short) mDrawOb, 0x0000,
                    0x0012, 0x000f
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        ChatCellResolver.resolveChatMessageCell(ctx, scanner, null, moDesc, null);

        assertEquals("w1", ctx.methodMap.get("ChatMessageCell#drawSideButton"));
        assertEquals("h1", ctx.methodMap.get("ChatMessageCell#drawOutboundsContent"));
        assertEquals("k2", ctx.methodMap.get("ChatMessageCell#hasOutboundsContent"));
        assertEquals("q3", ctx.methodMap.get("ChatMessageCell#getPaddingTopAnimated"));
    }

    @Test
    public void resolvesObfuscatedLanguageDetectorFromTranslateController() throws Exception {
        Field schemaF = AutoMappingResolver.class.getDeclaredField("SCHEMA_VERSION");
        schemaF.setAccessible(true);
        assertTrue("Expected SCHEMA_VERSION >= 236", schemaF.getInt(null) >= 236);

        TinyDexFixture fix = new TinyDexFixture();
        String baseCtrlDesc = "Lbc0;";
        String tcDesc = "Le0c;";
        String ldDesc = "Lsle;";
        String strCbDesc = "Ldv5;";
        String errCbDesc = "Lcv5;";
        String taskDesc = "Lcom/google/android/gms/tasks/Task;";

        fix.addClass(baseCtrlDesc, "Ljava/lang/Object;", 0x0001);
        fix.addString("translating_dialog_languages2");

        ClassSpec strCb = fix.addClass(strCbDesc, "Ljava/lang/Object;", 0x0601);
        strCb.methods.add(new MethodSpec(strCbDesc, "a", new ProtoSpec("V", "Ljava/lang/String;"), 0x0401, null, 2, 2));
        ClassSpec errCb = fix.addClass(errCbDesc, "Ljava/lang/Object;", 0x0601);
        errCb.methods.add(new MethodSpec(errCbDesc, "k", new ProtoSpec("V", "Ljava/lang/Exception;"), 0x0401, null, 2, 2));

        ClassSpec taskCls = fix.addClass(taskDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec addSuccess = new MethodSpec(taskDesc, "addOnSuccessListener",
                new ProtoSpec(taskDesc, "Ljava/lang/Object;"), 0x0001, new short[]{0x0011}, 2, 2);
        taskCls.methods.add(addSuccess);

        ClassSpec ldCls = fix.addClass(ldDesc, "Ljava/lang/Object;", 0x0401);
        MethodSpec ldDetect4 = new MethodSpec(ldDesc, "b",
                new ProtoSpec("V", "Ljava/lang/String;", strCbDesc, errCbDesc, "Z"), 0x0009, null, 4, 4);
        ldCls.methods.add(ldDetect4);

        ClassSpec tcCls = fix.addClass(tcDesc, baseCtrlDesc, 0x0001);
        MethodSpec tcInit = new MethodSpec(tcDesc, "init", new ProtoSpec("V"), 0x0001, null, 2, 1);
        MethodSpec tcDetect = new MethodSpec(tcDesc, "k", new ProtoSpec("V"), 0x0001, null, 5, 1);
        tcCls.methods.addAll(Arrays.asList(tcInit, tcDetect));

        fix.delayedCode.add(() -> {
            int sLangs = fix.strIdx.get("translating_dialog_languages2");
            int mAddSucc = fix.methIdx.get(taskDesc + "#addOnSuccessListener" + TinyDexFixture.protoKey(addSuccess.proto));
            int mDetect4 = fix.methIdx.get(ldDesc + "#b" + TinyDexFixture.protoKey(ldDetect4.proto));

            tcInit.insns = new short[]{0x001a, (short) sLangs, 0x000e};
            ldDetect4.insns = new short[]{0x206e, (short) mAddSucc, 0x0000, 0x000e};
            tcDetect.insns = new short[]{0x4071, (short) mDetect4, 0x0000, 0x000e};
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        TranslateResolver.resolveTranslateController(ctx, scanner, baseCtrlDesc, null, null);

        assertEquals("sle", ctx.classMap.get(ClassNames.LANGUAGE_DETECTOR));
        assertEquals("b", ctx.methodMap.get("LanguageDetector#detectLanguage"));
    }

    @Test
    public void resolvesCurrentMessageObjectInsteadOfMessageObjectToSetInGetMessageObject() throws Exception {
        Field schemaF = AutoMappingResolver.class.getDeclaredField("SCHEMA_VERSION");
        schemaF.setAccessible(true);
        assertTrue("Expected SCHEMA_VERSION >= 265", schemaF.getInt(null) >= 265);

        TinyDexFixture fix = new TinyDexFixture();
        String cellDesc = "Lg92;";
        String moDesc = "Lw07;";
        String grpDesc = "Lr07;";
        fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(grpDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/graphics/Canvas;", "Ljava/lang/Object;", 0x0001);

        ClassSpec cell = fix.addClass(cellDesc, "Landroid/view/ViewGroup;", 0x0001);
        for (int i = 0; i < 305; i++) cell.fields.add(new FieldSpec(cellDesc, "f" + i, "I", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "S5", moDesc, 0x0001)); // real currentMessageObject
        cell.fields.add(new FieldSpec(cellDesc, "T5", moDesc, 0x0001)); // messageObjectToSet (null 99.99% of the time)

        MethodSpec measureTime = new MethodSpec(cellDesc, "X2", new ProtoSpec("V", moDesc), 0x0001,
                padInsns(new short[]{0x000e}, 1050), 2, 2);
        MethodSpec setMsg = new MethodSpec(cellDesc, "w3",
                new ProtoSpec("V", moDesc, grpDesc, "Z", "Z", "Z", "Z"), 0x0001,
                new short[]{0x000e}, 7, 7);
        // Mirrors Telegram's getMessageObject(): reads messageObjectToSet (T5) first, then currentMessageObject (S5)
        MethodSpec getMsgObj = new MethodSpec(cellDesc, "getMessageObject", new ProtoSpec(moDesc), 0x0001,
                null, 2, 1);
        MethodSpec hasOutbounds = new MethodSpec(cellDesc, "k2", new ProtoSpec("Z"), 0x0001,
                null, 2, 1);
        MethodSpec drawHelper = new MethodSpec(cellDesc, "h1", new ProtoSpec("V", "Landroid/graphics/Canvas;"), 0x0001,
                null, 3, 2);
        cell.methods.addAll(Arrays.asList(measureTime, setMsg, getMsgObj, hasOutbounds, drawHelper));
        for (int i = 0; i < 200; i++) {
            cell.methods.add(new MethodSpec(cellDesc, "m" + i, new ProtoSpec("V"), 0x0001,
                    new short[]{0x000e}, 1, 1));
        }

        fix.delayedCode.add(() -> {
            int fS5 = fix.fieldIdx.get(cellDesc + "#S5:" + moDesc);
            int fT5 = fix.fieldIdx.get(cellDesc + "#T5:" + moDesc);
            // iget-object v0, p0, T5; iget-object v0, p0, S5; return-object v0
            getMsgObj.insns = new short[]{
                    0x0054, (short) fT5,
                    0x0054, (short) fS5,
                    0x0011
            };
            hasOutbounds.insns = new short[]{
                    0x0054, (short) fS5,
                    0x0012, 0x000f
            };
            drawHelper.insns = new short[]{
                    0x0054, (short) fS5,
                    0x000e
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        ChatCellResolver.resolveChatMessageCell(ctx, scanner, null, moDesc, null);

        assertEquals("getMessageObject", ctx.methodMap.get("ChatMessageCell#getMessageObject"));
        assertEquals("S5", ctx.fieldMap.get("ChatMessageCell#currentMessageObject"));
    }
}
