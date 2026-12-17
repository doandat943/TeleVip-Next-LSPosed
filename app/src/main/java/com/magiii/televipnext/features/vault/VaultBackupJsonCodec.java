package com.magiii.televipnext.features.vault;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonWriter;
import com.magiii.televipnext.features.vault.VaultBackupCodec.BackupSummary;
import com.magiii.televipnext.features.vault.VaultBackupCodec.ImportBundle;
import com.magiii.televipnext.features.vault.VaultModels.AccountState;
import com.magiii.televipnext.features.vault.VaultModels.ChatRefItem;
import com.magiii.televipnext.features.vault.VaultModels.DeletedEntry;
import com.magiii.televipnext.features.vault.VaultModels.EditedRecord;
import com.magiii.televipnext.features.vault.VaultModels.SecretMediaEntry;
import com.magiii.televipnext.features.vault.VaultModels.ShadowBanItem;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java Gson serializer, parser, and manifest inspector for TeleVip Next Vault JSON payloads.
 */
final class VaultBackupJsonCodec {

    private VaultBackupJsonCodec() {}

    static String serializeToJson(
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            boolean includeMediaRefs,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel) {
        return serializeToJson(
                deletedEntries, editedRecords, Collections.emptyList(),
                includeMediaRefs, accountState, ownerUserId, ownerLabel);
    }

    static String serializeToJson(
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            List<SecretMediaEntry> secretMediaEntries,
            boolean includeMediaRefs,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel) {
        StringWriter sw = new StringWriter();
        try {
            writeManifestJson(
                    sw,
                    deletedEntries,
                    editedRecords,
                    secretMediaEntries,
                    includeMediaRefs,
                    accountState,
                    ownerUserId,
                    ownerLabel);
            sw.write('\n');
        } catch (IOException ignored) {}
        return sw.toString();
    }

    static void writeManifestJson(
            Writer out,
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            boolean includeMediaRefs,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel) throws IOException {
        writeManifestJson(
                out, deletedEntries, editedRecords, Collections.emptyList(),
                includeMediaRefs, accountState, ownerUserId, ownerLabel);
    }

    static void writeManifestJson(
            Writer out,
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            List<SecretMediaEntry> secretMediaEntries,
            boolean includeMediaRefs,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel) throws IOException {
        JsonWriter jw = new JsonWriter(out);
        jw.setIndent("  ");
        jw.setHtmlSafe(false);
        jw.beginObject();
        jw.name("format").value(VaultBackupCodec.FORMAT_ID);
        jw.name("version").value(VaultBackupCodec.SCHEMA_VERSION);
        jw.name("exported_at").value(System.currentTimeMillis());
        if (ownerUserId > 0L) {
            jw.name("owner_user_id").value(ownerUserId);
        }
        String cleanOwner = ownerLabel != null ? ownerLabel.trim() : "";
        if (!cleanOwner.isEmpty()) {
            jw.name("owner_label").value(cleanOwner);
        }

        jw.name("modules").beginObject();

        jw.name("deleted_messages").beginArray();
        if (deletedEntries != null) {
            for (DeletedEntry e : deletedEntries) {
                if (e == null || e.msgId <= 0) continue;
                jw.beginObject();
                jw.name("account").value(e.account);
                jw.name("dialog_id").value(e.dialogId);
                jw.name("msg_id").value(e.msgId);
                jw.name("sender_id").value(e.senderId);
                jw.name("sender_name").value(e.senderName);
                jw.name("dialog_title").value(e.dialogTitle);
                jw.name("message_text").value(e.messageText);
                jw.name("media_summary").value(e.mediaSummary);
                jw.name("sent_at").value(e.sentAtSec);
                jw.name("deleted_at").value(e.deletedAtMs);
                jw.name("is_channel").value(e.isChannel);
                if (e.rawData != null && e.rawData.length > 0 && e.rawData.length <= VaultBackupCodec.MAX_EXPORT_RAW_BYTES) {
                    jw.name("raw_b64").value(Base64.getEncoder().encodeToString(e.rawData));
                }
                if (includeMediaRefs && !e.mediaPath.isEmpty()) {
                    File mf = new File(e.mediaPath);
                    if (mf.isFile() && mf.length() > 0L) {
                        String safeName = VaultMediaStore.sanitizeMediaBasename(mf.getName());
                        if (safeName != null) {
                            jw.name("media_file").value(safeName);
                        }
                    }
                }
                jw.endObject();
            }
        }
        jw.endArray();

        jw.name("edited_messages").beginArray();
        if (editedRecords != null) {
            for (EditedRecord r : editedRecords) {
                if (r == null || r.dialogId == 0L || r.msgId <= 0) continue;
                if (r.oldText.isEmpty() && r.currentText.isEmpty()
                        && r.oldMediaSummary.isEmpty() && r.newMediaSummary.isEmpty() && r.oldMediaPath.isEmpty()) {
                    continue;
                }
                jw.beginObject();
                jw.name("account").value(r.account);
                jw.name("dialog_id").value(r.dialogId);
                jw.name("msg_id").value(r.msgId);
                jw.name("version").value(Math.max(1, r.version));
                jw.name("sender_id").value(r.senderId);
                jw.name("sender_name").value(r.senderName);
                jw.name("dialog_title").value(r.dialogTitle);
                jw.name("old_text").value(r.oldText);
                jw.name("current_text").value(r.currentText);
                jw.name("edited_at").value(r.editedAtMs);
                jw.name("is_channel").value(r.isChannel);
                if (!r.oldMediaSummary.isEmpty()) jw.name("old_media_summary").value(r.oldMediaSummary);
                if (!r.newMediaSummary.isEmpty()) jw.name("new_media_summary").value(r.newMediaSummary);
                if (includeMediaRefs && !r.oldMediaPath.isEmpty()) {
                    File mf = new File(r.oldMediaPath);
                    if (mf.isFile() && mf.length() > 0L) {
                        String safeName = VaultMediaStore.sanitizeMediaBasename(mf.getName());
                        if (safeName != null) {
                            jw.name("old_media_file").value(safeName);
                        }
                    }
                }
                jw.endObject();
            }
        }
        jw.endArray();

        if (secretMediaEntries != null && !secretMediaEntries.isEmpty()) {
            jw.name("secret_media").beginArray();
            for (SecretMediaEntry s : secretMediaEntries) {
                if (s == null || s.dialogId == 0L || s.msgId <= 0) continue;
                jw.beginObject();
                jw.name("account").value(s.account);
                jw.name("dialog_id").value(s.dialogId);
                jw.name("msg_id").value(s.msgId);
                jw.name("sender_id").value(s.senderId);
                jw.name("sender_name").value(s.senderName);
                jw.name("dialog_title").value(s.dialogTitle);
                jw.name("caption").value(s.caption);
                jw.name("media_summary").value(s.mediaSummary);
                jw.name("ttl_seconds").value(s.ttlSeconds);
                jw.name("sent_at").value(s.sentAtSec);
                jw.name("saved_at").value(s.savedAtMs);
                if (includeMediaRefs && !s.mediaPath.isEmpty()) {
                    File mf = new File(s.mediaPath);
                    if (mf.isFile() && mf.length() > 0L) {
                        String safeName = VaultMediaStore.sanitizeMediaBasename(mf.getName());
                        if (safeName != null) {
                            jw.name("media_file").value(safeName);
                        }
                    }
                }
                jw.endObject();
            }
            jw.endArray();
        }

        AccountState cleanState = sanitizeAccountState(accountState);
        if (!cleanState.isEmpty()) {
            jw.name("account_state");
            writeAccountState(jw, cleanState);
        }

        jw.endObject();
        jw.endObject();
        jw.flush();
    }

    static BackupSummary inspectManifestJson(String manifestJson) {
        if (manifestJson == null || manifestJson.trim().isEmpty()) {
            return BackupSummary.invalid(false);
        }
        String trimmed = stripUtf8Bom(manifestJson).trim();
        if (!trimmed.startsWith("{")) return BackupSummary.invalid(false);

        final JsonObject root;
        try {
            JsonElement el = JsonParser.parseString(trimmed);
            if (!el.isJsonObject()) return BackupSummary.invalid(false);
            root = el.getAsJsonObject();
        } catch (Throwable ignored) {
            return BackupSummary.invalid(false);
        }

        String format = getString(root, "format", "");
        if ("televipnext_settings".equals(format) || "televip_settings".equals(format)) {
            return BackupSummary.invalid(true);
        }
        if (!VaultBackupCodec.FORMAT_ID.equals(format) && !VaultBackupCodec.LEGACY_FORMAT_ID.equals(format)) {
            return BackupSummary.invalid(false);
        }
        ImportBundle parsed = parseFromJson(trimmed, 0, Collections.emptyMap());
        if (!parsed.validFormat) {
            return BackupSummary.invalid(false);
        }
        long exportedAt = getLong(root, "exported_at", 0L);
        return new BackupSummary(
                true,
                false,
                parsed.ownerUserId,
                parsed.ownerLabel,
                exportedAt,
                parsed.deletedEntries.size(),
                parsed.editedRecords.size(),
                parsed.secretMediaEntries.size(),
                parsed.accountState.totalItemCount());
    }

    static ImportBundle parseFromJson(
            String json,
            int targetAccount,
            Map<String, File> extractedMediaByBasename) {
        if (json == null || json.trim().isEmpty()) return ImportBundle.invalid();
        String trimmed = stripUtf8Bom(json).trim();
        if (!trimmed.startsWith("{")) return ImportBundle.invalid();

        final JsonObject root;
        try {
            JsonElement el = JsonParser.parseString(trimmed);
            if (!el.isJsonObject()) return ImportBundle.invalid();
            root = el.getAsJsonObject();
        } catch (Throwable ignored) {
            return ImportBundle.invalid();
        }

        String format = getString(root, "format", "");
        if (!VaultBackupCodec.FORMAT_ID.equals(format) && !VaultBackupCodec.LEGACY_FORMAT_ID.equals(format)) {
            return ImportBundle.invalid();
        }
        int version = getInt(root, "version", 0);
        if (version <= 0 || version > VaultBackupCodec.SCHEMA_VERSION) {
            return ImportBundle.invalid();
        }
        JsonElement modulesEl = root.get("modules");
        if (modulesEl == null || !modulesEl.isJsonObject()) {
            return ImportBundle.invalid();
        }
        JsonObject modules = modulesEl.getAsJsonObject();
        Map<String, File> mediaMap = extractedMediaByBasename != null
                ? extractedMediaByBasename : Collections.emptyMap();

        List<DeletedEntry> deletedOut = new ArrayList<>();
        JsonElement delEl = modules.get("deleted_messages");
        if (delEl != null && delEl.isJsonArray()) {
            for (JsonElement item : delEl.getAsJsonArray()) {
                if (!item.isJsonObject()) continue;
                JsonObject obj = item.getAsJsonObject();
                int msgId = getInt(obj, "msg_id", 0);
                if (msgId <= 0) continue;

                byte[] rawData = null;
                String rawB64 = getString(obj, "raw_b64", "");
                if (!rawB64.isEmpty()) {
                    try {
                        byte[] decoded = Base64.getDecoder().decode(rawB64);
                        if (decoded.length <= VaultBackupCodec.MAX_EXPORT_RAW_BYTES) {
                            rawData = decoded;
                        }
                    } catch (Throwable ignored) {}
                }

                String mediaPath = "";
                String mediaFile = VaultMediaStore.sanitizeMediaBasename(getString(obj, "media_file", ""));
                if (mediaFile != null) {
                    File restored = mediaMap.get(mediaFile);
                    if (restored != null && restored.isFile()) {
                        mediaPath = restored.getAbsolutePath();
                    }
                }

                deletedOut.add(new DeletedEntry(
                        targetAccount,
                        getLong(obj, "dialog_id", 0L),
                        msgId,
                        getLong(obj, "sender_id", 0L),
                        getString(obj, "sender_name", ""),
                        getString(obj, "dialog_title", ""),
                        getString(obj, "message_text", ""),
                        getString(obj, "media_summary", ""),
                        getLong(obj, "sent_at", 0L),
                        getLong(obj, "deleted_at", System.currentTimeMillis()),
                        getBoolean(obj, "is_channel", false),
                        rawData,
                        mediaPath));
            }
        }

        List<EditedRecord> editedOut = new ArrayList<>();
        JsonElement editEl = modules.get("edited_messages");
        if (editEl != null && editEl.isJsonArray()) {
            for (JsonElement item : editEl.getAsJsonArray()) {
                if (!item.isJsonObject()) continue;
                JsonObject obj = item.getAsJsonObject();
                long dialogId = getLong(obj, "dialog_id", 0L);
                int msgId = getInt(obj, "msg_id", 0);
                String oldText = getString(obj, "old_text", "");
                String currentText = getString(obj, "current_text", "");
                String oldMediaSummary = getString(obj, "old_media_summary", "");
                String newMediaSummary = getString(obj, "new_media_summary", "");
                if (dialogId == 0L || msgId <= 0) continue;
                if (oldText.isEmpty() && currentText.isEmpty()
                        && oldMediaSummary.isEmpty() && newMediaSummary.isEmpty()) {
                    continue;
                }

                String oldMediaPath = "";
                String oldMediaFile = VaultMediaStore.sanitizeMediaBasename(getString(obj, "old_media_file", ""));
                if (oldMediaFile != null) {
                    File restored = mediaMap.get(oldMediaFile);
                    if (restored != null && restored.isFile()) {
                        oldMediaPath = restored.getAbsolutePath();
                    }
                }

                editedOut.add(new EditedRecord(
                        targetAccount,
                        dialogId,
                        msgId,
                        Math.max(1, getInt(obj, "version", 1)),
                        getLong(obj, "sender_id", 0L),
                        getString(obj, "sender_name", ""),
                        getString(obj, "dialog_title", ""),
                        oldText,
                        currentText,
                        getLong(obj, "edited_at", System.currentTimeMillis()),
                        getBoolean(obj, "is_channel", false),
                        oldMediaSummary,
                        newMediaSummary,
                        oldMediaPath));
            }
        }

        List<SecretMediaEntry> secretOut = new ArrayList<>();
        JsonElement secEl = modules.get("secret_media");
        if (secEl != null && secEl.isJsonArray()) {
            for (JsonElement item : secEl.getAsJsonArray()) {
                if (!item.isJsonObject()) continue;
                JsonObject obj = item.getAsJsonObject();
                long dialogId = getLong(obj, "dialog_id", 0L);
                int msgId = getInt(obj, "msg_id", 0);
                if (dialogId == 0L || msgId <= 0) continue;

                String mediaPath = "";
                String mediaFile = VaultMediaStore.sanitizeMediaBasename(getString(obj, "media_file", ""));
                if (mediaFile != null) {
                    File restored = mediaMap.get(mediaFile);
                    if (restored != null && restored.isFile()) {
                        mediaPath = restored.getAbsolutePath();
                    }
                }

                secretOut.add(new SecretMediaEntry(
                        targetAccount,
                        dialogId,
                        msgId,
                        getLong(obj, "sender_id", 0L),
                        getString(obj, "sender_name", ""),
                        getString(obj, "dialog_title", ""),
                        getString(obj, "caption", ""),
                        getString(obj, "media_summary", ""),
                        getInt(obj, "ttl_seconds", 0),
                        getLong(obj, "sent_at", 0L),
                        getLong(obj, "saved_at", System.currentTimeMillis()),
                        mediaPath));
            }
        }

        long ownerUserId = Math.max(0L, getLong(root, "owner_user_id", 0L));
        String ownerLabel = getString(root, "owner_label", "");
        AccountState accountState = parseAccountState(modules.get("account_state"));

        return new ImportBundle(true, deletedOut, editedOut, secretOut, 0, ownerUserId, ownerLabel, accountState);
    }

    static AccountState sanitizeAccountState(AccountState state) {
        if (state == null) return AccountState.empty();

        Set<Long> seenPins = new LinkedHashSet<>();
        List<Long> cleanPins = new ArrayList<>();
        if (state.localPinnedDialogs != null) {
            for (Long id : state.localPinnedDialogs) {
                if (id != null && id != 0L && seenPins.add(id)) {
                    cleanPins.add(id);
                }
            }
        }

        int cleanAllIdx = state.localAllChatsIndex > 0 ? state.localAllChatsIndex : -1;

        LinkedHashMap<Long, String> cleanExcluded = new LinkedHashMap<>();
        if (state.deletedExcludedChats != null) {
            for (Map.Entry<Long, String> e : state.deletedExcludedChats.entrySet()) {
                if (e.getKey() == null || e.getKey() == 0L) continue;
                String title = e.getValue() != null ? e.getValue().trim() : "";
                cleanExcluded.put(e.getKey(), title.isEmpty() ? String.valueOf(e.getKey()) : title);
            }
        }

        Set<Long> seenBans = new LinkedHashSet<>();
        List<ShadowBanItem> cleanBans = new ArrayList<>();
        if (state.filterShadowBans != null) {
            for (ShadowBanItem b : state.filterShadowBans) {
                if (b == null) continue;
                long pid = Math.abs(b.peerId);
                if (pid <= 0L || !seenBans.add(pid)) continue;
                cleanBans.add(new ShadowBanItem(pid, b.username.trim(), b.displayName.trim()));
            }
        }

        LinkedHashMap<Long, ChatRefItem> cleanWhitelist = new LinkedHashMap<>();
        if (state.filterWhitelistedChats != null) {
            for (ChatRefItem c : state.filterWhitelistedChats) {
                if (c == null || c.dialogId == 0L) continue;
                cleanWhitelist.put(c.dialogId, new ChatRefItem(c.dialogId, c.title.trim()));
            }
        }

        return new AccountState(
                cleanPins,
                cleanAllIdx,
                cleanExcluded,
                cleanBans,
                new ArrayList<>(cleanWhitelist.values()),
                sanitizeJsonBlob(state.messageBookmarksJson),
                sanitizeJsonBlob(state.specialContactsJson),
                sanitizeJsonBlob(state.localHiddenMessagesJson),
                sanitizeLineBlob(state.ghostOverridesData));
    }

    private static String sanitizeLineBlob(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        return t.isEmpty() ? "" : t;
    }

    private static String sanitizeJsonBlob(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.isEmpty()) return "";
        return (t.startsWith("{") || t.startsWith("[")) ? t : "";
    }

    private static void writeAccountState(JsonWriter jw, AccountState state) throws IOException {
        jw.beginObject();
        if (!state.localPinnedDialogs.isEmpty()) {
            jw.name("local_pinned_dialogs").beginArray();
            for (Long id : state.localPinnedDialogs) {
                jw.value(id.longValue());
            }
            jw.endArray();
        }
        if (state.localAllChatsIndex > 0) {
            jw.name("local_all_chats_index").value(state.localAllChatsIndex);
        }
        if (!state.deletedExcludedChats.isEmpty()) {
            jw.name("deleted_excluded_chats").beginArray();
            for (Map.Entry<Long, String> e : state.deletedExcludedChats.entrySet()) {
                jw.beginObject();
                jw.name("dialog_id").value(e.getKey().longValue());
                jw.name("title").value(e.getValue());
                jw.endObject();
            }
            jw.endArray();
        }
        if (!state.filterShadowBans.isEmpty()) {
            jw.name("filter_shadow_bans").beginArray();
            for (ShadowBanItem b : state.filterShadowBans) {
                jw.beginObject();
                jw.name("peer_id").value(b.peerId);
                if (!b.username.isEmpty()) jw.name("username").value(b.username);
                if (!b.displayName.isEmpty()) jw.name("display_name").value(b.displayName);
                jw.endObject();
            }
            jw.endArray();
        }
        if (!state.filterWhitelistedChats.isEmpty()) {
            jw.name("filter_whitelisted_chats").beginArray();
            for (ChatRefItem c : state.filterWhitelistedChats) {
                jw.beginObject();
                jw.name("dialog_id").value(c.dialogId);
                if (!c.title.isEmpty()) jw.name("title").value(c.title);
                jw.endObject();
            }
            jw.endArray();
        }
        if (!state.messageBookmarksJson.isEmpty()) {
            jw.name("message_bookmarks_json").value(state.messageBookmarksJson);
        }
        if (!state.specialContactsJson.isEmpty()) {
            jw.name("special_contacts_json").value(state.specialContactsJson);
        }
        if (!state.localHiddenMessagesJson.isEmpty()) {
            jw.name("local_hidden_messages_json").value(state.localHiddenMessagesJson);
        }
        if (!state.ghostOverridesData.isEmpty()) {
            jw.name("ghost_overrides_data").value(state.ghostOverridesData);
        }
        jw.endObject();
    }

    private static AccountState parseAccountState(JsonElement el) {
        if (el == null || !el.isJsonObject()) return AccountState.empty();
        JsonObject obj = el.getAsJsonObject();

        List<Long> pins = new ArrayList<>();
        JsonElement pinsEl = obj.get("local_pinned_dialogs");
        if (pinsEl != null && pinsEl.isJsonArray()) {
            for (JsonElement item : pinsEl.getAsJsonArray()) {
                if (item != null && item.isJsonPrimitive() && item.getAsJsonPrimitive().isNumber()) {
                    try {
                        long id = item.getAsLong();
                        if (id != 0L) pins.add(id);
                    } catch (Throwable ignored) {}
                }
            }
        }

        int allIdx = getInt(obj, "local_all_chats_index", -1);

        LinkedHashMap<Long, String> excluded = new LinkedHashMap<>();
        JsonElement excEl = obj.get("deleted_excluded_chats");
        if (excEl != null && excEl.isJsonArray()) {
            for (JsonElement item : excEl.getAsJsonArray()) {
                if (item == null || !item.isJsonObject()) continue;
                JsonObject jo = item.getAsJsonObject();
                long did = getLong(jo, "dialog_id", 0L);
                if (did == 0L) continue;
                String title = getString(jo, "title", "");
                excluded.put(did, title.isEmpty() ? String.valueOf(did) : title);
            }
        }

        List<ShadowBanItem> bans = new ArrayList<>();
        JsonElement bansEl = obj.get("filter_shadow_bans");
        if (bansEl != null && bansEl.isJsonArray()) {
            for (JsonElement item : bansEl.getAsJsonArray()) {
                if (item == null || !item.isJsonObject()) continue;
                JsonObject jo = item.getAsJsonObject();
                long pid = Math.abs(getLong(jo, "peer_id", 0L));
                if (pid <= 0L) continue;
                bans.add(new ShadowBanItem(
                        pid,
                        getString(jo, "username", ""),
                        getString(jo, "display_name", "")));
            }
        }

        List<ChatRefItem> whitelist = new ArrayList<>();
        JsonElement wlEl = obj.get("filter_whitelisted_chats");
        if (wlEl != null && wlEl.isJsonArray()) {
            for (JsonElement item : wlEl.getAsJsonArray()) {
                if (item == null || !item.isJsonObject()) continue;
                JsonObject jo = item.getAsJsonObject();
                long did = getLong(jo, "dialog_id", 0L);
                if (did == 0L) continue;
                whitelist.add(new ChatRefItem(did, getString(jo, "title", "")));
            }
        }

        String messageBookmarksJson = getString(obj, "message_bookmarks_json", "");
        String specialContactsJson = getString(obj, "special_contacts_json", "");
        String localHiddenMessagesJson = getString(obj, "local_hidden_messages_json", "");
        String ghostOverridesData = getString(obj, "ghost_overrides_data", "");

        return sanitizeAccountState(new AccountState(
                pins, allIdx, excluded, bans, whitelist,
                messageBookmarksJson, specialContactsJson, localHiddenMessagesJson, ghostOverridesData));
    }

    private static String stripUtf8Bom(String s) {
        return (!s.isEmpty() && s.charAt(0) == '\uFEFF') ? s.substring(1) : s;
    }

    private static String getString(JsonObject obj, String key, String def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) return def;
        try {
            return el.getAsString();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static int getInt(JsonObject obj, String key, int def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) return def;
        try {
            return el.getAsInt();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static long getLong(JsonObject obj, String key, long def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) return def;
        try {
            return el.getAsLong();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static boolean getBoolean(JsonObject obj, String key, boolean def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) return def;
        try {
            return el.getAsBoolean();
        } catch (Throwable ignored) {
            return def;
        }
    }
}
