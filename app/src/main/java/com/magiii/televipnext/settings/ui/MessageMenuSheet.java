package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.menus.MenuHubConfig;
import com.magiii.televipnext.features.messages.LocalHiddenMessagesStore;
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
 * Unified 2-tab "Message &amp; Chat Menus" sheet:
 * <ul>
 *     <li><b>Tab 0 — Actions</b>: Hub vs Direct List layout modes, Reset Pinned Items,
 *     12 standalone message action toggles, Bookmarks &amp; hidden messages restore</li>
 *     <li><b>Tab 1 — Hide Native</b>: Hide rarely used native Telegram message menu options</li>
 * </ul>
 */
public final class MessageMenuSheet {

    private MessageMenuSheet() {}

    public static void show(Context context, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = context instanceof Activity ? (Activity) context : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            MenuHubConfig.State hubState = MenuHubConfig.load();
            MessageMenuConfig.State msgState = MessageMenuConfig.load();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.MessageContextMenu),
                    null, 0.88f, 700).setFixedHeight(true);

            String[] tabs = {
                    Translator.get(Keys.MsgMenuTabActions),
                    Translator.get(Keys.MsgMenuTabHideNative)
            };
            UiBottomSheet.TabController tc = sheet.setupTabs(tabs, 0);

            Runnable persistAll = () -> {
                MenuHubConfig.save(hubState);
                MessageMenuConfig.save(msgState);
                if (onChanged != null) onChanged.run();
            };

            buildActionsTab(activity, p, mediumTf, rtl, tc.pages[0], hubState, msgState, persistAll);
            buildHideNativeTab(activity, p, rtl, tc.pages[1], msgState, persistAll);

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // Tab 0: Layout Modes, Standalone Message Actions & Bookmarks
    // -------------------------------------------------------------------------

    private static void buildActionsTab(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout page,
            MenuHubConfig.State hubState,
            MessageMenuConfig.State msgState,
            Runnable persistAll) {
        // Card 1: Menu Layout (Chat ⋮ & Message)
        LinearLayout layoutCard = UiSheetComponents.createCard(activity, p);
        layoutCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.MenuHubLayoutMode),
                Color.rgb(59, 130, 246), UiDesign.ICON_UI));

        String[] modeLabels = {
                Translator.get(Keys.MenuHubModeHub),
                Translator.get(Keys.MenuHubModeFlat)
        };
        UiSheetComponents.addChipSelectorRow(
                activity, p, mediumTf, rtl, layoutCard,
                Translator.get(Keys.MenuHubTabChat),
                modeLabels,
                () -> hubState.chatMenuMode,
                idx -> {
                    hubState.chatMenuMode = idx;
                    persistAll.run();
                },
                true);

        UiSheetComponents.addChipSelectorRow(
                activity, p, mediumTf, rtl, layoutCard,
                Translator.get(Keys.MenuHubTabMessage),
                modeLabels,
                () -> hubState.messageMenuMode,
                idx -> {
                    hubState.messageMenuMode = idx;
                    persistAll.run();
                },
                true);

        UiSheetComponents.addCardHint(activity, p, rtl, layoutCard, Translator.get(Keys.MenuHubInlinePinHint));

        LinearLayout resetWrap = new LinearLayout(activity);
        resetWrap.setOrientation(LinearLayout.VERTICAL);
        resetWrap.setPadding(
                UiSheetComponents.dp(activity, 16),
                0,
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 14));
        TextView resetPinsBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.MenuHubResetPins), UiSheetComponents.BUTTON_SECONDARY);
        resetPinsBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            MenuHubConfig.resetPinnedOverrides(hubState);
            persistAll.run();
            resetWrap.setVisibility(View.GONE);
        });
        resetWrap.addView(resetPinsBtn, UiSheetComponents.matchWrap());
        resetWrap.setVisibility(MenuHubConfig.countCustomPinnedOverrides(hubState) > 0 ? View.VISIBLE : View.GONE);
        layoutCard.addView(resetWrap, UiSheetComponents.matchWrap());
        page.addView(layoutCard, UiSheetComponents.matchWrap());

        // Card 2: Standalone Message Actions (12 Pack Items)
        LinearLayout actionsCard = UiSheetComponents.createCard(activity, p);
        final UiDesign.PillSwitchView[] masterSw = new UiDesign.PillSwitchView[1];
        masterSw[0] = UiSheetComponents.addToggleRow(
                activity, p, mediumTf, rtl, actionsCard,
                Translator.get(Keys.MenuHubMessageActions),
                null,
                () -> msgState.enabled,
                v -> msgState.enabled = v,
                persistAll, false);

        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuSaveToSaved, Keys.MsgMenuSaveToSavedDesc,
                () -> msgState.saveToSavedMessages, v -> msgState.saveToSavedMessages = v);
        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuForwardNoQuote, Keys.MsgMenuForwardNoQuoteDesc,
                () -> msgState.forwardNoQuote, v -> msgState.forwardNoQuote = v);
        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuForwardPlainText, Keys.MsgMenuForwardPlainTextDesc,
                () -> msgState.forwardPlainText, v -> msgState.forwardPlainText = v);
        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuRepeat, Keys.MsgMenuRepeatDesc,
                () -> msgState.repeatMessage, v -> msgState.repeatMessage = v);
        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuCopyPart, Keys.MsgMenuCopyPartDesc,
                () -> msgState.copyPart, v -> msgState.copyPart = v);
        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuReplyInPrivate, Keys.MsgMenuReplyInPrivateDesc,
                () -> msgState.replyInPrivate, v -> msgState.replyInPrivate = v);
        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuBookmark, Keys.MsgMenuBookmarkDesc,
                () -> msgState.bookmarkMessage, v -> msgState.bookmarkMessage = v);
        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuDetails, Keys.MsgMenuDetailsDesc,
                () -> msgState.messageDetails, v -> msgState.messageDetails = v);
        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuSaveCoverArt, Keys.MsgMenuSaveCoverArtDesc,
                () -> msgState.saveCoverArt, v -> msgState.saveCoverArt = v);
        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuDeleteFromCache, Keys.MsgMenuDeleteFromCacheDesc,
                () -> msgState.deleteFromCache, v -> msgState.deleteFromCache = v);
        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuHideForMe, Keys.MsgMenuHideForMeDesc,
                () -> msgState.hideForMe, v -> msgState.hideForMe = v);
        addPackActionToggle(activity, p, rtl, actionsCard, msgState, masterSw, persistAll,
                Keys.MsgMenuSendReadHere, Keys.MsgMenuSendReadHereDesc,
                () -> msgState.sendReadReceiptHere, v -> msgState.sendReadReceiptHere = v);

        page.addView(actionsCard, UiSheetComponents.topMarginLp(activity, 12));

        // Card 3: Bookmarks Management
        final LinearLayout bookmarksCard = UiSheetComponents.createCard(activity, p);
        final Runnable[] renderBookmarks = new Runnable[1];
        renderBookmarks[0] = () -> {
            bookmarksCard.removeAllViews();
            bookmarksCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.BookmarksTitle),
                    Color.rgb(236, 72, 153), UiDesign.ICON_MESSAGES));

            LinearLayout body = new LinearLayout(activity);
            body.setOrientation(LinearLayout.VERTICAL);
            int pad = UiSheetComponents.dp(activity, 14);
            body.setPadding(pad, UiSheetComponents.dp(activity, 6), pad, pad);

            int acc = UserConfig.getSelectedAccount();
            int count = MessageBookmarksStore.countVisibleForAccount(acc);

            TextView browseBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.BookmarksTitle) + " (" + count + ")",
                    UiSheetComponents.BUTTON_PRIMARY);
            browseBtn.setMinimumHeight(UiSheetComponents.dp(activity, 44));
            browseBtn.setOnClickListener(v -> MessageBookmarksSheet.show(
                    activity, acc, 0L, null, renderBookmarks[0]));
            body.addView(browseBtn, UiSheetComponents.matchWrap());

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
                body.addView(clearBtn, UiSheetComponents.topMarginLp(activity, 10));
            } else {
                TextView emptyTv = new TextView(activity);
                emptyTv.setText(Translator.get(Keys.BookmarksEmpty));
                emptyTv.setTextColor(p.textSecondary);
                emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                emptyTv.setGravity(Gravity.CENTER);
                emptyTv.setPadding(UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 12),
                        UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 2));
                body.addView(emptyTv, UiSheetComponents.matchWrap());
            }
            bookmarksCard.addView(body, UiSheetComponents.matchWrap());
        };
        renderBookmarks[0].run();
        page.addView(bookmarksCard, UiSheetComponents.topMarginLp(activity, 12));

        // Optional Restore Card for locally hidden messages
        int hiddenCount = LocalHiddenMessagesStore.count();
        if (hiddenCount > 0) {
            LinearLayout restoreCard = UiSheetComponents.createCard(activity, p);
            int pad = UiSheetComponents.dp(activity, 14);
            restoreCard.setPadding(pad, pad, pad, pad);
            String restoreTitle = Translator.get(Keys.MsgMenuRestoreHiddenBtn, String.valueOf(hiddenCount));
            TextView restoreHiddenBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, restoreTitle, UiSheetComponents.BUTTON_SECONDARY);
            restoreHiddenBtn.setOnClickListener(v -> new UiDialog.Builder(activity)
                    .setTitle(restoreTitle)
                    .setMessage(Translator.get(Keys.MsgMenuHideForMeDesc))
                    .setPositiveButton(Translator.get(Keys.Done), () -> {
                        LocalHiddenMessagesStore.clearAll();
                        MessageFilterHooks.refreshVisibleViews();
                        restoreCard.setVisibility(View.GONE);
                    })
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show());
            restoreCard.addView(restoreHiddenBtn, UiSheetComponents.matchWrap());
            page.addView(restoreCard, UiSheetComponents.topMarginLp(activity, 12));
        }
    }

    private static void addPackActionToggle(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            LinearLayout card,
            MessageMenuConfig.State msgState,
            UiDesign.PillSwitchView[] masterSw,
            Runnable persistAll,
            String titleKey,
            String descKey,
            UiSheetComponents.BoolGetter getter,
            UiSheetComponents.BoolSetter setter) {
        UiSheetComponents.addToggleRow(
                activity, p, null, rtl, card,
                Translator.get(titleKey),
                Translator.get(descKey),
                getter,
                val -> {
                    setter.set(val);
                    if (val && !msgState.enabled) {
                        msgState.enabled = true;
                        if (masterSw[0] != null) masterSw[0].setChecked(true, true);
                    }
                },
                persistAll,
                true);
    }

    // -------------------------------------------------------------------------
    // Tab 1: Hide Native Items
    // -------------------------------------------------------------------------

    private static void buildHideNativeTab(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            LinearLayout page,
            MessageMenuConfig.State msgState,
            Runnable persistAll) {
        LinearLayout hideCard = UiSheetComponents.createCard(activity, p);
        TextView hideHint = UiSheetComponents.addCardHint(
                activity, p, rtl, hideCard, Translator.get(Keys.MsgMenuHideNativeHint));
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
                    () -> msgState.hiddenNativeOptionIds.contains(optId),
                    v -> {
                        if (v) msgState.hiddenNativeOptionIds.add(optId);
                        else msgState.hiddenNativeOptionIds.remove(optId);
                        persistAll.run();
                    },
                    null, !first);
            first = false;
        }
        page.addView(hideCard, UiSheetComponents.matchWrap());
    }

    private static String resolveNativeOptionLabel(Activity activity, int optId, String fallback) {
        String tgKey = null;
        switch (optId) {
            case 8: tgKey = "Reply"; break;
            case 2: tgKey = "Forward"; break;
            case 3: tgKey = "Copy"; break;
            case 22: tgKey = "CopyLink"; break;
            case 13: tgKey = "PinMessage"; break;
            case 1: tgKey = "Delete"; break;
            case 4: tgKey = "SaveToGallery"; break;
            case 10: tgKey = "SaveToDownloads"; break;
            case 11: tgKey = "SaveToGIFs"; break;
            case 9: tgKey = "AddToStickers"; break;
            case 12: tgKey = "Edit"; break;
            case 6: tgKey = "ShareFile"; break;
            case 23: tgKey = "ReportChat"; break;
            case 27: tgKey = "ViewReplies"; break;
            case 29: tgKey = "TranslateMessage"; break;
            case 30: tgKey = "Transcribe"; break;
            case 32: tgKey = "ViewInTopic"; break;
            default: break;
        }
        if (tgKey != null) {
            String localized = LocaleController.getString(activity, tgKey);
            if (localized != null && !localized.trim().isEmpty()) {
                return localized.trim();
            }
        }
        String televipKey = MessageMenuConfig.getOptionLabelKey(optId);
        if (televipKey != null) {
            String tv = Translator.get(televipKey);
            if (tv != null && !tv.trim().isEmpty()) {
                return tv.trim();
            }
        }
        return fallback;
    }
}
