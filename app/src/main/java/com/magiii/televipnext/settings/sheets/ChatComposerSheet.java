package com.magiii.televipnext.settings.sheets;

import android.content.Context;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.chats.ChatComposerConfig;

/**
 * Declarative bottom sheet for Composer &amp; Sending UX enhancements:
 * Mention by ID, Plain-Text Paste, RTL/LTR Text Direction Menu,
 * Default Hide Sender Forward, Crop &amp; Caption Guard, and Hide Keyboard on Scroll.
 */
public final class ChatComposerSheet {

    private static final UiSheetSchema<ChatComposerConfig.State> SCHEMA = UiSheetSchema
            .<ChatComposerConfig.State>row(Keys.ChatComposer, UiSheetSpec.TAB_CHATS, Keys.SendingInteractionSettings)
            .keywords("chat composer mention id plain paste rtl ltr text direction forward strip sender crop caption keyboard scroll")
            .sheetHeight(0.88f, 620)
            .state(ChatComposerConfig::loadCopy, ChatComposerConfig::save)
            .pinnedMaster(s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.ChatComposerSection, 0xFF0EA5E9, UiVectorIcons.ICON_TELEGRAM, c -> c
                    .toggle("MentionById", Keys.ChatComposerMentionById, Keys.ChatComposerMentionByIdDesc,
                            s -> s.mentionById, (s, v) -> s.mentionById = v)
                    .toggle("NormalPaste", Keys.ChatComposerNormalPaste, Keys.ChatComposerNormalPasteDesc,
                            s -> s.useNormalPaste, (s, v) -> s.useNormalPaste = v)
                    .toggle("TextDirectionMenu", Keys.ChatComposerTextDirectionMenu, Keys.ChatComposerTextDirectionMenuDesc,
                            s -> s.composerTextDirectionMenu, (s, v) -> s.composerTextDirectionMenu = v)
                    .toggle("DefaultHideSenderForward", Keys.ChatComposerDefaultHideSenderForward, Keys.ChatComposerDefaultHideSenderForwardDesc,
                            s -> s.defaultHideSenderForward, (s, v) -> s.defaultHideSenderForward = v)
                    .toggle("CropCaptionGuard", Keys.ChatComposerCropCaptionGuard, Keys.ChatComposerCropCaptionGuardDesc,
                            s -> s.guardPhotoCropAndCaptions, (s, v) -> s.guardPhotoCropAndCaptions = v)
                    .toggle("HideKeyboardScroll", Keys.ChatComposerHideKeyboardScroll, Keys.ChatComposerHideKeyboardScrollDesc,
                            s -> s.hideKeyboardOnScroll, (s, v) -> s.hideKeyboardOnScroll = v))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private ChatComposerSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
    }
}
