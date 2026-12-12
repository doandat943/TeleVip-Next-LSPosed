package com.magiii.televipnext.features.media.management.neko;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import com.magiii.televipnext.features.media.management.MediaEntry;
import com.magiii.televipnext.features.media.management.MediaKey;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/** Draws bookmarks on their recycled media cells so markers scroll with the cells. */
final class NekogramMediaOverlay {
    interface Selection {
        boolean isBookmarked(MediaKey key);
    }

    private static final int GOLD = Color.rgb(247, 189, 63);

    private final Map<View, BookmarkDrawable> attached = new WeakHashMap<>();
    private WeakReference<ViewGroup> currentRoot;
    private NekogramMediaBinding binding;
    private Selection selection;
    private ViewTreeObserver observer;
    private ViewTreeObserver.OnGlobalLayoutListener layoutListener;
    private ViewTreeObserver.OnScrollChangedListener scrollListener;
    private boolean scanQueued;

    /** Called during the initial host draw and after a bookmark is toggled. */
    void sync(ViewGroup root, NekogramMediaBinding media, Selection selected) {
        if (root == null || media == null || selected == null) return;
        if (currentRoot == null || currentRoot.get() != root) {
            unwatch();
            attached.clear();
            currentRoot = new WeakReference<>(root);
        }
        binding = media;
        selection = selected;
        watch(root);
        scan(root, 0);
    }

    void refreshBookmarks(ViewGroup root, NekogramMediaBinding media, Selection selected) {
        sync(root, media, selected);
        for (Map.Entry<View, BookmarkDrawable> entry : attached.entrySet()) {
            BookmarkDrawable drawable = entry.getValue();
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
            if (layoutListener != null) {
                observer.removeOnGlobalLayoutListener(layoutListener);
            }
            if (scrollListener != null) {
                observer.removeOnScrollChangedListener(scrollListener);
            }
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
        if (binding != null
                && NekogramMediaCells.boundMessage(node, binding.messageClass) != null) {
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

        @Override public void draw(Canvas canvas) {
            View cell = owner.get();
            NekogramMediaBinding resolved = binding;
            Selection bookmarks = selection;
            if (cell == null || resolved == null || bookmarks == null
                    || cell.getVisibility() != View.VISIBLE
                    || cell.getWidth() < 24 || cell.getHeight() < 24) return;
            try {
                Object nativeMessage = NekogramMediaCells.boundMessage(cell, resolved.messageClass);
                MediaEntry media = resolved.snapshot(nativeMessage);
                if (media == null || !bookmarks.isBookmarked(media.key)) return;

                float density = cell.getResources().getDisplayMetrics().density;
                float width = cell.getWidth();
                float height = cell.getHeight();
                int saved = canvas.save();
                canvas.clipRect(0, 0, width, height);
                rect.set(density, density, width - density, height - density);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2f * density);
                paint.setColor(GOLD);
                paint.setAlpha(alpha);
                canvas.drawRoundRect(rect, 4f * density, 4f * density, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setTextSize(18f * density);
                canvas.drawText("★", 6f * density, 22f * density, paint);
                canvas.restoreToCount(saved);
            } catch (Throwable ignored) {
                // A recycled cell can momentarily lose its bound message.
            }
        }

        @Override public void setAlpha(int a) {
            alpha = a;
            invalidateSelf();
        }
        @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            invalidateSelf();
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
