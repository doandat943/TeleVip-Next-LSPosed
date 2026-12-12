# Shared-media management (Nekogram)

Media selection, album-safe bulk forwarding, and one local media bookmark per chat/topic.
The implementation is currently registered only for Nekogram
(`tw.nekomimi.nekogram`). The known host fixture is Nekogram 13.4.6.

## Enable and use

In **TeleVip Next → Media → Media management (Nekogram)**, enable the switch
and restart Nekogram to register the hooks. The switch defaults to off and is
not shown for other packages.

In a chat or profile's **Shared media → Media** tab:

- Long-press an item to enter the host's selection mode. **Select all loaded**
  selects the media currently present in the host's loaded timeline; it does
  not silently request or select unloaded pages.
- **Select range** selects the inclusive interval between the first and last
  selected items in the loaded timeline. Both endpoints must be loaded.
- With exactly one media item selected, the bookmark action sets or clears
  that chat/topic's single media bookmark. The marker is drawn on the media
  cell, so it scrolls with that cell.
- Outside selection mode, **Jump to bookmark** navigates to that media item
  using the native profile/thumbnail scrolling path. A bookmark for an
  unloaded page can require native pagination; absence of a verified target
  does not authorize a guessed scroll position.
- Back/exit clears both the native selection and the virtual selection above
  the host's 100-item limit.

### Bulk forwarding

For 100 or fewer selected items, Nekogram's ordinary forwarding pipeline
remains in control. For larger selections, the feature verifies selected
identities against the loaded media timeline and the host's pagination state.
It creates a single destination-picker selection and submits native forward
invocations of **at most 100 items each**, preserving the selected membership
of each original album in one batch.

If selected members of one source album appear apart in the host's timeline,
the planner coalesces **only those selected members**, anchored at the first
chronological member. It never auto-selects the rest of an album or splits
one selected album between native batches. Batches also separate source
dialogs to avoid coincidentally equal grouped IDs. A selected album at an
unverified/unloaded media-page boundary is rejected rather than guessed.
If the host's preview changes an already registered oversized selection,
partial forwarding is blocked. After a native invocation has been queued,
the module does not retry that chunk automatically.

An invocation returning from the host is **not proof of server delivery**.
Confirm the destination media count and album grouping in the app. When more
than 100 items are selected, native actions that would affect only the first
100 items are blocked rather than applied partially.

## Architecture and multi-client boundaries

| Component | Responsibility |
| --- | --- |
| `MediaManagementFeature` | Package gate and public entry points for settings, hooks, and forwarding |
| `MediaLayoutMappingResolver` / `MediaHostMappingResolver` | DEX-based discovery of host media controls, selection, profile scroll, and paging |
| `NekogramMediaBinding` / `NekogramMediaCells` | Runtime validation of the discovered field and method signatures |
| `NekogramMediaHooks` / `NekogramSelectionToolbar` / `NekogramBookmarkJumpToolbar` | Nekogram selection actions, toolbar integration, and state cleanup |
| `MediaForwardRegistry` / `AlbumAwareBatchPlanner` | Verifiable handoff and album-atomic batches without duplicate scheduling |
| `NekogramMediaForwardBridge` | Scoped handoff to the existing `ForwardAsCopyHelper` pipeline |
| `MediaBookmarkStore` / `NekogramMediaOverlay` | Per-account, per-chat/topic bookmark persistence and cell-local decoration |

The shared `ForwardAsCopyHelper` only delegates to the feature when a
verified Nekogram bulk plan is active. It retains its existing restrictions,
attribution policy, and destination picker. Other supported Telegram clients
keep their existing forwarding behavior. No new global chat-selection hooks
or floating toolbar are installed outside Nekogram.

Media mappings are computed using the host APK's structural DEX signatures,
rather than fixed obfuscated names. Ambiguous or unavailable mappings fail
closed. The mapper does **not** guarantee compatibility with a future
Nekogram release until that APK is tested.

### Auto-mapping cache and PR integration

The common mapper's `SCHEMA_VERSION` remains managed by the upstream
project. Nekogram media additionally uses
`nekogramMediaSchemaVersion` in the existing `TeleVip_AutoMap` preferences.
A cached mapping with no matching media revision is rescanned, even when
the host version code and shared schema are unchanged. Other packages do
not need the media marker and keep their existing cache logic.

This avoids reusing the shared-schema `151` cache produced by the separate
chat-bookmark and folder-order PRs. When those changes are integrated into
`main`, retain their upstream shared schema bump and the separate media
revision check; do not replace the shared schema with a branch-local number.
The separate resolver avoids having to modify `CoreMappingResolver`.

## Bookmark data and compatibility

Media bookmarks use the private `televip_media_bookmarks_v1` preferences,
not the chat-reading bookmark storage from PR #10. Exactly one bookmark can
be active per verified **account / dialog / forum-topic** scope. Updating a
bookmark in one scope does not remove another scope's bookmark. Unknown
account/dialog/topic identity prevents a write.

Older global and chat-only media bookmarks are migrated to their original
chat's root topic (topic 0); the migration never guesses which forum topic
was open. Bookmark selection is only enabled for one selected media item.

## Adding or updating a client

1. Explicitly gate the package and write a client-specific adapter/mapper
   rather than weakening Nekogram's structural signatures for all clients.
2. Reinspect the new APK's media cell, native selection, action menu, native
   paging, profile scroll, and forwarding signatures. Add a fixture test.
3. Validate every account/dialog/topic identity before persisting a bookmark
   or forwarding an oversized selection.
4. Check the native <=100 path and all >100 album-boundary cases, followed
   by UI lifecycle tests (scroll recycling, back gesture, reentry).
5. Only enable the new client after device validation. A successful Java unit
   suite alone does not validate runtime hooks or actual delivery.

## Build and verification

Run from this branch:

```sh
ANDROID_HOME="$HOME/Android/Sdk" \
  TELEVIP_MEDIA_APK="/path/to/verified-nekogram-base.apk" \
  ./gradlew --offline :app:testDebugUnitTest :app:assembleDebug --console=plain
```

`MediaLayoutResolverApkTest` checks the known Nekogram 13.4.6 fixture;
selection, scoped bookmark migration, media pagination policies, and
album-atomic forwarding also have focused JVM tests. Localization tests
cover all 42 language assets, including the active media status strings.

### Device acceptance checks

- Verify the menu is absent for a different supported client; enable the
  setting for Nekogram and restart it.
- Select a few items, use Select all/Select range, scroll far enough to recycle
  cells, and leave selection mode using the system back gesture.
- Set a single bookmark, scroll it off-screen and back, jump from the normal
  toolbar, and confirm no duplicate bookmarks in the same chat/topic.
- Forward 101 items and confirm arrival/count/grouping. For a deterministic
  150-item boundary case, use **99 standalone media + one 6-item native
  album + 45 standalone media**, all in chronological order. The six-member
  album straddles positions 100/101 but must remain in a single native
  batch; the planner will make batches of 99 and 51.
- Check LSPosed for mapping failures, selection rejection, or interrupted
  native forwarding. Normal selections, scrolls, and successful forwards
  intentionally do not produce diagnostic logs. Native enqueueing alone
  does not confirm server delivery.

**Verification scope:** the previous 101- and 150-media device trials were
performed with an earlier version of this implementation. Repeat the checks
after each significant mapping/forwarder refactor. Translation strings are
provided for 42 languages; native-speaker review of every locale is not
claimed. No Nekogram releases beyond the listed fixture are certified.
