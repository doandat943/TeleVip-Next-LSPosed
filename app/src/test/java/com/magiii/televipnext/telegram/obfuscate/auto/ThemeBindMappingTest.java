package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ThemeResolver;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ThemeBindMappingTest {

    private static short[] padInsns(short[] head, int totalLen) {
        short[] out = new short[Math.max(totalLen, head.length + 1)];
        System.arraycopy(head, 0, out, 0, head.length);
        out[out.length - 1] = 0x000e;
        return out;
    }

    @Test
    public void schemaVersionIsAtLeast234() throws Exception {
        Field f = AutoMappingResolver.class.getDeclaredField("SCHEMA_VERSION");
        f.setAccessible(true);
        assertTrue("Expected SCHEMA_VERSION >= 234", f.getInt(null) >= 234);
    }

    @Test
    public void resolvesUnobfuscatedThemeBindAndPrefersWalkOverAccept() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String ablDesc = "Lorg/telegram/ui/ActionBar/ActionBarLayout;";
        String bfDesc = "Lorg/telegram/ui/ActionBar/BaseFragment;";
        String tbDesc = "Lorg/telegram/ui/ActionBar/ThemeBind;";
        String walkerDesc = "Lorg/telegram/ui/ActionBar/ThemeBind$Walker;";
        String themeDesc = "Lorg/telegram/ui/ActionBar/Theme;";
        String laDesc = "Lorg/telegram/ui/LaunchActivity;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/util/List;", "Ljava/lang/Object;", 0x0601);
        fix.addClass("Ljava/util/HashSet;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(themeDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(laDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec bf = fix.addClass(bfDesc, "Ljava/lang/Object;", 0x0001);
        bf.methods.add(new MethodSpec(bfDesc, "onThemeColorsChanged", new ProtoSpec("V"), 0x0001,
                new short[]{0x000e}, 1, 1));

        ClassSpec walker = fix.addClass(walkerDesc, "Ljava/lang/Object;", 0x0001);
        // Consumer#accept(View) is smaller, walk(View) is named "walk"
        walker.methods.add(new MethodSpec(walkerDesc, "accept", new ProtoSpec("V", "Landroid/view/View;"), 0x0001,
                padInsns(new short[]{0x000e}, 4), 2, 2));
        walker.methods.add(new MethodSpec(walkerDesc, "walk", new ProtoSpec("V", "Landroid/view/View;"), 0x0001,
                padInsns(new short[]{0x000e}, 40), 2, 2));
        walker.methods.add(new MethodSpec(walkerDesc, "end", new ProtoSpec("V"), 0x0001,
                new short[]{0x000e}, 1, 1));

        ClassSpec tb = fix.addClass(tbDesc, "Ljava/lang/Object;", 0x0001);
        tb.methods.add(new MethodSpec(tbDesc, "obtainWalker",
                new ProtoSpec(walkerDesc, "Z", "I", "Ljava/util/HashSet;"), 0x0009,
                new short[]{0x0012, 0x0011}, 4, 3));

        ClassSpec abl = fix.addClass(ablDesc, "Ljava/lang/Object;", 0x0001);
        abl.methods.add(new MethodSpec(ablDesc, "getFragmentStack", new ProtoSpec("Ljava/util/List;"), 0x0001,
                new short[]{0x0012, 0x0011}, 2, 1));
        abl.methods.add(new MethodSpec(ablDesc, "notifyFragmentsThemeColorsChanged", new ProtoSpec("V"), 0x0001,
                padInsns(new short[]{0x000e}, 20), 2, 1));

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());

        ThemeResolver.resolveThemeBind(ctx, scanner, themeDesc, bfDesc, laDesc);

        assertEquals("org.telegram.ui.ActionBar.ActionBarLayout", ctx.classMap.get(ClassNames.ACTION_BAR_LAYOUT));
        assertEquals("org.telegram.ui.ActionBar.ThemeBind", ctx.classMap.get(ClassNames.THEME_BIND));
        assertEquals("obtainWalker", ctx.methodMap.get("ThemeBind#obtainWalker"));
        assertEquals("walk", ctx.methodMap.get("ThemeBindWalker#walk"));
        assertEquals("end", ctx.methodMap.get("ThemeBindWalker#end"));
        assertEquals("notifyFragmentsThemeColorsChanged", ctx.methodMap.get("ActionBarLayout#notifyFragmentsThemeColorsChanged"));
        assertEquals("getFragmentStack", ctx.methodMap.get("ActionBarLayout#getFragmentStack"));
        assertEquals("onThemeColorsChanged", ctx.methodMap.get("BaseFragment#onThemeColorsChanged"));
    }

    @Test
    public void resolvesFullyObfuscatedThemeBindAndBaseFragmentOnThemeColorsChanged() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String ablDesc = "Lorg/telegram/ui/ActionBar/ActionBarLayout;";
        String bfDesc = "Lre0;";
        String tbDesc = "Lkfe;";
        String walkerDesc = "Ljfe;";
        String themeDesc = "Lmee;";
        String laDesc = "Lorg/telegram/ui/LaunchActivity;";

        fix.addClass("Landroid/view/View;", "Ljava/lang/Object;", 0x0001);
        fix.addClass("Ljava/util/List;", "Ljava/lang/Object;", 0x0601);
        fix.addClass("Ljava/util/HashSet;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(themeDesc, "Ljava/lang/Object;", 0x0001);

        ClassSpec bf = fix.addClass(bfDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec bfOnTheme = new MethodSpec(bfDesc, "U1", new ProtoSpec("V"), 0x0001,
                new short[]{0x000e}, 1, 1);
        bf.methods.add(bfOnTheme);

        ClassSpec walker = fix.addClass(walkerDesc, "Ljava/lang/Object;", 0x0001);
        // Obfuscated accept(View) is tiny; obfuscated walk(View) is larger
        walker.methods.add(new MethodSpec(walkerDesc, "accept", new ProtoSpec("V", "Landroid/view/View;"), 0x0001,
                padInsns(new short[]{0x000e}, 5), 2, 2));
        walker.methods.add(new MethodSpec(walkerDesc, "b", new ProtoSpec("V", "Landroid/view/View;"), 0x0001,
                padInsns(new short[]{0x000e}, 50), 2, 2));
        walker.methods.add(new MethodSpec(walkerDesc, "a", new ProtoSpec("V"), 0x0001,
                new short[]{0x000e}, 1, 1));

        ClassSpec tb = fix.addClass(tbDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec tbObtain = new MethodSpec(tbDesc, "K",
                new ProtoSpec(walkerDesc, "Z", "I", "Ljava/util/HashSet;"), 0x0009,
                new short[]{0x0012, 0x0011}, 4, 3);
        MethodSpec tbUpdateAll = new MethodSpec(tbDesc, "a0",
                new ProtoSpec("V", ablDesc, "Z"), 0x0009,
                new short[]{0x000e}, 2, 2);
        MethodSpec tbAnimStep = new MethodSpec(tbDesc, "Z", new ProtoSpec("V", "F"), 0x0009,
                new short[]{0x000e}, 2, 1);
        tb.methods.add(tbObtain);
        tb.methods.add(tbUpdateAll);
        tb.methods.add(tbAnimStep);

        ClassSpec abl = fix.addClass(ablDesc, "Ljava/lang/Object;", 0x0001);
        // Two ()List methods: G (36 insns) and x (3 insns getter for fragmentStack)
        abl.methods.add(new MethodSpec(ablDesc, "G", new ProtoSpec("Ljava/util/List;"), 0x0001,
                padInsns(new short[]{0x0012, 0x0011}, 36), 2, 1));
        abl.methods.add(new MethodSpec(ablDesc, "x", new ProtoSpec("Ljava/util/List;"), 0x0001,
                new short[]{0x0000, 0x0012, 0x0011}, 2, 1));
        MethodSpec ablSetAnim = new MethodSpec(ablDesc, "setThemeAnimationValue", new ProtoSpec("V", "F"), 0x0001,
                null, 2, 2);
        MethodSpec ablNotify = new MethodSpec(ablDesc, "L", new ProtoSpec("V"), 0x0001, null, 2, 1);
        abl.methods.add(ablSetAnim);
        abl.methods.add(ablNotify);

        ClassSpec la = fix.addClass(laDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec laHelper = new MethodSpec(laDesc, "a0", new ProtoSpec("V"), 0x0001, null, 2, 1);
        MethodSpec laDidRecv = new MethodSpec(laDesc, "didReceivedNotification",
                new ProtoSpec("V", "I", "I", "[Ljava/lang/Object;"), 0x0001, null, 4, 4);
        la.methods.add(laHelper);
        la.methods.add(laDidRecv);

        fix.delayedCode.add(() -> {
            int mTbAnim = fix.methIdx.get(tbDesc + "#Z" + TinyDexFixture.protoKey(tbAnimStep.proto));
            int mTbUpdateAll = fix.methIdx.get(tbDesc + "#a0" + TinyDexFixture.protoKey(tbUpdateAll.proto));
            int mBfOnTheme = fix.methIdx.get(bfDesc + "#U1" + TinyDexFixture.protoKey(bfOnTheme.proto));
            int mAblNotify = fix.methIdx.get(ablDesc + "#L" + TinyDexFixture.protoKey(ablNotify.proto));
            int mLaHelper = fix.methIdx.get(laDesc + "#a0" + TinyDexFixture.protoKey(laHelper.proto));

            ablSetAnim.insns = new short[]{
                    0x1071, (short) mTbAnim, 0x0000,
                    0x000e
            };
            ablNotify.insns = padInsns(new short[]{
                    0x106e, (short) mBfOnTheme, 0x0000
            }, 30);
            laHelper.insns = new short[]{
                    0x106e, (short) mAblNotify, 0x0000,
                    0x000e
            };
            laDidRecv.insns = new short[]{
                    0x2071, (short) mTbUpdateAll, 0x0000,
                    0x106e, (short) mLaHelper, 0x0000,
                    0x000e
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());

        ThemeResolver.resolveThemeBind(ctx, scanner, themeDesc, bfDesc, laDesc);

        assertEquals("kfe", ctx.classMap.get(ClassNames.THEME_BIND));
        assertEquals("K", ctx.methodMap.get("ThemeBind#obtainWalker"));
        assertEquals("b", ctx.methodMap.get("ThemeBindWalker#walk"));
        assertEquals("a", ctx.methodMap.get("ThemeBindWalker#end"));
        assertEquals("x", ctx.methodMap.get("ActionBarLayout#getFragmentStack"));
        assertEquals("L", ctx.methodMap.get("ActionBarLayout#notifyFragmentsThemeColorsChanged"));
        assertEquals("U1", ctx.methodMap.get("BaseFragment#onThemeColorsChanged"));
    }

    @Test
    public void skipsThemeBindCleanlyWhenClientPredatesThemeBind() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String ablDesc = "Lorg/telegram/ui/ActionBar/ActionBarLayout;";
        String bfDesc = "Lorg/telegram/ui/ActionBar/BaseFragment;";
        String themeDesc = "Lorg/telegram/ui/ActionBar/Theme;";
        String laDesc = "Lorg/telegram/ui/LaunchActivity;";

        fix.addClass("Ljava/util/List;", "Ljava/lang/Object;", 0x0601);
        fix.addClass(themeDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(bfDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(laDesc, "Ljava/lang/Object;", 0x0001);
        ClassSpec abl = fix.addClass(ablDesc, "Ljava/lang/Object;", 0x0001);
        abl.methods.add(new MethodSpec(ablDesc, "getFragmentStack", new ProtoSpec("Ljava/util/List;"), 0x0001,
                new short[]{0x0012, 0x0011}, 2, 1));

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());

        ThemeResolver.resolveThemeBind(ctx, scanner, themeDesc, bfDesc, laDesc);

        assertFalse(ctx.classMap.containsKey(ClassNames.THEME_BIND));
        assertNull(ctx.methodMap.get("ThemeBind#obtainWalker"));
        assertNull(ctx.methodMap.get("ThemeBindWalker#walk"));
        assertNull(ctx.methodMap.get("ThemeBindWalker#end"));
        assertEquals("getFragmentStack", ctx.methodMap.get("ActionBarLayout#getFragmentStack"));
    }
}
