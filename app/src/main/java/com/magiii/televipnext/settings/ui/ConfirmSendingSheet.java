package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.messages.ConfirmSendingConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

/**
 * Bottom sheet for toggling Confirm Before Sending overall
 * and choosing which outgoing actions require confirmation.
 */
final class ConfirmSendingSheet {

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
    };

    private ConfirmSendingSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ConfirmBeforeSending), 0.82f, 580);
            LinearLayout content = sheet.content;

            // 1. Master Toggle Card
            LinearLayout toggleCard = new LinearLayout(activity);
            toggleCard.setOrientation(LinearLayout.VERTICAL);
            toggleCard.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(activity, p.cardRadiusDp)));
            toggleCard.setClipToOutline(true);

            // 2. Per-Action Toggles Card
            LinearLayout actionsCard = new LinearLayout(activity);
            actionsCard.setOrientation(LinearLayout.VERTICAL);
            actionsCard.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(activity, p.cardRadiusDp)));
            actionsCard.setClipToOutline(true);
            actionsCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ConfirmSendTypes),
                    Color.rgb(52, 199, 89), UiDesign.ICON_MESSAGES));

            Runnable refreshAll = () -> {
                ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                actionsCard.setAlpha(cfg.enabled ? 1.0f : 0.55f);
                if (onChanged != null) onChanged.run();
            };

            addToggleRow(activity, p, rtl, toggleCard, Keys.ConfirmBeforeSending,
                    ConfirmSendingConfig::isEnabled, ConfirmSendingConfig::setEnabled, refreshAll, false);

            TextView hintTv = new TextView(activity);
            hintTv.setText(Translator.get(Keys.ConfirmBeforeSendingHint));
            hintTv.setTextColor(p.textSecondary);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            hintTv.setLineSpacing(CreditsSheet.dp(activity, 2f), 1.0f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hintLp.setMargins(CreditsSheet.dp(activity, 16), 0, CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));
            toggleCard.addView(hintTv, hintLp);

            content.addView(toggleCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            for (ActionEntry entry : ACTION_ENTRIES) {
                addToggleRow(activity, p, rtl, actionsCard, entry.key,
                        entry.getter, entry.setter, refreshAll, true);
            }

            LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            actionsLp.topMargin = CreditsSheet.dp(activity, 12);
            content.addView(actionsCard, actionsLp);

            refreshAll.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void addToggleRow(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            LinearLayout card,
            String titleKey,
            BoolGetter getter,
            BoolSetter setter,
            Runnable onUpdate,
            boolean withDivider) {
        if (withDivider) {
            card.addView(CreditsSheet.createDivider(activity, p));
        }
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 11),
                CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 11));
        row.setMinimumHeight(CreditsSheet.dp(activity, 48));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(titleKey));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, getter.get(), p);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                CreditsSheet.dp(activity, 48), CreditsSheet.dp(activity, 28));
        if (rtl) {
            swLp.rightMargin = CreditsSheet.dp(activity, 14);
            row.addView(sw, swLp);
            row.addView(titleTv, textLp);
        } else {
            textLp.rightMargin = CreditsSheet.dp(activity, 14);
            row.addView(titleTv, textLp);
            row.addView(sw, swLp);
        }

        row.setOnClickListener(v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            setter.set(next);
            onUpdate.run();
        });
        card.addView(row);
    }
}
