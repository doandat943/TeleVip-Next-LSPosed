package com.magiii.televipnext.telegram.clients;

import android.content.Context;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class ClientManager {

    public enum Client {
        Telegram("org.telegram.messenger", "Telegram", false, null, true, "", "13.4.6"),
        TelegramWeb("org.telegram.messenger.web", "Telegram", false, null, true, "Web", "13.4.6"),
        TelegramBeta("org.telegram.messenger.beta", "Telegram", false, null, true, "Beta", "13.4.5"),
        TelegramPlus("org.telegram.plus", "Plus Messenger", false, null, false, "", "13.4.3.0"),
        Nagram("xyz.nextalone.nagram", "Nagram", false, null, false, "", "13.2.2"),
        Nicegram("app.nicegram", "Nicegram", false, null, false, "", "1.66.1"),
        XPlus("com.xplus.messenger", "XPlus", false, null, false, "", "13.3.2"),
        iMe("com.iMe.android", "iMe", false, null, false, "", "13.2.2"),
        iMeWeb("com.iMe.android.web", "iMe", false, null, false, "Web", "13.2.2"),
        forkgram("org.forkgram.messenger", "Forkgram", false, null, false, "", "13.2.3.0"),
        forkgramBeta("org.forkclient.messenger.beta", "Forkgram", false, null, false, "Beta", "13.4.7.0"),
        ForkgramClassic("org.forkgram.classic", "Forkgram Classic", false, null, false, "", "13.3.1.0"),
        Telegraph("ir.ilmili.telegraph", "Telegraph", false, null, false, "", "13.4.6.0"),
        Momogram("momo.gram", "Momogram", false, com.magiii.televipnext.telegram.clients.Momogram.class, false, "", "13.2.2-2"),
        Nekogram("tw.nekomimi.nekogram", "Nekogram", true, null, false, "", "13.4.6"),
        Cherrygram("uz.unnarsx.cherrygram", "Cherrygram", true, null, false, "", "13.2.2"),
        Turrit("org.telegram.group", "Turrit", false, null, false, "", "1.9.0.5.0"),
        NagramXF("fork.risin42.nagramx", "Nagram X Fork", false, null, false, "", "13.4.4"),
        NagramX("nu.gpu.nagram", "Nagram X", false, null, false, "", "13.4.4"),
        Mercurygram("it.belloworld.mercurygram", "Mercurygram", false, null, false, "", "13.4.3.0.2"),
        ExteraGram("com.exteragram.messenger", "exteraGram", false, null, false, "", "13.2.2"),
        EntinyGram("ua.entaytion.entinygram", "entinyGram", false, null, false, "", "13.4.0"),
        AyuGram("com.radolyn.ayugram", "AyuGram", false, null, false, "", "13.2.2"),
        NagramXTurbo("xyz.nextalone.nagram.turbo", "Nagram X Turbo", false, null, false, "", "13.2.2"),
        NagramXTurboAlt("nu.gpu.nagram.turbo", "Nagram X Turbo", false, null, false, "Alt", "13.2.2"),
        NXGram("org.nxgram.messenger", "NXGram", false, null, false, "", "13.2.2");

        private final boolean tgnetObfuscated;
        private final String pkg;
        private final String displayName;
        private final Class<?> resolverClass;
        private final boolean official;
        private final String variantTag;
        private final String maxTestedVersion;

        Client(
                String pkg,
                String displayName,
                boolean tgnetObfuscated,
                Class<?> resolverClass,
                boolean official,
                String variantTag,
                String maxTestedVersion) {
            this.tgnetObfuscated = tgnetObfuscated;
            this.pkg = pkg;
            this.displayName = displayName;
            this.resolverClass = resolverClass;
            this.official = official;
            this.variantTag = variantTag != null ? variantTag : "";
            this.maxTestedVersion = normalizeVersion(maxTestedVersion);
        }

        public boolean isTgnetObfuscated() {
            return tgnetObfuscated;
        }

        public Class<?> getResolverClass() {
            return resolverClass;
        }

        public String getPackageName() {
            return pkg;
        }

        public String getDisplayName() {
            return displayName;
        }

        public boolean isOfficial() {
            return official;
        }

        public String getVariantTag() {
            return variantTag;
        }

        public String getMaxTestedVersion() {
            return maxTestedVersion;
        }

        public boolean hasPackage(String pkg) {

            return this.pkg.equals(pkg);
        }
    }

    /** Strips any leading {@code v}/{@code V} prefix and whitespace from a client version string. */
    public static String normalizeVersion(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1).trim();
        }
        return s;
    }

    /**
     * Returns all supported clients in either the Official or Third-Party category.
     * Official clients preserve base channel priority; third-party clients are sorted alphabetically.
     */
    public static List<Client> getSupportedClients(boolean official) {
        List<Client> list = new ArrayList<>();
        for (Client c : Client.values()) {
            if (c.isOfficial() == official) {
                list.add(c);
            }
        }
        if (!official) {
            list.sort(Comparator
                    .comparing((Client c) -> c.getDisplayName().toLowerCase(Locale.ROOT))
                    .thenComparing(c -> c.getVariantTag().toLowerCase(Locale.ROOT)));
        }
        return Collections.unmodifiableList(list);
    }

    public static String getCurrentDisplayName(Context context) {
        Client current = getCurrent();
        if (current != null && current.getDisplayName() != null && !current.getDisplayName().isEmpty()) {
            return current.getDisplayName();
        }
        if (context != null) {
            try {
                CharSequence label = context.getApplicationInfo().loadLabel(context.getPackageManager());
                if (label != null) {
                    String s = label.toString().trim();
                    if (!s.isEmpty()) {
                        return s;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return "Telegram";
    }

    public static boolean isForkgramFamily(Client client) {
        return client == Client.forkgram
                || client == Client.forkgramBeta
                || client == Client.ForkgramClassic;
    }

    public static boolean isNagramXFamily(Client client) {
        return client == Client.NagramXF
                || client == Client.NagramX
                || client == Client.NagramXTurbo
                || client == Client.NagramXTurboAlt
                || client == Client.NXGram;
    }

    public static boolean isNagramFamily(Client client) {
        return client == Client.Nagram || isNagramXFamily(client);
    }

    public static boolean is(Client client) {
        return client != null && findClient(Utils.pkgName) == client;
    }

    public static boolean is(Client client, String pkg) {
        if (client == null) return false;
        return client.hasPackage(pkg) || findClient(pkg) == client;
    }

    public static Client getCurrent() {
        return findClient(Utils.pkgName);
    }

    /**
     * Resolves a {@link Client} by exact package name first, then by clone-package family prefix/marker
     * (e.g. {@code org.telegram.messenger.web.clone}, {@code xyz.nextalone.nagram.clone}).
     */
    public static Client findClient(String pkg) {
        if (pkg == null) return null;
        String trimmed = pkg.trim();
        if (trimmed.isEmpty()) return null;

        for (Client client : Client.values()) {
            if (client.hasPackage(trimmed)) {
                return client;
            }
        }

        String lower = trimmed.toLowerCase(Locale.ROOT);
        Client bestPrefixMatch = null;
        int bestPrefixLen = -1;
        for (Client client : Client.values()) {
            String base = client.pkg.toLowerCase(Locale.ROOT);
            if (lower.startsWith(base)
                    && lower.length() > base.length()
                    && (lower.charAt(base.length()) == '.'
                        || lower.charAt(base.length()) == '_'
                        || isNumericCloneSuffix(lower, base.length()))
                    && base.length() > bestPrefixLen) {
                bestPrefixLen = base.length();
                bestPrefixMatch = client;
            }
        }
        if (bestPrefixMatch != null) {
            return bestPrefixMatch;
        }

        Client bestSuffixMatch = null;
        int bestSuffixLen = -1;
        for (Client client : Client.values()) {
            String base = client.pkg.toLowerCase(Locale.ROOT);
            if ((lower.endsWith("." + base) || lower.contains("." + base + "."))
                    && base.length() > bestSuffixLen) {
                bestSuffixLen = base.length();
                bestSuffixMatch = client;
            }
        }
        return bestSuffixMatch;
    }

    private static boolean isNumericCloneSuffix(String lower, int start) {
        int len = lower.length();
        if (start >= len) return false;
        int i = start;
        while (i < len) {
            char c = lower.charAt(i);
            if (c < '0' || c > '9') break;
            i++;
        }
        if (i == start) return false;
        return i == len || lower.charAt(i) == '.' || lower.charAt(i) == '_';
    }

    private static volatile ClassLoader cachedTgnetProbeLoader;
    private static volatile boolean cachedTgnetObfuscated;

    public static boolean isTgnetObfuscated() {
        ClassLoader cl = Utils.classLoader;
        if (cl == null) {
            return false;
        }
        if (cachedTgnetProbeLoader == cl) {
            return cachedTgnetObfuscated;
        }
        boolean obfuscated = ReflectHelper.findClassIfExists(ClassNames.MESSAGE, cl) == null;
        cachedTgnetObfuscated = obfuscated;
        cachedTgnetProbeLoader = cl;
        return obfuscated;
    }

    public static boolean containsPackage(String pkg, ClassLoader classLoader) {
        if (findClient(pkg) != null) {
            return true;
        }

        if (classLoader == null) return false;
        if (ReflectHelper.findClassIfExists(ClassNames.LAUNCH_ACTIVITY, classLoader) == null) {
            return false;
        }
        return ReflectHelper.findClassIfExists(ClassNames.CONNECTIONS_MANAGER, classLoader) != null
                || ReflectHelper.findClassIfExists(ClassNames.APPLICATION_LOADER, classLoader) != null;
    }

}