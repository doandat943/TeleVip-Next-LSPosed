package com.magiii.televipnext.features.connections.callrecord;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

/**
 * Configuration store for VoIP &amp; Group Call Recording.
 */
public final class CallRecordConfig {

    public static final int AUTO_OFF = 0;
    public static final int AUTO_ALL = 1;
    public static final int AUTO_PRIVATE = 2;
    public static final int AUTO_GROUP = 3;

    public static final int FORMAT_M4A = 0;
    public static final int FORMAT_OPUS = 1;

    public static final int MIX_MONO = 0;
    public static final int MIX_STEREO_SPLIT = 1;

    public static final class State {
        public boolean enabled = false;
        public int autoRecordMode = AUTO_OFF;
        public int format = FORMAT_M4A;
        public int mixMode = MIX_MONO;
        public boolean showInCallButton = true;
        public boolean respectMicMute = true;
        public boolean showSavedToast = true;
        public boolean saveToSavedMessages = false;

        public State copy() {
            State c = new State();
            c.enabled = enabled;
            c.autoRecordMode = sanitizeAutoMode(autoRecordMode);
            c.format = sanitizeFormat(format);
            c.mixMode = sanitizeMixMode(mixMode);
            c.showInCallButton = showInCallButton;
            c.respectMicMute = respectMicMute;
            c.showSavedToast = showSavedToast;
            c.saveToSavedMessages = saveToSavedMessages;
            return c;
        }

        public boolean shouldAutoRecord(boolean isGroupCall) {
            if (!enabled) return false;
            switch (sanitizeAutoMode(autoRecordMode)) {
                case AUTO_ALL:
                    return true;
                case AUTO_PRIVATE:
                    return !isGroupCall;
                case AUTO_GROUP:
                    return isGroupCall;
                default:
                    return false;
            }
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.CallRecordingData, Keys.CallRecording),
                    State::new)
            .copy(State::copy)
            .customParser(CallRecordConfig::deserialize)
            .customSerializer(CallRecordConfig::serialize)
            .mirrorEnabled(s -> s.enabled)
            .build();

    private CallRecordConfig() {}

    public static State load() {
        return STORE.get();
    }

    public static State loadCopy() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        STORE.save(norm);
    }

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static void resetForTests() {
        STORE.resetForTests();
    }

    public static int sanitizeAutoMode(int mode) {
        return (mode >= AUTO_OFF && mode <= AUTO_GROUP) ? mode : AUTO_OFF;
    }

    public static int sanitizeFormat(int format) {
        return format == FORMAT_OPUS ? FORMAT_OPUS : FORMAT_M4A;
    }

    public static int sanitizeMixMode(int mixMode) {
        return mixMode == MIX_STEREO_SPLIT ? MIX_STEREO_SPLIT : MIX_MONO;
    }

    public static String formatSummaryLabel(
            State st, String offLabel, String autoLabel, String manualLabel) {
        if (st == null || !st.enabled) return offLabel != null ? offLabel : "Off";
        String modeLabel = sanitizeAutoMode(st.autoRecordMode) != AUTO_OFF
                ? (autoLabel != null ? autoLabel : "Auto")
                : (manualLabel != null ? manualLabel : "Manual");
        String ext = sanitizeFormat(st.format) == FORMAT_OPUS ? "OPUS" : "M4A";
        return modeLabel + " \u00B7 " + ext;
    }

    public static State deserialize(String json) {
        State st = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return st;
        st.enabled = JsonConfigStore.optBool(o, "enabled", false);
        st.autoRecordMode = sanitizeAutoMode(JsonConfigStore.optInt(o, "autoRecordMode", AUTO_OFF));
        st.format = sanitizeFormat(JsonConfigStore.optInt(o, "format", FORMAT_M4A));
        st.mixMode = sanitizeMixMode(JsonConfigStore.optInt(o, "mixMode", MIX_MONO));
        st.showInCallButton = JsonConfigStore.optBool(o, "showInCallButton", true);
        st.respectMicMute = JsonConfigStore.optBool(o, "respectMicMute", true);
        st.showSavedToast = JsonConfigStore.optBool(o, "showSavedToast", true);
        st.saveToSavedMessages = JsonConfigStore.optBool(o, "saveToSavedMessages", false);
        return st;
    }

    public static String serialize(State st) {
        if (st == null) st = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", st.enabled);
        o.addProperty("autoRecordMode", sanitizeAutoMode(st.autoRecordMode));
        o.addProperty("format", sanitizeFormat(st.format));
        o.addProperty("mixMode", sanitizeMixMode(st.mixMode));
        o.addProperty("showInCallButton", st.showInCallButton);
        o.addProperty("respectMicMute", st.respectMicMute);
        o.addProperty("showSavedToast", st.showSavedToast);
        o.addProperty("saveToSavedMessages", st.saveToSavedMessages);
        return o.toString();
    }
}
