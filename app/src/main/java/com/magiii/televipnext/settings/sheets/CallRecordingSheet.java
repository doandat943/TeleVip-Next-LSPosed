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
import com.magiii.televipnext.features.connections.callrecord.CallRecordConfig;
import com.magiii.televipnext.features.connections.callrecord.CallRecordingStorage;

/**
 * Bottom sheet for VoIP &amp; Group Call Recording (auto-record trigger, format/mix, and controls).
 */
public final class CallRecordingSheet {

    private static final UiOptionSpec OPT_AUTO_MODE =
            UiOptionSpec.of("AutoMode", Keys.CallRecordAutoMode);
    private static final UiOptionSpec OPT_FORMAT =
            UiOptionSpec.of("Format", Keys.CallRecordFormat);
    private static final UiOptionSpec OPT_MIX =
            UiOptionSpec.of("Mix", Keys.CallRecordMix);
    private static final UiOptionSpec OPT_IN_CALL_BTN =
            UiOptionSpec.of("InCallBtn", Keys.CallRecordInCallBtn, Keys.CallRecordInCallBtnDesc);
    private static final UiOptionSpec OPT_RESPECT_MUTE =
            UiOptionSpec.of("RespectMute", Keys.CallRecordRespectMute, Keys.CallRecordRespectMuteDesc);
    private static final UiOptionSpec OPT_SHOW_SAVED_TOAST =
            UiOptionSpec.of("ShowSavedToast", Keys.CallRecordShowSavedToast, Keys.CallRecordShowSavedToastDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.CallRecording, UiSheetSpec.TAB_TOOLS, Keys.CallsSettings)
            .keywords("call record recorder voice voip group m4a aac opus ogg stereo mono split audio mic")
            .options(
                    OPT_AUTO_MODE,
                    OPT_FORMAT,
                    OPT_MIX,
                    OPT_IN_CALL_BTN,
                    OPT_RESPECT_MUTE,
                    OPT_SHOW_SAVED_TOAST)
            .build();

    private CallRecordingSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.CallRecording), 0.88f, 640);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            LinearLayout content = sheet.content;

            final CallRecordConfig.State state = CallRecordConfig.loadCopy();

            LinearLayout autoCard = ui.card();
            LinearLayout audioCard = ui.card();
            LinearLayout controlsCard = ui.card();

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persist = () -> {
                CallRecordConfig.save(state);
                ui.applyEnabledAlpha(state.enabled, autoCard, audioCard, controlsCard);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = ui.master(
                    Keys.CallRecording, null,
                    () -> state.enabled, v -> state.enabled = v, persist);

            ui.sectionHeader(autoCard, Keys.CallRecordAutoSection,
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_CONNECTIONS);
            String[] autoLabels = {
                    Translator.get(Keys.CallRecordAutoOff),
                    Translator.get(Keys.CallRecordAutoAll),
                    Translator.get(Keys.CallRecordAutoPrivate),
                    Translator.get(Keys.CallRecordAutoGroup)
            };
            final Runnable[] syncAutoChips = new Runnable[1];
            syncAutoChips[0] = ui.chips(
                    autoCard, OPT_AUTO_MODE,
                    autoLabels,
                    () -> CallRecordConfig.sanitizeAutoMode(state.autoRecordMode),
                    idx -> {
                        state.autoRecordMode = CallRecordConfig.sanitizeAutoMode(idx);
                        ensureMasterEnabled.run();
                        persist.run();
                        if (syncAutoChips[0] != null) syncAutoChips[0].run();
                    },
                    false);
            content.addView(autoCard, UiSheetComponents.matchWrap());

            ui.sectionHeader(audioCard, Keys.CallRecordAudioSection,
                    Color.rgb(255, 77, 126), UiVectorIcons.ICON_MEDIA);
            String[] formatLabels = {
                    Translator.get(Keys.CallRecordFormatM4a),
                    Translator.get(Keys.CallRecordFormatOpus)
            };
            final Runnable[] syncFormatChips = new Runnable[1];
            syncFormatChips[0] = ui.chips(
                    audioCard, OPT_FORMAT,
                    formatLabels,
                    () -> CallRecordConfig.sanitizeFormat(state.format),
                    idx -> {
                        state.format = CallRecordConfig.sanitizeFormat(idx);
                        ensureMasterEnabled.run();
                        persist.run();
                        if (syncFormatChips[0] != null) syncFormatChips[0].run();
                    },
                    false);
            String[] mixLabels = {
                    Translator.get(Keys.CallRecordMixMono),
                    Translator.get(Keys.CallRecordMixStereo)
            };
            final Runnable[] syncMixChips = new Runnable[1];
            syncMixChips[0] = ui.chips(
                    audioCard, OPT_MIX,
                    mixLabels,
                    () -> CallRecordConfig.sanitizeMixMode(state.mixMode),
                    idx -> {
                        state.mixMode = CallRecordConfig.sanitizeMixMode(idx);
                        ensureMasterEnabled.run();
                        persist.run();
                        if (syncMixChips[0] != null) syncMixChips[0].run();
                    },
                    true);
            content.addView(audioCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.sectionHeader(controlsCard, Keys.CallRecordControlsSection,
                    Color.rgb(52, 199, 89), UiVectorIcons.ICON_UI);
            ui.toggle(controlsCard,
                    OPT_IN_CALL_BTN,
                    () -> state.showInCallButton,
                    v -> {
                        if (v) ensureMasterEnabled.run();
                        state.showInCallButton = v;
                    },
                    persist);
            ui.toggle(controlsCard,
                    OPT_RESPECT_MUTE,
                    () -> state.respectMicMute,
                    v -> {
                        if (v) ensureMasterEnabled.run();
                        state.respectMicMute = v;
                    },
                    persist);
            ui.toggle(controlsCard,
                    OPT_SHOW_SAVED_TOAST,
                    () -> state.showSavedToast,
                    v -> {
                        if (v) ensureMasterEnabled.run();
                        state.showSavedToast = v;
                    },
                    persist);
            UiSheetComponents.addCardHint(activity, p, ui.rtl, controlsCard,
                    Translator.get(Keys.CallRecordSaveFolderHint, CallRecordingStorage.getDisplaySavePath()));
            content.addView(controlsCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.applyEnabledAlpha(state.enabled, autoCard, audioCard, controlsCard);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
