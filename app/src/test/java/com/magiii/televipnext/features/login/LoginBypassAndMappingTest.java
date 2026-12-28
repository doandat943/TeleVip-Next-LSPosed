package com.magiii.televipnext.features.login;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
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
    public void initSpoofAppliesOnlyWhenEnabledAndLoggedOut() {
        Object[] loggedOutArgs = sampleInitArgs(74219, 237, 4, "13.4.6 (74219)", 0L);

        assertFalse(LoginCompatHooks.maybeApplyV12CompatToInit(loggedOutArgs, false));
        assertEquals(74219, loggedOutArgs[0]);
        assertEquals(237, loggedOutArgs[1]);
        assertEquals("13.4.6 (74219)", loggedOutArgs[5]);

        assertTrue(LoginCompatHooks.maybeApplyV12CompatToInit(loggedOutArgs, true));
        assertEquals(LoginCompatStore.V12_VERSION_CODE, loggedOutArgs[0]);
        assertEquals(LoginCompatStore.V12_LAYER, loggedOutArgs[1]);
        assertEquals(4, loggedOutArgs[2]); // apiId untouched
        assertEquals(LoginCompatStore.V12_APP_VERSION, loggedOutArgs[5]);
        assertEquals(0L, loggedOutArgs[13]);

        // Active logged-in slot (userId != 0L) must NEVER be downgraded to v12
        Object[] activeArgs = sampleInitArgs(74219, 237, 4, "13.4.6 (74219)", 987654321L);
        assertFalse(LoginCompatHooks.maybeApplyV12CompatToInit(activeArgs, true));
        assertEquals(74219, activeArgs[0]);
        assertEquals(237, activeArgs[1]);
        assertEquals("13.4.6 (74219)", activeArgs[5]);
    }

    @Test
    public void initSpoofHandlesMalformedArgsSafely() {
        assertFalse(LoginCompatHooks.maybeApplyV12CompatToInit(null, true));
        assertFalse(LoginCompatHooks.maybeApplyV12CompatToInit(new Object[10], true));

        Object[] badTypes = sampleInitArgs(74219, 237, 4, "13.4.6 (74219)", 0L);
        badTypes[13] = "not_a_long";
        assertFalse(LoginCompatHooks.maybeApplyV12CompatToInit(badTypes, true));
        assertEquals(237, badTypes[1]);
    }

    @Test
    public void smsFeeBypassHintKeyMatchesV12CompatState() {
        assertEquals(Keys.LoginSmsFeeBypassHint, LoginCompatHooks.resolveSmsFeeBypassHintKey(false));
        assertEquals(Keys.LoginSmsFeeBypassHintOn, LoginCompatHooks.resolveSmsFeeBypassHintKey(true));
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
        assertTrue(schemaField.getInt(null) >= 194);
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

    private static Object[] sampleInitArgs(
            int version, int layer, int apiId, String appVersion, long userId) {
        Object[] args = new Object[16];
        args[0] = version;
        args[1] = layer;
        args[2] = apiId;
        args[3] = "Pixel";
        args[4] = "Android 15";
        args[5] = appVersion;
        args[6] = "en";
        args[7] = "en";
        args[8] = "/data/user/0/org.telegram.messenger/files";
        args[9] = "/storage/emulated/0/Android/data/org.telegram.messenger/files/logs/net.txt";
        args[10] = "";
        args[11] = "";
        args[12] = 0;
        args[13] = userId;
        args[14] = Boolean.FALSE;
        args[15] = Boolean.TRUE;
        return args;
    }
}
