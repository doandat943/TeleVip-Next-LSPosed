package com.magiii.televipnext.settings.sheets;

import android.content.Context;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig;

/**
 * Declarative bottom sheet for Chat Screen &amp; Declutter:
 * UI declutter switches, reactions behavior, and sticker time/cache/scale options.
 */
public final class ChatScreenSheet {

    private static final UiSheetSchema<ChatScreenConfig.State> SCHEMA = UiSheetSchema
            .<ChatScreenConfig.State>row(Keys.ChatScreen, UiSheetSpec.TAB_APPEARANCE, Keys.InterfaceLayoutSettings)
            .keywords("chat appearance declutter pinned bar message greeting stickers channel share bar buttons send as reactions double tap effect sticker scale size cache time")
            .sheetHeight(0.90f, 660)
            .state(ChatScreenConfig::loadCopy, ChatScreenConfig::save)
            .pinnedMaster(s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.ChatScreenElementsSection, 0xFFAF52DE, UiVectorIcons.ICON_UI, c -> c
                    .toggle("HidePinnedBar", Keys.HidePinnedMessages, Keys.HidePinnedMessagesDesc,
                            s -> s.hidePinnedBar, (s, v) -> s.hidePinnedBar = v)
                    .toggle("HideGreetingStickers", Keys.ChatScreenHideGreetingStickers, Keys.ChatScreenHideGreetingStickersDesc,
                            s -> s.hideGreetingStickers, (s, v) -> s.hideGreetingStickers = v)
                    .toggle("HideChannelShare", Keys.ChatScreenHideChannelShare, Keys.ChatScreenHideChannelShareDesc,
                            s -> s.hideChannelShareButton, (s, v) -> s.hideChannelShareButton = v)
                    .toggle("HideChannelBarButtons", Keys.ChatScreenHideChannelBarButtons, Keys.ChatScreenHideChannelBarButtonsDesc,
                            s -> s.hideChannelBarButtons, (s, v) -> s.hideChannelBarButtons = v)
                    .toggle("HideSendAs", Keys.ChatScreenHideSendAs, Keys.ChatScreenHideSendAsDesc,
                            s -> s.hideSendAsButton, (s, v) -> s.hideSendAsButton = v))
            .card(Keys.ChatScreenReactionsSection, 0xFFFF8A34, UiVectorIcons.ICON_SPARKLES, c -> c
                    .toggle("DisableDoubleTapReaction", Keys.ChatScreenDisableDoubleTapReaction, Keys.ChatScreenDisableDoubleTapReactionDesc,
                            s -> s.disableDoubleTapReaction, (s, v) -> s.disableDoubleTapReaction = v)
                    .toggle("TurnOffReactionEffects", Keys.ChatScreenTurnOffReactionEffects, Keys.ChatScreenTurnOffReactionEffectsDesc,
                            s -> s.turnOffReactionEffects, (s, v) -> s.turnOffReactionEffects = v)
                    .toggle("HideReactions", Keys.ChatScreenHideReactions, Keys.ChatScreenHideReactionsDesc,
                            s -> s.hideReactionsUnderMessages, (s, v) -> s.hideReactionsUnderMessages = v))
            .card(Keys.ChatScreenStickersSection, 0xFF0EA5E9, UiVectorIcons.ICON_SPARKLES, c -> c
                    .toggle("HideTimeOnStickers", Keys.ChatScreenHideTimeOnStickers, Keys.ChatScreenHideTimeOnStickersDesc,
                            s -> s.hideTimeOnStickers, (s, v) -> s.hideTimeOnStickers = v)
                    .toggle("KeepStickersCache", Keys.ChatScreenKeepStickersCache, Keys.ChatScreenKeepStickersCacheDesc,
                            s -> s.keepDownloadedStickers, (s, v) -> s.keepDownloadedStickers = v)
                    .intValue("StickerScale", Keys.ChatScreenStickerScale, null,
                            ChatScreenConfig.MIN_STICKER_SCALE, ChatScreenConfig.MAX_STICKER_SCALE, 5,
                            ChatScreenConfig.STICKER_SCALE_PRESETS, true,
                            v -> v + "%",
                            s -> ChatScreenConfig.normalizeStickerScale(s.stickerScalePercent),
                            (s, v) -> s.stickerScalePercent = v))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private ChatScreenSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
    }
}
