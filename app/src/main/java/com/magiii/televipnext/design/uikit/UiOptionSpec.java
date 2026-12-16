package com.magiii.televipnext.design.uikit;

/**
 * Immutable Single Source of Truth descriptor for a single option inside a bottom sheet.
 *
 * <p>The same {@code UiOptionSpec} instance drives UI row rendering ({@link #titleKey} and
 * {@link #descKey}), deep-link URL generation and arrival matching ({@link #id}), and Settings
 * Search indexing ({@link #keywords}).
 */
public final class UiOptionSpec {

    public final String id;
    public final String titleKey;
    public final String descKey;
    public final String keywords;

    private UiOptionSpec(String id, String titleKey, String descKey, String keywords) {
        this.id = id;
        this.titleKey = titleKey;
        this.descKey = descKey;
        this.keywords = keywords != null ? keywords : "";
    }

    public static UiOptionSpec of(String id, String titleKey) {
        return new UiOptionSpec(id, titleKey, null, "");
    }

    public static UiOptionSpec of(String id, String titleKey, String descKey) {
        return new UiOptionSpec(id, titleKey, descKey, "");
    }

    public static UiOptionSpec of(String id, String titleKey, String descKey, String keywords) {
        return new UiOptionSpec(id, titleKey, descKey, keywords);
    }
}
