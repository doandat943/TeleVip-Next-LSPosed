package com.magiii.televipnext.settings.sheets;

import android.content.Context;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.chats.ChatComposerConfig;

/**
 * Declarative bottom sheet for Composer &amp; Sending UX enhancements:
 * Mention by ID, Plain-Text Paste, RTL/LTR Text Direction Menu, Crop &amp; Caption Guard,
 * Hide Keyboard on Scroll, Forwarded GIF Guard, Auto-Merge Consecutive Messages,
 * Character Counter, Mention Auto-Separator, and Drop Screenshot Caption.
 */
public final class ChatComposerSheet {

    private static final UiSheetSchema<ChatComposerConfig.State> SCHEMA = UiSheetSchema
            .<ChatComposerConfig.State>row(Keys.ChatComposer, UiSheetSpec.TAB_CHATS, Keys.SendingInteractionSettings)
            .keywords("chat composer mention id plain paste rtl ltr text direction crop caption keyboard scroll gif forward save recent merge consecutive counter char separator comma colon screenshot")
            .sheetHeight(0.90f, 700)
            .state(ChatComposerConfig::loadCopy, ChatComposerConfig::save)
            .pinnedMaster(s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.ChatComposerSection, 0xFF0EA5E9, UiVectorIcons.ICON_TELEGRAM, c -> c
                    .toggle("MentionById", Keys.ChatComposerMentionById, Keys.ChatComposerMentionByIdDesc,
                            s -> s.mentionById, (s, v) -> s.mentionById = v)
                    .chips("MentionSeparator", Keys.ChatComposerMentionSeparator, Keys.ChatComposerMentionSeparatorDesc,
                            () -> new String[]{
                                    Translator.get(Keys.ChatComposerMentionSepOff),
                                    Translator.get(Keys.ChatComposerMentionSepComma),
                                    Translator.get(Keys.ChatComposerMentionSepColon)
                            },
                            s -> ChatComposerConfig.normalizeMentionSeparatorMode(s.mentionSeparatorMode),
                            (s, idx) -> s.mentionSeparatorMode = ChatComposerConfig.normalizeMentionSeparatorMode(idx),
                            true)
                    .toggle("CharCounter", Keys.ChatComposerShowCharCounter, Keys.ChatComposerShowCharCounterDesc,
                            s -> s.showCharCounter, (s, v) -> s.showCharCounter = v)
                    .toggle("AutoMerge", Keys.ChatComposerAutoMerge, Keys.ChatComposerAutoMergeDesc,
                            s -> s.autoMergeMessages, (s, v) -> s.autoMergeMessages = v)
                    .intPresets("AutoMergeWindow", Keys.ChatComposerAutoMergeWindow, Keys.ChatComposerAutoMergeWindowDesc,
                            ChatComposerConfig.AUTO_MERGE_WINDOW_PRESETS, 1,
                            sec -> sec + "s",
                            s -> s.autoMergeWindowSec, (s, v) -> s.autoMergeWindowSec = v)
                    .toggle("DropScreenshotCaption", Keys.ChatComposerDropScreenshotCaption, Keys.ChatComposerDropScreenshotCaptionDesc,
                            s -> s.dropScreenshotCaption, (s, v) -> s.dropScreenshotCaption = v)
                    .toggle("NormalPaste", Keys.ChatComposerNormalPaste, Keys.ChatComposerNormalPasteDesc,
                            s -> s.useNormalPaste, (s, v) -> s.useNormalPaste = v)
                    .toggle("TextDirectionMenu", Keys.ChatComposerTextDirectionMenu, Keys.ChatComposerTextDirectionMenuDesc,
                            s -> s.composerTextDirectionMenu, (s, v) -> s.composerTextDirectionMenu = v)
                    .toggle("CropCaptionGuard", Keys.ChatComposerCropCaptionGuard, Keys.ChatComposerCropCaptionGuardDesc,
                            s -> s.guardPhotoCropAndCaptions, (s, v) -> s.guardPhotoCropAndCaptions = v)
                    .toggle("HideKeyboardScroll", Keys.ChatComposerHideKeyboardScroll, Keys.ChatComposerHideKeyboardScrollDesc,
                            s -> s.hideKeyboardOnScroll, (s, v) -> s.hideKeyboardOnScroll = v)
                    .toggle("SkipForwardedGifSave", Keys.ChatComposerSkipForwardedGifSave, Keys.ChatComposerSkipForwardedGifSaveDesc,
                            s -> s.skipForwardedGifSave, (s, v) -> s.skipForwardedGifSave = v))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private ChatComposerSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
    }
}
