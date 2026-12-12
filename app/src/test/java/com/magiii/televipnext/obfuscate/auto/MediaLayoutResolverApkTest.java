package com.magiii.televipnext.obfuscate.auto;

import com.magiii.televipnext.Class.ClassNames;
import org.junit.Assume;
import org.junit.Test;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

/**
 * Optional offline mapping verification. Set TELEVIP_MEDIA_APK to a local
 * installed Nekogram 13.4.6 APK; other environments skip the fixture.
 */
public final class MediaLayoutResolverApkTest {
    private static String apk() {
        String value = System.getenv("TELEVIP_MEDIA_APK");
        Assume.assumeTrue(value != null && new File(value).isFile());
        return value;
    }

    @Test public void smokeKnownNekogramApk() throws Exception {
        DexScanner scanner = new DexScanner(apk());
        Map<String, String> classes = new HashMap<>();
        Map<String, String> fields = new HashMap<>();
        Map<String, String> methods = new HashMap<>();
        classes.put(ClassNames.SHARED_MEDIA_LAYOUT, "zma");
        classes.put(ClassNames.MESSAGE_OBJECT, "ia7");
        classes.put(ClassNames.MESSAGE, "jnb");
        fields.put("TLRPC$Message#peer_id", "d");
        MediaLayoutMappingResolver.resolve(new MappingContext(classes, fields, methods), scanner);
        assertEquals("m1", fields.get("SharedMediaLayout#selectedMedia"));
        assertEquals("G1", fields.get("SharedMediaLayout#mediaData"));
        assertEquals("U0", methods.get("SharedMediaLayout#mediaItemClick"));
        assertEquals("V0", methods.get("SharedMediaLayout#mediaItemLongClick"));
        assertEquals("Q0", methods.get("SharedMediaLayout#mediaAction"));
        assertEquals("T", methods.get("SharedMediaLayout#currentMediaTab"));
        assertEquals("B0", methods.get("MediaManagement#messageDialogId"));
        assertEquals("x1", methods.get("SharedMediaLayout#updateSelectionCounter"));
        assertEquals("x", fields.get("MediaCell:ana#boundMessage"));
        assertEquals("h", methods.get("MediaCell:ana#checkedSetter"));
        assertEquals("O", fields.get("MediaCell:eka#boundMessage"));
        assertEquals("g", methods.get("MediaCell:eka#checkedSetter"));
        assertEquals("d", fields.get("MediaCell:bna#boundMessage"));
        assertEquals("d", methods.get("MediaCell:bna#checkedSetter"));

        assertEquals("r", methods.get("SharedMediaLayout#selectedForForward"));
        assertEquals("B1", methods.get("SharedMediaLayout#setSelectionMode"));
        assertEquals("P1", fields.get("SharedMediaLayout#selectionMode"));
        assertEquals("w1", fields.get("SharedMediaLayout#mediaDialogId"));
        assertEquals("P", fields.get("SharedMediaLayout#mediaTopicId"));
        assertEquals("p1", fields.get("SharedMediaLayout#migratedDialogId"));
        assertEquals("z0", fields.get("SharedMediaLayout#normalSearchAction"));
        assertEquals("F0", fields.get("SharedMediaLayout#forwardAction"));
        assertEquals("I1", fields.get("SharedMediaLayout#mediaOwner"));
        assertEquals("W", methods.get("SharedMediaLayout#mediaPage"));
        assertEquals("B", methods.get("SharedMediaLayout#checkOlderPage"));
        assertEquals("e1", methods.get("SharedMediaLayout#switchMediaTab"));
        assertEquals("w", fields.get("MediaPage#recycler"));
        assertEquals("L", fields.get("MediaPage#layoutManager"));
        assertEquals("V0", methods.get("MediaGrid#scrollToPosition"));
        assertEquals("m", fields.get("MediaData#loadedOffset"));
        assertEquals("l", fields.get("MediaData#newerComplete"));
        assertEquals("i", fields.get("MediaData#olderComplete"));
        assertEquals("r", fields.get("MediaData#searching"));
        assertEquals("G0", fields.get("MediaProfile#mediaView"));
        assertEquals("H5", fields.get("MediaProfile#mediaRow"));
        assertEquals("g", methods.get("MediaProfile#outerRecycler"));
        assertEquals("i4", methods.get("MediaProfile#scrollToMedia"));
        assertEquals("V1", fields.get("MediaProfile#userId"));
    }

    @Test public void mediaCellCheckSettersMatchInstalledNekogram() throws Exception {
        DexScanner scanner = new DexScanner(apk());
        assertCheckCell(scanner, "Lana;", "x", "Lia7;", "h", "Z", "Z");
        assertCheckCell(scanner, "Leka;", "O", "Lia7;", "g", "Z", "Z");
        assertCheckCell(scanner, "Lbna;", "d", "[Lia7;", "d", "I", "Z", "Z");
    }

    private static void assertCheckCell(DexScanner scanner, String cls, String field,
                                        String type, String method, String... params) {
        boolean hasBound = false;
        boolean hasSetter = false;
        for (DexScanner.FieldInfo f : scanner.getFields(cls)) {
            if (field.equals(f.name) && type.equals(f.typeDesc)) hasBound = true;
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(cls)) {
            if (!m.isStatic && method.equals(m.name) && "V".equals(m.returnDesc)
                    && java.util.Arrays.equals(m.paramDescs, params)) hasSetter = true;
        }
        assertTrue(cls + " missing bound media field " + field, hasBound);
        assertTrue(cls + " missing native checked setter " + method, hasSetter);
    }

    @Test public void nativeBackExitAndRegularToolbarContractsMatchNekogram() throws Exception {
        DexScanner scanner = new DexScanner(apk());
        assertField(scanner, "Lzma;", "P1", "Z");
        assertField(scanner, "Lzma;", "w1", "J");
        assertField(scanner, "Lzma;", "P", "J");
        assertField(scanner, "Lzma;", "G1", "[Lqma;");
        assertField(scanner, "Lqma;", "m", "I");
        assertField(scanner, "Llla;", "L", "Lmla;");
        assertField(scanner, "Lzma;", "z0", "Lq8;");
        boolean closes = false;
        for (DexScanner.MethodInfo method : scanner.getMethods("Lzma;")) {
            if (!method.isStatic && "B1".equals(method.name)
                    && "V".equals(method.returnDesc)
                    && java.util.Arrays.equals(method.paramDescs, new String[]{"Z"})) {
                closes = true;
            }
        }
        assertTrue("Native selection-mode close method disappeared", closes);
    }

    @Test public void profileHeaderUsesSeparateNativeOuterScrollViewport()
            throws Exception {
        DexScanner scanner = new DexScanner(apk());
        assertField(scanner, "Lorg/telegram/ui/ProfileActivity;", "i0", "Ltz8;");
        assertField(scanner, "Lzma;", "I1", "Lre0;");
        assertField(scanner, "Lorg/telegram/ui/ProfileActivity;", "V1", "J");
        boolean outerList = false;
        boolean collapsedAnchor = false;
        for (DexScanner.MethodInfo method : scanner.getMethods(
                "Lorg/telegram/ui/ProfileActivity;")) {
            if (method.isStatic || method.paramDescs.length != 0) continue;
            if ("g".equals(method.name) && "Luf9;".equals(method.returnDesc))
                outerList = true;
            if ("p3".equals(method.name) && "I".equals(method.returnDesc))
                collapsedAnchor = true;
        }
        assertTrue("Profile outer RecyclerView mapping changed", outerList);
        assertTrue("Profile collapsed-header anchor mapping changed", collapsedAnchor);
        boolean expansion = false;
        boolean nativeSettle = false;
        for (DexScanner.MethodInfo method : scanner.getMethods(
                "Lorg/telegram/ui/ProfileActivity;")) {
            if (method.isStatic) continue;
            if ("M2".equals(method.name) && "F".equals(method.returnDesc)
                    && method.paramDescs.length == 0) {
                expansion = true;
            }
            if ("w4".equals(method.name) && "V".equals(method.returnDesc)
                    && java.util.Arrays.equals(method.paramDescs,
                            new String[]{"Landroid/view/View;", "F"})) {
                nativeSettle = true;
            }
        }
        assertTrue("Native header expansion reporter M2 missing", expansion);
        assertTrue("Native header snap w4(View,float) missing", nativeSettle);
        // The library's static W(View) helper reports the first visible
        // child's native adapter position, as ProfileActivity.h4() does.
        boolean adapterIndex = false;
        for (DexScanner.MethodInfo method : scanner.getMethods(
                "Landroidx/recyclerview/widget/RecyclerView;")) {
            if (method.isStatic && "W".equals(method.name)
                    && "I".equals(method.returnDesc)
                    && java.util.Arrays.equals(method.paramDescs,
                            new String[]{"Landroid/view/View;"})) {
                adapterIndex = true;
                break;
            }
        }
        assertTrue("Nekogram RecyclerView adapter-position helper changed",
                adapterIndex);
    }

    @Test public void bookmarkScrollsOuterProfileToActualMediaAdapterRow()
            throws Exception {
        DexScanner scanner = new DexScanner(apk());
        assertField(scanner, "Lorg/telegram/ui/ProfileActivity;", "H5", "I");
        assertField(scanner, "Lorg/telegram/ui/ProfileActivity;", "G0", "Lrz8;");
        assertField(scanner, "Lorg/telegram/ui/ProfileActivity;", "i0", "Ltz8;");
        assertField(scanner, "Lorg/telegram/ui/ProfileActivity;", "k0", "Lvb2;");
        assertField(scanner, "Lzma;", "I1", "Lre0;");

        boolean nativeMediaRowJump = false;
        for (DexScanner.MethodInfo method : scanner.getMethods(
                "Lorg/telegram/ui/ProfileActivity;")) {
            if (!method.isStatic && "i4".equals(method.name)
                    && "V".equals(method.returnDesc)
                    && java.util.Arrays.equals(method.paramDescs,
                            new String[]{"Z"})) {
                nativeMediaRowJump = true;
                break;
            }
        }
        assertTrue("Profile native media-row jump i4(boolean) missing",
                nativeMediaRowJump);

        boolean callsOuterLayoutManager = false;
        for (DexScanner.MethodRef method : scanner.getCalledMethodsInMethod(
                "Lorg/telegram/ui/ProfileActivity;", "i4",
                new String[]{"Z"}, "Lp96;")) {
            if ("V0".equals(method.name) && "V".equals(method.returnDesc)
                    && java.util.Arrays.equals(method.paramDescs,
                            new String[]{"I", "I"})) {
                callsOuterLayoutManager = true;
            }
        }
        assertTrue("Native i4 must scroll OUTER ProfileActivity layout manager",
                callsOuterLayoutManager);
    }

    @Test public void bookmarkJumpRearmsNekogramsActualScrollPagingCallback()
            throws Exception {
        DexScanner scanner = new DexScanner(apk());
        assertField(scanner, "Llla;", "w", "Lola;");
        assertField(scanner, "Llla;", "L", "Lmla;");
        boolean hasNativePageCheck = false;
        for (DexScanner.MethodInfo method : scanner.getMethods("Lzma;")) {
            if (!method.isStatic && "B".equals(method.name)
                    && "V".equals(method.returnDesc)
                    && java.util.Arrays.equals(method.paramDescs,
                            new String[]{"Llla;", "Luf9;", "Lp96;"})) {
                hasNativePageCheck = true;
                break;
            }
        }
        assertTrue("Nekogram's native page-load callback changed",
                hasNativePageCheck);

        // Nekogram's real RecyclerView.OnScrollListener qla.b calls zma.B.
        // The post-bookmark recovery must invoke this same method, not send
        // fake touch events or mutate pagination flags.
        boolean invokedOnScroll = false;
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                "Lqla;", "b",
                new String[]{"Landroidx/recyclerview/widget/RecyclerView;", "I", "I"},
                "Lzma;")) {
            if ("B".equals(ref.name) && "V".equals(ref.returnDesc)
                    && java.util.Arrays.equals(ref.paramDescs,
                            new String[]{"Llla;", "Luf9;", "Lp96;"})) {
                invokedOnScroll = true;
            }
        }
        assertTrue("Scroll listener no longer invokes native page loader",
                invokedOnScroll);
    }

    @Test public void forwardPaginationProofFieldsExistInNekogram() throws Exception {
        DexScanner scanner = new DexScanner(apk());
        // Each verified field must keep the expected type. Unknown host
        // versions must decline to assert complete album boundaries.
        assertField(scanner, "Lqma;", "m", "I");
        assertField(scanner, "Lqma;", "l", "Z");
        assertField(scanner, "Lqma;", "i", "[Z");
        assertField(scanner, "Lqma;", "r", "Z");
        assertField(scanner, "Lzma;", "w1", "J");
        assertField(scanner, "Lzma;", "p1", "J");
        assertField(scanner, "Lzma;", "G1", "[Lqma;");
    }

    @Test public void bookmarkOverlayBindingsMatchInstalledNekogram() throws Exception {
        DexScanner scanner = new DexScanner(apk());
        assertField(scanner, "Lana;", "x", "Lia7;");
        assertField(scanner, "Leka;", "O", "Lia7;");
        assertField(scanner, "Loq3;", "y", "Ljava/lang/Object;");
        assertField(scanner, "Lbna;", "d", "[Lia7;");
    }

    @Test public void bookmarkNavigationUsesHostOpenInChatContract() throws Exception {
        DexScanner scanner = new DexScanner(apk());
        assertField(scanner, "Lzma;", "I1", "Lre0;");
        boolean present = false;
        for (DexScanner.MethodInfo method : scanner.getMethods("Lre0;")) {
            if (!method.isStatic && "c2".equals(method.name)
                    && "Z".equals(method.returnDesc)
                    && java.util.Arrays.equals(method.paramDescs,
                            new String[]{"Lre0;", "Z"})) {
                present = true;
            }
        }
        assertTrue("Host presentation method missing", present);
    }

    private static void assertField(DexScanner scanner, String className, String name,
                                    String typeName) {
        for (DexScanner.FieldInfo field : scanner.getFields(className)) {
            if (field.name.equals(name) && typeName.equals(field.typeDesc)) return;
        }
        fail(className + " does not contain verified field " + name);
    }

    @Test public void nekogramSelectionToolbarAnchorsToKnownForwardItem() throws Exception {
        DexScanner scanner = new DexScanner(apk());
        java.util.List<DexScanner.FieldInfo> fields = scanner.getFields("Lzma;");
        DexScanner.FieldInfo forward = null;
        for (DexScanner.FieldInfo field : fields) {
            if ("F0".equals(field.name)) forward = field;
        }
        assertNotNull("Forward action field missing in known host version", forward);
        assertEquals("Lq8;", forward.typeDesc);
    }

    @Test public void completeProductionMappingDiscoversMediaDialogId() throws Exception {
        DexScanner scanner = new DexScanner(apk());
        Map<String, String> classes = new HashMap<>();
        Map<String, String> fields = new HashMap<>();
        Map<String, String> methods = new HashMap<>();
        MappingContext context = new MappingContext(classes, fields, methods);
        CoreMappingResolver.resolveAll(context, scanner, null);
        MediaLayoutMappingResolver.resolve(context, scanner);
        assertEquals("zma", classes.get(ClassNames.SHARED_MEDIA_LAYOUT));
        assertEquals("ia7", classes.get(ClassNames.MESSAGE_OBJECT));
        assertEquals("jnb", classes.get(ClassNames.MESSAGE));
        assertEquals("B0", methods.get("MediaManagement#messageDialogId"));
        assertEquals("x1", methods.get("SharedMediaLayout#updateSelectionCounter"));
        assertEquals("r", methods.get("SharedMediaLayout#selectedForForward"));
        assertEquals("B1", methods.get("SharedMediaLayout#setSelectionMode"));
        assertEquals("P1", fields.get("SharedMediaLayout#selectionMode"));
        assertEquals("w1", fields.get("SharedMediaLayout#mediaDialogId"));
        assertEquals("F0", fields.get("SharedMediaLayout#forwardAction"));
        assertEquals("B", methods.get("SharedMediaLayout#checkOlderPage"));
        assertEquals("m", fields.get("MediaData#loadedOffset"));
        assertEquals("i4", methods.get("MediaProfile#scrollToMedia"));
        assertEquals("V1", fields.get("MediaProfile#userId"));
    }
}
