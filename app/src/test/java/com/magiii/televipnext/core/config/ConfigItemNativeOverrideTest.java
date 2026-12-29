package com.magiii.televipnext.core.config;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.i18n.Keys;

import org.junit.After;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ConfigItemNativeOverrideTest {

    @After
    public void tearDown() {
        ConfigManager.setAllowNativeClientFeatures(false);
    }

    @Test
    public void nativeEquivalentItemRemainsToggleableInDefaultAndExperimentalModes() {
        ConfigManager.setAllowNativeClientFeatures(false);
        final int[] runCount = {0};
        ConfigItem item = new ConfigItem(ConfigItem.SWITCH, "HidePhone", true, () -> runCount[0]++);
        NativeFeatureTarget target = NativeFeatureTarget.fragment("com.example.NativeScreen").build();
        item.setNativeTarget(target);

        assertFalse(ConfigManager.isAllowNativeClientFeatures());
        assertTrue(item.hasNativeEquivalent());
        assertTrue(item.isEnable());

        item.run();
        assertEquals(1, runCount[0]);

        item.setEnable(false);
        assertFalse(item.isEnable());
        item.setEnable(true);
        assertTrue(item.isEnable());

        ConfigManager.setAllowNativeClientFeatures(true);
        assertTrue(ConfigManager.isAllowNativeClientFeatures());
        assertTrue(item.hasNativeEquivalent());
        assertTrue(item.isEnable());

        item.run();
        assertEquals(2, runCount[0]);
    }

    @Test
    public void expandableChildrenStayActiveWhilePreservingNativeEquivalentMetadata() {
        ConfigManager.setAllowNativeClientFeatures(false);
        NativeFeatureTarget target = NativeFeatureTarget.fragment("com.example.NativeTabs").build();

        ConfigItem childEnabled = new ConfigItem(ConfigItem.SWITCH, "HideBottomTabContacts", true, null)
                .setNativeTarget(target);
        ConfigItem childDisabled = new ConfigItem(ConfigItem.SWITCH, "HideBottomTabProfile", false, null)
                .setNativeTarget(target);
        ConfigItem parent = new ConfigItem(
                ConfigItem.EXPANDABLE_SWITCH,
                "BottomBarTabs",
                Arrays.asList(childEnabled, childDisabled));

        assertTrue(parent.hasAllSwitchChildrenNativeEquivalent());
        assertNotNull(parent.getUnifiedNativeEquivalentChildrenTarget());
        assertEquals(2, parent.getActiveSwitchChildCount());
        assertEquals(1, parent.getEnabledActiveSwitchChildCount());
        parent.syncEnableFromChildren();
        assertTrue(parent.isEnable());
    }

    @Test
    public void unsupportedChildIsDisabledAndExcludedFromExpandableCounts() {
        ConfigItem supportedEnabled = new ConfigItem(ConfigItem.SWITCH, "SupportedOn", true, null);
        ConfigItem unsupportedEnabled = new ConfigItem(ConfigItem.SWITCH, "UnsupportedOn", true, null)
                .supportedWhen(() -> false, Keys.DisablePredictiveBackRequiresAndroid14);

        assertFalse(unsupportedEnabled.isSupported());
        assertFalse(unsupportedEnabled.isEnable());
        assertEquals(Keys.DisablePredictiveBackRequiresAndroid14, unsupportedEnabled.getUnsupportedReasonKey());

        ConfigItem parent = new ConfigItem(
                ConfigItem.EXPANDABLE_SWITCH,
                "GesturesGroup",
                Arrays.asList(supportedEnabled, unsupportedEnabled));

        assertEquals(1, parent.getActiveSwitchChildCount());
        assertEquals(1, parent.getEnabledActiveSwitchChildCount());
        assertTrue(parent.isEnable());

        supportedEnabled.setEnable(false);
        parent.syncEnableFromChildren();
        assertEquals(0, parent.getEnabledActiveSwitchChildCount());
        assertFalse(parent.isEnable());
    }

    @Test
    public void lockedEnabledChildStaysOnIgnoresSetEnableAndCountsAsEnabled() {
        ConfigItem locked = new ConfigItem(ConfigItem.SWITCH, "HideUpdateApp", false, null)
                .lockedEnabledWhen(() -> true, Keys.HideUpdateAppLockedEmbedded);
        ConfigItem normal = new ConfigItem(ConfigItem.SWITCH, "QuietContactsNag", false, null);

        assertTrue(locked.isSupported());
        assertTrue(locked.isLockedEnabled());
        assertTrue(locked.isEnable());
        assertEquals(Keys.HideUpdateAppLockedEmbedded, locked.getLockedEnabledReasonKey());

        locked.setEnable(false);
        assertTrue(locked.isEnable());

        ConfigItem parent = new ConfigItem(
                ConfigItem.EXPANDABLE_SWITCH,
                "HidePrompts",
                Arrays.asList(locked, normal));
        assertEquals(2, parent.getActiveSwitchChildCount());
        assertEquals(1, parent.getEnabledActiveSwitchChildCount());
        assertTrue(parent.isEnable());
    }

    @Test
    public void registryHasAnyForClientMatchesClientsWithAndWithoutNativeFeatures() {
        ClientManager.Client[] noNativeClients = {
                ClientManager.Client.Telegram,
                ClientManager.Client.TelegramWeb,
                ClientManager.Client.TelegramBeta,
                ClientManager.Client.XPlus
        };
        for (ClientManager.Client client : noNativeClients) {
            assertFalse("Expected no native features for " + client,
                    NativeFeatureRegistry.hasAnyForClient(client));
        }

        ClientManager.Client[] nativeClients = {
                ClientManager.Client.Nagram,
                ClientManager.Client.NagramXF,
                ClientManager.Client.Nekogram,
                ClientManager.Client.Momogram,
                ClientManager.Client.ExteraGram,
                ClientManager.Client.Cherrygram,
                ClientManager.Client.forkgram,
                ClientManager.Client.forkgramBeta,
                ClientManager.Client.ForkgramClassic,
                ClientManager.Client.TelegramPlus,
                ClientManager.Client.Telegraph,
                ClientManager.Client.iMe,
                ClientManager.Client.iMeWeb,
                ClientManager.Client.Mercurygram,
                ClientManager.Client.EntinyGram,
                ClientManager.Client.AyuGram,
                ClientManager.Client.NagramXTurbo,
                ClientManager.Client.Hihigram,
                ClientManager.Client.Nullgram,
                ClientManager.Client.Nicegram,
                ClientManager.Client.Turrit
        };
        for (ClientManager.Client client : nativeClients) {
            assertTrue("Expected native features for " + client,
                    NativeFeatureRegistry.hasAnyForClient(client));
        }
    }

    @Test
    public void disableTeleVipItemsForTargetDisablesAllItemsSharingNativeTarget() {
        NativeFeatureTarget sharedStories = NativeFeatureTarget.fragment("com.example.Stories").build();
        NativeFeatureTarget otherTarget = NativeFeatureTarget.fragment("com.example.Other").build();

        ConfigItem storyA = new ConfigItem(ConfigItem.SWITCH, Keys.HideStoriesChatList, true, null)
                .setNativeTarget(sharedStories);
        ConfigItem storyB = new ConfigItem(ConfigItem.SWITCH, Keys.HideStoriesRings, true, null)
                .setNativeTarget(sharedStories);
        ConfigItem unrelated = new ConfigItem(ConfigItem.SWITCH, Keys.HideTyping, true, null)
                .setNativeTarget(otherTarget);

        ConfigItem childA = new ConfigItem(ConfigItem.SWITCH, Keys.HideStoriesProfile, true, null)
                .setNativeTarget(sharedStories);
        ConfigItem childKeep = new ConfigItem(ConfigItem.SWITCH, Keys.HideOnline, true, null)
                .setNativeTarget(otherTarget);
        ConfigItem group = new ConfigItem(
                ConfigItem.EXPANDABLE_SWITCH, "GroupKey", Arrays.asList(childA, childKeep));
        group.syncEnableFromChildren();

        List<ConfigItem> roots = Arrays.asList(storyA, storyB, unrelated, group);
        Set<String> affected = ConfigManager.disableTeleVipItemsForTarget(roots, sharedStories);

        assertFalse(storyA.isEnable());
        assertFalse(storyB.isEnable());
        assertFalse(childA.isEnable());
        assertTrue(unrelated.isEnable());
        assertTrue(childKeep.isEnable());
        assertTrue(group.isEnable());

        assertTrue(affected.contains(Keys.HideStoriesChatList));
        assertTrue(affected.contains(Keys.HideStoriesRings));
        assertTrue(affected.contains(Keys.HideStoriesProfile));
        assertTrue(affected.contains("GroupKey"));
        assertFalse(affected.contains(Keys.HideTyping));
        assertFalse(affected.contains(Keys.HideOnline));
    }

    @Test
    public void reconcileMutualExclusionDisablesTeleVipDuplicateWhenNormalAndAllowsBothInExperimental() {
        NativeFeatureTarget nativeOnTarget = NativeFeatureTarget.fragment("com.example.On").build();
        NativeFeatureTarget nativeOffTarget = NativeFeatureTarget.fragment("com.example.Off").build();
        NativeFeatureTarget nativeUnknownTarget = NativeFeatureTarget.fragment("com.example.Unknown").build();

        ConfigItem conflictSwitch = new ConfigItem(ConfigItem.SWITCH, Keys.HideTyping, true, null)
                .setNativeTarget(nativeOnTarget);
        ConfigItem safeOffSwitch = new ConfigItem(ConfigItem.SWITCH, Keys.HideOnline, true, null)
                .setNativeTarget(nativeOffTarget);
        ConfigItem safeUnknownSwitch = new ConfigItem(ConfigItem.SWITCH, Keys.HideProxySponsor, true, null)
                .setNativeTarget(nativeUnknownTarget);
        final int[] phoneMode = {1};
        ConfigItem inlineConflict = new ConfigItem(ConfigItem.PICKER, Keys.HidePhone) {
            @Override
            public int getIntValue() {
                return phoneMode[0];
            }

            @Override
            public void setIntValue(int value) {
                phoneMode[0] = value;
            }
        }.setNativeTarget(nativeOnTarget);
        ConfigItem childConflict = new ConfigItem(ConfigItem.SWITCH, Keys.HideSeenPrivateChat, true, null)
                .setNativeTarget(nativeOnTarget);
        ConfigItem group = new ConfigItem(
                ConfigItem.EXPANDABLE_SWITCH, Keys.HideSeen, Collections.singletonList(childConflict));
        group.syncEnableFromChildren();

        List<ConfigItem> roots = Arrays.asList(
                conflictSwitch, safeOffSwitch, safeUnknownSwitch, inlineConflict, group);

        // Experimental ON: allow both TeleVip and native simultaneously (no auto-disable)
        ConfigManager.setAllowNativeClientFeatures(true);
        Set<String> experimentalDisabled = ConfigManager.reconcileMutualExclusion(roots, t ->
                t == nativeOnTarget ? Boolean.TRUE : (t == nativeOffTarget ? Boolean.FALSE : null));
        assertTrue(experimentalDisabled.isEmpty());
        assertTrue(conflictSwitch.isEnable());
        assertEquals(1, inlineConflict.getIntValue());
        assertTrue(childConflict.isEnable());
        assertTrue(group.isEnable());

        // Normal mode (Experimental OFF): auto-disable TeleVip duplicates where native is ON
        ConfigManager.setAllowNativeClientFeatures(false);
        Set<String> normalDisabled = ConfigManager.reconcileMutualExclusion(roots, t ->
                t == nativeOnTarget ? Boolean.TRUE : (t == nativeOffTarget ? Boolean.FALSE : null));
        assertFalse(conflictSwitch.isEnable());
        assertEquals(0, inlineConflict.getIntValue());
        assertFalse(childConflict.isEnable());
        assertFalse(group.isEnable());
        assertTrue(safeOffSwitch.isEnable());
        assertTrue(safeUnknownSwitch.isEnable());

        assertTrue(normalDisabled.contains(Keys.HideTyping));
        assertTrue(normalDisabled.contains(Keys.HidePhone));
        assertTrue(normalDisabled.contains(Keys.HideSeenPrivateChat));
        assertTrue(normalDisabled.contains(Keys.HideSeen));
        assertFalse(normalDisabled.contains(Keys.HideOnline));
        assertFalse(normalDisabled.contains(Keys.HideProxySponsor));
    }

    @Test
    public void nagramTargetsHaveAccurateDestinationsAndFallbacks() {
        String[] allNagramKeys = {
                Keys.HideSeenPrivateChat, Keys.HideSeenChannel, Keys.MarkReadAfterSend,
                Keys.HideTyping, Keys.HideStoryView, Keys.HideOnline,
                Keys.HidePhone, Keys.HideStoriesChatList, Keys.HideStoriesRings,
                Keys.HideStoriesProfile, Keys.DisableStoriesPosting, Keys.ShowMessageID,
                Keys.DownloadSpeed, Keys.UploadSpeed, Keys.HideNewChatButton,
                Keys.HideProxySponsor, Keys.ShowUserID,
                Keys.DisableNumberRounding, Keys.AlwaysShowDownloads, Keys.DisableNextChannel
        };
        for (String key : allNagramKeys) {
            assertNotNull("Expected Nagram target for " + key,
                    NativeFeatureRegistry.resolve(ClientManager.Client.Nagram, key));
        }

        NativeFeatureTarget sponsorTarget = NativeFeatureRegistry.resolve(
                ClientManager.Client.Nagram, Keys.HideProxySponsor);
        assertEquals("tw.nekomimi.nekogram.settings.NekoExperimentalSettingsActivity", sponsorTarget.targetClassName);
        assertEquals("Nagram > Experimental", sponsorTarget.sectionHint);

        NativeFeatureTarget markReadTarget = NativeFeatureRegistry.resolve(
                ClientManager.Client.Nagram, Keys.MarkReadAfterSend);
        assertEquals("MarkReadAfterAction", markReadTarget.rowStringResKeys[0]);
        assertEquals("Nagram > Experimental > Ghost Mode", markReadTarget.sectionHint);
        assertEquals("tw.nekomimi.nekogram.settings.GhostModeActivity", markReadTarget.targetClassName);
    }

    @Test
    public void nagramXfMarksLocalPremiumAndUnlimitedPinnedAsNative() {
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.NagramXF, Keys.LocalPremium));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.NagramXF, Keys.UnlimitedPinnedChats));
        assertNull(NativeFeatureRegistry.resolve(ClientManager.Client.NagramXF, Keys.CustomDefaultFolder));
    }

    @Test
    public void intBackedTextItemLiquidGlassDisablesCleanlyInMutualExclusion() {
        NativeFeatureTarget nativeGlassTarget = NativeFeatureTarget.fragment("com.example.GlassSettings").build();
        final int[] glassMode = {2};
        ConfigItem liquidGlassItem = new ConfigItem(ConfigItem.PICKER, Keys.LiquidGlass) {
            @Override
            public int getIntValue() {
                return glassMode[0];
            }

            @Override
            public void setIntValue(int value) {
                glassMode[0] = value;
            }
        }.setNativeTarget(nativeGlassTarget);

        assertTrue(NativeMutualExclusionEngine.isItemActive(liquidGlassItem));
        assertEquals(2, liquidGlassItem.getIntValue());

        ConfigManager.setAllowNativeClientFeatures(false);
        Set<String> disabled = ConfigManager.reconcileMutualExclusion(
                Collections.singletonList(liquidGlassItem), t -> Boolean.TRUE);
        assertTrue(disabled.contains(Keys.LiquidGlass));
        assertEquals(0, liquidGlassItem.getIntValue());
        assertFalse(NativeMutualExclusionEngine.isItemActive(liquidGlassItem));
    }

    @Test
    public void moduleItemDelegatesActiveCheckAndDisableActionInMutualExclusion() {
        NativeFeatureTarget nativeTarget = NativeFeatureTarget.fragment("com.example.MockModuleSettings").build();
        boolean[] active = {true};
        ConfigItem moduleItem = ConfigItem.module("MockModule", () -> active[0], null)
                .onDisable(() -> active[0] = false)
                .setNativeTarget(nativeTarget);

        assertTrue(NativeMutualExclusionEngine.isItemActive(moduleItem));
        assertTrue(moduleItem.isEnable());

        ConfigManager.setAllowNativeClientFeatures(false);
        Set<String> disabled = ConfigManager.reconcileMutualExclusion(
                Collections.singletonList(moduleItem), t -> Boolean.TRUE);
        assertTrue(disabled.contains("MockModule"));
        assertFalse(active[0]);
        assertFalse(NativeMutualExclusionEngine.isItemActive(moduleItem));
    }

    @Test
    public void entinyGramMarksNativeDuplicatesAndKeepsExclusiveFeaturesActive() {
        String[] nativeKeys = {
                Keys.HideSeenPrivateChat, Keys.HideSeenChannel,
                Keys.ShowDeletedPrivate, Keys.HideUpdateApp,
                Keys.LocalPremium, Keys.UnlockContentSaving,
                Keys.BottomBarTabs, Keys.AlwaysShowDownloads,
                Keys.MessageFilters, Keys.DisableNextChannel,
                Keys.DisableNextTopic, Keys.RevealSpoilers
        };
        for (String key : nativeKeys) {
            NativeFeatureTarget target = NativeFeatureRegistry.resolve(ClientManager.Client.EntinyGram, key);
            assertNotNull("Expected entinyGram target for " + key, target);
            assertEquals(NativeFeatureTarget.LaunchMode.ENTINY_REGISTRY, target.launchMode);
            assertNotNull(target.fallbackTarget);
        }

        String[] exclusiveKeys = {
                Keys.MediaFileSize, Keys.ShowMessageID,
                Keys.DisableStoriesPosting, Keys.AlwaysShowProxy, Keys.Calendar,
                Keys.ForwardAttribution, Keys.FixTLError,
                Keys.CustomDefaultFolder
        };
        for (String key : exclusiveKeys) {
            assertNull("Expected TeleVip-exclusive feature active for " + key,
                    NativeFeatureRegistry.resolve(ClientManager.Client.EntinyGram, key));
        }
    }

    @Test
    public void showUserIdClassifiesToggleableClientsAsNativeAndAutomaticClientsAsActive() {
        ClientManager.Client[] toggleableClients = {
                ClientManager.Client.Cherrygram,
                ClientManager.Client.ExteraGram,
                ClientManager.Client.AyuGram,
                ClientManager.Client.Nagram,
                ClientManager.Client.NagramXF,
                ClientManager.Client.NagramXTurbo,
                ClientManager.Client.Hihigram,
                ClientManager.Client.Nekogram,
                ClientManager.Client.Momogram,
                ClientManager.Client.iMe,
                ClientManager.Client.iMeWeb,
                ClientManager.Client.TelegramPlus,
                ClientManager.Client.EntinyGram,
                ClientManager.Client.Nicegram
        };
        for (ClientManager.Client client : toggleableClients) {
            NativeFeatureTarget target = NativeFeatureRegistry.resolve(client, Keys.ShowUserID);
            assertNotNull("Expected toggleable ShowUserID registered for " + client, target);
            assertTrue("Expected jumpable ShowUserID target for " + client, target.isJumpable());
        }

        // Boolean-backed toggleable clients expose a full toggle NativeConfigBinding
        for (ClientManager.Client client : new ClientManager.Client[]{
                ClientManager.Client.Cherrygram,
                ClientManager.Client.Nagram,
                ClientManager.Client.Momogram,
                ClientManager.Client.TelegramPlus,
                ClientManager.Client.Nicegram
        }) {
            NativeFeatureTarget target = NativeFeatureRegistry.resolve(client, Keys.ShowUserID);
            assertNotNull("Expected NativeConfigBinding for " + client, target.nativeConfigBinding);
            assertTrue("Expected full toggle binding for " + client, target.nativeConfigBinding.supportsEnable());
        }

        // Multi-mode (int/enum) clients support read + quick-disable (tap-to-open when OFF)
        for (ClientManager.Client client : new ClientManager.Client[]{
                ClientManager.Client.ExteraGram,
                ClientManager.Client.AyuGram,
                ClientManager.Client.NagramXF,
                ClientManager.Client.NagramXTurbo,
                ClientManager.Client.Hihigram,
                ClientManager.Client.Nekogram,
                ClientManager.Client.iMe,
                ClientManager.Client.iMeWeb,
                ClientManager.Client.EntinyGram
        }) {
            NativeFeatureTarget target = NativeFeatureRegistry.resolve(client, Keys.ShowUserID);
            assertNotNull("Expected NativeConfigBinding for multi-mode " + client, target.nativeConfigBinding);
            assertFalse("Expected quick-enable unsupported for multi-mode " + client, target.nativeConfigBinding.supportsEnable());
        }

        // Automatic / always-on clients and official Telegram stay active in TeleVip Next (not native-locked)
        ClientManager.Client[] activeClients = {
                ClientManager.Client.Telegram,
                ClientManager.Client.TelegramWeb,
                ClientManager.Client.TelegramBeta,
                ClientManager.Client.forkgram,
                ClientManager.Client.Turrit,
                ClientManager.Client.Telegraph,
                ClientManager.Client.XPlus,
                ClientManager.Client.Mercurygram,
                ClientManager.Client.Nullgram
        };
        for (ClientManager.Client client : activeClients) {
            assertNull("Expected ShowUserID active (not native-locked) for " + client,
                    NativeFeatureRegistry.resolve(client, Keys.ShowUserID));
        }
    }

    @Test
    public void resolveAvailableTargetFiltersMissingFragmentClassesAndFallsBack() {
        ClassLoader cl = ConfigItemNativeOverrideTest.class.getClassLoader();
        NativeFeatureTarget missingOnly = NativeFeatureTarget.fragment("com.example.DoesNotExist")
                .build();
        assertNull(NativeMutualExclusionEngine.resolveAvailableTarget(missingOnly, cl));

        NativeFeatureTarget present = NativeFeatureTarget.fragment(ConfigItemNativeOverrideTest.class.getName())
                .build();
        assertEquals(present, NativeMutualExclusionEngine.resolveAvailableTarget(present, cl));

        NativeFeatureTarget fallbackToPresent = NativeFeatureTarget.fragment("com.example.DoesNotExist")
                .fallback(present)
                .build();
        assertEquals(present, NativeMutualExclusionEngine.resolveAvailableTarget(fallbackToPresent, cl));

        // Registry launch modes also validate registry class existence and fall back cleanly
        NativeFeatureTarget missingRegistry = NativeFeatureTarget.exteraRegistry("hideStories")
                .fallback(present)
                .build();
        assertEquals(present, NativeMutualExclusionEngine.resolveAvailableTarget(missingRegistry, cl));
    }

    @Test
    public void unifiedNativeChildrenTargetRejectsDistinctBindingsSharingSameDestination() {
        NativeFeatureTarget child1Target = NativeFeatureTarget.entinyRegistry("hide-stories")
                .nativeConfig(NativeConfigBinding.inuConfigItem("desu.inugram.InuConfig", "hide_stories"))
                .build();
        NativeFeatureTarget child2Target = NativeFeatureTarget.entinyRegistry("hide-stories")
                .nativeConfig(NativeConfigBinding.inuConfigItem("desu.inugram.InuConfig", "hide_story_avatars"))
                .build();

        ConfigItem child1 = new ConfigItem(ConfigItem.SWITCH, Keys.HideStoriesChatList, true, null)
                .setNativeTarget(child1Target);
        ConfigItem child2 = new ConfigItem(ConfigItem.SWITCH, Keys.HideStoriesRings, true, null)
                .setNativeTarget(child2Target);
        ConfigItem parent = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.HideStories,
                Arrays.asList(child1, child2));

        assertTrue(child1Target.hasSameDestination(child2Target));
        assertNull(parent.getUnifiedNativeEquivalentChildrenTarget());
    }

    @Test
    public void nativeZalgoFilterRegisteredForAllSevenSupportingClients() {
        ClientManager.Client[] withNativeZalgo = {
                ClientManager.Client.ExteraGram,
                ClientManager.Client.AyuGram,
                ClientManager.Client.Nagram,
                ClientManager.Client.NagramXF,
                ClientManager.Client.Hihigram,
                ClientManager.Client.NagramXTurbo,
                ClientManager.Client.EntinyGram
        };
        for (ClientManager.Client c : withNativeZalgo) {
            NativeFeatureTarget target = NativeFeatureRegistry.resolve(c, Keys.FilterZalgoText);
            assertNotNull("Expected native FilterZalgoText for " + c, target);
            assertNotNull("Expected native config binding for " + c, target.nativeConfigBinding);
        }

        ClientManager.Client[] withoutNativeZalgo = {
                ClientManager.Client.Telegram,
                ClientManager.Client.Cherrygram,
                ClientManager.Client.Nekogram,
                ClientManager.Client.Momogram,
                ClientManager.Client.Nullgram,
                ClientManager.Client.Telegraph
        };
        for (ClientManager.Client c : withoutNativeZalgo) {
            assertNull("Unexpected native FilterZalgoText for " + c,
                    NativeFeatureRegistry.resolve(c, Keys.FilterZalgoText));
        }
    }

    @Test
    public void forkgramFamilyResolvesVerifiedNativeSettings() {
        NativeFeatureTarget classicTabs = NativeFeatureRegistry.resolve(
                ClientManager.Client.ForkgramClassic, Keys.BottomBarTabs);
        assertNotNull(classicTabs);
        assertEquals("ShowBottomTabs", classicTabs.rowStringResKeys[0]);
        assertEquals("HideContactsTab", classicTabs.rowStringResKeys[1]);
        assertEquals("HideNewsTab", classicTabs.rowStringResKeys[2]);
        assertNull(classicTabs.nativeConfigBinding);

        for (ClientManager.Client modern : new ClientManager.Client[]{
                ClientManager.Client.forkgram, ClientManager.Client.forkgramBeta}) {
            NativeFeatureTarget modernTabs = NativeFeatureRegistry.resolve(modern, Keys.BottomBarTabs);
            assertNotNull(modernTabs);
            assertEquals("HideContactsTab", modernTabs.rowStringResKeys[0]);
            assertEquals("HideNewsTab", modernTabs.rowStringResKeys[1]);
            assertNull(modernTabs.nativeConfigBinding);
            assertNotNull(NativeFeatureRegistry.resolve(modern, Keys.HideUpdateApp));
        }
        assertNull(NativeFeatureRegistry.resolve(ClientManager.Client.ForkgramClassic, Keys.HideUpdateApp));

        for (ClientManager.Client c : new ClientManager.Client[]{
                ClientManager.Client.forkgram,
                ClientManager.Client.forkgramBeta,
                ClientManager.Client.ForkgramClassic}) {
            NativeFeatureTarget pins = NativeFeatureRegistry.resolve(c, Keys.UnlimitedPinnedChats);
            assertNotNull(pins);
            assertNotNull(pins.nativeConfigBinding);
            assertEquals("syncPins", pins.nativeConfigBinding.prefKey);
            assertTrue(pins.nativeConfigBinding.defaultValue);
            assertTrue(pins.nativeConfigBinding.inverted);

            NativeFeatureTarget banners = NativeFeatureRegistry.resolve(c, Keys.HidePromoBanners);
            assertNotNull(banners);
            assertNotNull(banners.nativeConfigBinding);
            assertEquals("hideInAppHints", banners.nativeConfigBinding.prefKey);
            assertFalse(banners.nativeConfigBinding.defaultValue);

            NativeFeatureTarget folder = NativeFeatureRegistry.resolve(c, Keys.CustomDefaultFolder);
            assertNotNull(folder);
            assertNotNull(folder.nativeConfigBinding);
            assertEquals("defaultFolderId", folder.nativeConfigBinding.prefKey);
            assertEquals(-1, folder.nativeConfigBinding.offIntValue);

            NativeFeatureTarget title = NativeFeatureRegistry.resolve(c, Keys.CustomAppTitle);
            assertNotNull(title);
            assertNotNull(title.nativeConfigBinding);
            assertEquals("forkCustomTitle", title.nativeConfigBinding.prefKey);
            assertEquals(NativeConfigBinding.Kind.SHARED_PREFS_STRING_CLEAR, title.nativeConfigBinding.kind);
        }

        // String-backed CustomAppTitle picker participates cleanly in mutual exclusion
        NativeFeatureTarget titleTarget = NativeFeatureRegistry.resolve(
                ClientManager.Client.ForkgramClassic, Keys.CustomAppTitle);
        final String[] customTitleVal = {"My Telegram"};
        ConfigItem titleItem = new ConfigItem(ConfigItem.PICKER, Keys.CustomAppTitle) {
            @Override
            public String getStringValue() {
                return customTitleVal[0];
            }

            @Override
            public void setStringValue(String value) {
                customTitleVal[0] = value;
            }
        }.setNativeTarget(titleTarget);

        assertTrue(NativeMutualExclusionEngine.isItemActive(titleItem));
        ConfigManager.setAllowNativeClientFeatures(false);
        Set<String> disabled = ConfigManager.reconcileMutualExclusion(
                Collections.singletonList(titleItem), t -> Boolean.TRUE);
        assertTrue(disabled.contains(Keys.CustomAppTitle));
        assertEquals("", customTitleVal[0]);
        assertFalse(NativeMutualExclusionEngine.isItemActive(titleItem));
    }

    @Test
    public void cherrygramTargetsSupportSplitScreensWithLegacyFallbackAndRetainBindings() {
        ClientManager.Client cg = ClientManager.Client.Cherrygram;
        String profiles = "uz.unnarsx.cherrygram.preferences.ProfilesPreferencesEntry";
        String msgBubbles = "uz.unnarsx.cherrygram.preferences.MessageBubblesPreferencesEntry";
        String legacy = "uz.unnarsx.cherrygram.preferences.MessagesAndProfilesPreferencesEntry";

        NativeFeatureTarget hidePhone = NativeFeatureRegistry.resolve(cg, Keys.HidePhone);
        assertNotNull(hidePhone);
        assertEquals(profiles, hidePhone.targetClassName);
        assertNotNull(hidePhone.fallbackTarget);
        assertEquals(legacy, hidePhone.fallbackTarget.targetClassName);
        assertNotNull(hidePhone.nativeConfigBinding);
        assertEquals(NativeConfigBinding.Kind.CHERRYGRAM_DELEGATE, hidePhone.nativeConfigBinding.kind);

        NativeFeatureTarget showId = NativeFeatureRegistry.resolve(cg, Keys.ShowUserID);
        assertNotNull(showId);
        assertEquals(profiles, showId.targetClassName);
        assertNotNull(showId.fallbackTarget);
        assertEquals(legacy, showId.fallbackTarget.targetClassName);
        assertNotNull(showId.nativeConfigBinding);
        assertEquals(NativeConfigBinding.Kind.CHERRYGRAM_DELEGATE, showId.nativeConfigBinding.kind);

        NativeFeatureTarget fwdDate = NativeFeatureRegistry.resolve(cg, Keys.ShowForwardedDate);
        assertNotNull(fwdDate);
        assertEquals(msgBubbles, fwdDate.targetClassName);
        assertNotNull(fwdDate.fallbackTarget);
        assertEquals(legacy, fwdDate.fallbackTarget.targetClassName);
        assertNotNull(fwdDate.nativeConfigBinding);
        assertEquals("CP_ForwardMsgDate", fwdDate.nativeConfigBinding.prefKey);
    }

    @Test
    public void defaultVideoQualityRegistersAllElevenClientsWithNativeSetting() {
        ClientManager.Client[] supported = {
                ClientManager.Client.Nagram,
                ClientManager.Client.NagramXF,
                ClientManager.Client.Hihigram,
                ClientManager.Client.NagramXTurbo,
                ClientManager.Client.ExteraGram,
                ClientManager.Client.AyuGram,
                ClientManager.Client.Nekogram,
                ClientManager.Client.Momogram,
                ClientManager.Client.EntinyGram,
                ClientManager.Client.Turrit,
                ClientManager.Client.TelegramPlus
        };
        for (ClientManager.Client c : supported) {
            NativeFeatureTarget t = NativeFeatureRegistry.resolve(c, Keys.PlaybackDefaultVideoQuality);
            assertNotNull("Expected native video quality target for " + c, t);
            assertTrue("Expected jumpable target for " + c, t.isJumpable());
            assertNotNull("Expected sectionHint for " + c, t.sectionHint);
            assertFalse("Expected non-blank sectionHint for " + c, t.sectionHint.trim().isEmpty());
        }

        // Spot-check exact verified destinations
        NativeFeatureTarget nagram = NativeFeatureRegistry.resolve(
                ClientManager.Client.Nagram, Keys.PlaybackDefaultVideoQuality);
        assertEquals("tw.nekomimi.nekogram.settings.NekoGeneralSettingsActivity", nagram.targetClassName);
        assertEquals("DefaultHlsVideoQuality", nagram.nativeScrollKey);

        NativeFeatureTarget extera = NativeFeatureRegistry.resolve(
                ClientManager.Client.ExteraGram, Keys.PlaybackDefaultVideoQuality);
        assertEquals(NativeFeatureTarget.LaunchMode.EXTERA_REGISTRY, extera.launchMode);
        assertEquals("preferOriginalQuality", extera.nativeScrollKey);
        assertEquals("com.exteragram.messenger.preferences.chats.ChatsPreferencesActivity",
                extera.fallbackTarget.targetClassName);

        NativeFeatureTarget neko = NativeFeatureRegistry.resolve(
                ClientManager.Client.Nekogram, Keys.PlaybackDefaultVideoQuality);
        assertEquals("tw.nekomimi.nekogram.settings.NekoChatSettingsActivity", neko.targetClassName);
        assertEquals("preferOriginalQuality", neko.nativeScrollKey);

        NativeFeatureTarget momo = NativeFeatureRegistry.resolve(
                ClientManager.Client.Momogram, Keys.PlaybackDefaultVideoQuality);
        assertEquals("moe.hx030.momogram.settings.MomoChatSettingsActivity", momo.targetClassName);
        assertEquals("ChooseBestVideoQualityByDefault", momo.nativeScrollKey);

        NativeFeatureTarget entiny = NativeFeatureRegistry.resolve(
                ClientManager.Client.EntinyGram, Keys.PlaybackDefaultVideoQuality);
        assertEquals(NativeFeatureTarget.LaunchMode.ENTINY_REGISTRY, entiny.launchMode);
        assertEquals("play-original-video", entiny.nativeScrollKey);

        NativeFeatureTarget turrit = NativeFeatureRegistry.resolve(
                ClientManager.Client.Turrit, Keys.PlaybackDefaultVideoQuality);
        assertEquals("org.telegram.ui.QualitySettingsActivity", turrit.targetClassName);

        NativeFeatureTarget plus = NativeFeatureRegistry.resolve(
                ClientManager.Client.TelegramPlus, Keys.PlaybackDefaultVideoQuality);
        assertEquals("org.telegram.plus.PlusSettingsActivity", plus.targetClassName);
        assertEquals("originalVideoQualityByDef", plus.nativeConfigBinding.prefKey);

        // Clients without native HLS video quality setting return null
        ClientManager.Client[] unsupported = {
                ClientManager.Client.Telegram,
                ClientManager.Client.TelegramBeta,
                ClientManager.Client.TelegramWeb,
                ClientManager.Client.Cherrygram,
                ClientManager.Client.forkgram,
                ClientManager.Client.Nullgram,
                ClientManager.Client.Nicegram,
                ClientManager.Client.iMe,
                ClientManager.Client.Telegraph,
                ClientManager.Client.Mercurygram,
                ClientManager.Client.XPlus
        };
        for (ClientManager.Client c : unsupported) {
            assertNull("Unexpected native video quality target for " + c,
                    NativeFeatureRegistry.resolve(c, Keys.PlaybackDefaultVideoQuality));
        }
    }
}
