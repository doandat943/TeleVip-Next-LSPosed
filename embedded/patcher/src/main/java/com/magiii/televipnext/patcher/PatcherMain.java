package com.magiii.televipnext.patcher;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * CLI entry point for patching a Telegram APK with embedded TeleVip Next.
 */
public final class PatcherMain {

    private PatcherMain() {}

    public static void main(String[] args) throws Exception {
        Map<String, String> opts = parseArgs(args);
        if (opts.containsKey("help") || !opts.containsKey("input")) {
            printUsage();
            if (!opts.containsKey("help")) {
                System.exit(1);
            }
            return;
        }

        File inputApk = requireOptFile(opts, "input");
        File outputApk = new File(requireOpt(opts, "output"));
        File bootstrapDex = requireOptFile(opts, "bootstrap-dex");
        File payloadApk = requireOptFile(opts, "payload-apk");
        File nativeLibsDir = new File(requireOpt(opts, "native-libs-dir"));
        File keystoreFile = requireOptFile(opts, "keystore");
        String keystorePassword = requireOpt(opts, "store-password");
        String keyAlias = opts.getOrDefault("key-alias", "");
        String keyPassword = opts.getOrDefault("key-password", keystorePassword);
        String moduleVersion = opts.getOrDefault("version", "");
        String targetPackageName = opts.getOrDefault("package-name", "");
        String targetAppLabel = opts.getOrDefault("app-label", "");

        Set<String> abis = new LinkedHashSet<>();
        String abisRaw = opts.getOrDefault("abis", "");
        if (!abisRaw.isBlank()) {
            Arrays.stream(abisRaw.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .forEach(abis::add);
        }

        ApkPatcher.Result result = ApkPatcher.patch(new ApkPatcher.Config(
                inputApk,
                outputApk,
                bootstrapDex,
                payloadApk,
                nativeLibsDir,
                abis,
                keystoreFile,
                keystorePassword,
                keyAlias,
                keyPassword,
                moduleVersion,
                targetPackageName,
                targetAppLabel));

        System.out.println("Patched APK written: " + result.outputApk.getAbsolutePath());
        System.out.println("  originalPackageName=" + result.originalPackageName);
        System.out.println("  package=" + result.packageName);
        System.out.println("  appLabel=" + result.appLabel);
        System.out.println("  originalAppComponentFactory=" + result.originalAppComponentFactory);
        System.out.println("  bootstrapDex=" + result.bootstrapDexEntryName);
        System.out.println("  payloadDexCount=" + result.payloadDexCount);
        System.out.println("  retainedAbis=" + result.retainedAbis);
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> opts = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--help".equals(arg) || "-h".equals(arg)) {
                opts.put("help", "true");
                continue;
            }
            if (!arg.startsWith("--")) {
                throw new IllegalArgumentException("Unexpected argument: " + arg);
            }
            int eq = arg.indexOf('=');
            if (eq > 2) {
                opts.put(arg.substring(2, eq), arg.substring(eq + 1));
            } else {
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("Missing value for " + arg);
                }
                opts.put(arg.substring(2), args[++i]);
            }
        }
        return opts;
    }

    private static String requireOpt(Map<String, String> opts, String key) {
        String val = opts.get(key);
        if (val == null || val.isBlank()) {
            throw new IllegalArgumentException("Missing required option --" + key);
        }
        return val;
    }

    private static File requireOptFile(Map<String, String> opts, String key) {
        return new File(requireOpt(opts, key));
    }

    private static void printUsage() {
        System.out.println("Usage: PatcherMain --input <telegram.apk> --output <patched.apk> "
                + "--bootstrap-dex <bootstrap.dex> --payload-apk <televip-next.apk> "
                + "--native-libs-dir <jniLibsDir> --keystore <ks> --store-password <pass> "
                + "[--key-alias <alias>] [--key-password <pass>] [--abis arm64-v8a,armeabi-v7a] "
                + "[--package-name <new.pkg.id>] [--app-label <label>] [--version <ver>]");
    }
}
