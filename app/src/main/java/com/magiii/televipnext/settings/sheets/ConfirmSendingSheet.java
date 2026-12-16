package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.features.messages.confirm.ConfirmSendingConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for toggling Confirm Before Sending overall
 * and choosing which outgoing actions require confirmation.
 */
public final class ConfirmSendingSheet {

    private static final UiOptionSpec OPT_STICKER = UiOptionSpec.of("Sticker", Keys.ConfirmSendSticker);
    private static final UiOptionSpec OPT_GIF = UiOptionSpec.of("Gif", Keys.ConfirmSendGif);
    private static final UiOptionSpec OPT_VOICE = UiOptionSpec.of("Voice", Keys.ConfirmSendVoice);
    private static final UiOptionSpec OPT_ROUND_VIDEO = UiOptionSpec.of("RoundVideo", Keys.ConfirmSendRoundVideo);
    private static final UiOptionSpec OPT_CALL = UiOptionSpec.of("Call", Keys.ConfirmSendCall);
    private static final UiOptionSpec OPT_PAID_REACTION = UiOptionSpec.of("PaidReaction", Keys.ConfirmSendPaidReaction);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.ConfirmSending, UiSheetSpec.TAB_CHATS, Keys.SendingInteractionSettings)
            .keywords("confirm ask send sticker gif voice round video call star stars paid reaction accidental")
            .options(
                    OPT_STICKER,
                    OPT_GIF,
                    OPT_VOICE,
                    OPT_ROUND_VIDEO,
                    OPT_CALL,
                    OPT_PAID_REACTION)
            .build();

    private static final class ActionEntry {
        final UiOptionSpec opt;
        final UiSheetComponents.BoolGetter getter;
        final UiSheetComponents.BoolSetter setter;

        ActionEntry(UiOptionSpec opt, UiSheetComponents.BoolGetter getter, UiSheetComponents.BoolSetter setter) {
            this.opt = opt;
            this.getter = getter;
            this.setter = setter;
        }
    }

    private static final ActionEntry[] ACTION_ENTRIES = {
            new ActionEntry(OPT_STICKER, ConfirmSendingConfig::getStickerEnabled, ConfirmSendingConfig::setStickerEnabled),
            new ActionEntry(OPT_GIF, ConfirmSendingConfig::getGifEnabled, ConfirmSendingConfig::setGifEnabled),
            new ActionEntry(OPT_VOICE, ConfirmSendingConfig::getVoiceEnabled, ConfirmSendingConfig::setVoiceEnabled),
            new ActionEntry(OPT_ROUND_VIDEO, ConfirmSendingConfig::getRoundVideoEnabled, ConfirmSendingConfig::setRoundVideoEnabled),
            new ActionEntry(OPT_CALL, ConfirmSendingConfig::getCallEnabled, ConfirmSendingConfig::setCallEnabled),
            new ActionEntry(OPT_PAID_REACTION, ConfirmSendingConfig::getPaidReactionEnabled, ConfirmSendingConfig::setPaidReactionEnabled),
    };

    private ConfirmSendingSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ConfirmSending), 0.82f, 580);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            LinearLayout content = sheet.content;

            LinearLayout toggleCard = ui.card();

            LinearLayout actionsCard = ui.card();
            ui.sectionHeader(actionsCard, Keys.ConfirmSendTypes,
                    Color.rgb(52, 199, 89), UiVectorIcons.ICON_MESSAGES);

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable updateDimming = () -> {
                ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                ui.applyEnabledAlpha(cfg.enabled, actionsCard);
            };
            Runnable refreshAll = () -> {
                updateDimming.run();
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!ConfirmSendingConfig.isEnabled()) {
                    ConfirmSendingConfig.setEnabled(true);
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, toggleCard,
                    Translator.get(Keys.ConfirmSending), null,
                    ConfirmSendingConfig::isEnabled, ConfirmSendingConfig::setEnabled, refreshAll, false);
            ui.bindMaster(masterSwRef[0]);
            ui.hint(toggleCard, Keys.ConfirmSendingHint);

            content.addView(toggleCard, UiSheetComponents.matchWrap());

            for (ActionEntry entry : ACTION_ENTRIES) {
                ui.toggle(actionsCard, entry.opt,
                        entry.getter::get, v -> { if (v) ensureMasterEnabled.run(); entry.setter.set(v); }, refreshAll);
            }

            content.addView(actionsCard, UiSheetComponents.topMarginLp(activity, 12));

            updateDimming.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
