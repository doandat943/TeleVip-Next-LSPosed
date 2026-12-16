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
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.chats.ChatComposerConfig;

/**
 * Bottom sheet for Composer &amp; Sending UX enhancements:
 * Mention by ID, Plain-Text Paste, RTL/LTR Text Direction Menu,
 * Default Hide Sender Forward, Crop &amp; Caption Guard, and Hide Keyboard on Scroll.
 */
public final class ChatComposerSheet {

    private static final UiOptionSpec OPT_MENTION_BY_ID = UiOptionSpec.of(
            "MentionById", Keys.ChatComposerMentionById, Keys.ChatComposerMentionByIdDesc);
    private static final UiOptionSpec OPT_NORMAL_PASTE = UiOptionSpec.of(
            "NormalPaste", Keys.ChatComposerNormalPaste, Keys.ChatComposerNormalPasteDesc);
    private static final UiOptionSpec OPT_TEXT_DIRECTION_MENU = UiOptionSpec.of(
            "TextDirectionMenu", Keys.ChatComposerTextDirectionMenu, Keys.ChatComposerTextDirectionMenuDesc);
    private static final UiOptionSpec OPT_DEFAULT_HIDE_SENDER_FORWARD = UiOptionSpec.of(
            "DefaultHideSenderForward", Keys.ChatComposerDefaultHideSenderForward, Keys.ChatComposerDefaultHideSenderForwardDesc);
    private static final UiOptionSpec OPT_CROP_CAPTION_GUARD = UiOptionSpec.of(
            "CropCaptionGuard", Keys.ChatComposerCropCaptionGuard, Keys.ChatComposerCropCaptionGuardDesc);
    private static final UiOptionSpec OPT_HIDE_KEYBOARD_SCROLL = UiOptionSpec.of(
            "HideKeyboardScroll", Keys.ChatComposerHideKeyboardScroll, Keys.ChatComposerHideKeyboardScrollDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.ChatComposer, UiSheetSpec.TAB_CHATS, Keys.SendingInteractionSettings)
            .keywords("chat composer mention id plain paste rtl ltr text direction forward strip sender crop caption keyboard scroll")
            .options(
                    OPT_MENTION_BY_ID,
                    OPT_NORMAL_PASTE,
                    OPT_TEXT_DIRECTION_MENU,
                    OPT_DEFAULT_HIDE_SENDER_FORWARD,
                    OPT_CROP_CAPTION_GUARD,
                    OPT_HIDE_KEYBOARD_SCROLL)
            .build();

    private ChatComposerSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ChatComposer), 0.88f, 620);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            LinearLayout content = sheet.content;

            final ChatComposerConfig.State state = ChatComposerConfig.loadCopy();

            LinearLayout composerCard = ui.card();
            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persist = () -> {
                ChatComposerConfig.save(state);
                ui.applyEnabledAlpha(state.enabled, composerCard);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = ui.master(
                    Keys.ChatComposer, null,
                    () -> state.enabled, v -> state.enabled = v, persist);

            ui.sectionHeader(composerCard, Keys.ChatComposerSection,
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_TELEGRAM);
            ui.toggle(composerCard, OPT_MENTION_BY_ID,
                    () -> state.mentionById, v -> { if (v) ensureMasterEnabled.run(); state.mentionById = v; }, persist);
            ui.toggle(composerCard, OPT_NORMAL_PASTE,
                    () -> state.useNormalPaste, v -> { if (v) ensureMasterEnabled.run(); state.useNormalPaste = v; }, persist);
            ui.toggle(composerCard, OPT_TEXT_DIRECTION_MENU,
                    () -> state.composerTextDirectionMenu, v -> { if (v) ensureMasterEnabled.run(); state.composerTextDirectionMenu = v; }, persist);
            ui.toggle(composerCard, OPT_DEFAULT_HIDE_SENDER_FORWARD,
                    () -> state.defaultHideSenderForward, v -> { if (v) ensureMasterEnabled.run(); state.defaultHideSenderForward = v; }, persist);
            ui.toggle(composerCard, OPT_CROP_CAPTION_GUARD,
                    () -> state.guardPhotoCropAndCaptions, v -> { if (v) ensureMasterEnabled.run(); state.guardPhotoCropAndCaptions = v; }, persist);
            ui.toggle(composerCard, OPT_HIDE_KEYBOARD_SCROLL,
                    () -> state.hideKeyboardOnScroll, v -> { if (v) ensureMasterEnabled.run(); state.hideKeyboardOnScroll = v; }, persist);
            content.addView(composerCard, UiSheetComponents.matchWrap());

            ui.applyEnabledAlpha(state.enabled, composerCard);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
