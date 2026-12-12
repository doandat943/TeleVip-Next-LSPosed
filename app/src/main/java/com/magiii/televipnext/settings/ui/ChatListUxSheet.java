package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ui.ChatListUxConfig;
import com.magiii.televipnext.features.ui.ChatListUxHooks;
import com.magiii.televipnext.features.ui.LocalPeerAliasStore;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bottom sheet for Chat List &amp; Navigation UX controls, Launch Folder, 1-Tap Type Folders,
 * Custom Title/Emoji, Local Peer Nicknames ("Rename on this phone"), and Open Chat by Numeric ID.
 */
final class ChatListUxSheet {

    private ChatListUxSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUx), 0.90f, 660);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;
            int pad = UiSheetComponents.dp(activity, 14);

            final ChatListUxConfig.State state = ChatListUxConfig.loadCopy();

            LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
            LinearLayout togglesCard = UiSheetComponents.createCard(activity, p);
            LinearLayout toolsCard = UiSheetComponents.createCard(activity, p);

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persist = () -> {
                ChatListUxConfig.save(state);
                togglesCard.setAlpha(state.enabled ? 1.0f : 0.55f);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, masterCard,
                    Translator.get(Keys.ChatListUx), null,
                    () -> state.enabled, v -> state.enabled = v, persist, false);
            UiSheetComponents.addCardHint(activity, p, rtl, masterCard,
                    Translator.get(Keys.ChatListUxHint));
            content.addView(masterCard, UiSheetComponents.matchWrap());

            togglesCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUxControlsSection),
                    Color.rgb(175, 82, 222), UiDesign.ICON_UI));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxDisableSwipe), Translator.get(Keys.ChatListUxDisableSwipeDesc),
                    () -> state.disableChatSwipeActions, v -> { if (v) ensureMasterEnabled.run(); state.disableChatSwipeActions = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxDisablePullArchive), Translator.get(Keys.ChatListUxDisablePullArchiveDesc),
                    () -> state.disablePullToArchive, v -> { if (v) ensureMasterEnabled.run(); state.disablePullToArchive = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxDisableHaptics), Translator.get(Keys.ChatListUxDisableHapticsDesc),
                    () -> state.disableHapticFeedback, v -> { if (v) ensureMasterEnabled.run(); state.disableHapticFeedback = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxHideFolderCounters), Translator.get(Keys.ChatListUxHideFolderCountersDesc),
                    () -> state.hideFolderTabCounters, v -> { if (v) ensureMasterEnabled.run(); state.hideFolderTabCounters = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxHideContactsRow), Translator.get(Keys.ChatListUxHideContactsRowDesc),
                    () -> state.hideContactsOnTelegram, v -> { if (v) ensureMasterEnabled.run(); state.hideContactsOnTelegram = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxQuietContactsNag), Translator.get(Keys.ChatListUxQuietContactsNagDesc),
                    () -> state.quietContactsNag, v -> { if (v) ensureMasterEnabled.run(); state.quietContactsNag = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxStyledSearch), Translator.get(Keys.ChatListUxStyledSearchDesc),
                    () -> state.findStyledUnicodeNames, v -> { if (v) ensureMasterEnabled.run(); state.findStyledUnicodeNames = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxPreviewButtons), Translator.get(Keys.ChatListUxPreviewButtonsDesc),
                    () -> state.chatPreviewActionButtons, v -> { if (v) ensureMasterEnabled.run(); state.chatPreviewActionButtons = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxPinUnreadTop), Translator.get(Keys.ChatListUxPinUnreadTopDesc),
                    () -> state.pinUnreadChatsOnTop, v -> { if (v) ensureMasterEnabled.run(); state.pinUnreadChatsOnTop = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxLongPressTitle), Translator.get(Keys.ChatListUxLongPressTitleDesc),
                    () -> state.longPressTitleOpensSettings, v -> { if (v) ensureMasterEnabled.run(); state.longPressTitleOpensSettings = v; }, persist, true);

            TextView titleBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUxCustomTitleBtn), UiSheetComponents.BUTTON_SECONDARY);
            titleBtn.setOnClickListener(v -> showCustomTitleDialog(activity, p, state, () -> {
                if (!state.customTitle.isEmpty() || !state.titleEmoji.isEmpty()) {
                    ensureMasterEnabled.run();
                }
                persist.run();
            }));
            LinearLayout.LayoutParams tlp = UiSheetComponents.matchWrap();
            tlp.setMargins(pad, UiSheetComponents.dp(activity, 8), pad, UiSheetComponents.dp(activity, 8));
            togglesCard.addView(titleBtn, tlp);

            TextView launchFolderBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    formatLaunchFolderLabel(state.launchFolderId),
                    UiSheetComponents.BUTTON_SECONDARY);
            launchFolderBtn.setOnClickListener(v -> showLaunchFolderDialog(activity, state, launchFolderBtn, () -> {
                if (state.launchFolderId > 0) {
                    ensureMasterEnabled.run();
                }
                persist.run();
            }));
            LinearLayout.LayoutParams flp = UiSheetComponents.matchWrap();
            flp.setMargins(pad, 0, pad, pad);
            togglesCard.addView(launchFolderBtn, flp);
            content.addView(togglesCard, UiSheetComponents.topMarginLp(activity, 12));

            // Tools Card: Open Chat by ID, Rename Peer Locally & 1-Tap Folders by Chat Type
            toolsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUxToolsSection),
                    Color.rgb(42, 196, 155), UiDesign.ICON_TELEGRAM));

            LinearLayout toolBtns = new LinearLayout(activity);
            toolBtns.setOrientation(LinearLayout.VERTICAL);
            toolBtns.setPadding(pad, UiSheetComponents.dp(activity, 8), pad, pad);

            TextView openByIdBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUxOpenByIdBtn), UiSheetComponents.BUTTON_PRIMARY);
            openByIdBtn.setOnClickListener(v -> showOpenByIdDialog(activity, p, sheet));
            toolBtns.addView(openByIdBtn, UiSheetComponents.matchWrap());

            TextView aliasBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.ChatListUxRenameLocalBtn) + " (" + LocalPeerAliasStore.getAllSnapshot().size() + ")",
                    UiSheetComponents.BUTTON_SECONDARY);
            aliasBtn.setOnClickListener(v -> showPickAndRenamePeer(activity, sheet, p, mediumTf, rtl, aliasBtn));
            toolBtns.addView(aliasBtn, UiSheetComponents.topMarginLp(activity, 8));

            TextView typeFoldersBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUxTypeFoldersBtn), UiSheetComponents.BUTTON_SECONDARY);
            typeFoldersBtn.setOnClickListener(v -> {
                int created = ChatListUxHooks.createFoldersByChatType();
                sheet.showToast(Translator.get(Keys.ChatListUxTypeFoldersCreated, String.valueOf(created)));
            });
            toolBtns.addView(typeFoldersBtn, UiSheetComponents.topMarginLp(activity, 8));

            toolsCard.addView(toolBtns, UiSheetComponents.matchWrap());
            UiSheetComponents.addCardHint(activity, p, rtl, toolsCard,
                    Translator.get(Keys.ChatListUxTypeFoldersHint));
            content.addView(toolsCard, UiSheetComponents.topMarginLp(activity, 12));

            togglesCard.setAlpha(state.enabled ? 1.0f : 0.55f);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String formatLaunchFolderLabel(int folderId) {
        String base = Translator.get(Keys.ChatListUxLaunchFolderBtn);
        if (folderId <= 0) {
            return base + ": " + Translator.get(Keys.ChatListUxLaunchFolderAll);
        }
        Map<Integer, String> folders = ChatListUxHooks.listTelegramFolders();
        String name = folders.get(folderId);
        return base + ": " + (name != null ? name : ("#" + folderId));
    }

    private static void showLaunchFolderDialog(
            Activity activity, ChatListUxConfig.State state, TextView btn, Runnable onSaved) {
        Map<Integer, String> folders = ChatListUxHooks.listTelegramFolders();
        List<Integer> ids = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        ids.add(0);
        labels.add(Translator.get(Keys.ChatListUxLaunchFolderAll));
        for (Map.Entry<Integer, String> e : folders.entrySet()) {
            ids.add(e.getKey());
            labels.add(e.getValue());
        }
        UiDesign.Palette p = UiDesign.Palette.of(com.magiii.televipnext.virtuals.actionbar.Theme.isLight());
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        final android.app.Dialog[] dlgRef = new android.app.Dialog[1];
        for (int i = 0; i < ids.size(); i++) {
            final int id = ids.get(i);
            final String label = labels.get(i);
            boolean selected = state.launchFolderId == id;
            TextView row = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    label + (selected ? " ✓" : ""),
                    selected ? UiSheetComponents.BUTTON_PRIMARY : UiSheetComponents.BUTTON_SECONDARY);
            row.setOnClickListener(v -> {
                state.launchFolderId = id;
                btn.setText(formatLaunchFolderLabel(state.launchFolderId));
                if (onSaved != null) onSaved.run();
                if (dlgRef[0] != null) dlgRef[0].dismiss();
            });
            list.addView(row, i == 0 ? UiSheetComponents.matchWrap() : UiSheetComponents.topMarginLp(activity, 8));
        }
        dlgRef[0] = new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.ChatListUxLaunchFolderBtn))
                .setScrollableView(list)
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    private static void showCustomTitleDialog(
            Activity activity, UiDesign.Palette p, ChatListUxConfig.State state, Runnable onSaved) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText titleEt = UiDialog.createEditText(activity, Translator.get(Keys.ChatListUxCustomTitleHint), InputType.TYPE_CLASS_TEXT);
        titleEt.setText(state.customTitle);
        box.addView(titleEt, UiSheetComponents.matchWrap());

        EditText emojiEt = UiDialog.createEditText(activity, Translator.get(Keys.ChatListUxTitleEmojiHint), InputType.TYPE_CLASS_TEXT);
        emojiEt.setText(state.titleEmoji);
        box.addView(emojiEt, UiSheetComponents.topMarginLp(activity, 10));

        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.ChatListUxCustomTitleBtn))
                .setView(box)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    state.customTitle = ChatListUxConfig.sanitizeTitle(
                            titleEt.getText() != null ? titleEt.getText().toString() : "");
                    state.titleEmoji = ChatListUxConfig.sanitizeEmoji(
                            emojiEt.getText() != null ? emojiEt.getText().toString() : "");
                    if (onSaved != null) onSaved.run();
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    private static void showOpenByIdDialog(Activity activity, UiDesign.Palette p, UiBottomSheet sheet) {
        EditText idEt = UiDialog.createEditText(activity, Translator.get(Keys.ChatListUxOpenByIdHint),
                InputType.TYPE_CLASS_TEXT);
        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.ChatListUxOpenByIdBtn))
                .setView(idEt)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    String raw = idEt.getText() != null ? idEt.getText().toString() : "";
                    if (ChatListUxHooks.openChatById(activity, raw)) {
                        sheet.dismiss();
                    }
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    private static void showPickAndRenamePeer(
            Activity activity, UiBottomSheet sheet, UiDesign.Palette p, Typeface mediumTf, boolean rtl, TextView btnRef) {
        final Map<Long, String> picked = new LinkedHashMap<>();
        final long[] tappedId = {0L};
        final String[] tappedTitle = {""};
        final boolean[] handled = {false};
        UiChatPickerPage.SelectionAdapter adapter = new UiChatPickerPage.SelectionAdapter() {
            @Override public Map<Long, String> getSelectedSnapshot() { return new LinkedHashMap<>(picked); }
            @Override public boolean isSelected(long dialogId) { return picked.containsKey(dialogId); }
            @Override public void setSelected(long dialogId, String title, boolean selected) {
                if (handled[0]) return;
                picked.clear();
                if (selected && dialogId != 0L) {
                    String clean = (title != null && !title.trim().isEmpty())
                            ? title.trim() : UiChatPickerPage.resolveChatDisplayName(dialogId, null);
                    picked.put(dialogId, clean);
                    tappedId[0] = dialogId;
                    tappedTitle[0] = clean;
                }
            }
        };
        UiChatPickerPage.open(activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.ChatListUxRenameLocalBtn), adapter, () -> {
                    if (handled[0] || tappedId[0] == 0L) return;
                    handled[0] = true;
                    final long did = tappedId[0];
                    final String peerTitle = tappedTitle[0];
                    Runnable openRenameDialog = () -> {
                        if (activity.isFinishing()) return;
                        String existing = LocalPeerAliasStore.getAlias(did);
                        EditText et = UiDialog.createEditText(activity, Translator.get(Keys.ChatListUxRenameLocalHint),
                                InputType.TYPE_CLASS_TEXT);
                        if (existing != null) et.setText(existing);
                        new UiDialog.Builder(activity)
                                .setTitle(peerTitle)
                                .setView(et)
                                .setPositiveButton(Translator.get(Keys.Done), () -> {
                                    String nick = et.getText() != null ? et.getText().toString() : "";
                                    LocalPeerAliasStore.setAlias(did, nick);
                                    btnRef.setText(Translator.get(Keys.ChatListUxRenameLocalBtn)
                                            + " (" + LocalPeerAliasStore.getAllSnapshot().size() + ")");
                                    sheet.showToast(Translator.get(Keys.Done));
                                })
                                .setNegativeButton(Translator.get(Keys.Cancel), null)
                                .show();
                    };
                    if (!sheet.popPageThen(openRenameDialog)) {
                        sheet.content.postDelayed(() -> {
                            if (!activity.isFinishing() && sheet.dialog.isShowing()) {
                                sheet.popPageThen(openRenameDialog);
                            }
                        }, 280L);
                    }
                });
    }
}
