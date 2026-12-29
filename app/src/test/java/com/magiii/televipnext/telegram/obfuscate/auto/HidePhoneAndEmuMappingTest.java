package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.FieldSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.core.PrivacyExtrasResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.HidePhoneResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiCoreResolver;

import org.junit.Test;

import java.util.LinkedHashMap;

import static org.junit.Assert.assertEquals;

public class HidePhoneAndEmuMappingTest {

    private static short[] padInsns(short[] head, int totalLen) {
        short[] out = new short[Math.max(totalLen, head.length + 1)];
        System.arraycopy(head, 0, out, 0, head.length);
        out[out.length - 1] = 0x000e;
        return out;
    }

    @Test
    public void resolvesObfuscatedUserInfoActivityFillItemsAndSettingCellTitleView() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String uItemDesc = "Lh3c;";
        String uaDesc = "Lq4c;";
        String urvDesc = "Lv4c;";
        String cellDesc = "Le7a;";
        String factoryDesc = "Ld7a;";
        String uiaDesc = "Lorg/telegram/ui/UserInfoActivity;";

        fix.addClass("Landroid/content/Context;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/view/ViewGroup;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/widget/LinearLayout;", "Landroid/view/ViewGroup;", 0x0001);
        fix.addClass("Landroid/widget/ImageView;", "Landroid/view/View;", 0x0001);
        fix.addClass("Landroid/widget/TextView;", "Landroid/view/View;", 0x0001);
        fix.addClass("Ljava/util/ArrayList;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/lang/CharSequence;", "Ljava/lang/Object;", 0x0401);
        fix.addClass(uaDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(urvDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec uItem = fix.addClass(uItemDesc, "Ljava/lang/Object;", 0x0001);
        uItem.fields.add(new FieldSpec(uItemDesc, "d", "I", 0x0001));
        uItem.fields.add(new FieldSpec(uItemDesc, "m", "Ljava/lang/CharSequence;", 0x0001));
        uItem.fields.add(new FieldSpec(uItemDesc, "n", "Ljava/lang/CharSequence;", 0x0001));

        ClassSpec cell = fix.addClass(cellDesc, "Landroid/widget/LinearLayout;", 0x0001);
        cell.fields.add(new FieldSpec(cellDesc, "d", "Landroid/widget/ImageView;", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "e", "Landroid/widget/TextView;", 0x0001));
        cell.fields.add(new FieldSpec(cellDesc, "f", "Landroid/widget/TextView;", 0x0001));
        MethodSpec cellInit = new MethodSpec(cellDesc, "<init>",
                new ProtoSpec("V", "Landroid/content/Context;"), 0x10001,
                new short[]{0x000e}, 2, 2);
        cell.methods.add(cellInit);

        ClassSpec factory = fix.addClass(factoryDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec ofMeth = new MethodSpec(factoryDesc, "i",
                new ProtoSpec(uItemDesc, "I", "I", "I", "I",
                        "Ljava/lang/CharSequence;", "Ljava/lang/CharSequence;", "Ljava/lang/CharSequence;"),
                0x0009, null, 8, 7);
        MethodSpec createView = new MethodSpec(factoryDesc, "d",
                new ProtoSpec("Landroid/view/View;", "Landroid/content/Context;"), 0x0001, null, 3, 2);
        MethodSpec bindView = new MethodSpec(factoryDesc, "b",
                new ProtoSpec("V", "Landroid/view/View;", uItemDesc, "Z", uaDesc, urvDesc),
                0x0001, null, 7, 6);
        factory.methods.add(ofMeth);
        factory.methods.add(createView);
        factory.methods.add(bindView);

        ClassSpec uia = fix.addClass(uiaDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec uiaFill = new MethodSpec(uiaDesc, "Z",
                new ProtoSpec("V", "Ljava/util/ArrayList;", uaDesc), 0x0001,
                padInsns(new short[]{0x000e}, 240), 4, 3);
        uia.methods.add(uiaFill);

        fix.delayedCode.add(() -> {
            int fUId = fix.fieldIdx.get(uItemDesc + "#d:I");
            int fUText = fix.fieldIdx.get(uItemDesc + "#m:Ljava/lang/CharSequence;");
            int fUSub = fix.fieldIdx.get(uItemDesc + "#n:Ljava/lang/CharSequence;");
            int fIcon = fix.fieldIdx.get(cellDesc + "#d:Landroid/widget/ImageView;");
            int fTitle = fix.fieldIdx.get(cellDesc + "#e:Landroid/widget/TextView;");
            int fSub = fix.fieldIdx.get(cellDesc + "#f:Landroid/widget/TextView;");
            int mCellInit = fix.methIdx.get(cellDesc + "#<init>" + TinyDexFixture.protoKey(cellInit.proto));

            ofMeth.insns = new short[]{
                    0x0059, (short) fUId,
                    0x005b, (short) fUText,
                    0x005b, (short) fUSub,
                    0x0012, 0x0011
            };
            createView.insns = new short[]{
                    0x2070, (short) mCellInit, 0x0000,
                    0x0012, 0x0011
            };
            // R8-inlined SettingCell#set inside Factory#bindView reads iconView(d), titleView(e), subtitleView(f)
            bindView.insns = new short[]{
                    0x0054, (short) fIcon,
                    0x0054, (short) fTitle,
                    0x0054, (short) fSub,
                    0x000e
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        ctx.addClass(ClassNames.UNIVERSAL_ADAPTER, uaDesc);

        UiCoreResolver.resolveSettingsClasses(ctx, scanner);
        HidePhoneResolver.resolveHidePhoneTargets(ctx, scanner);

        assertEquals("e", ctx.fieldMap.get("SettingsActivity$SettingCell#titleView"));
        assertEquals("org.telegram.ui.UserInfoActivity", ctx.classMap.get(ClassNames.USER_INFO_ACTIVITY));
        assertEquals("Z", ctx.methodMap.get("UserInfoActivity#fillItems"));
    }

    @Test
    public void resolvesObfuscatedEmuDetectorUsingNoxAndDroid4xNeedles() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String emuDesc = "Lly3;";

        fix.addString("fstab.nox");
        fix.addString("init.nox.rc");
        fix.addString("droid4x");

        ClassSpec emu = fix.addClass(emuDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec detect = new MethodSpec(emuDesc, "a", new ProtoSpec("Z"), 0x0001, null, 2, 1);
        emu.methods.add(detect);

        fix.delayedCode.add(() -> {
            int s1 = fix.strIdx.get("fstab.nox");
            int s2 = fix.strIdx.get("init.nox.rc");
            int s3 = fix.strIdx.get("droid4x");
            short[] head = new short[]{
                    0x001a, (short) s1,
                    0x001a, (short) s2,
                    0x001a, (short) s3,
                    0x0012, 0x000f
            };
            short[] padded = new short[320];
            System.arraycopy(head, 0, padded, 0, head.length);
            padded[padded.length - 1] = 0x000f;
            detect.insns = padded;
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());

        PrivacyExtrasResolver.resolvePrivacyExtras(ctx, scanner, null, null, null, null, null, null, null, null);

        assertEquals("ly3", ctx.classMap.get(ClassNames.EMULATOR_DETECTOR));
        assertEquals("a", ctx.methodMap.get("EmulatorDetector#detect"));
    }
}
