package com.magiii.televipnext.features.media.management.neko;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.media.management.BulkMediaSelection;
import com.magiii.televipnext.features.media.management.MediaBookmarkStore;
import com.magiii.televipnext.features.media.management.MediaBookmarkTabPolicy;
import com.magiii.televipnext.features.media.management.MediaEntry;
import com.magiii.televipnext.features.media.management.MediaKey;
import com.magiii.televipnext.features.media.management.NativeSelectionVerifier;
import com.magiii.televipnext.features.media.management.MediaForwardRegistry;
import com.magiii.televipnext.features.media.management.MediaManagementFeature;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Nekogram host adapter. Uses Telegram's native selection callback, native
 * selected SparseArrays, and existing native selection action bar. Only the
 * overflow above the host's 100-message cap is virtual; visually marked items
 * above the cap can NEVER be partly forwarded by the original host action.
 */
public final class NekogramMediaHooks {
    private static final int MAX_HOST_SELECTION = 100;
    private static final WeakHashMap<FrameLayout, Session> SCREENS = new WeakHashMap<>();
    private static volatile boolean installed;
    private static NekogramMediaBinding binding;

    private NekogramMediaHooks() {}

    public static synchronized void install() {
        if (installed || !MediaManagementFeature.isEnabled()
                || XposedCompat.getBackend() == null) return;
        NekogramMediaBinding resolved = NekogramMediaBinding.resolve();
        if (resolved == null) {
            Logger.w("MediaManagement: native selection mapping incomplete; feature disabled");
            return;
        }
        try {
            binding = resolved;
            Method setSelectionMode = resolved.setSelectionMode;
            XposedCompat.hookMethod(setSelectionMode, new BaseMethodHook() {
                @Override protected void beforeMethod(MethodHookParam p) {
                    if (!enabled() || !(p.thisObject instanceof FrameLayout)
                            || p.args == null || p.args.length != 1
                            || !Boolean.FALSE.equals(p.args[0])) return;
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    Session existing;
                    synchronized (SCREENS) { existing = SCREENS.get(layout); }
                    if (existing != null) clearSelectionState(layout, existing, false);
                }
                @Override protected void afterMethod(MethodHookParam p) {
                    if (!enabled() || !(p.thisObject instanceof FrameLayout)
                            || p.args == null || p.args.length != 1
                            || !Boolean.FALSE.equals(p.args[0])) return;
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    Session existing;
                    synchronized (SCREENS) { existing = SCREENS.get(layout); }
                    if (existing != null) {
                        try {
                            if (!binding.selectionMode(layout)) {
                                // Clear both native and virtual selections after exit.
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
                @Override protected void afterMethod(MethodHookParam p) {
                    if (!active(p) || !(p.thisObject instanceof FrameLayout)) return;
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    if (p.args != null && p.args.length > 0) touched(layout, p.args[0]);
                    synchronize(layout);
                }
            });
            XposedCompat.hookMethod(resolved.itemClick, new BaseMethodHook() {
                @Override protected void beforeMethod(MethodHookParam p) {
                    if (!enabled() || !(p.thisObject instanceof FrameLayout)
                            || p.args == null || p.args.length < 3) return;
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
                            NekogramVisibleSelection.uncheck(layout, binding, item.key);
                        }
                        synchronize(layout);
                        Set<MediaKey> visible = selectedKeys(state.selection.snapshot());
                        NekogramVisibleSelection.refresh(layout, binding, visible);
                        layout.invalidate();
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }

                @Override protected void afterMethod(MethodHookParam p) {
                    if (!active(p) || !(p.thisObject instanceof FrameLayout)) return;
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    if (session(layout).syncingNative) return;
                    if (p.args != null && p.args.length > 2) touched(layout, p.args[2]);
                    synchronize(layout);
                }
            });
            XposedCompat.hookMethod(resolved.mediaAction, new BaseMethodHook() {
                @Override protected void beforeMethod(MethodHookParam p) {
                    if (!enabled() || !(p.thisObject instanceof FrameLayout)
                            || p.args == null || p.args.length == 0) return;
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    Session s = session(layout);
                    try {
                        int nativeCount = binding.nativeCount(layout);
                        if (s.selection.size() <= nativeCount) return;
                        int action = ((Number) p.args[0]).intValue();
                        if (action != -100 && action != -101 && action != -102) {
                            // Never perform a native destructive or pin action
                            // on only the first 100 selected messages.
                            p.setResult(null);
                            notice(layout.getContext(), text(Keys.MediaBulkForwardPending));
                            return;
                        }
                        try {
                            // Never trust the top-left counter or virtual-only
                            // state as proof of the native forwarding payload.
                            List<MediaEntry> real = binding.selected(layout);
                            if (!NativeSelectionVerifier.matches(nativeCount, real, 0)) {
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
                            s.pendingForward = MediaForwardRegistry.prepare(
                                    loaded, s.selection.snapshot(), boundaries);
                        } catch (Throwable unsafe) {
                            s.pendingForward = null;
                            p.setResult(null);
                            Logger.w("MediaManagement: unsafe incomplete media selection ("
                                    + unsafe.getClass().getSimpleName()
                                    + ", reason=" + String.valueOf(unsafe.getMessage())
                                    + ")");
                            notice(layout.getContext(), text(Keys.MediaForwardUnverified));
                        }
                    } catch (Throwable t) {
                        p.setResult(null);
                        Logger.e(t);
                        notice(layout.getContext(), text(Keys.MediaOperationFailed));
                    }
                }

                @Override protected void afterMethod(MethodHookParam p) {
                    if (!(p.thisObject instanceof FrameLayout)) return;
                    Session s = session((FrameLayout) p.thisObject);
                    if (s.pendingForward != null) {
                        // The host did not produce a forward source; discard the plan.
                        s.pendingForward = null;
                        notice(((FrameLayout) p.thisObject).getContext(),
                                text(Keys.MediaForwardUnverified));
                    }
                }
            });
            XposedCompat.hookMethod(resolved.selectedForForward, new BaseMethodHook() {
                @Override protected void afterMethod(MethodHookParam p) {
                    if (!active(p) || !(p.thisObject instanceof FrameLayout)
                            || !(p.getResult() instanceof ArrayList)) return;
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    Session s = session(layout);
                    MediaForwardRegistry.Pending plan = s.pendingForward;
                    if (plan == null) return;
                    s.pendingForward = null;
                    @SuppressWarnings("unchecked")
                    ArrayList<Object> selection = (ArrayList<Object>) p.getResult();
                    try {
                        MediaForwardRegistry.register(selection, plan);
                        p.setResult(selection);
                    } catch (Throwable failure) {
                        Logger.e(failure);
                        // Block partial forwarding when native selection disagrees.
                        selection.clear();
                        p.setResult(selection);
                        notice(layout.getContext(), text(Keys.MediaForwardUnverified));
                    }
                }
            });
            Method draw = resolved.layoutClass.getDeclaredMethod("dispatchDraw", Canvas.class);
            XposedCompat.hookMethod(draw, new BaseMethodHook() {
                @Override protected void afterMethod(MethodHookParam p) {
                    if (!active(p) || !(p.thisObject instanceof FrameLayout)
                            || p.args == null || p.args.length == 0
                            || !(p.args[0] instanceof Canvas)) return;
                    FrameLayout layout = (FrameLayout) p.thisObject;
                    Session s = session(layout);
                    try {
                        if (!s.lastNative.isEmpty() && binding.nativeCount(layout) == 0) {
                            s.selection.clear();
                            s.overflow.clear();
                            s.lastNative.clear();
                            s.pendingForward = null;
                            s.lastTouched = null;
                            s.toolbar.detach();
                        }
                    } catch (Throwable ignored) {
                        // Drawing never crashes the native screen.
                    }
                    s.overlay.sync(layout, binding, s);
                    s.scheduleNormalJump(layout);
                    s.advancePendingMediaJump(layout);
                }
            });
            NekogramNativeCheckHooks.install(binding, (cell, key) -> {
                // Only the active screen may restore its selected checkbox state.
                synchronized (SCREENS) {
                    for (Session candidate : SCREENS.values()) {
                        FrameLayout owner = candidate.layout.get();
                        if (owner == null || !owner.isShown()
                                || !binding.selectionMode(owner)
                                || !candidate.overflow.contains(key)) continue;
                        // Only match active selection on the original screen.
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
        for (MediaEntry item : items) if (item.key.equals(key)) return true;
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

    private static void clearSelectionState(FrameLayout layout, Session s,
                                            boolean clearNative) {
        try {
            Set<MediaKey> checked = selectedKeys(s.selection.snapshot());
            // Disable the virtual-selection hook BEFORE drawing unchecked.
            // Otherwise it intercepts false and turns the check right back on.
            s.overflow.clear();
            if (!checked.isEmpty()) {
                NekogramVisibleSelection.clearVisible(layout, binding, checked);
            }
        } catch (Throwable error) {
            Logger.e(error);
        }
        s.selection.clear();
        s.overflow.clear();
        s.lastNative.clear();
        s.pendingForward = null;
        s.lastTouched = null;
        s.toolbar.detach();
        if (s.rebinder != null) {
            s.rebinder.detach();
            s.rebinder = null;
        }
        if (clearNative) {
            try { binding.clearNativeSelected(layout); }
            catch (Throwable error) { Logger.e(error); }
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
            if (!s.lastNative.isEmpty() && !s.overflow.snapshot().isEmpty()
                    && java.util.Collections.disjoint(s.lastNative, now)) {
                // Fresh selection must not restore overflow from an earlier send.
                s.overflow.clear();
                s.selection.clear();
                s.pendingForward = null;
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
                s.rebinder = new NekogramSelectionRebinder(layout, binding,
                        new NekogramSelectionRebinder.Selection() {
                            @Override public boolean isActive() {
                                return !s.selection.snapshot().isEmpty();
                            }
                            @Override public List<MediaEntry> snapshot() {
                                return s.selection.snapshot();
                            }
                        });
            }
            s.rebinder.attach();
            s.rebinder.refreshNow();
            List<MediaEntry> entries = s.selection.snapshot();
            boolean allMarked = !entries.isEmpty();
            for (MediaEntry item : entries) {
                if (!s.bookmarks.contains(s.scope, item.key)) { allMarked = false; break; }
            }
            int total = s.selection.size();
            s.toolbar.update(binding.forwardAction(layout), nativeCount,
                    total, allMarked, MediaBookmarkTabPolicy.canShowBookmark(
                            binding.tab(layout)));
            if (total > nativeCount) {
                // The extra selections are verified loaded MessageObject IDs
                // owned by this screen. The native arrays stay <=100, while
                // the displayed count includes our explicit virtual items.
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

    /** Syncs up to 100 native selections while retaining verified overflow. */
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
                binding.itemClick.invoke(layout, 0, null, item.nativeMessage, tab);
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
            outcome.consistent = NativeSelectionVerifier.matches(
                    rawCount, nativeItems, rejected);
            // Native and virtual selection keys must not overlap.
            for (MediaEntry virtual : s.overflow.snapshot()) {
                if (!actualKeys.add(virtual.key)) outcome.consistent = false;
            }
            outcome.count = actualKeys.size();

            s.selection.clear();
            s.selection.addAll(nativeItems);
            if (outcome.consistent) s.selection.addAll(s.overflow.snapshot());

            if (outcome.consistent) {
                // Avoid host count-animation races after bulk selection.
                binding.setSelectionCount(layout, outcome.count);
                NekogramVisibleSelection.refresh(layout, binding, actualKeys);
                binding.refreshVisibleCells(layout);
                layout.post(() -> {
                    if (!enabled() || !layout.isAttachedToWindow()) return;
                    try {
                        List<MediaEntry> latest = binding.selected(layout);
                        Set<MediaKey> updatedKeys = new HashSet<>();
                        for (MediaEntry item : latest) updatedKeys.add(item.key);
                        if (NativeSelectionVerifier.matches(
                                binding.nativeCount(layout), latest, 0)) {
                            updatedKeys.addAll(selectedKeys(s.overflow.snapshot()));
                            binding.setSelectionCount(layout, updatedKeys.size());
                        }
                        NekogramVisibleSelection.refresh(layout, binding, updatedKeys);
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
                // If an unexpected host exception interrupted a batch,
                // discard every uncommitted selection. The native arrays
                // must always remain the sole ground truth.
                List<MediaEntry> authoritative = binding.selected(layout);
                s.selection.clear();
                s.selection.addAll(authoritative);
                if (outcome.consistent) {
                    s.selection.addAll(s.overflow.snapshot());
                } else {
                    s.overflow.clear();
                    s.pendingForward = null;
                }
            } catch (Throwable failure) {
                Logger.e(failure);
                outcome.consistent = false;
                s.selection.clear();
                s.overflow.clear();
                s.pendingForward = null;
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
            notice(layout.getContext(),
                    result.count + " " + text(Keys.MediaLoadedSelected));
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

    /** Select the inclusive interval defined by the earliest and latest
     * currently checked media in the loaded timeline; no endpoint menu. */
    private static void selectRange(FrameLayout layout, Session s) {
        try {
            List<MediaEntry> selectedItems = s.selection.snapshot();
            if (selectedItems.size() < 2) return;
            List<MediaEntry> loaded = binding.loaded(layout, binding.tab(layout));
            if (loaded.isEmpty()) {
                notice(layout.getContext(), text(Keys.MediaNoLoaded));
                return;
            }
            Set<MediaKey> selectedKeys = new HashSet<>();
            for (MediaEntry item : selectedItems) selectedKeys.add(item.key);
            int first = -1, last = -1;
            for (int i = 0; i < loaded.size(); i++) {
                if (selectedKeys.contains(loaded.get(i).key)) {
                    if (first < 0) first = i;
                    last = i;
                }
            }
            int seen = 0;
            for (MediaEntry item : loaded) {
                if (selectedKeys.contains(item.key)) seen++;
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
            if (!MediaBookmarkTabPolicy.canShowBookmark(binding.tab(layout))
                    || !binding.selectionMode(layout) || s.scope == null
                    || !s.scope.equals(binding.bookmarkScope(layout))) return;
            List<MediaEntry> entries = s.selection.snapshot();
            if (entries.size() != 1) return;
            MediaEntry only = entries.get(0);
            int tab = binding.tab(layout);
            boolean wasSaved = s.bookmarks.contains(s.scope, only.key);
            boolean written = s.bookmarks.set(s.scope, only.key, only.groupedId,
                    tab, !wasSaved);
            if (!written || s.bookmarks.contains(s.scope, only.key) == wasSaved) {
                notice(layout.getContext(), text(Keys.MediaOperationFailed));
                return;
            }
            notice(layout.getContext(), text(wasSaved
                    ? Keys.MediaUiBookmarkRemoved : Keys.MediaUiBookmarkAdded));
            s.overlay.refreshBookmarks(layout, binding, s);
            refresh(layout, s, binding.selected(layout).size());
        } catch (Throwable t) {
            Logger.e(t);
            notice(layout.getContext(), text(Keys.MediaOperationFailed));
        }
    }

    private static void jumpToBookmark(FrameLayout layout, Session s) {
        try {
            if (!MediaBookmarkTabPolicy.canShowBookmark(binding.tab(layout))) return;
        } catch (Throwable ignored) {
            return; // Changing tabs mid-tap: never navigate from a non-media page.
        }
        if (binding.selectionMode(layout) || binding.isOwnProfile(layout)
                || s.scope == null
                || !s.scope.equals(binding.bookmarkScope(layout))) return;
        MediaBookmarkStore.Saved saved = s.bookmarks.get(s.scope);
        if (saved == null) return; // never open a different room's bookmark

        // A different media tab has its own adapter/row sections. Do not
        // navigate into ChatActivity or guess an adapter position.
        if (saved.mediaTab != 0) {
            notice(layout.getContext(), text(Keys.MediaBookmarkPhotoOnly));
            return;
        }
        s.pendingJump = new PendingMediaJump(saved, android.os.SystemClock.uptimeMillis());
        s.advancePendingMediaJump(layout);
    }

    private static final class PendingMediaJump {
        final MediaBookmarkStore.Saved target;
        final long startedAt;
        int lastLoaded = -1;
        int pagedCount;
        int headerAlignAttempts;
        boolean headerScrollRequested;
        long lastProgressAt;
        boolean switchingTab;

        PendingMediaJump(MediaBookmarkStore.Saved target, long startedAt) {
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

    private static final class Session implements NekogramMediaOverlay.Selection {
        final WeakReference<FrameLayout> layout;
        final BulkMediaSelection selection = new BulkMediaSelection();
        final BulkMediaSelection overflow = new BulkMediaSelection();
        MediaForwardRegistry.Pending pendingForward;
        final MediaBookmarkStore bookmarks;
        final MediaBookmarkStore.Scope scope;
        PendingMediaJump pendingJump;
        boolean jumpQueued;
        final NekogramMediaOverlay overlay = new NekogramMediaOverlay();
        final NekogramSelectionToolbar toolbar;
        final NekogramBookmarkJumpToolbar normalJump;
        boolean normalJumpQueued;
        NekogramSelectionRebinder rebinder;
        Set<MediaKey> lastNative = new HashSet<>();
        MediaKey lastTouched;
        boolean syncingNative;

        Session(FrameLayout root) {
            layout = new WeakReference<>(root);
            bookmarks = new MediaBookmarkStore(root.getContext());
            scope = binding.bookmarkScope(root);
            toolbar = new NekogramSelectionToolbar(new NekogramSelectionToolbar.Actions() {
                @Override public void selectAll() {
                    FrameLayout v = layout.get();
                    if (v != null) selectLoaded(v, Session.this);
                }

                @Override public void selectRange() {
                    FrameLayout v = layout.get();
                    if (v != null) NekogramMediaHooks.selectRange(v, Session.this);
                }

                @Override public void toggleBookmarks() {
                    FrameLayout v = layout.get();
                    if (v != null) toggleBookmark(v, Session.this);
                }

            });
            normalJump = new NekogramBookmarkJumpToolbar(() -> {
                FrameLayout v = layout.get();
                if (v != null) jumpToBookmark(v, Session.this);
            });
        }

        void advancePendingMediaJump(FrameLayout candidate) {
            if (pendingJump == null || jumpQueued || candidate == null
                    || !candidate.isShown() || !candidate.isAttachedToWindow()) return;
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
                    long now = android.os.SystemClock.uptimeMillis();
                    if (now - pending.startedAt > 60000 || pending.pagedCount > 90) {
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

                    // Align the outer profile before moving the inner thumbnail grid.
                    int headerState = binding.prepareProfileHeaderForThumbnailJump(
                            live, !pending.headerScrollRequested);
                    if (headerState != 0) {
                        if (headerState < 0 || ++pending.headerAlignAttempts > 8) {
                            pendingJump = null;
                            Logger.w("MediaManagement: stopped bookmark jump"
                                    + " because media row did not reach profile top");
                            notice(live.getContext(), text(Keys.MediaOperationFailed));
                            return;
                        }
                        pending.headerScrollRequested = true;
                        live.postDelayed(() -> advancePendingMediaJump(live), 100L);
                        return;
                    }
                    List<MediaEntry> loaded = binding.loaded(
                            live, pending.target.mediaTab);
                    for (int i = 0; i < loaded.size(); i++) {
                        if (!pending.target.key.equals(loaded.get(i).key)) continue;
                        pendingJump = null;
                        if (!binding.scrollMediaThumbnail(live, pending.target.mediaTab, i)) {
                            notice(live.getContext(), text(Keys.MediaOperationFailed));
                        } else {
                            // Restore native pagination after a direct position jump.
                            resumePaginationAfterBookmarkJump(live, pending.target);
                        }
                        return;
                    }
                    // Page only when the native loaded count advances.
                    if (loaded.size() > 0 && loaded.size() != pending.lastLoaded) {
                        pending.lastLoaded = loaded.size();
                        pending.lastProgressAt = now;
                        if (!binding.requestOlderMedia(live, pending.target.mediaTab,
                                loaded.size())) {
                            pendingJump = null;
                            notice(live.getContext(), text(Keys.MediaBookmarkNotLoaded));
                        } else {
                            pending.pagedCount++;
                        }
                    } else if (now - pending.lastProgressAt > 12000) {
                        pendingJump = null;
                        notice(live.getContext(), text(Keys.MediaBookmarkNotLoaded));
                    }
                } catch (Throwable error) {
                    pendingJump = null;
                    Logger.e(error);
                    notice(live.getContext(), text(Keys.MediaOperationFailed));
                }
            });
        }

        private int pagingRearmSerial;

        private void resumePaginationAfterBookmarkJump(
                FrameLayout candidate, MediaBookmarkStore.Saved destination) {
            final int serial = ++pagingRearmSerial;
            // Wait for the host's scroll-event throttle.
            candidate.postDelayed(() -> {
                if (serial != pagingRearmSerial
                        || destination.mediaTab != 0) return;
                FrameLayout live = layout.get();
                if (live != candidate || !live.isShown()
                        || !live.isAttachedToWindow()
                        || binding.selectionMode(live)
                        || scope == null || !scope.equals(binding.bookmarkScope(live))) {
                    return;
                }
                MediaBookmarkStore.Saved current = bookmarks.get(scope);
                if (current == null || !current.key.equals(destination.key)
                        || current.mediaTab != destination.mediaTab) return;
                boolean resumed = binding.resumeNativePagingAfterBookmarkJump(
                        live, destination.mediaTab);
                if (!resumed) {
                    // A tab-switch transition may still be making the grid
                    // visible. One bounded retry; no polling loop or
                    // persistent scroll correction once the user takes over.
                    candidate.postDelayed(() -> {
                        if (serial == pagingRearmSerial
                                && live.isShown() && live.isAttachedToWindow()
                                && !binding.selectionMode(live)
                                && scope.equals(binding.bookmarkScope(live))
                                && bindingTabMatches(live, destination.mediaTab)) {
                            binding.resumeNativePagingAfterBookmarkJump(
                                    live, destination.mediaTab);
                        }
                    }, 360L);
                }
            }, 380L);
        }

        private boolean bindingTabMatches(FrameLayout view, int desired) {
            try { return binding.tab(view) == desired; }
            catch (Throwable ignored) { return false; }
        }

        void scheduleNormalJump(FrameLayout candidate) {
            if (normalJumpQueued || candidate == null
                    || !candidate.isAttachedToWindow()) return;
            normalJumpQueued = true;
            candidate.post(() -> {
                normalJumpQueued = false;
                FrameLayout live = layout.get();
                if (live == null || !live.isAttachedToWindow()) return;
                try {
                    // My Profile is not a room/topic media bookmark
                    // destination. Do not mount even a disabled icon there.
                    if (scope == null || binding.isOwnProfile(live)) {
                        normalJump.detach();
                        return;
                    }
                    MediaBookmarkStore.Saved saved = bookmarks.get(scope);
                    boolean mediaTab = MediaBookmarkTabPolicy.canShowBookmark(
                            binding.tab(live));
                    normalJump.update(binding.normalSearchAction(live),
                            binding.selectionMode(live), mediaTab,
                            saved != null
                                    && scope.equals(binding.bookmarkScope(live))
                                    && saved.mediaTab == 0);
                } catch (Throwable problem) {
                    Logger.e(problem);
                }
            });
        }

        @Override public boolean isBookmarked(MediaKey key) {
            return scope != null && bookmarks.contains(scope, key);
        }
    }
}
