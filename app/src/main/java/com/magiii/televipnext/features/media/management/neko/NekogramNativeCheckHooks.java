package com.magiii.televipnext.features.media.management.neko;

import android.view.View;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.media.management.MediaEntry;
import com.magiii.televipnext.features.media.management.MediaKey;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

final class NekogramNativeCheckHooks {
    interface Selection {
        boolean isVirtuallySelected(View cell, MediaKey key);
    }

    private static final Set<Method> HOOKED = new HashSet<>();
    private static NekogramMediaBinding binding;
    private static Selection checker;

    private NekogramNativeCheckHooks() {}

    static synchronized boolean install(NekogramMediaBinding media, Selection selection) {
        if (media == null || selection == null) return false;
        binding = media;
        checker = selection;
        return true;
    }

    static synchronized void observe(View view, NekogramMediaCells.Checkbox access) {
        if (view == null || access == null || binding == null || checker == null
                || HOOKED.contains(access.setter)) return;

        try {
            XposedCompat.hookMethod(access.setter, new BaseMethodHook() {
                @Override protected void beforeMethod(MethodHookParam p) {
                    if (!(p.thisObject instanceof View) || p.args == null) return;
                    int checkedArg = access.album ? 1 : 0;
                    if (p.args.length <= checkedArg
                            || !Boolean.FALSE.equals(p.args[checkedArg])) return;
                    try {
                        Object message;
                        if (access.album) {
                            Object raw = access.bound.get(p.thisObject);
                            if (!(raw instanceof Object[])
                                    || !(p.args[0] instanceof Number)) return;
                            Object[] items = (Object[]) raw;
                            int index = ((Number) p.args[0]).intValue();
                            if (index < 0 || index >= items.length) return;
                            message = items[index];
                        } else {
                            message = access.bound.get(p.thisObject);
                        }
                        MediaEntry entry = binding.snapshot(message);
                        if (entry != null && checker.isVirtuallySelected(
                                (View) p.thisObject, entry.key)) {
                            p.args[checkedArg] = true;
                        }
                    } catch (Throwable error) {
                        Logger.e(error);
                    }
                }
            });
            HOOKED.add(access.setter);
        } catch (Throwable error) {
            Logger.e(error);
        }
    }
}
