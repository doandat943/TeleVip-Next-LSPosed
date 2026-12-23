package com.magiii.televipnext.patcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.android.apksig.ApkVerifier;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlElement;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class ApkPatcherIntegrationTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void patchesAlignsSignsAndVerifiesSyntheticApk() throws Exception {
        File ks = generateKeystore(tmp.newFile("test.p12"), "changeit", "testkey");
        File inputApk = buildSyntheticInputApk(tmp.newFile("input.apk"));
        File bootstrapDex = tmp.newFile("bootstrap.dex");
        Files.write(bootstrapDex.toPath(), "bootstrap-dex".getBytes(StandardCharsets.UTF_8));
        File payloadApk = buildSyntheticPayloadApk(tmp.newFile("payload.apk"));

        File nativeDir = tmp.newFolder("jniLibs");
        File arm64Dir = new File(nativeDir, "arm64-v8a");
        assertTrue(arm64Dir.mkdirs());
        Files.write(new File(arm64Dir, ApkPatcher.NATIVE_LIB_NAME).toPath(), new byte[256]);

        File outputApk = new File(tmp.getRoot(), "patched/out.apk");
        ApkPatcher.Result result = ApkPatcher.patch(new ApkPatcher.Config(
                inputApk,
                outputApk,
                bootstrapDex,
                payloadApk,
                nativeDir,
                Set.of("arm64-v8a"),
                ks,
                "changeit",
                "testkey",
                "changeit",
                "1.5.2",
                "org.telegram.messenger.next"));

        assertEquals("org.telegram.messenger.web", result.originalPackageName);
        assertEquals("org.telegram.messenger.next", result.packageName);
        assertEquals("androidx.core.app.CoreComponentFactory", result.originalAppComponentFactory);
        assertEquals("classes3.dex", result.bootstrapDexEntryName);
        assertEquals(2, result.payloadDexCount);
        assertEquals(Set.of("arm64-v8a"), result.retainedAbis);

        ApkVerifier.Result vr = new ApkVerifier.Builder(outputApk)
                .setMinCheckedPlatformVersion(21)
                .build()
                .verify();
        assertTrue(vr.isVerified());
        assertTrue(vr.isVerifiedUsingV1Scheme());
        assertTrue(vr.isVerifiedUsingV2Scheme());
        assertTrue(vr.isVerifiedUsingV3Scheme());

        try (ZipFile z = new ZipFile(outputApk)) {
            assertNotNull(z.getEntry("classes.dex"));
            assertNotNull(z.getEntry("classes2.dex"));
            assertNotNull(z.getEntry("classes3.dex"));
            assertNotNull(z.getEntry("assets/televipnext/payload.dex"));
            assertNotNull(z.getEntry("assets/televipnext/payload2.dex"));
            assertNotNull(z.getEntry("lib/arm64-v8a/" + ApkPatcher.NATIVE_LIB_NAME));
            assertNull(z.getEntry("lib/x86_64/libdummy.so"));
            assertEquals(ZipEntry.STORED, z.getEntry("lib/arm64-v8a/" + ApkPatcher.NATIVE_LIB_NAME).getMethod());

            byte[] manifestBytes = readEntry(z, "AndroidManifest.xml");
            assertEquals(
                    ManifestPatcher.TARGET_APP_COMPONENT_FACTORY,
                    ManifestPatcher.readAppComponentFactory(manifestBytes));

            Properties props = new Properties();
            try (InputStream in = z.getInputStream(z.getEntry("assets/televipnext/config.properties"))) {
                props.load(in);
            }
            assertEquals("org.telegram.messenger.web",
                    props.getProperty("originalPackageName"));
            assertEquals("androidx.core.app.CoreComponentFactory",
                    props.getProperty("originalAppComponentFactory"));
            assertEquals("1.5.2", props.getProperty("moduleVersion"));
        }

        byte[] apkBytes = Files.readAllBytes(outputApk.toPath());
        long soOffset = AlignedApkWriter.findDataOffset(apkBytes, "lib/arm64-v8a/" + ApkPatcher.NATIVE_LIB_NAME);
        assertTrue("native lib offset missing", soOffset > 0);
        assertEquals(0L, soOffset % 16384L);
        long arscOffset = AlignedApkWriter.findDataOffset(apkBytes, "resources.arsc");
        assertTrue("resources.arsc offset missing", arscOffset > 0);
        assertEquals(0L, arscOffset % 4L);
        assertFalse(Files.exists(new File(outputApk.getParentFile(), "televip-next-unsigned-.apk").toPath()));
    }

    private File buildSyntheticInputApk(File file) throws Exception {
        AndroidManifestBlock manifest = new AndroidManifestBlock();
        manifest.setPackageName("org.telegram.messenger.web");
        ResXmlElement app = manifest.getOrCreateApplicationElement();
        app.getOrCreateAndroidAttribute("name", 0x01010003)
                .setValueAsString("org.telegram.messenger.ApplicationLoaderImpl");
        app.getOrCreateAndroidAttribute("appComponentFactory", ManifestPatcher.ATTR_APP_COMPONENT_FACTORY)
                .setValueAsString("androidx.core.app.CoreComponentFactory");
        manifest.refreshFull();

        try (AlignedApkWriter w = new AlignedApkWriter(new FileOutputStream(file))) {
            w.writeDeflated("AndroidManifest.xml", manifest.getBytes());
            w.writeStored("resources.arsc", new byte[32], AlignedApkWriter.DEFAULT_ALIGN);
            w.writeDeflated("classes.dex", "c1".getBytes(StandardCharsets.UTF_8));
            w.writeDeflated("classes2.dex", "c2".getBytes(StandardCharsets.UTF_8));
            w.writeStored("lib/arm64-v8a/libdummy.so", new byte[64], AlignedApkWriter.NATIVE_LIB_ALIGN);
            w.writeStored("lib/x86_64/libdummy.so", new byte[64], AlignedApkWriter.NATIVE_LIB_ALIGN);
        }
        return file;
    }

    private File buildSyntheticPayloadApk(File file) throws Exception {
        try (AlignedApkWriter w = new AlignedApkWriter(new FileOutputStream(file))) {
            w.writeDeflated("classes.dex", "p1".getBytes(StandardCharsets.UTF_8));
            w.writeDeflated("classes2.dex", "p2".getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    private static File generateKeystore(File out, String password, String alias) throws Exception {
        if (out.exists()) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
        }
        String keytool = new File(System.getProperty("java.home"), "bin/keytool").getAbsolutePath();
        Process proc = new ProcessBuilder(
                keytool, "-genkeypair",
                "-keystore", out.getAbsolutePath(),
                "-storetype", "PKCS12",
                "-storepass", password,
                "-keypass", password,
                "-alias", alias,
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-validity", "365",
                "-dname", "CN=TeleVipTest,O=Test,C=US")
                .redirectErrorStream(true)
                .start();
        String output = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = proc.waitFor();
        assertEquals("keytool failed: " + output, 0, code);
        return out;
    }

    private static byte[] readEntry(ZipFile zip, String name) throws Exception {
        try (InputStream in = zip.getInputStream(zip.getEntry(name));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }
}
