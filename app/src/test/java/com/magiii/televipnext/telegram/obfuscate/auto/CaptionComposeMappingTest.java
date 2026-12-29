package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.FieldSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.core.TranslateResolver;

import org.junit.Test;

import java.util.LinkedHashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CaptionComposeMappingTest {

    @Test
    public void resolvesObfuscatedEditTextEmojiCaptionContainerViewAndChatAttachAlert() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String bfDesc = "Lbf0;";
        String ucDesc = "Luc0;";
        String etCapDesc = "Lec0;";
        String eteDesc = "Lete0;";
        String eteSubA = "LeteA;";
        String eteSubB = "LeteB;";
        String eteSubCcv = "LeteC;";
        String ccvDesc = "Lccv0;";
        String cpvDesc = "Lcpv0;";
        String pvDesc = "Lorg/telegram/ui/PhotoViewer;";
        String plDesc = "Lpl0;";
        String caaDesc = "Lcaa0;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/widget/FrameLayout;", "Landroid/view/ViewGroup;", 0x0001);
        fix.addClass("Landroid/widget/TextView;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/widget/EditText;", "Landroid/widget/TextView;", 0x0001);
        fix.addClass("Landroid/app/Dialog;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(bfDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(etCapDesc, "Landroid/widget/EditText;", 0x0001);
        fix.addClass(plDesc, "Landroid/widget/FrameLayout;", 0x0001);

        ClassSpec uc = fix.addClass(ucDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec ucGetInst = new MethodSpec(ucDesc, "g", new ProtoSpec(ucDesc, "I"), 0x0009,
                new short[]{0x0012, 0x0011}, 2, 1);
        uc.methods.add(ucGetInst);

        // Obfuscated EditTextEmoji: field "a" (EditTextCaption), "h" (BaseFragment),
        // "c0" (emojiViewCacheType, mutated outside ctor), "L" (currentStyle, ctor-only + read heavily)
        ClassSpec ete = fix.addClass(eteDesc, "Landroid/widget/FrameLayout;", 0x0001);
        ete.fields.add(new FieldSpec(eteDesc, "a", etCapDesc, 0x0001));
        ete.fields.add(new FieldSpec(eteDesc, "h", bfDesc, 0x0001));
        ete.fields.add(new FieldSpec(eteDesc, "c0", "I", 0x0001));
        ete.fields.add(new FieldSpec(eteDesc, "L", "I", 0x0001));
        ete.fields.add(new FieldSpec(eteDesc, "x", "I", 0x0001));
        MethodSpec eteInit = new MethodSpec(eteDesc, "<init>", new ProtoSpec("V", "I"), 0x10001, null, 3, 2);
        MethodSpec eteSetCache = new MethodSpec(eteDesc, "s", new ProtoSpec("V", "I"), 0x0001, null, 3, 2);
        MethodSpec eteCheckStyle = new MethodSpec(eteDesc, "u", new ProtoSpec("V"), 0x0001, null, 3, 1);
        MethodSpec eteAttach = new MethodSpec(eteDesc, "onAttachedToWindow", new ProtoSpec("V"), 0x0001,
                new short[]{0x000e}, 1, 1);
        ete.methods.add(eteInit);
        ete.methods.add(eteSetCache);
        ete.methods.add(eteCheckStyle);
        ete.methods.add(eteAttach);

        fix.addClass(eteSubA, eteDesc, 0x0001);
        fix.addClass(eteSubB, eteDesc, 0x0001);
        fix.addClass(eteSubCcv, eteDesc, 0x0001);

        // Obfuscated CaptionContainerView (>= 40 fields, direct FrameLayout subclass, holds eteSubCcv,
        // unique long field "y" = dialogId, int field "V" passed to UserConfig.getInstance)
        ClassSpec ccv = fix.addClass(ccvDesc, "Landroid/widget/FrameLayout;", 0x0001);
        ccv.fields.add(new FieldSpec(ccvDesc, "f", eteSubCcv, 0x0001));
        ccv.fields.add(new FieldSpec(ccvDesc, "y", "J", 0x0001));
        ccv.fields.add(new FieldSpec(ccvDesc, "O", "I", 0x0001));
        ccv.fields.add(new FieldSpec(ccvDesc, "V", "I", 0x0001));
        for (int i = 0; i < 38; i++) {
            ccv.fields.add(new FieldSpec(ccvDesc, "p" + i, "Z", 0x0001));
        }
        MethodSpec ccvLimit = new MethodSpec(ccvDesc, "k", new ProtoSpec("I"), 0x0001, null, 3, 1);
        ccv.methods.add(ccvLimit);

        // CaptionPhotoViewer extends CaptionContainerView, referenced by PhotoViewer
        fix.addClass(cpvDesc, ccvDesc, 0x0001);
        ClassSpec pv = fix.addClass(pvDesc, "Ljava/lang/Object;", 0x0001);
        pv.fields.add(new FieldSpec(pvDesc, "V1", cpvDesc, 0x0001));
        pv.fields.add(new FieldSpec(pvDesc, "W1", cpvDesc, 0x0001));

        // Obfuscated ChatAttachAlert: Dialog subclass with photoLayout field + two EditTextEmoji subclasses.
        // Deliberately name commentTextView "x1" and topCommentTextView "H1" (reverse alphabetical order,
        // matching Telegraph) to prove ctor write-order & read-count disambiguation!
        ClassSpec caa = fix.addClass(caaDesc, "Landroid/app/Dialog;", 0x0001);
        caa.fields.add(new FieldSpec(caaDesc, "pl", plDesc, 0x0001));
        caa.fields.add(new FieldSpec(caaDesc, "H1", eteSubB, 0x0001));
        caa.fields.add(new FieldSpec(caaDesc, "x1", eteSubA, 0x0001));
        MethodSpec caaInit = new MethodSpec(caaDesc, "<init>", new ProtoSpec("V"), 0x10001, null, 3, 1);
        MethodSpec caaUse = new MethodSpec(caaDesc, "m", new ProtoSpec("V"), 0x0001, null, 3, 1);
        caa.methods.add(caaInit);
        caa.methods.add(caaUse);

        fix.delayedCode.add(() -> {
            int fEteCache = fix.fieldIdx.get(eteDesc + "#c0:I");
            int fEteStyle = fix.fieldIdx.get(eteDesc + "#L:I");
            int fCcvAcc = fix.fieldIdx.get(ccvDesc + "#V:I");
            int mUcGetInst = fix.methIdx.get(ucDesc + "#g" + TinyDexFixture.protoKey(ucGetInst.proto));
            int fCaaComment = fix.fieldIdx.get(caaDesc + "#x1:" + eteSubA);
            int fCaaTopComment = fix.fieldIdx.get(caaDesc + "#H1:" + eteSubB);

            eteInit.insns = new short[]{
                    0x0059, (short) fEteCache,
                    0x0059, (short) fEteStyle,
                    0x000e
            };
            eteSetCache.insns = new short[]{
                    0x0059, (short) fEteCache,
                    0x000e
            };
            eteCheckStyle.insns = new short[]{
                    0x0052, (short) fEteStyle,
                    0x0052, (short) fEteStyle,
                    0x000e
            };
            ccvLimit.insns = new short[]{
                    0x0052, (short) fCcvAcc,
                    0x1071, (short) mUcGetInst, 0x0000,
                    0x0012, 0x000f
            };
            // Write x1 (commentTextView) FIRST, H1 (topCommentTextView) SECOND
            caaInit.insns = new short[]{
                    0x005b, (short) fCaaComment,
                    0x005b, (short) fCaaTopComment,
                    0x000e
            };
            caaUse.insns = new short[]{
                    0x0054, (short) fCaaComment,
                    0x0054, (short) fCaaComment,
                    0x0054, (short) fCaaTopComment,
                    0x000e
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        ctx.addClass(ClassNames.BASE_FRAGMENT, bfDesc);
        ctx.addClass(ClassNames.USER_CONFIG, ucDesc);
        ctx.addMethod("UserConfig", "getInstance", "g");
        ctx.addClass(ClassNames.CHAT_ATTACH_ALERT_PHOTO_LAYOUT, plDesc);

        TranslateResolver.resolveCaptionComposeTargets(ctx, scanner, bfDesc, ucDesc, pvDesc);

        assertTrue("Expected zero missedSymbols but got " + ctx.missedSymbols, ctx.missedSymbols.isEmpty());
        assertEquals("ete0", ctx.classMap.get(ClassNames.EDIT_TEXT_EMOJI));
        assertEquals("a", ctx.fieldMap.get("EditTextEmoji#editText"));
        assertEquals("h", ctx.fieldMap.get("EditTextEmoji#parentFragment"));
        assertEquals("L", ctx.fieldMap.get("EditTextEmoji#currentStyle"));

        assertEquals("ccv0", ctx.classMap.get(ClassNames.CAPTION_CONTAINER_VIEW));
        assertEquals("y", ctx.fieldMap.get("CaptionContainerView#dialogId"));
        assertEquals("V", ctx.fieldMap.get("CaptionContainerView#currentAccount"));

        assertEquals("caa0", ctx.classMap.get(ClassNames.CHAT_ATTACH_ALERT));
        assertEquals("x1", ctx.fieldMap.get("ChatAttachAlert#commentTextView"));
        assertEquals("H1", ctx.fieldMap.get("ChatAttachAlert#topCommentTextView"));
    }
}
