package com.magiii.televipnext.features.ui.theming;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * Shared view/fragment reflection and overlay-z-order helpers for Telegram UI hooks.
 */
public final class TelegramUiViewHelper {

    private TelegramUiViewHelper() {}

    public static ViewGroup resolveFragmentView(Object fragment, ViewGroup fallback) {
        if (fragment == null) return fallback;
        Object fv = MappedReflect.getObject(fragment, "BaseFragment", "fragmentView");
        if (fv instanceof ViewGroup) return (ViewGroup) fv;
        Object viaMethod = MappedReflect.invoke(fragment, "BaseFragment", "getFragmentView");
        if (viaMethod instanceof ViewGroup) return (ViewGroup) viaMethod;
        return fallback;
    }

    public static boolean isRecyclerView(View v) {
        if (v == null) return false;
        Class<?> rvCls = ClassLoad.getClass(ClassNames.RECYCLER_VIEW, Utils.classLoader, false);
        if (rvCls != null && rvCls.isInstance(v)) return true;
        String name = v.getClass().getName().toLowerCase(Locale.ROOT);
        return name.contains("recycler") || name.contains("chatlistview");
    }

    /**
     * Checks in O(1) via cached mapped fields whether {@code actionBar} currently shows a search
     * field or visible contextual {@code actionMode} overlay.
     */
    public static boolean isActionBarInOverlayMode(ViewGroup actionBar) {
        if (actionBar == null) return false;
        if (MappedReflect.getBoolean(actionBar, "ActionBar", "isSearchFieldVisible", false)) {
            return true;
        }
        Object actionMode = MappedReflect.getObject(actionBar, "ActionBar", "actionMode");
        return actionMode instanceof View
                && ((View) actionMode).getVisibility() == View.VISIBLE
                && ((View) actionMode).getAlpha() > 0.1f;
    }

    public static void hideOverlay(ViewGroup host, ViewGroup altRoot, String tag) {
        View existing = findOverlay(host, altRoot, tag);
        if (existing != null) {
            existing.setVisibility(View.GONE);
        }
    }

    /**
     * Finds or creates a full-bleed overlay view tagged {@code tag}, ensures it is visible, and
     * places or repairs its z-order before {@code anchor} (or {@code fallbackIdx} when unparented).
     */
    public static <T extends View> T ensureOverlayBefore(
            ViewGroup host,
            ViewGroup altRoot,
            View anchor,
            int fallbackIdx,
            String tag,
            Class<T> viewClass,
            boolean immediatelyBeforeAnchor,
            Supplier<T> factory) {
        View existing = findOverlay(host, altRoot, tag);
        int anchorIdx = (anchor != null && anchor.getParent() == host)
                ? host.indexOfChild(anchor) : fallbackIdx;
        if (viewClass.isInstance(existing)) {
            T view = viewClass.cast(existing);
            view.setVisibility(View.VISIBLE);
            ViewParent curParent = view.getParent();
            int curIdx = (curParent == host) ? host.indexOfChild(view) : -1;
            boolean outOfOrder = curParent != host
                    || (anchorIdx >= 0 && (curIdx < 0 || curIdx > anchorIdx
                    || (immediatelyBeforeAnchor && curIdx < anchorIdx - 1)));
            if (outOfOrder) {
                if (curParent instanceof ViewGroup) {
                    ((ViewGroup) curParent).removeView(view);
                }
                int insertAt = (anchor != null && anchor.getParent() == host)
                        ? host.indexOfChild(anchor)
                        : (fallbackIdx >= 0 ? fallbackIdx : host.getChildCount());
                host.addView(view, Math.max(0, Math.min(insertAt, host.getChildCount())),
                        new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            return view;
        }
        T created = factory.get();
        created.setTag(tag);
        int insertAt = Math.max(0, Math.min(anchorIdx >= 0 ? anchorIdx : host.getChildCount(), host.getChildCount()));
        host.addView(created, insertAt, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return created;
    }

    private static View findOverlay(ViewGroup host, ViewGroup altRoot, String tag) {
        View v = host != null ? host.findViewWithTag(tag) : null;
        if (v == null && altRoot != null && altRoot != host) {
            v = altRoot.findViewWithTag(tag);
        }
        return v;
    }
}
