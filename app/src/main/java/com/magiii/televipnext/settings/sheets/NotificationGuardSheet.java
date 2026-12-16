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
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for Smart Notification Controls (Silence Non-Contacts, Ignore Mentions in Muted Chats,
 * and Quick Do Not Disturb).
 */
public final class NotificationGuardSheet {

    private static final UiOptionSpec OPT_SILENCE_NON_CONTACTS =
            UiOptionSpec.of("SilenceNonContacts", Keys.NotificationGuardSilenceNonContacts, Keys.NotificationGuardSilenceNonContactsDesc);
    private static final UiOptionSpec OPT_IGNORE_MUTED_MENTIONS =
            UiOptionSpec.of("IgnoreMutedMentions", Keys.NotificationGuardIgnoreMutedMentions, Keys.NotificationGuardIgnoreMutedMentionsDesc);
    private static final UiOptionSpec OPT_DND_NOW =
            UiOptionSpec.of("DndNow", Keys.NotificationGuardDndNow, Keys.NotificationGuardDndNowDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
            Keys.NotificationGuard, UiSheetSpec.TAB_PRIVACY, Keys.NotificationsMuteSettings)
            .keywords("notification silence non contacts muted mention reply dnd do not disturb quiet")
            .options(
                    OPT_SILENCE_NON_CONTACTS,
                    OPT_IGNORE_MUTED_MENTIONS,
                    OPT_DND_NOW)
            .build();

    private NotificationGuardSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.NotificationGuard), 0.82f, 580);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            LinearLayout content = sheet.content;

            final NotificationGuardConfig.State state = NotificationGuardConfig.loadCopy();

            LinearLayout masterCard = ui.card();
            LinearLayout optionsCard = ui.card();
            LinearLayout dndCard = ui.card();

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persistAndRefresh = () -> {
                NotificationGuardConfig.save(state);
                ui.applyEnabledAlpha(state.enabled, optionsCard);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = UiSheetComponents.addToggleRow(activity, p, mediumTf, ui.rtl, masterCard,
                    Translator.get(Keys.NotificationGuard), null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh, false);
            ui.bindMaster(masterSwRef[0]);
            ui.hint(masterCard, Keys.NotificationGuardHint);
            content.addView(masterCard, UiSheetComponents.matchWrap());

            ui.sectionHeader(optionsCard, Keys.NotificationGuardRulesSection,
                    Color.rgb(90, 145, 255), UiVectorIcons.ICON_MESSAGES);
            ui.toggle(optionsCard,
                    OPT_SILENCE_NON_CONTACTS,
                    () -> state.silenceNonContacts, v -> { if (v) ensureMasterEnabled.run(); state.silenceNonContacts = v; },
                    persistAndRefresh);
            ui.toggle(optionsCard,
                    OPT_IGNORE_MUTED_MENTIONS,
                    () -> state.ignoreMentionsInMuted, v -> { if (v) ensureMasterEnabled.run(); state.ignoreMentionsInMuted = v; },
                    persistAndRefresh);
            content.addView(optionsCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.sectionHeader(dndCard, Keys.NotificationGuardDndSection,
                    Color.rgb(235, 110, 90), UiVectorIcons.ICON_VAULT);
            ui.toggle(dndCard,
                    OPT_DND_NOW,
                    NotificationGuardConfig::isDndActive,
                    v -> {
                        NotificationGuardConfig.setDndActive(v);
                        if (v) NotificationGuardHooks.init();
                        if (onChanged != null) onChanged.run();
                    },
                    null);
            content.addView(dndCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.applyEnabledAlpha(state.enabled, optionsCard);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
