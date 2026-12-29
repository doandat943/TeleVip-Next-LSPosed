package com.magiii.televipnext.features.system;

import android.util.SparseArray;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.SettingsBackupCodec;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TelePremiumAccountGatesTest {

    private ConfigItem savedLocalPremiumItem;

    @Before
    public void setUp() {
        savedLocalPremiumItem = ConfigManager.localPremium;
        ObfuscationManager.setCurrentForTest(null);
    }

    @After
    public void tearDown() {
        ConfigManager.localPremium = savedLocalPremiumItem;
        ObfuscationManager.setCurrentForTest(null);
    }

    @Test
    public void shouldUnlockForkAccountGateCoversFullTruthTable() {
        assertFalse(TelePremium.shouldUnlockForkAccountGate(false, false));
        assertTrue(TelePremium.shouldUnlockForkAccountGate(true, false));

        // Real-premium probe scope suppresses overrides even when Local Premium is enabled
        assertFalse(TelePremium.shouldUnlockForkAccountGate(false, true));
        assertFalse(TelePremium.shouldUnlockForkAccountGate(true, true));
    }

    @SuppressWarnings("unused")
    private static class FakeTgUserConfig {
        public static FakeTgUserConfig[] Instance = new FakeTgUserConfig[4];
    }

    @SuppressWarnings("unused")
    private static class FakeIMeUserConfig {
        public static FakeIMeUserConfig[] Instance = new FakeIMeUserConfig[30];
    }

    @SuppressWarnings("unused")
    private static class FakeForkgramUserConfig {
        public static FakeForkgramUserConfig[] Instance = new FakeForkgramUserConfig[90];
    }

    @SuppressWarnings("unused")
    private static class FakeNicegramUserConfig {
        public static FakeNicegramUserConfig[] K2 = new FakeNicegramUserConfig[100];
    }

    @SuppressWarnings("unused")
    private static class FakeObfuscatedArrayUserConfig {
        public static FakeObfuscatedArrayUserConfig[] y9 = new FakeObfuscatedArrayUserConfig[4];
        public static FakeObfuscatedArrayUserConfig[] x9 = new FakeObfuscatedArrayUserConfig[30];
    }

    @SuppressWarnings("unused")
    private static class FakeOverCapUserConfig {
        public static FakeOverCapUserConfig[] Instance = new FakeOverCapUserConfig[200];
    }

    @SuppressWarnings("unused")
    private static class FakeSparseArrayUserConfig {
        public static SparseArray<FakeSparseArrayUserConfig> u0 = null;
    }

    @SuppressWarnings("unused")
    private static class FakeMaxFieldUserConfig {
        public static int MAX_ACCOUNT_COUNT = 20;
    }

    @SuppressWarnings("unused")
    private static class FakeMaxFieldOverCapUserConfig {
        public static int MAX_ACCOUNT_COUNT = 256;
    }

    @SuppressWarnings("unused")
    private static class FakeMaxFieldLowUserConfig {
        public static int MAX_ACCOUNT_COUNT = 2;
    }

    @SuppressWarnings("unused")
    private static class FakeEmptyUserConfig {
    }

    @SuppressWarnings("unused")
    private static class FakeCustomAccountMap {
        private final Map<Integer, Object> entries = new HashMap<>();
        boolean removeCalled;

        FakeCustomAccountMap() {
            entries.put(0, new Object());
            entries.put(19, new Object());
        }

        Object b(int key) {
            return entries.get(key);
        }

        Object f(int key) {
            removeCalled = true;
            return entries.remove(key);
        }
    }

    @SuppressWarnings("unused")
    private static class FakeCustomMapUserConfig {
        public static FakeCustomAccountMap o0 = new FakeCustomAccountMap();
    }

    @Test
    public void resolveMaxAccountCountUsesMappedCustomAccountMapGetterOnly() {
        Map<String, String> fields = Collections.singletonMap(
                MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.FIELD_INSTANCE), "o0");
        Map<String, String> methods = Collections.singletonMap("UserConfigInstanceMap#get", "b");
        ObfuscationManager.setCurrentForTest(
                ClientObfuscationData.fromMaps(null, fields, methods, null));

        assertEquals(23, UserConfig.resolveMaxAccountCountFromClass(
                FakeCustomMapUserConfig.class, ClientManager.Client.Telegraph));
        assertFalse(FakeCustomMapUserConfig.o0.removeCalled);
    }

    @Test
    public void resolveMaxAccountCountHandlesArraysObfuscationSparseArraysAndFallbacks() {
        assertEquals(4, UserConfig.resolveMaxAccountCountFromClass(null, ClientManager.Client.Telegram));
        assertEquals(4, UserConfig.resolveMaxAccountCountFromClass(
                FakeTgUserConfig.class, ClientManager.Client.Telegram));
        assertEquals(30, UserConfig.resolveMaxAccountCountFromClass(
                FakeIMeUserConfig.class, ClientManager.Client.iMe));
        assertEquals(90, UserConfig.resolveMaxAccountCountFromClass(
                FakeForkgramUserConfig.class, ClientManager.Client.forkgram));
        assertEquals(100, UserConfig.resolveMaxAccountCountFromClass(
                FakeNicegramUserConfig.class, ClientManager.Client.Nicegram));
        assertEquals(128, UserConfig.resolveMaxAccountCountFromClass(
                FakeOverCapUserConfig.class, ClientManager.Client.Nagram));

        // Obfuscated Instance field resolved via Obfuscate mapping takes precedence over decoy arrays
        Map<String, String> fields = new HashMap<>();
        fields.put(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.FIELD_INSTANCE), "x9");
        ObfuscationManager.setCurrentForTest(
                ClientObfuscationData.fromMaps(null, fields, null, null));
        assertEquals(30, UserConfig.resolveMaxAccountCountFromClass(
                FakeObfuscatedArrayUserConfig.class, ClientManager.Client.iMeWeb));
        ObfuscationManager.setCurrentForTest(null);

        // SparseArray clients: Nagram=128, Momogram=16 (dynamic), Telegraph=16 (dynamic), mapped Nagram=128
        assertEquals(128, UserConfig.resolveMaxAccountCountFromClass(
                FakeSparseArrayUserConfig.class, ClientManager.Client.Nagram));
        assertEquals(16, UserConfig.resolveMaxAccountCountFromClass(
                FakeSparseArrayUserConfig.class, ClientManager.Client.Momogram));
        assertEquals(16, UserConfig.resolveMaxAccountCountFromClass(
                FakeSparseArrayUserConfig.class, ClientManager.Client.Telegraph));

        Map<String, String> nagramClasses = Collections.singletonMap(
                MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, "ak4");
        ObfuscationManager.setCurrentForTest(
                ClientObfuscationData.fromMaps(nagramClasses, null, null, null));
        assertEquals(128, UserConfig.resolveMaxAccountCountFromClass(
                FakeSparseArrayUserConfig.class, null));
        ObfuscationManager.setCurrentForTest(null);

        // MAX_ACCOUNT_COUNT and empty fallbacks
        assertEquals(20, UserConfig.resolveMaxAccountCountFromClass(
                FakeMaxFieldUserConfig.class, ClientManager.Client.Cherrygram));
        assertEquals(128, UserConfig.resolveMaxAccountCountFromClass(
                FakeMaxFieldOverCapUserConfig.class, null));
        assertEquals(4, UserConfig.resolveMaxAccountCountFromClass(
                FakeMaxFieldLowUserConfig.class, null));
        assertEquals(4, UserConfig.resolveMaxAccountCountFromClass(
                FakeEmptyUserConfig.class, null));
    }

    @SuppressWarnings("unused")
    private static class FakeObfForkPremiumPref {
        boolean h() {
            return false;
        }
    }

    @SuppressWarnings("unused")
    private static class FakeObfForkPremiumHelper {
        static boolean j() {
            return false;
        }
    }

    @SuppressWarnings("unused")
    private static class FakeObfNagramExtended {
        boolean i(boolean flag) {
            return false;
        }
    }

    @Test
    public void resolvesObfuscatedIMeAndNagramAccountGateSymbols() {
        assertNull(ClassLoad.getMappedClass(
                MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, null));

        Map<String, String> classes = new HashMap<>();
        classes.put(MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE, FakeObfForkPremiumPref.class.getName());
        classes.put(MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER, FakeObfForkPremiumHelper.class.getName());
        classes.put(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, FakeObfNagramExtended.class.getName());

        Map<String, String> methods = new HashMap<>();
        methods.put(MappingKeys.memberKey(MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE, MappingKeys.METHOD_IS_PREMIUM), "h");
        methods.put(MappingKeys.memberKey(MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER, MappingKeys.METHOD_IME_ANY_ACCOUNT_HAS_PREMIUM), "j");
        methods.put(MappingKeys.memberKey(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, MappingKeys.METHOD_CHECK), "i");

        ObfuscationManager.setCurrentForTest(
                ClientObfuscationData.fromMaps(classes, null, methods, null));

        Class<?> prefCls = ClassLoad.getMappedClass(
                MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE, null);
        assertEquals(FakeObfForkPremiumPref.class, prefCls);
        Method isPrem = TelePremium.resolveBooleanMethod(
                prefCls, MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE, MappingKeys.METHOD_IS_PREMIUM, Boolean.FALSE);
        assertNotNull(isPrem);
        assertEquals("h", isPrem.getName());

        Class<?> helperCls = ClassLoad.getMappedClass(
                MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER, null);
        assertEquals(FakeObfForkPremiumHelper.class, helperCls);
        Method anyAcc = TelePremium.resolveBooleanMethod(
                helperCls, MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER, MappingKeys.METHOD_IME_ANY_ACCOUNT_HAS_PREMIUM, null);
        assertNotNull(anyAcc);
        assertEquals("j", anyAcc.getName());

        Class<?> extCls = ClassLoad.getMappedClass(
                MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, null);
        assertEquals(FakeObfNagramExtended.class, extCls);
        Method check = TelePremium.resolveBooleanMethod(
                extCls, MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, MappingKeys.METHOD_CHECK, null, boolean.class);
        assertNotNull(check);
        assertEquals("i", check.getName());
    }

    @Test
    public void resetKeysIncludeLocalPremiumAndIntKeyWithoutLegacyShims() {
        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.LocalPremium));
        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.LocalPremium + "Int"));
        assertFalse(SettingsBackupCodec.getAllSettingsResetKeys().contains("LocalPremiumGroup"));
        assertFalse(SettingsBackupCodec.getAllSettingsResetKeys().contains("UnlockAccountLimit"));
        assertFalse(SettingsBackupCodec.getAllSettingsResetKeys().contains("LocalPremiumServerGuard"));
    }

    private static ConfigItem pickerItemWithValue(final int modeValue) {
        return new ConfigItem(ConfigItem.PICKER, Keys.LocalPremium) {
            @Override
            public int getIntValue() {
                return modeValue;
            }
        };
    }

    @Test
    public void sanitizeModeAndGetModeCoverSwitchPickerAndOutOfRangeValues() {
        assertEquals(TelePremium.MODE_OFF, TelePremium.sanitizeMode(TelePremium.MODE_OFF));
        assertEquals(TelePremium.MODE_SAFE, TelePremium.sanitizeMode(TelePremium.MODE_SAFE));
        assertEquals(TelePremium.MODE_FULL, TelePremium.sanitizeMode(TelePremium.MODE_FULL));
        assertEquals(TelePremium.MODE_OFF, TelePremium.sanitizeMode(-1));
        assertEquals(TelePremium.MODE_OFF, TelePremium.sanitizeMode(3));

        ConfigManager.localPremium = null;
        assertEquals(TelePremium.MODE_OFF, TelePremium.getMode());
        assertFalse(TelePremium.isLocalPremiumEnabled());
        assertFalse(TelePremium.isSafeMode());
        assertFalse(TelePremium.isFullMode());

        ConfigManager.localPremium = new ConfigItem(ConfigItem.SWITCH, Keys.LocalPremium, false, null);
        assertEquals(TelePremium.MODE_OFF, TelePremium.getMode());
        assertFalse(TelePremium.isLocalPremiumEnabled());
        assertFalse(TelePremium.isSafeMode());
        assertFalse(TelePremium.isFullMode());

        ConfigManager.localPremium = new ConfigItem(ConfigItem.SWITCH, Keys.LocalPremium, true, null);
        assertEquals(TelePremium.MODE_SAFE, TelePremium.getMode());
        assertTrue(TelePremium.isLocalPremiumEnabled());
        assertTrue(TelePremium.isSafeMode());
        assertFalse(TelePremium.isFullMode());

        ConfigManager.localPremium = pickerItemWithValue(TelePremium.MODE_OFF);
        assertEquals(TelePremium.MODE_OFF, TelePremium.getMode());
        assertFalse(TelePremium.isLocalPremiumEnabled());
        assertFalse(TelePremium.isSafeMode());
        assertFalse(TelePremium.isFullMode());

        ConfigManager.localPremium = pickerItemWithValue(TelePremium.MODE_SAFE);
        assertEquals(TelePremium.MODE_SAFE, TelePremium.getMode());
        assertTrue(TelePremium.isLocalPremiumEnabled());
        assertTrue(TelePremium.isSafeMode());
        assertFalse(TelePremium.isFullMode());

        ConfigManager.localPremium = pickerItemWithValue(TelePremium.MODE_FULL);
        assertEquals(TelePremium.MODE_FULL, TelePremium.getMode());
        assertTrue(TelePremium.isLocalPremiumEnabled());
        assertFalse(TelePremium.isSafeMode());
        assertTrue(TelePremium.isFullMode());

        ConfigManager.localPremium = pickerItemWithValue(99);
        assertEquals(TelePremium.MODE_OFF, TelePremium.getMode());
        assertFalse(TelePremium.isLocalPremiumEnabled());
    }

    @Test
    public void shouldSpoofUserConfigIsPremiumHandlesOffSafeFullAndRealPremiumScope() {
        // MODE_OFF: never spoofs globally or for allowlist scope, only explicit feature scopes
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(
                false, TelePremium.MODE_OFF, false, false, false, false));
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(
                false, TelePremium.MODE_OFF, true, false, false, false));
        assertTrue(TelePremium.shouldSpoofUserConfigIsPremium(
                false, TelePremium.MODE_OFF, false, true, false, false));
        assertTrue(TelePremium.shouldSpoofUserConfigIsPremium(
                false, TelePremium.MODE_OFF, false, false, true, false));
        assertTrue(TelePremium.shouldSpoofUserConfigIsPremium(
                false, TelePremium.MODE_OFF, false, false, false, true));

        // MODE_SAFE: spoofs inside allowlist scope or explicit feature scopes, never globally
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(
                false, TelePremium.MODE_SAFE, false, false, false, false));
        assertTrue(TelePremium.shouldSpoofUserConfigIsPremium(
                false, TelePremium.MODE_SAFE, true, false, false, false));
        assertTrue(TelePremium.shouldSpoofUserConfigIsPremium(
                false, TelePremium.MODE_SAFE, false, true, false, false));

        // MODE_FULL: spoofs globally even outside allowlist/feature scopes
        assertTrue(TelePremium.shouldSpoofUserConfigIsPremium(
                false, TelePremium.MODE_FULL, false, false, false, false));
        assertTrue(TelePremium.shouldSpoofUserConfigIsPremium(
                false, TelePremium.MODE_FULL, true, false, false, false));

        // Real-premium isolation ALWAYS wins, including in MODE_FULL
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(
                true, TelePremium.MODE_OFF, true, true, true, true));
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(
                true, TelePremium.MODE_SAFE, true, true, true, true));
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(
                true, TelePremium.MODE_FULL, false, false, false, false));
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(
                true, TelePremium.MODE_FULL, true, true, true, true));

        // Invalid modes sanitize to MODE_OFF
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(
                false, 42, true, false, false, false));
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(
                false, -5, true, false, false, false));
    }
}
