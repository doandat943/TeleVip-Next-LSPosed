package com.magiii.televipnext.features.media.management.neko;

import android.view.View;
import android.view.ViewGroup;

import com.magiii.televipnext.features.media.management.MediaEntry;
import com.magiii.televipnext.features.media.management.MediaKey;

import java.util.Set;

/** Keeps recycled thumbnail checkboxes consistent with virtual selection. */
final class NekogramVisibleSelection {
    private NekogramVisibleSelection() {}

    static void refresh(ViewGroup root, NekogramMediaBinding binding, Set<MediaKey> selected) {
        if (root != null && binding != null && selected != null && !selected.isEmpty()) {
            walk(root, binding, selected, true, 0, new int[]{0});
        }
    }

    /** Clear all visible checkboxes when Telegram exits selection mode. */
    static void clearVisible(ViewGroup root, NekogramMediaBinding binding,
                             Set<MediaKey> selected) {
        if (root == null || selected == null || selected.isEmpty()) return;
        walk(root, binding, selected, false, 0, new int[]{0});
    }

    /** Immediately clear the native-looking check on a manually deselected
     * extra item; changing the virtual state alone leaves a stale green tick. */
    static void uncheck(ViewGroup root, NekogramMediaBinding binding, MediaKey key) {
        if (root == null || key == null) return;
        walk(root, binding, java.util.Collections.singleton(key),
                false, 0, new int[]{0});
    }

    private static void walk(View view, NekogramMediaBinding binding, Set<MediaKey> selected,
                             boolean checked, int depth, int[] budget) {
        if (depth > 28 || budget[0]++ > 3500 || view.getVisibility() != View.VISIBLE) return;

        NekogramMediaCells.Checkbox access =
                NekogramMediaCells.checkbox(view.getClass(), binding.messageClass);
        if (access != null) {
            NekogramNativeCheckHooks.observe(view, access);
            try {
                if (access.album) {
                    Object list = access.bound.get(view);
                    if (list instanceof Object[]) {
                        Object[] messages = (Object[]) list;
                        for (int i = 0; i < messages.length; i++) {
                            MediaEntry message = binding.snapshot(messages[i]);
                            if (message == null) continue;
                            if (!selected.contains(message.key)) continue;
                            access.setter.invoke(view, i, checked, false);
                        }
                    }
                } else {
                    MediaEntry message = binding.snapshot(access.bound.get(view));
                    if (message != null) {
                        if (selected.contains(message.key)) {
                            access.setter.invoke(view, checked, false);
                        }
                    }
                }
            } catch (Throwable ignored) {
                // A recycled cell may lose its bound media during refresh.
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child != null) walk(child, binding, selected, checked, depth + 1, budget);
            }
        }
    }
}
