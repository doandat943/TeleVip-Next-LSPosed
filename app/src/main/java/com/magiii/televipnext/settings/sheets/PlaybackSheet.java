package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.config.NativeFeatureRegistry;
import com.magiii.televipnext.core.config.NativeFeatureTarget;
import com.magiii.televipnext.core.config.NativeMutualExclusionEngine;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.telegram.clients.ClientManager;

/**
 * Declarative bottom sheet for Media Playback, Video Double-Tap Skip, and HD Video Sending.
 */
public final class PlaybackSheet {

    private static final UiSheetSchema<PlaybackConfig.State> SCHEMA = UiSheetSchema
            .<PlaybackConfig.State>row(Keys.Playback, UiSheetSpec.TAB_CHATS, Keys.MediaSettings)
            .keywords("playback voice audio lock screen muted video speed rate background screen off pause double tap skip seek volume key hd photo image quality original highest resolution hls music player")
            .sheetHeight(0.88f, 640)
            .state(PlaybackConfig::loadCopy, PlaybackConfig::save)
            .pinnedMaster(s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.PlaybackAudioSection, 0xFFFF4D7E, UiVectorIcons.ICON_MEDIA, c -> c
                    .toggle("VoiceOneAtATime", Keys.PlaybackVoiceOneAtATime, Keys.PlaybackVoiceOneAtATimeDesc,
                            s -> s.voicePlayOneAtATime, (s, v) -> s.voicePlayOneAtATime = v)
                    .toggle("VoiceQuietLocked", Keys.PlaybackVoiceQuietLocked, Keys.PlaybackVoiceQuietLockedDesc,
                            s -> s.keepVoiceQuietWhileLocked, (s, v) -> s.keepVoiceQuietWhileLocked = v)
                    .toggle("VoiceFullPlayer", Keys.PlaybackVoiceFullPlayer, Keys.PlaybackVoiceFullPlayerDesc,
                            s -> s.voiceInFullMusicPlayer, (s, v) -> s.voiceInFullMusicPlayer = v))
            .card(Keys.PlaybackVideoSection, 0xFF0EA5E9, UiVectorIcons.ICON_MEDIA, c -> c
                    .toggle("StartVideosMuted", Keys.PlaybackStartVideosMuted, Keys.PlaybackStartVideosMutedDesc,
                            s -> s.startVideosMuted, (s, v) -> s.startVideosMuted = v)
                    .toggle("VolumeKeysKeepMuted", Keys.PlaybackVolumeKeysKeepMuted, Keys.PlaybackVolumeKeysKeepMutedDesc,
                            s -> s.keepVideosMutedOnVolumeKeys, (s, v) -> s.keepVideosMutedOnVolumeKeys = v)
                    .toggle("BackgroundVideo", Keys.PlaybackBackgroundVideo, Keys.PlaybackBackgroundVideoDesc,
                            s -> s.backgroundVideoPlayback, (s, v) -> s.backgroundVideoPlayback = v)
                    .intValue("DefaultVideoSpeed", Keys.PlaybackDefaultVideoSpeed, Keys.PlaybackDefaultVideoSpeedHint,
                            PlaybackConfig.MIN_VIDEO_SPEED_PERCENT, PlaybackConfig.MAX_VIDEO_SPEED_PERCENT,
                            PlaybackConfig.VIDEO_SPEED_STEP_PERCENT,
                            PlaybackConfig.VIDEO_SPEED_PERCENT_OPTIONS, true, true,
                            PlaybackConfig::formatSpeedPercent,
                            PlaybackConfig::formatSpeedEditText,
                            PlaybackConfig::parseSpeedInputToPercent,
                            s -> PlaybackConfig.sanitizeVideoSpeedPercent(s.defaultVideoSpeedPercent),
                            (s, v) -> s.defaultVideoSpeedPercent = v)
                    .chips("DefaultVideoQuality", Keys.PlaybackDefaultVideoQuality, Keys.PlaybackDefaultVideoQualityHint,
                            () -> Translator.get(Keys.PlaybackDefaultVideoQualityHint),
                            () -> new String[]{
                                    Translator.get(Keys.PlaybackVideoQualityAuto),
                                    Translator.get(Keys.PlaybackVideoQualityHighest),
                                    Translator.get(Keys.PlaybackVideoQualityOriginal)
                            },
                            s -> PlaybackConfig.sanitizeVideoQuality(s.defaultVideoQuality),
                            (s, idx) -> s.defaultVideoQuality = PlaybackConfig.sanitizeVideoQuality(idx),
                            null,
                            true,
                            false)
                    .customView(PlaybackSheet::attachNativeVideoQualityShortcut)
                    .intValue("DoubleTapSkip", Keys.PlaybackDoubleTapSkip, Keys.PlaybackDoubleTapSkipHint,
                            PlaybackConfig.MIN_SKIP_SECONDS, PlaybackConfig.MAX_SKIP_SECONDS, 1,
                            PlaybackConfig.SKIP_SECOND_OPTIONS, true,
                            sec -> sec + "s",
                            s -> PlaybackConfig.sanitizeSkipSeconds(s.doubleTapSkipSeconds),
                            (s, v) -> s.doubleTapSkipSeconds = v))
            .card(Keys.PlaybackQualitySection, 0xFF10B981, UiVectorIcons.ICON_MEDIA, c -> c
                    .toggle("SendHdPhotos", Keys.PlaybackSendHdPhotos, Keys.PlaybackSendHdPhotosDesc,
                            s -> s.sendHdPhotos, (s, v) -> s.sendHdPhotos = v)
                    .toggle("BestQualityMedia", Keys.PlaybackBestQualityMedia, Keys.PlaybackBestQualityMediaDesc,
                            s -> s.sendBestQualityMedia, (s, v) -> s.sendBestQualityMedia = v))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private PlaybackSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
    }

    static NativeFeatureTarget resolveNativeVideoQualityTarget(ClientManager.Client client, ClassLoader loader) {
        NativeFeatureTarget registered = NativeFeatureRegistry.resolve(client, Keys.PlaybackDefaultVideoQuality);
        return NativeMutualExclusionEngine.resolveAvailableTarget(registered, loader);
    }

    private static void attachNativeVideoQualityShortcut(UiSheetScope ui, LinearLayout card) {
        NativeFeatureTarget target = resolveNativeVideoQualityTarget(ClientManager.getCurrent(), Utils.classLoader);
        if (target == null) return;

        Activity activity = ui.activity;
        UiDesign.Palette p = ui.palette;
        boolean rtl = ui.rtl;
        boolean jumpable = target.isJumpable();
        String clientName = ClientManager.getCurrentDisplayName(activity);

        LinearLayout holder = new LinearLayout(activity);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        int padH = AndroidHelpers.dp(activity, 16);
        holder.setPadding(padH, 0, padH, AndroidHelpers.dp(activity, 12));

        UiDesign.InlineBadge badge = UiDesign.createInlineBadge(
                activity,
                jumpable ? UiVectorIcons.openInClientIcon(p.nativeChipText, rtl) : null,
                Translator.get(jumpable ? Keys.NativeBuiltInHint : Keys.NativeBuiltInHintNoJump, clientName),
                rtl);
        if (jumpable) {
            badge.applyColors(p.nativeChipBg, p.nativeChipBorder, p.nativeChipText);
            badge.root.setForeground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 7)));
            UiDesign.attachPressScale(badge.root);
            UiDesign.expandTouchTarget(holder, badge.root, 10);
            badge.root.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                ui.sheet.dismiss();
                NativeFeatureNavigator.navigate(activity, target, clientName);
            });
        } else {
            badge.applyColors(p.nativeMutedPillBg, Color.TRANSPARENT, p.textMuted);
        }

        holder.addView(badge.root, UiSheetComponents.wrapWrap());

        if (target.sectionHint != null && !target.sectionHint.isEmpty()) {
            TextView pathTv = new TextView(activity);
            pathTv.setText(target.sectionHint);
            pathTv.setTextColor(p.textMuted);
            pathTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            pathTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            pathTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams pathLp = UiSheetComponents.matchWrap();
            pathLp.topMargin = AndroidHelpers.dp(activity, 4);
            holder.addView(pathTv, pathLp);
        }

        card.addView(holder, UiSheetComponents.matchWrap());
    }
}
