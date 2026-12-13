package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.features.messages.ConfirmSendingConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for toggling Confirm Before Sending overall
 * and choosing which outgoing actions require confirmation.
 */
public final class ConfirmSendingSheet {

    private interface BoolGetter { boolean get(); }
    private interface BoolSetter { void set(boolean v); }

    private static final class ActionEntry {
        final String key;
        final BoolGetter getter;
        final BoolSetter setter;

        ActionEntry(String key, BoolGetter getter, BoolSetter setter) {
            this.key = key;
            this.getter = getter;
            this.setter = setter;
        }
    }

    private static final ActionEntry[] ACTION_ENTRIES = {
            new ActionEntry(Keys.ConfirmSendSticker, ConfirmSendingConfig::getStickerEnabled, ConfirmSendingConfig::setStickerEnabled),
            new ActionEntry(Keys.ConfirmSendGif, ConfirmSendingConfig::getGifEnabled, ConfirmSendingConfig::setGifEnabled),
            new ActionEntry(Keys.ConfirmSendVoice, ConfirmSendingConfig::getVoiceEnabled, ConfirmSendingConfig::setVoiceEnabled),
            new ActionEntry(Keys.ConfirmSendRoundVideo, ConfirmSendingConfig::getRoundVideoEnabled, ConfirmSendingConfig::setRoundVideoEnabled),
            new ActionEntry(Keys.ConfirmSendCall, ConfirmSendingConfig::getCallEnabled, ConfirmSendingConfig::setCallEnabled),
            new ActionEntry(Keys.ConfirmSendPaidReaction, ConfirmSendingConfig::getPaidReactionEnabled, ConfirmSendingConfig::setPaidReactionEnabled),
    };

    private ConfirmSendingSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ConfirmBeforeSending), 0.82f, 580);
            LinearLayout content = sheet.content;

            // 1. Master Toggle Card
            LinearLayout toggleCard = UiSheetComponents.createCard(activity, p);

            // 2. Per-Action Toggles Card
            LinearLayout actionsCard = UiSheetComponents.createCard(activity, p);
            actionsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ConfirmSendTypes),
                    Color.rgb(52, 199, 89), UiVectorIcons.ICON_MESSAGES));

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable updateDimming = () -> {
                ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                actionsCard.setAlpha(cfg.enabled ? 1.0f : 0.55f);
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
                    Translator.get(Keys.ConfirmBeforeSending), null,
                    ConfirmSendingConfig::isEnabled, ConfirmSendingConfig::setEnabled, refreshAll, false);
            UiSheetComponents.addCardHint(activity, p, rtl, toggleCard,
                    Translator.get(Keys.ConfirmBeforeSendingHint));

            content.addView(toggleCard, UiSheetComponents.matchWrap());

            for (ActionEntry entry : ACTION_ENTRIES) {
                UiSheetComponents.addToggleRow(activity, p, null, rtl, actionsCard,
                        Translator.get(entry.key), null,
                        entry.getter::get, v -> { if (v) ensureMasterEnabled.run(); entry.setter.set(v); }, refreshAll, true);
            }

            content.addView(actionsCard, UiSheetComponents.topMarginLp(activity, 12));

            updateDimming.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
