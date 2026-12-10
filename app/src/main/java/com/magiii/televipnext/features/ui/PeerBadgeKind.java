package com.magiii.televipnext.features.ui;

import com.magiii.televipnext.language.Keys;

/**
 * Standardized catalog of all supported peer badges organized into three semantic layers:
 * <ol>
 *   <li>{@link Layer#RELATIONSHIP} — direct relationship between the current user and the peer
 *       (Blocked, Shadow-ban, Own Role on owned groups/channels/bots, Close Friend, Mutual Contact).</li>
 *   <li>{@link Layer#INTRINSIC} — inherent peer identity (Deleted Account, Official Support, Bot,
 *       Chat Type) and Profile-only peer warnings/rules/capabilities.</li>
 *   <li>{@link Layer#SUPPLEMENTAL} — active group chat context (Group Member Role inside the
 *       currently open group) and Profile-only TeleVip local overlays (Filter Whitelist).</li>
 * </ol>
 * Standard avatar resolution follows one unified priority axis:
 * terminal/system identity (Deleted / Official Support) &gt; negative relationship (Blocked &gt;
 * Shadow-ban) &gt; positive relationship (Own Role, Close Friend &gt; Mutual) &gt; baseline nature
 * (Bot, Chat Type). Surface eligibility is modeled orthogonally via {@link Scope}.
 */
public enum PeerBadgeKind {
    // -------------------------------------------------------------------------
    // Layer 1: RELATIONSHIP (Current User <-> Peer, Avatar & Profile)
    // -------------------------------------------------------------------------
    BLOCKED(
            1 << 1, Layer.RELATIONSHIP, Scope.AVATAR_AND_PROFILE, 3, 0xFFE53935, Glyph.BLOCK,
            Keys.PeerBadgeBlocked, Keys.PeerBadgeBlockedShort),
    SHADOW_BANNED(
            1 << 0, Layer.RELATIONSHIP, Scope.AVATAR_AND_PROFILE, 4, 0xFF7C4DFF, Glyph.EYE_OFF,
            Keys.PeerBadgeShadowBanned, Keys.PeerBadgeShadowBannedShort),
    OWN_ROLE(
            1 << 9, Layer.RELATIONSHIP, Scope.AVATAR_AND_PROFILE, 5, 0xFFEAB308, Glyph.CROWN,
            Keys.PeerBadgeOwnRole, Keys.PeerBadgeOwnerShort),
    CLOSE_FRIEND(
            1 << 3, Layer.RELATIONSHIP, Scope.AVATAR_AND_PROFILE, 6, 0xFF22C55E, Glyph.HEART,
            Keys.PeerBadgeCloseFriend, Keys.PeerBadgeCloseFriendShort),
    MUTUAL_CONTACT(
            1 << 4, Layer.RELATIONSHIP, Scope.AVATAR_AND_PROFILE, 7, 0xFF2AABEE, Glyph.MUTUAL_ARROWS,
            Keys.PeerBadgeMutual, Keys.PeerBadgeMutualShort),

    // -------------------------------------------------------------------------
    // Layer 2: INTRINSIC — Core Peer Nature (Avatar & Profile)
    // -------------------------------------------------------------------------
    DELETED_ACCOUNT(
            1 << 17, Layer.INTRINSIC, Scope.AVATAR_AND_PROFILE, 1, 0xFF6B7280, Glyph.USER_OFF,
            Keys.PeerBadgeDeletedAccount, Keys.PeerBadgeDeletedAccountShort),
    OFFICIAL_SUPPORT(
            1 << 18, Layer.INTRINSIC, Scope.AVATAR_AND_PROFILE, 2, 0xFF0284C7, Glyph.SUPPORT,
            Keys.PeerBadgeOfficialSupport, Keys.PeerBadgeOfficialSupportShort),
    BOT(
            1 << 15, Layer.INTRINSIC, Scope.AVATAR_AND_PROFILE, 8, 0xFF6366F1, Glyph.BOT,
            Keys.PeerBadgeBot, Keys.PeerBadgeBotShort),
    CHAT_KIND(
            1 << 19, Layer.INTRINSIC, Scope.AVATAR_AND_PROFILE, 9, 0xFF0891B2, Glyph.CHANNEL,
            Keys.PeerBadgeChatKind, Keys.PeerBadgeChatKindChannelShort),

    // -------------------------------------------------------------------------
    // Layer 3: SUPPLEMENTAL (Active Group Chat Context & Profile-Only TeleVip)
    // -------------------------------------------------------------------------
    GROUP_MEMBER_ROLE(
            1 << 20, Layer.SUPPLEMENTAL, Scope.GROUP_CHAT_ONLY, 10, 0xFFEAB308, Glyph.CROWN,
            Keys.PeerBadgeGroupMemberRole, Keys.PeerBadgeOwnerShort),

    // -------------------------------------------------------------------------
    // Profile-Only Details (Warnings, rules, bot capabilities & TeleVip whitelist)
    // -------------------------------------------------------------------------
    BOT_READS_ALL(
            1 << 10, Layer.INTRINSIC, Scope.PROFILE_ONLY, 11, 0xFFF97316, Glyph.EYE,
            Keys.PeerBadgeBotReadsAll, Keys.PeerBadgeBotReadsAllShort),
    RESTRICTED_CONTENT(
            1 << 12, Layer.INTRINSIC, Scope.PROFILE_ONLY, 12, 0xFFDC2626, Glyph.ALERT,
            Keys.PeerBadgeRestricted, Keys.PeerBadgeRestrictedShort),
    FILTER_WHITELIST(
            1 << 14, Layer.SUPPLEMENTAL, Scope.PROFILE_ONLY, 13, 0xFF10B981, Glyph.CHECK_SHIELD,
            Keys.PeerBadgeFilterWhitelist, Keys.PeerBadgeFilterWhitelistShort),
    PAID_MESSAGES(
            1 << 2, Layer.INTRINSIC, Scope.PROFILE_ONLY, 14, 0xFFF59E0B, Glyph.STAR,
            Keys.PeerBadgePaidMessages, Keys.PeerBadgePaidMessagesShort),
    PREMIUM_REQUIRED(
            1 << 6, Layer.INTRINSIC, Scope.PROFILE_ONLY, 15, 0xFFA855F7, Glyph.LOCK,
            Keys.PeerBadgePremiumRequired, Keys.PeerBadgePremiumRequiredShort),
    PRIVATE_RESTRICTIONS(
            1 << 7, Layer.INTRINSIC, Scope.PROFILE_ONLY, 16, 0xFFEA580C, Glyph.SHIELD,
            Keys.PeerBadgePrivateRestrictions, Keys.PeerBadgeNoForwardDmShort),
    NO_FORWARDS(
            1 << 8, Layer.INTRINSIC, Scope.PROFILE_ONLY, 17, 0xFFEF4444, Glyph.LOCK,
            Keys.PeerBadgeNoForwards, Keys.PeerBadgeNoForwardsShort),
    SLOW_MODE(
            1 << 11, Layer.INTRINSIC, Scope.PROFILE_ONLY, 18, 0xFF06B6D4, Glyph.CLOCK,
            Keys.PeerBadgeSlowMode, Keys.PeerBadgeSlowModeShort),
    JOIN_REQUIRED(
            1 << 13, Layer.INTRINSIC, Scope.PROFILE_ONLY, 19, 0xFF3B82F6, Glyph.DOOR,
            Keys.PeerBadgeJoinRequired, Keys.PeerBadgeJoinRequiredShort),
    BOT_PROPERTIES(
            1 << 16, Layer.INTRINSIC, Scope.PROFILE_ONLY, 20, 0xFF0D9488, Glyph.BOLT,
            Keys.PeerBadgeBotProperties, Keys.PeerBadgeBotInlineShort);

    /** Semantic classification layer independent of rendering surface. */
    public enum Layer {
        /** Direct relationship between the current user and the target peer. */
        RELATIONSHIP,
        /** Inherent nature, warnings, capabilities, and rules of the target peer itself. */
        INTRINSIC,
        /** TeleVip local state and active group chat context overlays. */
        SUPPLEMENTAL
    }

    /** Surface eligibility orthogonal to semantic {@link Layer}. */
    public enum Scope {
        /** Standard avatars (chat list, contacts, search, members, header, forward) and Profile. */
        AVATAR_AND_PROFILE,
        /** Incoming group message sender avatars only (sender's role inside the open group). */
        GROUP_CHAT_ONLY,
        /** Unlimited Profile pill strip only (never avatars). */
        PROFILE_ONLY
    }

    public enum Glyph {
        MUTUAL_ARROWS,
        HEART,
        STAR,
        LOCK,
        BLOCK,
        EYE_OFF,
        EYE,
        CROWN,
        SHIELD,
        CHECK_SHIELD,
        CLOCK,
        ALERT,
        DOOR,
        MIC_OFF,
        BOT,
        BRIEFCASE,
        LOCATION_PIN,
        BOLT,
        USER_OFF,
        SUPPORT,
        CHANNEL,
        GROUP,
        FORUM,
        DIRECT_CHAT
    }

    public static final int ALL_MASK;
    static {
        int m = 0;
        for (PeerBadgeKind k : values()) {
            m |= k.bit;
        }
        ALL_MASK = m;
    }

    public final int bit;
    public final Layer layer;
    public final Scope scope;
    public final int priority;
    public final int color;
    public final Glyph glyph;
    public final String settingsTitleKey;
    public final String shortLabelKey;

    PeerBadgeKind(
            int bit,
            Layer layer,
            Scope scope,
            int priority,
            int color,
            Glyph glyph,
            String settingsTitleKey,
            String shortLabelKey) {
        this.bit = bit;
        this.layer = layer;
        this.scope = scope;
        this.priority = priority;
        this.color = color;
        this.glyph = glyph;
        this.settingsTitleKey = settingsTitleKey;
        this.shortLabelKey = shortLabelKey;
    }

    /** Whether this badge may render on standard list/contacts/header/search avatar corners. */
    public boolean isStandardAvatarEligible() {
        return scope == Scope.AVATAR_AND_PROFILE;
    }

    /** Whether this badge may render on incoming group message sender avatars. */
    public boolean isGroupMessageEligible() {
        return scope == Scope.GROUP_CHAT_ONLY;
    }

    /** Whether this badge may render on the Profile pill strip. */
    public boolean isProfileEligible() {
        return scope != Scope.GROUP_CHAT_ONLY;
    }

    /** Whether this badge is restricted to the Profile pill strip only. */
    public boolean isProfileOnly() {
        return scope == Scope.PROFILE_ONLY;
    }
}
