package com.magiii.televipnext.telegram.clients;

import com.magiii.televipnext.core.config.NativeFeatureRegistry;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.utils.Utils;

import org.junit.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ClientManagerTest {
    @Test
    public void nekogramBookmarkGateExcludesOtherClientsAndUnknownPackages() {
        String original = Utils.pkgName;
        try {
            for (ClientManager.Client client : ClientManager.Client.values()) {
                Utils.pkgName = client.getPackageName();
                assertEquals(client == ClientManager.Client.Nekogram,
                        ClientManager.is(ClientManager.Client.Nekogram));
            }
            Utils.pkgName = "com.example.unknown";
            assertFalse(ClientManager.is(ClientManager.Client.Nekogram));
            Utils.pkgName = null;
            assertFalse(ClientManager.is(ClientManager.Client.Nekogram));
        } finally {
            Utils.pkgName = original;
        }
    }


    @Test
    public void supportedClientsCoverEveryEnumWithoutDuplicatesOrBlankFields() {
        List<ClientManager.Client> official = ClientManager.getSupportedClients(true);
        List<ClientManager.Client> thirdParty = ClientManager.getSupportedClients(false);

        assertEquals(3, official.size());
        assertEquals(ClientManager.Client.Telegram, official.get(0));
        assertEquals(ClientManager.Client.TelegramWeb, official.get(1));
        assertEquals(ClientManager.Client.TelegramBeta, official.get(2));

        assertEquals(ClientManager.Client.values().length, official.size() + thirdParty.size());

        Set<String> pkgs = new HashSet<>();
        for (ClientManager.Client c : ClientManager.Client.values()) {
            assertFalse("Blank package for " + c.name(), c.getPackageName().trim().isEmpty());
            assertFalse("Blank displayName for " + c.name(), c.getDisplayName().trim().isEmpty());
            assertTrue("Duplicate package: " + c.getPackageName(), pkgs.add(c.getPackageName()));
            assertFalse("maxTestedVersion must not retain v prefix for " + c.name(),
                    c.getMaxTestedVersion().startsWith("v") || c.getMaxTestedVersion().startsWith("V"));
        }

        // Verify third-party list is sorted case-insensitively by display name
        for (int i = 1; i < thirdParty.size(); i++) {
            String prev = thirdParty.get(i - 1).getDisplayName().toLowerCase(Locale.ROOT);
            String curr = thirdParty.get(i).getDisplayName().toLowerCase(Locale.ROOT);
            assertTrue("Expected alphabetical order: " + prev + " <= " + curr, prev.compareTo(curr) <= 0);
        }
    }

    @Test
    public void normalizeVersionStripsPrefixAndWhitespace() {
        assertEquals("13.4.0", ClientManager.normalizeVersion("v13.4.0"));
        assertEquals("13.4.0", ClientManager.normalizeVersion(" V 13.4.0 "));
        assertEquals("13.2.2.2", ClientManager.normalizeVersion("13.2.2.2"));
        assertEquals("", ClientManager.normalizeVersion("  "));
        assertEquals("", ClientManager.normalizeVersion(null));
    }

    @Test
    public void verifiedMaxVersionsMatchDocumentedClients() {
        assertEquals("13.4.6", ClientManager.Client.Telegram.getMaxTestedVersion());
        assertEquals("13.4.6", ClientManager.Client.TelegramWeb.getMaxTestedVersion());
        assertEquals("13.5.0", ClientManager.Client.TelegramBeta.getMaxTestedVersion());
        assertEquals("13.4.6.2", ClientManager.Client.TelegramPlus.getMaxTestedVersion());
        assertEquals("13.4.6", ClientManager.Client.Nagram.getMaxTestedVersion());
        assertEquals("13.4.6", ClientManager.Client.Cherrygram.getMaxTestedVersion());
        assertEquals("13.4.6", ClientManager.Client.Nekogram.getMaxTestedVersion());
        assertEquals("13.4.6.2", ClientManager.Client.Telegraph.getMaxTestedVersion());
        assertEquals("13.4.7.0", ClientManager.Client.forkgram.getMaxTestedVersion());
        assertEquals("13.4.7.0", ClientManager.Client.forkgramBeta.getMaxTestedVersion());
        assertEquals("org.forkclient.messenger.beta", ClientManager.Client.forkgramBeta.getPackageName());
        assertEquals("13.3.19.0", ClientManager.Client.ForkgramClassic.getMaxTestedVersion());
        assertEquals("org.forkgram.classic", ClientManager.Client.ForkgramClassic.getPackageName());
        assertTrue(ClientManager.isForkgramFamily(ClientManager.Client.forkgram));
        assertTrue(ClientManager.isForkgramFamily(ClientManager.Client.forkgramBeta));
        assertTrue(ClientManager.isForkgramFamily(ClientManager.Client.ForkgramClassic));
        assertFalse(ClientManager.isForkgramFamily(ClientManager.Client.Telegram));
        assertEquals("13.4.6", ClientManager.Client.Momogram.getMaxTestedVersion());
        assertEquals("13.4.8", ClientManager.Client.iMe.getMaxTestedVersion());
        assertEquals("13.4.8", ClientManager.Client.iMeWeb.getMaxTestedVersion());
        assertEquals("13.4.6", ClientManager.Client.NagramXF.getMaxTestedVersion());
        assertEquals("1.68.0", ClientManager.Client.Nicegram.getMaxTestedVersion());
        assertEquals("13.3.2", ClientManager.Client.XPlus.getMaxTestedVersion());
        assertEquals("1.9.0.5.2", ClientManager.Client.Turrit.getMaxTestedVersion());
        assertEquals("13.4.6.0.3", ClientManager.Client.Mercurygram.getMaxTestedVersion());
        assertEquals("13.2.2", ClientManager.Client.ExteraGram.getMaxTestedVersion());
        assertEquals("13.4.6", ClientManager.Client.EntinyGram.getMaxTestedVersion());
        assertEquals("13.1.1", ClientManager.Client.AyuGram.getMaxTestedVersion());
        assertEquals("13.2.2", ClientManager.Client.NagramXTurbo.getMaxTestedVersion());
        assertEquals("13.4.6", ClientManager.Client.Hihigram.getMaxTestedVersion());
        assertEquals("13.4.0", ClientManager.Client.Nullgram.getMaxTestedVersion());
        assertEquals("ua.entaytion.entinygram", ClientManager.Client.EntinyGram.getPackageName());
        assertEquals("app.hihigram.messenger", ClientManager.Client.Hihigram.getPackageName());
        assertEquals("top.qwq2333.nullgram", ClientManager.Client.Nullgram.getPackageName());
    }

    @Test
    public void tgnetObfuscatedFlagsMatchVerifiedClients() {
        assertTrue(ClientManager.Client.Nekogram.isTgnetObfuscated());
        assertTrue(ClientManager.Client.iMe.isTgnetObfuscated());
        assertTrue(ClientManager.Client.iMeWeb.isTgnetObfuscated());
        assertFalse(ClientManager.Client.Cherrygram.isTgnetObfuscated());
        assertFalse(ClientManager.Client.Telegram.isTgnetObfuscated());
        assertFalse(ClientManager.Client.Hihigram.isTgnetObfuscated());
        assertFalse(ClientManager.Client.Nullgram.isTgnetObfuscated());
    }

    @Test
    public void findClientResolvesExactAndClonePackages() {
        assertEquals(ClientManager.Client.TelegramWeb,
                ClientManager.findClient("org.telegram.messenger.web.clone"));
        assertEquals(ClientManager.Client.Nagram,
                ClientManager.findClient("xyz.nextalone.nagram.clone2"));
        assertEquals(ClientManager.Client.NagramXTurbo,
                ClientManager.findClient("nu.gpu.nagramxturbo.clone"));
        assertEquals(ClientManager.Client.Telegram,
                ClientManager.findClient("org.telegram.messenger_clone"));
        assertEquals(ClientManager.Client.NagramXTurbo,
                ClientManager.findClient("com.dual.nu.gpu.nagramxturbo"));
        assertEquals(ClientManager.Client.NagramXTurbo,
                ClientManager.findClient("nu.gpu.nagramxturbo1"));
        assertEquals(ClientManager.Client.NagramXTurbo,
                ClientManager.findClient("nu.gpu.nagramxturbo2"));
        assertEquals(ClientManager.Client.NagramXTurbo,
                ClientManager.findClient("nu.gpu.nagramxturbo1.clone"));
        assertEquals(ClientManager.Client.Telegram,
                ClientManager.findClient("org.telegram.messenger2"));
        assertEquals(ClientManager.Client.TelegramWeb,
                ClientManager.findClient("org.telegram.messenger.web1"));
        assertNull(ClientManager.findClient("nu.gpu.nagramxturbofoo"));
        assertNull(ClientManager.findClient("nu.gpu.nagramxturbo1a"));
        assertNull(ClientManager.findClient("nu.gpu.nagram"));
        assertNull(ClientManager.findClient("nu.gpu.nagram1"));
        assertTrue(ClientManager.is(ClientManager.Client.NagramXTurbo, "nu.gpu.nagramxturbo.clone"));
        assertNull(ClientManager.findClient("com.example.unknown"));
        assertNull(ClientManager.findClient(""));
        assertNull(ClientManager.findClient(null));
    }

    @Test
    public void newClientsRegisteredWithNativeFeatureCollisionProtection() {
        assertTrue(ClientManager.Client.AyuGram.hasPackage("com.radolyn.ayugram"));
        assertTrue(ClientManager.Client.NagramXTurbo.hasPackage("nu.gpu.nagramxturbo"));
        assertTrue(ClientManager.Client.Hihigram.hasPackage("app.hihigram.messenger"));
        assertTrue(ClientManager.Client.Nullgram.hasPackage("top.qwq2333.nullgram"));
        assertEquals(ClientManager.Client.Hihigram,
                ClientManager.findClient("app.hihigram.messenger.clone"));
        assertEquals(ClientManager.Client.Nullgram,
                ClientManager.findClient("top.qwq2333.nullgram.clone"));

        assertTrue(NativeFeatureRegistry.hasAnyForClient(ClientManager.Client.AyuGram));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.AyuGram, Keys.HideSeenPrivateChat));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.AyuGram, Keys.DeletedMessages));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.NagramXTurbo, Keys.HideSeenPrivateChat));
        assertTrue(NativeFeatureRegistry.hasAnyForClient(ClientManager.Client.Hihigram));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.Hihigram, Keys.HideSeenPrivateChat));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.Hihigram, Keys.LocalPremium));
        assertTrue(NativeFeatureRegistry.hasAnyForClient(ClientManager.Client.Nullgram));
        assertNull(NativeFeatureRegistry.resolve(ClientManager.Client.Nullgram, Keys.HidePhone));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.Nullgram, Keys.ShowForwardedDate));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.Nullgram, Keys.HideStoryView));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.Nullgram, Keys.DownloadSpeed));
        assertNull(NativeFeatureRegistry.resolve(ClientManager.Client.Nullgram, Keys.UploadSpeed));
        assertTrue(NativeFeatureRegistry.hasAnyForClient(ClientManager.Client.Nicegram));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.Nicegram, Keys.HidePhone));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.Nicegram, Keys.ShowUserID));
        assertTrue(NativeFeatureRegistry.hasAnyForClient(ClientManager.Client.Turrit));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.Turrit, Keys.DownloadSpeed));
    }

    @Test
    public void findClientPass3UsesLongestMatchForWrappedPackages() {
        assertEquals(ClientManager.Client.TelegramWeb,
                ClientManager.findClient("com.dual.org.telegram.messenger.web"));
        assertEquals(ClientManager.Client.NagramXTurbo,
                ClientManager.findClient("com.dual.nu.gpu.nagramxturbo"));
        assertEquals(ClientManager.Client.iMeWeb,
                ClientManager.findClient("com.dual.com.iMe.android.web"));
    }

    @Test
    public void nagramFamilyHelpersClassifyCorrectly() {
        assertTrue(ClientManager.isNagramXFamily(ClientManager.Client.NagramXF));
        assertTrue(ClientManager.isNagramXFamily(ClientManager.Client.NagramXTurbo));
        assertTrue(ClientManager.isNagramXFamily(ClientManager.Client.Hihigram));
        assertFalse(ClientManager.isNagramXFamily(ClientManager.Client.Nullgram));
        assertFalse(ClientManager.isNagramXFamily(ClientManager.Client.Nagram));
        assertFalse(ClientManager.isNagramXFamily(ClientManager.Client.Telegram));
        assertFalse(ClientManager.isNagramXFamily(null));

        assertTrue(ClientManager.isNagramFamily(ClientManager.Client.Nagram));
        assertTrue(ClientManager.isNagramFamily(ClientManager.Client.NagramXF));
        assertTrue(ClientManager.isNagramFamily(ClientManager.Client.NagramXTurbo));
        assertTrue(ClientManager.isNagramFamily(ClientManager.Client.Hihigram));
        assertFalse(ClientManager.isNagramFamily(ClientManager.Client.Nullgram));
        assertFalse(ClientManager.isNagramFamily(ClientManager.Client.Telegram));
        assertFalse(ClientManager.isNagramFamily(null));
    }
}
