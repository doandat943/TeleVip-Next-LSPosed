package com.magiii.televipnext.patcher;

import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Patches an official Telegram APK with the embedded LSPlant bootstrap DEX, isolated TeleVip Next
 * payload DEX(es), native library matching the retained ABIs, and manifest AppComponentFactory,
 * then aligns and signs with v1+v2+v3 schemes and verifies the final APK.
 */
public final class ApkPatcher {

    public static final String NATIVE_LIB_NAME = "libtelevipnext.so";
    public static final String ASSETS_DIR_PREFIX = "assets/televipnext/";
    public static final String CONFIG_ASSET_PATH = ASSETS_DIR_PREFIX + "config.properties";
    public static final String PAYLOAD_ASSET_PREFIX = ASSETS_DIR_PREFIX + "payload";
    private static final Pattern CLASSES_DEX_PATTERN = Pattern.compile("^classes(\\d*)\\.dex$");

    public static final class Config {
        public final File inputApk;
        public final File outputApk;
        public final File bootstrapDex;
        public final File payloadApk;
        public final File nativeLibsDir;
        public final Set<String> requestedAbis;
        public final File keystoreFile;
        public final String keystorePassword;
        public final String keyAlias;
        public final String keyPassword;
        public final String moduleVersion;
        public final String targetPackageName;
        public final String targetAppLabel;

        public Config(
                File inputApk,
                File outputApk,
                File bootstrapDex,
                File payloadApk,
                File nativeLibsDir,
                Set<String> requestedAbis,
                File keystoreFile,
                String keystorePassword,
                String keyAlias,
                String keyPassword,
                String moduleVersion) {
            this(
                    inputApk,
                    outputApk,
                    bootstrapDex,
                    payloadApk,
                    nativeLibsDir,
                    requestedAbis,
                    keystoreFile,
                    keystorePassword,
                    keyAlias,
                    keyPassword,
                    moduleVersion,
                    null,
                    null);
        }

        public Config(
                File inputApk,
                File outputApk,
                File bootstrapDex,
                File payloadApk,
                File nativeLibsDir,
                Set<String> requestedAbis,
                File keystoreFile,
                String keystorePassword,
                String keyAlias,
                String keyPassword,
                String moduleVersion,
                String targetPackageName) {
            this(
                    inputApk,
                    outputApk,
                    bootstrapDex,
                    payloadApk,
                    nativeLibsDir,
                    requestedAbis,
                    keystoreFile,
                    keystorePassword,
                    keyAlias,
                    keyPassword,
                    moduleVersion,
                    targetPackageName,
                    null);
        }

        public Config(
                File inputApk,
                File outputApk,
                File bootstrapDex,
                File payloadApk,
                File nativeLibsDir,
                Set<String> requestedAbis,
                File keystoreFile,
                String keystorePassword,
                String keyAlias,
                String keyPassword,
                String moduleVersion,
                String targetPackageName,
                String targetAppLabel) {
            this.inputApk = inputApk;
            this.outputApk = outputApk;
            this.bootstrapDex = bootstrapDex;
            this.payloadApk = payloadApk;
            this.nativeLibsDir = nativeLibsDir;
            this.requestedAbis = requestedAbis != null ? requestedAbis : Collections.emptySet();
            this.keystoreFile = keystoreFile;
            this.keystorePassword = keystorePassword;
            this.keyAlias = keyAlias;
            this.keyPassword = keyPassword;
            this.moduleVersion = moduleVersion != null ? moduleVersion : "";
            this.targetPackageName = targetPackageName != null ? targetPackageName.trim() : "";
            this.targetAppLabel = targetAppLabel != null ? targetAppLabel.trim() : "";
        }
    }

    public static final class Result {
        public final File outputApk;
        public final String originalPackageName;
        public final String packageName;
        public final String appLabel;
        public final String originalAppComponentFactory;
        public final String bootstrapDexEntryName;
        public final int payloadDexCount;
        public final Set<String> retainedAbis;

        Result(
                File outputApk,
                String originalPackageName,
                String packageName,
                String appLabel,
                String originalAppComponentFactory,
                String bootstrapDexEntryName,
                int payloadDexCount,
                Set<String> retainedAbis) {
            this.outputApk = outputApk;
            this.originalPackageName = originalPackageName;
            this.packageName = packageName;
            this.appLabel = appLabel;
            this.originalAppComponentFactory = originalAppComponentFactory;
            this.bootstrapDexEntryName = bootstrapDexEntryName;
            this.payloadDexCount = payloadDexCount;
            this.retainedAbis = retainedAbis;
        }
    }

    private ApkPatcher() {}

    public static Result patch(Config config) throws Exception {
        validateInputs(config);

        String originalCertBase64 = extractOriginalCertBase64(config.inputApk);
        List<byte[]> payloadDexList = extractPayloadDexFiles(config.payloadApk);
        if (payloadDexList.isEmpty()) {
            throw new IllegalArgumentException("No classes*.dex found in payload APK: " + config.payloadApk);
        }
        byte[] bootstrapDexBytes = Files.readAllBytes(config.bootstrapDex.toPath());

        File parent = config.outputApk.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create output directory: " + parent);
        }
        File unsignedApk = File.createTempFile("televip-next-unsigned-", ".apk", parent);
        try {
            ManifestPatcher.Result manifestResult;
            int maxDexIndex = 0;
            Set<String> inputAbis = new TreeSet<>();

            try (ZipFile inZip = new ZipFile(config.inputApk)) {
                ZipEntry manifestEntry = inZip.getEntry("AndroidManifest.xml");
                if (manifestEntry == null) {
                    throw new IllegalArgumentException("Input APK is missing AndroidManifest.xml");
                }
                manifestResult = ManifestPatcher.patch(
                        readAllBytes(inZip.getInputStream(manifestEntry)),
                        config.targetPackageName,
                        config.targetAppLabel);

                Enumeration<? extends ZipEntry> entries = inZip.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    Matcher m = CLASSES_DEX_PATTERN.matcher(name);
                    if (m.matches()) {
                        int idx = m.group(1).isEmpty() ? 1 : Integer.parseInt(m.group(1));
                        if (idx > maxDexIndex) maxDexIndex = idx;
                    }
                    String abi = extractAbiFromLibPath(name);
                    if (abi != null) {
                        inputAbis.add(abi);
                    }
                }
            }

            Set<String> retainedAbis = resolveRetainedAbis(inputAbis, config.requestedAbis, config.nativeLibsDir);
            String bootstrapDexEntryName = "classes" + (maxDexIndex + 1) + ".dex";

            Properties configProps = new Properties();
            configProps.setProperty("originalPackageName", manifestResult.originalPackageName);
            configProps.setProperty("originalAppComponentFactory", manifestResult.originalAppComponentFactory);
            configProps.setProperty("originalCertBase64", originalCertBase64);
            configProps.setProperty("moduleVersion", config.moduleVersion);
            ByteArrayOutputStream propsOut = new ByteArrayOutputStream();
            configProps.store(propsOut, "TeleVip Next Embedded Config");
            byte[] propsBytes = propsOut.toByteArray();

            try (ZipFile inZip = new ZipFile(config.inputApk);
                 AlignedApkWriter writer = new AlignedApkWriter(new FileOutputStream(unsignedApk))) {

                Enumeration<? extends ZipEntry> entries = inZip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    String name = entry.getName();
                    if (entry.isDirectory() || isSignatureEntry(name)) {
                        continue;
                    }
                    if (name.equals(bootstrapDexEntryName)
                            || name.startsWith(ASSETS_DIR_PREFIX)) {
                        continue;
                    }
                    String abi = extractAbiFromLibPath(name);
                    if (abi != null) {
                        if (!retainedAbis.contains(abi)) {
                            continue;
                        }
                        if (name.equals("lib/" + abi + "/" + NATIVE_LIB_NAME)) {
                            continue;
                        }
                    }

                    byte[] data = name.equals("AndroidManifest.xml")
                            ? manifestResult.patchedBytes
                            : readAllBytes(inZip.getInputStream(entry));

                    int method = entry.getMethod();
                    int align = AlignedApkWriter.alignmentForStoredEntry(name);
                    writer.writeEntry(name, data, method, align);
                }

                // Append bootstrap DEX as classes{N+1}.dex without touching Telegram's DEX files.
                writer.writeDeflated(bootstrapDexEntryName, bootstrapDexBytes);

                // Inject isolated TeleVip Next payload DEX(es) into assets/televipnext/.
                for (int i = 0; i < payloadDexList.size(); i++) {
                    String assetName = (i == 0)
                            ? PAYLOAD_ASSET_PREFIX + ".dex"
                            : PAYLOAD_ASSET_PREFIX + (i + 1) + ".dex";
                    writer.writeDeflated(assetName, payloadDexList.get(i));
                }

                writer.writeDeflated(CONFIG_ASSET_PATH, propsBytes);

                // Always store libtelevipnext.so uncompressed and 16KB page aligned.
                for (String abi : retainedAbis) {
                    File soFile = new File(new File(config.nativeLibsDir, abi), NATIVE_LIB_NAME);
                    byte[] soBytes = Files.readAllBytes(soFile.toPath());
                    writer.writeStored("lib/" + abi + "/" + NATIVE_LIB_NAME,
                            soBytes, AlignedApkWriter.NATIVE_LIB_ALIGN);
                }
            }

            signApk(unsignedApk, config.outputApk, config);
            verifySignedApk(config.outputApk);

            return new Result(
                    config.outputApk,
                    manifestResult.originalPackageName,
                    manifestResult.packageName,
                    manifestResult.appLabel,
                    manifestResult.originalAppComponentFactory,
                    bootstrapDexEntryName,
                    payloadDexList.size(),
                    retainedAbis);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            unsignedApk.delete();
        }
    }

    private static void validateInputs(Config config) {
        if (config == null) throw new IllegalArgumentException("Config is null");
        requireFile(config.inputApk, "inputApk");
        requireFile(config.bootstrapDex, "bootstrapDex");
        requireFile(config.payloadApk, "payloadApk");
        requireFile(config.keystoreFile, "keystoreFile");
        if (config.nativeLibsDir == null || !config.nativeLibsDir.isDirectory()) {
            throw new IllegalArgumentException("nativeLibsDir does not exist: " + config.nativeLibsDir);
        }
        if (config.outputApk == null) {
            throw new IllegalArgumentException("outputApk is null");
        }
    }

    private static void requireFile(File file, String label) {
        if (file == null || !file.isFile()) {
            throw new IllegalArgumentException(label + " does not exist: " + file);
        }
    }

    private static Set<String> resolveRetainedAbis(
            Set<String> inputAbis, Set<String> requestedAbis, File nativeLibsDir) {
        Set<String> availableNative = new TreeSet<>();
        File[] children = nativeLibsDir.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory() && new File(child, NATIVE_LIB_NAME).isFile()) {
                    availableNative.add(child.getName());
                }
            }
        }

        if (inputAbis.isEmpty()) {
            Set<String> fallback = requestedAbis.isEmpty() ? availableNative : new TreeSet<>(requestedAbis);
            for (String abi : fallback) {
                if (!availableNative.contains(abi)) {
                    throw new IllegalArgumentException(
                            "Requested ABI '" + abi + "' missing " + NATIVE_LIB_NAME + " under " + nativeLibsDir);
                }
            }
            if (fallback.isEmpty()) {
                throw new IllegalArgumentException("No native ABIs available under " + nativeLibsDir);
            }
            return fallback;
        }

        Set<String> retained = new LinkedHashSet<>();
        if (!requestedAbis.isEmpty()) {
            for (String abi : requestedAbis) {
                if (!availableNative.contains(abi)) {
                    throw new IllegalArgumentException(
                            "Requested ABI '" + abi + "' missing " + NATIVE_LIB_NAME + " under " + nativeLibsDir);
                }
                if (inputAbis.contains(abi)) {
                    retained.add(abi);
                }
            }
        } else {
            for (String abi : inputAbis) {
                if (availableNative.contains(abi)) {
                    retained.add(abi);
                }
            }
        }

        if (retained.isEmpty()) {
            throw new IllegalArgumentException(
                    "No common ABIs between input APK " + inputAbis
                            + ", requested " + requestedAbis
                            + ", and native libs " + availableNative);
        }
        return retained;
    }

    private static String extractOriginalCertBase64(File inputApk) {
        try {
            ApkVerifier.Result result = new ApkVerifier.Builder(inputApk).build().verify();
            List<X509Certificate> certs = result.getSignerCertificates();
            if (certs != null && !certs.isEmpty()) {
                return Base64.getEncoder().encodeToString(certs.get(0).getEncoded());
            }
        } catch (Throwable ignored) {
            // Input APK may be unsigned in tests or custom builds.
        }
        return "";
    }

    private static List<byte[]> extractPayloadDexFiles(File payloadApk) throws IOException {
        List<String> dexNames = new ArrayList<>();
        try (ZipFile zip = new ZipFile(payloadApk)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                if (CLASSES_DEX_PATTERN.matcher(name).matches()) {
                    dexNames.add(name);
                }
            }
            dexNames.sort(Comparator.comparingInt(name -> {
                Matcher m = CLASSES_DEX_PATTERN.matcher(name);
                if (!m.matches() || m.group(1).isEmpty()) return 1;
                return Integer.parseInt(m.group(1));
            }));
            List<byte[]> result = new ArrayList<>(dexNames.size());
            for (String name : dexNames) {
                result.add(readAllBytes(zip.getInputStream(zip.getEntry(name))));
            }
            return result;
        }
    }

    private static void signApk(File unsignedApk, File outputApk, Config config) throws Exception {
        KeyStore ks = loadKeyStore(config.keystoreFile, config.keystorePassword);
        String alias = config.keyAlias;
        if (alias == null || alias.isEmpty()) {
            Enumeration<String> aliases = ks.aliases();
            if (!aliases.hasMoreElements()) {
                throw new IllegalArgumentException("Keystore contains no aliases: " + config.keystoreFile);
            }
            alias = aliases.nextElement();
        }
        char[] keyPass = (config.keyPassword != null ? config.keyPassword : config.keystorePassword).toCharArray();
        PrivateKey privateKey = (PrivateKey) ks.getKey(alias, keyPass);
        if (privateKey == null) {
            throw new IllegalArgumentException("Private key not found for alias '" + alias + "'");
        }
        Certificate[] chain = ks.getCertificateChain(alias);
        if (chain == null || chain.length == 0) {
            throw new IllegalArgumentException("Certificate chain missing for alias '" + alias + "'");
        }
        List<X509Certificate> certs = new ArrayList<>(chain.length);
        for (Certificate c : chain) {
            certs.add((X509Certificate) c);
        }

        ApkSigner.SignerConfig signerConfig = new ApkSigner.SignerConfig.Builder(alias, privateKey, certs).build();
        ApkSigner signer = new ApkSigner.Builder(Collections.singletonList(signerConfig))
                .setInputApk(unsignedApk)
                .setOutputApk(outputApk)
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(true)
                .setMinSdkVersion(29)
                .build();
        signer.sign();
    }

    private static KeyStore loadKeyStore(File keystoreFile, String password) throws Exception {
        char[] pass = password != null ? password.toCharArray() : new char[0];
        List<String> types = Arrays.asList("PKCS12", "JKS");
        Exception lastError = null;
        for (String type : types) {
            try (InputStream in = new FileInputStream(keystoreFile)) {
                KeyStore ks = KeyStore.getInstance(type);
                ks.load(in, pass);
                return ks;
            } catch (Exception e) {
                lastError = e;
            }
        }
        throw new IllegalArgumentException("Failed to load keystore " + keystoreFile, lastError);
    }

    private static void verifySignedApk(File outputApk) throws Exception {
        ApkVerifier.Result result = new ApkVerifier.Builder(outputApk)
                .setMinCheckedPlatformVersion(29)
                .build()
                .verify();
        if (!result.isVerified()) {
            throw new IllegalStateException("Patched APK failed ApkVerifier: errors=" + result.getErrors());
        }
    }

    private static String extractAbiFromLibPath(String entryName) {
        if (!entryName.startsWith("lib/")) return null;
        int secondSlash = entryName.indexOf('/', 4);
        if (secondSlash <= 4) return null;
        return entryName.substring(4, secondSlash);
    }

    private static boolean isSignatureEntry(String name) {
        String upper = name.toUpperCase(Locale.ROOT);
        if (!upper.startsWith("META-INF/")) return false;
        return upper.equals("META-INF/MANIFEST.MF")
                || upper.endsWith(".SF")
                || upper.endsWith(".RSA")
                || upper.endsWith(".DSA")
                || upper.endsWith(".EC");
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = input.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }
}
