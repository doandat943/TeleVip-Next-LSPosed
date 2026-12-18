package com.magiii.televipnext.features.chats.export;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection.DurationUnit;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Immutable domain configuration governing what accounts, chats, time window, per-chat
 * message cap, and output format a chat history export produces. Shared between single-chat
 * ({@link ChatHistoryExporter}) and multi-account bulk ({@link FullAccountHistoryExporter}) flows.
 */
public final class ChatExportOptions {

    public static final int UNLIMITED = 0;
    public static final int DEFAULT_PER_CHAT_LIMIT = 2000;
    public static final int[] LIMIT_PRESETS = {500, 2000, 10_000, UNLIMITED};

    public enum ExportFormat {
        HTML_AND_JSON("both"),
        HTML_ONLY("html"),
        JSON_ONLY("json");

        public final String id;

        ExportFormat(String id) {
            this.id = id;
        }

        public boolean includesHtml() {
            return this == HTML_AND_JSON || this == HTML_ONLY;
        }

        public boolean includesJson() {
            return this == HTML_AND_JSON || this == JSON_ONLY;
        }
    }

    public enum TimeRange {
        ALL(0),
        DAYS_7(7),
        DAYS_30(30),
        DAYS_90(90),
        YEAR_1(365);

        public final int days;

        TimeRange(int days) {
            this.days = days;
        }

        /**
         * Returns the inclusive lower UNIX timestamp bound in seconds, or {@code 0} when
         * {@link #ALL} is selected or {@code nowSec <= 0}.
         */
        public int resolveMinDateSec(long nowSec) {
            if (days <= 0 || nowSec <= 0L) return 0;
            long cutoff = nowSec - (days * 86_400L);
            return cutoff <= 1L ? 1 : (int) Math.min(Integer.MAX_VALUE, cutoff);
        }

        public UiTimeRangeSelection toSelection() {
            return days <= 0
                    ? UiTimeRangeSelection.all()
                    : UiTimeRangeSelection.relative(days, DurationUnit.DAYS);
        }
    }

    public enum ChatCategory {
        PRIVATE("private", 1 << 0),
        BOTS("bot", 1 << 1),
        GROUPS("group", 1 << 2),
        CHANNELS("channel", 1 << 3);

        public final String id;
        public final int bit;

        ChatCategory(String id, int bit) {
            this.id = id;
            this.bit = bit;
        }
    }

    public static final int CATEGORY_ALL =
            ChatCategory.PRIVATE.bit
                    | ChatCategory.BOTS.bit
                    | ChatCategory.GROUPS.bit
                    | ChatCategory.CHANNELS.bit;

    public enum FilterMode {
        BY_CATEGORY,
        SPECIFIC_CHATS
    }

    public final int maxMessagesPerChat;
    public final TimeRange timeRange;
    public final UiTimeRangeSelection timeWindow;
    public final ExportFormat format;
    public final int chatCategoryMask;
    public final FilterMode filterMode;
    public final Map<Integer, Set<Long>> selectedDialogsByAccount;
    public final boolean includeHidden;

    private ChatExportOptions(Builder b) {
        this.maxMessagesPerChat = Math.max(0, b.maxMessagesPerChat);
        this.timeRange = b.timeRange != null ? b.timeRange : TimeRange.ALL;
        this.timeWindow = b.timeWindow != null ? b.timeWindow : this.timeRange.toSelection();
        this.format = b.format != null ? b.format : ExportFormat.HTML_AND_JSON;
        this.chatCategoryMask = b.chatCategoryMask & CATEGORY_ALL;
        Map<Integer, Set<Long>> copy = new LinkedHashMap<>();
        int totalSpecific = 0;
        for (Map.Entry<Integer, Set<Long>> e : b.selectedDialogsByAccount.entrySet()) {
            if (e.getKey() == null || e.getValue() == null || e.getValue().isEmpty()) continue;
            Set<Long> ids = new LinkedHashSet<>();
            for (Long id : e.getValue()) {
                if (id != null && id != 0L) ids.add(id);
            }
            if (!ids.isEmpty()) {
                copy.put(e.getKey(), Collections.unmodifiableSet(ids));
                totalSpecific += ids.size();
            }
        }
        this.selectedDialogsByAccount = Collections.unmodifiableMap(copy);
        this.filterMode = (b.filterMode == FilterMode.SPECIFIC_CHATS && totalSpecific > 0)
                ? FilterMode.SPECIFIC_CHATS
                : FilterMode.BY_CATEGORY;
        this.includeHidden = b.includeHidden;
    }

    public static ChatExportOptions defaults() {
        return new Builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public boolean isUnlimited() {
        return maxMessagesPerChat <= 0;
    }

    public int resolveMinDateSec(long nowSec) {
        return timeWindow != null
                ? timeWindow.resolveMinDateSec(nowSec)
                : timeRange.resolveMinDateSec(nowSec);
    }

    public int resolveMaxDateSec() {
        return timeWindow != null ? timeWindow.resolveMaxDateSec() : 0;
    }

    public int totalSpecificDialogs() {
        int count = 0;
        for (Set<Long> set : selectedDialogsByAccount.values()) {
            count += set.size();
        }
        return count;
    }

    public boolean hasValidDialogScope() {
        if (filterMode == FilterMode.SPECIFIC_CHATS) {
            return totalSpecificDialogs() > 0;
        }
        return (chatCategoryMask & CATEGORY_ALL) != 0;
    }

    public boolean matchesDialog(int accountIndex, long dialogId, ChatCategory category) {
        if (dialogId == 0L) return false;
        if (filterMode == FilterMode.SPECIFIC_CHATS) {
            Set<Long> chosen = selectedDialogsByAccount.get(accountIndex);
            return chosen != null && chosen.contains(dialogId);
        }
        ChatCategory eff = category != null ? category : ChatCategory.GROUPS;
        return (chatCategoryMask & eff.bit) != 0;
    }

    public static ChatCategory classifyDialog(long dialogId, boolean isBroadcastChannel, boolean isBot) {
        if (dialogId > 0L) {
            return isBot ? ChatCategory.BOTS : ChatCategory.PRIVATE;
        }
        return isBroadcastChannel ? ChatCategory.CHANNELS : ChatCategory.GROUPS;
    }

    public static ChatCategory classifyDialog(int account, long dialogId) {
        if (dialogId > 0L) {
            boolean isBot = false;
            try {
                MessagesController mc = MessagesController.getInstance(account);
                Object user = mc != null ? mc.getUser(dialogId) : null;
                isBot = user != null && MappedReflect.getBoolean(user, "TLRPC$User", "bot", false);
            } catch (Throwable ignored) {}
            return isBot ? ChatCategory.BOTS : ChatCategory.PRIVATE;
        }
        return LocalDialogCatalog.isBroadcastChannel(account, dialogId)
                ? ChatCategory.CHANNELS
                : ChatCategory.GROUPS;
    }

    public static final class Builder {
        private int maxMessagesPerChat = DEFAULT_PER_CHAT_LIMIT;
        private TimeRange timeRange = TimeRange.ALL;
        private UiTimeRangeSelection timeWindow;
        private ExportFormat format = ExportFormat.HTML_AND_JSON;
        private int chatCategoryMask = CATEGORY_ALL;
        private FilterMode filterMode = FilterMode.BY_CATEGORY;
        private final Map<Integer, Set<Long>> selectedDialogsByAccount = new LinkedHashMap<>();
        private boolean includeHidden = false;

        public Builder maxMessagesPerChat(int maxMessagesPerChat) {
            this.maxMessagesPerChat = Math.max(0, maxMessagesPerChat);
            return this;
        }

        public Builder timeRange(TimeRange timeRange) {
            this.timeRange = timeRange != null ? timeRange : TimeRange.ALL;
            this.timeWindow = this.timeRange.toSelection();
            return this;
        }

        public Builder timeWindow(UiTimeRangeSelection timeWindow) {
            this.timeWindow = timeWindow != null ? timeWindow : UiTimeRangeSelection.all();
            this.timeRange = matchLegacyTimeRange(this.timeWindow);
            return this;
        }

        private static TimeRange matchLegacyTimeRange(UiTimeRangeSelection w) {
            if (w == null || w.isAll()) return TimeRange.ALL;
            if (w.kind == UiTimeRangeSelection.Kind.RELATIVE && w.relativeUnit == DurationUnit.DAYS) {
                for (TimeRange tr : TimeRange.values()) {
                    if (tr.days == w.relativeAmount) return tr;
                }
            }
            return TimeRange.ALL;
        }

        public Builder format(ExportFormat format) {
            this.format = format;
            return this;
        }

        public Builder chatCategoryMask(int chatCategoryMask) {
            this.chatCategoryMask = chatCategoryMask & CATEGORY_ALL;
            return this;
        }

        public Builder filterMode(FilterMode filterMode) {
            this.filterMode = filterMode;
            return this;
        }

        public Builder specificDialogsForAccount(int accountIndex, Set<Long> dialogIds) {
            if (dialogIds == null || dialogIds.isEmpty()) {
                this.selectedDialogsByAccount.remove(accountIndex);
            } else {
                this.selectedDialogsByAccount.put(accountIndex, new LinkedHashSet<>(dialogIds));
            }
            return this;
        }

        public Builder includeHidden(boolean includeHidden) {
            this.includeHidden = includeHidden;
            return this;
        }

        public ChatExportOptions build() {
            return new ChatExportOptions(this);
        }
    }
}
