package com.magiii.televipnext.features.media.management;

import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Verified runtime mapping for the host's {@code SharedMediaLayout} across Telegram clients. */
final class SharedMediaBinding {
    final Class<?> layoutClass;
    final Class<?> messageClass;
    final Field selectedField;
    final Field mediaDataField;
    final Field selectionModeField;
    final Method itemClick;
    final Method itemLongClick;
    final Method currentTab;
    final Method updateSelectionCounter;
    final Field selectionCounterViewField;
    final Method selectionCounterViewSetter;
    final Method setSelectionMode;
    final Method mediaAction;
    final int mediaActionIdIndex;
    final int mediaActionViewIndex;
    final Method actionHandlerOnClick;
    final Method selectedForForward;
    final Method forwardDelegateMethod;

    private static volatile boolean loggedSnapshotProblem;
    private static volatile Class<?> hostRecyclerClass;
    private static volatile ClassLoader lastRecyclerLoader;
    private final Map<Class<?>, Field> loadedListFields = new WeakHashMap<>();
    private final Map<Class<?>, Field> ownerLayoutFields = new WeakHashMap<>();

    private SharedMediaBinding(
            Class<?> layoutClass,
            Class<?> messageClass,
            Field selectedField,
            Field mediaDataField,
            Field selectionModeField,
            Method itemClick,
            Method itemLongClick,
            Method currentTab,
            Method updateSelectionCounter,
            Field selectionCounterViewField,
            Method selectionCounterViewSetter,
            Method setSelectionMode,
            Method mediaAction,
            int mediaActionIdIndex,
            int mediaActionViewIndex,
            Method actionHandlerOnClick,
            Method selectedForForward,
            Method forwardDelegateMethod) {
        this.layoutClass = layoutClass;
        this.messageClass = messageClass;
        this.selectedField = selectedField;
        this.mediaDataField = mediaDataField;
        this.selectionModeField = selectionModeField;
        this.itemClick = itemClick;
        this.itemLongClick = itemLongClick;
        this.currentTab = currentTab;
        this.updateSelectionCounter = updateSelectionCounter;
        this.selectionCounterViewField = selectionCounterViewField;
        this.selectionCounterViewSetter = selectionCounterViewSetter;
        this.setSelectionMode = setSelectionMode;
        this.mediaAction = mediaAction;
        this.mediaActionIdIndex = mediaActionIdIndex;
        this.mediaActionViewIndex = mediaActionViewIndex;
        this.actionHandlerOnClick = actionHandlerOnClick;
        this.selectedForForward = selectedForForward;
        this.forwardDelegateMethod = forwardDelegateMethod;
    }

    static SharedMediaBinding resolve() {
        try {
            Class<?> layout = ClassLoad.getClass(ClassNames.SHARED_MEDIA_LAYOUT);
            Class<?> msg = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT);
            if (layout == null || msg == null) return null;

            Field selected = declaredField(layout, Obfuscate.getFieldName("SharedMediaLayout", "selectedMedia"));
            Field data = declaredField(layout, Obfuscate.getFieldName("SharedMediaLayout", "mediaData"));
            if (selected == null || selected.getType() != SparseArray[].class
                    || data == null || !data.getType().isArray()) {
                return null;
            }

            Method click = findItemClick(layout, msg, Obfuscate.getMethodName("SharedMediaLayout", "mediaItemClick"));
            Method longClick = findItemLongClick(layout, msg, Obfuscate.getMethodName("SharedMediaLayout", "mediaItemLongClick"));
            Method tab = exactMethod(layout, Obfuscate.getMethodName("SharedMediaLayout", "currentMediaTab"), int.class);
            Method count = exactMethod(layout, Obfuscate.getMethodName("SharedMediaLayout", "updateSelectionCounter"), void.class, int.class, boolean.class);
            Field counterView = null;
            Method counterSetter = null;
            if (count == null) {
                counterView = declaredField(layout, Obfuscate.getFieldName("SharedMediaLayout", "selectionCounterView"));
                if (counterView != null) {
                    counterSetter = findNumberSetter(counterView.getType());
                }
            }
            Field mode = declaredField(layout, Obfuscate.getFieldName("SharedMediaLayout", "selectionMode"));
            Method modeSetter = exactMethod(layout, Obfuscate.getMethodName("SharedMediaLayout", "setSelectionMode"), void.class, boolean.class);
            boolean hasCounter = count != null || (counterView != null && counterSetter != null);
            if (click == null || longClick == null || tab == null || !hasCounter
                    || mode == null || mode.getType() != boolean.class || modeSetter == null) {
                return null;
            }

            int[] actionIdx = new int[]{-1, -1};
            Method action = findMediaAction(layout, Obfuscate.getMethodName("SharedMediaLayout", "mediaAction"), actionIdx);
            Method actionHandler = null;
            if (action == null) {
                Class<?> handlerCls = ClassLoad.getClass(ClassNames.SHARED_MEDIA_ACTION_HANDLER);
                if (handlerCls != null) {
                    actionHandler = exactMethod(
                            handlerCls,
                            Obfuscate.getMethodName("SharedMediaLayout$ActionHandler", "onClick"),
                            void.class,
                            View.class);
                }
            }
            if (action == null && actionHandler == null) {
                return null;
            }

            Method sourceList = exactMethod(
                    layout,
                    Obfuscate.getMethodName("SharedMediaLayout", "selectedForForward"),
                    ArrayList.class);
            Method forwardDelegate = null;
            if (sourceList == null) {
                String selfDelegateName = Obfuscate.getMethodName("SharedMediaLayout", "forwardDelegate");
                if (selfDelegateName != null) {
                    forwardDelegate = findForwardDelegateMethod(layout, selfDelegateName);
                }
                if (forwardDelegate == null) {
                    Class<?> delCls = ClassLoad.getClass(ClassNames.SHARED_MEDIA_FORWARD_DELEGATE);
                    String delMethod = Obfuscate.getMethodName("SharedMediaLayout$ForwardDelegate", "didSelectDialogs");
                    if (delCls != null && delMethod != null) {
                        forwardDelegate = findForwardDelegateMethod(delCls, delMethod);
                    }
                }
            }

            return new SharedMediaBinding(
                    layout, msg, selected, data, mode, click, longClick, tab, count,
                    counterView, counterSetter, modeSetter,
                    action, actionIdx[0], actionIdx[1], actionHandler, sourceList, forwardDelegate);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findItemClick(Class<?> layout, Class<?> msg, String name) {
        if (name == null) return null;
        for (Method m : layout.getDeclaredMethods()) {
            if (!name.equals(m.getName()) || Modifier.isStatic(m.getModifiers())
                    || m.getReturnType() != void.class) {
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            if ((p.length == 4 || p.length == 5)
                    && p[0] == int.class
                    && View.class.isAssignableFrom(p[1])
                    && p[2] == msg
                    && p[3] == int.class
                    && (p.length == 4 || p[4] == int.class)) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Method findItemLongClick(Class<?> layout, Class<?> msg, String name) {
        if (name == null) return null;
        for (Method m : layout.getDeclaredMethods()) {
            if (!name.equals(m.getName()) || Modifier.isStatic(m.getModifiers())
                    || m.getReturnType() != boolean.class) {
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            if ((p.length == 4 || p.length == 5)
                    && p[0] == msg
                    && View.class.isAssignableFrom(p[1])
                    && p[2] == int.class
                    && p[3] == boolean.class
                    && (p.length == 4 || p[4] == int.class)) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Method findMediaAction(Class<?> layout, String name, int[] idxOut) {
        if (name == null) return null;
        for (Method m : layout.getDeclaredMethods()) {
            if (!name.equals(m.getName()) || Modifier.isStatic(m.getModifiers())
                    || m.getReturnType() != void.class) {
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            if (p.length != 2) continue;
            if (p[0] == int.class && View.class.isAssignableFrom(p[1])) {
                idxOut[0] = 0;
                idxOut[1] = 1;
                m.setAccessible(true);
                return m;
            }
            if (View.class.isAssignableFrom(p[0]) && p[1] == int.class) {
                idxOut[0] = 1;
                idxOut[1] = 0;
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Method findForwardDelegateMethod(Class<?> cls, String name) {
        for (Method m : cls.getDeclaredMethods()) {
            if (!name.equals(m.getName()) || Modifier.isStatic(m.getModifiers())
                    || m.getReturnType() != boolean.class || m.getParameterCount() < 7) {
                continue;
            }
            for (Class<?> pt : m.getParameterTypes()) {
                if (ArrayList.class.isAssignableFrom(pt)) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    void invokeItemClick(Object layout, Object message, int tab) throws Exception {
        if (itemClick.getParameterCount() == 5) {
            itemClick.invoke(layout, 0, null, message, tab, 0);
        } else {
            itemClick.invoke(layout, 0, null, message, tab);
        }
    }

    Object resolveOwnerLayout(Object hostObj) {
        if (hostObj == null) return null;
        if (layoutClass.isInstance(hostObj)) return hostObj;
        Class<?> cls = hostObj.getClass();
        try {
            Field cached = ownerLayoutFields.get(cls);
            if (cached != null) {
                Object val = cached.get(hostObj);
                return layoutClass.isInstance(val) ? val : null;
            }
            for (Field f : cls.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (layoutClass.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Object val = f.get(hostObj);
                    if (layoutClass.isInstance(val)) {
                        ownerLayoutFields.put(cls, f);
                        return val;
                    }
                }
            }
            for (Field f : cls.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType() != Object.class) continue;
                f.setAccessible(true);
                Object val = f.get(hostObj);
                if (layoutClass.isInstance(val)) {
                    ownerLayoutFields.put(cls, f);
                    return val;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    boolean isForwardAction(Object layout, View clickedView, Integer actionId) {
        View forwardView = forwardAction(layout);
        if (forwardView != null && clickedView == forwardView) {
            return true;
        }
        if (actionId == null) {
            return false;
        }
        int id = actionId;
        if (forwardView != null && forwardView.getTag() instanceof Integer) {
            int forwardTag = (Integer) forwardView.getTag();
            if (id == forwardTag) return true;
            if (forwardTag == -100 && (id == -101 || id == -102)) return true;
        }
        return id == -100 || id == -101 || id == -102;
    }

    @SuppressWarnings("unchecked")
    List<int[]> hydrateOverflowIntoSelected(Object layout, List<MediaEntry> overflow) {
        if (layout == null || overflow == null || overflow.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            SparseArray<Object>[] arrays = (SparseArray<Object>[]) selectedField.get(layout);
            if (arrays == null || arrays.length == 0) return Collections.emptyList();
            long migrated = readLongField(layout, "migratedDialogId", 0L);
            List<int[]> inserted = new ArrayList<>(overflow.size());
            for (MediaEntry entry : overflow) {
                if (entry == null || entry.nativeMessage == null) continue;
                int slot = (migrated != 0L && entry.key.sourceDialogId == migrated && arrays.length > 1)
                        ? 1 : 0;
                if (slot >= arrays.length || arrays[slot] == null) continue;
                if (arrays[slot].indexOfKey(entry.key.messageId) >= 0) continue;
                arrays[slot].put(entry.key.messageId, entry.nativeMessage);
                inserted.add(new int[]{slot, entry.key.messageId});
            }
            return inserted;
        } catch (Throwable error) {
            Logger.e(error);
            return Collections.emptyList();
        }
    }

    void restoreOverflowFromSelected(Object layout, List<int[]> inserted) {
        if (layout == null || inserted == null || inserted.isEmpty()) return;
        try {
            SparseArray<?>[] arrays = nativeSelected(layout);
            if (arrays == null) return;
            for (int[] pair : inserted) {
                int slot = pair[0];
                int msgId = pair[1];
                if (slot >= 0 && slot < arrays.length && arrays[slot] != null) {
                    arrays[slot].remove(msgId);
                }
            }
        } catch (Throwable error) {
            Logger.e(error);
        }
    }

    private static Method findNumberSetter(Class<?> viewType) {
        if (viewType == null) return null;
        Method exact = null;
        Method unique = null;
        int matches = 0;
        for (Method m : viewType.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length != 2 || p[0] != int.class || p[1] != boolean.class) continue;
            if ("setNumber".equals(m.getName())) exact = m;
            unique = m;
            matches++;
        }
        Method chosen = exact != null ? exact : (matches == 1 ? unique : null);
        if (chosen != null) chosen.setAccessible(true);
        return chosen;
    }

    void setSelectionCount(Object layout, int count) throws Exception {
        if (updateSelectionCounter != null) {
            updateSelectionCounter.invoke(layout, count, false);
        } else if (selectionCounterViewField != null && selectionCounterViewSetter != null) {
            Object view = selectionCounterViewField.get(layout);
            if (view != null) {
                selectionCounterViewSetter.invoke(view, count, false);
            }
        }
    }

    boolean selectionMode(Object layout) {
        try {
            return selectionModeField.getBoolean(layout);
        } catch (Throwable ignored) {
            return true;
        }
    }

    View normalSearchAction(Object layout) {
        return readViewField(layout, "normalSearchAction");
    }

    View forwardAction(Object layout) {
        if (layout == null) return null;
        View view = readViewField(layout, "forwardAction");
        if (view == null || !(view.getParent() instanceof ViewGroup)) return null;
        CharSequence desc = view.getContentDescription();
        if (desc == null || desc.length() == 0) return null;
        return view;
    }

    void clearNativeSelected(Object layout) throws Exception {
        SparseArray<?>[] arrays = nativeSelected(layout);
        if (arrays != null) {
            for (SparseArray<?> array : arrays) {
                if (array != null) array.clear();
            }
        }
    }

    MediaBookmarkStore.Scope bookmarkScope(Object layout) {
        if (layout == null || !layoutClass.isInstance(layout)) return null;
        try {
            Field room = declaredField(layoutClass, Obfuscate.getFieldName("SharedMediaLayout", "mediaDialogId"));
            Field topic = declaredField(layoutClass, Obfuscate.getFieldName("SharedMediaLayout", "mediaTopicId"));
            if (room == null || topic == null || room.getType() != long.class || topic.getType() != long.class) {
                return null;
            }
            int account = UserConfig.getSelectedAccount();
            long dialog = room.getLong(layout);
            long thread = topic.getLong(layout);
            if (account < 0 || dialog == 0L || thread < 0L) return null;
            return new MediaBookmarkStore.Scope(account, dialog, thread);
        } catch (Throwable error) {
            Logger.e(error);
            return null;
        }
    }

    boolean switchMediaTab(Object layout, int tab) {
        if (layout == null || tab < 0 || tab >= 9) return false;
        try {
            int current = tab(layout);
            if (current == tab) return true;
            Method switchTab = exactMethod(
                    layoutClass,
                    Obfuscate.getMethodName("SharedMediaLayout", "switchMediaTab"),
                    void.class, int.class, boolean.class);
            if (switchTab == null) return false;
            switchTab.invoke(layout, tab, tab > current);
            return true;
        } catch (Throwable error) {
            Logger.e(error);
            return false;
        }
    }

    /** -1 = invalid geometry, 0 = media row aligned at top, 1 = requires outer profile scroll. */
    static int mediaRowAlignmentState(int mediaRowTop, int tolerance, int viewportHeight) {
        if (tolerance < 0 || viewportHeight <= 0) return -1;
        if (mediaRowTop <= tolerance) return 0;
        if ((long) mediaRowTop > (long) viewportHeight * 3L) return -1;
        return 1;
    }

    int prepareProfileHeaderForThumbnailJump(Object layout, boolean mayRequestScroll) {
        if (!(layout instanceof View)) return -1;
        try {
            Object fragment = resolveProfileFragment(layout);
            if (fragment == null) return 0;

            Class<?> profile = fragment.getClass();
            Field mediaRowField = declaredField(profile, Obfuscate.getFieldName("ProfileActivity", "sharedMediaRow"));
            Field mediaViewField = declaredField(profile, Obfuscate.getFieldName("ProfileActivity", "sharedMediaLayout"));
            if (mediaRowField == null || mediaRowField.getType() != int.class
                    || mediaViewField == null || !layoutClass.isAssignableFrom(mediaViewField.getType())) {
                return -1;
            }
            if (mediaRowField.getInt(fragment) < 0 || mediaViewField.get(fragment) != layout) {
                return -1;
            }
            Method getOuter = exactMethod(profile, Obfuscate.getMethodName("ProfileActivity", "outerRecycler"), ViewGroup.class);
            if (getOuter == null) {
                String outerName = Obfuscate.getMethodName("ProfileActivity", "outerRecycler");
                if (outerName != null) {
                    Method cand = ReflectHelper.findMethodExactIfExists(profile, outerName);
                    if (cand != null && ViewGroup.class.isAssignableFrom(cand.getReturnType())) {
                        cand.setAccessible(true);
                        getOuter = cand;
                    }
                }
            }
            if (getOuter == null) return -1;
            Object outerObj = getOuter.invoke(fragment);
            if (!(outerObj instanceof ViewGroup)) return -1;
            ViewGroup outer = (ViewGroup) outerObj;
            View media = (View) layout;
            if (media.getParent() != outer || !outer.isShown()
                    || !outer.isAttachedToWindow() || !media.isShown() || !media.isAttachedToWindow()) {
                return -1;
            }
            float density = media.getResources().getDisplayMetrics().density;
            int tolerance = Math.max(4, Math.round(8f * density));
            int rowState = mediaRowAlignmentState(media.getTop(), tolerance, outer.getHeight());
            if (rowState <= 0) return rowState;
            if (mayRequestScroll) {
                Method toMediaRow = exactMethod(
                        profile,
                        Obfuscate.getMethodName("ProfileActivity", "scrollToMedia"),
                        void.class, boolean.class);
                if (toMediaRow == null) return -1;
                toMediaRow.invoke(fragment, false);
            }
            return 1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    boolean isOwnProfile(Object layout) {
        try {
            Object fragment = resolveProfileFragment(layout);
            if (fragment == null) return false;
            Field myProfile = ReflectHelper.findFieldIfExists(
                    fragment.getClass(), Obfuscate.getFieldName("ProfileActivity", "myProfile"));
            if (myProfile != null && myProfile.getType() == boolean.class) {
                myProfile.setAccessible(true);
                return myProfile.getBoolean(fragment);
            }
            Field user = declaredField(fragment.getClass(), Obfuscate.getFieldName("ProfileActivity", "userId"));
            if (user == null || user.getType() != long.class) return true;
            long self = UserConfig.getInstance(UserConfig.getSelectedAccount()).getClientUserId();
            return self <= 0L || user.getLong(fragment) == self;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private Object resolveProfileFragment(Object layout) {
        try {
            Field owner = declaredField(layoutClass, Obfuscate.getFieldName("SharedMediaLayout", "mediaOwner"));
            if (owner == null) return null;
            Object fragment = owner.get(layout);
            if (fragment == null) return null;
            Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY);
            if (profileCls != null && profileCls.isInstance(fragment)) return fragment;
            return "org.telegram.ui.ProfileActivity".equals(fragment.getClass().getName()) ? fragment : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    int nativeLoadedOffset(Object layout, int mediaTab) throws Exception {
        Object[] data = (Object[]) mediaDataField.get(layout);
        if (data == null || mediaTab < 0 || mediaTab >= data.length || data[mediaTab] == null) {
            return -1;
        }
        Field offset = declaredField(
                data[mediaTab].getClass(),
                Obfuscate.getFieldName("SharedMediaLayout$SharedMediaData", "loadedOffset"));
        if (offset == null || offset.getType() != int.class) return -1;
        return Math.max(0, offset.getInt(data[mediaTab]));
    }

    boolean scrollMediaThumbnail(Object layout, int tab, int loadedIndex) {
        if (tab != 0 || loadedIndex < 0) return false;
        try {
            int leading = nativeLoadedOffset(layout, tab);
            if (leading < 0) return false;
            return scrollNativeGrid(layout, tab, leading + loadedIndex);
        } catch (Throwable error) {
            Logger.e(error);
            return false;
        }
    }

    boolean resumeNativePagingAfterBookmarkJump(Object layout, int tab) {
        if (layout == null || tab != 0) return false;
        try {
            if (selectionMode(layout) || tab(layout) != tab) return false;
            Method pageGetter = mediaPageGetter();
            if (pageGetter == null) return false;
            Object page = pageGetter.invoke(layout, tab);
            if (!(page instanceof View) || !((View) page).isShown()) return false;
            Field nativeList = declaredField(
                    page.getClass(),
                    Obfuscate.getFieldName("SharedMediaLayout$MediaPage", "recycler"));
            Field nativeManager = declaredField(
                    page.getClass(),
                    Obfuscate.getFieldName("SharedMediaLayout$MediaPage", "layoutManager"));
            if (nativeList == null || nativeManager == null) return false;
            Object list = nativeList.get(page);
            Object manager = nativeManager.get(page);
            if (!(list instanceof View) || !((View) list).isShown() || manager == null) return false;
            Method check = nativePagingCheck(page, list, manager);
            if (check == null) return false;
            check.invoke(layout, page, list, manager);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean requestNewerMedia(Object layout, int tab) {
        if (tab != 0) return false;
        try {
            int leading = nativeLoadedOffset(layout, tab);
            return leading > 0 && scrollNativeGrid(layout, tab, leading);
        } catch (Throwable error) {
            Logger.e(error);
            return false;
        }
    }

    boolean requestOlderMedia(Object layout, int tab, int loadedCount) {
        if (tab != 0 || loadedCount <= 0) return false;
        try {
            int leading = nativeLoadedOffset(layout, tab);
            if (leading < 0) return false;
            return scrollNativeGrid(layout, tab, leading + loadedCount - 1);
        } catch (Throwable error) {
            Logger.e(error);
            return false;
        }
    }

    private Method mediaPageGetter() {
        String mapped = Obfuscate.getMethodName("SharedMediaLayout", "mediaPage");
        if (mapped == null) return null;
        try {
            Method method = layoutClass.getDeclaredMethod(mapped, int.class);
            if (Modifier.isStatic(method.getModifiers())
                    || !View.class.isAssignableFrom(method.getReturnType())) {
                return null;
            }
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException | SecurityException ignored) {
            return null;
        }
    }

    private Method nativePagingCheck(Object page, Object list, Object manager) {
        String mapped = Obfuscate.getMethodName("SharedMediaLayout", "checkOlderPage");
        if (mapped == null) return null;
        Method found = null;
        for (Method method : layoutClass.getDeclaredMethods()) {
            if (!mapped.equals(method.getName()) || Modifier.isStatic(method.getModifiers())
                    || method.getReturnType() != void.class) {
                continue;
            }
            Class<?>[] params = method.getParameterTypes();
            if (params.length != 3 || !params[0].isInstance(page)
                    || !params[1].isInstance(list) || !params[2].isInstance(manager)) {
                continue;
            }
            if (found != null) return null;
            found = method;
        }
        if (found != null) found.setAccessible(true);
        return found;
    }

    private boolean scrollNativeGrid(Object layout, int tab, int position) throws Exception {
        if (position < 0 || position > 100000) return false;
        Method findTabGrid = mediaPageGetter();
        if (findTabGrid == null) return false;
        Object tabContainer = findTabGrid.invoke(layout, tab);
        if (!(tabContainer instanceof View)) return false;
        Field manager = declaredField(
                tabContainer.getClass(),
                Obfuscate.getFieldName("SharedMediaLayout$MediaPage", "layoutManager"));
        if (manager == null) return false;
        Object grid = manager.get(tabContainer);
        if (grid == null) return false;
        String scrollName = Obfuscate.getMethodName("SharedMediaLayout$LayoutManager", "scrollToPositionWithOffset");
        if (scrollName == null) return false;
        Method scroll = grid.getClass().getMethod(scrollName, int.class, int.class);
        if (scroll.getReturnType() != void.class) return false;
        scroll.invoke(grid, position, 0);
        return true;
    }

    void refreshVisibleCells(Object root) {
        if (root instanceof View) {
            refreshRecyclerViews((View) root, 0);
        }
    }

    private void refreshRecyclerViews(View child, int depth) {
        if (depth > 30 || child == null || child.getVisibility() != View.VISIBLE) return;
        if (isHostRecycler(child)) {
            try {
                Object adapter = child.getClass().getMethod("getAdapter").invoke(child);
                if (adapter != null) {
                    adapter.getClass().getMethod("notifyDataSetChanged").invoke(adapter);
                }
            } catch (Throwable ignored) {
                child.invalidate();
            }
            return;
        }
        if (child instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) child;
            for (int i = 0; i < group.getChildCount(); i++) {
                refreshRecyclerViews(group.getChildAt(i), depth + 1);
            }
        }
    }

    static boolean isHostRecycler(View view) {
        if (view == null) return false;
        ClassLoader loader = Utils.classLoader != null
                ? Utils.classLoader : view.getClass().getClassLoader();
        Class<?> clazz = hostRecyclerClass;
        if (clazz == null || lastRecyclerLoader != loader) {
            synchronized (SharedMediaBinding.class) {
                if (hostRecyclerClass == null || lastRecyclerLoader != loader) {
                    Class<?> resolved = ClassLoad.getClass(ClassNames.RECYCLER_VIEW, loader, false);
                    if (resolved == null) {
                        try {
                            resolved = Class.forName(
                                    "androidx.recyclerview.widget.RecyclerView", false, loader);
                        } catch (Throwable ignored) {
                            return false;
                        }
                    }
                    hostRecyclerClass = resolved;
                    lastRecyclerLoader = loader;
                }
                clazz = hostRecyclerClass;
            }
        }
        return clazz.isInstance(view);
    }

    int tab(Object layout) throws Exception {
        return ((Integer) currentTab.invoke(layout)).intValue();
    }

    SparseArray<?>[] nativeSelected(Object layout) throws Exception {
        return (SparseArray<?>[]) selectedField.get(layout);
    }

    int nativeCount(Object layout) throws Exception {
        SparseArray<?>[] arrays = nativeSelected(layout);
        if (arrays == null || arrays.length == 0) return 0;
        int total = 0;
        for (SparseArray<?> array : arrays) {
            if (array != null) total += array.size();
        }
        return total;
    }

    List<MediaEntry> selected(Object layout) throws Exception {
        SparseArray<?>[] arrays = nativeSelected(layout);
        if (arrays == null || arrays.length == 0) return Collections.emptyList();
        List<MediaEntry> result = new ArrayList<>();
        for (SparseArray<?> array : arrays) {
            for (int i = 0; array != null && i < array.size(); i++) {
                MediaEntry item = snapshot(array.valueAt(i));
                if (item != null) result.add(item);
            }
        }
        return result;
    }

    List<MediaEntry> loaded(Object layout, int tab) throws Exception {
        Object[] data = (Object[]) mediaDataField.get(layout);
        if (data == null || tab < 0 || tab >= data.length || data[tab] == null) {
            return Collections.emptyList();
        }
        Object container = data[tab];
        Field listField = loadedListFields.get(container.getClass());
        if (listField == null) {
            for (Field field : container.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())
                        || !ArrayList.class.isAssignableFrom(field.getType())) {
                    continue;
                }
                field.setAccessible(true);
                Object raw = field.get(container);
                if (!(raw instanceof List) || ((List<?>) raw).isEmpty()) continue;
                Object first = ((List<?>) raw).get(0);
                if (!messageClass.isInstance(first)) continue;
                if (listField != null) return Collections.emptyList();
                listField = field;
            }
            if (listField == null) return Collections.emptyList();
            loadedListFields.put(container.getClass(), listField);
        }

        Object raw = listField.get(container);
        if (!(raw instanceof List)) return Collections.emptyList();
        List<MediaEntry> items = new ArrayList<>();
        for (Object o : (List<?>) raw) {
            MediaEntry entry = snapshot(o);
            if (entry != null) items.add(entry);
        }
        return items;
    }

    MediaForwardRegistry.BoundaryEvidence forwardBoundaryEvidence(
            Object layout, int tab, List<MediaEntry> loaded) {
        MediaForwardRegistry.BoundaryEvidence unknown =
                new MediaForwardRegistry.BoundaryEvidence(false, false);
        if (loaded == null || loaded.isEmpty() || tab != 0 || layout == null) {
            return unknown;
        }
        try {
            Object[] data = (Object[]) mediaDataField.get(layout);
            if (data == null || tab >= data.length || data[tab] == null
                    || !mediaDataField.getType().getComponentType().isInstance(data[tab])) {
                return unknown;
            }
            Object page = data[tab];
            Class<?> type = page.getClass();
            Field ahead = declaredField(type, Obfuscate.getFieldName("SharedMediaLayout$SharedMediaData", "loadedOffset"));
            Field finishedNewer = declaredField(type, Obfuscate.getFieldName("SharedMediaLayout$SharedMediaData", "newerComplete"));
            Field finishedOlder = declaredField(type, Obfuscate.getFieldName("SharedMediaLayout$SharedMediaData", "olderComplete"));
            Field searching = declaredField(type, Obfuscate.getFieldName("SharedMediaLayout$SharedMediaData", "searching"));
            if (ahead == null || finishedNewer == null || finishedOlder == null || searching == null
                    || ahead.getType() != int.class || finishedNewer.getType() != boolean.class
                    || finishedOlder.getType() != boolean[].class || searching.getType() != boolean.class) {
                return unknown;
            }
            if (searching.getBoolean(page)) return unknown;

            Field roomField = declaredField(layoutClass, Obfuscate.getFieldName("SharedMediaLayout", "mediaDialogId"));
            Field migratedField = declaredField(layoutClass, Obfuscate.getFieldName("SharedMediaLayout", "migratedDialogId"));
            if (roomField == null || migratedField == null
                    || roomField.getType() != long.class || migratedField.getType() != long.class) {
                return unknown;
            }
            long room = roomField.getLong(layout);
            long migrated = migratedField.getLong(layout);
            MediaEntry first = loaded.get(0);
            MediaEntry last = loaded.get(loaded.size() - 1);
            boolean newestComplete = first.key.sourceDialogId == room
                    && (ahead.getInt(page) == 0 || finishedNewer.getBoolean(page));
            boolean[] ended = (boolean[]) finishedOlder.get(page);
            int olderIndex = last.key.sourceDialogId == room ? 0
                    : last.key.sourceDialogId == migrated && migrated != 0L ? 1 : -1;
            boolean oldestComplete = olderIndex >= 0 && ended != null
                    && ended.length > olderIndex && ended[olderIndex];
            return new MediaForwardRegistry.BoundaryEvidence(newestComplete, oldestComplete);
        } catch (Throwable ignored) {
            return unknown;
        }
    }

    MediaEntry snapshot(Object msg) {
        if (msg == null || !messageClass.isInstance(msg)) return null;
        try {
            MessageObject wrapper = new MessageObject(msg);
            TLRPC.Message owner = wrapper.getMessageOwner();
            if (owner == null || owner.get_Message() == null) return null;
            Object rawMsg = owner.get_Message();
            int id = owner.getId();
            long dialog = MessageObject.getDialogId(owner);
            int account = UserConfig.getSelectedAccount();
            if (account < 0 || dialog == 0L || id <= 0) return null;
            long group = MappedReflect.getLong(rawMsg, "TLRPC$Message", "grouped_id", 0L);
            return new MediaEntry(new MediaKey(account, dialog, id), group, owner.getDate(), msg);
        } catch (Throwable failure) {
            if (!loggedSnapshotProblem) {
                loggedSnapshotProblem = true;
                Logger.w("MediaManagement: selection snapshot unavailable ("
                        + failure.getClass().getSimpleName() + ")");
            }
            return null;
        }
    }

    private View readViewField(Object layout, String logicalName) {
        if (layout == null) return null;
        try {
            Field f = declaredField(layoutClass, Obfuscate.getFieldName("SharedMediaLayout", logicalName));
            if (f == null || !View.class.isAssignableFrom(f.getType())) return null;
            Object value = f.get(layout);
            return value instanceof View ? (View) value : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private long readLongField(Object layout, String logicalName, long def) {
        try {
            Field f = declaredField(layoutClass, Obfuscate.getFieldName("SharedMediaLayout", logicalName));
            if (f == null || f.getType() != long.class) return def;
            return f.getLong(layout);
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static Field declaredField(Class<?> cls, String name) {
        if (name == null || name.isEmpty()) return null;
        try {
            Field field = cls.getDeclaredField(name);
            if (Modifier.isStatic(field.getModifiers())) return null;
            field.setAccessible(true);
            return field;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method exactMethod(Class<?> cls, String name, Class<?> result, Class<?>... parameters) {
        if (name == null || name.isEmpty()) return null;
        try {
            Method m = cls.getDeclaredMethod(name, parameters);
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != result) return null;
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
