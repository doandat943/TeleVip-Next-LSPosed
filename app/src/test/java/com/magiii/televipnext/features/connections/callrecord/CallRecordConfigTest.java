package com.magiii.televipnext.features.connections.callrecord;

import com.magiii.televipnext.core.config.SettingsBackupCodec;
import com.magiii.televipnext.core.i18n.Keys;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
        assertEquals("Auto \u00B7 OPUS", CallRecordConfig.formatSummaryLabel(st, "Off", "Auto", "Manual"));

        CallRecordConfig.State roundTrip = CallRecordConfig.deserialize(CallRecordConfig.serialize(st));
        assertTrue(roundTrip.enabled);
        assertEquals(CallRecordConfig.AUTO_PRIVATE, roundTrip.autoRecordMode);
        assertEquals(CallRecordConfig.FORMAT_OPUS, roundTrip.format);
        assertEquals(CallRecordConfig.MIX_STEREO_SPLIT, roundTrip.mixMode);
        assertFalse(roundTrip.showInCallButton);
        assertFalse(roundTrip.respectMicMute);
        assertFalse(roundTrip.showSavedToast);
        assertFalse(CallRecordConfig.deserialize("not-json").enabled);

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
}
