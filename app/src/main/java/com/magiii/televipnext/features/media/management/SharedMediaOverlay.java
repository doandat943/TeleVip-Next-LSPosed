package com.magiii.televipnext.features.media.management;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;

import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Draws bookmark badges on recycled media cells and keeps virtual (>100)
 * selection checkmarks synchronized across scroll/layout passes.
 */
final class SharedMediaOverlay {
    interface BookmarkLookup {
        int bookmarkKind(MediaKey key);
    }

    interface SelectionSource {
        boolean isActive();
        List<MediaEntry> snapshot();
    }

    private static final int GOLD = Color.rgb(247, 189, 63);

    private final Map<View, BookmarkDrawable> attached = new WeakHashMap<>();
    private WeakReference<ViewGroup> currentRoot;
    private SharedMediaBinding binding;
    private BookmarkLookup bookmarkLookup;
    private ViewTreeObserver observer;
    private ViewTreeObserver.OnGlobalLayoutListener layoutListener;
    private ViewTreeObserver.OnScrollChangedListener scrollListener;
    private boolean scanQueued;
    private String cachedBoundaryLang;
    private String cachedBoundaryLabel;
    private float cachedBoundaryDensity = -1f;
    private float cachedBoundaryTextWidth = -1f;

    void sync(ViewGroup root, SharedMediaBinding media, BookmarkLookup lookup) {
        if (root == null || media == null || lookup == null) return;
        if (currentRoot == null || currentRoot.get() != root) {
            unwatch();
            attached.clear();
            currentRoot = new WeakReference<>(root);
        }
        binding = media;
        bookmarkLookup = lookup;
        watch(root);
        scan(root, 0);
    }

    void refreshBookmarks(ViewGroup root, SharedMediaBinding media, BookmarkLookup lookup) {
        sync(root, media, lookup);
        for (BookmarkDrawable drawable : attached.values()) {
            if (drawable != null) drawable.invalidateSelf();
        }
    }

    private void watch(ViewGroup root) {
        ViewTreeObserver tree = root.getViewTreeObserver();
        if (!tree.isAlive() || tree == observer) return;
        unwatch();
        layoutListener = this::queueScan;
        scrollListener = this::queueScan;
        tree.addOnGlobalLayoutListener(layoutListener);
        tree.addOnScrollChangedListener(scrollListener);
        observer = tree;
    }

    private void unwatch() {
        if (observer != null && observer.isAlive()) {
            if (layoutListener != null) observer.removeOnGlobalLayoutListener(layoutListener);
            if (scrollListener != null) observer.removeOnScrollChangedListener(scrollListener);
        }
        observer = null;
        layoutListener = null;
        scrollListener = null;
    }

    private void queueScan() {
        ViewGroup root = currentRoot == null ? null : currentRoot.get();
        if (scanQueued || root == null || !root.isAttachedToWindow()) return;
        scanQueued = true;
        root.postOnAnimation(() -> {
            scanQueued = false;
            ViewGroup current = currentRoot == null ? null : currentRoot.get();
            if (current == null || !current.isAttachedToWindow()) return;
            scan(current, 0);
        });
    }

    private void scan(View node, int depth) {
        if (node == null || depth > 30 || node.getVisibility() != View.VISIBLE) return;
        if (binding != null && SharedMediaCells.boundMessage(node, binding.messageClass) != null) {
            if (!attached.containsKey(node)) {
                BookmarkDrawable badge = new BookmarkDrawable(node);
                attached.put(node, badge);
                node.getOverlay().add(badge);
            }
            return;
        }
        if (node instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) node;
            for (int i = 0; i < group.getChildCount(); i++) {
                scan(group.getChildAt(i), depth + 1);
            }
        }
    }

    private final class BookmarkDrawable extends Drawable {
        private final WeakReference<View> owner;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private int alpha = 255;

        BookmarkDrawable(View cell) {
            owner = new WeakReference<>(cell);
            setBounds(0, 0, cell.getWidth(), cell.getHeight());
        }

        @Override
        public void draw(Canvas canvas) {
            View cell = owner.get();
            SharedMediaBinding resolved = binding;
            BookmarkLookup lookup = bookmarkLookup;
            if (cell == null || resolved == null || lookup == null
                    || cell.getVisibility() != View.VISIBLE
                    || cell.getWidth() < 24 || cell.getHeight() < 24) {
                return;
            }
            try {
                Object nativeMessage = SharedMediaCells.boundMessage(cell, resolved.messageClass);
                MediaEntry media = resolved.snapshot(nativeMessage);
                if (media == null) return;
                int kind = lookup.bookmarkKind(media.key);
                if (kind == MediaBookmarkPosition.NONE) return;

                float density = cell.getResources().getDisplayMetrics().density;
                float width = cell.getWidth();
                float height = cell.getHeight();
                int saved = canvas.save();
                canvas.clipRect(0, 0, width, height);
                paint.setColor(GOLD);
                paint.setAlpha(alpha);
                if (kind == MediaBookmarkPosition.EXACT) {
                    rect.set(density, density, width - density, height - density);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(2f * density);
                    canvas.drawRoundRect(rect, 4f * density, 4f * density, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setTextSize(18f * density);
                    canvas.drawText("★", 6f * density, 22f * density, paint);
                } else {
                    // Mark the boundary without treating the neighboring thumbnail as bookmarked.
                    boolean before = kind == MediaBookmarkPosition.BEFORE;
                    float y = before ? 2f * density : height - 2f * density;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(4f * density);
                    canvas.drawLine(0, y, width, y, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setTextSize(11f * density);
                    String langCode = Translator.getCurrentLangCode();
                    if (cachedBoundaryLabel == null || !Objects.equals(langCode, cachedBoundaryLang)) {
                        cachedBoundaryLang = langCode;
                        cachedBoundaryLabel = "★ " + Translator.get(Keys.ReadingCheckpointSection);
                        cachedBoundaryTextWidth = -1f;
                    }
                    if (density != cachedBoundaryDensity || cachedBoundaryTextWidth < 0f) {
                        cachedBoundaryDensity = density;
                        cachedBoundaryTextWidth = paint.measureText(cachedBoundaryLabel);
                    }
                    float labelWidth = Math.min(width - 4f * density,
                            cachedBoundaryTextWidth + 12f * density);
                    float top = before ? 4f * density : height - 23f * density;
                    rect.set(2f * density, top, 2f * density + labelWidth,
                            top + 20f * density);
                    paint.setColor(Color.argb(222, 28, 28, 28));
                    canvas.drawRoundRect(rect, 4f * density, 4f * density, paint);
                    paint.setColor(GOLD);
                    paint.setAlpha(alpha);
                    canvas.drawText(cachedBoundaryLabel, 8f * density, top + 14f * density, paint);
                }
                canvas.restoreToCount(saved);
            } catch (Throwable ignored) {
                // Recycled cell can momentarily lose its bound message.
            }
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    static final class SelectionRebinder {
        private final WeakReference<ViewGroup> screen;
        private final SharedMediaBinding binding;
        private final SelectionSource selected;
        private ViewTreeObserver registeredObserver;
        private ViewTreeObserver.OnScrollChangedListener scrollListener;
        private ViewTreeObserver.OnGlobalLayoutListener layoutListener;
        private boolean queued;
        private boolean disposed;

        SelectionRebinder(ViewGroup root, SharedMediaBinding binding, SelectionSource selected) {
            this.screen = new WeakReference<>(root);
            this.binding = binding;
            this.selected = selected;
        }

        void attach() {
            ViewGroup root = screen.get();
            if (disposed || root == null || !selected.isActive()) return;
            ViewTreeObserver vto = root.getViewTreeObserver();
            if (!vto.isAlive() || vto == registeredObserver) return;
            unregister();
            scrollListener = this::schedule;
            layoutListener = this::schedule;
            vto.addOnScrollChangedListener(scrollListener);
            vto.addOnGlobalLayoutListener(layoutListener);
            registeredObserver = vto;
        }

        void refreshNow() {
            schedule();
        }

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
                    SharedMediaCells.refreshVisible(current, binding, keys);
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
                if (scrollListener != null) {
                    registeredObserver.removeOnScrollChangedListener(scrollListener);
                }
                if (layoutListener != null) {
                    registeredObserver.removeOnGlobalLayoutListener(layoutListener);
                }
            }
            registeredObserver = null;
            scrollListener = null;
            layoutListener = null;
        }
    }
}
