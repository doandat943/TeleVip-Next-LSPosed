# Chat bookmarks

A local reading checkpoint for **Nekogram** (`tw.nekomimi.nekogram`). Verified on Nekogram 13.4.6: bookmarks were restored from the standalone module, chat hooks and automatic message mappings initialized, and the overflow-menu management and message-picker UI were exercised on device.

## Behavior

Enable **TeleVip Next → Messages → Chat Bookmarks**, then restart Nekogram. The switch is off by default.

- **Set bookmark:** open the chat overflow menu, choose Chat Bookmarks, then Set bookmark. Tap the last message you have read and save it as your local reading position.
- **Jump to bookmark:** choose Jump to bookmark in the management bottom sheet to return to the saved message.
- **Status and removal:** the bottom sheet shows the saved message ID (or none) and offers an explicit Remove bookmark action when a checkpoint exists, with confirmation.
- **Album divider:** place the progress line after the bottom row of a grouped-media album. If the album boundary cannot be determined reliably, defer drawing it.

Checkpoints are stored locally in `nekobookmark_local_v2`, keyed by account, conversation, and topic. The file name and key format are unchanged from the standalone module. No Telegram traffic is modified or transmitted by this feature. The setting is visible only for registered clients; its translated description states that this feature is Nekogram-only and includes an overflow-menu breadcrumb. Labels and dialogs use TeleVip Next's 42 language packs.

## Architecture

ChatBookmarkFeature owns the reading-position management sheet, message selection, local checkpoint storage, and progress-divider layout. BookmarkMenuIntegration connects it to the host overflow menu using the DEX-mapped ActionBar item and callback. The message picker banner uses the same palette and card drawable; the confirmation dialog uses the shared UiDialog instead of a platform AlertDialog. The sheet uses the same UiBottomSheet container and UiDesign.Palette as VaultSheet, including the module theme, swipe dismissal, RTL and safe-area insets. No always-visible chat overlay is added. It uses TeleVip Next's shared Xposed hooks and DEX-based message mapping.

Client integration is isolated behind four types:

| Type | Responsibility |
| --- | --- |
| `BookmarkClientAdapter` | Resolve the host chat and its message-navigation APIs |
| `BookmarkClientBinding` | Store the resolved reflection symbols |
| `BookmarkClientRegistry` | Explicitly enable tested clients |
| `NekogramBookmarkAdapter` | Discover Nekogram's chat list, fragment arguments, account, and jump method |

The registry currently contains **only Nekogram**. Being supported by TeleVip Next generally does not automatically enable this feature for another client.

## Compatibility and failure handling

- Class and method discovery use their runtime types and signatures. The chat list is identified by its reference to the enclosing chat, not a remembered obfuscated field name. Ambiguous view factories are rejected.
- Overflow integration reuses the host DEX-mapped chat header, ActionBar listener, and ActionBarMenuItem sub-item methods. It rejects mismatched signatures, uses a signed-byte-safe menu ID distinct from other TeleVip items, and retains weak references to menu listeners and chats. When a host stops providing a valid overflow menu, no hard-coded R8 method is invoked.
- Message ID and `grouped_id` are read through TeleVip Next's current DEX-derived mapping. Historical Nekogram class-name tables and fixed R8 aliases are not used.
- Conversation identity comes from the fragment Bundle. For topic identity, Nekogram uses the DEX-mapped live ChatActivity.getTopicId() accessor, since forum topic state is initialized in the chat view rather than in the initial Bundle. Explicit topic arguments are a fallback. The account uses the mapped UserConfig.selectedAccount. Unresolved identities prevent writing bookmarks to the wrong key.
- The album's last row is pinned by message IDs rather than visible-view coordinates. Scrolling through the viewport boundary does not trigger repeated list layouts.
- The RecyclerView item-decoration cache is reflective and may change in future AndroidX builds. A new client or Nekogram release requires runtime checks of selection, album placement, and scrolling.

The implementation deliberately does not claim automatic compatibility with all client versions. A failed mapping should leave the affected bookmark operation unavailable rather than guess an obfuscated symbol.

## Adding a client

Implement `BookmarkClientAdapter` for the target APK. Validate its chat class, chat-list ownership, conversation/topic/account identifiers, and jump signature. Add unit tests and confirm touch selection, ordinary-message bookmarks, grouped-media boundaries, scrolling, and language switching on a device. Only then register the adapter in `BookmarkClientRegistry`.

## Building and testing

From this branch:

```sh
ANDROID_HOME="$HOME/Android/Sdk" ./gradlew :app:assembleDebug :app:testDebugUnitTest --console=plain
```

For device testing, use an isolated development package and scope only one bookmark implementation to Nekogram. Do not enable the standalone bookmark module alongside this feature; both register hooks in the same process.

**Verification status:** the 1.5.2-based debug build compiles and the JVM suite passes. On Nekogram 13.4.6, bookmark restoration, overflow entry, picker, and confirmation UI were checked on device. Only Nekogram is registered; other clients require separate adapter testing. Album edge cases and non-Korean runtime locales should be retested when updating the host app.
