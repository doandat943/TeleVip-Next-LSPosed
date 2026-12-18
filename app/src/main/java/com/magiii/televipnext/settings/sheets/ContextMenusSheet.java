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
import com.magiii.televipnext.features.messages.menu.MessageMenuHooks;
import com.magiii.televipnext.features.messages.menu.ReadingCheckpointRenderer;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Compact Settings sheet for {@link Keys#MessageContextMenu}:
 * menu display style recovery (Compact Hub vs Direct List), reset customizations,
 * bookmarked messages browser, and locally hidden messages restore.
 * All per-item pinning, hiding, and native option filtering happen directly inside each Hub.
 */
public final class ContextMenusSheet {

    private static final UiOptionSpec OPT_TAB_MAIN =
            UiOptionSpec.of("TabMain", Keys.MenuHubTabMain);
    private static final UiOptionSpec OPT_TAB_CHAT =
            UiOptionSpec.of("TabChat", Keys.MenuHubTabChat);
    private static final UiOptionSpec OPT_TAB_MESSAGE =
            UiOptionSpec.of("TabMessage", Keys.MenuHubTabMessage);
    private static final UiOptionSpec OPT_RESET_PINS =
            UiOptionSpec.of("ResetPins", Keys.MenuHubResetPins);
    private static final UiOptionSpec OPT_BOOKMARKS =
            UiOptionSpec.of("Bookmarks", Keys.Bookmarks);
    private static final UiOptionSpec OPT_BOOKMARKS_CLEAR_ALL =
            UiOptionSpec.of("BookmarksClearAll", Keys.BookmarksClearAll);
    private static final UiOptionSpec OPT_RESTORE_HIDDEN =
            UiOptionSpec.of("RestoreHidden", Keys.MsgMenuRestoreHidden);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.ContextMenus, UiSheetSpec.TAB_APPEARANCE, Keys.NavigationShortcutsSettings)
            .keywords("menu hub pin tools overflow chat list main menu dnd proxy my messages fake typing lyrics message details inspector json plain text forward cover art thumbnail hide native local read receipt bookmark cache")
            .options(
                    OPT_TAB_MAIN,
                    OPT_TAB_CHAT,
                    OPT_TAB_MESSAGE,
                    OPT_RESET_PINS,
                    OPT_BOOKMARKS,
                    OPT_BOOKMARKS_CLEAR_ALL,
                    OPT_RESTORE_HIDDEN)
            .build();

    private ContextMenusSheet() {}

    public static void show(Context context, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = context instanceof Activity ? (Activity) context : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            MenuHubConfig.State hubState = MenuHubConfig.load();
            MessageMenuConfig.State msgState = MessageMenuConfig.load();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.ContextMenus),
                    null, 0.82f, 600);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);

            LinearLayout layoutCard = ui.card();
            ui.sectionHeader(layoutCard, Keys.MenuHubLayoutMode,
                    Color.rgb(59, 130, 246), UiVectorIcons.ICON_UI);

            LinearLayout resetWrap = new LinearLayout(activity);
            Runnable persistAll = () -> {
                MenuHubConfig.save(hubState);
                MessageMenuConfig.save(msgState);
                boolean showReset = MenuHubConfig.countAllCustomizations(hubState, msgState) > 0;
                resetWrap.setVisibility(showReset ? View.VISIBLE : View.GONE);
                if (showReset && resetWrap.getChildCount() > 0) {
                    ui.bind(resetWrap.getChildAt(0), OPT_RESET_PINS);
                }
                if (onChanged != null) onChanged.run();
            };

            String[] modeLabels = {
                    Translator.get(Keys.MenuHubModeHub),
                    Translator.get(Keys.MenuHubModeFlat)
            };
            Runnable syncMain = ui.chips(
                    layoutCard, OPT_TAB_MAIN,
                    modeLabels,
                    () -> hubState.mainMenuMode,
                    idx -> {
                        hubState.mainMenuMode = idx;
                        persistAll.run();
                    },
                    true);
            ui.bindTab(0, OPT_TAB_MAIN);

            Runnable syncChat = ui.chips(
                    layoutCard, OPT_TAB_CHAT,
                    modeLabels,
                    () -> hubState.chatMenuMode,
                    idx -> {
                        hubState.chatMenuMode = idx;
                        persistAll.run();
                    },
                    true);
            ui.bindTab(1, OPT_TAB_CHAT);

            Runnable syncMsg = ui.chips(
                    layoutCard, OPT_TAB_MESSAGE,
                    modeLabels,
                    () -> hubState.messageMenuMode,
                    idx -> {
                        hubState.messageMenuMode = idx;
                        persistAll.run();
                    },
                    true);
            ui.bindTab(2, OPT_TAB_MESSAGE);

            ui.hint(layoutCard, Keys.MenuHubInlinePinHint);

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
            boolean hasCustomizations = MenuHubConfig.countAllCustomizations(hubState, msgState) > 0;
            resetWrap.setVisibility(hasCustomizations ? View.VISIBLE : View.GONE);
            if (hasCustomizations) {
                ui.bind(resetBtn, OPT_RESET_PINS);
            }
            layoutCard.addView(resetWrap, UiSheetComponents.matchWrap());
            sheet.content.addView(layoutCard, UiSheetComponents.matchWrap());

            final LinearLayout savedCard = ui.card();
            final Runnable[] renderSaved = new Runnable[1];
            renderSaved[0] = () -> {
                savedCard.removeAllViews();
                ui.sectionHeader(savedCard, Keys.Bookmarks,
                        Color.rgb(236, 72, 153), UiVectorIcons.ICON_MESSAGES);

                int acc = UserConfig.getSelectedAccount();
                int count = MessageBookmarksStore.countVisibleForAccount(acc);
                int hiddenCount = LocalHiddenMessagesStore.count();

                ui.valueText(
                        savedCard,
                        OPT_BOOKMARKS.id,
                        Translator.get(OPT_BOOKMARKS.titleKey),
                        count == 0 ? Translator.get(Keys.BookmarksEmpty) : null,
                        String.valueOf(count),
                        () -> MessageBookmarksSheet.show(activity, acc, 0L, 0L,
                                entry -> MessageMenuHooks.openChatAtMessage(null, entry.dialogId, entry.topicId, entry.messageId),
                                renderSaved[0]),
                        true);

                if (count > 0) {
                    ui.action(
                            savedCard,
                            OPT_BOOKMARKS_CLEAR_ALL,
                            p.tokens.dangerRed, true,
                            () -> new UiDialog.Builder(activity)
                                    .setTitle(Translator.get(Keys.BookmarksClearAll))
                                    .setMessage(Translator.get(Keys.CommonCountBadge,
                                            Translator.get(Keys.Bookmarks), count))
                                    .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                        MessageBookmarksStore.clearAll();
                                        ReadingCheckpointRenderer.notifyCheckpointChanged(acc, 0L, 0L);
                                        renderSaved[0].run();
                                    })
                                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                                    .show());
                }

                if (hiddenCount > 0) {
                    String restoreTitle = Translator.get(
                            Keys.MsgMenuRestoreHidden, String.valueOf(hiddenCount));
                    ui.valueText(
                            savedCard,
                            OPT_RESTORE_HIDDEN.id,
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
