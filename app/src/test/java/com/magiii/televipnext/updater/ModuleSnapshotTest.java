package com.magiii.televipnext.updater;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ModuleSnapshotTest {

    private static final String OLD_APK = "/data/app/~~oldHash==/com.magiii.televipnext-aaa==/base.apk";
    private static final String NEW_APK = "/data/app/~~newHash==/com.magiii.televipnext-bbb==/base.apk";

    @Test
    public void cancelInstallDoesNotTriggerFalsePositiveWhenModulePathWasUnreadableAtStart() {
        // Android 11+ without QUERY_ALL_PACKAGES + sandboxed modulePath that was unreadable at startup
        ModuleSnapshot baseline = new ModuleSnapshot(
                false, 0, null, 0, null,
                "/data/adb/lspd/module.apk", false, 0, 0,
                21, "1.5.1", 10_000L);
        ModuleSnapshot afterCancel = new ModuleSnapshot(
                false, 0, null, 0, null,
                "/data/adb/lspd/module.apk", false, 0, 0,
                21, "1.5.1", 15_000L);

        assertFalse(ModuleSnapshot.detectChange(baseline, afterCancel).changed);
    }

    @Test
    public void cancelInstallDoesNotTriggerWhenPmBecomesVisibleForSameApk() {
        // After launching UpdateInstallerActivity, Android 11+ grants implicit PM visibility
        ModuleSnapshot baseline = new ModuleSnapshot(
                false, 0, null, 0, null,
                OLD_APK, true, 6_500_000L, 1_000L,
                21, "1.5.1", 10_000L);
        ModuleSnapshot afterCancel = new ModuleSnapshot(
                true, 21, "1.5.1", 5_000L, OLD_APK,
                OLD_APK, true, 6_500_000L, 1_000L,
                21, "1.5.1", 15_000L);

        assertFalse(ModuleSnapshot.detectChange(baseline, afterCancel).changed);

        // Adopting PM info allows subsequent adb install -r with same versionCode to be detected
        ModuleSnapshot enriched = baseline.withAdoptedPmInfo(afterCancel);
        assertTrue(enriched.pmVisible);
        ModuleSnapshot afterAdbReinstall = new ModuleSnapshot(
                true, 21, "1.5.1", 20_000L, NEW_APK,
                OLD_APK, false, 0, 0,
                21, "1.5.1", 25_000L);
        ModuleSnapshot.ChangeResult res = ModuleSnapshot.detectChange(enriched, afterAdbReinstall);
        assertTrue(res.changed);
        assertEquals("1.5.1", res.detectedVersionName);
    }

    @Test
    public void detectsAdbInstallSameVersionCodeViaRemovedModuleFileEvenWithoutPmVisibility() {
        ModuleSnapshot baseline = new ModuleSnapshot(
                false, 0, null, 0, null,
                OLD_APK, true, 6_500_000L, 1_000L,
                21, "1.5.1", 10_000L);
        ModuleSnapshot afterAdb = new ModuleSnapshot(
                false, 0, null, 0, null,
                OLD_APK, false, 0, 0,
                21, "1.5.1", 20_000L);

        ModuleSnapshot.ChangeResult res = ModuleSnapshot.detectChange(baseline, afterAdb);
        assertTrue(res.changed);
        assertEquals("module_file_removed", res.reason);
    }

    @Test
    public void detectsAdbInstallSameVersionCodeViaLastUpdateTimeOrSourceDir() {
        ModuleSnapshot baseline = new ModuleSnapshot(
                true, 21, "1.5.1", 1_000L, OLD_APK,
                OLD_APK, true, 6_500_000L, 1_000L,
                21, "1.5.1", 10_000L);
        ModuleSnapshot sameCodeNewBuild = new ModuleSnapshot(
                true, 21, "1.5.1", 15_000L, NEW_APK,
                OLD_APK, true, 6_500_000L, 1_000L,
                21, "1.5.1", 20_000L);

        ModuleSnapshot.ChangeResult res = ModuleSnapshot.detectChange(baseline, sameCodeNewBuild);
        assertTrue(res.changed);
        assertEquals("pm_update_time", res.reason);
    }

    @Test
    public void detectsReleaseUpgradeViaVersionCodeChange() {
        ModuleSnapshot baseline = new ModuleSnapshot(
                true, 21, "1.5.1", 1_000L, OLD_APK,
                OLD_APK, true, 6_500_000L, 1_000L,
                21, "1.5.1", 10_000L);
        ModuleSnapshot upgraded = new ModuleSnapshot(
                true, 22, "1.5.2", 15_000L, NEW_APK,
                OLD_APK, false, 0, 0,
                21, "1.5.1", 20_000L);

        ModuleSnapshot.ChangeResult res = ModuleSnapshot.detectChange(baseline, upgraded);
        assertTrue(res.changed);
        assertEquals("pm_version_code", res.reason);
        assertEquals("1.5.2", res.detectedVersionName);
    }

    @Test
    public void broadcastVerificationRejectsSpoofedOrUnchangedAndAcceptsRealReplacement() {
        ModuleSnapshot baseline = new ModuleSnapshot(
                false, 0, null, 0, null,
                OLD_APK, true, 6_500_000L, 1_000L,
                21, "1.5.1", 10_000L);

        // Unverified archive or non-/data/app path rejected
        assertFalse(ModuleSnapshot.isVerifiedBroadcastReplacement(
                baseline, "/sdcard/evil.apk", 20_000L, 21, "1.5.1", 6_500_000L, 2_000L, true));
        assertFalse(ModuleSnapshot.isVerifiedBroadcastReplacement(
                baseline, NEW_APK, 20_000L, 21, "1.5.1", 6_500_000L, 2_000L, false));

        // Same APK path & size & mtime & old timestamp rejected
        assertFalse(ModuleSnapshot.isVerifiedBroadcastReplacement(
                baseline, OLD_APK, 5_000L, 21, "1.5.1", 6_500_000L, 1_000L, true));

        // New /data/app/.../base.apk path with valid com.magiii.televipnext archive accepted (adb install -r!)
        assertTrue(ModuleSnapshot.isVerifiedBroadcastReplacement(
                baseline, NEW_APK, 20_000L, 21, "1.5.1", 6_510_000L, 20_000L, true));

        // Traversal path & unchanged APK with spoofed broadcast timestamp rejected
        assertFalse(ModuleSnapshot.isDataAppApkPath("/data/app/../../sdcard/evil.apk"));
        assertFalse(ModuleSnapshot.isVerifiedBroadcastReplacement(
                baseline, "/data/app/../../sdcard/evil.apk", 99_999L, 21, "1.5.1", 6_500_000L, 1_000L, true));
        assertFalse(ModuleSnapshot.isVerifiedBroadcastReplacement(
                baseline, OLD_APK, 99_999L, 21, "1.5.1", 6_500_000L, 1_000L, true));

        ModuleSnapshot pmVisibleBaseline = new ModuleSnapshot(
                true, 21, "1.5.1", 1_000L, OLD_APK,
                OLD_APK, true, 6_500_000L, 1_000L,
                21, "1.5.1", 10_000L);
        assertFalse(ModuleSnapshot.isVerifiedBroadcastReplacement(
                pmVisibleBaseline, OLD_APK, 99_999L, 21, "1.5.1", 6_500_000L, 1_000L, true));
    }

    @Test
    public void hostPrivateCachedLspatchPathsNeverTriggerRestartSpam() {
        String userZeroCache = "/data/user/0/org.telegram.messenger/cache/lspatch/com.magiii.televipnext/base.apk";
        String dataCache = "/data/data/org.telegram.messenger.web/cache/lspatch/base.apk";
        assertTrue(ModuleSnapshot.isHostPrivateCachedModulePath(userZeroCache));
        assertTrue(ModuleSnapshot.isHostPrivateCachedModulePath(dataCache));
        assertFalse(ModuleSnapshot.isHostPrivateCachedModulePath(OLD_APK));

        ModuleSnapshot baseline = new ModuleSnapshot(
                false, 0, null, 0, null,
                userZeroCache, true, 6_500_000L, 1_000L,
                21, "1.5.1", 10_000L);
        ModuleSnapshot cacheEvicted = new ModuleSnapshot(
                false, 0, null, 0, null,
                userZeroCache, false, 0, 0,
                21, "1.5.1", 20_000L);
        assertFalse(ModuleSnapshot.detectChange(baseline, cacheEvicted).changed);

        ModuleSnapshot externalPmBump = new ModuleSnapshot(
                true, 22, "1.5.2", 30_000L, NEW_APK,
                userZeroCache, false, 0, 0,
                21, "1.5.1", 30_000L);
        assertFalse(ModuleSnapshot.detectChange(baseline, externalPmBump).changed);
        assertFalse(ModuleSnapshot.isVerifiedBroadcastReplacement(
                baseline, NEW_APK, 30_000L, 22, "1.5.2", 6_600_000L, 30_000L, true));

        ModuleSnapshot dataCacheBaseline = new ModuleSnapshot(
                true, 21, "1.5.1", 1_000L, OLD_APK,
                dataCache, true, 6_500_000L, 1_000L,
                21, "1.5.1", 10_000L);
        assertFalse(ModuleSnapshot.detectChange(dataCacheBaseline, externalPmBump).changed);
        assertFalse(ModuleSnapshot.isVerifiedBroadcastReplacement(
                dataCacheBaseline, NEW_APK, 30_000L, 22, "1.5.2", 6_600_000L, 30_000L, true));
    }

    @Test
    public void nonDataAppNonCachePathRemovedDoesNotEmitModuleFileRemoved() {
        String customPath = "/data/adb/lspd/modules/com.magiii.televipnext/base.apk";
        assertFalse(ModuleSnapshot.isHostPrivateCachedModulePath(customPath));
        assertFalse(ModuleSnapshot.isDataAppApkPath(customPath));

        ModuleSnapshot baseline = new ModuleSnapshot(
                false, 0, null, 0, null,
                customPath, true, 6_500_000L, 1_000L,
                21, "1.5.1", 10_000L);
        ModuleSnapshot removed = new ModuleSnapshot(
                false, 0, null, 0, null,
                customPath, false, 0, 0,
                21, "1.5.1", 20_000L);
        assertFalse(ModuleSnapshot.detectChange(baseline, removed).changed);
    }
}
