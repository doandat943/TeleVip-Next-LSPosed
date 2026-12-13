package com.magiii.televipnext.features.login;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.AutoMappingResolver;

import org.junit.Test;

import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LoginBypassAndMappingTest {

    @Test
    public void v12ProfileMatchesRealWeb12Constants() {
        assertEquals(70379, LoginCompatStore.V12_VERSION_CODE);
        assertEquals(229, LoginCompatStore.V12_LAYER);
        assertEquals("12.10.1 (70379)", LoginCompatStore.V12_APP_VERSION);
        assertEquals("LoginV12CompatMode", LoginCompatStore.PREF_V12_LOGIN_MODE);
        assertEquals("LoginV12PendingReopenLogin", LoginCompatStore.PREF_V12_PENDING_REOPEN_LOGIN);
    }

    @Test
    public void nativeInitSpoofAppliesOnlyWhenEnabledAndLoggedOut() {
        Object[] loggedOutArgs = sampleNativeInitArgs(0, 74219, 237, 4, "13.4.6 (74219)", 0L);

        assertFalse(LoginCompatHooks.maybeApplyV12CompatToNativeInit(loggedOutArgs, false));
        assertEquals(74219, loggedOutArgs[1]);
        assertEquals(237, loggedOutArgs[2]);
        assertEquals("13.4.6 (74219)", loggedOutArgs[6]);

        assertTrue(LoginCompatHooks.maybeApplyV12CompatToNativeInit(loggedOutArgs, true));
        assertEquals(LoginCompatStore.V12_VERSION_CODE, loggedOutArgs[1]);
        assertEquals(LoginCompatStore.V12_LAYER, loggedOutArgs[2]);
        assertEquals(4, loggedOutArgs[3]); // apiId untouched
        assertEquals(LoginCompatStore.V12_APP_VERSION, loggedOutArgs[6]);
        assertEquals(0L, loggedOutArgs[16]);

        // Active logged-in slot (userId != 0L) must NEVER be downgraded to v12
        Object[] activeArgs = sampleNativeInitArgs(0, 74219, 237, 4, "13.4.6 (74219)", 987654321L);
        assertFalse(LoginCompatHooks.maybeApplyV12CompatToNativeInit(activeArgs, true));
        assertEquals(74219, activeArgs[1]);
        assertEquals(237, activeArgs[2]);
        assertEquals("13.4.6 (74219)", activeArgs[6]);
    }

    @Test
    public void nativeInitSpoofHandlesMalformedArgsSafely() {
        assertFalse(LoginCompatHooks.maybeApplyV12CompatToNativeInit(null, true));
        assertFalse(LoginCompatHooks.maybeApplyV12CompatToNativeInit(new Object[10], true));

        Object[] badTypes = sampleNativeInitArgs(0, 74219, 237, 4, "13.4.6 (74219)", 0L);
        badTypes[16] = "not_a_long";
        assertFalse(LoginCompatHooks.maybeApplyV12CompatToNativeInit(badTypes, true));
        assertEquals(237, badTypes[2]);
    }

    @Test
    public void parseFloodWaitAndBytesToHexHandleEdgeCases() {
        assertEquals(42, QrLoginSheet.parseFloodWaitSeconds("FLOOD_WAIT_42"));
        assertEquals(5, QrLoginSheet.parseFloodWaitSeconds("420: FLOOD_WAIT_5 extra"));
        assertEquals(0, QrLoginSheet.parseFloodWaitSeconds("FLOOD_WAIT_0"));
        assertEquals(0, QrLoginSheet.parseFloodWaitSeconds("AUTH_TOKEN_EXPIRED"));
        assertEquals(0, QrLoginSheet.parseFloodWaitSeconds(null));

        assertEquals("", QrLoginSheet.bytesToHex(new byte[0]));
        assertEquals("00AF10FF", QrLoginSheet.bytesToHex(new byte[]{0x00, (byte) 0xAF, 0x10, (byte) 0xFF}));
    }

    @Test
    public void loginSchemaAndClassNamesRegistered() throws Exception {
        Field schemaField = AutoMappingResolver.class.getDeclaredField("SCHEMA_VERSION");
        schemaField.setAccessible(true);
        assertEquals(187, schemaField.getInt(null));
        assertEquals("org.telegram.ui.LoginActivity", ClassNames.LOGIN_ACTIVITY);
        assertEquals("org.telegram.ui.LoginActivity$PhoneView", ClassNames.LOGIN_PHONE_VIEW);
        assertEquals("org.telegram.ui.LoginActivity$LoginPayView", ClassNames.LOGIN_PAY_VIEW);
        assertEquals("org.telegram.ui.Components.SlideView", ClassNames.SLIDE_VIEW);
        assertEquals("org.telegram.tgnet.TLRPC$TL_auth_exportLoginToken", ClassNames.TL_AUTH_EXPORT_LOGIN_TOKEN);
        assertEquals("org.telegram.tgnet.TLRPC$TL_auth_importLoginToken", ClassNames.TL_AUTH_IMPORT_LOGIN_TOKEN);
        assertEquals("org.telegram.tgnet.TLRPC$TL_auth_loginToken", ClassNames.TL_AUTH_LOGIN_TOKEN);
        assertEquals("org.telegram.tgnet.TLRPC$TL_auth_loginTokenMigrateTo", ClassNames.TL_AUTH_LOGIN_TOKEN_MIGRATE_TO);
        assertEquals("org.telegram.tgnet.TLRPC$TL_auth_loginTokenSuccess", ClassNames.TL_AUTH_LOGIN_TOKEN_SUCCESS);
        assertEquals("org.telegram.tgnet.TLRPC$TL_auth_sentCodePaymentRequired", ClassNames.TL_AUTH_SENT_CODE_PAYMENT_REQUIRED);
        assertEquals("org.telegram.tgnet.tl.TL_update$TL_updateLoginToken", ClassNames.TL_UPDATE_LOGIN_TOKEN);
    }

    private static Object[] sampleNativeInitArgs(
            int currentAccount, int version, int layer, int apiId, String appVersion, long userId) {
        Object[] args = new Object[22];
        args[0] = currentAccount;
        args[1] = version;
        args[2] = layer;
        args[3] = apiId;
        args[4] = "Pixel";
        args[5] = "Android 15";
        args[6] = appVersion;
        args[16] = userId;
        return args;
    }
}
