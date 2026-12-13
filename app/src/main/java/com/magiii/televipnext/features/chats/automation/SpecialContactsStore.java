package com.magiii.televipnext.features.chats.automation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Local-only Special Contacts tracker: records profile/status changes (display name,
 * username, online/last-seen status) for selected users on this device with zero cloud sync.
 */
public final class SpecialContactsStore {

    public static final int MAX_LOG_ENTRIES = 200;

    public static final class Snapshot {
        public String name = "";
        public String username = "";
        public String status = "";

        public Snapshot copy() {
            Snapshot s = new Snapshot();
            s.name = name != null ? name : "";
            s.username = username != null ? username : "";
            s.status = status != null ? status : "";
            return s;
        }
    }

    public static final class ChangeEvent {
        public long timestampMs;
        public long userId;
        public String label = "";
        public String changeSummary = "";

        public ChangeEvent() {}

        public ChangeEvent(long timestampMs, long userId, String label, String changeSummary) {
            this.timestampMs = timestampMs;
            this.userId = userId;
            this.label = label != null ? label : "";
            this.changeSummary = changeSummary != null ? changeSummary : "";
        }
    }

    public static final class State {
        public Set<Long> trackedUserIds = new LinkedHashSet<>();
        public Map<Long, Snapshot> lastSnapshots = new LinkedHashMap<>();
        public List<ChangeEvent> events = new ArrayList<>();

        public State copy() {
            State c = new State();
            c.trackedUserIds.addAll(this.trackedUserIds);
            for (Map.Entry<Long, Snapshot> e : this.lastSnapshots.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    c.lastSnapshots.put(e.getKey(), e.getValue().copy());
                }
            }
            for (ChangeEvent ev : this.events) {
                if (ev != null) {
                    c.events.add(new ChangeEvent(ev.timestampMs, ev.userId, ev.label, ev.changeSummary));
                }
            }
            return c;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.SpecialContactsData, null),
                    State::new)
            .copy(State::copy)
            .customParser(SpecialContactsStore::deserialize)
            .customSerializer(SpecialContactsStore::serialize)
            .build();

    private SpecialContactsStore() {}

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static State load() {
        return STORE.get();
    }

    public static boolean isTracked(long userId) {
        return userId > 0L && STORE.get().trackedUserIds.contains(userId);
    }

    public static int getTrackedCount() {
        return STORE.get().trackedUserIds.size();
    }

    public static List<ChangeEvent> getRecentEvents() {
        return new ArrayList<>(STORE.get().events);
    }

    public static boolean toggleTracked(long userId, String initialName, String initialUsername) {
        if (userId <= 0L) return false;
        final boolean[] nowTracked = {false};
        STORE.update(s -> {
            if (s.trackedUserIds.contains(userId)) {
                s.trackedUserIds.remove(userId);
                s.lastSnapshots.remove(userId);
                nowTracked[0] = false;
            } else {
                s.trackedUserIds.add(userId);
                Snapshot snap = new Snapshot();
                snap.name = initialName != null ? initialName : "";
                snap.username = initialUsername != null ? initialUsername : "";
                s.lastSnapshots.put(userId, snap);
                nowTracked[0] = true;
            }
        });
        return nowTracked[0];
    }

    public static int mergeImportedState(State incoming) {
        if (incoming == null
                || (incoming.trackedUserIds.isEmpty() && incoming.events.isEmpty())) {
            return 0;
        }
        final int[] addedCount = {0};
        STORE.updateIfChanged(s -> {
            boolean changed = false;
            for (Long uid : incoming.trackedUserIds) {
                if (uid == null || uid <= 0L) continue;
                if (s.trackedUserIds.add(uid)) {
                    addedCount[0]++;
                    changed = true;
                }
                if (!s.lastSnapshots.containsKey(uid)) {
                    Snapshot snap = incoming.lastSnapshots.get(uid);
                    if (snap != null) {
                        s.lastSnapshots.put(uid, snap.copy());
                        changed = true;
                    }
                }
            }
            if (!incoming.events.isEmpty()) {
                Set<String> seen = new LinkedHashSet<>(s.events.size() + incoming.events.size());
                for (ChangeEvent ev : s.events) {
                    if (ev != null) {
                        seen.add(ev.timestampMs + "|" + ev.userId + "|" + ev.changeSummary);
                    }
                }
                for (ChangeEvent ev : incoming.events) {
                    if (ev == null || ev.changeSummary == null || ev.changeSummary.isEmpty()) continue;
                    String k = ev.timestampMs + "|" + ev.userId + "|" + ev.changeSummary;
                    if (seen.add(k)) {
                        s.events.add(new ChangeEvent(ev.timestampMs, ev.userId, ev.label, ev.changeSummary));
                        addedCount[0]++;
                        changed = true;
                    }
                }
                if (changed) {
                    s.events.sort((a, b) -> Long.compare(b.timestampMs, a.timestampMs));
                    while (s.events.size() > MAX_LOG_ENTRIES) {
                        s.events.remove(s.events.size() - 1);
                    }
                }
            }
            return changed;
        });
        return addedCount[0];
    }

    public static void clearEvents() {
        STORE.update(s -> s.events.clear());
    }

    /**
     * Pure-Java diff helper comparing two user snapshots; returns empty string when unchanged.
     */
    public static String diffSnapshots(Snapshot prev, Snapshot next) {
        if (next == null) return "";
        if (prev == null) return "";
        List<String> diffs = new ArrayList<>();
        String pName = prev.name != null ? prev.name : "";
        String nName = next.name != null ? next.name : "";
        if (!pName.isEmpty() && !nName.isEmpty() && !pName.equals(nName)) {
            diffs.add("Name: " + pName + " -> " + nName);
        }
        String pUser = prev.username != null ? prev.username : "";
        String nUser = next.username != null ? next.username : "";
        if (!pUser.equals(nUser) && (!pUser.isEmpty() || !nUser.isEmpty())) {
            diffs.add("Username: @" + pUser + " -> @" + nUser);
        }
        String pStatus = prev.status != null ? prev.status : "";
        String nStatus = next.status != null ? next.status : "";
        if (!nStatus.isEmpty() && !pStatus.equals(nStatus)) {
            diffs.add("Status: " + nStatus);
        }
        return String.join(" · ", diffs);
    }

    public static String recordSnapshotIfChanged(
            long userId, String displayName, String username, String statusLabel, long nowMs) {
        if (userId <= 0L) return "";
        String normName = displayName != null ? displayName.trim() : "";
        String normUser = username != null ? username.trim() : "";
        String normStatus = statusLabel != null ? statusLabel.trim() : "";

        State cur = STORE.get();
        if (!cur.trackedUserIds.contains(userId)) return "";
        Snapshot existingPrev = cur.lastSnapshots.get(userId);
        if (existingPrev != null
                && normName.equals(existingPrev.name != null ? existingPrev.name : "")
                && normUser.equals(existingPrev.username != null ? existingPrev.username : "")
                && normStatus.equals(existingPrev.status != null ? existingPrev.status : "")) {
            return "";
        }

        Snapshot next = new Snapshot();
        next.name = normName;
        next.username = normUser;
        next.status = normStatus;

        final String[] recorded = {""};
        STORE.updateIfChanged(s -> {
            if (!s.trackedUserIds.contains(userId)) return false;
            Snapshot prev = s.lastSnapshots.get(userId);
            if (prev != null
                    && normName.equals(prev.name != null ? prev.name : "")
                    && normUser.equals(prev.username != null ? prev.username : "")
                    && normStatus.equals(prev.status != null ? prev.status : "")) {
                return false;
            }
            String diff = diffSnapshots(prev, next);
            s.lastSnapshots.put(userId, next);
            if (!diff.isEmpty()) {
                recorded[0] = diff;
                String label = !next.name.isEmpty() ? next.name : ("ID " + userId);
                s.events.add(0, new ChangeEvent(nowMs, userId, label, diff));
                while (s.events.size() > MAX_LOG_ENTRIES) {
                    s.events.remove(s.events.size() - 1);
                }
            }
            return true;
        });
        return recorded[0];
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject root = new JsonObject();
        JsonArray ids = new JsonArray();
        for (Long id : s.trackedUserIds) {
            if (id != null && id > 0L) ids.add(id);
        }
        root.add("tracked", ids);

        JsonObject snaps = new JsonObject();
        for (Map.Entry<Long, Snapshot> e : s.lastSnapshots.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            JsonObject so = new JsonObject();
            so.addProperty("name", e.getValue().name);
            so.addProperty("username", e.getValue().username);
            so.addProperty("status", e.getValue().status);
            snaps.add(String.valueOf(e.getKey()), so);
        }
        root.add("snapshots", snaps);

        JsonArray evs = new JsonArray();
        for (ChangeEvent ev : s.events) {
            if (ev == null) continue;
            JsonObject eo = new JsonObject();
            eo.addProperty("ts", ev.timestampMs);
            eo.addProperty("uid", ev.userId);
            eo.addProperty("label", ev.label);
            eo.addProperty("summary", ev.changeSummary);
            evs.add(eo);
        }
        root.add("events", evs);
        return root.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject root = JsonConfigStore.parseObject(json);
        if (root == null) return s;
        if (root.has("tracked") && root.get("tracked").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("tracked")) {
                try {
                    long id = el.getAsLong();
                    if (id > 0L) s.trackedUserIds.add(id);
                } catch (Throwable ignored) {}
            }
        }
        if (root.has("snapshots") && root.get("snapshots").isJsonObject()) {
            JsonObject snaps = root.getAsJsonObject("snapshots");
            for (Map.Entry<String, JsonElement> e : snaps.entrySet()) {
                try {
                    long id = Long.parseLong(e.getKey());
                    if (e.getValue().isJsonObject()) {
                        JsonObject so = e.getValue().getAsJsonObject();
                        Snapshot snap = new Snapshot();
                        snap.name = JsonConfigStore.optString(so, "name", "");
                        snap.username = JsonConfigStore.optString(so, "username", "");
                        snap.status = JsonConfigStore.optString(so, "status", "");
                        s.lastSnapshots.put(id, snap);
                    }
                } catch (Throwable ignored) {}
            }
        }
        if (root.has("events") && root.get("events").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("events")) {
                if (!el.isJsonObject()) continue;
                JsonObject eo = el.getAsJsonObject();
                long ts = JsonConfigStore.optLong(eo, "ts", 0L);
                long uid = JsonConfigStore.optLong(eo, "uid", 0L);
                String lbl = JsonConfigStore.optString(eo, "label", "");
                String sum = JsonConfigStore.optString(eo, "summary", "");
                if (!sum.isEmpty()) {
                    s.events.add(new ChangeEvent(ts, uid, lbl, sum));
                }
            }
        }
        return s;
    }
}
