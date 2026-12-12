package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

/**
 * Bottom sheet for Media Playback, Video Double-Tap Skip, Data Saver Guard, and On-Demand Lyrics.
 */
final class PlaybackSheet {

    private PlaybackSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.PlaybackPack), 0.88f, 640);
            LinearLayout content = sheet.content;

            final PlaybackConfig.State state = PlaybackConfig.loadCopy();

            LinearLayout audioCard = UiSheetComponents.createCard(activity, p);
            LinearLayout videoCard = UiSheetComponents.createCard(activity, p);
            LinearLayout downloadsCard = UiSheetComponents.createCard(activity, p);

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persist = () -> {
                PlaybackConfig.save(state);
                float alpha = state.enabled ? 1.0f : 0.55f;
                audioCard.setAlpha(alpha);
                videoCard.setAlpha(alpha);
                downloadsCard.setAlpha(alpha);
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
                    Translator.get(Keys.PlaybackPack), null,
                    () -> state.enabled, v -> state.enabled = v, persist);

            // 1. Voice & Audio
            audioCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PlaybackAudioSection),
                    Color.rgb(255, 77, 126), UiDesign.ICON_MEDIA));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, audioCard,
                    Translator.get(Keys.PlaybackVoiceOneAtATime), Translator.get(Keys.PlaybackVoiceOneAtATimeDesc),
                    () -> state.voicePlayOneAtATime, v -> { if (v) ensureMasterEnabled.run(); state.voicePlayOneAtATime = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, audioCard,
                    Translator.get(Keys.PlaybackVoiceQuietLocked), Translator.get(Keys.PlaybackVoiceQuietLockedDesc),
                    () -> state.keepVoiceQuietWhileLocked, v -> { if (v) ensureMasterEnabled.run(); state.keepVoiceQuietWhileLocked = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, audioCard,
                    Translator.get(Keys.PlaybackVoiceFullPlayer), Translator.get(Keys.PlaybackVoiceFullPlayerDesc),
                    () -> state.voiceInFullMusicPlayer, v -> { if (v) ensureMasterEnabled.run(); state.voiceInFullMusicPlayer = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, audioCard,
                    Translator.get(Keys.PlaybackLyricsLookup), Translator.get(Keys.PlaybackLyricsLookupDesc),
                    () -> state.enableLyricsLookup, v -> { if (v) ensureMasterEnabled.run(); state.enableLyricsLookup = v; }, persist, true);
            content.addView(audioCard, UiSheetComponents.matchWrap());

            // 2. Video & Double-Tap Skip
            videoCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PlaybackVideoSection),
                    Color.rgb(14, 165, 233), UiDesign.ICON_MEDIA));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, videoCard,
                    Translator.get(Keys.PlaybackStartVideosMuted), Translator.get(Keys.PlaybackStartVideosMutedDesc),
                    () -> state.startVideosMuted, v -> { if (v) ensureMasterEnabled.run(); state.startVideosMuted = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, videoCard,
                    Translator.get(Keys.PlaybackVolumeKeysKeepMuted), Translator.get(Keys.PlaybackVolumeKeysKeepMutedDesc),
                    () -> state.keepVideosMutedOnVolumeKeys, v -> { if (v) ensureMasterEnabled.run(); state.keepVideosMutedOnVolumeKeys = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, videoCard,
                    Translator.get(Keys.PlaybackBackgroundVideo), Translator.get(Keys.PlaybackBackgroundVideoDesc),
                    () -> state.backgroundVideoPlayback, v -> { if (v) ensureMasterEnabled.run(); state.backgroundVideoPlayback = v; }, persist, true);
            String[] skipLabels = {"3s", "5s", "10s", "15s", "30s"};
            final Runnable[] syncChips = new Runnable[1];
            syncChips[0] = UiSheetComponents.addChipSelectorRow(activity, p, mediumTf, rtl, videoCard,
                    Translator.get(Keys.PlaybackDoubleTapSkipTitle),
                    skipLabels,
                    () -> {
                        for (int i = 0; i < PlaybackConfig.SKIP_SECOND_OPTIONS.length; i++) {
                            if (PlaybackConfig.SKIP_SECOND_OPTIONS[i] == state.doubleTapSkipSeconds) return i;
                        }
                        return 2;
                    },
                    idx -> {
                        if (idx >= 0 && idx < PlaybackConfig.SKIP_SECOND_OPTIONS.length) {
                            state.doubleTapSkipSeconds = PlaybackConfig.SKIP_SECOND_OPTIONS[idx];
                            ensureMasterEnabled.run();
                            persist.run();
                            if (syncChips[0] != null) syncChips[0].run();
                        }
                    },
                    true);
            UiSheetComponents.addCardHint(activity, p, rtl, videoCard,
                    Translator.get(Keys.PlaybackDoubleTapSkipHint));
            content.addView(videoCard, UiSheetComponents.topMarginLp(activity, 12));

            // 3. Media & Downloads
            downloadsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PlaybackDownloadsSection),
                    Color.rgb(52, 199, 89), UiDesign.ICON_MEDIA));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, downloadsCard,
                    Translator.get(Keys.PlaybackBestQualityMedia), Translator.get(Keys.PlaybackBestQualityMediaDesc),
                    () -> state.sendBestQualityMedia, v -> { if (v) ensureMasterEnabled.run(); state.sendBestQualityMedia = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, downloadsCard,
                    Translator.get(Keys.PlaybackSequentialDownloads), Translator.get(Keys.PlaybackSequentialDownloadsDesc),
                    () -> state.sequentialDownloadQueue, v -> { if (v) ensureMasterEnabled.run(); state.sequentialDownloadQueue = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, downloadsCard,
                    Translator.get(Keys.PlaybackDataSaverHold), Translator.get(Keys.PlaybackDataSaverHoldDesc),
                    () -> state.holdAutoDownloadOnDataSaver, v -> { if (v) ensureMasterEnabled.run(); state.holdAutoDownloadOnDataSaver = v; }, persist, true);
            content.addView(downloadsCard, UiSheetComponents.topMarginLp(activity, 12));

            float alpha = state.enabled ? 1.0f : 0.55f;
            audioCard.setAlpha(alpha);
            videoCard.setAlpha(alpha);
            downloadsCard.setAlpha(alpha);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
