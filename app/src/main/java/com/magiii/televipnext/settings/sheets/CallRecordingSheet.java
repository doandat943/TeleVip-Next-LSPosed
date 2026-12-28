package com.magiii.televipnext.settings.sheets;

import android.content.Context;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.connections.callrecord.CallAudioEncoder;
import com.magiii.televipnext.features.connections.callrecord.CallRecordConfig;
import com.magiii.televipnext.features.connections.callrecord.CallRecordingStorage;

/**
 * Declarative bottom sheet for VoIP &amp; Group Call Recording (auto-record trigger, format/mix,
 * and controls).
 */
public final class CallRecordingSheet {

    private static final UiSheetSchema<CallRecordConfig.State> SCHEMA = UiSheetSchema
            .<CallRecordConfig.State>row(Keys.CallRecording, UiSheetSpec.TAB_TOOLS, Keys.CallsSettings)
            .keywords("call record recorder voice voip group m4a aac opus ogg stereo mono split audio mic saved messages cloud folder path")
            .sheetHeight(0.88f, 640)
            .state(CallRecordConfig::loadCopy, CallRecordConfig::save)
            .pinnedMaster(s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.CallRecordAutoSection, 0xFF0EA5E9, UiVectorIcons.ICON_CONNECTIONS, c -> c
                    .chipGrid("AutoMode", Keys.CallRecordAutoMode, null,
                            () -> new String[]{
                                    Translator.get(Keys.CallRecordAutoOff),
                                    Translator.get(Keys.CallRecordAutoAll),
                                    Translator.get(Keys.CallRecordAutoPrivate),
                                    Translator.get(Keys.CallRecordAutoGroup)
                            },
                            new int[]{2, 2},
                            s -> CallRecordConfig.sanitizeAutoMode(s.autoRecordMode),
                            (s, idx) -> s.autoRecordMode = CallRecordConfig.sanitizeAutoMode(idx),
                            false))
            .card(Keys.CallRecordAudioSection, 0xFFFF4D7E, UiVectorIcons.ICON_MEDIA, c -> c
                    .chips("Format", Keys.CallRecordFormat, null,
                            () -> CallAudioEncoder.isOpusSupported()
                                    ? null
                                    : Translator.get(Keys.CallRecordFormatOpusRequiresAndroid10),
                            () -> new String[]{
                                    Translator.get(Keys.CallRecordFormatM4a),
                                    Translator.get(Keys.CallRecordFormatOpus)
                            },
                            s -> {
                                int fmt = CallRecordConfig.sanitizeFormat(s.format);
                                return (fmt == CallRecordConfig.FORMAT_OPUS && !CallAudioEncoder.isOpusSupported())
                                        ? CallRecordConfig.FORMAT_M4A
                                        : fmt;
                            },
                            (s, idx) -> {
                                int fmt = CallRecordConfig.sanitizeFormat(idx);
                                if (fmt == CallRecordConfig.FORMAT_OPUS && !CallAudioEncoder.isOpusSupported()) {
                                    return;
                                }
                                s.format = fmt;
                            },
                            idx -> idx != CallRecordConfig.FORMAT_OPUS || CallAudioEncoder.isOpusSupported(),
                            false)
                    .chips("Mix", Keys.CallRecordMix, null,
                            () -> new String[]{
                                    Translator.get(Keys.CallRecordMixMono),
                                    Translator.get(Keys.CallRecordMixStereo)
                            },
                            s -> CallRecordConfig.sanitizeMixMode(s.mixMode),
                            (s, idx) -> s.mixMode = CallRecordConfig.sanitizeMixMode(idx),
                            true))
            .card(Keys.CallRecordControlsSection, 0xFF34C759, UiVectorIcons.ICON_UI, c -> c
                    .toggle("InCallBtn", Keys.CallRecordInCallBtn, Keys.CallRecordInCallBtnDesc,
                            s -> s.showInCallButton, (s, v) -> s.showInCallButton = v)
                    .toggle("RespectMute", Keys.CallRecordRespectMute, Keys.CallRecordRespectMuteDesc,
                            s -> s.respectMicMute, (s, v) -> s.respectMicMute = v)
                    .toggle("ShowSavedToast", Keys.CallRecordShowSavedToast, Keys.CallRecordShowSavedToastDesc,
                            s -> s.showSavedToast, (s, v) -> s.showSavedToast = v)
                    .toggle("SaveToSavedMessages", Keys.CallRecordSaveToSavedMessages, Keys.CallRecordSaveToSavedMessagesDesc,
                            s -> s.saveToSavedMessages, (s, v) -> s.saveToSavedMessages = v)
                    .dynamicHint(() -> Translator.get(
                            Keys.CallRecordSaveFolderHint, CallRecordingStorage.getDisplaySavePath())))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private CallRecordingSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
    }
}
