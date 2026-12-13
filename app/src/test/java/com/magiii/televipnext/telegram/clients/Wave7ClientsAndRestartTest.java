package com.magiii.televipnext.telegram.clients;

import com.magiii.televipnext.core.config.NativeFeatureRegistry;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.features.vault.VaultMediaStore;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class Wave7ClientsAndRestartTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void newClientsRegisteredWithNativeFeatureCollisionProtection() {
        assertTrue(ClientManager.Client.AyuGram.hasPackage("com.radolyn.ayugram"));
        assertTrue(ClientManager.Client.NagramXTurbo.hasPackage("xyz.nextalone.nagram.turbo"));
        assertTrue(ClientManager.Client.NagramXTurboAlt.hasPackage("nu.gpu.nagram.turbo"));
        assertTrue(ClientManager.Client.NXGram.hasPackage("org.nxgram.messenger"));

        assertTrue(NativeFeatureRegistry.hasAnyForClient(ClientManager.Client.AyuGram));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.AyuGram, Keys.HideSeenPrivateChat));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.AyuGram, Keys.ShowDeletedMessages));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.NagramXTurbo, Keys.HideSeenPrivateChat));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.NXGram, Keys.HideSeenPrivateChat));
    }

    @Test
    public void hyperOsRestartUsesLongerHandoffDelay() {
        assertTrue(RestartTrampolineActivity.isHyperOsOrMiui("Xiaomi", "Redmi"));
        assertTrue(RestartTrampolineActivity.isHyperOsOrMiui("Xiaomi", "POCO"));
        assertFalse(RestartTrampolineActivity.isHyperOsOrMiui("Google", "google"));
        assertTrue(RestartTrampolineActivity.resolveKillDelayMs("Xiaomi", "Redmi")
                > RestartTrampolineActivity.resolveKillDelayMs("Google", "Pixel"));
    }

    @Test
    public void vaultMediaStoreSupportsUnlimitedCaps() throws Exception {
        File mediaDir = tmp.newFolder("vault_media");
        File src = tmp.newFile("sample.bin");
        try (FileOutputStream fos = new FileOutputStream(src)) {
            fos.write(new byte[2048]);
        }
        // Small cap blocks it
        String blocked = VaultMediaStore.backupFileToDir(mediaDir, 0, 100L, 1, src, 1024L, 4096L);
        assertTrue(blocked.isEmpty());

        // Unlimited cap succeeds
        String saved = VaultMediaStore.backupFileToDir(
                mediaDir, 0, 100L, 1, src, VaultMediaStore.UNLIMITED_BYTES, VaultMediaStore.UNLIMITED_BYTES);
        assertFalse(saved.isEmpty());
        assertTrue(new File(saved).isFile());
    }
}
