package com.magiii.televipnext.features.media.management.neko;

import android.view.View;
import com.magiii.televipnext.utils.Utils;

/**
 * Resolve the client's RecyclerView through the host ClassLoader. LSPosed
 * may load a separate androidx RecyclerView from the module APK, so a Java
 * instanceof check against the module's RecyclerView is not reliable.
 */
final class NekogramHostViews {
    private static volatile Class<?> hostRecycler;
    private static volatile ClassLoader lastLoader;

    private NekogramHostViews() { }

    static boolean isRecycler(View view) {
        if (view == null) return false;
        ClassLoader loader = Utils.classLoader != null
                ? Utils.classLoader : view.getClass().getClassLoader();
        Class<?> clazz = hostRecycler;
        if (clazz == null || lastLoader != loader) {
            synchronized (NekogramHostViews.class) {
                if (hostRecycler == null || lastLoader != loader) {
                    try {
                        hostRecycler = Class.forName(
                                "androidx.recyclerview.widget.RecyclerView", false, loader);
                        lastLoader = loader;
                    } catch (Throwable t) {
                        return false;
                    }
                }
                clazz = hostRecycler;
            }
        }
        return clazz.isInstance(view);
    }
}
