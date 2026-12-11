package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.messages.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.LocaleController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.util.Map;

/**
 * Swipeable 3-tab sheet for Message Context Menu Pack, Native Menu Customizer, and Bookmarks browser.
 */
public final class MessageMenuSheet {

    private MessageMenuSheet() {}

    public static void show(Context context, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = context instanceof Activity ? (Activity) context : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            MessageMenuConfig.State state = MessageMenuConfig.load();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.MessageContextMenu),
                    null, 0.86f, 680).setFixedHeight(true);

            LinearLayout actionsCard = UiSheetComponents.createCard(activity, p);
            LinearLayout hideCard = UiSheetComponents.createCard(activity, p);

            Runnable syncDimming = () -> {
                float alpha = state.enabled ? 1.0f : 0.55f;
                actionsCard.setAlpha(alpha);
                hideCard.setAlpha(alpha);
            };

            Runnable persist = () -> {
                MessageMenuConfig.save(state);
                syncDimming.run();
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
                String restoreTitle = Translator.get(Keys.MsgMenuRestoreHiddenBtn, String.valueOf(hiddenCount));
                TextView restoreHiddenBtn = UiSheetComponents.createActionButton(
                        activity, p, mediumTf,
                        restoreTitle,
                        UiSheetComponents.BUTTON_SECONDARY);
                restoreHiddenBtn.setOnClickListener(v -> new UiDialog.Builder(activity)
                        .setTitle(restoreTitle)
                        .setMessage(Translator.get(Keys.MsgMenuHideForMeDesc))
                        .setPositiveButton(Translator.get(Keys.Done), () -> {
                            com.magiii.televipnext.features.messages.LocalHiddenMessagesStore.clearAll();
                            com.magiii.televipnext.features.filters.MessageFilterHooks.refreshVisibleViews();
                            restoreHiddenBtn.setVisibility(View.GONE);
                        })
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show());
                LinearLayout.LayoutParams rlp = UiSheetComponents.matchWrap();
                int pad = UiSheetComponents.dp(activity, 14);
                rlp.setMargins(pad, UiSheetComponents.dp(activity, 8), pad, pad);
                actionsCard.addView(restoreHiddenBtn, rlp);
            }
            tc.pages[0].addView(actionsCard, UiSheetComponents.matchWrap());

            // Tab 1: Hide Native Menu Items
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
                String label = resolveNativeOptionLabel(activity, optId, entry.getValue());
                UiSheetComponents.addToggleRow(activity, p, null, rtl, hideCard,
                        label,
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
                browseBtn.setMinimumHeight(UiSheetComponents.dp(activity, 44));
                browseBtn.setOnClickListener(v -> MessageBookmarksSheet.show(
                        activity, acc, 0L, null, renderBookmarks[0]));
                card.addView(browseBtn, UiSheetComponents.matchWrap());

                if (count > 0) {
                    TextView clearBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                            Translator.get(Keys.BookmarksClearAll), UiSheetComponents.BUTTON_DANGER);
                    clearBtn.setOnClickListener(v -> new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.BookmarksClearAll))
                            .setMessage(Translator.get(Keys.BookmarksTitle) + " (" + count + ")")
                            .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                MessageBookmarksStore.clearAll();
                                renderBookmarks[0].run();
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show());
                    card.addView(clearBtn, UiSheetComponents.topMarginLp(activity, 10));
                } else {
                    TextView emptyTv = new TextView(activity);
                    emptyTv.setText(Translator.get(Keys.BookmarksEmpty));
                    emptyTv.setTextColor(p.textSecondary);
                    emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                    emptyTv.setGravity(Gravity.CENTER);
                    emptyTv.setPadding(UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 14),
                            UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 4));
                    card.addView(emptyTv, UiSheetComponents.matchWrap());
                }
                tc.pages[2].addView(card, UiSheetComponents.matchWrap());
            };
            renderBookmarks[0].run();
            syncDimming.run();

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String resolveNativeOptionLabel(Activity activity, int optId, String fallback) {
        String tgKey = null;
        String televipFallbackKey = null;
        switch (optId) {
            case 1: tgKey = "Reply"; break;
            case 2: tgKey = "Forward"; break;
            case 3: tgKey = "Copy"; televipFallbackKey = Keys.CopyAction; break;
            case 4: tgKey = "CopyLink"; break;
            case 6: tgKey = "PinMessage"; break;
            case 7: tgKey = "Delete"; televipFallbackKey = Keys.ChatNoteDelete; break;
            case 9: tgKey = "SaveToGallery"; break;
            case 12: tgKey = "Edit"; televipFallbackKey = Keys.ChatNoteEdit; break;
            case 16: tgKey = "ReportChat"; break;
            case 24: tgKey = "TranslateMessage"; break;
            case 27: tgKey = "Select"; break;
            default: break;
        }
        if (tgKey != null) {
            String localized = LocaleController.getString(activity, tgKey);
            if (localized != null && !localized.trim().isEmpty()) {
                return localized.trim();
            }
        }
        if (televipFallbackKey != null) {
            return Translator.get(televipFallbackKey);
        }
        return fallback;
    }
}
