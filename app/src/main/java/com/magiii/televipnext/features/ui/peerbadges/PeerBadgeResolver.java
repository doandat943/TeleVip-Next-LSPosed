package com.magiii.televipnext.features.ui.peerbadges;

import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeKind.Glyph;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeKind.Layer;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig.Config;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java deterministic 3-layer badge resolver converting a normalized {@link PeerSnapshot} and
 * {@link Config} into prioritized {@link ResolvedBadge} entries.
 * <p>
 * Badges are collected through three independent semantic pipelines:
 * <ol>
 *   <li>{@link #collectRelationshipBadges} — direct relationship between current user and peer</li>
 *   <li>{@link #collectIntrinsicBadges} — inherent peer nature and Profile-only warnings/rules</li>
 *   <li>{@link #collectSupplementalBadges} — TeleVip local state &amp; open group chat context</li>
 * </ol>
 * Surface composition enforces clear, uncluttered boundaries:
 * <ul>
 *   <li>{@link AvatarContext#STANDARD} (Chat list, Contacts, Search, Members, Header, Forward) —
 *       shows peer nature &amp; user-peer relationship badges ({@code AVATAR_AND_PROFILE}).</li>
 *   <li>{@link AvatarContext#GROUP_MESSAGE} (Group chat history sender avatars) — shows ONLY the
 *       sender's role inside the open group ({@code GROUP_CHAT_ONLY}: Owner / Admin).</li>
 *   <li>{@link #resolveProfilePills} (Profile screen) — shows all profile-eligible pills across
 *       all layers, including Profile-only warnings, capabilities, and chat rules.</li>
 * </ul>
 */
public final class PeerBadgeResolver {

    public static final int ADMIN_ROLE_COLOR = 0xFF0EA5E9;
    /** Crisp emerald green for role-tinted Admin nature badges (avoids clashing with cyan/blue chats). */
    public static final int ADMIN_TINT_COLOR = 0xFF16A34A;
    public static final int BOT_BUSINESS_COLOR = 0xFF0EA5E9;
    public static final int BOT_NO_GROUPS_COLOR = 0xFF64748B;
    public static final int BOT_LOCATION_COLOR = 0xFFEA580C;
    public static final int BOT_INLINE_COLOR = 0xFF0D9488;
    public static final int BOT_FORUM_COLOR = 0xFF8B5CF6;

    public static final int CHAT_DIRECT_COLOR = 0xFF2563EB;
    public static final int CHAT_FORUM_COLOR = 0xFF8B5CF6;
    public static final int CHAT_GIGAGROUP_COLOR = 0xFF0EA5E9;
    public static final int CHAT_CHANNEL_COLOR = 0xFF0891B2;
    public static final int CHAT_GROUP_COLOR = 0xFF475569;

    public static final int GROUP_ROLE_NONE = 0;
    public static final int GROUP_ROLE_ADMIN = 1;
    public static final int GROUP_ROLE_OWNER = 2;

    /** Rendering context for avatar corner badges. */
    public enum AvatarContext {
        /** Chat list, contacts, subscribers, admins, search, forward sheet, and chat header. */
        STANDARD,
        /** Sender avatars beside incoming group message bubbles (strictly sender's role in this group). */
        GROUP_MESSAGE
    }

    /** Normalized local-cache metadata for a Telegram User/Bot or Group/Channel. */
    public static final class PeerSnapshot {
        public long dialogId;
        public long peerId;
        public boolean isChat;

        // TLRPC$User intrinsic & relationship flags
        public boolean mutualContact;
        public boolean closeFriend;
        public boolean bot;
        public boolean botChatHistory;
        public boolean botCanEdit;
        public boolean botNoChats;
        public boolean botBusiness;
        public boolean botInlineGeo;
        public boolean botInline;
        public boolean botForumView;
        public boolean deleted;
        public boolean support;
        public boolean contactRequirePremium;
        public boolean restricted;
        public boolean blocked;
        public long paidStars;

        // TLRPC$UserFull intrinsic DM flags
        public boolean noForwardsPeer;
        public boolean voiceForbidden;
        public boolean readDatesPrivate;

        // TLRPC$Chat intrinsic & relationship flags
        public boolean creator;
        public boolean admin;
        public boolean broadcast;
        public boolean megagroup;
        public boolean forum;
        public boolean gigagroup;
        public boolean monoforum;
        public boolean noForwards;
        public boolean slowmodeEnabled;
        public boolean joinToSend;
        public boolean joinRequest;

        // Active group chat context (sender's role inside the currently open group/supergroup)
        public int groupMemberRole;

        // TeleVip local supplemental flags
        public boolean shadowBanned;
        public boolean filterWhitelisted;
    }

    /** A resolved visual badge ready for Canvas avatar drawing or Profile pill rendering. */
    public static final class ResolvedBadge {
        public final PeerBadgeKind kind;
        public final Layer layer;
        public final int priority;
        public final int color;
        public final Glyph glyph;
        public final String labelKey;
        public final String dynamicLabel;

        public ResolvedBadge(
                PeerBadgeKind kind,
                int priority,
                int color,
                Glyph glyph,
                String labelKey,
                String dynamicLabel) {
            this.kind = kind;
            this.layer = kind != null ? kind.layer : Layer.INTRINSIC;
            this.priority = priority;
            this.color = color;
            this.glyph = glyph;
            this.labelKey = labelKey;
            this.dynamicLabel = dynamicLabel;
        }
    }

    public interface LabelProvider {
        String get(String key);
    }

    private PeerBadgeResolver() {}

    /**
     * Resolves all active badges across all three semantic layers for {@code snap} under {@code cfg},
     * ordered by ascending {@link ResolvedBadge#priority} value (highest visual priority first).
     */
    public static List<ResolvedBadge> resolveAll(Config cfg, PeerSnapshot snap) {
        if (cfg == null || snap == null || !cfg.enabled || cfg.badgesMask == 0) {
            return Collections.emptyList();
        }

        List<ResolvedBadge> out = new ArrayList<>(6);
        collectRelationshipBadges(cfg, snap, out);
        collectIntrinsicBadges(cfg, snap, out);
        collectSupplementalBadges(cfg, snap, out);

        if (out.size() > 1) {
            out.sort((a, b) -> Integer.compare(a.priority, b.priority));
        }
        return out;
    }

    /**
     * Resolves only the badges belonging to a single semantic {@link Layer}.
     */
    public static List<ResolvedBadge> resolveLayer(Config cfg, PeerSnapshot snap, Layer layer) {
        if (cfg == null || snap == null || layer == null || !cfg.enabled || cfg.badgesMask == 0) {
            return Collections.emptyList();
        }
        List<ResolvedBadge> out = new ArrayList<>(4);
        switch (layer) {
            case RELATIONSHIP:
                collectRelationshipBadges(cfg, snap, out);
                break;
            case INTRINSIC:
                collectIntrinsicBadges(cfg, snap, out);
                break;
            case SUPPLEMENTAL:
                collectSupplementalBadges(cfg, snap, out);
                break;
        }
        if (out.size() > 1) {
            out.sort((a, b) -> Integer.compare(a.priority, b.priority));
        }
        return out;
    }

    /**
     * Returns the single highest-priority badge for standard list/contacts/header avatars
     * (or {@code null} if none or avatar surface is disabled).
     */
    public static ResolvedBadge resolveAvatarBadge(Config cfg, PeerSnapshot snap) {
        return resolveAvatarBadge(cfg, snap, AvatarContext.STANDARD);
    }

    /**
     * Returns the single highest-priority badge permitted for {@code context}:
     * <ul>
     *   <li>{@link AvatarContext#STANDARD} — highest-priority {@code AVATAR_AND_PROFILE} badge.</li>
     *   <li>{@link AvatarContext#GROUP_MESSAGE} — strictly the sender's {@code GROUP_CHAT_ONLY}
     *       role inside the currently open group ({@code Owner} or {@code Admin}).</li>
     * </ul>
     */
    public static ResolvedBadge resolveAvatarBadge(Config cfg, PeerSnapshot snap, AvatarContext context) {
        if (cfg == null || snap == null || !cfg.enabled || !cfg.isSurfaceEnabled(PeerBadgesConfig.SURFACE_AVATAR)) {
            return null;
        }
        AvatarContext ctx = context != null ? context : AvatarContext.STANDARD;
        if (ctx == AvatarContext.GROUP_MESSAGE) {
            return resolveGroupMemberRoleBadge(cfg, snap);
        }
        List<ResolvedBadge> all = resolveAll(cfg, snap);
        ResolvedBadge top = null;
        for (int i = 0, n = all.size(); i < n; i++) {
            ResolvedBadge b = all.get(i);
            if (b.kind.isStandardAvatarEligible()) {
                top = b;
                break;
            }
        }
        if (top != null && top.kind == PeerBadgeKind.OWN_ROLE) {
            // Keep a single clean avatar dot that communicates BOTH peer nature (Channel/Group/Forum/Bot)
            // and your role (Gold = Owner, Emerald = Admin) when both toggles are enabled.
            for (int i = 0, n = all.size(); i < n; i++) {
                ResolvedBadge b = all.get(i);
                if (b.kind == PeerBadgeKind.CHAT_KIND || b.kind == PeerBadgeKind.BOT) {
                    int roleTintColor = (top.glyph == Glyph.CROWN)
                            ? PeerBadgeKind.OWN_ROLE.color
                            : ADMIN_TINT_COLOR;
                    return new ResolvedBadge(
                            top.kind,
                            top.priority,
                            roleTintColor,
                            b.glyph,
                            top.labelKey,
                            null);
                }
            }
        }
        return top;
    }

    /**
     * Fast path for group chat history: resolves strictly the sender's Owner / Admin role inside
     * the currently open group without touching unrelated peer metadata.
     */
    public static ResolvedBadge resolveGroupMemberRoleBadge(Config cfg, int groupMemberRole) {
        if (cfg == null || !cfg.enabled
                || !cfg.isSurfaceEnabled(PeerBadgesConfig.SURFACE_AVATAR)
                || !cfg.isBadgeEnabled(PeerBadgeKind.GROUP_MEMBER_ROLE)) {
            return null;
        }
        if (groupMemberRole == GROUP_ROLE_OWNER) {
            return new ResolvedBadge(
                    PeerBadgeKind.GROUP_MEMBER_ROLE,
                    PeerBadgeKind.GROUP_MEMBER_ROLE.priority * 10,
                    PeerBadgeKind.GROUP_MEMBER_ROLE.color,
                    Glyph.CROWN,
                    Keys.PeerBadgeOwnerShort,
                    null);
        }
        if (groupMemberRole == GROUP_ROLE_ADMIN) {
            return new ResolvedBadge(
                    PeerBadgeKind.GROUP_MEMBER_ROLE,
                    PeerBadgeKind.GROUP_MEMBER_ROLE.priority * 10 + 1,
                    ADMIN_ROLE_COLOR,
                    Glyph.SHIELD,
                    Keys.PeerBadgeAdminShort,
                    null);
        }
        return null;
    }

    private static ResolvedBadge resolveGroupMemberRoleBadge(Config cfg, PeerSnapshot snap) {
        if (snap == null || snap.isChat) return null;
        return resolveGroupMemberRoleBadge(cfg, snap.groupMemberRole);
    }

    /**
     * Returns all profile-eligible badges (unlimited) ordered by priority for the Profile pill strip,
     * or an empty list if the profile surface is disabled.
     */
    public static List<ResolvedBadge> resolveProfilePills(Config cfg, PeerSnapshot snap) {
        if (cfg == null || !cfg.enabled || !cfg.isSurfaceEnabled(PeerBadgesConfig.SURFACE_PROFILE)) {
            return Collections.emptyList();
        }
        List<ResolvedBadge> all = resolveAll(cfg, snap);
        if (all.isEmpty()) return all;
        List<ResolvedBadge> filtered = null;
        for (int i = 0, n = all.size(); i < n; i++) {
            ResolvedBadge b = all.get(i);
            if (!b.kind.isProfileEligible()) {
                if (filtered == null) {
                    filtered = new ArrayList<>(n - 1);
                    for (int j = 0; j < i; j++) filtered.add(all.get(j));
                }
            } else if (filtered != null) {
                filtered.add(b);
            }
        }
        return filtered != null ? filtered : all;
    }

    /** Formats the display text for a {@link ResolvedBadge} using the given translator. */
    public static String resolveDisplayLabel(ResolvedBadge badge, LabelProvider labels) {
        if (badge == null) return "";
        if (badge.dynamicLabel != null && !badge.dynamicLabel.isEmpty()) {
            if (badge.kind == PeerBadgeKind.PAID_MESSAGES) {
                return formatPaidMessagesLabel(badge.dynamicLabel, labels);
            }
            return badge.dynamicLabel;
        }
        if (labels != null && badge.labelKey != null) {
            String t = labels.get(badge.labelKey);
            if (t != null && !t.isEmpty()) return t;
        }
        return "";
    }

    /** Formats a Stars count (e.g. {@code "9.7K"}) as a localized per-message label (e.g. {@code "9.7K/msg"}). */
    public static String formatPaidMessagesLabel(String formattedStars, LabelProvider labels) {
        if (formattedStars == null || formattedStars.isEmpty()) return "";
        if (labels != null) {
            String tpl = labels.get(Keys.PeerBadgePaidMessagesPerMsg);
            if (tpl != null && !tpl.isEmpty() && !Keys.PeerBadgePaidMessagesPerMsg.equals(tpl)) {
                try {
                    if (tpl.contains("%")) {
                        return String.format(java.util.Locale.ROOT, tpl, formattedStars);
                    }
                    return formattedStars + " " + tpl;
                } catch (RuntimeException ignored) {
                    return formattedStars;
                }
            }
        }
        return formattedStars;
    }

    // -------------------------------------------------------------------------
    // Layer 1: RELATIONSHIP (Current User <-> Peer)
    // -------------------------------------------------------------------------

    private static void collectRelationshipBadges(Config cfg, PeerSnapshot s, List<ResolvedBadge> out) {
        if (s.shadowBanned && cfg.isBadgeEnabled(PeerBadgeKind.SHADOW_BANNED)) {
            add(out, PeerBadgeKind.SHADOW_BANNED);
        }
        if (!s.isChat) {
            boolean normalHuman = !s.bot && !s.deleted && !s.support;

            if (s.blocked && cfg.isBadgeEnabled(PeerBadgeKind.BLOCKED)) {
                add(out, PeerBadgeKind.BLOCKED);
            }
            if (s.bot && s.botCanEdit && cfg.isBadgeEnabled(PeerBadgeKind.OWN_ROLE)) {
                out.add(new ResolvedBadge(
                        PeerBadgeKind.OWN_ROLE,
                        PeerBadgeKind.OWN_ROLE.priority * 10,
                        PeerBadgeKind.OWN_ROLE.color,
                        Glyph.CROWN,
                        Keys.PeerBadgeOwnerShort,
                        null));
            }
            if (normalHuman && s.closeFriend && cfg.isBadgeEnabled(PeerBadgeKind.CLOSE_FRIEND)) {
                add(out, PeerBadgeKind.CLOSE_FRIEND);
            }
            if (normalHuman && s.mutualContact && cfg.isBadgeEnabled(PeerBadgeKind.MUTUAL_CONTACT)) {
                add(out, PeerBadgeKind.MUTUAL_CONTACT);
            }
        } else {
            if (cfg.isBadgeEnabled(PeerBadgeKind.OWN_ROLE)) {
                if (s.creator) {
                    out.add(new ResolvedBadge(
                            PeerBadgeKind.OWN_ROLE,
                            PeerBadgeKind.OWN_ROLE.priority * 10,
                            PeerBadgeKind.OWN_ROLE.color,
                            Glyph.CROWN,
                            Keys.PeerBadgeOwnerShort,
                            null));
                } else if (s.admin) {
                    out.add(new ResolvedBadge(
                            PeerBadgeKind.OWN_ROLE,
                            PeerBadgeKind.OWN_ROLE.priority * 10 + 1,
                            ADMIN_ROLE_COLOR,
                            Glyph.SHIELD,
                            Keys.PeerBadgeAdminShort,
                            null));
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Layer 2: INTRINSIC (Peer nature + Profile-only warnings, rules & capabilities)
    // -------------------------------------------------------------------------

    private static void collectIntrinsicBadges(Config cfg, PeerSnapshot s, List<ResolvedBadge> out) {
        if (s.restricted && cfg.isBadgeEnabled(PeerBadgeKind.RESTRICTED_CONTENT)) {
            add(out, PeerBadgeKind.RESTRICTED_CONTENT);
        }
        if (s.paidStars > 0L && cfg.isBadgeEnabled(PeerBadgeKind.PAID_MESSAGES)) {
            out.add(new ResolvedBadge(
                    PeerBadgeKind.PAID_MESSAGES,
                    PeerBadgeKind.PAID_MESSAGES.priority * 10,
                    PeerBadgeKind.PAID_MESSAGES.color,
                    PeerBadgeKind.PAID_MESSAGES.glyph,
                    PeerBadgeKind.PAID_MESSAGES.shortLabelKey,
                    formatStars(s.paidStars)));
        }

        if (!s.isChat) {
            boolean normalHuman = !s.bot && !s.deleted && !s.support;

            if (s.deleted && cfg.isBadgeEnabled(PeerBadgeKind.DELETED_ACCOUNT)) {
                add(out, PeerBadgeKind.DELETED_ACCOUNT);
            }
            if (s.support && cfg.isBadgeEnabled(PeerBadgeKind.OFFICIAL_SUPPORT)) {
                add(out, PeerBadgeKind.OFFICIAL_SUPPORT);
            }
            if (s.bot) {
                if (s.botChatHistory && cfg.isBadgeEnabled(PeerBadgeKind.BOT_READS_ALL)) {
                    add(out, PeerBadgeKind.BOT_READS_ALL);
                }
                if (cfg.isBadgeEnabled(PeerBadgeKind.BOT)) {
                    add(out, PeerBadgeKind.BOT);
                }
                if (cfg.isBadgeEnabled(PeerBadgeKind.BOT_PROPERTIES)) {
                    int baseP = PeerBadgeKind.BOT_PROPERTIES.priority * 10;
                    if (s.botBusiness) {
                        out.add(new ResolvedBadge(
                                PeerBadgeKind.BOT_PROPERTIES,
                                baseP,
                                BOT_BUSINESS_COLOR,
                                Glyph.BRIEFCASE,
                                Keys.PeerBadgeBotBusinessShort,
                                null));
                    }
                    if (s.botNoChats) {
                        out.add(new ResolvedBadge(
                                PeerBadgeKind.BOT_PROPERTIES,
                                baseP + 1,
                                BOT_NO_GROUPS_COLOR,
                                Glyph.BLOCK,
                                Keys.PeerBadgeBotNoGroupsShort,
                                null));
                    }
                    if (s.botInlineGeo) {
                        out.add(new ResolvedBadge(
                                PeerBadgeKind.BOT_PROPERTIES,
                                baseP + 2,
                                BOT_LOCATION_COLOR,
                                Glyph.LOCATION_PIN,
                                Keys.PeerBadgeBotLocationShort,
                                null));
                    }
                    if (s.botInline) {
                        out.add(new ResolvedBadge(
                                PeerBadgeKind.BOT_PROPERTIES,
                                baseP + 3,
                                BOT_INLINE_COLOR,
                                Glyph.BOLT,
                                Keys.PeerBadgeBotInlineShort,
                                null));
                    }
                    if (s.botForumView) {
                        out.add(new ResolvedBadge(
                                PeerBadgeKind.BOT_PROPERTIES,
                                baseP + 4,
                                BOT_FORUM_COLOR,
                                Glyph.FORUM,
                                Keys.PeerBadgeBotForumShort,
                                null));
                    }
                }
            }
            if (normalHuman && s.contactRequirePremium && cfg.isBadgeEnabled(PeerBadgeKind.PREMIUM_REQUIRED)) {
                add(out, PeerBadgeKind.PREMIUM_REQUIRED);
            }
            if (normalHuman && cfg.isBadgeEnabled(PeerBadgeKind.PRIVATE_RESTRICTIONS)) {
                int baseP = PeerBadgeKind.PRIVATE_RESTRICTIONS.priority * 10;
                if (s.noForwardsPeer) {
                    out.add(new ResolvedBadge(
                            PeerBadgeKind.PRIVATE_RESTRICTIONS,
                            baseP,
                            PeerBadgeKind.PRIVATE_RESTRICTIONS.color,
                            Glyph.LOCK,
                            Keys.PeerBadgeNoForwardDmShort,
                            null));
                }
                if (s.voiceForbidden) {
                    out.add(new ResolvedBadge(
                            PeerBadgeKind.PRIVATE_RESTRICTIONS,
                            baseP + 1,
                            PeerBadgeKind.PRIVATE_RESTRICTIONS.color,
                            Glyph.MIC_OFF,
                            Keys.PeerBadgeNoVoiceShort,
                            null));
                }
                if (s.readDatesPrivate) {
                    out.add(new ResolvedBadge(
                            PeerBadgeKind.PRIVATE_RESTRICTIONS,
                            baseP + 2,
                            PeerBadgeKind.PRIVATE_RESTRICTIONS.color,
                            Glyph.EYE_OFF,
                            Keys.PeerBadgePrivateReadShort,
                            null));
                }
            }
        } else {
            if (cfg.isBadgeEnabled(PeerBadgeKind.CHAT_KIND)) {
                addChatKindBadge(s, out);
            }
            if (s.noForwards && cfg.isBadgeEnabled(PeerBadgeKind.NO_FORWARDS)) {
                add(out, PeerBadgeKind.NO_FORWARDS);
            }
            if (s.slowmodeEnabled && cfg.isBadgeEnabled(PeerBadgeKind.SLOW_MODE)) {
                add(out, PeerBadgeKind.SLOW_MODE);
            }
            if ((s.joinToSend || s.joinRequest) && cfg.isBadgeEnabled(PeerBadgeKind.JOIN_REQUIRED)) {
                add(out, PeerBadgeKind.JOIN_REQUIRED);
            }
        }
    }

    private static void addChatKindBadge(PeerSnapshot s, List<ResolvedBadge> out) {
        int p = PeerBadgeKind.CHAT_KIND.priority * 10;
        if (s.monoforum) {
            out.add(new ResolvedBadge(
                    PeerBadgeKind.CHAT_KIND, p, CHAT_DIRECT_COLOR,
                    Glyph.DIRECT_CHAT, Keys.PeerBadgeChatKindDirectShort, null));
        } else if (s.forum) {
            out.add(new ResolvedBadge(
                    PeerBadgeKind.CHAT_KIND, p, CHAT_FORUM_COLOR,
                    Glyph.FORUM, Keys.PeerBadgeChatKindForumShort, null));
        } else if (s.gigagroup) {
            out.add(new ResolvedBadge(
                    PeerBadgeKind.CHAT_KIND, p, CHAT_GIGAGROUP_COLOR,
                    Glyph.GROUP, Keys.PeerBadgeChatKindGigagroupShort, null));
        } else if (s.broadcast) {
            out.add(new ResolvedBadge(
                    PeerBadgeKind.CHAT_KIND, p, CHAT_CHANNEL_COLOR,
                    Glyph.CHANNEL, Keys.PeerBadgeChatKindChannelShort, null));
        } else {
            out.add(new ResolvedBadge(
                    PeerBadgeKind.CHAT_KIND, p, CHAT_GROUP_COLOR,
                    Glyph.GROUP, Keys.PeerBadgeChatKindGroupShort, null));
        }
    }

    // -------------------------------------------------------------------------
    // Layer 3: SUPPLEMENTAL (TeleVip local state & open group context)
    // -------------------------------------------------------------------------

    private static void collectSupplementalBadges(Config cfg, PeerSnapshot s, List<ResolvedBadge> out) {
        if (!s.isChat && s.groupMemberRole != GROUP_ROLE_NONE
                && cfg.isBadgeEnabled(PeerBadgeKind.GROUP_MEMBER_ROLE)) {
            if (s.groupMemberRole == GROUP_ROLE_OWNER) {
                out.add(new ResolvedBadge(
                        PeerBadgeKind.GROUP_MEMBER_ROLE,
                        PeerBadgeKind.GROUP_MEMBER_ROLE.priority * 10,
                        PeerBadgeKind.GROUP_MEMBER_ROLE.color,
                        Glyph.CROWN,
                        Keys.PeerBadgeOwnerShort,
                        null));
            } else if (s.groupMemberRole == GROUP_ROLE_ADMIN) {
                out.add(new ResolvedBadge(
                        PeerBadgeKind.GROUP_MEMBER_ROLE,
                        PeerBadgeKind.GROUP_MEMBER_ROLE.priority * 10 + 1,
                        ADMIN_ROLE_COLOR,
                        Glyph.SHIELD,
                        Keys.PeerBadgeAdminShort,
                        null));
            }
        }
        if (s.filterWhitelisted && cfg.isBadgeEnabled(PeerBadgeKind.FILTER_WHITELIST)) {
            add(out, PeerBadgeKind.FILTER_WHITELIST);
        }
    }

    private static void add(List<ResolvedBadge> out, PeerBadgeKind kind) {
        out.add(new ResolvedBadge(kind, kind.priority * 10, kind.color, kind.glyph, kind.shortLabelKey, null));
    }

    public static String formatStars(long stars) {
        if (stars >= 1000L) {
            long k = stars / 1000L;
            long rem = (stars % 1000L) / 100L;
            return rem > 0L ? (k + "." + rem + "K") : (k + "K");
        }
        return String.valueOf(stars);
    }
}
