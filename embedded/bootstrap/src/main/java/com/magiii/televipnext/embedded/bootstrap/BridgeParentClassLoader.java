package com.magiii.televipnext.embedded.bootstrap;

/**
 * Isolates the TeleVip Next payload DEX from Telegram's bundled dependencies (OkHttp, Gson,
 * AndroidX, Kotlin, etc.) while routing only the thin native bridge package back to the
 * host ClassLoader.
 */
public final class BridgeParentClassLoader extends ClassLoader {

    private static final String BRIDGE_PREFIX = "com.magiii.televipnext.embedded.bootstrap.";

    private final ClassLoader hostClassLoader;

    public BridgeParentClassLoader(ClassLoader hostClassLoader) {
        super(resolveBootClassLoader());
        this.hostClassLoader = hostClassLoader;
    }

    private static ClassLoader resolveBootClassLoader() {
        ClassLoader sys = ClassLoader.getSystemClassLoader();
        ClassLoader parent = sys != null ? sys.getParent() : null;
        return parent != null ? parent : Object.class.getClassLoader();
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (name != null && name.startsWith(BRIDGE_PREFIX) && hostClassLoader != null) {
            return hostClassLoader.loadClass(name);
        }
        return super.loadClass(name, resolve);
    }
}
