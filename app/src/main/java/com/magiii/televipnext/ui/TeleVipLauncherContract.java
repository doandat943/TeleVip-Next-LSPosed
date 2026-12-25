package com.magiii.televipnext.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java contract defining launcher intents, client sorting, and Safe Mode restart rules
 * shared between {@link TeleVipLauncherActivity} (module APK) and {@code HookEntry} (host process).
 */
public final class TeleVipLauncherContract {

    public static final String EXTRA_ACTION = "com.magiii.televipnext.EXTRA_LAUNCHER_ACTION";
    public static final String ACTION_OPEN_SETTINGS = "open_settings";
    public static final String ACTION_ENABLE_SAFE_MODE = "enable_safe_mode";
    public static final String ACTION_DISABLE_SAFE_MODE = "disable_safe_mode";
    public static final String ACTION_OPEN_BUG_REPORT = "open_bug_report";
    public static final String LAUNCHER_ALIAS_CLASS = "com.magiii.televipnext.ui.TeleVipLauncherAlias";
    public static final int COMPONENT_STATE_ENABLED = 1;

    public enum Action {
        NONE,
        OPEN_SETTINGS,
        ENABLE_SAFE_MODE,
        DISABLE_SAFE_MODE,
        OPEN_BUG_REPORT
    }

    public static final class ClientEntry {
        public final String packageName;
        public final String displayName;
        public final String variantTag;
        public final boolean official;
        public final String installedVersionName;

        public ClientEntry(
                String packageName,
                String displayName,
                String variantTag,
                boolean official,
                String installedVersionName) {
            this.packageName = packageName != null ? packageName : "";
            this.displayName = displayName != null ? displayName : "";
            this.variantTag = variantTag != null ? variantTag : "";
            this.official = official;
            this.installedVersionName = installedVersionName != null ? installedVersionName : "";
        }
    }

    private TeleVipLauncherContract() {}

    public static Action parseAction(String raw) {
        if (ACTION_OPEN_SETTINGS.equals(raw)) {
            return Action.OPEN_SETTINGS;
        }
        if (ACTION_ENABLE_SAFE_MODE.equals(raw)) {
            return Action.ENABLE_SAFE_MODE;
        }
        if (ACTION_DISABLE_SAFE_MODE.equals(raw)) {
            return Action.DISABLE_SAFE_MODE;
        }
        if (ACTION_OPEN_BUG_REPORT.equals(raw)) {
            return Action.OPEN_BUG_REPORT;
        }
        return Action.NONE;
    }

    public static boolean requiresColdRestartForSafeModeChange(boolean processStartedPaused, boolean targetPaused) {
        return processStartedPaused != targetPaused;
    }

    public static boolean isLauncherAliasEnabled(int componentEnabledSetting) {
        return componentEnabledSetting == COMPONENT_STATE_ENABLED;
    }

    public static String formatClientDisplayTitle(String displayName, String variantTag) {
        String name = displayName != null ? displayName.trim() : "";
        String tag = variantTag != null ? variantTag.trim() : "";
        if (tag.isEmpty()) {
            return name;
        }
        return name + " (" + tag + ")";
    }

    public static List<ClientEntry> sortClients(List<ClientEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return Collections.emptyList();
        }
        List<ClientEntry> sorted = new ArrayList<>();
        for (ClientEntry e : entries) {
            if (e != null) {
                sorted.add(e);
            }
        }
        sorted.sort(Comparator
                .comparing((ClientEntry e) -> !e.official)
                .thenComparing(e -> e.displayName.toLowerCase(Locale.ROOT))
                .thenComparing(e -> e.variantTag.toLowerCase(Locale.ROOT))
                .thenComparing(e -> e.packageName.toLowerCase(Locale.ROOT)));
        return Collections.unmodifiableList(sorted);
    }
}
