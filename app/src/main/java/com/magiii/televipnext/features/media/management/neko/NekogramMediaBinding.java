package com.magiii.televipnext.features.media.management.neko;

import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;
import com.magiii.televipnext.Class.ClassLoad;
import com.magiii.televipnext.Class.ClassNames;
import com.magiii.televipnext.features.media.management.MediaBookmarkStore;
import com.magiii.televipnext.features.media.management.MediaForwardRegistry;
import com.magiii.televipnext.features.media.management.MediaHeaderScrollMath;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.features.media.management.MediaEntry;
import com.magiii.televipnext.features.media.management.MediaKey;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.virtuals.messenger.MessageObject;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Verified runtime mapping for the host's current shared-media screen. */
final class NekogramMediaBinding {
    final Class<?> layoutClass;
    final Class<?> messageClass;
    final Field selectedField;
    final Field mediaDataField;
    final Field selectionModeField;
    final Method itemClick, itemLongClick, mediaAction, currentTab, updateSelectionCounter,
            selectedForForward, setSelectionMode;
    final Field groupedField;
    final Method messageDialogId;
    private static volatile boolean loggedSnapshotProblem;
    private final Map<Class<?>, Field> loadedListFields = new WeakHashMap<>();

    private NekogramMediaBinding(Class<?> layout, Class<?> message, Field selected,
                                 Field data, Method click, Method longClick, Method action,
                                 Method tab, Method selectionCount, Method forwardList,
                                 Field selectedMode, Method modeSetter,
                                 Field grouped, Method dialogId) {
        layoutClass = layout;
        messageClass = message;
        selectedField = selected;
        mediaDataField = data;
        selectionModeField = selectedMode;
        setSelectionMode = modeSetter;
        itemClick = click;
        itemLongClick = longClick;
        mediaAction = action;
        currentTab = tab;
        updateSelectionCounter = selectionCount;
        selectedForForward = forwardList;
        groupedField = grouped;
        messageDialogId = dialogId;
    }

    static NekogramMediaBinding resolve() {
        try {
            Class<?> layout = ClassLoad.getClass(ClassNames.SHARED_MEDIA_LAYOUT);
            Class<?> msg = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT);
            Class<?> owner = ClassLoad.getClass(ClassNames.MESSAGE);
            if (layout == null || msg == null || owner == null) return null;

            Field selected = declaredField(layout,
                    Obfuscate.getFieldName("SharedMediaLayout", "selectedMedia"));
            Field data = declaredField(layout,
                    Obfuscate.getFieldName("SharedMediaLayout", "mediaData"));
            Field grouped = ReflectHelper.findFieldIfExists(owner,
                    Obfuscate.getFieldName("TLRPC$Message", "grouped_id"));
            if (selected == null || selected.getType() != SparseArray[].class
                    || data == null || !data.getType().isArray()
                    || grouped == null || grouped.getType() != long.class) return null;
            grouped.setAccessible(true);

            Method click = exactMethod(layout,
                    Obfuscate.getMethodName("SharedMediaLayout", "mediaItemClick"),
                    void.class, int.class, View.class, msg, int.class);
            Method longClick = exactMethod(layout,
                    Obfuscate.getMethodName("SharedMediaLayout", "mediaItemLongClick"),
                    boolean.class, msg, View.class, int.class, boolean.class);
            Method action = exactMethod(layout,
                    Obfuscate.getMethodName("SharedMediaLayout", "mediaAction"),
                    void.class, int.class, View.class);
            Method tab = exactMethod(layout,
                    Obfuscate.getMethodName("SharedMediaLayout", "currentMediaTab"),
                    int.class);
            Method count = exactMethod(layout,
                    Obfuscate.getMethodName("SharedMediaLayout", "updateSelectionCounter"),
                    void.class, int.class, boolean.class);
            Method sourceList = exactMethod(layout,
                    Obfuscate.getMethodName("SharedMediaLayout", "selectedForForward"),
                    ArrayList.class);
            Field mode = declaredField(layout,
                    Obfuscate.getFieldName("SharedMediaLayout", "selectionMode"));
            Method modeSetter = exactMethod(layout,
                    Obfuscate.getMethodName("SharedMediaLayout", "setSelectionMode"),
                    void.class, boolean.class);
            Method dialogId = exactStaticMethod(msg,
                    Obfuscate.getMethodName("MediaManagement", "messageDialogId"),
                    long.class, owner);
            if (click == null || longClick == null || action == null
                    || tab == null || dialogId == null || count == null
                    || sourceList == null || mode == null
                    || mode.getType() != boolean.class || modeSetter == null) return null;
            return new NekogramMediaBinding(layout, msg, selected, data, click, longClick,
                    action, tab, count, sourceList, mode, modeSetter, grouped, dialogId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Field declaredField(Class<?> cls, String name) {
        if (name == null) return null;
        try {
            Field field = cls.getDeclaredField(name);
            if (Modifier.isStatic(field.getModifiers())) return null;
            field.setAccessible(true);
            return field;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method exactMethod(Class<?> cls, String name, Class<?> result,
                                      Class<?>... parameters) {
        if (name == null) return null;
        try {
            Method m = cls.getDeclaredMethod(name, parameters);
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != result) return null;
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method exactStaticMethod(Class<?> cls, String name, Class<?> result,
                                             Class<?>... parameters) {
        if (name == null) return null;
        try {
            Method m = cls.getDeclaredMethod(name, parameters);
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != result) return null;
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    void setSelectionCount(Object layout, int count) throws Exception {
        updateSelectionCounter.invoke(layout, count, false);
    }

    boolean selectionMode(Object layout) {
        try {
            return selectionModeField.getBoolean(layout);
        } catch (Throwable ignored) {
            return true;
        }
    }

    View normalSearchAction(Object layout) {
        if (layout == null) return null;
        try {
            Field search = declaredField(layoutClass,
                    Obfuscate.getFieldName("SharedMediaLayout", "normalSearchAction"));
            if (search == null || !View.class.isAssignableFrom(search.getType()))
                return null;
            Object action = search.get(layout);
            return action instanceof View ? (View) action : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    void clearNativeSelected(Object layout) throws Exception {
        SparseArray<?>[] arrays = nativeSelected(layout);
        if (arrays != null) {
            for (SparseArray<?> array : arrays) {
                if (array != null) array.clear();
            }
        }
    }

    /** Uses the host's active dialog and topic, not the media message origin. */
    MediaBookmarkStore.Scope bookmarkScope(Object layout) {
        if (layout == null || !layoutClass.isInstance(layout)) return null;
        try {
            Field room = declaredField(layoutClass,
                    Obfuscate.getFieldName("SharedMediaLayout", "mediaDialogId"));
            Field topic = declaredField(layoutClass,
                    Obfuscate.getFieldName("SharedMediaLayout", "mediaTopicId"));
            if (room == null || topic == null
                    || room.getType() != long.class || topic.getType() != long.class)
                return null;
            int account = UserConfig.getSelectedAccount();
            long dialog = room.getLong(layout);
            long thread = topic.getLong(layout);
            if (account < 0 || dialog == 0 || thread < 0) return null;
            return new MediaBookmarkStore.Scope(account, dialog, thread);
        } catch (Throwable error) {
            Logger.e(error);
            return null;
        }
    }

    /** Nekogram's native media-tab transition (not a chat navigation). */
    boolean switchMediaTab(Object layout, int tab) {
        if (layout == null || tab < 0 || tab >= 9) return false;
        try {
            int current = tab(layout);
            if (current == tab) return true;
            Method switchTab = exactMethod(layoutClass,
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

    /** Aligns the outer profile's media row before scrolling the inner thumbnail grid. */
    int prepareProfileHeaderForThumbnailJump(Object layout,
                                             boolean mayRequestScroll) {
        if (!(layout instanceof View)) return -1;
        try {
            Field ownerField = declaredField(layoutClass,
                    Obfuscate.getFieldName("SharedMediaLayout", "mediaOwner"));
            if (ownerField == null) return -1;
            Object fragment = ownerField.get(layout);
            if (fragment == null || !fragment.getClass().getName()
                    .equals("org.telegram.ui.ProfileActivity")) {
                return 0; // No profile header in a standalone media screen.
            }
            Class<?> profile = fragment.getClass();
            Field mediaRowField = declaredField(profile,
                    Obfuscate.getFieldName("MediaProfile", "mediaRow"));
            Field mediaViewField = declaredField(profile,
                    Obfuscate.getFieldName("MediaProfile", "mediaView"));
            if (mediaRowField == null || mediaRowField.getType() != int.class
                    || mediaViewField == null
                    || !layoutClass.isAssignableFrom(mediaViewField.getType())) return -1;
            int mediaRow = mediaRowField.getInt(fragment);
            Object hostMedia = mediaViewField.get(fragment);
            if (mediaRow < 0 || hostMedia != layout) {
                return -1;
            }

            Method getOuter = profile.getMethod(
                    Obfuscate.getMethodName("MediaProfile", "outerRecycler"));
            if (!ViewGroup.class.isAssignableFrom(getOuter.getReturnType())) return -1;
            Object outerObject = getOuter.invoke(fragment);
            if (!(outerObject instanceof ViewGroup)) return -1;
            ViewGroup outer = (ViewGroup) outerObject;
            View media = (View) layout;
            if (media.getParent() != outer || !outer.isShown()
                    || !outer.isAttachedToWindow() || !media.isShown()
                    || !media.isAttachedToWindow()) {
                return -1;
            }

            // Allow a small tolerance for recycler decoration and rounding.
            float density = media.getResources().getDisplayMetrics().density;
            int tolerance = Math.max(4, Math.round(8f * density));
            int rowTop = media.getTop();
            int rowState = MediaHeaderScrollMath.mediaRowAlignmentState(
                    rowTop, tolerance, outer.getHeight());
            if (rowState == 0) return 0;
            if (rowState < 0) return -1;
            if (mayRequestScroll) {
                Method toMediaRow = profile.getMethod(
                        Obfuscate.getMethodName("MediaProfile", "scrollToMedia"),
                        boolean.class);
                if (toMediaRow.getReturnType() != void.class) return -1;
                toMediaRow.invoke(fragment, false);
            }
            return 1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    /** Only other people/chats: exclude the account owner's My Profile. */
    boolean isOwnProfile(Object layout) {
        try {
            Field owner = declaredField(layoutClass,
                    Obfuscate.getFieldName("SharedMediaLayout", "mediaOwner"));
            if (owner == null) return true;
            Object fragment = owner.get(layout);
            if (fragment == null || !fragment.getClass().getName()
                    .equals("org.telegram.ui.ProfileActivity")) return false;
            Field user = declaredField(fragment.getClass(),
                    Obfuscate.getFieldName("MediaProfile", "userId"));
            if (user == null || user.getType() != long.class) return true;
            long self = UserConfig.getUserConfig().getClientUserId();
            return self <= 0 || user.getLong(fragment) == self;
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** Offset of the first loaded thumbnail in this tab's native adapter. */
    int nativeLoadedOffset(Object layout, int mediaTab) throws Exception {
        Object[] data = (Object[]) mediaDataField.get(layout);
        if (data == null || mediaTab < 0 || mediaTab >= data.length
                || data[mediaTab] == null) return -1;
        Field offset = declaredField(data[mediaTab].getClass(),
                Obfuscate.getFieldName("MediaData", "loadedOffset"));
        if (offset == null || offset.getType() != int.class) return -1;
        return Math.max(0, offset.getInt(data[mediaTab]));
    }

    /** Scrolls the actual photo adapter without guessing section positions. */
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

    /** Runs the host's verified pagination check after a direct bookmark jump. */
    boolean resumeNativePagingAfterBookmarkJump(Object layout, int tab) {
        if (layout == null || tab != 0) return false;
        try {
            if (selectionMode(layout) || tab(layout) != tab) return false;
            Method pageGetter = mediaPageGetter();
            if (pageGetter == null) return false;
            Class<?> pageType = pageGetter.getReturnType();
            Object page = pageGetter.invoke(layout, tab);
            if (!(page instanceof View) || !((View) page).isShown()) return false;
            Field nativeList = declaredField(pageType,
                    Obfuscate.getFieldName("MediaPage", "recycler"));
            Field nativeManager = declaredField(pageType,
                    Obfuscate.getFieldName("MediaPage", "layoutManager"));
            if (nativeList == null || nativeManager == null) return false;
            Object list = nativeList.get(page);
            Object manager = nativeManager.get(page);
            if (!(list instanceof View) || !((View) list).isShown()
                    || manager == null) return false;
            Method check = nativePagingCheck(page, list, manager);
            if (check == null) return false;
            check.invoke(layout, page, list, manager);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private Method mediaPageGetter() {
        String mapped = Obfuscate.getMethodName("SharedMediaLayout", "mediaPage");
        if (mapped == null) return null;
        try {
            Method method = layoutClass.getDeclaredMethod(mapped, int.class);
            if (Modifier.isStatic(method.getModifiers())
                    || !View.class.isAssignableFrom(method.getReturnType())) return null;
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
                    || method.getReturnType() != void.class) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length != 3 || !params[0].isInstance(page)
                    || !params[1].isInstance(list)
                    || !params[2].isInstance(manager)) continue;
            if (found != null) return null;
            found = method;
        }
        if (found != null) found.setAccessible(true);
        return found;
    }

    /** Advance the same media grid to the end of its loaded page, so
     * Nekogram's native scroll-driven pagination can fetch older items. */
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

    private boolean scrollNativeGrid(Object layout, int tab, int position)
            throws Exception {
        if (position < 0 || position > 100000) return false;
        Method findTabGrid = mediaPageGetter();
        if (findTabGrid == null) return false;
        Object tabContainer = findTabGrid.invoke(layout, tab);
        if (!(tabContainer instanceof View)) return false;
        Field manager = declaredField(tabContainer.getClass(),
                Obfuscate.getFieldName("MediaPage", "layoutManager"));
        if (manager == null) return false;
        Object grid = manager.get(tabContainer);
        if (grid == null) return false;
        Method scroll = grid.getClass().getMethod(
                Obfuscate.getMethodName("MediaGrid", "scrollToPosition"),
                int.class, int.class);
        if (scroll.getReturnType() != void.class) return false;
        scroll.invoke(grid, position, 0);
        return true;
    }

    /** Finds the host forward button without adding a second action bar. */
    View forwardAction(Object layout) {
        if (layout == null) return null;
        try {
            Field target = declaredField(layoutClass,
                    Obfuscate.getFieldName("SharedMediaLayout", "forwardAction"));
            if (target == null || !View.class.isAssignableFrom(target.getType()))
                return null;
            Object item = target.get(layout);
            if (!(item instanceof View)) return null;
            View view = (View) item;
            if (!(view.getParent() instanceof ViewGroup)) return null;
            CharSequence description = view.getContentDescription();
            if (description == null || description.length() == 0) return null;
            return view;
        } catch (Throwable ignored) {
            return null;
        }
    }

    void refreshVisibleCells(Object root) {
        if (root instanceof View) {
            refreshRecyclerViews((View) root, 0);
        }
    }

    private void refreshRecyclerViews(View child, int depth) {
        if (depth > 30 || child == null || child.getVisibility() != View.VISIBLE) return;
        if (NekogramHostViews.isRecycler(child)) {
            try {
                // Reflect through the host's AndroidX classes. The module's
                // own RecyclerView/Adapter are different runtime types.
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

    int tab(Object layout) throws Exception {
        return ((Integer) currentTab.invoke(layout)).intValue();
    }

    SparseArray<?>[] nativeSelected(Object layout) throws Exception {
        return (SparseArray<?>[]) selectedField.get(layout);
    }

    int nativeCount(Object layout) throws Exception {
        SparseArray<?>[] arrays = nativeSelected(layout);
        if (arrays == null || arrays.length != 2) return 0;
        int total = 0;
        for (SparseArray<?> array : arrays) {
            if (array != null) total += array.size();
        }
        return total;
    }

    List<MediaEntry> selected(Object layout) throws Exception {
        SparseArray<?>[] arrays = nativeSelected(layout);
        if (arrays == null || arrays.length != 2) return Collections.emptyList();
        List<MediaEntry> result = new ArrayList<>();
        for (SparseArray<?> array : arrays) {
            for (int i = 0; array != null && i < array.size(); i++) {
                MediaEntry item = snapshot(array.valueAt(i));
                if (item != null) result.add(item);
            }
        }
        return result;
    }

    /**
     * Select the active tab's message collection by its element type.
     * Fail if more than one candidate holds messages, rather than guessing
     * which of the host's several ArrayLists is the timeline.
     */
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
                        || !ArrayList.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                Object raw = field.get(container);
                if (!(raw instanceof List) || ((List<?>) raw).isEmpty()) continue;
                Object first = ((List<?>) raw).get(0);
                if (!messageClass.isInstance(first)) continue;
                if (listField != null) return Collections.emptyList(); // Ambiguous timeline.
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

    /** Uses host pagination flags; unknown boundaries never authorize a bulk send. */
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
                    || !mediaDataField.getType().getComponentType()
                            .isInstance(data[tab])) return unknown;
            Object page = data[tab];
            Class<?> type = page.getClass();
            Field ahead = declaredField(type,
                    Obfuscate.getFieldName("MediaData", "loadedOffset"));
            Field finishedNewer = declaredField(type,
                    Obfuscate.getFieldName("MediaData", "newerComplete"));
            Field finishedOlder = declaredField(type,
                    Obfuscate.getFieldName("MediaData", "olderComplete"));
            Field searching = declaredField(type,
                    Obfuscate.getFieldName("MediaData", "searching"));
            if (ahead == null || finishedNewer == null
                    || finishedOlder == null || searching == null
                    || ahead.getType() != int.class
                    || finishedNewer.getType() != boolean.class
                    || finishedOlder.getType() != boolean[].class
                    || searching.getType() != boolean.class) return unknown;
            if (searching.getBoolean(page)) return unknown;

            Field roomField = declaredField(layoutClass,
                    Obfuscate.getFieldName("SharedMediaLayout", "mediaDialogId"));
            Field migratedField = declaredField(layoutClass,
                    Obfuscate.getFieldName("SharedMediaLayout", "migratedDialogId"));
            if (roomField == null || migratedField == null
                    || roomField.getType() != long.class
                    || migratedField.getType() != long.class) return unknown;
            long room = roomField.getLong(layout);
            long migrated = migratedField.getLong(layout);
            MediaEntry first = loaded.get(0);
            MediaEntry last = loaded.get(loaded.size() - 1);
            boolean newestComplete = first.key.sourceDialogId == room
                    && (ahead.getInt(page) == 0 || finishedNewer.getBoolean(page));
            boolean[] ended = (boolean[]) finishedOlder.get(page);
            int olderIndex = last.key.sourceDialogId == room ? 0
                    : last.key.sourceDialogId == migrated && migrated != 0 ? 1 : -1;
            boolean oldestComplete = olderIndex >= 0 && ended != null
                    && ended.length > olderIndex && ended[olderIndex];
            return new MediaForwardRegistry.BoundaryEvidence(
                    newestComplete, oldestComplete);
        } catch (Throwable ignored) {
            // Version-specific host metadata can move; never invent proof
            // of complete media/album pagination when unavailable.
            return unknown;
        }
    }

    MediaEntry snapshot(Object msg) {
        if (msg == null || !messageClass.isInstance(msg)) return null;
        try {
            MessageObject wrapper = new MessageObject(msg);
            TLRPC.Message owner = wrapper.getMessageOwner();
            if (owner == null || owner.get_Message() == null) return null;
            int id = owner.getId();
            long dialog = (Long) messageDialogId.invoke(null, owner.get_Message());
            int account = UserConfig.getSelectedAccount();
            if (account < 0 || dialog == 0 || id <= 0) return null;
            long group = groupedField.getLong(owner.get_Message());
            return new MediaEntry(new MediaKey(account, dialog, id),
                    group, owner.getDate(), msg);
        } catch (Throwable failure) {
            if (!loggedSnapshotProblem) {
                loggedSnapshotProblem = true;
                Logger.w(
                        "MediaManagement: selection snapshot unavailable ("
                                + failure.getClass().getSimpleName() + ")");
            }
            return null;
        }
    }
}
