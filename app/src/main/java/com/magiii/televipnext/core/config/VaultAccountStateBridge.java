package com.magiii.televipnext.core.config;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.chats.SpecialContactsStore;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.messages.DeletedMessagesConfig;
import com.magiii.televipnext.features.messages.LocalHiddenMessagesStore;
import com.magiii.televipnext.features.messages.MessageBookmarksStore;
import com.magiii.televipnext.features.chats.LocalFolderOrder;
import com.magiii.televipnext.features.chats.LocalPinnedChats;
import com.magiii.televipnext.features.ui.LocalPeerAliasStore;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.vault.VaultModels;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runtime bridge connecting the pure {@code vault} package with account-scoped personal state
 * ({@link LocalPinnedChats}, {@link LocalFolderOrder}, {@link DeletedMessagesConfig} exclusions,
 * {@link MessageFilterConfig} shadow-bans/whitelisted chats, {@link MessageBookmarksStore},
 * {@link SpecialContactsStore}, {@link LocalPeerAliasStore}, and {@link LocalHiddenMessagesStore})
 * as well as Telegram account owner metadata. Keeping this bridge outside
 * {@code com.magiii.televipnext.vault} preserves strict package layering and zero feature imports
 * in {@code vault}.
 */
public final class VaultAccountStateBridge {

    public static final class OwnerInfo {
        public final long userId;
        public final String displayLabel;

        public OwnerInfo(long userId, String displayLabel) {
            this.userId = Math.max(0L, userId);
            this.displayLabel = displayLabel != null ? displayLabel.trim() : "";
        }

        public String formattedSummary() {
            if (!displayLabel.isEmpty() && userId > 0L) {
                return displayLabel + " (ID " + userId + ")";
            }
            if (!displayLabel.isEmpty()) {
                return displayLabel;
            }
            return userId > 0L ? ("ID " + userId) : "";
        }
    }

    public static final class ApplyOutcome {
        public final int itemsApplied;
        public final boolean needsRestart;

        public ApplyOutcome(int itemsApplied, boolean needsRestart) {
            this.itemsApplied = itemsApplied;
            this.needsRestart = needsRestart;
        }
    }

    private VaultAccountStateBridge() {}

    /**
     * Resolves the Telegram user ID and human-readable display label (name / {@code @username})
     * for {@code account} to tag Vault backups and warn if restored into a different account.
     */
    public static OwnerInfo resolveOwnerInfo(int account) {
        long userId = 0L;
        String label = "";
        try {
            UserConfig uc = UserConfig.getInstance(account);
            if (uc != null) {
                try {
                    userId = uc.getClientUserId();
                } catch (Throwable ignored) {}
                TLRPC.User user = uc.getCurrentUser();
                Object rawUser = user != null ? user.getUser() : null;
                if (rawUser != null) {
                    if (userId <= 0L) {
                        userId = readMappedLong(rawUser, "TLRPC$User", "id");
                    }
                    String username = readMappedString(rawUser, "TLRPC$User", "username");
                    String first = readMappedString(rawUser, "TLRPC$User", "first_name");
                    String last = readMappedString(rawUser, "TLRPC$User", "last_name");
                    String fullName = (first + " " + last).trim();
                    if (!username.isEmpty() && !fullName.isEmpty()) {
                        label = fullName + " (@" + username + ")";
                    } else if (!username.isEmpty()) {
                        label = "@" + username;
                    } else {
                        label = fullName;
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return new OwnerInfo(userId, label);
    }

    /**
     * Captures all account-scoped state for {@code account} into an immutable {@link VaultModels.AccountState}.
     */
    public static VaultModels.AccountState captureForAccount(int account) {
        Set<Long> concealed = com.magiii.televipnext.features.hiddenchats.HiddenChatsSession
                .getConcealedDialogs(account);
        List<Long> pins = new ArrayList<>();
        for (Long id : LocalPinnedChats.getLocalPinnedDialogIds(account)) {
            if (id != null && !concealed.contains(id)) pins.add(id);
        }
        int allIdx = LocalFolderOrder.getLocalAllChatsIndex(account);
        Map<Long, String> excluded = new LinkedHashMap<>();
        for (Map.Entry<Long, String> e : DeletedMessagesConfig.getExcludedDialogs().entrySet()) {
            if (e.getKey() != null && !concealed.contains(e.getKey())) {
                excluded.put(e.getKey(), e.getValue());
            }
        }

        MessageFilterConfig.State filterState = MessageFilterConfig.getState();
        List<VaultModels.ShadowBanItem> bans = new ArrayList<>();
        if (filterState.shadowBans != null) {
            for (MessageFilterConfig.ShadowBanEntry b : filterState.shadowBans) {
                if (b != null && b.peerId > 0L && !concealed.contains(b.peerId)) {
                    bans.add(new VaultModels.ShadowBanItem(b.peerId, b.username, b.displayName));
                }
            }
        }

        List<VaultModels.ChatRefItem> whitelist = new ArrayList<>();
        if (filterState.whitelistedChats != null) {
            for (MessageFilterConfig.ChatRef c : filterState.whitelistedChats) {
                if (c != null && c.id != 0L && !concealed.contains(c.id)) {
                    whitelist.add(new VaultModels.ChatRefItem(c.id, c.title));
                }
            }
        }

        // Keys.MessageBookmarksData (scoped to this account)
        String bookmarksJson = "";
        try {
            List<MessageBookmarksStore.BookmarkEntry> accBookmarks =
                    MessageBookmarksStore.getVisibleForAccount(account);
            if (!accBookmarks.isEmpty()) {
                MessageBookmarksStore.State bmState = new MessageBookmarksStore.State();
                bmState.entries.addAll(accBookmarks);
                bookmarksJson = MessageBookmarksStore.serialize(bmState);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        // Keys.SpecialContactsData
        String specialContactsJson = "";
        try {
            SpecialContactsStore.State scState = SpecialContactsStore.load();
            if (scState != null && (!scState.trackedUserIds.isEmpty() || !scState.events.isEmpty())) {
                SpecialContactsStore.State filteredSc = new SpecialContactsStore.State();
                for (Long uid : scState.trackedUserIds) {
                    if (uid != null && !concealed.contains(uid)) {
                        filteredSc.trackedUserIds.add(uid);
                    }
                }
                for (Map.Entry<Long, SpecialContactsStore.Snapshot> e : scState.lastSnapshots.entrySet()) {
                    if (e.getKey() != null && !concealed.contains(e.getKey())) {
                        filteredSc.lastSnapshots.put(e.getKey(), e.getValue());
                    }
                }
                for (SpecialContactsStore.ChangeEvent ev : scState.events) {
                    if (ev != null && !concealed.contains(ev.userId)) {
                        filteredSc.events.add(ev);
                    }
                }
                if (!filteredSc.trackedUserIds.isEmpty() || !filteredSc.events.isEmpty()) {
                    specialContactsJson = SpecialContactsStore.serialize(filteredSc);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        // Keys.LocalPeerAliasesData
        String peerAliasesJson = "";
        try {
            Map<Long, String> aliases = LocalPeerAliasStore.getAllSnapshot();
            if (!aliases.isEmpty()) {
                LocalPeerAliasStore.State aliasState = new LocalPeerAliasStore.State();
                for (Map.Entry<Long, String> e : aliases.entrySet()) {
                    if (e.getKey() != null && !concealed.contains(e.getKey())) {
                        aliasState.aliases.put(e.getKey(), e.getValue());
                    }
                }
                if (!aliasState.aliases.isEmpty()) {
                    peerAliasesJson = LocalPeerAliasStore.serialize(aliasState);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        // Keys.LocalHiddenMessagesData (scoped to this account)
        String hiddenMessagesJson = "";
        try {
            String rawHidden = ConfigPreferences.isInitialized()
                    ? ConfigPreferences.getString(Keys.LocalHiddenMessagesData)
                    : null;
            if (rawHidden != null && !rawHidden.trim().isEmpty()) {
                LocalHiddenMessagesStore.State allHidden = LocalHiddenMessagesStore.deserialize(rawHidden);
                LocalHiddenMessagesStore.State scopedHidden = new LocalHiddenMessagesStore.State();
                String accPrefix = account + ":";
                for (String key : allHidden.keys) {
                    if (key == null || !key.startsWith(accPrefix)) continue;
                    if (!concealed.isEmpty()) {
                        String[] parts = key.split(":");
                        if (parts.length >= 2) {
                            try {
                                if (concealed.contains(Long.parseLong(parts[1]))) continue;
                            } catch (NumberFormatException ignored) {}
                        }
                    }
                    scopedHidden.keys.add(key);
                }
                if (!scopedHidden.keys.isEmpty()) {
                    hiddenMessagesJson = LocalHiddenMessagesStore.serialize(scopedHidden);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        return new VaultModels.AccountState(
                pins, allIdx > 0 ? allIdx : -1, excluded, bans, whitelist,
                bookmarksJson, specialContactsJson, peerAliasesJson, hiddenMessagesJson);
    }

    /**
     * Applies an imported {@link VaultModels.AccountState} into {@code targetAccount}, automatically
     * remapping per-account local pins, folder order, bookmarks, and hidden messages onto
     * {@code targetAccount}'s slot and merging per-chat/per-user lists without clobbering existing entries.
     */
    public static ApplyOutcome applyForAccount(int targetAccount, VaultModels.AccountState state) {
        if (state == null || state.isEmpty()) {
            return new ApplyOutcome(0, false);
        }
        int applied = 0;
        boolean needsRestart = false;

        if (!state.localPinnedDialogs.isEmpty()) {
            LinkedHashSet<Long> mergedPins = new LinkedHashSet<>();
            for (Long id : state.localPinnedDialogs) {
                if (id != null && id != 0L) mergedPins.add(id);
            }
            for (Long existingId : LocalPinnedChats.getLocalPinnedDialogIds(targetAccount)) {
                if (existingId != null && existingId != 0L) mergedPins.add(existingId);
            }
            LocalPinnedChats.setLocalPinnedDialogIds(targetAccount, new ArrayList<>(mergedPins));
            applied += state.localPinnedDialogs.size();
            needsRestart = true;
        }

        if (state.localAllChatsIndex > 0) {
            LocalFolderOrder.setLocalAllChatsIndex(targetAccount, state.localAllChatsIndex);
            applied++;
            needsRestart = true;
        }

        if (!state.deletedExcludedChats.isEmpty()) {
            Map<Long, String> mergedExcluded = new LinkedHashMap<>(DeletedMessagesConfig.getExcludedDialogs());
            for (Map.Entry<Long, String> e : state.deletedExcludedChats.entrySet()) {
                if (e.getKey() != null && e.getKey() != 0L) {
                    mergedExcluded.put(e.getKey(), e.getValue());
                    applied++;
                }
            }
            DeletedMessagesConfig.saveExcludedDialogs(mergedExcluded);
        }

        if (!state.filterShadowBans.isEmpty() || !state.filterWhitelistedChats.isEmpty()) {
            MessageFilterConfig.State filterCopy = MessageFilterConfig.getMutableCopy();
            boolean filterChanged = false;

            if (!state.filterShadowBans.isEmpty()) {
                Map<Long, MessageFilterConfig.ShadowBanEntry> byPeer = new LinkedHashMap<>();
                for (MessageFilterConfig.ShadowBanEntry b : filterCopy.shadowBans) {
                    if (b != null && b.peerId > 0L) {
                        byPeer.put(b.peerId, b);
                    }
                }
                for (VaultModels.ShadowBanItem item : state.filterShadowBans) {
                    if (item == null || item.peerId <= 0L) continue;
                    byPeer.put(item.peerId, new MessageFilterConfig.ShadowBanEntry(
                            item.peerId,
                            item.username.isEmpty() ? null : item.username,
                            item.displayName.isEmpty() ? null : item.displayName));
                    applied++;
                    filterChanged = true;
                }
                filterCopy.shadowBans = new ArrayList<>(byPeer.values());
            }

            if (!state.filterWhitelistedChats.isEmpty()) {
                Map<Long, MessageFilterConfig.ChatRef> byChat = new LinkedHashMap<>();
                for (MessageFilterConfig.ChatRef c : filterCopy.whitelistedChats) {
                    if (c != null && c.id != 0L) {
                        byChat.put(c.id, c);
                    }
                }
                for (VaultModels.ChatRefItem item : state.filterWhitelistedChats) {
                    if (item == null || item.dialogId == 0L) continue;
                    byChat.put(item.dialogId, new MessageFilterConfig.ChatRef(
                            item.dialogId,
                            item.title.isEmpty() ? null : item.title));
                    applied++;
                    filterChanged = true;
                }
                filterCopy.whitelistedChats = new ArrayList<>(byChat.values());
            }

            if (filterChanged) {
                MessageFilterConfig.saveState(filterCopy);
            }
        }

        // Merge Message Bookmarks (remapped onto targetAccount)
        if (!state.messageBookmarksJson.isEmpty()) {
            try {
                MessageBookmarksStore.State incoming = MessageBookmarksStore.deserialize(state.messageBookmarksJson);
                if (!incoming.entries.isEmpty()) {
                    MessageBookmarksStore.State existing = MessageBookmarksStore.load();
                    Set<String> existingKeys = new LinkedHashSet<>();
                    for (MessageBookmarksStore.BookmarkEntry e : existing.entries) {
                        existingKeys.add(e.account + ":" + e.dialogId + ":" + e.messageId);
                    }
                    boolean changed = false;
                    for (MessageBookmarksStore.BookmarkEntry e : incoming.entries) {
                        String key = targetAccount + ":" + e.dialogId + ":" + e.messageId;
                        if (existingKeys.add(key)) {
                            existing.entries.add(new MessageBookmarksStore.BookmarkEntry(
                                    targetAccount, e.dialogId, e.messageId,
                                    e.chatTitle, e.senderName, e.snippet, e.savedAtMs));
                            applied++;
                            changed = true;
                        }
                    }
                    while (existing.entries.size() > MessageBookmarksStore.MAX_BOOKMARKS) {
                        existing.entries.remove(existing.entries.size() - 1);
                    }
                    if (changed) {
                        MessageBookmarksStore.save(existing);
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        // Merge Special Contacts (tracked users + initial snapshots)
        if (!state.specialContactsJson.isEmpty()) {
            try {
                SpecialContactsStore.State incoming = SpecialContactsStore.deserialize(state.specialContactsJson);
                for (Long uid : incoming.trackedUserIds) {
                    if (uid == null || uid <= 0L || SpecialContactsStore.isTracked(uid)) continue;
                    SpecialContactsStore.Snapshot snap = incoming.lastSnapshots.get(uid);
                    String name = snap != null ? snap.name : "";
                    String username = snap != null ? snap.username : "";
                    if (SpecialContactsStore.toggleTracked(uid, name, username)) {
                        applied++;
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        // Merge Local Peer Aliases
        if (!state.localPeerAliasesJson.isEmpty()) {
            try {
                LocalPeerAliasStore.State incoming = LocalPeerAliasStore.deserialize(state.localPeerAliasesJson);
                for (Map.Entry<Long, String> e : incoming.aliases.entrySet()) {
                    if (e.getKey() != null && e.getKey() != 0L
                            && e.getValue() != null && !e.getValue().trim().isEmpty()) {
                        if (LocalPeerAliasStore.setAlias(e.getKey(), e.getValue())) {
                            applied++;
                        }
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        // Merge Local Hidden Messages (remapped onto targetAccount)
        if (!state.localHiddenMessagesJson.isEmpty()) {
            try {
                LocalHiddenMessagesStore.State incoming =
                        LocalHiddenMessagesStore.deserialize(state.localHiddenMessagesJson);
                for (String key : incoming.keys) {
                    if (key == null || key.isEmpty()) continue;
                    String[] parts = key.split(":");
                    if (parts.length != 3) continue;
                    try {
                        long did = Long.parseLong(parts[1]);
                        int mid = Integer.parseInt(parts[2]);
                        if (did != 0L && mid > 0 && !LocalHiddenMessagesStore.isHidden(targetAccount, did, mid)) {
                            LocalHiddenMessagesStore.hide(targetAccount, did, mid);
                            applied++;
                        }
                    } catch (NumberFormatException ignored) {}
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        return new ApplyOutcome(applied, needsRestart);
    }

    private static String readMappedString(Object obj, String classKey, String fieldKey) {
        return MappedReflect.getStringOrEmpty(obj, classKey, fieldKey).trim();
    }

    private static long readMappedLong(Object obj, String classKey, String fieldKey) {
        return MappedReflect.getLong(obj, classKey, fieldKey);
    }
}
