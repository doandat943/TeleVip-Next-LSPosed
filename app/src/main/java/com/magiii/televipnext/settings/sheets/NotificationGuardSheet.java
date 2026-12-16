package com.magiii.televipnext.settings.sheets;

import android.content.Context;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.chats.automation.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.automation.NotificationGuardHooks;

/**
 * Declarative bottom sheet for Smart Notification Controls (Silence Non-Contacts, Ignore Mentions
 * in Muted Chats, and Quick Do Not Disturb).
 */
public final class NotificationGuardSheet {

    private static final UiSheetSchema<NotificationGuardConfig.State> SCHEMA = UiSheetSchema
            .<NotificationGuardConfig.State>row(Keys.NotificationGuard, UiSheetSpec.TAB_PRIVACY, Keys.NotificationsMuteSettings)
            .keywords("notification silence non contacts muted mention reply dnd do not disturb quiet")
            .sheetHeight(0.82f, 580)
            .state(NotificationGuardConfig::loadCopy, NotificationGuardConfig::save)
            .inlineMasterCard(Keys.NotificationGuardHint, s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.NotificationGuardRulesSection, 0xFF5A91FF, UiVectorIcons.ICON_MESSAGES, true, c -> c
                    .toggle("SilenceNonContacts", Keys.NotificationGuardSilenceNonContacts, Keys.NotificationGuardSilenceNonContactsDesc,
                            s -> s.silenceNonContacts, (s, v) -> s.silenceNonContacts = v)
                    .toggle("IgnoreMutedMentions", Keys.NotificationGuardIgnoreMutedMentions, Keys.NotificationGuardIgnoreMutedMentionsDesc,
                            s -> s.ignoreMentionsInMuted, (s, v) -> s.ignoreMentionsInMuted = v))
            .card(Keys.NotificationGuardDndSection, 0xFFEB6E5A, UiVectorIcons.ICON_VAULT, false, c -> c
                    .independentToggle("DndNow", Keys.NotificationGuardDndNow, Keys.NotificationGuardDndNowDesc,
                            NotificationGuardConfig::isDndActive,
                            v -> {
                                NotificationGuardConfig.setDndActive(v);
                                if (v) NotificationGuardHooks.init();
                            }))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private NotificationGuardSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
    }
}
