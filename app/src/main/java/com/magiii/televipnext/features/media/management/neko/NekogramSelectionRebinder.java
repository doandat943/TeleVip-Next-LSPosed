package com.magiii.televipnext.features.media.management.neko;

import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import com.magiii.televipnext.features.media.management.MediaEntry;
import com.magiii.televipnext.features.media.management.MediaKey;
import com.magiii.televipnext.logging.Logger;

import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Refreshes visible native checks after the host recycles media cells. */
final class NekogramSelectionRebinder {
    interface Selection {
        boolean isActive();
        List<MediaEntry> snapshot();
    }

    private final WeakReference<ViewGroup> screen;
    private final NekogramMediaBinding binding;
    private final Selection selected;
    private ViewTreeObserver registeredObserver;
    private ViewTreeObserver.OnScrollChangedListener scrollListener;
    private ViewTreeObserver.OnGlobalLayoutListener layoutListener;
    private boolean queued;
    private boolean disposed;

    NekogramSelectionRebinder(ViewGroup root, NekogramMediaBinding binding,
                              Selection selected) {
        this.screen = new WeakReference<>(root);
        this.binding = binding;
        this.selected = selected;
    }

    void attach() {
        ViewGroup root = screen.get();
        if (disposed || root == null || !selected.isActive()) return;
        ViewTreeObserver observer = root.getViewTreeObserver();
        if (!observer.isAlive()) return;
        if (observer == registeredObserver) return;
        unregister();
        scrollListener = this::schedule;
        layoutListener = this::schedule;
        observer.addOnScrollChangedListener(scrollListener);
        observer.addOnGlobalLayoutListener(layoutListener);
        registeredObserver = observer;
    }

    void refreshNow() { schedule(); }

    private void schedule() {
        ViewGroup root = screen.get();
        if (queued || disposed || root == null || !selected.isActive()) return;
        queued = true;
        root.postOnAnimation(() -> {
            queued = false;
            if (disposed || !selected.isActive()) return;
            ViewGroup current = screen.get();
            if (current == null || !current.isAttachedToWindow()) return;
            Set<MediaKey> keys = new HashSet<>();
            for (MediaEntry entry : selected.snapshot()) keys.add(entry.key);
            if (keys.isEmpty()) return;
            try {
                NekogramVisibleSelection.refresh(current, binding, keys);
            } catch (Throwable error) {
                Logger.e(error);
            }
        });
    }

    void detach() {
        disposed = true;
        unregister();
    }

    private void unregister() {
        if (registeredObserver != null && registeredObserver.isAlive()) {
            if (scrollListener != null)
                registeredObserver.removeOnScrollChangedListener(scrollListener);
            if (layoutListener != null)
                registeredObserver.removeOnGlobalLayoutListener(layoutListener);
        }
        registeredObserver = null;
        scrollListener = null;
        layoutListener = null;
    }
}
