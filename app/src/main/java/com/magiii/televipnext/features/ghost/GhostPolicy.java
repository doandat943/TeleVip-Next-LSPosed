package com.magiii.televipnext.features.ghost;

/**
 * Unified, pure-Java decision engine for every Ghost Mode capability.
 * <p>
 * Consulted by all Ghost Mode subsystems ({@link GhostMode}, {@link HideSeen}, {@link LocalReadWatermark},
 * {@link GhostChatMenu}, {@link GhostQuickToggle}) so Master Pause, global scopes, preset overrides,
 * and granular per-capability overrides stay 100% consistent.
 */
public final class GhostPolicy {

    public enum Capability {
        READ_RECEIPT,
        TYPING_TEXT,
        TYPING_RECORDING,
        TYPING_MEDIA,
        STORY_VIEW,
        MARK_READ_AFTER_SEND,
        MARK_READ_ON_REACTION
    }

    public enum ChatScope {
        PRIVATE,
        GROUP,
        CHANNEL,
        GROUP_OR_CHANNEL,
        SECRET,
        UNKNOWN
    }

    private GhostPolicy() {}

    /**
     * Convenience pure overload accepting a preset override mode without custom masks.
     */
    public static boolean shouldHide(
            GhostConfig.Snapshot cfg,
            int chatOverride,
            ChatScope scope,
            Capability capability) {
        GhostConfig.OverrideEntry entry = (chatOverride == GhostConfig.OVERRIDE_FORCE_GHOST
                || chatOverride == GhostConfig.OVERRIDE_ALWAYS_VISIBLE)
                ? new GhostConfig.OverrideEntry(1L, chatOverride, "")
                : null;
        return shouldHide(cfg, entry, scope, capability);
    }

    /**
     * Full pure policy evaluation supporting Master Pause, global scope toggles,
     * preset overrides (Always Ghost / Always Visible), and granular per-capability custom masks.
     */
    public static boolean shouldHide(
            GhostConfig.Snapshot cfg,
            GhostConfig.OverrideEntry override,
            ChatScope scope,
            Capability capability) {
        if (cfg == null || cfg.masterPaused || capability == null) return false;
        int mode = override != null ? override.mode : GhostConfig.OVERRIDE_DEFAULT;
        if (mode == GhostConfig.OVERRIDE_ALWAYS_VISIBLE) {
            return false;
        }
        if (mode == GhostConfig.OVERRIDE_FORCE_GHOST) {
            if (capability == Capability.MARK_READ_AFTER_SEND) {
                return cfg.markReadAfterSend;
            }
            if (capability == Capability.MARK_READ_ON_REACTION) {
                return cfg.markReadOnReaction;
            }
            return true;
        }
        if (mode == GhostConfig.OVERRIDE_CUSTOM && override != null) {
            if (capability == Capability.MARK_READ_AFTER_SEND) {
                return cfg.markReadAfterSend
                        && shouldHide(cfg, override, scope, Capability.READ_RECEIPT);
            }
            if (capability == Capability.MARK_READ_ON_REACTION) {
                return cfg.markReadOnReaction
                        && shouldHide(cfg, override, scope, Capability.READ_RECEIPT);
            }
            int bit = capabilityBit(capability);
            if (bit != 0) {
                if ((override.hideMask & bit) != 0) return true;
                if ((override.showMask & bit) != 0) return false;
            }
        }
        switch (capability) {
            case READ_RECEIPT:
                return shouldHideReadByScope(cfg, scope);
            case TYPING_TEXT:
                return cfg.hideTypingText;
            case TYPING_RECORDING:
                return cfg.hideTypingRecording;
            case TYPING_MEDIA:
                return cfg.hideTypingMedia;
            case STORY_VIEW:
                return cfg.hideStoryView;
            case MARK_READ_AFTER_SEND:
                return cfg.markReadAfterSend && shouldHideReadByScope(cfg, scope);
            case MARK_READ_ON_REACTION:
                return cfg.markReadOnReaction && shouldHideReadByScope(cfg, scope);
            default:
                return false;
        }
    }

    static int capabilityBit(Capability cap) {
        if (cap == null) return 0;
        switch (cap) {
            case READ_RECEIPT: return GhostConfig.CAP_READ;
            case TYPING_TEXT: return GhostConfig.CAP_TYPING_TEXT;
            case TYPING_RECORDING: return GhostConfig.CAP_TYPING_RECORDING;
            case TYPING_MEDIA: return GhostConfig.CAP_TYPING_MEDIA;
            case STORY_VIEW: return GhostConfig.CAP_STORY;
            default: return 0;
        }
    }

    private static boolean shouldHideReadByScope(GhostConfig.Snapshot cfg, ChatScope scope) {
        if (scope == null) scope = ChatScope.UNKNOWN;
        switch (scope) {
            case PRIVATE:
            case SECRET:
                return cfg.hideSeenPrivate;
            case GROUP:
                return cfg.hideSeenGroups;
            case CHANNEL:
                return cfg.hideSeenChannels;
            case GROUP_OR_CHANNEL:
                return cfg.hideSeenGroups || cfg.hideSeenChannels;
            case UNKNOWN:
            default:
                return cfg.hideSeenPrivate || cfg.hideSeenGroups || cfg.hideSeenChannels;
        }
    }

    public static boolean shouldHide(int account, long dialogId, Capability capability) {
        GhostConfig.Snapshot cfg = GhostConfig.loadSnapshot();
        if (cfg.masterPaused) return false;
        GhostConfig.OverrideEntry override = GhostConfig.getOverrideEntry(dialogId);
        ChatScope scope = GhostPeerResolver.resolveChatScope(account, dialogId);
        return shouldHide(cfg, override, scope, capability);
    }

    public static boolean shouldHideWithScope(
            int account, long dialogId, ChatScope knownScope, Capability capability) {
        GhostConfig.Snapshot cfg = GhostConfig.loadSnapshot();
        if (cfg.masterPaused) return false;
        GhostConfig.OverrideEntry override = GhostConfig.getOverrideEntry(dialogId);
        ChatScope scope = dialogId != 0L
                ? GhostPeerResolver.resolveChatScope(account, dialogId, knownScope)
                : (knownScope != null ? knownScope : ChatScope.UNKNOWN);
        return shouldHide(cfg, override, scope, capability);
    }

    public static boolean shouldHideRead(int account, long dialogId) {
        return shouldHide(account, dialogId, Capability.READ_RECEIPT);
    }

    /**
     * Returns {@code true} if at least one Ghost Mode protection (read, typing text, or typing media)
     * is currently active for {@code dialogId}. Used for the chat header indicator badge.
     */
    public static boolean isChatEffectivelyHidden(int account, long dialogId) {
        GhostConfig.Snapshot cfg = GhostConfig.loadSnapshot();
        if (cfg.masterPaused) return false;
        GhostConfig.OverrideEntry override = GhostConfig.getOverrideEntry(dialogId);
        ChatScope scope = GhostPeerResolver.resolveChatScope(account, dialogId);
        return shouldHide(cfg, override, scope, Capability.READ_RECEIPT)
                || shouldHide(cfg, override, scope, Capability.TYPING_TEXT)
                || shouldHide(cfg, override, scope, Capability.TYPING_RECORDING)
                || shouldHide(cfg, override, scope, Capability.TYPING_MEDIA);
    }

    public static boolean shouldHideOnline() {
        return GhostConfig.isHideOnlineEnabled();
    }

    public static boolean shouldHideOnlineStatus() {
        return GhostConfig.isHideOnlineStatusEnabled();
    }

    public static boolean shouldHideOnlineAfterAction() {
        return GhostConfig.isHideOnlineAfterActionEnabled();
    }

    public static boolean shouldHideOnlineReadBadges() {
        return GhostConfig.isHideOnlineReadBadgesEnabled();
    }

    public static boolean shouldHideOnlineSavedMessages() {
        return GhostConfig.isHideOnlineSavedMessagesEnabled();
    }

    public static boolean isAnyWatermarkPotentiallyActive() {
        return isHideReadPotentiallyActive()
                || shouldHideOnlineReadBadges()
                || shouldHideOnlineSavedMessages();
    }

    /**
     * Returns {@code true} if Ghost Mode is unpaused AND at least one global toggle or
     * force-hide per-chat rule is enabled.
     */
    public static boolean isAnyGhostActive() {
        if (GhostConfig.isMasterPaused()) return false;
        return GhostConfig.isAnyGlobalActiveFast() || GhostConfig.hasAnyForceGhostFast();
    }

    public static boolean isAnyGhostActiveFast() {
        return isAnyGhostActive();
    }

    /**
     * Returns {@code true} if the user has configured any Ghost setting or per-chat exception
     * (regardless of Master Pause), so quick-toggle & chat-menu controls remain reachable to unpause.
     */
    public static boolean isAnyGhostConfigured() {
        return GhostConfig.isAnyGlobalActiveFast() || GhostConfig.getTotalOverrideCountFast() > 0;
    }

    /**
     * Returns {@code true} if read hiding can apply to at least one dialog right now.
     */
    public static boolean isHideReadPotentiallyActive() {
        GhostConfig.Snapshot cfg = GhostConfig.loadSnapshot();
        if (cfg.masterPaused) return false;
        return cfg.isAnyHideSeenEnabled() || GhostConfig.hasAnyForceGhost();
    }

    public static boolean shouldShowChatMenuControls(long dialogId) {
        return isAnyGhostConfigured() || GhostConfig.getChatOverride(dialogId) != GhostConfig.OVERRIDE_DEFAULT;
    }
}
