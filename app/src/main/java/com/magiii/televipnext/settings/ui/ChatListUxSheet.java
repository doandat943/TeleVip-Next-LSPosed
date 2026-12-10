package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.features.ui.ChatListUxConfig;
import com.magiii.televipnext.features.ui.ChatListUxHooks;
import com.magiii.televipnext.features.ui.LocalPeerAliasStore;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bottom sheet for Chat List &amp; Interface UX controls, Custom Title/Emoji,
 * Local Peer Nicknames ("Rename on this phone"), and Open Chat by Numeric ID.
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
                    activity, p, mediumTf, Translator.get(Keys.ChatListUx), 0.88f, 640);
            LinearLayout content = sheet.content;
            int pad = UiSheetComponents.dp(activity, 14);

            final ChatListUxConfig.State state = ChatListUxConfig.loadCopy();

            LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
            LinearLayout togglesCard = UiSheetComponents.createCard(activity, p);
            LinearLayout toolsCard = UiSheetComponents.createCard(activity, p);

            Runnable persist = () -> {
                ChatListUxConfig.save(state);
                togglesCard.setAlpha(state.enabled ? 1.0f : 0.55f);
                if (onChanged != null) onChanged.run();
            };

            UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, masterCard,
                    Translator.get(Keys.ChatListUx), null,
                    () -> state.enabled, v -> state.enabled = v, persist, false);
            UiSheetComponents.addCardHint(activity, p, rtl, masterCard,
                    Translator.get(Keys.ChatListUxHint));
            content.addView(masterCard, UiSheetComponents.matchWrap());

            togglesCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUxControlsSection),
                    Color.rgb(175, 82, 222), UiDesign.ICON_UI));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxDisableSwipe), Translator.get(Keys.ChatListUxDisableSwipeDesc),
                    () -> state.disableChatSwipeActions, v -> state.disableChatSwipeActions = v, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxDisableHaptics), Translator.get(Keys.ChatListUxDisableHapticsDesc),
                    () -> state.disableHapticFeedback, v -> state.disableHapticFeedback = v, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxHideFolderCounters), Translator.get(Keys.ChatListUxHideFolderCountersDesc),
                    () -> state.hideFolderTabCounters, v -> state.hideFolderTabCounters = v, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxLongPressTitle), Translator.get(Keys.ChatListUxLongPressTitleDesc),
                    () -> state.longPressTitleOpensSettings, v -> state.longPressTitleOpensSettings = v, persist, true);

            TextView titleBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUxCustomTitleBtn), UiSheetComponents.BUTTON_SECONDARY);
            titleBtn.setOnClickListener(v -> showCustomTitleDialog(activity, p, state, persist));
            LinearLayout.LayoutParams tlp = UiSheetComponents.matchWrap();
            tlp.setMargins(pad, UiSheetComponents.dp(activity, 8), pad, pad);
            togglesCard.addView(titleBtn, tlp);
            content.addView(togglesCard, UiSheetComponents.topMarginLp(activity, 12));

            // Tools Card: Open Chat by ID & Rename Peer Locally
            toolsCard.addView(CreditsSheet.createSectionHeaderRow(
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

            toolsCard.addView(toolBtns, UiSheetComponents.matchWrap());
            content.addView(toolsCard, UiSheetComponents.topMarginLp(activity, 12));

            togglesCard.setAlpha(state.enabled ? 1.0f : 0.55f);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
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
        UiChatPickerPage.SelectionAdapter adapter = new UiChatPickerPage.SelectionAdapter() {
            @Override public Map<Long, String> getSelectedSnapshot() { return new LinkedHashMap<>(picked); }
            @Override public boolean isSelected(long dialogId) { return picked.containsKey(dialogId); }
            @Override public void setSelected(long dialogId, String title, boolean selected) {
                picked.clear();
                if (selected) picked.put(dialogId, title != null ? title : String.valueOf(dialogId));
            }
        };
        UiChatPickerPage.open(activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.ChatListUxRenameLocalBtn), adapter, () -> {
                    if (picked.isEmpty()) return;
                    Map.Entry<Long, String> entry = picked.entrySet().iterator().next();
                    long did = entry.getKey();
                    String existing = LocalPeerAliasStore.getAlias(did);
                    EditText et = UiDialog.createEditText(activity, Translator.get(Keys.ChatListUxRenameLocalHint),
                            InputType.TYPE_CLASS_TEXT);
                    if (existing != null) et.setText(existing);
                    new UiDialog.Builder(activity)
                            .setTitle(entry.getValue())
                            .setView(et)
                            .setPositiveButton(Translator.get(Keys.Done), () -> {
                                String nick = et.getText() != null ? et.getText().toString() : "";
                                LocalPeerAliasStore.setAlias(did, nick);
                                btnRef.setText(Translator.get(Keys.ChatListUxRenameLocalBtn)
                                        + " (" + LocalPeerAliasStore.getAllSnapshot().size() + ")");
                                Toast.makeText(activity, Translator.get(Keys.Done), Toast.LENGTH_SHORT).show();
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show();
                });
    }
}
