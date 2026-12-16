package com.magiii.televipnext.design.uikit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Immutable Single Source of Truth metadata owned directly by each bottom sheet class
 * ({@code public static final UiSheetSpec SPEC = ...}).
 *
 * <p>Declares the sheet's canonical {@link #id} (matching its {@code Keys.*} constant and deep-link
 * token), placement ({@link #kind}, {@link #tabIndex}, {@link #sectionKey}), search keywords, and
 * ordered list of {@link UiOptionSpec} options rendered by the sheet.
 */
public final class UiSheetSpec {

    public enum Kind {
        SHEET_ROW,
        ENTRY_CARD,
        CREDITS
    }

    public static final int TAB_PRIVACY = 0;
    public static final int TAB_CHATS = 1;
    public static final int TAB_APPEARANCE = 2;
    public static final int TAB_TOOLS = 3;

    public final String id;
    public final Kind kind;
    public final int tabIndex;
    public final String sectionKey;
    public final boolean stealth;
    public final String keywords;
    public final List<UiOptionSpec> options;

    private UiSheetSpec(
            String id,
            Kind kind,
            int tabIndex,
            String sectionKey,
            boolean stealth,
            String keywords,
            List<UiOptionSpec> options) {
        this.id = id;
        this.kind = kind;
        this.tabIndex = tabIndex;
        this.sectionKey = sectionKey;
        this.stealth = stealth;
        this.keywords = keywords != null ? keywords : "";
        this.options = options != null
                ? Collections.unmodifiableList(options)
                : Collections.emptyList();
    }

    public static Builder row(String id, int tabIndex, String sectionKey) {
        return new Builder(id, Kind.SHEET_ROW, tabIndex, sectionKey);
    }

    public static Builder card(String id, int tabIndex, String sectionKey) {
        return new Builder(id, Kind.ENTRY_CARD, tabIndex, sectionKey);
    }

    public static Builder credits(String id, int tabIndex, String sectionKey) {
        return new Builder(id, Kind.CREDITS, tabIndex, sectionKey);
    }

    public static final class Builder {
        private final String id;
        private final Kind kind;
        private final int tabIndex;
        private final String sectionKey;
        private boolean stealth;
        private String keywords = "";
        private List<UiOptionSpec> options = Collections.emptyList();

        private Builder(String id, Kind kind, int tabIndex, String sectionKey) {
            this.id = id;
            this.kind = kind;
            this.tabIndex = tabIndex;
            this.sectionKey = sectionKey;
        }

        public Builder stealth() {
            this.stealth = true;
            return this;
        }

        public Builder keywords(String keywords) {
            this.keywords = keywords != null ? keywords : "";
            return this;
        }

        public Builder options(UiOptionSpec... options) {
            this.options = options != null
                    ? Arrays.asList(options.clone())
                    : Collections.emptyList();
            return this;
        }

        public Builder options(List<UiOptionSpec> options) {
            this.options = options != null
                    ? new ArrayList<>(options)
                    : Collections.emptyList();
            return this;
        }

        public UiSheetSpec build() {
            return new UiSheetSpec(id, kind, tabIndex, sectionKey, stealth, keywords, options);
        }
    }
}
