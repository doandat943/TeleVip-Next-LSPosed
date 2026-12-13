package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.features.chats.automation.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.automation.NotificationGuardHooks;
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
 * Bottom sheet for Smart Notification Controls (Silence Non-Contacts, Ignore Mentions in Muted Chats,
 * and Quick Do Not Disturb).
 */
public final class NotificationGuardSheet {

    private NotificationGuardSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.NotificationGuard), 0.82f, 580);
            LinearLayout content = sheet.content;

            final NotificationGuardConfig.State state = NotificationGuardConfig.loadCopy();

            LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
            LinearLayout optionsCard = UiSheetComponents.createCard(activity, p);
            LinearLayout dndCard = UiSheetComponents.createCard(activity, p);

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persistAndRefresh = () -> {
                NotificationGuardConfig.save(state);
                optionsCard.setAlpha(state.enabled ? 1.0f : 0.55f);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, masterCard,
                    Translator.get(Keys.NotificationGuard), null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh, false);
            UiSheetComponents.addCardHint(activity, p, rtl, masterCard,
                    Translator.get(Keys.NotificationGuardHint));
            content.addView(masterCard, UiSheetComponents.matchWrap());

            optionsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.NotificationGuardRulesSection),
                    Color.rgb(90, 145, 255), UiVectorIcons.ICON_MESSAGES));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.NotificationGuardSilenceNonContacts),
                    Translator.get(Keys.NotificationGuardSilenceNonContactsDesc),
                    () -> state.silenceNonContacts, v -> { if (v) ensureMasterEnabled.run(); state.silenceNonContacts = v; },
                    persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.NotificationGuardIgnoreMutedMentions),
                    Translator.get(Keys.NotificationGuardIgnoreMutedMentionsDesc),
                    () -> state.ignoreMentionsInMuted, v -> { if (v) ensureMasterEnabled.run(); state.ignoreMentionsInMuted = v; },
                    persistAndRefresh, true);
            content.addView(optionsCard, UiSheetComponents.topMarginLp(activity, 12));

            // Quick session-only Do Not Disturb toggle right inside the sheet too!
            dndCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.NotificationGuardDndSection),
                    Color.rgb(235, 110, 90), UiVectorIcons.ICON_VAULT));
            UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, dndCard,
                    Translator.get(Keys.NotificationGuardDndNow),
                    Translator.get(Keys.NotificationGuardDndNowDesc),
                    NotificationGuardConfig::isDndActive,
                    v -> {
                        NotificationGuardConfig.setDndActive(v);
                        if (v) NotificationGuardHooks.init();
                        if (onChanged != null) onChanged.run();
                    },
                    null, true);
            content.addView(dndCard, UiSheetComponents.topMarginLp(activity, 12));

            optionsCard.setAlpha(state.enabled ? 1.0f : 0.55f);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
