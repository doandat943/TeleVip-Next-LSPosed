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
        Telegram("org.telegram.messenger", "Telegram", false, true, "", "13.4.6"),
        TelegramWeb("org.telegram.messenger.web", "Telegram", false, true, "Web", "13.4.6"),
        TelegramBeta("org.telegram.messenger.beta", "Telegram", false, true, "Beta", "13.5.0"),
        TelegramPlus("org.telegram.plus", "Plus Messenger", false, false, "", "13.4.6.2"),
        Nagram("xyz.nextalone.nagram", "Nagram", false, false, "", "13.4.6"),
        Nicegram("app.nicegram", "Nicegram", false, false, "", "1.68.0"),
        XPlus("com.xplus.messenger", "XPlus", false, false, "", "13.3.2"),
        iMe("com.iMe.android", "iMe", true, false, "", "13.4.8"),
        iMeWeb("com.iMe.android.web", "iMe", true, false, "Web", "13.4.8"),
        forkgram("org.forkgram.messenger", "Forkgram", false, false, "", "13.4.7.0"),
        forkgramBeta("org.forkclient.messenger.beta", "Forkgram", false, false, "Beta", "13.4.7.0"),
        ForkgramClassic("org.forkgram.classic", "Forkgram Classic", false, false, "", "13.3.19.0"),
        Telegraph("ir.ilmili.telegraph", "Telegraph", false, false, "", "13.4.6.2"),
        Momogram("momo.gram", "Momogram", false, false, "", "13.4.6"),
        Nekogram("tw.nekomimi.nekogram", "Nekogram", true, false, "", "13.4.6"),
        Cherrygram("uz.unnarsx.cherrygram", "Cherrygram", false, false, "", "13.4.6"),
        Turrit("org.telegram.group", "Turrit", false, false, "", "1.9.0.5.2"),
        NagramXF("fork.risin42.nagramx", "Nagram XF", false, false, "", "13.4.6"),
        Mercurygram("it.belloworld.mercurygram", "Mercurygram", false, false, "", "13.4.6.0.3"),
        ExteraGram("com.exteragram.messenger", "exteraGram", false, false, "", "13.2.2"),
        EntinyGram("ua.entaytion.entinygram", "entinyGram", false, false, "", "13.4.6"),
        AyuGram("com.radolyn.ayugram", "AyuGram", false, false, "", "13.1.1"),
        NagramXTurbo("nu.gpu.nagramxturbo", "Nagram X Turbo", false, false, "", "13.2.2"),
        Hihigram("app.hihigram.messenger", "Hihigram", false, false, "", "13.4.6"),
        Nullgram("top.qwq2333.nullgram", "Nullgram", false, false, "", "13.4.0");

        private final boolean tgnetObfuscated;
        private final String pkg;
        private final String displayName;
        private final boolean official;
        private final String variantTag;
        private final String maxTestedVersion;

        Client(
                String pkg,
                String displayName,
                boolean tgnetObfuscated,
                boolean official,
                String variantTag,
                String maxTestedVersion) {
            this.tgnetObfuscated = tgnetObfuscated;
            this.pkg = pkg;
            this.displayName = displayName;
            this.official = official;
            this.variantTag = variantTag != null ? variantTag : "";
            this.maxTestedVersion = normalizeVersion(maxTestedVersion);
        }

        public boolean isTgnetObfuscated() {
            return tgnetObfuscated;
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
                || client == Client.NagramXTurbo
                || client == Client.Hihigram;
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
     * (e.g. {@code org.telegram.messenger.web.clone}, {@code xyz.nextalone.nagram.clone},
     * {@code nu.gpu.nagramxturbo1}).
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
        Client prefixMatch = matchBestClient(lower, false);
        return prefixMatch != null ? prefixMatch : matchBestClient(lower, true);
    }

    private static Client matchBestClient(String lower, boolean wrapped) {
        Client bestMatch = null;
        int bestLen = -1;
        for (Client client : Client.values()) {
            String base = client.pkg.toLowerCase(Locale.ROOT);
            if (base.length() > bestLen && matchesClientBase(lower, base, wrapped)) {
                bestLen = base.length();
                bestMatch = client;
            }
        }
        return bestMatch;
    }

    private static boolean matchesClientBase(String lower, String base, boolean wrapped) {
        if (!wrapped) {
            return lower.startsWith(base) && matchesCloneBoundary(lower, base.length());
        }
        String needle = "." + base;
        int from = 0;
        while (true) {
            int pos = lower.indexOf(needle, from);
            if (pos < 0) return false;
            if (matchesCloneBoundary(lower, pos + needle.length())) {
                return true;
            }
            from = pos + 1;
        }
    }

    private static boolean matchesCloneBoundary(String lower, int idx) {
        if (idx == lower.length()) return true;
        char ch = lower.charAt(idx);
        return ch == '.' || ch == '_' || isNumericCloneSuffix(lower, idx);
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
        Class<?> msgCls = ReflectHelper.findClassIfExists(ClassNames.MESSAGE, cl);
        boolean obfuscated = msgCls == null || ReflectHelper.findFieldIfExists(msgCls, "id") == null;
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