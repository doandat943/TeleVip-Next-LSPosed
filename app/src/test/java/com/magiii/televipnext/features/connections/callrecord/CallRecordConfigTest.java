package com.magiii.televipnext.features.connections.callrecord;

import android.graphics.Bitmap;

import com.magiii.televipnext.core.config.SettingsBackupCodec;
import com.magiii.televipnext.core.i18n.Keys;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class CallRecordConfigTest {

    @Before
    public void setUp() {
        CallRecordConfig.resetForTests();
    }

    @After
    public void tearDown() {
        CallRecordConfig.resetForTests();
    }

    @Test
    public void defaultsSanitizationAndAutoRecordRules() {
        CallRecordConfig.State st = new CallRecordConfig.State();
        assertFalse(st.enabled);
        assertEquals(CallRecordConfig.AUTO_OFF, st.autoRecordMode);
        assertEquals(CallRecordConfig.FORMAT_M4A, st.format);
        assertEquals(CallRecordConfig.MIX_MONO, st.mixMode);
        assertTrue(st.showInCallButton);
        assertTrue(st.respectMicMute);
        assertTrue(st.showSavedToast);
        assertFalse(st.saveToSavedMessages);

        assertEquals(CallRecordConfig.AUTO_OFF, CallRecordConfig.sanitizeAutoMode(-1));
        assertEquals(CallRecordConfig.AUTO_OFF, CallRecordConfig.sanitizeAutoMode(99));
        assertEquals(CallRecordConfig.AUTO_GROUP, CallRecordConfig.sanitizeAutoMode(CallRecordConfig.AUTO_GROUP));
        assertEquals(CallRecordConfig.FORMAT_M4A, CallRecordConfig.sanitizeFormat(42));
        assertEquals(CallRecordConfig.FORMAT_OPUS, CallRecordConfig.sanitizeFormat(CallRecordConfig.FORMAT_OPUS));
        assertEquals(CallRecordConfig.MIX_MONO, CallRecordConfig.sanitizeMixMode(42));
        assertEquals(CallRecordConfig.MIX_STEREO_SPLIT, CallRecordConfig.sanitizeMixMode(CallRecordConfig.MIX_STEREO_SPLIT));

        // Disabled -> never auto-records
        st.autoRecordMode = CallRecordConfig.AUTO_ALL;
        assertFalse(st.shouldAutoRecord(false));
        assertFalse(st.shouldAutoRecord(true));

        st.enabled = true;
        st.autoRecordMode = CallRecordConfig.AUTO_OFF;
        assertFalse(st.shouldAutoRecord(false));
        assertFalse(st.shouldAutoRecord(true));

        st.autoRecordMode = CallRecordConfig.AUTO_ALL;
        assertTrue(st.shouldAutoRecord(false));
        assertTrue(st.shouldAutoRecord(true));

        st.autoRecordMode = CallRecordConfig.AUTO_PRIVATE;
        assertTrue(st.shouldAutoRecord(false));
        assertFalse(st.shouldAutoRecord(true));

        st.autoRecordMode = CallRecordConfig.AUTO_GROUP;
        assertFalse(st.shouldAutoRecord(false));
        assertTrue(st.shouldAutoRecord(true));
    }

    @Test
    public void summaryLabelsAndBackupCodecAllowlist() {
        CallRecordConfig.State st = new CallRecordConfig.State();
        assertEquals("Off", CallRecordConfig.formatSummaryLabel(st, "Off", "Auto", "Manual"));

        st.enabled = true;
        assertEquals("Manual \u00B7 M4A", CallRecordConfig.formatSummaryLabel(st, "Off", "Auto", "Manual"));

        st.autoRecordMode = CallRecordConfig.AUTO_PRIVATE;
        st.format = CallRecordConfig.FORMAT_OPUS;
        st.mixMode = CallRecordConfig.MIX_STEREO_SPLIT;
        st.showInCallButton = false;
        st.respectMicMute = false;
        st.showSavedToast = false;
        st.saveToSavedMessages = true;
        assertEquals("Auto \u00B7 OPUS", CallRecordConfig.formatSummaryLabel(st, "Off", "Auto", "Manual"));

        CallRecordConfig.State copied = st.copy();
        assertTrue(copied.saveToSavedMessages);

        CallRecordConfig.State roundTrip = CallRecordConfig.deserialize(CallRecordConfig.serialize(st));
        assertTrue(roundTrip.enabled);
        assertEquals(CallRecordConfig.AUTO_PRIVATE, roundTrip.autoRecordMode);
        assertEquals(CallRecordConfig.FORMAT_OPUS, roundTrip.format);
        assertEquals(CallRecordConfig.MIX_STEREO_SPLIT, roundTrip.mixMode);
        assertFalse(roundTrip.showInCallButton);
        assertFalse(roundTrip.respectMicMute);
        assertFalse(roundTrip.showSavedToast);
        assertTrue(roundTrip.saveToSavedMessages);
        assertFalse(CallRecordConfig.deserialize("{}").saveToSavedMessages);
        assertFalse(CallRecordConfig.deserialize("not-json").enabled);
        assertFalse(CallRecordConfig.deserialize("not-json").saveToSavedMessages);

        Map<String, Object> prefs = new LinkedHashMap<>();
        prefs.put(Keys.CallRecording, true);
        String jsonPayload = "{\"enabled\":true,\"autoRecordMode\":1,\"format\":1,\"mixMode\":1}";
        prefs.put(Keys.CallRecordingData, jsonPayload);

        SettingsBackupCodec.ExportOutcome exp = SettingsBackupCodec.exportToJson(prefs, "1.5.3", false);
        SettingsBackupCodec.ParseResult res = SettingsBackupCodec.parseFromJson(exp.json);
        assertTrue(res.validFormat);
        assertEquals(Boolean.TRUE, res.flatSettings.get(Keys.CallRecording));
        assertEquals(jsonPayload, res.flatSettings.get(Keys.CallRecordingData));
    }

    @SuppressWarnings("unused")
    private static class FakeVoipService {
        public void hangUp() {}
        public void hangUp(int reason) {}
        public void hangUp(Runnable onDone) {}
        public void hangUp(int reason, Runnable onDone) {}
        public void callEnded() {}
        public void onDestroy() {}
        public void registerStateListener(Object listener) {}
        public void showNotification() {}
        public void showNotification(String name, Bitmap photo) {}
        public static void callEnded(int staticIgnored) {}
    }

    @Test
    public void callRecordingHooksResolveExactVoipServiceMethodsWithoutScanning() {
        List<Method> endMethods = CallRecordingHooks.findVoipEndMethods(FakeVoipService.class);
        assertEquals(6, endMethods.size());
        assertEquals(4, endMethods.stream().filter(m -> "hangUp".equals(m.getName())).count());
        assertTrue(endMethods.stream().anyMatch(m -> "callEnded".equals(m.getName()) && m.getParameterCount() == 0));
        assertTrue(endMethods.stream().anyMatch(m -> "onDestroy".equals(m.getName()) && m.getParameterCount() == 0));

        Method reg = CallRecordingHooks.findVoipRegisterStateListenerMethod(FakeVoipService.class);
        assertNotNull(reg);
        assertEquals("registerStateListener", reg.getName());
        assertEquals(1, reg.getParameterCount());

        List<Method> showMethods = CallRecordingHooks.findVoipShowNotificationMethods(FakeVoipService.class);
        assertEquals(2, showMethods.size());
        assertTrue(showMethods.stream().anyMatch(m -> m.getParameterCount() == 0));
        assertTrue(showMethods.stream().anyMatch(m -> m.getParameterCount() == 2));

        assertTrue(CallRecordingHooks.findVoipEndMethods(null).isEmpty());
        assertTrue(CallRecordingHooks.findVoipShowNotificationMethods(null).isEmpty());
    }

    @SuppressWarnings("unused")
    private static class VoipServiceWithMethod {
        public int getAccount() {
            return 2;
        }
    }

    @SuppressWarnings("unused")
    private static class VoipServiceWithField {
        protected int currentAccount = 3;
    }

    @Test
    public void resolveAccountFromServicePrefersMethodThenFieldThenFallback() {
        assertEquals(2, CallRecorderEngine.resolveAccountFromService(new VoipServiceWithMethod()));
        assertEquals(3, CallRecorderEngine.resolveAccountFromService(new VoipServiceWithField()));
        assertEquals(0, CallRecorderEngine.resolveAccountFromService(null));
    }
}
