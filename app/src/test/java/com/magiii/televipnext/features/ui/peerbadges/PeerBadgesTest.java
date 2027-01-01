package com.magiii.televipnext.features.ui.peerbadges;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeKind.Glyph;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeKind.Layer;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeResolver.AvatarContext;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeResolver.PeerSnapshot;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeResolver.ResolvedBadge;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig.Config;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PeerBadgesTest {

    private static Config allEnabled() {
        return new Config(true, PeerBadgeKind.ALL_MASK, PeerBadgesConfig.SURFACE_ALL);
    }

    // -------------------------------------------------------------------------
    // PeerBadgeResolver tests (Users, Groups/Channels/Bots, TeleVip state)
    // -------------------------------------------------------------------------

    @Test
    public void ownAccountUserReceivesBadgesNormallyWithoutSelfSuppression() {
        PeerSnapshot own = new PeerSnapshot();
        own.mutualContact = true;
        own.paidStars = 15L;
        own.contactRequirePremium = true;
        List<ResolvedBadge> pills = PeerBadgeResolver.resolveProfilePills(allEnabled(), own);
        assertEquals(3, pills.size());
        assertEquals(PeerBadgeKind.MUTUAL_CONTACT, pills.get(0).kind);
        assertEquals(PeerBadgeKind.PAID_MESSAGES, pills.get(1).kind);
        assertEquals(PeerBadgeKind.PREMIUM_REQUIRED, pills.get(2).kind);
        assertEquals(PeerBadgeKind.MUTUAL_CONTACT,
                PeerBadgeResolver.resolveAvatarBadge(allEnabled(), own).kind);
    }

    @Test
    public void mutualContactOnlyAndNonHumanIntrinsicBadges() {
        Config cfg = allEnabled();

        PeerSnapshot mutual = new PeerSnapshot();
        mutual.mutualContact = true;
        List<ResolvedBadge> rMutual = PeerBadgeResolver.resolveAll(cfg, mutual);
        assertEquals(1, rMutual.size());
        assertEquals(PeerBadgeKind.MUTUAL_CONTACT, rMutual.get(0).kind);
        assertEquals(Glyph.MUTUAL_ARROWS, rMutual.get(0).glyph);

        // Non-mutual contacts emit no contact badge (ONE_WAY_CONTACT removed)
        PeerSnapshot nonMutual = new PeerSnapshot();
        assertTrue(PeerBadgeResolver.resolveAll(cfg, nonMutual).isEmpty());

        // Bots never get human contact badges — they get the general BOT badge instead
        PeerSnapshot bot = new PeerSnapshot();
        bot.mutualContact = true;
        bot.closeFriend = true;
        bot.bot = true;
        List<ResolvedBadge> rPlainBot = PeerBadgeResolver.resolveAll(cfg, bot);
        assertEquals(1, rPlainBot.size());
        assertEquals(PeerBadgeKind.BOT, rPlainBot.get(0).kind);
        assertEquals(Glyph.BOT, rPlainBot.get(0).glyph);

        // Deleted / support accounts suppress human contact badges and emit their own intrinsic badges
        PeerSnapshot deleted = new PeerSnapshot();
        deleted.mutualContact = true;
        deleted.deleted = true;
        List<ResolvedBadge> rDel = PeerBadgeResolver.resolveAll(cfg, deleted);
        assertEquals(1, rDel.size());
        assertEquals(PeerBadgeKind.DELETED_ACCOUNT, rDel.get(0).kind);
        assertEquals(Glyph.USER_OFF, rDel.get(0).glyph);
        assertEquals(Layer.INTRINSIC, rDel.get(0).layer);

        PeerSnapshot support = new PeerSnapshot();
        support.mutualContact = true;
        support.support = true;
        List<ResolvedBadge> rSup = PeerBadgeResolver.resolveAll(cfg, support);
        assertEquals(1, rSup.size());
        assertEquals(PeerBadgeKind.OFFICIAL_SUPPORT, rSup.get(0).kind);
        assertEquals(Glyph.SUPPORT, rSup.get(0).glyph);
        assertEquals(Layer.INTRINSIC, rSup.get(0).layer);

        // Bot with bot_chat_history: avatar still shows clean BOT identity, Profile shows BOT + BOT_READS_ALL
        bot.botChatHistory = true;
        assertEquals(PeerBadgeKind.BOT, PeerBadgeResolver.resolveAvatarBadge(cfg, bot).kind);
        List<ResolvedBadge> botPills = PeerBadgeResolver.resolveProfilePills(cfg, bot);
        assertEquals(2, botPills.size());
        assertEquals(PeerBadgeKind.BOT, botPills.get(0).kind);
        assertEquals(PeerBadgeKind.BOT_READS_ALL, botPills.get(1).kind);
    }

    @Test
    public void avatarPicksSingleIdentityBadgeWhileProfileShowsUnlimitedPills() {
        Config cfg = allEnabled();
        PeerSnapshot rich = new PeerSnapshot();
        rich.shadowBanned = true;
        rich.blocked = true;
        rich.paidStars = 50L;
        rich.closeFriend = true;
        rich.mutualContact = true;
        rich.contactRequirePremium = true;
        rich.noForwardsPeer = true;
        rich.voiceForbidden = true;
        rich.readDatesPrivate = true;

        ResolvedBadge avatar = PeerBadgeResolver.resolveAvatarBadge(cfg, rich);
        assertNotNull(avatar);
        assertEquals("Blocked beats Shadow-ban on avatar corner",
                PeerBadgeKind.BLOCKED, avatar.kind);

        // Profile displays ALL active pills without any 3-pill cap: Relationship/Identity first, then Profile-only details
        List<ResolvedBadge> pills = PeerBadgeResolver.resolveProfilePills(cfg, rich);
        assertEquals(9, pills.size());
        assertEquals(PeerBadgeKind.BLOCKED, pills.get(0).kind);
        assertEquals(PeerBadgeKind.SHADOW_BANNED, pills.get(1).kind);
        assertEquals(PeerBadgeKind.CLOSE_FRIEND, pills.get(2).kind);
        assertEquals(Glyph.HEART, pills.get(2).glyph);
        assertEquals(PeerBadgeKind.MUTUAL_CONTACT, pills.get(3).kind);
        assertEquals(PeerBadgeKind.PAID_MESSAGES, pills.get(4).kind);
        assertEquals(Glyph.STAR, pills.get(4).glyph);
        assertEquals("50", PeerBadgeResolver.resolveDisplayLabel(pills.get(4), k -> k));
        assertEquals(PeerBadgeKind.PREMIUM_REQUIRED, pills.get(5).kind);
        assertEquals(Keys.PeerBadgeNoForwardDmShort, pills.get(6).labelKey);
        assertEquals(Keys.PeerBadgeNoVoiceShort, pills.get(7).labelKey);
        assertEquals(Keys.PeerBadgePrivateReadShort, pills.get(8).labelKey);
    }

    @Test
    public void priorityHierarchyMatchesFinalizedUserBotAndChatRules() {
        Config cfg = allEnabled();

        // Every PeerBadgeKind must have a unique priority (no accidental collisions)
        java.util.Set<Integer> seenPriorities = new java.util.HashSet<>();
        for (PeerBadgeKind k : PeerBadgeKind.values()) {
            assertTrue("Duplicate priority for " + k, seenPriorities.add(k.priority));
        }

        // User: Deleted / Official Support > Blocked > Shadow-ban > Close Friend > Mutual
        PeerSnapshot deletedBlocked = new PeerSnapshot();
        deletedBlocked.deleted = true;
        deletedBlocked.blocked = true;
        deletedBlocked.shadowBanned = true;
        assertEquals(PeerBadgeKind.DELETED_ACCOUNT,
                PeerBadgeResolver.resolveAvatarBadge(cfg, deletedBlocked).kind);
        List<ResolvedBadge> delPills = PeerBadgeResolver.resolveProfilePills(cfg, deletedBlocked);
        assertEquals(3, delPills.size());
        assertEquals(PeerBadgeKind.DELETED_ACCOUNT, delPills.get(0).kind);
        assertEquals(PeerBadgeKind.BLOCKED, delPills.get(1).kind);
        assertEquals(PeerBadgeKind.SHADOW_BANNED, delPills.get(2).kind);

        PeerSnapshot supportBlocked = new PeerSnapshot();
        supportBlocked.support = true;
        supportBlocked.blocked = true;
        supportBlocked.shadowBanned = true;
        assertEquals(PeerBadgeKind.OFFICIAL_SUPPORT,
                PeerBadgeResolver.resolveAvatarBadge(cfg, supportBlocked).kind);

        PeerSnapshot human = new PeerSnapshot();
        human.blocked = true;
        human.shadowBanned = true;
        human.closeFriend = true;
        human.mutualContact = true;
        assertEquals(PeerBadgeKind.BLOCKED, PeerBadgeResolver.resolveAvatarBadge(cfg, human).kind);
        int mask = PeerBadgeKind.ALL_MASK & ~PeerBadgeKind.BLOCKED.bit;
        assertEquals(PeerBadgeKind.SHADOW_BANNED,
                PeerBadgeResolver.resolveAvatarBadge(new Config(true, mask, PeerBadgesConfig.SURFACE_ALL), human).kind);
        mask &= ~PeerBadgeKind.SHADOW_BANNED.bit;
        assertEquals(PeerBadgeKind.CLOSE_FRIEND,
                PeerBadgeResolver.resolveAvatarBadge(new Config(true, mask, PeerBadgesConfig.SURFACE_ALL), human).kind);
        mask &= ~PeerBadgeKind.CLOSE_FRIEND.bit;
        assertEquals(PeerBadgeKind.MUTUAL_CONTACT,
                PeerBadgeResolver.resolveAvatarBadge(new Config(true, mask, PeerBadgesConfig.SURFACE_ALL), human).kind);

        // Bot: Deleted > Blocked > Shadow-ban > Own Role > Bot
        PeerSnapshot bot = new PeerSnapshot();
        bot.bot = true;
        bot.botCanEdit = true;
        bot.blocked = true;
        bot.shadowBanned = true;
        assertEquals(PeerBadgeKind.BLOCKED, PeerBadgeResolver.resolveAvatarBadge(cfg, bot).kind);
        int bMask = PeerBadgeKind.ALL_MASK & ~PeerBadgeKind.BLOCKED.bit;
        assertEquals(PeerBadgeKind.SHADOW_BANNED,
                PeerBadgeResolver.resolveAvatarBadge(new Config(true, bMask, PeerBadgesConfig.SURFACE_ALL), bot).kind);
        bMask &= ~PeerBadgeKind.SHADOW_BANNED.bit;
        assertEquals(PeerBadgeKind.OWN_ROLE,
                PeerBadgeResolver.resolveAvatarBadge(new Config(true, bMask, PeerBadgesConfig.SURFACE_ALL), bot).kind);
        bMask &= ~PeerBadgeKind.OWN_ROLE.bit;
        assertEquals(PeerBadgeKind.BOT,
                PeerBadgeResolver.resolveAvatarBadge(new Config(true, bMask, PeerBadgesConfig.SURFACE_ALL), bot).kind);
        bot.deleted = true;
        assertEquals(PeerBadgeKind.DELETED_ACCOUNT, PeerBadgeResolver.resolveAvatarBadge(cfg, bot).kind);

        // Chat: Shadow-ban > Own Role > Chat Kind
        PeerSnapshot chat = new PeerSnapshot();
        chat.isChat = true;
        chat.megagroup = true;
        chat.forum = true;
        chat.creator = true;
        chat.shadowBanned = true;
        assertEquals(PeerBadgeKind.SHADOW_BANNED, PeerBadgeResolver.resolveAvatarBadge(cfg, chat).kind);
        int cMask = PeerBadgeKind.ALL_MASK & ~PeerBadgeKind.SHADOW_BANNED.bit;
        assertEquals(PeerBadgeKind.OWN_ROLE,
                PeerBadgeResolver.resolveAvatarBadge(new Config(true, cMask, PeerBadgesConfig.SURFACE_ALL), chat).kind);
        cMask &= ~PeerBadgeKind.OWN_ROLE.bit;
        assertEquals(PeerBadgeKind.CHAT_KIND,
                PeerBadgeResolver.resolveAvatarBadge(new Config(true, cMask, PeerBadgesConfig.SURFACE_ALL), chat).kind);
    }

    @Test
    public void profileOnlyDetailsStayOffAvatarsAndAppearOnProfile() {
        Config cfg = allEnabled();

        // User with only Profile-only badges (Restricted, Paid Stars, Premium DM, Private Restrictions)
        PeerSnapshot rulesUser = new PeerSnapshot();
        rulesUser.restricted = true;
        rulesUser.paidStars = 25L;
        rulesUser.contactRequirePremium = true;
        rulesUser.noForwardsPeer = true;
        rulesUser.voiceForbidden = true;
        assertNull(PeerBadgeResolver.resolveAvatarBadge(cfg, rulesUser));
        assertNull(PeerBadgeResolver.resolveAvatarBadge(cfg, rulesUser, AvatarContext.GROUP_MESSAGE));
        assertEquals(5, PeerBadgeResolver.resolveProfilePills(cfg, rulesUser).size());

        // Mutual contact who also charges Stars / is restricted -> avatar shows Mutual
        rulesUser.mutualContact = true;
        ResolvedBadge contactAvatar = PeerBadgeResolver.resolveAvatarBadge(cfg, rulesUser);
        assertNotNull(contactAvatar);
        assertEquals(PeerBadgeKind.MUTUAL_CONTACT, contactAvatar.kind);
        assertEquals(6, PeerBadgeResolver.resolveProfilePills(cfg, rulesUser).size());

        // Bot with BOT_READS_ALL + RESTRICTED_CONTENT (with BOT disabled) -> null on avatar, both on Profile
        Config noBotKind = new Config(true, PeerBadgeKind.ALL_MASK & ~PeerBadgeKind.BOT.bit,
                PeerBadgesConfig.SURFACE_ALL);
        PeerSnapshot warnBot = new PeerSnapshot();
        warnBot.bot = true;
        warnBot.botChatHistory = true;
        warnBot.restricted = true;
        assertNull(PeerBadgeResolver.resolveAvatarBadge(noBotKind, warnBot));
        assertNull(PeerBadgeResolver.resolveAvatarBadge(noBotKind, warnBot, AvatarContext.GROUP_MESSAGE));
        assertEquals(2, PeerBadgeResolver.resolveProfilePills(noBotKind, warnBot).size());

        // Chat with only Profile-only badges (with CHAT_KIND off) -> null on avatar, all 5 on Profile
        Config noChatKind = new Config(true, PeerBadgeKind.ALL_MASK & ~PeerBadgeKind.CHAT_KIND.bit,
                PeerBadgesConfig.SURFACE_ALL);
        PeerSnapshot rulesChat = new PeerSnapshot();
        rulesChat.isChat = true;
        rulesChat.restricted = true;
        rulesChat.noForwards = true;
        rulesChat.slowmodeEnabled = true;
        rulesChat.joinToSend = true;
        rulesChat.paidStars = 10L;
        assertNull(PeerBadgeResolver.resolveAvatarBadge(noChatKind, rulesChat));
        assertEquals(5, PeerBadgeResolver.resolveProfilePills(noChatKind, rulesChat).size());
    }

    @Test
    public void groupMessageScreenShowsStrictlyGroupOwnerAndAdminRoles() {
        Config cfg = allEnabled();

        // Non-admin/non-owner group members show NO badge in group chat history, even if
        // they are Mutual Contacts, Close Friends, Blocked, Shadow-banned, Bots, or Deleted.
        PeerSnapshot member = new PeerSnapshot();
        member.mutualContact = true;
        member.closeFriend = true;
        member.blocked = true;
        member.shadowBanned = true;
        assertNull(PeerBadgeResolver.resolveAvatarBadge(cfg, member, AvatarContext.GROUP_MESSAGE));

        PeerSnapshot regularBot = new PeerSnapshot();
        regularBot.bot = true;
        regularBot.botChatHistory = true;
        regularBot.botCanEdit = true;
        assertNull(PeerBadgeResolver.resolveAvatarBadge(cfg, regularBot, AvatarContext.GROUP_MESSAGE));

        PeerSnapshot deletedSender = new PeerSnapshot();
        deletedSender.deleted = true;
        assertNull(PeerBadgeResolver.resolveAvatarBadge(cfg, deletedSender, AvatarContext.GROUP_MESSAGE));

        // Send As Channel / owned chat -> null in group chat history, OWN_ROLE on standard avatar
        PeerSnapshot ownedChannel = new PeerSnapshot();
        ownedChannel.isChat = true;
        ownedChannel.creator = true;
        ownedChannel.filterWhitelisted = true;
        assertEquals(PeerBadgeKind.OWN_ROLE,
                PeerBadgeResolver.resolveAvatarBadge(cfg, ownedChannel, AvatarContext.STANDARD).kind);
        assertNull(PeerBadgeResolver.resolveAvatarBadge(cfg, ownedChannel, AvatarContext.GROUP_MESSAGE));

        // Human group Owner -> gold Crown (GROUP_MEMBER_ROLE)
        PeerSnapshot owner = new PeerSnapshot();
        owner.mutualContact = true;
        owner.closeFriend = true;
        owner.groupMemberRole = PeerBadgeResolver.GROUP_ROLE_OWNER;
        ResolvedBadge bOwner = PeerBadgeResolver.resolveAvatarBadge(cfg, owner, AvatarContext.GROUP_MESSAGE);
        assertNotNull(bOwner);
        assertEquals(PeerBadgeKind.GROUP_MEMBER_ROLE, bOwner.kind);
        assertEquals(Layer.SUPPLEMENTAL, bOwner.layer);
        assertEquals(Glyph.CROWN, bOwner.glyph);
        assertEquals(Keys.PeerBadgeOwnerShort, bOwner.labelKey);

        // Profile strip never leaks GROUP_CHAT_ONLY badges
        List<ResolvedBadge> ownerProfilePills = PeerBadgeResolver.resolveProfilePills(cfg, owner);
        for (ResolvedBadge p : ownerProfilePills) {
            assertFalse(p.kind == PeerBadgeKind.GROUP_MEMBER_ROLE);
        }

        // Human group Admin (even if blocked/mutual) -> strictly blue Admin Shield in group history
        PeerSnapshot admin = new PeerSnapshot();
        admin.mutualContact = true;
        admin.blocked = true;
        admin.groupMemberRole = PeerBadgeResolver.GROUP_ROLE_ADMIN;
        ResolvedBadge bAdmin = PeerBadgeResolver.resolveAvatarBadge(cfg, admin, AvatarContext.GROUP_MESSAGE);
        assertNotNull(bAdmin);
        assertEquals(PeerBadgeKind.GROUP_MEMBER_ROLE, bAdmin.kind);
        assertEquals(Glyph.SHIELD, bAdmin.glyph);
        assertEquals(PeerBadgeResolver.ADMIN_ROLE_COLOR, bAdmin.color);
        assertEquals(Keys.PeerBadgeAdminShort, bAdmin.labelKey);

        // Admin bot in group history -> blue Admin Shield
        PeerSnapshot adminBot = new PeerSnapshot();
        adminBot.bot = true;
        adminBot.botChatHistory = true;
        adminBot.groupMemberRole = PeerBadgeResolver.GROUP_ROLE_ADMIN;
        ResolvedBadge bBotAdmin = PeerBadgeResolver.resolveAvatarBadge(cfg, adminBot, AvatarContext.GROUP_MESSAGE);
        assertNotNull(bBotAdmin);
        assertEquals(PeerBadgeKind.GROUP_MEMBER_ROLE, bBotAdmin.kind);
        assertEquals(Glyph.SHIELD, bBotAdmin.glyph);

        // Fast-path helper matches resolveAvatarBadge for GROUP_MESSAGE
        assertEquals(Glyph.CROWN,
                PeerBadgeResolver.resolveGroupMemberRoleBadge(cfg, PeerBadgeResolver.GROUP_ROLE_OWNER).glyph);
        assertEquals(Glyph.SHIELD,
                PeerBadgeResolver.resolveGroupMemberRoleBadge(cfg, PeerBadgeResolver.GROUP_ROLE_ADMIN).glyph);
        assertNull(PeerBadgeResolver.resolveGroupMemberRoleBadge(cfg, PeerBadgeResolver.GROUP_ROLE_NONE));

        // Disabling GROUP_MEMBER_ROLE hides all group chat history sender badges cleanly
        Config noGrpRole = new Config(true, PeerBadgeKind.ALL_MASK & ~PeerBadgeKind.GROUP_MEMBER_ROLE.bit,
                PeerBadgesConfig.SURFACE_ALL);
        assertNull(PeerBadgeResolver.resolveAvatarBadge(noGrpRole, owner, AvatarContext.GROUP_MESSAGE));
        assertNull(PeerBadgeResolver.resolveAvatarBadge(noGrpRole, adminBot, AvatarContext.GROUP_MESSAGE));
        assertNull(PeerBadgeResolver.resolveGroupMemberRoleBadge(noGrpRole, PeerBadgeResolver.GROUP_ROLE_OWNER));
    }

    @Test
    public void botOwnershipCapabilitiesAndPriorityMatrixWork() {
        Config cfg = allEnabled();

        // Bot owned by current user (bot_can_edit) keeps BOT glyph tinted gold on avatar when BOT is enabled,
        // and falls back to standalone gold Crown when BOT is disabled; Profile shows both separate pills.
        PeerSnapshot myBot = new PeerSnapshot();
        myBot.bot = true;
        myBot.botCanEdit = true;
        myBot.botChatHistory = true;
        ResolvedBadge stdAvatar = PeerBadgeResolver.resolveAvatarBadge(cfg, myBot, AvatarContext.STANDARD);
        assertNotNull(stdAvatar);
        assertEquals(PeerBadgeKind.OWN_ROLE, stdAvatar.kind);
        assertEquals(Layer.RELATIONSHIP, stdAvatar.layer);
        assertEquals(PeerBadgeKind.OWN_ROLE.color, stdAvatar.color);
        assertEquals(Glyph.BOT, stdAvatar.glyph);
        assertEquals(Keys.PeerBadgeOwnerShort, stdAvatar.labelKey);

        Config noBotToggle = new Config(true, PeerBadgeKind.ALL_MASK & ~PeerBadgeKind.BOT.bit,
                PeerBadgesConfig.SURFACE_ALL);
        ResolvedBadge crownFallback = PeerBadgeResolver.resolveAvatarBadge(noBotToggle, myBot, AvatarContext.STANDARD);
        assertNotNull(crownFallback);
        assertEquals(PeerBadgeKind.OWN_ROLE, crownFallback.kind);
        assertEquals(Glyph.CROWN, crownFallback.glyph);

        // Inside someone else's group history as a regular member -> no badge (not group owner/admin)
        assertNull(PeerBadgeResolver.resolveAvatarBadge(cfg, myBot, AvatarContext.GROUP_MESSAGE));

        // Owned bot that is ALSO a Group Admin cleanly separates STANDARD (OWN_ROLE Crown)
        // vs GROUP_MESSAGE (GROUP_MEMBER_ROLE Admin Shield) vs PROFILE (OWN_ROLE + BOT + BOT_READS_ALL)
        myBot.groupMemberRole = PeerBadgeResolver.GROUP_ROLE_ADMIN;
        assertEquals(PeerBadgeKind.OWN_ROLE,
                PeerBadgeResolver.resolveAvatarBadge(cfg, myBot, AvatarContext.STANDARD).kind);
        ResolvedBadge grpAdminOwned = PeerBadgeResolver.resolveAvatarBadge(cfg, myBot, AvatarContext.GROUP_MESSAGE);
        assertNotNull(grpAdminOwned);
        assertEquals(PeerBadgeKind.GROUP_MEMBER_ROLE, grpAdminOwned.kind);
        assertEquals(Glyph.SHIELD, grpAdminOwned.glyph);
        List<ResolvedBadge> myBotProfile = PeerBadgeResolver.resolveProfilePills(cfg, myBot);
        assertEquals(3, myBotProfile.size());
        assertEquals(PeerBadgeKind.OWN_ROLE, myBotProfile.get(0).kind);
        assertEquals(PeerBadgeKind.BOT, myBotProfile.get(1).kind);
        assertEquals(PeerBadgeKind.BOT_READS_ALL, myBotProfile.get(2).kind);

        // Whitelisted bot: FILTER_WHITELIST is Profile-only, so avatar keeps clean BOT identity
        PeerSnapshot wlBot = new PeerSnapshot();
        wlBot.bot = true;
        wlBot.filterWhitelisted = true;
        assertEquals(PeerBadgeKind.BOT,
                PeerBadgeResolver.resolveAvatarBadge(cfg, wlBot, AvatarContext.STANDARD).kind);
        assertNull(PeerBadgeResolver.resolveAvatarBadge(cfg, wlBot, AvatarContext.GROUP_MESSAGE));
        List<ResolvedBadge> wlBotPills = PeerBadgeResolver.resolveProfilePills(cfg, wlBot);
        assertEquals(2, wlBotPills.size());
        assertEquals(PeerBadgeKind.BOT, wlBotPills.get(0).kind);
        assertEquals(PeerBadgeKind.FILTER_WHITELIST, wlBotPills.get(1).kind);

        // Profile-only BOT_PROPERTIES emit all 5 distinct pills in deterministic order
        PeerSnapshot capBot = new PeerSnapshot();
        capBot.bot = true;
        capBot.botBusiness = true;
        capBot.botNoChats = true;
        capBot.botInlineGeo = true;
        capBot.botInline = true;
        capBot.botForumView = true;
        Config propsOnly = new Config(true, PeerBadgeKind.BOT_PROPERTIES.bit, PeerBadgesConfig.SURFACE_ALL);
        assertNull(PeerBadgeResolver.resolveAvatarBadge(propsOnly, capBot, AvatarContext.STANDARD));
        assertNull(PeerBadgeResolver.resolveAvatarBadge(propsOnly, capBot, AvatarContext.GROUP_MESSAGE));

        List<ResolvedBadge> capPills = PeerBadgeResolver.resolveProfilePills(propsOnly, capBot);
        assertEquals(5, capPills.size());
        assertEquals(Keys.PeerBadgeBotBusinessShort, capPills.get(0).labelKey);
        assertEquals(Glyph.BRIEFCASE, capPills.get(0).glyph);
        assertEquals(Keys.PeerBadgeBotNoGroupsShort, capPills.get(1).labelKey);
        assertEquals(Glyph.BLOCK, capPills.get(1).glyph);
        assertEquals(Keys.PeerBadgeBotLocationShort, capPills.get(2).labelKey);
        assertEquals(Glyph.LOCATION_PIN, capPills.get(2).glyph);
        assertEquals(Keys.PeerBadgeBotInlineShort, capPills.get(3).labelKey);
        assertEquals(Glyph.BOLT, capPills.get(3).glyph);
        assertEquals(Keys.PeerBadgeBotForumShort, capPills.get(4).labelKey);
        assertEquals(Glyph.FORUM, capPills.get(4).glyph);

        // Human user never receives BOT_PROPERTIES even if fields were somehow set
        capBot.bot = false;
        assertTrue(PeerBadgeResolver.resolveProfilePills(propsOnly, capBot).isEmpty());
    }

    @Test
    public void threeLayerResolutionSeparatesRelationshipIntrinsicAndSupplemental() {
        // Every PeerBadgeKind must have unique power-of-two bit, non-null layer and non-null scope
        int seenBits = 0;
        for (PeerBadgeKind k : PeerBadgeKind.values()) {
            assertNotNull(k.layer);
            assertNotNull(k.scope);
            assertEquals("Bit must be power of two for " + k, 1, Integer.bitCount(k.bit));
            assertEquals("Duplicate bit for " + k, 0, seenBits & k.bit);
            seenBits |= k.bit;
        }
        assertEquals(PeerBadgeKind.ALL_MASK, seenBits);

        Config cfg = allEnabled();
        PeerSnapshot s = new PeerSnapshot();
        s.mutualContact = true;
        s.closeFriend = true;
        s.paidStars = 10L;
        s.restricted = true;
        s.shadowBanned = true;
        s.filterWhitelisted = true;
        s.groupMemberRole = PeerBadgeResolver.GROUP_ROLE_OWNER;

        List<ResolvedBadge> rel = PeerBadgeResolver.resolveLayer(cfg, s, Layer.RELATIONSHIP);
        List<ResolvedBadge> intr = PeerBadgeResolver.resolveLayer(cfg, s, Layer.INTRINSIC);
        List<ResolvedBadge> supp = PeerBadgeResolver.resolveLayer(cfg, s, Layer.SUPPLEMENTAL);
        List<ResolvedBadge> all = PeerBadgeResolver.resolveAll(cfg, s);

        assertEquals(3, rel.size()); // SHADOW_BANNED, CLOSE_FRIEND, MUTUAL_CONTACT
        assertEquals(2, intr.size()); // RESTRICTED_CONTENT, PAID_MESSAGES
        assertEquals(2, supp.size()); // GROUP_MEMBER_ROLE, FILTER_WHITELIST
        assertEquals(rel.size() + intr.size() + supp.size(), all.size());
        for (ResolvedBadge b : rel) assertEquals(Layer.RELATIONSHIP, b.layer);
        for (ResolvedBadge b : intr) assertEquals(Layer.INTRINSIC, b.layer);
        for (ResolvedBadge b : supp) assertEquals(Layer.SUPPLEMENTAL, b.layer);
    }

    @Test
    public void chatKindClassifiesAllFiveTelegramChatEntitiesAndRespectsFallbackPriority() {
        Config cfg = allEnabled();

        // 1. Channel Direct Messages (Monoforum)
        PeerSnapshot dm = new PeerSnapshot();
        dm.isChat = true;
        dm.monoforum = true;
        ResolvedBadge bDm = PeerBadgeResolver.resolveAvatarBadge(cfg, dm, AvatarContext.STANDARD);
        assertNotNull(bDm);
        assertEquals(PeerBadgeKind.CHAT_KIND, bDm.kind);
        assertEquals(Glyph.DIRECT_CHAT, bDm.glyph);
        assertEquals(Keys.PeerBadgeChatKindDirectShort, bDm.labelKey);

        // 2. Forum Group
        PeerSnapshot forum = new PeerSnapshot();
        forum.isChat = true;
        forum.megagroup = true;
        forum.forum = true;
        ResolvedBadge bForum = PeerBadgeResolver.resolveAvatarBadge(cfg, forum, AvatarContext.STANDARD);
        assertNotNull(bForum);
        assertEquals(Glyph.FORUM, bForum.glyph);
        assertEquals(Keys.PeerBadgeChatKindForumShort, bForum.labelKey);

        // 3. Gigagroup
        PeerSnapshot giga = new PeerSnapshot();
        giga.isChat = true;
        giga.megagroup = true;
        giga.gigagroup = true;
        ResolvedBadge bGiga = PeerBadgeResolver.resolveAvatarBadge(cfg, giga, AvatarContext.STANDARD);
        assertNotNull(bGiga);
        assertEquals(Glyph.GROUP, bGiga.glyph);
        assertEquals(Keys.PeerBadgeChatKindGigagroupShort, bGiga.labelKey);

        // 4. Broadcast Channel
        PeerSnapshot ch = new PeerSnapshot();
        ch.isChat = true;
        ch.broadcast = true;
        ResolvedBadge bCh = PeerBadgeResolver.resolveAvatarBadge(cfg, ch, AvatarContext.STANDARD);
        assertNotNull(bCh);
        assertEquals(Glyph.CHANNEL, bCh.glyph);
        assertEquals(Keys.PeerBadgeChatKindChannelShort, bCh.labelKey);

        // 5. Regular Group (Basic or Supergroup)
        PeerSnapshot grp = new PeerSnapshot();
        grp.isChat = true;
        grp.megagroup = true;
        ResolvedBadge bGrp = PeerBadgeResolver.resolveAvatarBadge(cfg, grp, AvatarContext.STANDARD);
        assertNotNull(bGrp);
        assertEquals(Glyph.GROUP, bGrp.glyph);
        assertEquals(Keys.PeerBadgeChatKindGroupShort, bGrp.labelKey);

        // CHAT_KIND never renders on GROUP_MESSAGE avatars, is not overridden by Profile-only
        // FILTER_WHITELIST on STANDARD avatars, and yields to Relationship OWN_ROLE / SHADOW_BANNED.
        assertNull(PeerBadgeResolver.resolveAvatarBadge(cfg, ch, AvatarContext.GROUP_MESSAGE));
        ch.filterWhitelisted = true;
        assertEquals(PeerBadgeKind.CHAT_KIND,
                PeerBadgeResolver.resolveAvatarBadge(cfg, ch, AvatarContext.STANDARD).kind);
        assertEquals(2, PeerBadgeResolver.resolveProfilePills(cfg, ch).size());
        ch.creator = true;
        assertEquals(PeerBadgeKind.OWN_ROLE,
                PeerBadgeResolver.resolveAvatarBadge(cfg, ch, AvatarContext.STANDARD).kind);
        ch.shadowBanned = true;
        assertEquals(PeerBadgeKind.SHADOW_BANNED,
                PeerBadgeResolver.resolveAvatarBadge(cfg, ch, AvatarContext.STANDARD).kind);
    }

    @Test
    public void mergeMaskWithNewBadgesPreservesOptOutsAndEnablesNewKinds() {
        int priorMask = (1 << 15) - 1;
        int priorSaved = priorMask & ~PeerBadgeKind.CLOSE_FRIEND.bit;
        int upgraded = PeerBadgesConfig.mergeMaskWithNewBadges(
                priorSaved, priorMask, PeerBadgeKind.ALL_MASK);
        assertEquals(0, upgraded & PeerBadgeKind.CLOSE_FRIEND.bit);
        assertTrue((upgraded & PeerBadgeKind.MUTUAL_CONTACT.bit) != 0);
        assertTrue((upgraded & PeerBadgeKind.BOT.bit) != 0);
        assertTrue((upgraded & PeerBadgeKind.BOT_PROPERTIES.bit) != 0);
        assertTrue((upgraded & PeerBadgeKind.GROUP_MEMBER_ROLE.bit) != 0);

        // Once knownMask covers ALL_MASK, explicitly disabling BOT stays disabled
        int botDisabled = PeerBadgeKind.ALL_MASK & ~PeerBadgeKind.BOT.bit;
        int kept = PeerBadgesConfig.mergeMaskWithNewBadges(
                botDisabled, PeerBadgeKind.ALL_MASK, PeerBadgeKind.ALL_MASK);
        assertEquals(0, kept & PeerBadgeKind.BOT.bit);
        assertTrue((kept & PeerBadgeKind.BOT_PROPERTIES.bit) != 0);
    }

    @Test
    public void privateDmRestrictionsEmitDistinctLabeledPillsInStableOrder() {
        Config cfg = allEnabled();
        PeerSnapshot s = new PeerSnapshot();
        s.noForwardsPeer = true;
        s.voiceForbidden = true;
        s.readDatesPrivate = true;
        s.filterWhitelisted = true;

        List<ResolvedBadge> all = PeerBadgeResolver.resolveAll(cfg, s);
        assertEquals(4, all.size());
        assertEquals(PeerBadgeKind.FILTER_WHITELIST, all.get(0).kind);
        assertEquals(Keys.PeerBadgeNoForwardDmShort, all.get(1).labelKey);
        assertEquals(Keys.PeerBadgeNoVoiceShort, all.get(2).labelKey);
        assertEquals(Keys.PeerBadgePrivateReadShort, all.get(3).labelKey);
    }

    @Test
    public void chatBadgesCoverIdentityFirstThenInteractionRules() {
        Config cfg = allEnabled();

        PeerSnapshot channel = new PeerSnapshot();
        channel.isChat = true;
        channel.broadcast = true;
        channel.noForwards = true;
        channel.creator = true;
        channel.admin = true; // creator wins over admin
        channel.slowmodeEnabled = true;
        channel.restricted = true;
        channel.joinToSend = true;
        channel.paidStars = 1500L;

        // Avatar merges OWN_ROLE + CHAT_KIND into a single Gold-tinted Channel dot, while Profile shows all 7 separate pills
        ResolvedBadge av = PeerBadgeResolver.resolveAvatarBadge(cfg, channel);
        assertNotNull(av);
        assertEquals(PeerBadgeKind.OWN_ROLE, av.kind);
        assertEquals(PeerBadgeKind.OWN_ROLE.color, av.color);
        assertEquals(Glyph.CHANNEL, av.glyph);

        // When CHAT_KIND is disabled, OWN_ROLE falls back to standalone Gold Crown on avatar
        Config noChatKindCfg = new Config(true, PeerBadgeKind.ALL_MASK & ~PeerBadgeKind.CHAT_KIND.bit,
                PeerBadgesConfig.SURFACE_ALL);
        ResolvedBadge avCrown = PeerBadgeResolver.resolveAvatarBadge(noChatKindCfg, channel);
        assertNotNull(avCrown);
        assertEquals(Glyph.CROWN, avCrown.glyph);

        List<ResolvedBadge> res = PeerBadgeResolver.resolveProfilePills(cfg, channel);
        assertEquals(7, res.size());
        assertEquals(PeerBadgeKind.OWN_ROLE, res.get(0).kind);
        assertEquals(Glyph.CROWN, res.get(0).glyph);
        assertEquals(Keys.PeerBadgeOwnerShort, res.get(0).labelKey);
        assertEquals(PeerBadgeKind.CHAT_KIND, res.get(1).kind);
        assertEquals(Glyph.CHANNEL, res.get(1).glyph);
        assertEquals(PeerBadgeKind.RESTRICTED_CONTENT, res.get(2).kind);
        assertEquals(PeerBadgeKind.PAID_MESSAGES, res.get(3).kind);
        assertEquals("1.5K", res.get(3).dynamicLabel);
        assertEquals(PeerBadgeKind.NO_FORWARDS, res.get(4).kind);
        assertEquals(PeerBadgeKind.SLOW_MODE, res.get(5).kind);
        assertEquals(PeerBadgeKind.JOIN_REQUIRED, res.get(6).kind);

        // Non-creator admin merges into Emerald-tinted Group dot on avatar, while Profile keeps Shield + Group pills
        PeerSnapshot adminGroup = new PeerSnapshot();
        adminGroup.isChat = true;
        adminGroup.megagroup = true;
        adminGroup.admin = true;
        ResolvedBadge avAdmin = PeerBadgeResolver.resolveAvatarBadge(cfg, adminGroup);
        assertNotNull(avAdmin);
        assertEquals(PeerBadgeKind.OWN_ROLE, avAdmin.kind);
        assertEquals(PeerBadgeResolver.ADMIN_TINT_COLOR, avAdmin.color);
        assertEquals(Glyph.GROUP, avAdmin.glyph);
        List<ResolvedBadge> rAdmin = PeerBadgeResolver.resolveAll(cfg, adminGroup);
        assertEquals(2, rAdmin.size());
        assertEquals(Glyph.SHIELD, rAdmin.get(0).glyph);
        assertEquals(Keys.PeerBadgeAdminShort, rAdmin.get(0).labelKey);
        assertEquals(PeerBadgeResolver.ADMIN_ROLE_COLOR, rAdmin.get(0).color);
        assertEquals(PeerBadgeKind.CHAT_KIND, rAdmin.get(1).kind);
        assertEquals(Glyph.GROUP, rAdmin.get(1).glyph);
    }

    @Test
    public void surfacesAndSummaryLabelRespectConfigFlags() {
        PeerSnapshot mutual = new PeerSnapshot();
        mutual.mutualContact = true;

        Config avatarOnly = new Config(true, PeerBadgeKind.MUTUAL_CONTACT.bit, PeerBadgesConfig.SURFACE_AVATAR);
        assertNotNull(PeerBadgeResolver.resolveAvatarBadge(avatarOnly, mutual));
        assertTrue(PeerBadgeResolver.resolveProfilePills(avatarOnly, mutual).isEmpty());

        Config profileOnly = new Config(true, PeerBadgeKind.MUTUAL_CONTACT.bit, PeerBadgesConfig.SURFACE_PROFILE);
        assertNull(PeerBadgeResolver.resolveAvatarBadge(profileOnly, mutual));
        assertEquals(1, PeerBadgeResolver.resolveProfilePills(profileOnly, mutual).size());

        Config disabled = new Config(false, PeerBadgeKind.ALL_MASK, PeerBadgesConfig.SURFACE_ALL);
        assertEquals("Off", PeerBadgesConfig.formatSummaryLabel(disabled, "On", "Off"));
        assertEquals("On", PeerBadgesConfig.formatSummaryLabel(allEnabled(), "On", "Off"));
        assertEquals("On · 1/" + PeerBadgesConfig.getTotalBadgeCount(),
                PeerBadgesConfig.formatSummaryLabel(avatarOnly, "On", "Off"));
    }

    // -------------------------------------------------------------------------
    // Geometry, alpha, dialogId & reflection helper tests
    // -------------------------------------------------------------------------

    @Test
    public void avatarSizeAndBadgeGeometryMathIsAccurate() {
        assertFalse(PeerBadgeRenderer.isEligibleAvatarSize(150f, 150f, 0f));
        assertTrue(PeerBadgeRenderer.isEligibleAvatarSize(108f, 108f, 3f));
        assertTrue(PeerBadgeRenderer.isEligibleAvatarSize(150f, 150f, 3f));
        assertFalse(PeerBadgeRenderer.isEligibleAvatarSize(72f, 72f, 3f));
        assertFalse(PeerBadgeRenderer.isEligibleAvatarSize(240f, 240f, 3f));
        assertFalse(PeerBadgeRenderer.isEligibleAvatarSize(200f, 150f, 3f));

        assertEquals(15f, PeerBadgeRenderer.computeBadgeDiameterDp(42f), 0.01f);
        assertEquals(16.5f, PeerBadgeRenderer.computeBadgeDiameterDp(50f), 0.01f);

        float r = 24f;
        float ltrX = PeerBadgeRenderer.computeBadgeCenterX(30f, 150f, r, 1080f, false);
        assertEquals(180f - r * 0.85f, ltrX, 0.01f);
        float rtlX = PeerBadgeRenderer.computeBadgeCenterX(900f, 150f, r, 1080f, true);
        assertEquals(900f + r * 0.85f, rtlX, 0.01f);
        assertEquals(r + 1f, PeerBadgeRenderer.computeBadgeCenterX(0f, 10f, r, 1080f, true), 0.01f);

        assertEquals(12345L, PeerBadges.resolveOriginalDialogId(12345L, null, null));
        assertEquals(-100123L, PeerBadges.resolveOriginalDialogId(0L, -100123L, null));
        assertEquals(12345L, PeerBadges.resolveOriginalDialogId(0L, null, 12345L));
        assertEquals(0L, PeerBadges.resolveOriginalDialogId(0L, null, null));

        assertEquals(0.25f, PeerBadgeRenderer.combineAlpha(0.5f, 0.5f), 0.001f);
        assertEquals(0f, PeerBadgeRenderer.combineAlpha(Float.NaN, 1f), 0.001f);
        assertFalse(PeerBadgeRenderer.isAlphaVisible(0.01f));
        assertTrue(PeerBadgeRenderer.isAlphaVisible(0.5f));
        assertEquals(128, PeerBadgeRenderer.toPaintAlpha(0.5f));
    }

    private static class BaseHolder { String onlyStr; }
    private static class SubHolder extends BaseHolder { Integer a; Integer b; }
    private static class FakeOuterChat {}
    private static class BaseChatListView { FakeOuterChat parentRef; }
    private static class SubChatListView extends BaseChatListView { FakeOuterChat innerRef; }
    private static class FakeTlObjectBase { boolean disableFree; int networkType; }
    private static class FakeAdminRights extends FakeTlObjectBase { int flags; boolean change_info; }
    private static class ObfAdminRights extends FakeTlObjectBase { int a; boolean b; boolean c; }
    private static class FakeTlContact extends FakeTlObjectBase { long user_id; boolean mutual; }
    private static class ObfTlContact extends FakeTlObjectBase { long a; boolean b; }
    private static class FakeDialogStoriesCell {}
    private static class FakeProfileStoriesView {}
    private static class FakeObfStoryCell { FakeDialogStoriesCell outer; }
    private static class FakeChatAvatarContainer {}
    private static class FakeObfChatHeaderAvatar { FakeChatAvatarContainer outer; }
    private static class FakeChannelParticipantBase extends FakeTlObjectBase {}
    private static class FakeChannelAdminPart extends FakeChannelParticipantBase {}
    private static class FakeChatChannelParticipant extends FakeTlObjectBase { FakeChannelParticipantBase channelParticipant; }
    private static class ObfChatChannelParticipant extends FakeTlObjectBase { FakeChannelParticipantBase q; }
    private static class FakeTlObj {}
    private static class FakeImgLoc {}
    private static class FakeDrawHolder {}
    @SuppressWarnings("unused")
    private static class FakeImageReceiver {
        void obfSetPeer(FakeTlObj o, Drawable d, Object p, boolean b1, int i, boolean b2) {}
        void obfSetImg(FakeImgLoc a, String f1, FakeImgLoc b, String f2, FakeImgLoc c, String f3,
                       Drawable thumb, long sz, String ext, Object parent, int cache) {}
        boolean obfDraw1(Canvas canvas) { return true; }
        boolean obfDrawCore(Canvas canvas, FakeDrawHolder holder) { return true; }
    }
    @SuppressWarnings("unused")
    private static class FakeImeImageReceiver {
        boolean draw(Canvas c) { return true; }
        boolean draw(Canvas c, FakeDrawHolder h) { return true; }
        boolean draw(Canvas c, FakeDrawHolder h, boolean b, Object mark, float f) { return true; }
    }

    @Test
    public void reflectionHelpersLocateUniqueFieldsAndImageReceiverMethods() {
        Field named = PeerBadgeSnapshotExtractor.findUniqueFieldOfType(SubHolder.class, "onlyStr", String.class);
        assertNotNull(named);
        assertEquals("onlyStr", named.getName());

        Field ambiguous = PeerBadgeSnapshotExtractor.findUniqueFieldOfType(SubHolder.class, null, Integer.class);
        assertNull(ambiguous);

        // Nested inner ChatActivityListView subclasses inherit a duplicate this$0: findFirstFieldOfType finds it
        assertNull(PeerBadgeSnapshotExtractor.findUniqueFieldOfType(SubChatListView.class, null, FakeOuterChat.class));
        Field firstOuter = PeerBadgeSnapshotExtractor.findFirstFieldOfType(SubChatListView.class, FakeOuterChat.class);
        assertNotNull(firstOuter);
        assertEquals("innerRef", firstOuter.getName());

        Method mSet = PeerBadges.findSetForUserOrChatMethod(FakeImageReceiver.class, FakeTlObj.class);
        assertNotNull(mSet);
        assertEquals("obfSetPeer", mSet.getName());

        Method mMaster = PeerBadges.findMasterSetImageMethod(FakeImageReceiver.class);
        assertNotNull(mMaster);
        assertEquals("obfSetImg", mMaster.getName());

        Method mDraw = PeerBadges.findDrawCanvasMethod(FakeImageReceiver.class);
        assertNotNull(mDraw);
        assertEquals("obfDrawCore", mDraw.getName());
        assertEquals(2, mDraw.getParameterCount());

        Method mImeDraw = PeerBadges.findDrawCanvasMethod(FakeImeImageReceiver.class);
        assertNotNull(mImeDraw);
        assertEquals(5, mImeDraw.getParameterCount());

        assertTrue(PeerBadgeSnapshotExtractor.isStoryBarClassName("org.telegram.ui.Stories.DialogStoriesCell$StoryCell"));
        assertTrue(PeerBadgeSnapshotExtractor.isStoryBarClassName("org.telegram.ui.Stories.ProfileStoriesView"));
        assertFalse(PeerBadgeSnapshotExtractor.isStoryBarClassName("org.telegram.ui.Cells.ManageChatUserCell$1"));

        // R8-flattened StoryCell holds a synthetic DialogStoriesCell field, whereas ChatAvatarContainer's
        // avatar view holds ChatAvatarContainer — so Story bar is excluded while Chat Header renders badges.
        assertTrue(PeerBadgeSnapshotExtractor.isStoryBarViewClass(
                FakeDialogStoriesCell.class, FakeDialogStoriesCell.class, FakeProfileStoriesView.class));
        assertTrue(PeerBadgeSnapshotExtractor.isStoryBarViewClass(
                FakeObfStoryCell.class, FakeDialogStoriesCell.class, FakeProfileStoriesView.class));
        assertTrue(PeerBadgeSnapshotExtractor.isStoryBarViewClass(
                FakeProfileStoriesView.class, FakeDialogStoriesCell.class, FakeProfileStoriesView.class));
        assertFalse(PeerBadgeSnapshotExtractor.isStoryBarViewClass(
                FakeObfChatHeaderAvatar.class, FakeDialogStoriesCell.class, FakeProfileStoriesView.class));

        FakeChannelAdminPart innerPart = new FakeChannelAdminPart();
        FakeChatChannelParticipant wrapped = new FakeChatChannelParticipant();
        wrapped.channelParticipant = innerPart;
        assertEquals(innerPart, PeerBadgeSnapshotExtractor.unwrapChannelParticipant(wrapped, FakeChannelParticipantBase.class));
        assertEquals(innerPart, PeerBadgeSnapshotExtractor.unwrapChannelParticipant(wrapped, null));

        // Obfuscated TL_chatChannelParticipant with renamed field resolves via ChannelParticipant base type
        ObfChatChannelParticipant obfWrapped = new ObfChatChannelParticipant();
        obfWrapped.q = innerPart;
        assertEquals(innerPart, PeerBadgeSnapshotExtractor.unwrapChannelParticipant(obfWrapped, FakeChannelParticipantBase.class));
        assertNull(PeerBadgeSnapshotExtractor.unwrapChannelParticipant(new FakeTlObj(), FakeChannelParticipantBase.class));

        // Zero-allocation computeVisualViewBounds matches convenience overload
        float[] allocated = PeerBadgeRenderer.computeVisualViewBounds(10f, 20f, 100f, 40f, 5f, -4f, 0.5f, 0.5f, 50f, 20f);
        float[] reused = new float[4];
        PeerBadgeRenderer.computeVisualViewBounds(10f, 20f, 100f, 40f, 5f, -4f, 0.5f, 0.5f, 50f, 20f, reused);
        assertEquals(40f, reused[0], 0.01f);
        assertEquals(26f, reused[1], 0.01f);
        assertEquals(50f, reused[2], 0.01f);
        assertEquals(20f, reused[3], 0.01f);
        assertEquals(allocated[1], reused[1], 0.01f);
    }

    @Test
    public void adminRightsFlagsAndPlainUserDialogIdGuardsWork() {
        assertFalse(PeerBadgeSnapshotExtractor.hasActiveAdminRights(null));

        FakeAdminRights empty = new FakeAdminRights();
        assertFalse(PeerBadgeSnapshotExtractor.hasActiveAdminRights(empty));

        FakeAdminRights active = new FakeAdminRights();
        active.flags = 4;
        assertTrue(PeerBadgeSnapshotExtractor.hasActiveAdminRights(active));

        ObfAdminRights obfEmpty = new ObfAdminRights();
        obfEmpty.networkType = 3; // inherited TLObject.networkType must NOT pollute flags check
        assertFalse(PeerBadgeSnapshotExtractor.hasActiveAdminRights(obfEmpty));

        ObfAdminRights obfActive = new ObfAdminRights();
        obfActive.a = 1;
        assertTrue(PeerBadgeSnapshotExtractor.hasActiveAdminRights(obfActive));

        assertTrue(PeerBadgeSnapshotExtractor.isPlainUserDialogId(123456789L));
        assertTrue(PeerBadgeSnapshotExtractor.isPlainUserDialogId(7_999_999_999L));
        assertFalse(PeerBadgeSnapshotExtractor.isPlainUserDialogId(0L));
        assertFalse(PeerBadgeSnapshotExtractor.isPlainUserDialogId(-1001234567890L));
        assertFalse(PeerBadgeSnapshotExtractor.isPlainUserDialogId((1L << 61) | 42L));

        assertFalse(PeerBadgeSnapshotExtractor.readTlContactMutual(null));
        FakeTlContact oneWay = new FakeTlContact();
        oneWay.disableFree = true; // inherited TLObject.disableFree must NOT pollute mutual check
        assertFalse(PeerBadgeSnapshotExtractor.readTlContactMutual(oneWay));
        FakeTlContact mutual = new FakeTlContact();
        mutual.mutual = true;
        assertTrue(PeerBadgeSnapshotExtractor.readTlContactMutual(mutual));
        ObfTlContact obfOneWay = new ObfTlContact();
        obfOneWay.disableFree = true;
        assertFalse(PeerBadgeSnapshotExtractor.readTlContactMutual(obfOneWay));
        ObfTlContact obfMutual = new ObfTlContact();
        obfMutual.b = true;
        assertTrue(PeerBadgeSnapshotExtractor.readTlContactMutual(obfMutual));
    }

    @Test
    public void profileStripAlphaTracksHeaderCollapseAndPhotoExpand() {
        float d = 3f;
        float sb = 32f * d;

        // Collapsed into ActionBar (~16dp below status bar) -> hidden
        assertEquals(0f, PeerBadgeRenderer.computeProfileStripAlpha(sb + 16f * d, sb, d, 1f), 0.001f);
        assertEquals(0f, PeerBadgeRenderer.computeProfileStripAlpha(sb + 48f * d, sb, d, 1f), 0.001f);

        // Mid-scroll transition (66dp -> halfway between 48dp and 84dp)
        assertEquals(0.5f, PeerBadgeRenderer.computeProfileStripAlpha(sb + 66f * d, sb, d, 1f), 0.01f);

        // Normal open profile (landscape 88dp and portrait 120dp) -> full opacity
        assertEquals(1f, PeerBadgeRenderer.computeProfileStripAlpha(sb + 88f * d, sb, d, 1f), 0.001f);
        assertEquals(1f, PeerBadgeRenderer.computeProfileStripAlpha(sb + 120f * d, sb, d, 1f), 0.001f);
        assertEquals(0.6f, PeerBadgeRenderer.computeProfileStripAlpha(sb + 120f * d, sb, d, 0.6f), 0.001f);

        // Full-bleed expanded photo (~260dp below status bar) -> cleanly faded out
        assertEquals(0.5f, PeerBadgeRenderer.computeProfileStripAlpha(sb + 202.5f * d, sb, d, 1f), 0.01f);
        assertEquals(0f, PeerBadgeRenderer.computeProfileStripAlpha(sb + 260f * d, sb, d, 1f), 0.001f);

        // Guard invalid inputs
        assertEquals(0f, PeerBadgeRenderer.computeProfileStripAlpha(Float.NaN, sb, d, 1f), 0.001f);
        assertEquals(0f, PeerBadgeRenderer.computeProfileStripAlpha(sb + 120f * d, sb, 0f, 1f), 0.001f);
    }

    @Test
    public void masterSetImageBindingPreservesStrippedPhotoAndClearsNonPeers() {
        // Explicit image clear (all locations + thumb null) removes stale peer binding
        assertEquals(PeerBadges.BIND_REMOVE,
                PeerBadges.decideMasterSetImageBinding(false, false, false, false, 0L));
        assertEquals(PeerBadges.BIND_REMOVE,
                PeerBadges.decideMasterSetImageBinding(false, false, false, true, 12345L));

        // setBackupImage() attach reload with strippedBitmap (BitmapDrawable) + TL_user/TL_channel parentObject
        assertEquals(PeerBadges.BIND_UPDATE,
                PeerBadges.decideMasterSetImageBinding(true, true, false, true, 12345L));
        assertEquals(PeerBadges.BIND_UPDATE,
                PeerBadges.decideMasterSetImageBinding(true, false, false, true, -98765L));

        // AvatarDrawable thumb without entity parentObject keeps existing setForUserOrChat binding
        assertEquals(PeerBadges.BIND_KEEP,
                PeerBadges.decideMasterSetImageBinding(false, true, true, false, 0L));
        assertEquals(PeerBadges.BIND_KEEP,
                PeerBadges.decideMasterSetImageBinding(true, true, true, true, 0L));

        // Non-avatar thumb or non-entity parentObject (e.g., MessageObject media / icon) removes binding
        assertEquals(PeerBadges.BIND_REMOVE,
                PeerBadges.decideMasterSetImageBinding(true, true, false, true, 0L));
        assertEquals(PeerBadges.BIND_REMOVE,
                PeerBadges.decideMasterSetImageBinding(true, false, false, true, 0L));
        assertEquals(PeerBadges.BIND_REMOVE,
                PeerBadges.decideMasterSetImageBinding(true, true, false, false, 0L));
    }

    @Test
    public void wrappedProfileStripPacksUnlimitedPillsIntoCenteredRows() {
        // Empty input -> 0 rows and 0dp heights
        PeerBadgeRenderer.WrappedRowLayout empty = PeerBadgeRenderer.computeWrappedRowLayout(new float[0], 300f, 6f);
        assertEquals(0, empty.rowCount);
        assertEquals(0f, PeerBadgeRenderer.computeProfileStripHeightDp(0), 0.001f);
        assertEquals(0f, PeerBadgeRenderer.computeProfileStripExtraHeightDp(0), 0.001f);

        // 3 pills fitting on 1 row: 80 + 6 + 90 + 6 + 80 = 262 <= 300
        PeerBadgeRenderer.WrappedRowLayout oneRow = PeerBadgeRenderer.computeWrappedRowLayout(
                new float[]{80f, 90f, 80f}, 300f, 6f);
        assertEquals(1, oneRow.rowCount);
        assertEquals(0, oneRow.rowOfPill[0]);
        assertEquals(0, oneRow.rowOfPill[2]);
        assertEquals(262f, oneRow.rowWidths[0], 0.01f);
        assertEquals(24f, PeerBadgeRenderer.computeProfileStripHeightDp(1), 0.001f);
        assertEquals(29f, PeerBadgeRenderer.computeProfileStripExtraHeightDp(1), 0.001f);

        // 6 pills wrapping across 3 rows under maxRowWidth=200, gap=6:
        // row0: 90 + 6 + 90 = 186; row1: 110 + 6 + 80 = 196; row2: 75 + 6 + 75 = 156
        PeerBadgeRenderer.WrappedRowLayout threeRows = PeerBadgeRenderer.computeWrappedRowLayout(
                new float[]{90f, 90f, 110f, 80f, 75f, 75f}, 200f, 6f);
        assertEquals(3, threeRows.rowCount);
        assertEquals(0, threeRows.rowOfPill[0]);
        assertEquals(0, threeRows.rowOfPill[1]);
        assertEquals(1, threeRows.rowOfPill[2]);
        assertEquals(1, threeRows.rowOfPill[3]);
        assertEquals(2, threeRows.rowOfPill[4]);
        assertEquals(2, threeRows.rowOfPill[5]);
        assertEquals(186f, threeRows.rowWidths[0], 0.01f);
        assertEquals(196f, threeRows.rowWidths[1], 0.01f);
        assertEquals(156f, threeRows.rowWidths[2], 0.01f);
        assertEquals(49f, PeerBadgeRenderer.computeProfileStripHeightDp(2), 0.001f);
        assertEquals(54f, PeerBadgeRenderer.computeProfileStripExtraHeightDp(2), 0.001f);
        assertEquals(74f, PeerBadgeRenderer.computeProfileStripHeightDp(3), 0.001f);
        assertEquals(79f, PeerBadgeRenderer.computeProfileStripExtraHeightDp(3), 0.001f);

        // Oversized single pill still gets its own row cleanly without stalling
        PeerBadgeRenderer.WrappedRowLayout oversized = PeerBadgeRenderer.computeWrappedRowLayout(
                new float[]{250f, 60f}, 200f, 6f);
        assertEquals(2, oversized.rowCount);
        assertEquals(0, oversized.rowOfPill[0]);
        assertEquals(1, oversized.rowOfPill[1]);
        assertEquals(250f, oversized.rowWidths[0], 0.01f);
        assertEquals(60f, oversized.rowWidths[1], 0.01f);
    }

    // -------------------------------------------------------------------------
    // Extracted PeerBadgeRenderer & PeerBadgeSnapshotExtractor unit tests
    // -------------------------------------------------------------------------

    @SuppressWarnings("unused")
    private static class UnobfImageReceiver {
        float imageX;
        float overrideAlpha = 0.42f;
        View parentView;
        float getAlpha() { return overrideAlpha; }
    }

    @SuppressWarnings("unused")
    private static class R8ImageReceiver {
        float L0 = 10f;
        float M0 = 20f;
        float e1 = 0.35f;
        View e;
        float getAlpha() { return e1; }
    }

    @SuppressWarnings("unused")
    private static class UnobfAvatarStoryParams {
        float progressToSegments = 1f;
        float alpha = 0.6f;
        RectF originalAvatarRect;
    }

    @SuppressWarnings("unused")
    private static class UniqueFloatAvatarStoryParams {
        float u = 0.25f;
        RectF F;
    }

    @SuppressWarnings("unused")
    private static class R8MultiFloatAvatarStoryParams {
        float e = 1f;
        float u = 0.55f;
        float B = 1f;
        RectF F;
    }

    @Test
    public void extractedRendererGeometryAndAlphaHelpersWorkDirectly() {
        PeerBadgeRenderer.WrappedRowLayout layout =
                PeerBadgeRenderer.computeWrappedRowLayout(new float[]{70f, 80f, 90f}, 2, 200f, 6f);
        assertEquals(1, layout.rowCount);
        assertEquals(2, layout.rowOfPill.length);
        assertEquals(156f, layout.rowWidths[0], 0.01f);

        assertFalse(PeerBadgeRenderer.resolveAvatarOnRight(20f, 100f, 1080f, false));
        assertTrue(PeerBadgeRenderer.resolveAvatarOnRight(920f, 100f, 1080f, false));
        assertTrue(PeerBadgeRenderer.resolveAvatarOnRight(0f, 100f, 120f, true));
        assertFalse(PeerBadgeRenderer.resolveAvatarOnRight(0f, 100f, 120f, false));

        assertEquals(20f + 16f * 0.85f, PeerBadgeRenderer.computeBadgeCenterY(20f, 16f, 500f), 0.01f);
        assertEquals(17f, PeerBadgeRenderer.computeBadgeCenterY(-50f, 16f, 500f), 0.01f);
        assertEquals(483f, PeerBadgeRenderer.computeBadgeCenterY(495f, 16f, 500f), 0.01f);

        assertEquals(0.36f, PeerBadgeRenderer.combineAlpha(0.6f, 0.6f), 0.001f);
        assertEquals(0, PeerBadgeRenderer.toPaintAlpha(-0.5f));
        assertEquals(255, PeerBadgeRenderer.toPaintAlpha(1.5f));
    }

    @Test
    public void snapshotExtractorResolvesR8AlphaAndBoundsViaMappedReflectAndSafeFallbacks() throws Exception {
        // 1. Unobfuscated ImageReceiver resolves overrideAlpha directly
        UnobfImageReceiver unobfIr = new UnobfImageReceiver();
        Field unobfIrAlpha = PeerBadgeSnapshotExtractor.resolveImageReceiverAlphaField(UnobfImageReceiver.class);
        assertNotNull(unobfIrAlpha);
        assertEquals("overrideAlpha", unobfIrAlpha.getName());
        assertEquals(0.42f, PeerBadgeSnapshotExtractor.readFloat(unobfIr, unobfIrAlpha, null, 1f), 0.001f);

        // 2. R8 ImageReceiver with multiple floats safely avoids guessing a random float field
        //    and syncs alpha accurately through ImageReceiver#getAlpha()F (kept across R8 builds)
        R8ImageReceiver r8Ir = new R8ImageReceiver();
        assertNull(PeerBadgeSnapshotExtractor.resolveImageReceiverAlphaField(R8ImageReceiver.class));
        Method r8GetAlpha = PeerBadgeSnapshotExtractor.resolveImageReceiverAlphaGetter(R8ImageReceiver.class);
        assertNotNull(r8GetAlpha);
        assertEquals("getAlpha", r8GetAlpha.getName());
        assertEquals(0.35f, PeerBadgeSnapshotExtractor.readFloat(r8Ir, null, r8GetAlpha, 1f), 0.001f);

        // Unique View / RectF field-type fallbacks resolve obfuscated fields cleanly
        Field r8ParentView = PeerBadgeSnapshotExtractor.findMappedOrUniqueField(
                R8ImageReceiver.class, "ImageReceiver", "parentView", View.class);
        assertNotNull(r8ParentView);
        assertEquals("e", r8ParentView.getName());

        Field r8OrigRect = PeerBadgeSnapshotExtractor.findMappedOrUniqueField(
                R8MultiFloatAvatarStoryParams.class, "AvatarStoryParams", "originalAvatarRect", RectF.class);
        assertNotNull(r8OrigRect);
        assertEquals("F", r8OrigRect.getName());

        // 3. AvatarStoryParams alpha: unobfuscated direct name, unique-float fallback, and safe multi-float null
        UnobfAvatarStoryParams unobfParams = new UnobfAvatarStoryParams();
        Field unobfParamsAlpha = PeerBadgeSnapshotExtractor.resolveParamsAlphaField(UnobfAvatarStoryParams.class);
        assertNotNull(unobfParamsAlpha);
        assertEquals("alpha", unobfParamsAlpha.getName());
        assertEquals(0.6f, PeerBadgeSnapshotExtractor.readFloat(unobfParams, unobfParamsAlpha, null, 1f), 0.001f);

        UniqueFloatAvatarStoryParams uniqueParams = new UniqueFloatAvatarStoryParams();
        Field uniqueParamsAlpha = PeerBadgeSnapshotExtractor.resolveParamsAlphaField(UniqueFloatAvatarStoryParams.class);
        assertNotNull(uniqueParamsAlpha);
        assertEquals("u", uniqueParamsAlpha.getName());
        assertEquals(0.25f, PeerBadgeSnapshotExtractor.readFloat(uniqueParams, uniqueParamsAlpha, null, 1f), 0.001f);

        R8MultiFloatAvatarStoryParams r8Params = new R8MultiFloatAvatarStoryParams();
        assertNull(PeerBadgeSnapshotExtractor.resolveParamsAlphaField(R8MultiFloatAvatarStoryParams.class));
        assertEquals(1f, PeerBadgeSnapshotExtractor.readFloat(r8Params, null, null, 1f), 0.001f);

        // 4. When AutoMapping supplies R8 field mappings, MappedReflect resolves both fields directly
        ClientObfuscationData prevData = ObfuscationManager.peekCurrent();
        try {
            ClientObfuscationData mapped = ClientObfuscationData.parse(
                    "{\"fields\":["
                            + "{\"c\":\"ImageReceiver\",\"o\":\"overrideAlpha\",\"r\":\"e1\"},"
                            + "{\"c\":\"AvatarStoryParams\",\"o\":\"alpha\",\"r\":\"u\"}"
                            + "]}");
            assertNotNull(mapped);
            ObfuscationManager.setCurrentForTest(mapped);

            Field mappedIrAlpha = PeerBadgeSnapshotExtractor.resolveImageReceiverAlphaField(R8ImageReceiver.class);
            assertNotNull(mappedIrAlpha);
            assertEquals("e1", mappedIrAlpha.getName());
            assertEquals(0.35f, PeerBadgeSnapshotExtractor.readFloat(r8Ir, mappedIrAlpha, null, 1f), 0.001f);

            Field mappedParamsAlpha = PeerBadgeSnapshotExtractor.resolveParamsAlphaField(R8MultiFloatAvatarStoryParams.class);
            assertNotNull(mappedParamsAlpha);
            assertEquals("u", mappedParamsAlpha.getName());
            assertEquals(0.55f, PeerBadgeSnapshotExtractor.readFloat(r8Params, mappedParamsAlpha, null, 1f), 0.001f);
        } finally {
            ObfuscationManager.setCurrentForTest(prevData);
        }
    }

    @Test
    public void paidMessagesBadgeFormatsPerMessageLabelAndKeepsStarAmberStyle() {
        PeerSnapshot snap = new PeerSnapshot();
        snap.paidStars = 9700L;
        List<ResolvedBadge> pills = PeerBadgeResolver.resolveProfilePills(allEnabled(), snap);
        assertEquals(1, pills.size());
        ResolvedBadge paid = pills.get(0);
        assertEquals(PeerBadgeKind.PAID_MESSAGES, paid.kind);
        assertEquals(Glyph.STAR, paid.glyph);
        assertEquals(0xFFF59E0B, paid.color);
        assertEquals("9.7K", paid.dynamicLabel);

        assertEquals("9.7K/msg", PeerBadgeResolver.resolveDisplayLabel(
                paid, k -> Keys.PeerBadgePaidMessagesPerMsg.equals(k) ? "%s/msg" : k));
        assertEquals("9.7K/tin", PeerBadgeResolver.resolveDisplayLabel(
                paid, k -> Keys.PeerBadgePaidMessagesPerMsg.equals(k) ? "%s/tin" : k));
        assertEquals("9.7K/条", PeerBadgeResolver.resolveDisplayLabel(
                paid, k -> Keys.PeerBadgePaidMessagesPerMsg.equals(k) ? "%s/条" : k));
        assertEquals("9.7K/сообщ.", PeerBadgeResolver.resolveDisplayLabel(
                paid, k -> Keys.PeerBadgePaidMessagesPerMsg.equals(k) ? "%s/сообщ." : k));

        // Preview formatter uses the same localized template
        assertEquals("25/msg", PeerBadgeResolver.formatPaidMessagesLabel(
                "25", k -> Keys.PeerBadgePaidMessagesPerMsg.equals(k) ? "%s/msg" : k));

        // Safe fallbacks when translator is uninitialized, null, or returns an invalid format
        assertEquals("9.7K", PeerBadgeResolver.resolveDisplayLabel(paid, k -> k));
        assertEquals("9.7K", PeerBadgeResolver.resolveDisplayLabel(paid, null));
        assertEquals("9.7K", PeerBadgeResolver.resolveDisplayLabel(
                paid, k -> Keys.PeerBadgePaidMessagesPerMsg.equals(k) ? "%d/msg" : k));
    }

    @SuppressWarnings("unused")
    private static final class EmptyContactEntry {}

    @SuppressWarnings("unused")
    private static final class AmbiguousContactEntry {
        boolean a;
        boolean b;
    }

    @SuppressWarnings("unused")
    private static final class EmptyAdminRights {}

    @SuppressWarnings("unused")
    private static final class AmbiguousAdminRights {
        int a;
        int b;
    }

    @Test
    public void snapshotExtractorNegativeCachesMissingAndAmbiguousFieldsWithoutNpe() {
        assertFalse(PeerBadgeSnapshotExtractor.readTlContactMutual(new EmptyContactEntry()));
        assertFalse(PeerBadgeSnapshotExtractor.readTlContactMutual(new EmptyContactEntry()));
        assertFalse(PeerBadgeSnapshotExtractor.readTlContactMutual(new AmbiguousContactEntry()));
        assertFalse(PeerBadgeSnapshotExtractor.readTlContactMutual(new AmbiguousContactEntry()));

        // Missing/ambiguous flags field defaults conservatively to true (non-null admin_rights object)
        assertTrue(PeerBadgeSnapshotExtractor.hasActiveAdminRights(new EmptyAdminRights()));
        assertTrue(PeerBadgeSnapshotExtractor.hasActiveAdminRights(new EmptyAdminRights()));
        assertTrue(PeerBadgeSnapshotExtractor.hasActiveAdminRights(new AmbiguousAdminRights()));
        assertTrue(PeerBadgeSnapshotExtractor.hasActiveAdminRights(new AmbiguousAdminRights()));
    }
}
