package com.magiii.televipnext.settings.sheets;

import android.content.Context;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingConfig;

/**
 * Declarative bottom sheet for toggling Confirm Before Sending overall
 * and choosing which outgoing actions require confirmation.
 */
public final class ConfirmSendingSheet {

    private static final UiSheetSchema<Void> SCHEMA = UiSheetSchema
            .<Void>row(Keys.ConfirmSending, UiSheetSpec.TAB_CHATS, Keys.SendingInteractionSettings)
            .keywords("confirm ask send sticker gif voice round video call star stars paid reaction bot command slash accidental")
            .sheetHeight(0.84f, 620)
            .inlineMasterCard(Keys.ConfirmSendingHint,
                    ignored -> ConfirmSendingConfig.isEnabled(),
                    (ignored, v) -> ConfirmSendingConfig.setEnabled(v))
            .card(Keys.ConfirmSendTypes, 0xFF34C759, UiVectorIcons.ICON_MESSAGES, c -> c
                    .toggle("Sticker", Keys.ConfirmSendSticker, null,
                            ignored -> ConfirmSendingConfig.getStickerEnabled(),
                            (ignored, v) -> ConfirmSendingConfig.setStickerEnabled(v))
                    .toggle("Gif", Keys.ConfirmSendGif, null,
                            ignored -> ConfirmSendingConfig.getGifEnabled(),
                            (ignored, v) -> ConfirmSendingConfig.setGifEnabled(v))
                    .toggle("Voice", Keys.ConfirmSendVoice, null,
                            ignored -> ConfirmSendingConfig.getVoiceEnabled(),
                            (ignored, v) -> ConfirmSendingConfig.setVoiceEnabled(v))
                    .toggle("RoundVideo", Keys.ConfirmSendRoundVideo, null,
                            ignored -> ConfirmSendingConfig.getRoundVideoEnabled(),
                            (ignored, v) -> ConfirmSendingConfig.setRoundVideoEnabled(v))
                    .toggle("Call", Keys.ConfirmSendCall, null,
                            ignored -> ConfirmSendingConfig.getCallEnabled(),
                            (ignored, v) -> ConfirmSendingConfig.setCallEnabled(v))
                    .toggle("PaidReaction", Keys.ConfirmSendPaidReaction, null,
                            ignored -> ConfirmSendingConfig.getPaidReactionEnabled(),
                            (ignored, v) -> ConfirmSendingConfig.setPaidReactionEnabled(v))
                    .toggle("BotCommand", Keys.ConfirmSendBotCommand, null,
                            ignored -> ConfirmSendingConfig.getBotCommandEnabled(),
                            (ignored, v) -> ConfirmSendingConfig.setBotCommandEnabled(v)))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private ConfirmSendingSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
    }
}
