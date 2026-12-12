package com.magiii.televipnext.features.media.management;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One media bookmark for each verified account / chat / forum topic.
 *
 * Distinct from chat-reading bookmarks. Never reads/writes the other
 * feature's preferences. Migrates the accidental global v2 bookmark into
 * the matching chat's root topic only, never into an unrelated open topic.
 */
public final class MediaBookmarkStore {
    static final String PREFS = "televip_media_bookmarks_v1";
    static final String SINGLE_KEY = "single_media_key_v2";
    static final String SINGLE_GROUP = "single_media_group_v2";
    private static final String LEGACY_PREFIX = "m:";
    private static final String SCOPE_PREFIX = "s:";
    private static final String GROUP_PREFIX = "g:";
    private static final String TAB_PREFIX = "t:";
    private static final Object LOCK = new Object();
    private final SharedPreferences prefs;
    private boolean migrated;

    public static final class Scope {
        public final int account;
        public final long dialog;
        public final long topic;

        public Scope(int account, long dialog, long topic) {
            if (account < 0 || dialog == 0 || topic < 0) {
                throw new IllegalArgumentException("Unverified bookmark scope");
            }
            this.account = account;
            this.dialog = dialog;
            this.topic = topic;
        }

        private String id() { return account + ":" + dialog + ":" + topic; }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Scope)) return false;
            Scope s = (Scope) other;
            return account == s.account && dialog == s.dialog && topic == s.topic;
        }

        @Override public int hashCode() {
            return Objects.hash(account, dialog, topic);
        }
    }

    public MediaBookmarkStore(Context context) {
        this(Objects.requireNonNull(context, "context")
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE));
    }

    MediaBookmarkStore(SharedPreferences preferences) {
        prefs = Objects.requireNonNull(preferences, "preferences");
        synchronized (LOCK) { migrateLocked(); }
    }

    /** Atomic replacement within one topic only. Other scopes remain intact. */
    public boolean set(Scope scope, MediaKey key, long groupedId,
                       int mediaTab, boolean enabled) {
        if (scope == null || key == null || key.accountId != scope.account
                || mediaTab < 0 || mediaTab >= 9) return false;
        synchronized (LOCK) {
            migrateLocked();
            String slot = SCOPE_PREFIX + scope.id();
            String groupSlot = GROUP_PREFIX + scope.id();
            String tabSlot = TAB_PREFIX + scope.id();
            SharedPreferences.Editor editor = prefs.edit();
            if (enabled) {
                editor.putString(slot, encoded(key));
                editor.putLong(groupSlot, groupedId);
                editor.putInt(tabSlot, mediaTab);
            } else {
                if (!encoded(key).equals(prefs.getString(slot, null))) return false;
                editor.remove(slot);
                editor.remove(groupSlot);
                editor.remove(tabSlot);
            }
            return editor.commit();
        }
    }

    public boolean contains(Scope scope, MediaKey key) {
        if (scope == null || key == null || key.accountId != scope.account) return false;
        synchronized (LOCK) {
            migrateLocked();
            return encoded(key).equals(prefs.getString(SCOPE_PREFIX + scope.id(), null));
        }
    }

    public Saved get(Scope scope) {
        if (scope == null) return null;
        synchronized (LOCK) {
            migrateLocked();
            String id = scope.id();
            MediaKey media = decoded(prefs.getString(SCOPE_PREFIX + id, null));
            if (media == null || media.accountId != scope.account) return null;
            return new Saved(media, prefs.getLong(GROUP_PREFIX + id, 0L),
                    prefs.getInt(TAB_PREFIX + id, 0), scope);
        }
    }

    private void migrateLocked() {
        if (migrated) return;
        Map<String, ?> all = prefs.getAll();
        Map<String, MediaKey> chosen = new HashMap<>();
        Map<String, Long> groups = new HashMap<>();
        SharedPreferences.Editor editor = prefs.edit();
        boolean modified = false;

        // Original multiple bookmarks did not record a forum topic.
        // Preserve one per chat in topic 0, never guessing a forum topic.
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            String storageKey = entry.getKey();
            if (!storageKey.startsWith(LEGACY_PREFIX)) continue;
            MediaKey old = decoded(storageKey);
            if (old != null && entry.getValue() instanceof Long) {
                String scopeId = old.accountId + ":" + old.sourceDialogId + ":0";
                MediaKey prior = chosen.get(scopeId);
                if (prior == null || old.messageId > prior.messageId) {
                    chosen.put(scopeId, old);
                    groups.put(scopeId, (Long) entry.getValue());
                }
            }
            editor.remove(storageKey);
            modified = true;
        }

        // Migrate the previous global bookmark into its original chat only.
        MediaKey global = decoded(prefs.getString(SINGLE_KEY, null));
        if (global != null) {
            String id = global.accountId + ":" + global.sourceDialogId + ":0";
            chosen.put(id, global);
            groups.put(id, prefs.getLong(SINGLE_GROUP, 0L));
        }
        if (all.containsKey(SINGLE_KEY) || all.containsKey(SINGLE_GROUP)) {
            editor.remove(SINGLE_KEY);
            editor.remove(SINGLE_GROUP);
            modified = true;
        }
        for (Map.Entry<String, MediaKey> entry : chosen.entrySet()) {
            String id = entry.getKey();
            // Existing per-scope v3 entries always win.
            if (prefs.getString(SCOPE_PREFIX + id, null) != null) continue;
            editor.putString(SCOPE_PREFIX + id, encoded(entry.getValue()));
            editor.putLong(GROUP_PREFIX + id, groups.get(id));
            editor.putInt(TAB_PREFIX + id, 0);
            modified = true;
        }
        if (modified) editor.commit();
        migrated = true;
    }

    static String encoded(MediaKey key) {
        return LEGACY_PREFIX + key.toString();
    }

    static MediaKey decoded(String encoded) {
        if (encoded == null || !encoded.startsWith(LEGACY_PREFIX)) return null;
        try {
            String[] parts = encoded.substring(LEGACY_PREFIX.length()).split(":");
            if (parts.length != 3) return null;
            return new MediaKey(Integer.parseInt(parts[0]), Long.parseLong(parts[1]),
                    Integer.parseInt(parts[2]));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static final class Saved {
        public final MediaKey key;
        public final long groupedId;
        public final Scope scope;
        public final int mediaTab;

        Saved(MediaKey key, long groupedId, int mediaTab, Scope scope) {
            this.key = key;
            this.groupedId = groupedId;
            this.mediaTab = mediaTab;
            this.scope = scope;
        }
    }
}
