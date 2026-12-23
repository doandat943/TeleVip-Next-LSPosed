package com.magiii.televipnext.embedded;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Redirects hardcoded original-package authorities, permissions, URIs, and package queries
 * when running under a renamed standalone package ID (e.g.
 * {@code org.telegram.messenger.next}) without rewriting Telegram's DEX bytecode.
 */
public final class PackageRenameHook {

    private static final String TAG = "TeleVipNext";
    private static final String NOTIF_IMAGE_SUFFIX = ".notification_image_provider";
    private static final ThreadLocal<Boolean> SKIP_URI_REWRITE =
            ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static volatile boolean installed = false;

    private PackageRenameHook() {}

    static String rewritePrefix(String value, String origPkg, String curPkg) {
        if (value == null || value.isEmpty() || origPkg == null || curPkg == null
                || origPkg.isEmpty() || curPkg.isEmpty() || origPkg.equals(curPkg)) {
            return value;
        }
        // Prefix-overlap guard: curPkg (e.g. *.web.clone) can start with origPkg + ".".
        if (value.equals(curPkg) || value.startsWith(curPkg + ".")) {
            return value;
        }
        if (value.equals(origPkg)) {
            return curPkg;
        }
        if (value.startsWith(origPkg + ".")) {
            return curPkg + value.substring(origPkg.length());
        }
        return value;
    }

    static String rewriteUriString(String uri, String origPkg, String curPkg) {
        if (uri == null || uri.isEmpty() || origPkg == null || curPkg == null
                || origPkg.isEmpty() || curPkg.isEmpty() || origPkg.equals(curPkg)) {
            return uri;
        }
        if (uri.startsWith("content://")) {
            String rest = uri.substring("content://".length());
            int slash = rest.indexOf('/');
            int query = rest.indexOf('?');
            int hash = rest.indexOf('#');
            int end = rest.length();
            if (slash >= 0 && slash < end) end = slash;
            if (query >= 0 && query < end) end = query;
            if (hash >= 0 && hash < end) end = hash;
            String authority = rest.substring(0, end);
            String rewritten = rewritePrefix(authority, origPkg, curPkg);
            if (!authority.equals(rewritten)) {
                return "content://" + rewritten + rest.substring(end);
            }
            return uri;
        }
        if (uri.equals("package:" + origPkg)) {
            return "package:" + curPkg;
        }
        return uri;
    }

    static String revertNotificationAuthority(String authority, String origPkg, String curPkg) {
        if (authority == null || origPkg == null || curPkg == null || origPkg.equals(curPkg)) {
            return authority;
        }
        if (authority.equals(curPkg + NOTIF_IMAGE_SUFFIX)) {
            return origPkg + NOTIF_IMAGE_SUFFIX;
        }
        return authority;
    }

    public static void install(
            ClassLoader hostClassLoader, String originalPackage, String currentPackage) {
        if (installed || originalPackage == null || currentPackage == null
                || originalPackage.isEmpty() || currentPackage.isEmpty()
                || originalPackage.equals(currentPackage)) {
            return;
        }
        installed = true;

        int totalHooks = 0;
        totalHooks += hookFileProvider(hostClassLoader, originalPackage, currentPackage);
        totalHooks += hookApplicationPackageManager(originalPackage, currentPackage);
        totalHooks += hookUri(originalPackage, currentPackage);
        totalHooks += hookNotificationImageProvider(hostClassLoader, originalPackage, currentPackage);
        totalHooks += hookIntentSetPackage(originalPackage, currentPackage);
        Log.i(TAG, "PackageRenameHook installed (" + totalHooks + " hooks): "
                + originalPackage + " -> " + currentPackage);
    }

    private static int hookFileProvider(
            ClassLoader hostClassLoader, String origPkg, String curPkg) {
        if (hostClassLoader == null) return 0;
        int count = 0;
        try {
            Class<?> fpClass = hostClassLoader.loadClass("androidx.core.content.FileProvider");
            BaseMethodHook arg1Hook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length >= 2 && param.args[1] instanceof String auth) {
                        param.args[1] = rewritePrefix(auth, origPkg, curPkg);
                    }
                }
            };
            // Match by signature so R8-renamed getUriForFile (e.g. c(Context, String, File)) is hooked safely.
            for (Method m : fpClass.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())) continue;
                Class<?>[] p = m.getParameterTypes();
                boolean sig3 = p.length == 3
                        && p[0] == Context.class && p[1] == String.class && p[2] == File.class;
                boolean sig4 = p.length == 4
                        && p[0] == Context.class && p[1] == String.class
                        && p[2] == File.class && p[3] == String.class;
                if ((sig3 || sig4) && Uri.class.isAssignableFrom(m.getReturnType())) {
                    HMethod.hookMethod(m, arg1Hook);
                    count++;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "PackageRenameHook: FileProvider hook skipped", t);
        }
        return count;
    }

    private static int hookApplicationPackageManager(String origPkg, String curPkg) {
        int count = 0;
        try {
            Class<?> apmClass = Class.forName("android.app.ApplicationPackageManager");
            BaseMethodHook authorityHook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length >= 1 && param.args[0] instanceof String auth) {
                        param.args[0] = rewritePrefix(auth, origPkg, curPkg);
                    }
                }
            };
            try {
                HMethod.hookMethod(apmClass.getDeclaredMethod("resolveContentProvider", String.class, int.class), authorityHook);
                count++;
            } catch (NoSuchMethodException ignored) {}
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    HMethod.hookMethod(apmClass.getDeclaredMethod(
                            "resolveContentProvider", String.class, PackageManager.ComponentInfoFlags.class), authorityHook);
                    count++;
                } catch (NoSuchMethodException ignored) {}
            }

            BaseMethodHook pkgInfoHook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (SignatureSpoofHook.isBypassed()) return;
                    if (param.args != null && param.args.length >= 1 && origPkg.equals(param.args[0])) {
                        param.args[0] = curPkg;
                    }
                }
            };
            try {
                HMethod.hookMethod(apmClass.getDeclaredMethod("getPackageInfo", String.class, int.class), pkgInfoHook);
                count++;
            } catch (NoSuchMethodException ignored) {}
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    HMethod.hookMethod(apmClass.getDeclaredMethod(
                            "getPackageInfo", String.class, PackageManager.PackageInfoFlags.class), pkgInfoHook);
                    count++;
                } catch (NoSuchMethodException ignored) {}
            }
        } catch (Throwable t) {
            Log.w(TAG, "PackageRenameHook: ApplicationPackageManager hook skipped", t);
        }
        return count;
    }

    private static int hookUri(String origPkg, String curPkg) {
        int count = 0;
        try {
            Method parse = Uri.class.getDeclaredMethod("parse", String.class);
            HMethod.hookMethod(parse, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(SKIP_URI_REWRITE.get())) return;
                    if (param.args != null && param.args.length >= 1 && param.args[0] instanceof String s
                            && s.contains(origPkg)) {
                        param.args[0] = rewriteUriString(s, origPkg, curPkg);
                    }
                }
            });
            count++;
        } catch (Throwable t) {
            Log.w(TAG, "PackageRenameHook: Uri.parse hook skipped", t);
        }

        try {
            BaseMethodHook authHook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(SKIP_URI_REWRITE.get())) return;
                    if (param.args != null && param.args.length >= 1 && param.args[0] instanceof String auth
                            && auth.contains(origPkg)) {
                        param.args[0] = rewritePrefix(auth, origPkg, curPkg);
                    }
                }
            };
            HMethod.hookMethod(Uri.Builder.class.getDeclaredMethod("authority", String.class), authHook);
            count++;
            HMethod.hookMethod(Uri.Builder.class.getDeclaredMethod("encodedAuthority", String.class), authHook);
            count++;
        } catch (Throwable t) {
            Log.w(TAG, "PackageRenameHook: Uri.Builder authority hook skipped", t);
        }
        return count;
    }

    private static int hookNotificationImageProvider(
            ClassLoader hostClassLoader, String origPkg, String curPkg) {
        if (hostClassLoader == null) return 0;
        try {
            Class<?> nipClass = hostClassLoader.loadClass("org.telegram.messenger.NotificationImageProvider");
            Method openFile = nipClass.getDeclaredMethod("openFile", Uri.class, String.class);
            HMethod.hookMethod(openFile, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Uri uri)) {
                        return;
                    }
                    String auth = uri.getAuthority();
                    String reverted = revertNotificationAuthority(auth, origPkg, curPkg);
                    if (auth != null && !auth.equals(reverted)) {
                        Boolean prev = SKIP_URI_REWRITE.get();
                        SKIP_URI_REWRITE.set(Boolean.TRUE);
                        try {
                            param.args[0] = uri.buildUpon().authority(reverted).build();
                        } finally {
                            SKIP_URI_REWRITE.set(prev != null ? prev : Boolean.FALSE);
                        }
                    }
                }
            });
            return 1;
        } catch (Throwable t) {
            Log.w(TAG, "PackageRenameHook: NotificationImageProvider hook skipped", t);
            return 0;
        }
    }

    private static int hookIntentSetPackage(String origPkg, String curPkg) {
        try {
            Method setPkg = Intent.class.getDeclaredMethod("setPackage", String.class);
            HMethod.hookMethod(setPkg, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length >= 1 && origPkg.equals(param.args[0])) {
                        param.args[0] = curPkg;
                    }
                }
            });
            return 1;
        } catch (Throwable t) {
            Log.w(TAG, "PackageRenameHook: Intent.setPackage hook skipped", t);
            return 0;
        }
    }
}
