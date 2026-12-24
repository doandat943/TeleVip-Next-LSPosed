package com.magiii.televipnext.features.media.management;

import android.content.SharedPreferences;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Real preference contract for isolated chat/topic-scoped bookmark slots. */
public final class MediaBookmarkStoreTest {
    private static MediaKey key(int account, long dialog, int id) {
        return new MediaKey(account, dialog, id);
    }

    private static MediaBookmarkStore.Scope scope(int account, long dialog, long topic) {
        return new MediaBookmarkStore.Scope(account, dialog, topic);
    }

    @Test
    public void eachRoomKeepsItsOwnMediaBookmark() {
        Map<String, Object> contents = new HashMap<>();
        MediaBookmarkStore store = new MediaBookmarkStore(prefs(contents));
        MediaBookmarkStore.Scope roomA = scope(0, -3, 0);
        MediaBookmarkStore.Scope roomB = scope(0, -9, 0);
        MediaKey a = key(0, -3, 13);
        MediaKey b = key(0, -9, 19);
        assertTrue(store.set(roomA, a, 0, 0, true));
        assertTrue(store.set(roomB, b, 777, 0, true));
        assertTrue(store.contains(roomA, a));
        assertTrue(store.contains(roomB, b));
        assertEquals(a, store.get(roomA).key);
        assertEquals(b, store.get(roomB).key);
        assertNull(store.get(scope(0, -15, 0)));
    }

    @Test
    public void twoTopicsInSameRoomDoNotReplaceEachOther() {
        MediaBookmarkStore store = new MediaBookmarkStore(prefs(new HashMap<>()));
        MediaBookmarkStore.Scope room = scope(0, -7, 0);
        MediaBookmarkStore.Scope topicOne = scope(0, -7, 101);
        MediaBookmarkStore.Scope topicTwo = scope(0, -7, 202);
        MediaKey a = key(0, -7, 13);
        MediaKey b = key(0, -7, 22);
        MediaKey c = key(0, -7, 33);
        assertTrue(store.set(room, a, 0, 0, true));
        assertTrue(store.set(topicOne, b, 999, 0, true));
        assertTrue(store.set(topicTwo, c, 0, 0, true));
        assertEquals(a, store.get(room).key);
        assertEquals(b, store.get(topicOne).key);
        assertEquals(c, store.get(topicTwo).key);
        assertFalse(store.contains(topicTwo, b));
    }

    @Test
    public void newBookmarkReplacesOnlyCurrentTopic() {
        MediaBookmarkStore store = new MediaBookmarkStore(prefs(new HashMap<>()));
        MediaBookmarkStore.Scope topic = scope(0, -7, 12);
        MediaBookmarkStore.Scope other = scope(0, -7, 13);
        MediaKey a = key(0, -7, 50);
        MediaKey b = key(0, -7, 60);
        MediaKey c = key(0, -7, 70);
        store.set(topic, a, 0, 0, true);
        store.set(other, c, 0, 0, true);
        store.set(topic, b, 0, 0, true);
        assertEquals(b, store.get(topic).key);
        assertFalse(store.contains(topic, a));
        assertEquals(c, store.get(other).key);
        assertFalse(store.set(topic, a, 0, 0, false));
        assertEquals(b, store.get(topic).key);
        assertTrue(store.set(topic, b, 0, 0, false));
        assertNull(store.get(topic));
        assertEquals(c, store.get(other).key);
    }

    @Test
    public void accountIsPartOfBookmarkScope() {
        MediaBookmarkStore store = new MediaBookmarkStore(prefs(new HashMap<>()));
        MediaBookmarkStore.Scope account0 = scope(0, -5, 2);
        MediaBookmarkStore.Scope account1 = scope(1, -5, 2);
        MediaKey a = key(0, -5, 8);
        MediaKey b = key(1, -5, 8);
        assertTrue(store.set(account0, a, 0, 0, true));
        assertTrue(store.set(account1, b, 0, 0, true));
        assertNull(store.get(scope(2, -5, 2)));
        assertFalse(store.contains(account1, a));
        assertEquals(a, store.get(account0).key);
        assertEquals(b, store.get(account1).key);
    }

    @Test
    public void persistsTabForNativeThumbnailNavigation() {
        MediaBookmarkStore store = new MediaBookmarkStore(prefs(new HashMap<>()));
        MediaBookmarkStore.Scope topic = scope(0, -7, 9);
        MediaKey a = key(0, -7, 50);
        assertTrue(store.set(topic, a, 0, 1, true));
        assertEquals(1, store.get(topic).mediaTab);
    }

    @Test
    public void legacyGlobalBookmarkIsMigratedToItsOwnRoomOnly() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("single_media_key_v2", "m:0:-7:20");
        raw.put("single_media_group_v2", 50L);
        MediaBookmarkStore store = new MediaBookmarkStore(prefs(raw));
        assertEquals(key(0, -7, 20), store.get(scope(0, -7, 0)).key);
        assertNull(store.get(scope(0, -7, 1)));
        assertNull(store.get(scope(0, -8, 0)));
        assertFalse(raw.containsKey("single_media_key_v2"));
    }

    @Test
    public void legacyMultiBookmarksRecoverOnePerRoomWithoutTopicGuessing() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("m:0:-3:12", 1L);
        raw.put("m:0:-3:123", 2L);
        raw.put("m:1:-4:78", 3L);
        MediaBookmarkStore store = new MediaBookmarkStore(prefs(raw));
        assertEquals(key(0, -3, 123), store.get(scope(0, -3, 0)).key);
        assertEquals(key(1, -4, 78), store.get(scope(1, -4, 0)).key);
        assertNull(store.get(scope(0, -3, 444)));
        assertFalse(raw.keySet().stream().anyMatch(k -> k.startsWith("m:")));
        assertEquals(key(0, -3, 123),
                new MediaBookmarkStore(prefs(raw)).get(scope(0, -3, 0)).key);
    }

    @Test
    public void migratedGlobalBookmarkOverridesSameRoomsOlderLegacyRecord() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("m:0:-3:123", 2L);
        raw.put("single_media_key_v2", "m:0:-3:12");
        raw.put("single_media_group_v2", 999L);
        MediaBookmarkStore store = new MediaBookmarkStore(prefs(raw));
        assertEquals(key(0, -3, 12), store.get(scope(0, -3, 0)).key);
        assertEquals(999L, store.get(scope(0, -3, 0)).groupedId);
    }

    @SuppressWarnings("unchecked")
    private static SharedPreferences prefs(Map<String, Object> store) {
        return (SharedPreferences) Proxy.newProxyInstance(
                MediaBookmarkStoreTest.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("getAll".equals(name)) return new HashMap<>(store);
                    if ("contains".equals(name)) return store.containsKey(args[0]);
                    if ("getString".equals(name)) return store.getOrDefault(args[0], args[1]);
                    if ("getLong".equals(name)) return store.getOrDefault(args[0], args[1]);
                    if ("getInt".equals(name)) return store.getOrDefault(args[0], args[1]);
                    if ("edit".equals(name)) return editor(store);
                    if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                    if ("toString".equals(name)) return "test-prefs";
                    return method.getReturnType() == boolean.class ? false : null;
                });
    }

    private static SharedPreferences.Editor editor(Map<String, Object> store) {
        Map<String, Object> changes = new HashMap<>();
        Set<String> removals = new HashSet<>();
        return (SharedPreferences.Editor) Proxy.newProxyInstance(
                MediaBookmarkStoreTest.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.Editor.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("putString".equals(name) || "putLong".equals(name)
                            || "putInt".equals(name)) {
                        String key = (String) args[0];
                        changes.put(key, args[1]);
                        removals.remove(key);
                        return proxy;
                    }
                    if ("remove".equals(name)) {
                        String key = (String) args[0];
                        removals.add(key);
                        changes.remove(key);
                        return proxy;
                    }
                    if ("apply".equals(name) || "commit".equals(name)) {
                        for (String key : removals) store.remove(key);
                        store.putAll(changes);
                        return "commit".equals(name) ? true : null;
                    }
                    return null;
                });
    }
}
