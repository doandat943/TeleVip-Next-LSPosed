package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig;

/**
 * Bottom sheet for Chat Screen &amp; Declutter:
 * UI declutter switches, reactions behavior, and sticker time/cache/scale options.
 */
public final class ChatScreenSheet {

    private static final UiOptionSpec OPT_HIDE_GREETING_STICKERS =
            UiOptionSpec.of("HideGreetingStickers", Keys.ChatScreenHideGreetingStickers, Keys.ChatScreenHideGreetingStickersDesc);
    private static final UiOptionSpec OPT_HIDE_CHANNEL_SHARE =
            UiOptionSpec.of("HideChannelShare", Keys.ChatScreenHideChannelShare, Keys.ChatScreenHideChannelShareDesc);
    private static final UiOptionSpec OPT_HIDE_CHANNEL_BAR_BUTTONS =
            UiOptionSpec.of("HideChannelBarButtons", Keys.ChatScreenHideChannelBarButtons, Keys.ChatScreenHideChannelBarButtonsDesc);
    private static final UiOptionSpec OPT_HIDE_SEND_AS =
            UiOptionSpec.of("HideSendAs", Keys.ChatScreenHideSendAs, Keys.ChatScreenHideSendAsDesc);
    private static final UiOptionSpec OPT_DISABLE_DOUBLE_TAP_REACTION =
            UiOptionSpec.of("DisableDoubleTapReaction", Keys.ChatScreenDisableDoubleTapReaction, Keys.ChatScreenDisableDoubleTapReactionDesc);
    private static final UiOptionSpec OPT_TURN_OFF_REACTION_EFFECTS =
            UiOptionSpec.of("TurnOffReactionEffects", Keys.ChatScreenTurnOffReactionEffects, Keys.ChatScreenTurnOffReactionEffectsDesc);
    private static final UiOptionSpec OPT_HIDE_REACTIONS =
            UiOptionSpec.of("HideReactions", Keys.ChatScreenHideReactions, Keys.ChatScreenHideReactionsDesc);
    private static final UiOptionSpec OPT_HIDE_TIME_ON_STICKERS =
            UiOptionSpec.of("HideTimeOnStickers", Keys.ChatScreenHideTimeOnStickers, Keys.ChatScreenHideTimeOnStickersDesc);
    private static final UiOptionSpec OPT_KEEP_STICKERS_CACHE =
            UiOptionSpec.of("KeepStickersCache", Keys.ChatScreenKeepStickersCache, Keys.ChatScreenKeepStickersCacheDesc);
    private static final UiOptionSpec OPT_STICKER_SCALE =
            UiOptionSpec.of("StickerScale", Keys.ChatScreenStickerScale);

    public static final UiSheetSpec SPEC = UiSheetSpec
            .row(Keys.ChatScreen, UiSheetSpec.TAB_APPEARANCE, Keys.InterfaceLayoutSettings)
            .keywords("chat appearance declutter greeting stickers channel share bar buttons send as reactions double tap effect sticker scale size cache time")
            .options(
                    OPT_HIDE_GREETING_STICKERS,
                    OPT_HIDE_CHANNEL_SHARE,
                    OPT_HIDE_CHANNEL_BAR_BUTTONS,
                    OPT_HIDE_SEND_AS,
                    OPT_DISABLE_DOUBLE_TAP_REACTION,
                    OPT_TURN_OFF_REACTION_EFFECTS,
                    OPT_HIDE_REACTIONS,
                    OPT_HIDE_TIME_ON_STICKERS,
                    OPT_KEEP_STICKERS_CACHE,
                    OPT_STICKER_SCALE)
            .build();

    private ChatScreenSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ChatScreen), 0.90f, 660);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            LinearLayout content = sheet.content;

            final ChatScreenConfig.State state = ChatScreenConfig.loadCopy();

            LinearLayout declutterCard = ui.card();
            LinearLayout reactCard = ui.card();
            LinearLayout stickersCard = ui.card();

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persist = () -> {
                ChatScreenConfig.save(state);
                ui.applyEnabledAlpha(state.enabled, declutterCard, reactCard, stickersCard);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = ui.master(
                    Keys.ChatScreen, null,
                    () -> state.enabled, v -> state.enabled = v, persist);

            ui.sectionHeader(declutterCard, Keys.ChatScreenElementsSection,
                    Color.rgb(175, 82, 222), UiVectorIcons.ICON_UI);
            ui.toggle(declutterCard, OPT_HIDE_GREETING_STICKERS,
                    () -> state.hideGreetingStickers, v -> { if (v) ensureMasterEnabled.run(); state.hideGreetingStickers = v; }, persist);
            ui.toggle(declutterCard, OPT_HIDE_CHANNEL_SHARE,
                    () -> state.hideChannelShareButton, v -> { if (v) ensureMasterEnabled.run(); state.hideChannelShareButton = v; }, persist);
            ui.toggle(declutterCard, OPT_HIDE_CHANNEL_BAR_BUTTONS,
                    () -> state.hideChannelBarButtons, v -> { if (v) ensureMasterEnabled.run(); state.hideChannelBarButtons = v; }, persist);
            ui.toggle(declutterCard, OPT_HIDE_SEND_AS,
                    () -> state.hideSendAsButton, v -> { if (v) ensureMasterEnabled.run(); state.hideSendAsButton = v; }, persist);
            content.addView(declutterCard, UiSheetComponents.matchWrap());

            ui.sectionHeader(reactCard, Keys.ChatScreenReactionsSection,
                    Color.rgb(255, 138, 52), UiVectorIcons.ICON_SPARKLES);
            ui.toggle(reactCard, OPT_DISABLE_DOUBLE_TAP_REACTION,
                    () -> state.disableDoubleTapReaction, v -> { if (v) ensureMasterEnabled.run(); state.disableDoubleTapReaction = v; }, persist);
            ui.toggle(reactCard, OPT_TURN_OFF_REACTION_EFFECTS,
                    () -> state.turnOffReactionEffects, v -> { if (v) ensureMasterEnabled.run(); state.turnOffReactionEffects = v; }, persist);
            ui.toggle(reactCard, OPT_HIDE_REACTIONS,
                    () -> state.hideReactionsUnderMessages, v -> { if (v) ensureMasterEnabled.run(); state.hideReactionsUnderMessages = v; }, persist);
            content.addView(reactCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.sectionHeader(stickersCard, Keys.ChatScreenStickersSection,
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_SPARKLES);
            ui.toggle(stickersCard, OPT_HIDE_TIME_ON_STICKERS,
                    () -> state.hideTimeOnStickers, v -> { if (v) ensureMasterEnabled.run(); state.hideTimeOnStickers = v; }, persist);
            ui.toggle(stickersCard, OPT_KEEP_STICKERS_CACHE,
                    () -> state.keepDownloadedStickers, v -> { if (v) ensureMasterEnabled.run(); state.keepDownloadedStickers = v; }, persist);

            String[] scaleLabels = new String[ChatScreenConfig.STICKER_SCALE_PRESETS.length];
            for (int i = 0; i < scaleLabels.length; i++) {
                scaleLabels[i] = ChatScreenConfig.STICKER_SCALE_PRESETS[i] + "%";
            }
            ui.chips(stickersCard, OPT_STICKER_SCALE,
                    scaleLabels,
                    () -> {
                        int cur = ChatScreenConfig.normalizeStickerScale(state.stickerScalePercent);
                        for (int i = 0; i < ChatScreenConfig.STICKER_SCALE_PRESETS.length; i++) {
                            if (ChatScreenConfig.STICKER_SCALE_PRESETS[i] == cur) return i;
                        }
                        return 2;
                    },
                    idx -> {
                        if (idx >= 0 && idx < ChatScreenConfig.STICKER_SCALE_PRESETS.length) {
                            state.stickerScalePercent = ChatScreenConfig.STICKER_SCALE_PRESETS[idx];
                            ensureMasterEnabled.run();
                            persist.run();
                        }
                    },
                    true);
            content.addView(stickersCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.applyEnabledAlpha(state.enabled, declutterCard, reactCard, stickersCard);

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
