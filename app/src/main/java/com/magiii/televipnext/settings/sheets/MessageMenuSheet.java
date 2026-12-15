package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.menus.MenuHubConfig;
import com.magiii.televipnext.features.messages.menu.LocalHiddenMessagesStore;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.menu.MessageMenuConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksSheet;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Compact Settings sheet for {@link Keys#MessageContextMenu}:
 * menu display style recovery (Compact Hub vs Direct List), reset customizations,
 * bookmarked messages browser, and locally hidden messages restore.
 * All per-item pinning, hiding, and native option filtering happen directly inside each Hub.
 */
public final class MessageMenuSheet {

    private MessageMenuSheet() {}

    public static void show(Context context, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = context instanceof Activity ? (Activity) context : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            MenuHubConfig.State hubState = MenuHubConfig.load();
            MessageMenuConfig.State msgState = MessageMenuConfig.load();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.MessageContextMenu),
                    null, 0.82f, 600);

            // Card 1: Menu Style & Reset
            LinearLayout layoutCard = UiSheetComponents.createCard(activity, p);
            layoutCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.MenuHubLayoutMode),
                    Color.rgb(59, 130, 246), UiVectorIcons.ICON_UI));

            LinearLayout resetWrap = new LinearLayout(activity);
            Runnable persistAll = () -> {
                MenuHubConfig.save(hubState);
                MessageMenuConfig.save(msgState);
                resetWrap.setVisibility(
                        MenuHubConfig.countAllCustomizations(hubState, msgState) > 0
                                ? View.VISIBLE : View.GONE);
                if (onChanged != null) onChanged.run();
            };

            String[] modeLabels = {
                    Translator.get(Keys.MenuHubModeHub),
                    Translator.get(Keys.MenuHubModeFlat)
            };
            Runnable syncMain = UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, layoutCard,
                    Translator.get(Keys.MenuHubTabMain),
                    modeLabels,
                    () -> hubState.mainMenuMode,
                    idx -> {
                        hubState.mainMenuMode = idx;
                        persistAll.run();
                    },
                    true);

            Runnable syncChat = UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, layoutCard,
                    Translator.get(Keys.MenuHubTabChat),
                    modeLabels,
                    () -> hubState.chatMenuMode,
                    idx -> {
                        hubState.chatMenuMode = idx;
                        persistAll.run();
                    },
                    true);

            Runnable syncMsg = UiSheetComponents.addChipSelectorRow(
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

            resetWrap.setOrientation(LinearLayout.VERTICAL);
            resetWrap.setPadding(
                    UiSheetComponents.dp(activity, 16),
                    0,
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 14));
            TextView resetBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.MenuHubResetPins),
                    UiSheetComponents.BUTTON_SECONDARY);
            resetBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                MenuHubConfig.resetAllCustomizations(hubState, msgState);
                syncMain.run();
                syncChat.run();
                syncMsg.run();
                persistAll.run();
                sheet.showToast(Translator.get(Keys.MenuHubResetDoneToast));
            });
            resetWrap.addView(resetBtn, UiSheetComponents.matchWrap());
            resetWrap.setVisibility(
                    MenuHubConfig.countAllCustomizations(hubState, msgState) > 0
                            ? View.VISIBLE : View.GONE);
            layoutCard.addView(resetWrap, UiSheetComponents.matchWrap());
            sheet.content.addView(layoutCard, UiSheetComponents.matchWrap());

            // Card 2: Bookmarks & Hidden Messages Restore
            final LinearLayout savedCard = UiSheetComponents.createCard(activity, p);
            final Runnable[] renderSaved = new Runnable[1];
            renderSaved[0] = () -> {
                savedCard.removeAllViews();
                savedCard.addView(UiSheetComponents.createSectionHeaderRow(
                        activity, p, mediumTf, Translator.get(Keys.BookmarksTitle),
                        Color.rgb(236, 72, 153), UiVectorIcons.ICON_MESSAGES));

                int acc = UserConfig.getSelectedAccount();
                int count = MessageBookmarksStore.countVisibleForAccount(acc);
                int hiddenCount = LocalHiddenMessagesStore.count();

                UiSheetComponents.addValueRow(
                        activity, p, null, rtl, savedCard,
                        Translator.get(Keys.BookmarksTitle),
                        count == 0 ? Translator.get(Keys.BookmarksEmpty) : null,
                        String.valueOf(count),
                        () -> MessageBookmarksSheet.show(activity, acc, 0L, null, renderSaved[0]),
                        true);

                if (count > 0) {
                    UiSheetComponents.addActionRow(
                            activity, p, mediumTf, rtl, savedCard,
                            Translator.get(Keys.BookmarksClearAll),
                            p.tokens.dangerRed, true,
                            () -> new UiDialog.Builder(activity)
                                    .setTitle(Translator.get(Keys.BookmarksClearAll))
                                    .setMessage(Translator.get(Keys.CommonCountBadge,
                                            Translator.get(Keys.BookmarksTitle), count))
                                    .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                        MessageBookmarksStore.clearAll();
                                        renderSaved[0].run();
                                    })
                                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                                    .show());
                }

                if (hiddenCount > 0) {
                    String restoreTitle = Translator.get(
                            Keys.MsgMenuRestoreHiddenBtn, String.valueOf(hiddenCount));
                    UiSheetComponents.addValueRow(
                            activity, p, null, rtl, savedCard,
                            restoreTitle,
                            null,
                            String.valueOf(hiddenCount),
                            () -> new UiDialog.Builder(activity)
                                    .setTitle(restoreTitle)
                                    .setMessage(Translator.get(Keys.MsgMenuRestoreHiddenConfirm))
                                    .setPositiveButton(Translator.get(Keys.CommonConfirm), () -> {
                                        LocalHiddenMessagesStore.clearAll();
                                        MessageFilterHooks.refreshVisibleViews();
                                        renderSaved[0].run();
                                    })
                                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                                    .show(),
                            true);
                }
            };
            renderSaved[0].run();
            sheet.content.addView(savedCard, UiSheetComponents.topMarginLp(activity, 12));

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
