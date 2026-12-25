package com.magiii.televipnext.features.media.management;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.telegram.clients.ClientManager;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Multi-client {@code SharedMediaLayout} adapter for select-all/range, album-safe
 * >100-item bulk forwarding, and per-chat/topic media bookmarks.
 */
final class SharedMediaHooks {
    private static final int MAX_HOST_SELECTION = 100;
    private static final WeakHashMap<FrameLayout, Session> SCREENS = new WeakHashMap<>();
    private static volatile boolean installed;
    private static SharedMediaBinding binding;

    private SharedMediaHooks() {}

    static synchronized void install() {
        if (installed || !MediaManagementFeature.isEnabled()
                || XposedCompat.getBackend() == null) {
            return;
        }
        SharedMediaBinding resolved = SharedMediaBinding.resolve();
        if (resolved == null) {
            Logger.w("MediaManagement: shared-media mapping incomplete; feature disabled for this client");
            return;
        }
        try {
            binding = resolved;
            XposedCompat.hookMethod(resolved.setSelectionMode, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam p) {
                    if (!enabled() || !(p.thisObject instanceof FrameLayout)
                            || p.args == null || p.args.length != 1
                            || !Boolean.FALSE.equals(p.args[0])) {
                        return;
                    }
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    Session existing;
                    synchronized (SCREENS) {
                        existing = SCREENS.get(layout);
                    }
                    if (existing != null) clearSelectionState(layout, existing, false);
                }

                @Override
                protected void afterMethod(MethodHookParam p) {
                    if (!enabled() || !(p.thisObject instanceof FrameLayout)
                            || p.args == null || p.args.length != 1
                            || !Boolean.FALSE.equals(p.args[0])) {
                        return;
                    }
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    Session existing;
                    synchronized (SCREENS) {
                        existing = SCREENS.get(layout);
                    }
                    if (existing != null) {
                        try {
                            if (!binding.selectionMode(layout)) {
                                binding.clearNativeSelected(layout);
                                binding.refreshVisibleCells(layout);
                                existing.scheduleNormalJump(layout);
                            }
                        } catch (Throwable error) {
                            Logger.e(error);
                        }
                    }
                }
            });

            XposedCompat.hookMethod(resolved.itemLongClick, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam p) {
                    if (!active(p) || !(p.thisObject instanceof FrameLayout)) return;
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    if (p.args != null && p.args.length > 0) touched(layout, p.args[0]);
                    synchronize(layout);
                }
            });

            XposedCompat.hookMethod(resolved.itemClick, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam p) {
                    if (!enabled() || !(p.thisObject instanceof FrameLayout)
                            || p.args == null || p.args.length < 3) {
                        return;
                    }
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    Session state = session(layout);
                    if (state.syncingNative) return;
                    try {
                        MediaEntry item = binding.snapshot(p.args[2]);
                        if (item == null) return;
                        int count = binding.nativeCount(layout);
                        if (count <= 0) return;
                        if (contains(binding.selected(layout), item.key)) return;
                        boolean virtual = state.overflow.contains(item.key);
                        if (!virtual && count < MAX_HOST_SELECTION) return;

                        state.overflow.setSelected(item, !virtual);
                        state.selection.setSelected(item, !virtual);
                        state.lastTouched = item.key;
                        p.setResult(null);
                        if (virtual) {
                            SharedMediaCells.uncheckVisible(layout, binding, item.key);
                        }
                        synchronize(layout);
                        SharedMediaCells.refreshVisible(layout, binding, selectedKeys(state.selection.snapshot()));
                        layout.invalidate();
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam p) {
                    if (!active(p) || !(p.thisObject instanceof FrameLayout)) return;
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    if (session(layout).syncingNative) return;
                    if (p.args != null && p.args.length > 2) touched(layout, p.args[2]);
                    synchronize(layout);
                }
            });

            if (resolved.mediaAction != null) {
                XposedCompat.hookMethod(resolved.mediaAction, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam p) {
                        if (!enabled() || !(p.thisObject instanceof FrameLayout) || p.args == null) return;
                        Integer id = p.args.length > resolved.mediaActionIdIndex
                                && p.args[resolved.mediaActionIdIndex] instanceof Number
                                ? ((Number) p.args[resolved.mediaActionIdIndex]).intValue()
                                : null;
                        View view = p.args.length > resolved.mediaActionViewIndex
                                && p.args[resolved.mediaActionViewIndex] instanceof View
                                ? (View) p.args[resolved.mediaActionViewIndex]
                                : null;
                        handleMediaActionBefore(p, (FrameLayout) p.thisObject, view, id,
                                resolved.selectedForForward == null && resolved.forwardDelegateMethod == null);
                    }

                    @Override
                    protected void afterMethod(MethodHookParam p) {
                        if (!(p.thisObject instanceof FrameLayout)) return;
                        handleMediaActionAfter((FrameLayout) p.thisObject);
                    }
                });
            } else if (resolved.actionHandlerOnClick != null) {
                XposedCompat.hookMethod(resolved.actionHandlerOnClick, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam p) {
                        if (!enabled() || p.thisObject == null || p.args == null || p.args.length == 0) {
                            return;
                        }
                        Object owner = binding.resolveOwnerLayout(p.thisObject);
                        if (!(owner instanceof FrameLayout)) return;
                        View clicked = p.args[0] instanceof View ? (View) p.args[0] : null;
                        Integer id = clicked != null && clicked.getTag() instanceof Integer
                                ? (Integer) clicked.getTag() : null;
                        handleMediaActionBefore(p, (FrameLayout) owner, clicked, id,
                                resolved.selectedForForward == null && resolved.forwardDelegateMethod == null);
                    }

                    @Override
                    protected void afterMethod(MethodHookParam p) {
                        if (p.thisObject == null) return;
                        Object owner = binding.resolveOwnerLayout(p.thisObject);
                        if (!(owner instanceof FrameLayout)) return;
                        handleMediaActionAfter((FrameLayout) owner);
                    }
                });
            }

            if (resolved.selectedForForward != null) {
                XposedCompat.hookMethod(resolved.selectedForForward, new BaseMethodHook() {
                    @Override
                    @SuppressWarnings("unchecked")
                    protected void afterMethod(MethodHookParam p) {
                        if (!active(p) || !(p.thisObject instanceof FrameLayout)
                                || !(p.getResult() instanceof ArrayList)) {
                            return;
                        }
                        FrameLayout layout = (FrameLayout) p.thisObject;
                        Session s = session(layout);
                        MediaForwardRegistry.Pending plan = s.pendingForward;
                        if (plan == null) return;
                        s.pendingForward = null;
                        ArrayList<Object> selection = (ArrayList<Object>) p.getResult();
                        try {
                            MediaForwardRegistry.register(selection, plan);
                            p.setResult(selection);
                        } catch (Throwable failure) {
                            Logger.e(failure);
                            selection.clear();
                            p.setResult(selection);
                            notice(layout.getContext(), text(Keys.MediaForwardUnverified));
                        }
                    }
                });
            }

            if (resolved.forwardDelegateMethod != null) {
                XposedCompat.hookMethod(resolved.forwardDelegateMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam p) {
                        if (!enabled() || p.thisObject == null) return;
                        Object owner = binding.resolveOwnerLayout(p.thisObject);
                        if (!(owner instanceof FrameLayout)) return;
                        FrameLayout layout = (FrameLayout) owner;
                        Session s = session(layout);
                        if (s.activeForwardPlan == null || s.overflow.size() == 0) return;
                        s.hydratedDelegateSlots = binding.hydrateOverflowIntoSelected(
                                layout, s.overflow.snapshot());
                    }

                    @Override
                    protected void afterMethod(MethodHookParam p) {
                        if (p.thisObject == null) return;
                        Object owner = binding.resolveOwnerLayout(p.thisObject);
                        if (!(owner instanceof FrameLayout)) return;
                        FrameLayout layout = (FrameLayout) owner;
                        Session s = session(layout);
                        if (s.hydratedDelegateSlots != null && !s.hydratedDelegateSlots.isEmpty()) {
                            binding.restoreOverflowFromSelected(layout, s.hydratedDelegateSlots);
                            s.hydratedDelegateSlots = null;
                        }
                        s.activeForwardPlan = null;
                    }
                });
            }

            Method draw = resolved.layoutClass.getDeclaredMethod("dispatchDraw", Canvas.class);
            XposedCompat.hookMethod(draw, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam p) {
                    if (!active(p) || !(p.thisObject instanceof FrameLayout)
                            || p.args == null || p.args.length == 0
                            || !(p.args[0] instanceof Canvas)) {
                        return;
                    }
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    Session s = session(layout);
                    try {
                        if (!s.lastNative.isEmpty() && binding.nativeCount(layout) == 0) {
                            s.selection.clear();
                            s.overflow.clear();
                            s.lastNative.clear();
                            s.pendingForward = null;
                            s.activeForwardPlan = null;
                            s.lastTouched = null;
                            s.toolbar.detach();
                        }
                    } catch (Throwable ignored) {
                        // Drawing must never crash the host screen.
                    }
                    s.overlay.sync(layout, binding, s);
                    if (s.enhancedBookmarks) s.updateBookmarkMarker(layout);
                    s.scheduleNormalJump(layout);
                    s.advancePendingMediaJump(layout);
                }
            });

            SharedMediaCells.installCheckHooks(binding, (cell, key) -> {
                synchronized (SCREENS) {
                    for (Session candidate : SCREENS.values()) {
                        FrameLayout owner = candidate.layout.get();
                        if (owner == null || !owner.isShown()
                                || !binding.selectionMode(owner)
                                || !candidate.overflow.contains(key)) {
                            continue;
                        }
                        return true;
                    }
                }
                return false;
            });
            installed = true;
        } catch (Throwable t) {
            Logger.e(t);
            binding = null;
        }
    }

    private static void handleMediaActionBefore(
            BaseMethodHook.MethodHookParam p,
            FrameLayout layout,
            View clickedView,
            Integer actionId,
            boolean hydrateInline) {
        Session s = session(layout);
        try {
            int nativeCount = binding.nativeCount(layout);
            if (s.selection.size() <= nativeCount) return;
            if (!binding.isForwardAction(layout, clickedView, actionId)) {
                p.setResult(null);
                notice(layout.getContext(), text(Keys.MediaBulkForwardPending));
                return;
            }
            try {
                List<MediaEntry> real = binding.selected(layout);
                if (!BulkMediaSelection.verifyNativeSelection(nativeCount, real, 0)) {
                    throw new IllegalStateException("Native selection mismatch");
                }
                Set<MediaKey> checked = selectedKeys(real);
                for (MediaEntry extra : s.overflow.snapshot()) {
                    if (!checked.add(extra.key)) {
                        throw new IllegalStateException("Duplicate virtual media");
                    }
                }
                if (checked.size() != s.selection.size()
                        || !checked.equals(selectedKeys(s.selection.snapshot()))) {
                    throw new IllegalStateException("Selection identity mismatch");
                }
                int tab = binding.tab(layout);
                List<MediaEntry> loaded = binding.loaded(layout, tab);
                MediaForwardRegistry.BoundaryEvidence boundaries =
                        binding.forwardBoundaryEvidence(layout, tab, loaded);
                MediaForwardRegistry.Pending plan = MediaForwardRegistry.prepare(
                        loaded, s.selection.snapshot(), boundaries);

                if (binding.selectedForForward != null) {
                    s.pendingForward = plan;
                } else {
                    MediaForwardRegistry.registerPlan(plan);
                    s.activeForwardPlan = plan;
                    if (hydrateInline) {
                        s.hydratedInlineSlots = binding.hydrateOverflowIntoSelected(
                                layout, s.overflow.snapshot());
                    }
                }
            } catch (Throwable unsafe) {
                s.pendingForward = null;
                s.activeForwardPlan = null;
                p.setResult(null);
                Logger.w("MediaManagement: unsafe incomplete media selection ("
                        + unsafe.getClass().getSimpleName()
                        + ", reason=" + unsafe.getMessage() + ")");
                notice(layout.getContext(), text(Keys.MediaForwardUnverified));
            }
        } catch (Throwable t) {
            p.setResult(null);
            Logger.e(t);
            notice(layout.getContext(), text(Keys.MediaOperationFailed));
        }
    }

    private static void handleMediaActionAfter(FrameLayout layout) {
        Session s = session(layout);
        if (s.hydratedInlineSlots != null && !s.hydratedInlineSlots.isEmpty()) {
            binding.restoreOverflowFromSelected(layout, s.hydratedInlineSlots);
            s.hydratedInlineSlots = null;
        }
        if (s.pendingForward != null) {
            s.pendingForward = null;
            notice(layout.getContext(), text(Keys.MediaForwardUnverified));
        }
    }

    private static boolean active(BaseMethodHook.MethodHookParam p) {
        return !p.hasThrowable() && enabled();
    }

    private static boolean enabled() {
        return installed && binding != null && MediaManagementFeature.isEnabled();
    }

    private static Session session(FrameLayout layout) {
        synchronized (SCREENS) {
            Session result = SCREENS.get(layout);
            if (result == null) {
                result = new Session(layout);
                SCREENS.put(layout, result);
            }
            return result;
        }
    }

    private static boolean contains(List<MediaEntry> items, MediaKey key) {
        for (MediaEntry item : items) {
            if (item.key.equals(key)) return true;
        }
        return false;
    }

    private static Set<MediaKey> selectedKeys(List<MediaEntry> items) {
        Set<MediaKey> result = new HashSet<>();
        for (MediaEntry item : items) result.add(item.key);
        return result;
    }

    private static void touched(FrameLayout layout, Object message) {
        MediaEntry entry = binding.snapshot(message);
        if (entry != null) session(layout).lastTouched = entry.key;
    }

    private static void clearSelectionState(FrameLayout layout, Session s, boolean clearNative) {
        try {
            Set<MediaKey> checked = selectedKeys(s.selection.snapshot());
            s.overflow.clear();
            if (!checked.isEmpty()) {
                SharedMediaCells.clearVisible(layout, binding, checked);
            }
        } catch (Throwable error) {
            Logger.e(error);
        }
        s.selection.clear();
        s.overflow.clear();
        s.lastNative.clear();
        s.pendingForward = null;
        s.activeForwardPlan = null;
        s.lastTouched = null;
        s.toolbar.detach();
        if (s.rebinder != null) {
            s.rebinder.detach();
            s.rebinder = null;
        }
        if (clearNative) {
            try {
                binding.clearNativeSelected(layout);
            } catch (Throwable error) {
                Logger.e(error);
            }
        }
        layout.invalidate();
    }

    private static void synchronize(FrameLayout layout) {
        Session s = session(layout);
        if (s.syncingNative) return;
        try {
            if (!binding.selectionMode(layout)) {
                clearSelectionState(layout, s, false);
                s.scheduleNormalJump(layout);
                return;
            }
            List<MediaEntry> selected = binding.selected(layout);
            Set<MediaKey> now = new HashSet<>();
            for (MediaEntry item : selected) now.add(item.key);
            if (!s.lastNative.isEmpty() && s.overflow.size() > 0
                    && Collections.disjoint(s.lastNative, now)) {
                s.overflow.clear();
                s.selection.clear();
                s.pendingForward = null;
                s.activeForwardPlan = null;
            }
            for (MediaKey removed : s.lastNative) {
                if (!now.contains(removed)) {
                    for (MediaEntry item : s.selection.snapshot()) {
                        if (removed.equals(item.key)) {
                            s.selection.setSelected(item, false);
                            break;
                        }
                    }
                }
            }
            for (MediaEntry item : selected) s.selection.setSelected(item, true);
            s.lastNative = now;
            if (selected.isEmpty()) {
                s.selection.clear();
                s.overflow.clear();
                s.pendingForward = null;
                s.activeForwardPlan = null;
                s.lastTouched = null;
            } else {
                s.selection.addAll(s.overflow.snapshot());
            }
            refresh(layout, s, selected.size());
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void refresh(FrameLayout layout, Session s, int nativeCount) {
        try {
            if (nativeCount == 0) {
                s.toolbar.detach();
                if (s.rebinder != null) {
                    s.rebinder.detach();
                    s.rebinder = null;
                }
                return;
            }
            if (s.rebinder == null) {
                s.rebinder = new SharedMediaOverlay.SelectionRebinder(
                        layout,
                        binding,
                        new SharedMediaOverlay.SelectionSource() {
                            @Override
                            public boolean isActive() {
                                return !s.selection.snapshot().isEmpty();
                            }

                            @Override
                            public List<MediaEntry> snapshot() {
                                return s.selection.snapshot();
                            }
                        });
            }
            s.rebinder.attach();
            s.rebinder.refreshNow();
            List<MediaEntry> entries = s.selection.snapshot();
            boolean allMarked = !entries.isEmpty();
            for (MediaEntry item : entries) {
                if (!s.bookmarks.contains(s.scope, item.key)) {
                    allMarked = false;
                    break;
                }
            }
            int total = s.selection.size();
            s.toolbar.update(binding.forwardAction(layout), nativeCount, total, allMarked,
                    MediaBookmarkStore.canBookmarkTab(binding.tab(layout)));
            if (total > nativeCount) {
                binding.setSelectionCount(layout, total);
            }
            layout.invalidate();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static final class NativeSyncResult {
        int count;
        boolean consistent;
    }

    private static NativeSyncResult synchronizeNative(FrameLayout layout, Session s) {
        NativeSyncResult outcome = new NativeSyncResult();
        if (s.syncingNative) return outcome;
        s.syncingNative = true;
        int rejected = 0;
        try {
            int tab = binding.tab(layout);
            List<MediaEntry> current = binding.selected(layout);
            Set<MediaKey> nativeKeys = new HashSet<>();
            for (MediaEntry item : current) nativeKeys.add(item.key);
            for (MediaEntry item : s.selection.snapshot()) {
                if (nativeKeys.contains(item.key)) {
                    s.overflow.setSelected(item, false);
                    continue;
                }
                if (nativeKeys.size() >= MAX_HOST_SELECTION) {
                    s.overflow.setSelected(item, true);
                    continue;
                }
                binding.invokeItemClick(layout, item.nativeMessage, tab);
                List<MediaEntry> after = binding.selected(layout);
                if (!contains(after, item.key)) {
                    rejected++;
                    continue;
                }
                nativeKeys.add(item.key);
                s.overflow.setSelected(item, false);
            }

            List<MediaEntry> nativeItems = binding.selected(layout);
            int rawCount = binding.nativeCount(layout);
            Set<MediaKey> actualKeys = new HashSet<>();
            for (MediaEntry item : nativeItems) actualKeys.add(item.key);
            outcome.consistent = BulkMediaSelection.verifyNativeSelection(rawCount, nativeItems, rejected);
            for (MediaEntry virtual : s.overflow.snapshot()) {
                if (!actualKeys.add(virtual.key)) outcome.consistent = false;
            }
            outcome.count = actualKeys.size();

            s.selection.clear();
            s.selection.addAll(nativeItems);
            if (outcome.consistent) s.selection.addAll(s.overflow.snapshot());

            if (outcome.consistent) {
                binding.setSelectionCount(layout, outcome.count);
                SharedMediaCells.refreshVisible(layout, binding, actualKeys);
                binding.refreshVisibleCells(layout);
                layout.post(() -> {
                    if (!enabled() || !layout.isAttachedToWindow()) return;
                    try {
                        List<MediaEntry> latest = binding.selected(layout);
                        Set<MediaKey> updatedKeys = new HashSet<>();
                        for (MediaEntry item : latest) updatedKeys.add(item.key);
                        if (BulkMediaSelection.verifyNativeSelection(binding.nativeCount(layout), latest, 0)) {
                            updatedKeys.addAll(selectedKeys(s.overflow.snapshot()));
                            binding.setSelectionCount(layout, updatedKeys.size());
                        }
                        SharedMediaCells.refreshVisible(layout, binding, updatedKeys);
                    } catch (Throwable failure) {
                        Logger.e(failure);
                    }
                });
            }
        } catch (Throwable t) {
            Logger.e(t);
            outcome.consistent = false;
        } finally {
            s.syncingNative = false;
            try {
                List<MediaEntry> authoritative = binding.selected(layout);
                s.selection.clear();
                s.selection.addAll(authoritative);
                if (outcome.consistent) {
                    s.selection.addAll(s.overflow.snapshot());
                } else {
                    s.overflow.clear();
                    s.pendingForward = null;
                    s.activeForwardPlan = null;
                }
            } catch (Throwable failure) {
                Logger.e(failure);
                outcome.consistent = false;
                s.selection.clear();
                s.overflow.clear();
                s.pendingForward = null;
                s.activeForwardPlan = null;
            }
        }
        if (rejected > 0) {
            Logger.w("MediaManagement: host rejected " + rejected + " media selections");
        }
        synchronize(layout);
        return outcome;
    }

    private static void reportSelection(FrameLayout layout, NativeSyncResult result) {
        if (!result.consistent) {
            notice(layout.getContext(), text(Keys.MediaOperationFailed));
        } else {
            notice(layout.getContext(), result.count + " " + text(Keys.MediaLoadedSelected));
        }
    }

    private static void selectLoaded(FrameLayout layout, Session s) {
        try {
            List<MediaEntry> loaded = binding.loaded(layout, binding.tab(layout));
            if (loaded.isEmpty()) {
                notice(layout.getContext(), text(Keys.MediaNoLoaded));
                return;
            }
            s.selection.addAll(loaded);
            reportSelection(layout, synchronizeNative(layout, s));
        } catch (Throwable t) {
            Logger.e(t);
            notice(layout.getContext(), text(Keys.MediaOperationFailed));
        }
    }

    private static void selectRange(FrameLayout layout, Session s) {
        try {
            List<MediaEntry> selectedItems = s.selection.snapshot();
            if (selectedItems.size() < 2) return;
            List<MediaEntry> loaded = binding.loaded(layout, binding.tab(layout));
            if (loaded.isEmpty()) {
                notice(layout.getContext(), text(Keys.MediaNoLoaded));
                return;
            }
            Set<MediaKey> selectedKeys = selectedKeys(selectedItems);
            int first = -1;
            int last = -1;
            int seen = 0;
            for (int i = 0; i < loaded.size(); i++) {
                if (selectedKeys.contains(loaded.get(i).key)) {
                    if (first < 0) first = i;
                    last = i;
                    seen++;
                }
            }
            if (first < 0 || last <= first || seen != selectedKeys.size()) {
                notice(layout.getContext(), text(Keys.MediaEndpointNotLoaded));
                return;
            }
            BulkMediaSelection range = new BulkMediaSelection();
            range.selectRange(loaded, loaded.get(first).key, loaded.get(last).key, true);
            s.selection.addAll(range.snapshot());
            reportSelection(layout, synchronizeNative(layout, s));
        } catch (Throwable t) {
            Logger.e(t);
            notice(layout.getContext(), text(Keys.MediaOperationFailed));
        }
    }

    private static void toggleBookmark(FrameLayout layout, Session s) {
        try {
            if (!MediaBookmarkStore.canBookmarkTab(binding.tab(layout))
                    || !binding.selectionMode(layout) || s.scope == null
                    || !s.scope.equals(binding.bookmarkScope(layout))) {
                return;
            }
            List<MediaEntry> entries = s.selection.snapshot();
            if (entries.size() != 1) return;
            MediaEntry only = entries.get(0);
            int tab = binding.tab(layout);
            boolean wasSaved = s.bookmarks.contains(s.scope, only.key);
            boolean written = s.bookmarks.set(s.scope, only.key, only.groupedId, tab, !wasSaved);
            if (!written || s.bookmarks.contains(s.scope, only.key) == wasSaved) {
                notice(layout.getContext(), text(Keys.MediaOperationFailed));
                return;
            }
            notice(layout.getContext(), text(wasSaved ? Keys.MediaUiBookmarkRemoved : Keys.MediaUiBookmarkAdded));
            if (s.enhancedBookmarks) {
                s.visibleMarker = null;
                s.lastMarkerCheckAt = 0;
            }
            s.overlay.refreshBookmarks(layout, binding, s);
            refresh(layout, s, binding.selected(layout).size());
        } catch (Throwable t) {
            Logger.e(t);
            notice(layout.getContext(), text(Keys.MediaOperationFailed));
        }
    }

    private static void jumpToBookmark(FrameLayout layout, Session s) {
        try {
            if (!MediaBookmarkStore.canBookmarkTab(binding.tab(layout))) return;
        } catch (Throwable ignored) {
            return;
        }
        if (binding.selectionMode(layout) || binding.isOwnProfile(layout)
                || s.scope == null || !s.scope.equals(binding.bookmarkScope(layout))) {
            return;
        }
        MediaBookmarkStore.Saved saved = s.bookmarks.get(s.scope);
        if (saved == null) return;
        if (saved.mediaTab != MediaBookmarkStore.PHOTOS_AND_VIDEOS_TAB) {
            notice(layout.getContext(), text(Keys.MediaBookmarkPhotoOnly));
            return;
        }
        s.pendingJump = new PendingMediaJump(saved, SystemClock.uptimeMillis(), s.enhancedBookmarks);
        s.advancePendingMediaJump(layout);
    }

    private static final class PendingMediaJump {
        final MediaBookmarkStore.Saved target;
        final long startedAt;
        final MediaBookmarkPageProgress pageProgress;
        int lastLoaded = -1;
        int unavailablePageChecks;
        boolean newerDirection;
        boolean retryQueued;
        long nextPagingCheckAt;
        int pagedCount;
        int headerAlignAttempts;
        boolean headerScrollRequested;
        long lastProgressAt;
        boolean switchingTab;

        PendingMediaJump(MediaBookmarkStore.Saved target, long startedAt, boolean enhancedBookmarks) {
            this.pageProgress = enhancedBookmarks ? new MediaBookmarkPageProgress() : null;
            this.target = target;
            this.startedAt = startedAt;
            this.lastProgressAt = startedAt;
        }
    }

    private static String text(String key) {
        String value = Translator.get(key);
        return value == null || value.trim().isEmpty() ? key : value;
    }

    private static void notice(Context ctx, String msg) {
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
    }

    private static final class Session implements SharedMediaOverlay.BookmarkLookup {
        final WeakReference<FrameLayout> layout;
        final BulkMediaSelection selection = new BulkMediaSelection();
        final BulkMediaSelection overflow = new BulkMediaSelection();
        MediaForwardRegistry.Pending pendingForward;
        MediaForwardRegistry.Pending activeForwardPlan;
        List<int[]> hydratedInlineSlots;
        List<int[]> hydratedDelegateSlots;
        final MediaBookmarkStore bookmarks;
        final MediaBookmarkStore.Scope scope;
        final boolean enhancedBookmarks = ClientManager.is(ClientManager.Client.Nekogram);
        PendingMediaJump pendingJump;
        boolean jumpQueued;
        MediaBookmarkPosition.Marker visibleMarker;
        long lastMarkerCheckAt;
        final SharedMediaOverlay overlay = new SharedMediaOverlay();
        final SharedMediaToolbar toolbar;
        final SharedMediaToolbar.BookmarkJumpButton normalJump;
        boolean normalJumpQueued;
        SharedMediaOverlay.SelectionRebinder rebinder;
        Set<MediaKey> lastNative = new HashSet<>();
        MediaKey lastTouched;
        boolean syncingNative;
        private int pagingRearmSerial;

        Session(FrameLayout root) {
            layout = new WeakReference<>(root);
            bookmarks = new MediaBookmarkStore(root.getContext());
            scope = binding.bookmarkScope(root);
            toolbar = new SharedMediaToolbar(new SharedMediaToolbar.SelectionActions() {
                @Override
                public void selectAll() {
                    FrameLayout v = layout.get();
                    if (v != null) selectLoaded(v, Session.this);
                }

                @Override
                public void selectRange() {
                    FrameLayout v = layout.get();
                    if (v != null) SharedMediaHooks.selectRange(v, Session.this);
                }

                @Override
                public void toggleBookmark() {
                    FrameLayout v = layout.get();
                    if (v != null) SharedMediaHooks.toggleBookmark(v, Session.this);
                }
            });
            normalJump = new SharedMediaToolbar.BookmarkJumpButton(() -> {
                FrameLayout v = layout.get();
                if (v != null) jumpToBookmark(v, Session.this);
            });
        }

        private void displayBookmarkMarker(FrameLayout candidate,
                                           MediaBookmarkPosition.Marker marker) {
            MediaBookmarkPosition.Marker previous = visibleMarker;
            visibleMarker = marker;
            if (marker == null && previous == null) return;
            if (marker != null && previous != null && marker.kind == previous.kind
                    && marker.key.equals(previous.key)) return;
            overlay.refreshBookmarks(candidate, binding, this);
        }

        /** Update the inferred reading boundary as the loaded media window changes. */
        void updateBookmarkMarker(FrameLayout candidate) {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastMarkerCheckAt < 650L) return;
            lastMarkerCheckAt = now;
            if (!enhancedBookmarks || scope == null || !scope.equals(binding.bookmarkScope(candidate))
                    || binding.selectionMode(candidate)) return;
            try {
                if (binding.tab(candidate) != 0) return;
                MediaBookmarkStore.Saved saved = bookmarks.get(scope);
                if (saved == null || saved.mediaTab != 0) {
                    displayBookmarkMarker(candidate, null);
                    return;
                }
                List<MediaEntry> loaded = binding.loaded(candidate, 0);
                MediaForwardRegistry.BoundaryEvidence edges =
                        binding.forwardBoundaryEvidence(candidate, 0, loaded);
                displayBookmarkMarker(candidate, MediaBookmarkPosition.locate(
                        loaded, saved.key, edges.newestComplete, edges.oldestComplete));
            } catch (Throwable ignored) {
                // Recycled media data can be empty while switching tabs.
            }
        }

        private void retryPendingMediaJump(FrameLayout candidate, PendingMediaJump pending) {
            if (pending.retryQueued) return;
            pending.retryQueued = true;
            candidate.postDelayed(() -> {
                pending.retryQueued = false;
                if (pendingJump == pending && layout.get() == candidate) {
                    advancePendingMediaJump(candidate);
                }
            }, 400L);
        }

        void advancePendingMediaJump(FrameLayout candidate) {
            if (pendingJump == null || jumpQueued || candidate == null
                    || !candidate.isShown() || !candidate.isAttachedToWindow()) {
                return;
            }
            jumpQueued = true;
            candidate.post(() -> {
                jumpQueued = false;
                FrameLayout live = layout.get();
                PendingMediaJump pending = pendingJump;
                if (live == null || pending == null || !live.isShown()
                        || binding.selectionMode(live)
                        || scope == null || !scope.equals(binding.bookmarkScope(live))) {
                    pendingJump = null;
                    return;
                }
                try {
                    long now = SystemClock.uptimeMillis();
                    if (now - pending.startedAt > 60000L || pending.pagedCount > 90) {
                        pendingJump = null;
                        notice(live.getContext(), text(Keys.MediaBookmarkNotLoaded));
                        return;
                    }
                    if (binding.tab(live) != pending.target.mediaTab) {
                        if (!pending.switchingTab) {
                            pending.switchingTab = true;
                            if (!binding.switchMediaTab(live, pending.target.mediaTab)) {
                                pendingJump = null;
                                notice(live.getContext(), text(Keys.MediaOperationFailed));
                                return;
                            }
                            live.postDelayed(() -> advancePendingMediaJump(live), 420L);
                        }
                        return;
                    }
                    pending.switchingTab = false;

                    int headerState = binding.prepareProfileHeaderForThumbnailJump(
                            live, !pending.headerScrollRequested);
                    if (headerState != 0) {
                        if (headerState < 0 || ++pending.headerAlignAttempts > 8) {
                            pendingJump = null;
                            Logger.w("MediaManagement: stopped bookmark jump because media row did not reach profile top");
                            notice(live.getContext(), text(Keys.MediaOperationFailed));
                            return;
                        }
                        pending.headerScrollRequested = true;
                        live.postDelayed(() -> advancePendingMediaJump(live), 100L);
                        return;
                    }
                    List<MediaEntry> loaded = binding.loaded(
                            live, pending.target.mediaTab);
                    if (!enhancedBookmarks) {
                        for (int i = 0; i < loaded.size(); i++) {
                            if (!pending.target.key.equals(loaded.get(i).key)) continue;
                            pendingJump = null;
                            if (!binding.scrollMediaThumbnail(live, pending.target.mediaTab, i)) {
                                notice(live.getContext(), text(Keys.MediaOperationFailed));
                            } else {
                                resumePaginationAfterBookmarkJump(live, pending.target);
                            }
                            return;
                        }
                        if (loaded.size() > 0 && loaded.size() != pending.lastLoaded) {
                            pending.lastLoaded = loaded.size();
                            pending.lastProgressAt = now;
                            if (!binding.requestOlderMedia(live, pending.target.mediaTab, loaded.size())) {
                                pendingJump = null;
                                notice(live.getContext(), text(Keys.MediaBookmarkNotLoaded));
                            } else {
                                pending.pagedCount++;
                            }
                        } else if (now - pending.lastProgressAt > 12000L) {
                            pendingJump = null;
                            notice(live.getContext(), text(Keys.MediaBookmarkNotLoaded));
                        }
                        return;
                    }
                    MediaForwardRegistry.BoundaryEvidence edges =
                            binding.forwardBoundaryEvidence(live,
                                    pending.target.mediaTab, loaded);
                    MediaBookmarkPosition.Marker marker = MediaBookmarkPosition.locate(
                            loaded, pending.target.key,
                            edges.newestComplete, edges.oldestComplete);
                    if (marker != null) {
                        pendingJump = null;
                        lastMarkerCheckAt = now;
                        displayBookmarkMarker(live, marker);
                        Logger.l("MediaManagement: bookmark reading position "
                                + (marker.kind == MediaBookmarkPosition.EXACT
                                        ? "exact" : "boundary")
                                + " (pages=" + pending.pagedCount
                                + ", loaded=" + loaded.size() + ")");
                        if (!binding.scrollMediaThumbnail(live, pending.target.mediaTab,
                                marker.index)) {
                            notice(live.getContext(), text(Keys.MediaOperationFailed));
                        } else {
                            resumePaginationAfterBookmarkJump(live, pending.target);
                        }
                        return;
                    }
                    // A page may replace the loaded window without changing its size.
                    boolean progressed = pending.pageProgress.update(loaded);
                    if (progressed) {
                        pending.lastProgressAt = now;
                        pending.unavailablePageChecks = 0;
                        pending.newerDirection = MediaBookmarkPosition.newerThanLoaded(
                                loaded, pending.target.key);
                        if ((pending.newerDirection && edges.newestComplete)
                                || (!pending.newerDirection && edges.oldestComplete)) {
                            pendingJump = null;
                            Logger.w("MediaManagement: reading position cannot be placed"
                                    + " in host timeline");
                            notice(live.getContext(), text(Keys.MediaBookmarkNotLoaded));
                            return;
                        }
                        boolean requested = pending.newerDirection
                                ? binding.requestNewerMedia(live, pending.target.mediaTab)
                                : binding.requestOlderMedia(live, pending.target.mediaTab,
                                        loaded.size());
                        if (!requested) {
                            pendingJump = null;
                            Logger.w("MediaManagement: bookmark page scroll unavailable");
                            notice(live.getContext(), text(Keys.MediaBookmarkNotLoaded));
                            return;
                        }
                        pending.pagedCount++;
                        pending.nextPagingCheckAt = now + 300L;
                        if (pending.pagedCount == 1 || pending.pagedCount % 10 == 0) {
                            Logger.l("MediaManagement: bookmark paging pages="
                                    + pending.pagedCount + " loaded=" + loaded.size());
                        }
                    } else if (now - pending.lastProgressAt > 12000) {
                        pendingJump = null;
                        Logger.w("MediaManagement: bookmark page stalled"
                                + " (pages=" + pending.pagedCount
                                + ", loaded=" + loaded.size() + ")");
                        notice(live.getContext(), text(Keys.MediaBookmarkNotLoaded));
                        return;
                    }
                    // Programmatic jumps may not trigger the native paging listener.
                    if (now >= pending.nextPagingCheckAt) {
                        boolean checked = binding.resumeNativePagingAfterBookmarkJump(
                                live, pending.target.mediaTab);
                        pending.nextPagingCheckAt = now + 1200L;
                        if (!checked && ++pending.unavailablePageChecks >= 3) {
                            pendingJump = null;
                            Logger.w("MediaManagement: native bookmark pagination"
                                    + " unavailable after retries");
                            notice(live.getContext(), text(Keys.MediaBookmarkNotLoaded));
                            return;
                        }
                        if (checked) pending.unavailablePageChecks = 0;
                    }
                    retryPendingMediaJump(live, pending);
                } catch (Throwable error) {
                    pendingJump = null;
                    Logger.e(error);
                    notice(live.getContext(), text(Keys.MediaOperationFailed));
                }
            });
        }

        private void resumePaginationAfterBookmarkJump(
                FrameLayout candidate, MediaBookmarkStore.Saved destination) {
            final int serial = ++pagingRearmSerial;
            candidate.postDelayed(() -> {
                if (serial != pagingRearmSerial || destination.mediaTab != 0) return;
                FrameLayout live = layout.get();
                if (live != candidate || !live.isShown() || !live.isAttachedToWindow()
                        || binding.selectionMode(live)
                        || scope == null || !scope.equals(binding.bookmarkScope(live))) {
                    return;
                }
                MediaBookmarkStore.Saved current = bookmarks.get(scope);
                if (current == null || !current.key.equals(destination.key)
                        || current.mediaTab != destination.mediaTab) {
                    return;
                }
                if (!binding.resumeNativePagingAfterBookmarkJump(live, destination.mediaTab)) {
                    candidate.postDelayed(() -> {
                        if (serial == pagingRearmSerial
                                && live.isShown() && live.isAttachedToWindow()
                                && !binding.selectionMode(live)
                                && scope.equals(binding.bookmarkScope(live))
                                && bindingTabMatches(live, destination.mediaTab)) {
                            binding.resumeNativePagingAfterBookmarkJump(live, destination.mediaTab);
                        }
                    }, 360L);
                }
            }, 380L);
        }

        private boolean bindingTabMatches(FrameLayout view, int desired) {
            try {
                return binding.tab(view) == desired;
            } catch (Throwable ignored) {
                return false;
            }
        }

        void scheduleNormalJump(FrameLayout candidate) {
            if (normalJumpQueued || candidate == null || !candidate.isAttachedToWindow()) return;
            normalJumpQueued = true;
            candidate.post(() -> {
                normalJumpQueued = false;
                FrameLayout live = layout.get();
                if (live == null || !live.isAttachedToWindow()) return;
                try {
                    if (scope == null || binding.isOwnProfile(live)) {
                        normalJump.detach();
                        return;
                    }
                    MediaBookmarkStore.Saved saved = bookmarks.get(scope);
                    boolean mediaTab = MediaBookmarkStore.canBookmarkTab(binding.tab(live));
                    normalJump.update(binding.normalSearchAction(live),
                            binding.selectionMode(live), mediaTab,
                            saved != null && scope.equals(binding.bookmarkScope(live)) && saved.mediaTab == 0);
                } catch (Throwable problem) {
                    Logger.e(problem);
                }
            });
        }

        @Override
        public int bookmarkKind(MediaKey key) {
            if (scope == null || key == null) return MediaBookmarkPosition.NONE;
            if (bookmarks.contains(scope, key)) return MediaBookmarkPosition.EXACT;
            if (!enhancedBookmarks) return MediaBookmarkPosition.NONE;
            MediaBookmarkPosition.Marker marker = visibleMarker;
            return marker != null && marker.key.equals(key) ? marker.kind : MediaBookmarkPosition.NONE;
        }
    }
}
