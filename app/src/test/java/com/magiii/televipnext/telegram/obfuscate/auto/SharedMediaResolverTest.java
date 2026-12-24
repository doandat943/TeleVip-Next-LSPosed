package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.FieldSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.features.SharedMediaResolver;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.LinkedHashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SharedMediaResolverTest {

    private static final String APKS_DIR =
            "/home/doandat943/.gemini/antigravity/brain/7399f42c-10ed-43b7-a693-9479115c4843/scratch/client_audit/apks";

    private static MappingContext baseCtx(String layoutClass, String msgClass) {
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        ctx.classMap.put(ClassNames.SHARED_MEDIA_LAYOUT, layoutClass);
        ctx.classMap.put(ClassNames.MESSAGE_OBJECT, msgClass);
        return ctx;
    }

    @Test
    public void schemaVersionIsAtLeast267() throws Exception {
        Field f = AutoMappingResolver.class.getDeclaredField("SCHEMA_VERSION");
        f.setAccessible(true);
        assertTrue("Expected SCHEMA_VERSION >= 267", f.getInt(null) >= 267);
    }

    @Test
    public void resolvesDirectActionAndSelectedForForwardWithFourArgClicks() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String viewDesc = "Landroid/view/View;";
        String layoutDesc = "Lorg/telegram/ui/Components/sml0;";
        String moDesc = "Lorg/telegram/messenger/mo0;";
        String sparseArrDesc = "[Landroid/util/SparseArray;";
        String arrayListDesc = "Ljava/util/ArrayList;";

        fix.addClass("Ljava/lang/Object;", null, 0x0001);
        fix.addClass(viewDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/util/SparseArray;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(arrayListDesc, "Ljava/lang/Object;", 0x0001);
        fix.addType(sparseArrDesc);
        fix.addString("onlySelect");
        fix.addString("canSelectTopics");

        ClassSpec layout = fix.addClass(layoutDesc, viewDesc, 0x0001);
        layout.fields.add(new FieldSpec(layoutDesc, "sel", sparseArrDesc, 0x0001));
        layout.fields.add(new FieldSpec(layoutDesc, "inSel", "Z", 0x0001));

        MethodSpec counter = new MethodSpec(layoutDesc, "upd", new ProtoSpec("V", "I", "Z"), 0x0001,
                new short[]{0x000e}, 3, 3);
        MethodSpec tab = new MethodSpec(layoutDesc, "tab", new ProtoSpec("I"), 0x0001,
                new short[]{0x0012, 0x000f}, 2, 1);
        MethodSpec setMode = new MethodSpec(layoutDesc, "mode", new ProtoSpec("V", "Z"), 0x0001,
                null, 2, 2);
        MethodSpec click = new MethodSpec(layoutDesc, "clk",
                new ProtoSpec("V", "I", viewDesc, moDesc, "I"), 0x0001, null, 5, 5);
        MethodSpec longClick = new MethodSpec(layoutDesc, "lclk",
                new ProtoSpec("Z", moDesc, viewDesc, "I", "Z"), 0x0001, null, 5, 5);
        MethodSpec selectedList = new MethodSpec(layoutDesc, "r", new ProtoSpec(arrayListDesc), 0x0001,
                new short[]{0x0012, 0x0011}, 2, 1);
        MethodSpec action = new MethodSpec(layoutDesc, "act", new ProtoSpec("V", "I", viewDesc), 0x0001,
                null, 3, 3);

        layout.methods.addAll(Arrays.asList(counter, tab, setMode, click, longClick, selectedList, action));

        fix.delayedCode.add(() -> {
            int fSel = fix.fieldIdx.get(layoutDesc + "#sel:" + sparseArrDesc);
            int fInSel = fix.fieldIdx.get(layoutDesc + "#inSel:Z");
            int mCounter = fix.methIdx.get(layoutDesc + "#upd" + TinyDexFixture.protoKey(counter.proto));
            int mTab = fix.methIdx.get(layoutDesc + "#tab" + TinyDexFixture.protoKey(tab.proto));
            int mMode = fix.methIdx.get(layoutDesc + "#mode" + TinyDexFixture.protoKey(setMode.proto));
            int mList = fix.methIdx.get(layoutDesc + "#r" + TinyDexFixture.protoKey(selectedList.proto));
            int sOnly = fix.strIdx.get("onlySelect");
            int sTopics = fix.strIdx.get("canSelectTopics");

            setMode.insns = new short[]{0x105c, (short) fInSel, 0x000e};
            click.insns = new short[]{
                    0x106e, (short) mTab, 0x0000,
                    0x106e, (short) mTab, 0x0000,
                    0x206e, (short) mMode, 0x0000,
                    0x306e, (short) mCounter, 0x0000,
                    0x000e
            };
            longClick.insns = new short[]{
                    0x106e, (short) mTab, 0x0000,
                    0x206e, (short) mMode, 0x0000,
                    0x306e, (short) mCounter, 0x0000,
                    0x1012, 0x000f
            };
            action.insns = new short[]{
                    0x001a, (short) sOnly,
                    0x001a, (short) sTopics,
                    0x0054, (short) fSel,
                    0x106e, (short) mList, 0x0000,
                    0x000e
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = baseCtx("org.telegram.ui.Components.sml0", "org.telegram.messenger.mo0");
        SharedMediaResolver.resolve(ctx, scanner);

        assertEquals("sel", ctx.fieldMap.get("SharedMediaLayout#selectedMedia"));
        assertEquals("clk", ctx.methodMap.get("SharedMediaLayout#mediaItemClick"));
        assertEquals("lclk", ctx.methodMap.get("SharedMediaLayout#mediaItemLongClick"));
        assertEquals("upd", ctx.methodMap.get("SharedMediaLayout#updateSelectionCounter"));
        assertEquals("tab", ctx.methodMap.get("SharedMediaLayout#currentMediaTab"));
        assertEquals("inSel", ctx.fieldMap.get("SharedMediaLayout#selectionMode"));
        assertEquals("mode", ctx.methodMap.get("SharedMediaLayout#setSelectionMode"));
        assertEquals("act", ctx.methodMap.get("SharedMediaLayout#mediaAction"));
        assertEquals("r", ctx.methodMap.get("SharedMediaLayout#selectedForForward"));
        assertNull(ctx.classMap.get(ClassNames.SHARED_MEDIA_ACTION_HANDLER));
        assertNull(ctx.classMap.get(ClassNames.SHARED_MEDIA_FORWARD_DELEGATE));
    }

    @Test
    public void resolvesOutlinedActionHandlerAndForwardDelegate() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String viewDesc = "Landroid/view/View;";
        String layoutDesc = "Lorg/telegram/ui/Components/sml1;";
        String moDesc = "Lorg/telegram/messenger/mo1;";
        String handlerDesc = "Lfb0;";
        String delegateDesc = "Lfd0;";
        String sparseArrDesc = "[Landroid/util/SparseArray;";
        String arrayListDesc = "Ljava/util/ArrayList;";

        fix.addClass("Ljava/lang/Object;", null, 0x0001);
        fix.addClass(viewDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass("Landroid/util/SparseArray;", "Ljava/lang/Object;", 0x0001);
        fix.addClass(arrayListDesc, "Ljava/lang/Object;", 0x0001);
        fix.addType(sparseArrDesc);
        fix.addString("onlySelect");
        fix.addString("canSelectTopics");

        ClassSpec layout = fix.addClass(layoutDesc, viewDesc, 0x0001);
        layout.fields.add(new FieldSpec(layoutDesc, "fSel", sparseArrDesc, 0x0001));
        layout.methods.add(new MethodSpec(layoutDesc, "clk",
                new ProtoSpec("V", "I", viewDesc, moDesc, "I", "I"), 0x0001,
                new short[]{0x000e}, 6, 6));
        layout.methods.add(new MethodSpec(layoutDesc, "lclk",
                new ProtoSpec("Z", moDesc, viewDesc, "I", "Z", "I"), 0x0001,
                new short[]{0x1012, 0x000f}, 6, 6));

        ClassSpec handler = fix.addClass(handlerDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec onClick = new MethodSpec(handlerDesc, "onClick", new ProtoSpec("V", viewDesc), 0x0001,
                null, 2, 2);
        handler.methods.add(onClick);

        ClassSpec delegate = fix.addClass(delegateDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec didSelect = new MethodSpec(delegateDesc, "d",
                new ProtoSpec("Z", "Ljava/lang/Object;", arrayListDesc, "Ljava/lang/Object;",
                        "Z", "Z", "I", "Ljava/lang/Object;"),
                0x0001, null, 8, 8);
        delegate.methods.add(didSelect);

        fix.delayedCode.add(() -> {
            int fSel = fix.fieldIdx.get(layoutDesc + "#fSel:" + sparseArrDesc);
            int sOnly = fix.strIdx.get("onlySelect");
            int sTopics = fix.strIdx.get("canSelectTopics");
            onClick.insns = new short[]{
                    0x001a, (short) sOnly,
                    0x001a, (short) sTopics,
                    0x0054, (short) fSel,
                    0x000e
            };
            didSelect.insns = new short[]{
                    0x0054, (short) fSel,
                    0x1012, 0x000f
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = baseCtx("org.telegram.ui.Components.sml1", "org.telegram.messenger.mo1");
        SharedMediaResolver.resolve(ctx, scanner);

        assertEquals("fSel", ctx.fieldMap.get("SharedMediaLayout#selectedMedia"));
        assertEquals("clk", ctx.methodMap.get("SharedMediaLayout#mediaItemClick"));
        assertEquals("lclk", ctx.methodMap.get("SharedMediaLayout#mediaItemLongClick"));
        assertEquals("fb0", ctx.classMap.get(ClassNames.SHARED_MEDIA_ACTION_HANDLER));
        assertEquals("onClick", ctx.methodMap.get("SharedMediaLayout$ActionHandler#onClick"));
        assertEquals("fd0", ctx.classMap.get(ClassNames.SHARED_MEDIA_FORWARD_DELEGATE));
        assertEquals("d", ctx.methodMap.get("SharedMediaLayout$ForwardDelegate#didSelectDialogs"));
        assertNull(ctx.methodMap.get("SharedMediaLayout#mediaAction"));
        assertNull(ctx.methodMap.get("SharedMediaLayout#selectedForForward"));
    }

    @Test
    public void resolvesOneHopClickHelperAndSelectionCounterViewFallback() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String viewDesc = "Landroid/view/View;";
        String layoutDesc = "Lorg/telegram/ui/Components/sml2;";
        String moDesc = "Lorg/telegram/messenger/mo2;";
        String ntvDesc = "Lorg/telegram/ui/Components/NumberTextView;";
        String sparseArrDesc = "[Landroid/util/SparseArray;";

        fix.addClass("Ljava/lang/Object;", null, 0x0001);
        fix.addClass(viewDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(moDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(ntvDesc, viewDesc, 0x0001);
        fix.addClass("Landroid/util/SparseArray;", "Ljava/lang/Object;", 0x0001);
        fix.addType(sparseArrDesc);

        ClassSpec layout = fix.addClass(layoutDesc, viewDesc, 0x0001);
        layout.fields.add(new FieldSpec(layoutDesc, "sel", sparseArrDesc, 0x0001));
        layout.fields.add(new FieldSpec(layoutDesc, "inSel", "Z", 0x0001));
        layout.fields.add(new FieldSpec(layoutDesc, "selectedMessagesCountTextView", ntvDesc, 0x0001));

        MethodSpec setMode = new MethodSpec(layoutDesc, "y1", new ProtoSpec("V", "Z"), 0x0001,
                null, 2, 2);
        MethodSpec helper = new MethodSpec(layoutDesc, "p", new ProtoSpec("V", moDesc), 0x0001,
                null, 2, 2);
        MethodSpec click = new MethodSpec(layoutDesc, "X0",
                new ProtoSpec("V", "I", viewDesc, moDesc, "I"), 0x0001, null, 5, 5);
        MethodSpec longClick = new MethodSpec(layoutDesc, "Y0",
                new ProtoSpec("Z", moDesc, viewDesc, "I", "Z"), 0x0001, null, 5, 5);
        layout.methods.addAll(Arrays.asList(setMode, helper, click, longClick));

        fix.delayedCode.add(() -> {
            int fInSel = fix.fieldIdx.get(layoutDesc + "#inSel:Z");
            int fCountView = fix.fieldIdx.get(layoutDesc + "#selectedMessagesCountTextView:" + ntvDesc);
            int mMode = fix.methIdx.get(layoutDesc + "#y1" + TinyDexFixture.protoKey(setMode.proto));
            int mHelper = fix.methIdx.get(layoutDesc + "#p" + TinyDexFixture.protoKey(helper.proto));

            setMode.insns = new short[]{0x105c, (short) fInSel, 0x000e};
            helper.insns = new short[]{0x206e, (short) mMode, 0x0000, 0x000e};
            click.insns = new short[]{
                    0x0054, (short) fCountView,
                    0x206e, (short) mHelper, 0x0000,
                    0x000e
            };
            longClick.insns = new short[]{
                    0x0054, (short) fCountView,
                    0x206e, (short) mMode, 0x0000,
                    0x1012, 0x000f
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = baseCtx("org.telegram.ui.Components.sml2", "org.telegram.messenger.mo2");
        SharedMediaResolver.resolve(ctx, scanner);

        assertEquals("inSel", ctx.fieldMap.get("SharedMediaLayout#selectionMode"));
        assertEquals("y1", ctx.methodMap.get("SharedMediaLayout#setSelectionMode"));
        assertNull(ctx.methodMap.get("SharedMediaLayout#updateSelectionCounter"));
        assertEquals("selectedMessagesCountTextView", ctx.fieldMap.get("SharedMediaLayout#selectionCounterView"));
    }

    @Test
    public void resolvesSharedMediaTargetsAcrossReal25ApkCorpus() throws Exception {
        File dir = new File(APKS_DIR);
        Assume.assumeTrue("Local 25-APK corpus absent", dir.isDirectory());
        File[] apks = dir.listFiles((d, name) -> name.endsWith(".apk"));
        Assume.assumeTrue("No APKs found", apks != null && apks.length >= 25);
        Arrays.sort(apks);

        int forwardHookCount = 0;
        for (File apk : apks) {
            DexScanner scanner = new DexScanner(apk.getAbsolutePath());
            MappingContext ctx = new MappingContext(
                    new LinkedHashMap<>(), new LinkedHashMap<>(),
                    new LinkedHashMap<>(), new LinkedHashMap<>());
            MappingPipeline.resolveAll(ctx, scanner, null);
            String name = apk.getName();
            assertNotNull(name + " selectedMedia", ctx.fieldMap.get("SharedMediaLayout#selectedMedia"));
            assertNotNull(name + " mediaData", ctx.fieldMap.get("SharedMediaLayout#mediaData"));
            assertNotNull(name + " mediaItemClick", ctx.methodMap.get("SharedMediaLayout#mediaItemClick"));
            assertNotNull(name + " mediaItemLongClick", ctx.methodMap.get("SharedMediaLayout#mediaItemLongClick"));
            assertTrue(name + " selection counter",
                    ctx.methodMap.get("SharedMediaLayout#updateSelectionCounter") != null
                            || ctx.fieldMap.get("SharedMediaLayout#selectionCounterView") != null);
            assertNotNull(name + " currentMediaTab", ctx.methodMap.get("SharedMediaLayout#currentMediaTab"));
            assertNotNull(name + " selectionMode", ctx.fieldMap.get("SharedMediaLayout#selectionMode"));
            assertNotNull(name + " setSelectionMode", ctx.methodMap.get("SharedMediaLayout#setSelectionMode"));
            assertNotNull(name + " normalSearchAction", ctx.fieldMap.get("SharedMediaLayout#normalSearchAction"));
            assertNotNull(name + " forwardAction", ctx.fieldMap.get("SharedMediaLayout#forwardAction"));
            assertNotNull(name + " mediaDialogId", ctx.fieldMap.get("SharedMediaLayout#mediaDialogId"));
            assertNotNull(name + " mediaTopicId", ctx.fieldMap.get("SharedMediaLayout#mediaTopicId"));
            assertNotNull(name + " mediaPage", ctx.methodMap.get("SharedMediaLayout#mediaPage"));
            assertNotNull(name + " checkOlderPage", ctx.methodMap.get("SharedMediaLayout#checkOlderPage"));
            assertNotNull(name + " MediaPage#recycler", ctx.fieldMap.get("SharedMediaLayout$MediaPage#recycler"));
            assertNotNull(name + " MediaPage#layoutManager", ctx.fieldMap.get("SharedMediaLayout$MediaPage#layoutManager"));
            assertNotNull(name + " LayoutManager#scrollToPositionWithOffset",
                    ctx.methodMap.get("SharedMediaLayout$LayoutManager#scrollToPositionWithOffset"));
            assertNotNull(name + " SharedMediaData", ctx.classMap.get(ClassNames.SHARED_MEDIA_DATA));
            assertNotNull(name + " SharedMediaData#olderComplete",
                    ctx.fieldMap.get("SharedMediaLayout$SharedMediaData#olderComplete"));
            assertNotNull(name + " SharedMediaData#newerComplete",
                    ctx.fieldMap.get("SharedMediaLayout$SharedMediaData#newerComplete"));
            assertNotNull(name + " SharedPhotoVideoCell", ctx.classMap.get(ClassNames.SHARED_PHOTO_VIDEO_CELL));
            String cell2 = ctx.classMap.get(ClassNames.SHARED_PHOTO_VIDEO_CELL2);
            assertNotNull(name + " SharedPhotoVideoCell2", cell2);
            String cell2Desc = DexScanner.javaToDesc(cell2);
            String imgRecDesc = ctx.resolvedDescOrRaw(ClassNames.IMAGE_RECEIVER);
            int imgRecCount = 0;
            for (DexScanner.FieldInfo f : scanner.getFields(cell2Desc)) {
                if (!f.isStatic && imgRecDesc.equals(f.typeDesc)) {
                    imgRecCount++;
                }
            }
            assertTrue(name + " SharedPhotoVideoCell2 ImageReceiver count >= 2", imgRecCount >= 2);

            boolean hasAction = ctx.methodMap.get("SharedMediaLayout#mediaAction") != null
                    || ctx.methodMap.get("SharedMediaLayout$ActionHandler#onClick") != null;
            assertTrue(name + " action hook", hasAction);

            boolean hasForward = ctx.methodMap.get("SharedMediaLayout#selectedForForward") != null
                    || ctx.methodMap.get("SharedMediaLayout$ForwardDelegate#didSelectDialogs") != null
                    || ctx.methodMap.get("SharedMediaLayout#forwardDelegate") != null;
            if (hasForward) {
                forwardHookCount++;
            } else {
                assertTrue(name + " inline hydration requires mediaAction",
                        (name.contains("nullgram") || name.contains("cherrygram"))
                                && ctx.methodMap.get("SharedMediaLayout#mediaAction") != null);
            }
        }
        assertEquals("Expected 23/25 clients with explicit forward hook", 23, forwardHookCount);
    }
}
