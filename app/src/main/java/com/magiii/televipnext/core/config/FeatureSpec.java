package com.magiii.televipnext.core.config;

/**
 * Immutable descriptor for a TeleVip Next settings section tab mapping and live UI refresher.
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

    public final String key;
    public final Tab tab;
    public final String sectionKey;
    public final Runnable liveUiRefresher;

    public FeatureSpec(String key, Tab tab, String sectionKey, Runnable liveUiRefresher) {
        if (key == null || key.trim().isEmpty()) {
            throw new IllegalArgumentException("Feature key is required");
        }
        if (tab == null) {
            throw new IllegalArgumentException("Tab is required");
        }
        this.key = key;
        this.tab = tab;
        this.sectionKey = sectionKey != null ? sectionKey : "";
        this.liveUiRefresher = liveUiRefresher;
    }

    public static FeatureSpec liveRefresh(
            String key, Tab tab, String sectionKey, Runnable liveUiRefresher) {
        return new FeatureSpec(key, tab, sectionKey, liveUiRefresher);
    }
}
