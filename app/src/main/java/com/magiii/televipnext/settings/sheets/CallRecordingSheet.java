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
import com.magiii.televipnext.features.connections.callrecord.CallRecordConfig;
import com.magiii.televipnext.features.connections.callrecord.CallRecordingStorage;

/**
 * Bottom sheet for VoIP &amp; Group Call Recording (auto-record trigger, format/mix, and controls).
 */
public final class CallRecordingSheet {

    private CallRecordingSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.CallRecording), 0.88f, 640);
            LinearLayout content = sheet.content;

            final CallRecordConfig.State state = CallRecordConfig.loadCopy();

            LinearLayout autoCard = UiSheetComponents.createCard(activity, p);
            LinearLayout audioCard = UiSheetComponents.createCard(activity, p);
            LinearLayout controlsCard = UiSheetComponents.createCard(activity, p);

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persist = () -> {
                CallRecordConfig.save(state);
                float alpha = state.enabled ? 1.0f : 0.55f;
                autoCard.setAlpha(alpha);
                audioCard.setAlpha(alpha);
                controlsCard.setAlpha(alpha);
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
                    Translator.get(Keys.CallRecording), null,
                    () -> state.enabled, v -> state.enabled = v, persist);

            // 1. Auto-Record Trigger
            autoCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.CallRecordAutoSection),
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_CONNECTIONS));
            String[] autoLabels = {
                    Translator.get(Keys.CallRecordAutoOff),
                    Translator.get(Keys.CallRecordAutoAll),
                    Translator.get(Keys.CallRecordAutoPrivate),
                    Translator.get(Keys.CallRecordAutoGroup)
            };
            final Runnable[] syncAutoChips = new Runnable[1];
            syncAutoChips[0] = UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, autoCard,
                    Translator.get(Keys.CallRecordAutoModeTitle),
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

            // 2. Audio Format & Channel Mixing
            audioCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.CallRecordAudioSection),
                    Color.rgb(255, 77, 126), UiVectorIcons.ICON_MEDIA));
            String[] formatLabels = {
                    Translator.get(Keys.CallRecordFormatM4a),
                    Translator.get(Keys.CallRecordFormatOpus)
            };
            final Runnable[] syncFormatChips = new Runnable[1];
            syncFormatChips[0] = UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, audioCard,
                    Translator.get(Keys.CallRecordFormatTitle),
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
            syncMixChips[0] = UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, audioCard,
                    Translator.get(Keys.CallRecordMixTitle),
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

            // 3. In-Call Controls & Behavior
            controlsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.CallRecordControlsSection),
                    Color.rgb(52, 199, 89), UiVectorIcons.ICON_UI));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, controlsCard,
                    Translator.get(Keys.CallRecordInCallBtn), Translator.get(Keys.CallRecordInCallBtnDesc),
                    () -> state.showInCallButton,
                    v -> {
                        if (v) ensureMasterEnabled.run();
                        state.showInCallButton = v;
                    },
                    persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, controlsCard,
                    Translator.get(Keys.CallRecordRespectMute), Translator.get(Keys.CallRecordRespectMuteDesc),
                    () -> state.respectMicMute,
                    v -> {
                        if (v) ensureMasterEnabled.run();
                        state.respectMicMute = v;
                    },
                    persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, controlsCard,
                    Translator.get(Keys.CallRecordShowSavedToast), Translator.get(Keys.CallRecordShowSavedToastDesc),
                    () -> state.showSavedToast,
                    v -> {
                        if (v) ensureMasterEnabled.run();
                        state.showSavedToast = v;
                    },
                    persist, true);
            UiSheetComponents.addCardHint(activity, p, rtl, controlsCard,
                    Translator.get(Keys.CallRecordSaveFolderHint, CallRecordingStorage.getDisplaySavePath()));
            content.addView(controlsCard, UiSheetComponents.topMarginLp(activity, 12));

            float alpha = state.enabled ? 1.0f : 0.55f;
            autoCard.setAlpha(alpha);
            audioCard.setAlpha(alpha);
            controlsCard.setAlpha(alpha);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
