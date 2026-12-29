package com.magiii.televipnext.features.ghost;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GhostChatMenuTest {

    private static class FakeAvatarContainer {}

    private static final class AnonymousAvatarContainer extends FakeAvatarContainer {}

    @SuppressWarnings("unused")
    private static final class FakeCherrygramActionBar {
        private FakeAvatarContainer chatAvatarContainer;
        private FakeAvatarContainer chatAvatarContainer2;
        private FakeAvatarContainer cgMenuPillAvatarContainer;
        private Object cgMenuPillAvatar;
    }

    @SuppressWarnings("unused")
    private static final class FakeCherrygramHeaderItem {
        private boolean forceHidden;
    }

    @SuppressWarnings("unused")
    private static final class FakeStandardHeaderItem {}

    @SuppressWarnings("unused")
    private static final class FakeCherrygramAvatarContainer extends FakeAvatarContainer {
        private Object avatarOptionsMenuItem;
    }

    @SuppressWarnings("unused")
    private static final class FakeObfuscatedDualAvatarActionBar {
        private FakeAvatarContainer a;
        private FakeAvatarContainer b;
    }

    @SuppressWarnings("unused")
    private static final class FakeStandardActionBar {
        private FakeAvatarContainer chatAvatarContainer;
    }

    @Test
    public void detectsCherrygramCenteredSecondaryAvatarContainer() {
        FakeCherrygramActionBar bar = new FakeCherrygramActionBar();
        FakeAvatarContainer avatar = new AnonymousAvatarContainer();
        bar.chatAvatarContainer2 = avatar;

        assertTrue(GhostChatMenu.isCenteredSecondaryAvatarContainer(bar, avatar, 0));
        assertTrue(GhostChatMenu.isCenteredSecondaryAvatarContainer(bar, avatar, 40));
    }

    @Test
    public void preservesNormalClampingOnCherrygramLeftAnchoredAvatar() {
        FakeCherrygramActionBar bar = new FakeCherrygramActionBar();
        FakeAvatarContainer avatar = new AnonymousAvatarContainer();
        bar.chatAvatarContainer = avatar;

        assertFalse(GhostChatMenu.isCenteredSecondaryAvatarContainer(bar, avatar, 40));
    }

    @Test
    public void detectsObfuscatedSecondaryAvatarOnlyWhenRightMarginIsZero() {
        FakeObfuscatedDualAvatarActionBar bar = new FakeObfuscatedDualAvatarActionBar();
        FakeAvatarContainer avatar = new AnonymousAvatarContainer();
        bar.b = avatar;

        assertTrue(GhostChatMenu.isCenteredSecondaryAvatarContainer(bar, avatar, 0));
        assertFalse(GhostChatMenu.isCenteredSecondaryAvatarContainer(bar, avatar, 40));
    }

    @Test
    public void neverSkipsStandardSingleFieldActionBar() {
        FakeStandardActionBar bar = new FakeStandardActionBar();
        FakeAvatarContainer avatar = new AnonymousAvatarContainer();
        bar.chatAvatarContainer = avatar;

        assertFalse(GhostChatMenu.isCenteredSecondaryAvatarContainer(bar, avatar, 0));
        assertFalse(GhostChatMenu.isCenteredSecondaryAvatarContainer(bar, avatar, 40));
    }

    @Test
    public void suppressesBadgeInCherrygramCenteredGlassFloatingAvatarModeWhileTyping() {
        FakeCherrygramActionBar bar = new FakeCherrygramActionBar();
        FakeCherrygramAvatarContainer avatar = new FakeCherrygramAvatarContainer();
        FakeCherrygramHeaderItem header = new FakeCherrygramHeaderItem();
        header.forceHidden = true;
        avatar.avatarOptionsMenuItem = header;
        bar.chatAvatarContainer2 = avatar;
        bar.cgMenuPillAvatarContainer = avatar;
        bar.cgMenuPillAvatar = new Object();

        // Even when avatarContainer hasn't been bound yet or attachItem appears while typing, keep badge GONE.
        assertTrue(GhostChatMenu.shouldSuppressHeaderBadgeForFloatingAvatar(bar, avatar, 0, header, false));
        assertTrue(GhostChatMenu.shouldSuppressHeaderBadgeForFloatingAvatar(bar, null, 0, header, false));

        // Also suppress when Classic Center Title force-hides headerItem and routes overflow through avatar.
        bar.cgMenuPillAvatar = null;
        bar.cgMenuPillAvatarContainer = null;
        assertTrue(GhostChatMenu.shouldSuppressHeaderBadgeForFloatingAvatar(bar, avatar, 0, header, false));
    }

    @Test
    public void allowsBadgeInCherrygramNonCenteredOrSavedMessagesMode() {
        FakeCherrygramActionBar bar = new FakeCherrygramActionBar();
        FakeCherrygramAvatarContainer avatar = new FakeCherrygramAvatarContainer();
        FakeCherrygramHeaderItem header = new FakeCherrygramHeaderItem();
        header.forceHidden = false;
        avatar.avatarOptionsMenuItem = header;

        // Center Title OFF: left-anchored avatar, headerItem visible (idle) or hidden (typing -> attachItem fallback).
        bar.chatAvatarContainer = avatar;
        assertFalse(GhostChatMenu.shouldSuppressHeaderBadgeForFloatingAvatar(bar, avatar, 40, header, true));
        assertFalse(GhostChatMenu.shouldSuppressHeaderBadgeForFloatingAvatar(bar, avatar, 40, header, false));

        // Saved Messages with Center Title ON: chatAvatarContainer2 set, but no menu-pill avatar & forceHidden=false.
        bar.chatAvatarContainer = null;
        bar.chatAvatarContainer2 = avatar;
        assertFalse(GhostChatMenu.shouldSuppressHeaderBadgeForFloatingAvatar(bar, avatar, 0, header, true));
        assertFalse(GhostChatMenu.shouldSuppressHeaderBadgeForFloatingAvatar(bar, avatar, 0, header, false));
    }

    @Test
    public void suppressesObfuscatedFloatingAvatarAndPreservesStandardClients() {
        FakeObfuscatedDualAvatarActionBar obfBar = new FakeObfuscatedDualAvatarActionBar();
        FakeAvatarContainer obfAvatar = new AnonymousAvatarContainer();
        FakeStandardHeaderItem obfHeader = new FakeStandardHeaderItem();
        obfBar.b = obfAvatar;

        assertTrue(GhostChatMenu.shouldSuppressHeaderBadgeForFloatingAvatar(obfBar, obfAvatar, 0, obfHeader, false));
        assertFalse(GhostChatMenu.shouldSuppressHeaderBadgeForFloatingAvatar(obfBar, obfAvatar, 0, obfHeader, true));

        FakeStandardActionBar stdBar = new FakeStandardActionBar();
        FakeAvatarContainer stdAvatar = new AnonymousAvatarContainer();
        FakeStandardHeaderItem stdHeader = new FakeStandardHeaderItem();
        stdBar.chatAvatarContainer = stdAvatar;

        assertFalse(GhostChatMenu.shouldSuppressHeaderBadgeForFloatingAvatar(stdBar, stdAvatar, 0, stdHeader, false));
        assertFalse(GhostChatMenu.shouldSuppressHeaderBadgeForFloatingAvatar(stdBar, stdAvatar, 40, stdHeader, true));
    }
}
