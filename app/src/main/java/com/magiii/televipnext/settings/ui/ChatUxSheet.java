package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.features.chats.ChatUxConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

/**
 * Bottom sheet for Chat &amp; Composer UX enhancements (Mention by ID, Normal Paste,
 * Hide Keyboard on Scroll, Disable Pull to Next Topic, Hide Share/Reactions, My Messages, Fake Typing).
 */
final class ChatUxSheet {

    private ChatUxSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxPack), 0.88f, 640);
            LinearLayout content = sheet.content;

            final ChatUxConfig.State state = ChatUxConfig.loadCopy();

            LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
            LinearLayout composerCard = UiSheetComponents.createCard(activity, p);
            LinearLayout chatUiCard = UiSheetComponents.createCard(activity, p);

            Runnable persist = () -> {
                ChatUxConfig.save(state);
                float alpha = state.enabled ? 1.0f : 0.55f;
                composerCard.setAlpha(alpha);
                chatUiCard.setAlpha(alpha);
                if (onChanged != null) onChanged.run();
            };

            UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, masterCard,
                    Translator.get(Keys.ChatUxPack), null,
                    () -> state.enabled, v -> state.enabled = v, persist, false);
            UiSheetComponents.addCardHint(activity, p, rtl, masterCard,
                    Translator.get(Keys.ChatUxPackHint));
            content.addView(masterCard, UiSheetComponents.matchWrap());

            composerCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxComposerSection),
                    Color.rgb(14, 165, 233), UiDesign.ICON_TELEGRAM));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxMentionById), Translator.get(Keys.ChatUxMentionByIdDesc),
                    () -> state.mentionById, v -> state.mentionById = v, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxNormalPaste), Translator.get(Keys.ChatUxNormalPasteDesc),
                    () -> state.useNormalPaste, v -> state.useNormalPaste = v, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxHideKeyboardScroll), Translator.get(Keys.ChatUxHideKeyboardScrollDesc),
                    () -> state.hideKeyboardOnScroll, v -> state.hideKeyboardOnScroll = v, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxDisableNextTopic), Translator.get(Keys.ChatUxDisableNextTopicDesc),
                    () -> state.disablePullToNextTopic, v -> state.disablePullToNextTopic = v, persist, true);
            content.addView(composerCard, UiSheetComponents.topMarginLp(activity, 12));

            chatUiCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxDeclutterSection),
                    Color.rgb(139, 107, 255), UiDesign.ICON_MESSAGES));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, chatUiCard,
                    Translator.get(Keys.ChatUxHideChannelShare), Translator.get(Keys.ChatUxHideChannelShareDesc),
                    () -> state.hideChannelShareButton, v -> state.hideChannelShareButton = v, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, chatUiCard,
                    Translator.get(Keys.ChatUxHideReactions), Translator.get(Keys.ChatUxHideReactionsDesc),
                    () -> state.hideReactionsUnderMessages, v -> state.hideReactionsUnderMessages = v, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, chatUiCard,
                    Translator.get(Keys.ChatUxMyMessages), Translator.get(Keys.ChatUxMyMessagesDesc),
                    () -> state.showMyMessagesMenu, v -> state.showMyMessagesMenu = v, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, chatUiCard,
                    Translator.get(Keys.ChatUxFakeTyping), Translator.get(Keys.ChatUxFakeTypingDesc),
                    () -> state.enableFakeTypingMenu, v -> state.enableFakeTypingMenu = v, persist, true);
            content.addView(chatUiCard, UiSheetComponents.topMarginLp(activity, 12));

            float alpha = state.enabled ? 1.0f : 0.55f;
            composerCard.setAlpha(alpha);
            chatUiCard.setAlpha(alpha);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
