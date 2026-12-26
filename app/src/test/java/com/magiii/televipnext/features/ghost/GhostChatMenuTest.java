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
}
