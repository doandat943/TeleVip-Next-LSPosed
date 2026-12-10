package com.magiii.televipnext.core.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Immutable Single-Source-of-Truth descriptor for a TeleVip Next feature or settings entry.
 * <p>
 * Drives Settings layout, backup allowlisting, hook initialization, live UI refreshes,
 * search keywords, and diagnostic summaries from one declarative record.
 */
public final class FeatureSpec {

    public enum Tab {
        PRIVACY(0),
        CHATS(1),
        APPEARANCE(2),
        TOOLS(3);

        public final int index;

        Tab(int index) {
            this.index = index;
        }
    }

    public enum ControlKind {
        SWITCH,
        EXPANDABLE_GROUP,
        INLINE_PICKER,
        SHEET,
        CUSTOM_CARD,
        ACTION,
        INFO
    }

    public enum BackupType {
        NONE,
        BOOLEAN,
        INT,
        STRING,
        STRUCTURED_JSON
    }

    public static final class ExtraBackupKey {
        public final String prefKey;
        public final BackupType type;
        public final String category;

        public ExtraBackupKey(String prefKey, BackupType type, String category) {
            this.prefKey = prefKey;
            this.type = type;
            this.category = category;
        }
    }

    public final String key;
    public final Tab tab;
    public final String sectionKey;
    public final ControlKind controlKind;
    public final boolean defaultBoolean;
    public final int defaultInt;
    public final boolean requiresRestart;
    public final BackupType backupType;
    public final String backupCategory;
    public final String backupPrefKey;
    public final List<ExtraBackupKey> extraBackupKeys;
    public final List<String> searchKeywords;
    public final Runnable hookInitializer;
    public final Runnable liveUiRefresher;
    public final Supplier<String> diagnosticSummary;

    private FeatureSpec(Builder b) {
        this.key = b.key;
        this.tab = b.tab;
        this.sectionKey = b.sectionKey;
        this.controlKind = b.controlKind;
        this.defaultBoolean = b.defaultBoolean;
        this.defaultInt = b.defaultInt;
        this.requiresRestart = b.requiresRestart;
        this.backupType = b.backupType;
        this.backupCategory = b.backupCategory;
        this.backupPrefKey = b.backupPrefKey != null ? b.backupPrefKey : b.key;
        this.extraBackupKeys = Collections.unmodifiableList(new ArrayList<>(b.extraBackupKeys));
        this.searchKeywords = Collections.unmodifiableList(new ArrayList<>(b.searchKeywords));
        this.hookInitializer = b.hookInitializer;
        this.liveUiRefresher = b.liveUiRefresher;
        this.diagnosticSummary = b.diagnosticSummary;
    }

    public Map<String, ExtraBackupKey> collectAllBackupKeys() {
        Map<String, ExtraBackupKey> out = new LinkedHashMap<>();
        if (backupType != BackupType.NONE && backupPrefKey != null && !backupPrefKey.isEmpty()) {
            out.put(backupPrefKey, new ExtraBackupKey(backupPrefKey, backupType, backupCategory));
        }
        for (ExtraBackupKey extra : extraBackupKeys) {
            if (extra != null && extra.type != BackupType.NONE && extra.prefKey != null && !extra.prefKey.isEmpty()) {
                out.put(extra.prefKey, extra);
            }
        }
        return out;
    }

    public static Builder builder(String key, Tab tab, String sectionKey, ControlKind controlKind) {
        return new Builder(key, tab, sectionKey, controlKind);
    }

    public static final class Builder {
        private final String key;
        private final Tab tab;
        private final String sectionKey;
        private final ControlKind controlKind;
        private boolean defaultBoolean = false;
        private int defaultInt = 0;
        private boolean requiresRestart = false;
        private BackupType backupType = BackupType.NONE;
        private String backupCategory = "";
        private String backupPrefKey = null;
        private final List<ExtraBackupKey> extraBackupKeys = new ArrayList<>();
        private final List<String> searchKeywords = new ArrayList<>();
        private Runnable hookInitializer;
        private Runnable liveUiRefresher;
        private Supplier<String> diagnosticSummary;

        private Builder(String key, Tab tab, String sectionKey, ControlKind controlKind) {
            if (key == null || key.trim().isEmpty()) {
                throw new IllegalArgumentException("Feature key is required");
            }
            if (tab == null || controlKind == null) {
                throw new IllegalArgumentException("Tab and ControlKind are required");
            }
            this.key = key;
            this.tab = tab;
            this.sectionKey = sectionKey != null ? sectionKey : "";
            this.controlKind = controlKind;
        }

        public Builder defaultBoolean(boolean value) {
            this.defaultBoolean = value;
            return this;
        }

        public Builder defaultInt(int value) {
            this.defaultInt = value;
            return this;
        }

        public Builder requiresRestart(boolean value) {
            this.requiresRestart = value;
            return this;
        }

        public Builder backup(BackupType type, String category) {
            this.backupType = type != null ? type : BackupType.NONE;
            this.backupCategory = category != null ? category : "";
            return this;
        }

        public Builder backup(String prefKey, BackupType type, String category) {
            this.backupPrefKey = prefKey;
            return backup(type, category);
        }

        public Builder extraBackupKey(String prefKey, BackupType type, String category) {
            if (prefKey != null && !prefKey.isEmpty() && type != null && type != BackupType.NONE) {
                this.extraBackupKeys.add(new ExtraBackupKey(prefKey, type, category != null ? category : backupCategory));
            }
            return this;
        }

        public Builder searchKeywords(String... keywords) {
            if (keywords != null) {
                for (String kw : keywords) {
                    if (kw != null && !kw.trim().isEmpty()) {
                        this.searchKeywords.add(kw.trim());
                    }
                }
            }
            return this;
        }

        public Builder hookInitializer(Runnable hookInitializer) {
            this.hookInitializer = hookInitializer;
            return this;
        }

        public Builder liveUiRefresher(Runnable liveUiRefresher) {
            this.liveUiRefresher = liveUiRefresher;
            return this;
        }

        public Builder diagnosticSummary(Supplier<String> diagnosticSummary) {
            this.diagnosticSummary = diagnosticSummary;
            return this;
        }

        public FeatureSpec build() {
            return new FeatureSpec(this);
        }
    }
}
