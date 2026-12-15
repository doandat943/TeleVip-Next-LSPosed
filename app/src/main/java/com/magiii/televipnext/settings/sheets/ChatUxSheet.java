package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.chats.ChatUxConfig;

/**
 * Bottom sheet for Composer &amp; Sending UX enhancements:
 * Mention by ID, Plain-Text Paste, RTL/LTR Text Direction Menu,
 * Default Hide Sender Forward, Crop &amp; Caption Guard, and Hide Keyboard on Scroll.
 */
public final class ChatUxSheet {

    private ChatUxSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxPack), 0.88f, 620);
            LinearLayout content = sheet.content;

            final ChatUxConfig.State state = ChatUxConfig.loadCopy();

            LinearLayout composerCard = UiSheetComponents.createCard(activity, p);
            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persist = () -> {
                ChatUxConfig.save(state);
                composerCard.setAlpha(state.enabled ? 1.0f : 0.55f);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = UiSheetComponents.addPinnedMasterCard(
                    activity, sheet, p, mediumTf, rtl,
                    Translator.get(Keys.ChatUxPack), null,
                    () -> state.enabled, v -> state.enabled = v, persist);

            composerCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxComposerSection),
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_TELEGRAM));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxMentionById), Translator.get(Keys.ChatUxMentionByIdDesc),
                    () -> state.mentionById, v -> { if (v) ensureMasterEnabled.run(); state.mentionById = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxNormalPaste), Translator.get(Keys.ChatUxNormalPasteDesc),
                    () -> state.useNormalPaste, v -> { if (v) ensureMasterEnabled.run(); state.useNormalPaste = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxTextDirectionMenu), Translator.get(Keys.ChatUxTextDirectionMenuDesc),
                    () -> state.composerTextDirectionMenu, v -> { if (v) ensureMasterEnabled.run(); state.composerTextDirectionMenu = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxDefaultHideSenderForward), Translator.get(Keys.ChatUxDefaultHideSenderForwardDesc),
                    () -> state.defaultHideSenderForward, v -> { if (v) ensureMasterEnabled.run(); state.defaultHideSenderForward = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxCropCaptionGuard), Translator.get(Keys.ChatUxCropCaptionGuardDesc),
                    () -> state.guardPhotoCropAndCaptions, v -> { if (v) ensureMasterEnabled.run(); state.guardPhotoCropAndCaptions = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxHideKeyboardScroll), Translator.get(Keys.ChatUxHideKeyboardScrollDesc),
                    () -> state.hideKeyboardOnScroll, v -> { if (v) ensureMasterEnabled.run(); state.hideKeyboardOnScroll = v; }, persist, true);
            content.addView(composerCard, UiSheetComponents.matchWrap());

            composerCard.setAlpha(state.enabled ? 1.0f : 0.55f);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
