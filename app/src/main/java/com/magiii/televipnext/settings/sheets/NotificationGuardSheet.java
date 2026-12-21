package com.magiii.televipnext.settings.sheets;

import android.content.Context;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.chats.automation.NotificationGuardConfig;

/**
 * Declarative bottom sheet for Smart Notification Controls (Silence Non-Contacts and Ignore
 * Mentions in Muted Chats).
 */
public final class NotificationGuardSheet {

    private static final UiSheetSchema<NotificationGuardConfig.State> SCHEMA = UiSheetSchema
            .<NotificationGuardConfig.State>row(Keys.NotificationGuard, UiSheetSpec.TAB_PRIVACY, Keys.NotificationsMuteSettings)
            .keywords("notification silence non contacts muted mention reply quiet")
            .sheetHeight(0.82f, 580)
            .state(NotificationGuardConfig::loadCopy, NotificationGuardConfig::save)
            .inlineMasterCard(Keys.NotificationGuardHint, s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.NotificationGuardRulesSection, 0xFF5A91FF, UiVectorIcons.ICON_MESSAGES, true, c -> c
                    .toggle("SilenceNonContacts", Keys.NotificationGuardSilenceNonContacts, Keys.NotificationGuardSilenceNonContactsDesc,
                            s -> s.silenceNonContacts, (s, v) -> s.silenceNonContacts = v)
                    .toggle("IgnoreMutedMentions", Keys.NotificationGuardIgnoreMutedMentions, Keys.NotificationGuardIgnoreMutedMentionsDesc,
                            s -> s.ignoreMentionsInMuted, (s, v) -> s.ignoreMentionsInMuted = v))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private NotificationGuardSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
    }
}
