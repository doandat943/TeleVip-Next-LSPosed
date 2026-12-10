package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.messages.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.util.Map;

/**
 * Swipeable 3-tab sheet for Message Context Menu Pack, Native Menu Customizer, and Bookmarks browser.
 */
public final class MessageMenuSheet {

    private MessageMenuSheet() {}

    public static void show(Context context, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = context instanceof Activity ? (Activity) context : null;
        if (activity == null || activity.isFinishing()) return;

        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        boolean rtl = Translator.isRtl();
        MessageMenuConfig.State state = MessageMenuConfig.load();

        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf,
                Translator.get(Keys.MessageContextMenu),
                null, 0.86f, 680).setFixedHeight(true);

        Runnable persist = () -> {
            MessageMenuConfig.save(state);
            if (onChanged != null) onChanged.run();
        };

        String[] tabs = {
                Translator.get(Keys.MsgMenuTabActions),
                Translator.get(Keys.MsgMenuTabHideNative),
                Translator.get(Keys.BookmarksTitle)
        };
        UiBottomSheet.TabController tc = sheet.setupTabs(tabs, 0);

        // Tab 0: Master + TeleVip Actions
        LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
        UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, masterCard,
                Translator.get(Keys.MessageContextMenu),
                Translator.get(Keys.MessageContextMenuDesc),
                () -> state.enabled,
                v -> { state.enabled = v; persist.run(); },
                null, false);
        LinearLayout.LayoutParams mlp = UiSheetComponents.matchWrap();
        mlp.bottomMargin = UiSheetComponents.dp(activity, 10);
        tc.pages[0].addView(masterCard, mlp);

        LinearLayout actionsCard = UiSheetComponents.createCard(activity, p);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuSaveToSaved),
                Translator.get(Keys.MsgMenuSaveToSavedDesc),
                () -> state.saveToSavedMessages,
                v -> { state.saveToSavedMessages = v; persist.run(); },
                null, false);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuForwardNoQuote),
                Translator.get(Keys.MsgMenuForwardNoQuoteDesc),
                () -> state.forwardNoQuote,
                v -> { state.forwardNoQuote = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuRepeat),
                Translator.get(Keys.MsgMenuRepeatDesc),
                () -> state.repeatMessage,
                v -> { state.repeatMessage = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuCopyPart),
                Translator.get(Keys.MsgMenuCopyPartDesc),
                () -> state.copyPart,
                v -> { state.copyPart = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuReplyInPrivate),
                Translator.get(Keys.MsgMenuReplyInPrivateDesc),
                () -> state.replyInPrivate,
                v -> { state.replyInPrivate = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuDeleteFromCache),
                Translator.get(Keys.MsgMenuDeleteFromCacheDesc),
                () -> state.deleteFromCache,
                v -> { state.deleteFromCache = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuBookmark),
                Translator.get(Keys.MsgMenuBookmarkDesc),
                () -> state.bookmarkMessage,
                v -> { state.bookmarkMessage = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuDetails),
                Translator.get(Keys.MsgMenuDetailsDesc),
                () -> state.messageDetails,
                v -> { state.messageDetails = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuForwardPlainText),
                Translator.get(Keys.MsgMenuForwardPlainTextDesc),
                () -> state.forwardPlainText,
                v -> { state.forwardPlainText = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuSaveCoverArt),
                Translator.get(Keys.MsgMenuSaveCoverArtDesc),
                () -> state.saveCoverArt,
                v -> { state.saveCoverArt = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuHideForMe),
                Translator.get(Keys.MsgMenuHideForMeDesc),
                () -> state.hideForMe,
                v -> { state.hideForMe = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                Translator.get(Keys.MsgMenuSendReadHere),
                Translator.get(Keys.MsgMenuSendReadHereDesc),
                () -> state.sendReadReceiptHere,
                v -> { state.sendReadReceiptHere = v; persist.run(); },
                null, true);

        int hiddenCount = com.magiii.televipnext.features.messages.LocalHiddenMessagesStore.count();
        if (hiddenCount > 0) {
            TextView restoreHiddenBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.MsgMenuRestoreHiddenBtn, String.valueOf(hiddenCount)),
                    UiSheetComponents.BUTTON_SECONDARY);
            restoreHiddenBtn.setOnClickListener(v -> {
                com.magiii.televipnext.features.messages.LocalHiddenMessagesStore.clearAll();
                com.magiii.televipnext.features.filters.MessageFilterHooks.refreshVisibleViews();
                restoreHiddenBtn.setVisibility(android.view.View.GONE);
            });
            LinearLayout.LayoutParams rlp = UiSheetComponents.matchWrap();
            int pad = UiSheetComponents.dp(activity, 14);
            rlp.setMargins(pad, UiSheetComponents.dp(activity, 8), pad, pad);
            actionsCard.addView(restoreHiddenBtn, rlp);
        }
        tc.pages[0].addView(actionsCard, UiSheetComponents.matchWrap());

        // Tab 1: Hide Native Menu Items
        LinearLayout hideCard = UiSheetComponents.createCard(activity, p);
        TextView hideHint = UiSheetComponents.addCardHint(activity, p, rtl, hideCard,
                Translator.get(Keys.MsgMenuHideNativeHint));
        if (hideHint.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams hlp = (LinearLayout.LayoutParams) hideHint.getLayoutParams();
            hlp.topMargin = UiSheetComponents.dp(activity, 12);
            hlp.bottomMargin = UiSheetComponents.dp(activity, 6);
            hideHint.setLayoutParams(hlp);
        }
        boolean first = true;
        for (Map.Entry<Integer, String> entry : MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.entrySet()) {
            final int optId = entry.getKey();
            UiSheetComponents.addToggleRow(activity, p, null, rtl, hideCard,
                    entry.getValue(),
                    null,
                    () -> state.hiddenNativeOptionIds.contains(optId),
                    v -> {
                        if (v) state.hiddenNativeOptionIds.add(optId);
                        else state.hiddenNativeOptionIds.remove(optId);
                        persist.run();
                    },
                    null, !first);
            first = false;
        }
        tc.pages[1].addView(hideCard, UiSheetComponents.matchWrap());

        // Tab 2: Bookmarks Management
        final Runnable[] renderBookmarks = new Runnable[1];
        renderBookmarks[0] = () -> {
            tc.pages[2].removeAllViews();
            LinearLayout card = UiSheetComponents.createCard(activity, p);
            int pad = UiSheetComponents.dp(activity, 14);
            card.setPadding(pad, pad, pad, pad);
            int acc = UserConfig.getSelectedAccount();
            int count = MessageBookmarksStore.countForAccount(acc);

            TextView browseBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.BookmarksTitle) + " (" + count + ")",
                    UiSheetComponents.BUTTON_PRIMARY);
            browseBtn.setOnClickListener(v -> MessageBookmarksSheet.show(activity, acc, 0L, null));
            card.addView(browseBtn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, UiSheetComponents.dp(activity, 44)));

            if (count > 0) {
                TextView clearBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                        Translator.get(Keys.BookmarksClearAll), UiSheetComponents.BUTTON_DANGER);
                clearBtn.setOnClickListener(v -> {
                    MessageBookmarksStore.clearAll();
                    renderBookmarks[0].run();
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, UiSheetComponents.dp(activity, 42));
                clp.topMargin = UiSheetComponents.dp(activity, 10);
                card.addView(clearBtn, clp);
            }
            tc.pages[2].addView(card, UiSheetComponents.matchWrap());
        };
        renderBookmarks[0].run();

        sheet.present(p.light);
    }
}
