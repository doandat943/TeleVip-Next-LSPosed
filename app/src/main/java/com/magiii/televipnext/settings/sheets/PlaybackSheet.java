package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for Media Playback, Video Double-Tap Skip, and Data Saver Guard.
 */
public final class PlaybackSheet {

    private static final UiOptionSpec OPT_VOICE_ONE_AT_A_TIME = UiOptionSpec.of(
            "VoiceOneAtATime", Keys.PlaybackVoiceOneAtATime, Keys.PlaybackVoiceOneAtATimeDesc);
    private static final UiOptionSpec OPT_VOICE_QUIET_LOCKED = UiOptionSpec.of(
            "VoiceQuietLocked", Keys.PlaybackVoiceQuietLocked, Keys.PlaybackVoiceQuietLockedDesc);
    private static final UiOptionSpec OPT_VOICE_FULL_PLAYER = UiOptionSpec.of(
            "VoiceFullPlayer", Keys.PlaybackVoiceFullPlayer, Keys.PlaybackVoiceFullPlayerDesc);
    private static final UiOptionSpec OPT_START_VIDEOS_MUTED = UiOptionSpec.of(
            "StartVideosMuted", Keys.PlaybackStartVideosMuted, Keys.PlaybackStartVideosMutedDesc);
    private static final UiOptionSpec OPT_VOLUME_KEYS_KEEP_MUTED = UiOptionSpec.of(
            "VolumeKeysKeepMuted", Keys.PlaybackVolumeKeysKeepMuted, Keys.PlaybackVolumeKeysKeepMutedDesc);
    private static final UiOptionSpec OPT_BACKGROUND_VIDEO = UiOptionSpec.of(
            "BackgroundVideo", Keys.PlaybackBackgroundVideo, Keys.PlaybackBackgroundVideoDesc);
    private static final UiOptionSpec OPT_DOUBLE_TAP_SKIP = UiOptionSpec.of(
            "DoubleTapSkip", Keys.PlaybackDoubleTapSkip, Keys.PlaybackDoubleTapSkipHint);
    private static final UiOptionSpec OPT_BEST_QUALITY_MEDIA = UiOptionSpec.of(
            "BestQualityMedia", Keys.PlaybackBestQualityMedia, Keys.PlaybackBestQualityMediaDesc);
    private static final UiOptionSpec OPT_SEQUENTIAL_DOWNLOADS = UiOptionSpec.of(
            "SequentialDownloads", Keys.PlaybackSequentialDownloads, Keys.PlaybackSequentialDownloadsDesc);
    private static final UiOptionSpec OPT_DATA_SAVER_HOLD = UiOptionSpec.of(
            "DataSaverHold", Keys.PlaybackDataSaverHold, Keys.PlaybackDataSaverHoldDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.Playback, UiSheetSpec.TAB_CHATS, Keys.MediaSettings)
            .keywords("playback voice audio lock screen muted video background screen off pause double tap skip seek data saver volume key hd quality music player sequential download")
            .options(
                    OPT_VOICE_ONE_AT_A_TIME,
                    OPT_VOICE_QUIET_LOCKED,
                    OPT_VOICE_FULL_PLAYER,
                    OPT_START_VIDEOS_MUTED,
                    OPT_VOLUME_KEYS_KEEP_MUTED,
                    OPT_BACKGROUND_VIDEO,
                    OPT_DOUBLE_TAP_SKIP,
                    OPT_BEST_QUALITY_MEDIA,
                    OPT_SEQUENTIAL_DOWNLOADS,
                    OPT_DATA_SAVER_HOLD)
            .build();

    private PlaybackSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.Playback), 0.88f, 640);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            LinearLayout content = sheet.content;

            final PlaybackConfig.State state = PlaybackConfig.loadCopy();

            LinearLayout audioCard = ui.card();
            LinearLayout videoCard = ui.card();
            LinearLayout downloadsCard = ui.card();

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persist = () -> {
                PlaybackConfig.save(state);
                ui.applyEnabledAlpha(state.enabled, audioCard, videoCard, downloadsCard);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = ui.master(
                    Keys.Playback, null,
                    () -> state.enabled, v -> state.enabled = v, persist);

            ui.sectionHeader(audioCard, Keys.PlaybackAudioSection,
                    Color.rgb(255, 77, 126), UiVectorIcons.ICON_MEDIA);
            ui.toggle(audioCard, OPT_VOICE_ONE_AT_A_TIME,
                    () -> state.voicePlayOneAtATime, v -> { if (v) ensureMasterEnabled.run(); state.voicePlayOneAtATime = v; }, persist);
            ui.toggle(audioCard, OPT_VOICE_QUIET_LOCKED,
                    () -> state.keepVoiceQuietWhileLocked, v -> { if (v) ensureMasterEnabled.run(); state.keepVoiceQuietWhileLocked = v; }, persist);
            ui.toggle(audioCard, OPT_VOICE_FULL_PLAYER,
                    () -> state.voiceInFullMusicPlayer, v -> { if (v) ensureMasterEnabled.run(); state.voiceInFullMusicPlayer = v; }, persist);
            content.addView(audioCard, UiSheetComponents.matchWrap());

            ui.sectionHeader(videoCard, Keys.PlaybackVideoSection,
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_MEDIA);
            ui.toggle(videoCard, OPT_START_VIDEOS_MUTED,
                    () -> state.startVideosMuted, v -> { if (v) ensureMasterEnabled.run(); state.startVideosMuted = v; }, persist);
            ui.toggle(videoCard, OPT_VOLUME_KEYS_KEEP_MUTED,
                    () -> state.keepVideosMutedOnVolumeKeys, v -> { if (v) ensureMasterEnabled.run(); state.keepVideosMutedOnVolumeKeys = v; }, persist);
            ui.toggle(videoCard, OPT_BACKGROUND_VIDEO,
                    () -> state.backgroundVideoPlayback, v -> { if (v) ensureMasterEnabled.run(); state.backgroundVideoPlayback = v; }, persist);
            String[] skipLabels = {"3s", "5s", "10s", "15s", "30s"};
            final Runnable[] syncChips = new Runnable[1];
            syncChips[0] = ui.chips(videoCard, OPT_DOUBLE_TAP_SKIP,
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
            ui.hint(videoCard, Keys.PlaybackDoubleTapSkipHint);
            content.addView(videoCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.sectionHeader(downloadsCard, Keys.PlaybackDownloadsSection,
                    Color.rgb(52, 199, 89), UiVectorIcons.ICON_MEDIA);
            ui.toggle(downloadsCard, OPT_BEST_QUALITY_MEDIA,
                    () -> state.sendBestQualityMedia, v -> { if (v) ensureMasterEnabled.run(); state.sendBestQualityMedia = v; }, persist);
            ui.toggle(downloadsCard, OPT_SEQUENTIAL_DOWNLOADS,
                    () -> state.sequentialDownloadQueue, v -> { if (v) ensureMasterEnabled.run(); state.sequentialDownloadQueue = v; }, persist);
            ui.toggle(downloadsCard, OPT_DATA_SAVER_HOLD,
                    () -> state.holdAutoDownloadOnDataSaver, v -> { if (v) ensureMasterEnabled.run(); state.holdAutoDownloadOnDataSaver = v; }, persist);
            content.addView(downloadsCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.applyEnabledAlpha(state.enabled, audioCard, videoCard, downloadsCard);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
