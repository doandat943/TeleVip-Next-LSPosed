package com.magiii.televipnext.settings;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class SettingsHookTest {

    private static final class FakeStandardDrawerItem {
        final int id;
        final CharSequence text;
        final int icon;

        FakeStandardDrawerItem(int id, CharSequence text, int icon) {
            this.id = id;
            this.text = text;
            this.icon = icon;
        }
    }

    private static final class FakeR8ForkgramDrawerItem {
        final int a; // icon
        final String b; // text
        int c; // id

        FakeR8ForkgramDrawerItem(int id, int icon, String text) {
            this.c = id;
            this.a = icon;
            this.b = text;
        }
    }

    private static final class FakeSwappedR8DrawerItem {
        final int icon;
        final int id;
        final String text;

        FakeSwappedR8DrawerItem(int icon, int id, String text) {
            this.icon = icon;
            this.id = id;
            this.text = text;
        }
    }

    private static final class FakeLaunchActivity {
        @SuppressWarnings("unused")
        void legacyClick(View view, int pos, float x, float y) {}
    }

    private static final class FakeR8DrawerClickLambda {
        final FakeLaunchActivity d;

        FakeR8DrawerClickLambda(FakeLaunchActivity launch) {
            this.d = launch;
        }

        @SuppressWarnings("unused")
        void g(float x, float y, int pos, View view) {}
    }

    @Test
    public void pickShadowViewType_ignoresFactoryAccountCellsWhenUserHasManyAccounts() {
        Integer result = SettingsHook.pickShadowViewType(
                Arrays.asList(10001, 10001, 10001, 10001, 10001, 38, 7, 7, 7),
                7);

        assertEquals(Integer.valueOf(7), result);
    }

    @Test
    public void pickShadowViewType_ignoresFactoryViewTypesEvenOnTieWithoutPrecedingHint() {
        Integer result = SettingsHook.pickShadowViewType(
                Arrays.asList(10001, 10001, 10001, 10001, 7, 7, 7, 7),
                null);

        assertEquals(Integer.valueOf(7), result);
    }

    @Test
    public void pickShadowViewType_prefersPrecedingViewTypeOnBuiltinTieAndSmallerOtherwise() {
        assertEquals(
                Integer.valueOf(28),
                SettingsHook.pickShadowViewType(Arrays.asList(28, 7, 28, 7), 28));
        assertEquals(
                Integer.valueOf(7),
                SettingsHook.pickShadowViewType(Arrays.asList(28, 7, 28, 7), null));
    }

    @Test
    public void pickShadowViewType_returnsNullWhenOnlyFactoryOrNonPositiveViewTypesExist() {
        assertNull(SettingsHook.pickShadowViewType(
                Arrays.asList(-4, 0, 1000, 10000, 10001),
                10001));
    }

    @Test
    public void createDrawerItem_handlesStandardR8AndSwappedConstructors() throws Exception {
        Field stdId = FakeStandardDrawerItem.class.getDeclaredField("id");
        FakeStandardDrawerItem std = (FakeStandardDrawerItem) SettingsHook.createDrawerItem(
                FakeStandardDrawerItem.class, 8353847, "TeleVip Next", 42, stdId);
        assertNotNull(std);
        assertEquals(8353847, std.id);
        assertEquals("TeleVip Next", std.text);
        assertEquals(42, std.icon);

        Field r8Id = FakeR8ForkgramDrawerItem.class.getDeclaredField("c");
        FakeR8ForkgramDrawerItem r8 = (FakeR8ForkgramDrawerItem) SettingsHook.createDrawerItem(
                FakeR8ForkgramDrawerItem.class, 8353847, "TeleVip Next", 99, r8Id);
        assertNotNull(r8);
        assertEquals(8353847, r8.c);
        assertEquals(99, r8.a);
        assertEquals("TeleVip Next", r8.b);

        Field swappedId = FakeSwappedR8DrawerItem.class.getDeclaredField("id");
        FakeSwappedR8DrawerItem swapped = (FakeSwappedR8DrawerItem) SettingsHook.createDrawerItem(
                FakeSwappedR8DrawerItem.class, 8353847, "TeleVip Next", 77, swappedId);
        assertNotNull(swapped);
        assertEquals(8353847, swapped.id);
        assertEquals(77, swapped.icon);
        assertEquals("TeleVip Next", swapped.text);
    }

    @Test
    public void computeDrawerInsertIndex_insertsAfterSettingsAndPreventsDuplicates() throws Exception {
        Field idField = FakeR8ForkgramDrawerItem.class.getDeclaredField("c");
        FakeR8ForkgramDrawerItem profile = new FakeR8ForkgramDrawerItem(16, 1, "My Profile");
        FakeR8ForkgramDrawerItem settings = new FakeR8ForkgramDrawerItem(8, 2, "Settings");
        FakeR8ForkgramDrawerItem invite = new FakeR8ForkgramDrawerItem(7, 3, "Invite");
        FakeR8ForkgramDrawerItem televip = new FakeR8ForkgramDrawerItem(8353847, 2, "TeleVip Next");

        assertEquals(3, SettingsHook.computeDrawerInsertIndex(
                Arrays.asList(profile, null, settings, null, invite), idField));
        assertEquals(-1, SettingsHook.computeDrawerInsertIndex(
                Arrays.asList(profile, settings, televip), idField));
        assertEquals(2, SettingsHook.computeDrawerInsertIndex(
                Arrays.asList(profile, invite), idField));
    }

    @Test
    public void drawerClickHelpers_supportReorderedR8LambdaAndDirectLaunchMethod() {
        Method lambdaMethod = SettingsHook.resolveDrawerClickMethod(
                FakeLaunchActivity.class, FakeR8DrawerClickLambda.class, "g", "legacyClick");
        assertNotNull(lambdaMethod);
        assertEquals(FakeR8DrawerClickLambda.class, lambdaMethod.getDeclaringClass());
        assertEquals("g", lambdaMethod.getName());

        Method directMethod = SettingsHook.resolveDrawerClickMethod(
                FakeLaunchActivity.class, null, null, "legacyClick");
        assertNotNull(directMethod);
        assertEquals(FakeLaunchActivity.class, directMethod.getDeclaringClass());
        assertEquals("legacyClick", directMethod.getName());

        assertTrue(SettingsHook.isDrawerClickParamTypes(new Class<?>[]{float.class, float.class, int.class, View.class}));
        assertTrue(SettingsHook.isDrawerClickParamTypes(new Class<?>[]{View.class, int.class, float.class, float.class}));
        assertFalse(SettingsHook.isDrawerClickParamTypes(new Class<?>[]{View.class, int.class, float.class}));

        assertEquals(11, SettingsHook.extractIntArg(new Object[]{1.0f, 2.0f, 11, null}));
        assertEquals(5, SettingsHook.extractIntArg(new Object[]{null, 5, 1.0f, 2.0f}));
        assertEquals(-1, SettingsHook.extractIntArg(new Object[]{1.0f, "x"}));

        FakeLaunchActivity launch = new FakeLaunchActivity();
        FakeR8DrawerClickLambda lambda = new FakeR8DrawerClickLambda(launch);
        assertSame(launch, SettingsHook.resolveLaunchInstance(launch, FakeLaunchActivity.class));
        assertSame(launch, SettingsHook.resolveLaunchInstance(lambda, FakeLaunchActivity.class));
    }

    @Test
    public void classicProfileSettings_detectsVersionRowAndPlacesBannerBetweenAccountAndSettings() {
        // Normal user profile (no VIEW_TYPE_VERSION = 14) -> must not inject
        int[] normalProfile = {11, 1, 2, 2, 7, 13, 12};
        assertEquals(-1, ClassicProfileSettingsHook.computeClassicSettingsInsertPos(normalProfile));

        // Classic Settings (Forkgram Classic): empty(11), Account header(1), phone(2), user(2), id(2), bio(2), shadow(7), Settings header(1), chat(4)... version(14)
        int[] classicSettings = {11, 1, 2, 2, 2, 2, 7, 1, 4, 4, 7, 14};
        assertEquals(7, ClassicProfileSettingsHook.computeClassicSettingsInsertPos(classicSettings));

        // Classic Settings without a leading shadow -> falls back to first header
        int[] compactSettings = {11, 1, 4, 4, 14};
        assertEquals(1, ClassicProfileSettingsHook.computeClassicSettingsInsertPos(compactSettings));

        Map<Integer, Integer> diffIds = new LinkedHashMap<>();
        ClassicProfileSettingsHook.registerClassicDiffPositions(
                diffIds::put, new ClassicProfileSettingsHook.ClassicRows(7, 8));
        assertEquals(Integer.valueOf(ClassicProfileSettingsHook.DIFF_ID_TELEVIP_SETTINGS), diffIds.get(7));
        assertEquals(Integer.valueOf(ClassicProfileSettingsHook.DIFF_ID_TELEVIP_SETTINGS_SHADOW), diffIds.get(8));
    }

    private static final class FakeObfDrawerLayoutAdapter {
        @SuppressWarnings("unused")
        void t(Object holder, int position) {}

        @SuppressWarnings("unused")
        int d(int position) { return 0; }
    }

    private static final class FakeStdDrawerLayoutAdapter {
        @SuppressWarnings("unused")
        void onBindViewHolder(Object holder, int position) {}
    }

    private static final class FakeAmbiguousDrawerLayoutAdapter {
        @SuppressWarnings("unused")
        void a(Object holder, int position) {}

        @SuppressWarnings("unused")
        void b(Object holder, int position) {}
    }

    @Test
    public void drawerBindMethodResolvesStandardAndUniqueR8AndRejectsAmbiguity() {
        Method obf = SettingsHook.resolveDrawerBindMethod(FakeObfDrawerLayoutAdapter.class);
        assertNotNull(obf);
        assertEquals("t", obf.getName());

        Method std = SettingsHook.resolveDrawerBindMethod(FakeStdDrawerLayoutAdapter.class);
        assertNotNull(std);
        assertEquals("onBindViewHolder", std.getName());

        assertNull(SettingsHook.resolveDrawerBindMethod(FakeAmbiguousDrawerLayoutAdapter.class));
        assertNull(SettingsHook.resolveDrawerBindMethod(null));
    }

    private static class FakeTextDetailCell extends FrameLayout {
        FakeTextDetailCell(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    private static class FakeAnonymousTextDetailCell extends FakeTextDetailCell {
        FakeAnonymousTextDetailCell(Context context) {
            super(context);
        }
    }

    @Test
    public void findCustomCellLifecycleMethod_walksAnonymousSubclassAndStopsBeforeAndroid() {
        Method onMeasure = SettingsHook.findCustomCellLifecycleMethod(
                FakeAnonymousTextDetailCell.class, "onMeasure", int.class, int.class);
        assertNotNull(onMeasure);
        assertEquals(FakeTextDetailCell.class, onMeasure.getDeclaringClass());

        Method onLayout = SettingsHook.findCustomCellLifecycleMethod(
                FakeAnonymousTextDetailCell.class, "onLayout",
                boolean.class, int.class, int.class, int.class, int.class);
        assertNull(onLayout);

        assertNull(SettingsHook.findCustomCellLifecycleMethod(
                FrameLayout.class, "onMeasure", int.class, int.class));
    }

    @After
    public void clearSettingsTracking() {
        SettingsHook.ACTIVE_SETTINGS_ADAPTERS.clear();
        SettingsHook.ACTIVE_SETTINGS_ACTIVITIES.clear();
    }

    private static final class FakeUniversalAdapter {
        int updateCalls;
        Boolean lastAnimated;

        @SuppressWarnings("unused")
        public void update(boolean animated) {
            updateCalls++;
            lastAnimated = animated;
        }
    }

    private static final class FakeUniversalRecyclerView {
        final FakeUniversalAdapter a;

        FakeUniversalRecyclerView(FakeUniversalAdapter adapter) {
            this.a = adapter;
        }
    }

    private static final class FakeGetAdapterListView {
        private final FakeUniversalAdapter adapter;

        FakeGetAdapterListView(FakeUniversalAdapter adapter) {
            this.adapter = adapter;
        }

        @SuppressWarnings("unused")
        public FakeUniversalAdapter getAdapter() {
            return adapter;
        }
    }

    private static final class FakeTelegraphSettingsActivity {
        FakeUniversalRecyclerView listView;
    }

    private static final class FakeGetAdapterSettingsActivity {
        FakeGetAdapterListView listView;
    }

    private static final class FakeFillItemsLambda {
        final FakeTelegraphSettingsActivity outer;

        FakeFillItemsLambda(FakeTelegraphSettingsActivity outer) {
            this.outer = outer;
        }
    }

    @Test
    public void telegraphSettingsActivityRefreshDiscoversAdapterOnceAfterDeferredInit() {
        FakeTelegraphSettingsActivity act = new FakeTelegraphSettingsActivity();
        // Simulates initial fillItems inside UniversalRecyclerView.<init> before listView assignment
        assertNull(SettingsHook.resolveAdapterFromSettingsActivity(act));
        SettingsHook.ACTIVE_SETTINGS_ACTIVITIES.put(act, Boolean.TRUE);

        FakeUniversalAdapter adapter = new FakeUniversalAdapter();
        act.listView = new FakeUniversalRecyclerView(adapter);
        assertSame(adapter, SettingsHook.resolveAdapterFromSettingsActivity(act));

        assertEquals(1, SettingsHook.refreshSettingsAdaptersNow());
        assertEquals(1, adapter.updateCalls);
        assertEquals(Boolean.FALSE, adapter.lastAnimated);

        // Even when tracked in both maps, refreshSettingsAdaptersNow invokes update(false) only once
        assertEquals(1, SettingsHook.refreshSettingsAdaptersNow());
        assertEquals(2, adapter.updateCalls);
    }

    @Test
    public void resolveAdapterFromSettingsActivitySupportsGetAdapterAndLambdaOwner() {
        FakeGetAdapterSettingsActivity act = new FakeGetAdapterSettingsActivity();
        FakeUniversalAdapter adapter = new FakeUniversalAdapter();
        act.listView = new FakeGetAdapterListView(adapter);
        assertSame(adapter, SettingsHook.resolveAdapterFromSettingsActivity(act));

        FakeTelegraphSettingsActivity owner = new FakeTelegraphSettingsActivity();
        FakeFillItemsLambda lambda = new FakeFillItemsLambda(owner);
        assertSame(owner, SettingsHook.resolveSettingsActivityOwner(owner, FakeTelegraphSettingsActivity.class));
        assertSame(owner, SettingsHook.resolveSettingsActivityOwner(lambda, FakeTelegraphSettingsActivity.class));
    }

    private static final class FakeUItem {}

    @SuppressWarnings("unused")
    private static final class FakeCherrygramSettingCellFactory {
        static FakeUItem wrongBoolOverload(
                int id, int c1, int c2, int icon, CharSequence text, CharSequence subtext, boolean checked) {
            return new FakeUItem();
        }

        static FakeUItem realSevenArgOverload(
                int id, int c1, int c2, int icon, CharSequence text, CharSequence subtext, CharSequence value) {
            return new FakeUItem();
        }

        static FakeUItem sixArgOverload(
                int id, int c1, int c2, int icon, CharSequence text, CharSequence subtext) {
            return new FakeUItem();
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeSixArgOnlySettingCellFactory {
        static FakeUItem sixArgOverload(
                int id, int c1, int c2, int icon, CharSequence text, CharSequence subtext) {
            return new FakeUItem();
        }
    }

    @Test
    public void findSettingCellFactoryOfMethodSkipsBooleanOverloadAndPrefersSevenArgCharSequence() {
        java.lang.reflect.Method found = SettingsHook.findSettingCellFactoryOfMethod(
                FakeCherrygramSettingCellFactory.class, FakeUItem.class, "wrongBoolOverload");
        assertNotNull(found);
        assertEquals("realSevenArgOverload", found.getName());
        assertEquals(7, found.getParameterTypes().length);
        assertEquals(CharSequence.class, found.getParameterTypes()[6]);
    }

    @Test
    public void findSettingCellFactoryOfMethodFallsBackToSixArgOverload() {
        java.lang.reflect.Method found = SettingsHook.findSettingCellFactoryOfMethod(
                FakeSixArgOnlySettingCellFactory.class, FakeUItem.class, "of");
        assertNotNull(found);
        assertEquals("sixArgOverload", found.getName());
        assertEquals(6, found.getParameterTypes().length);
    }
}
