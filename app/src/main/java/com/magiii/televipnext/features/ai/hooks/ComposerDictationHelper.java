package com.magiii.televipnext.features.ai.hooks;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.ai.core.AiCallHandle;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiExecutors;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.features.translator.ComposeTranslateHooks;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Records a temporary 16 kHz mono AAC {@code .m4a} clip from the device microphone, transcribes
 * it via {@link AiSttEngine#transcribeFile}, guarantees temp-file deletion in {@code finally},
 * and appends the transcript cleanly into the active Telegram draft without overwriting it.
 */
public final class ComposerDictationHelper {

    public static final int REQUEST_RECORD_AUDIO_CODE = 0x714D;
    private static final int SAMPLE_RATE_HZ = 16_000;
    private static final int BIT_RATE_BPS = 64_000;

    private ComposerDictationHelper() {}

    public static boolean isFeatureEnabled() {
        return AiConfig.getState().enableComposerDictation && AiConfig.isConfigured();
    }

    public static boolean isAvailable(int account, long dialogId) {
        if (!isFeatureEnabled()) return false;
        return !isPrivacyBlocked(account, dialogId);
    }

    public static boolean isPrivacyBlocked(int account, long dialogId) {
        return PrivacyContext.isExternalAiBlockedForModel(account, dialogId, AiTaskSlot.AUDIO_STT, true);
    }

    public static boolean canStartWithState(boolean enabled, boolean configured, boolean privacyBlocked) {
        return enabled && configured && !privacyBlocked;
    }

    public static boolean shouldCancelOnDismiss(boolean completedVal) {
        return !completedVal;
    }

    public static String formatElapsedSeconds(long elapsedMs) {
        long totalSec = Math.max(0L, elapsedMs / 1000L);
        long mins = totalSec / 60L;
        long secs = totalSec % 60L;
        return String.format(Locale.US, "%02d:%02d", mins, secs);
    }

    public static void safeDeleteTempFile(File file) {
        if (file == null) return;
        try {
            if (file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        } catch (Throwable ignored) {}
    }

    public static void startDictation(Activity activity, Object chatFrag, int account, long dialogId) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (!isFeatureEnabled()) return;
        if (isPrivacyBlocked(account, dialogId)) {
            AndroidHelpers.showToast(activity, Translator.get(Keys.AiCatchupPrivacyBlocked));
            return;
        }
        AiResolvedModel model = AiConfig.resolveModel(AiTaskSlot.AUDIO_STT);
        if (model == null || !model.isReady()) {
            AndroidHelpers.showToast(activity, Translator.get(Keys.AiNotConfiguredTitle));
            return;
        }
        if (model.resolveProtocol() == AiProtocol.ANTHROPIC
                && !AiSttEngine.isDeepSeekHost(model.getBaseUrl())) {
            AndroidHelpers.showToast(activity, Translator.get(Keys.AiVoiceAnthropicUnsupported));
            return;
        }
        if (Build.VERSION.SDK_INT >= 23
                && activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            try {
                activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_RECORD_AUDIO_CODE);
            } catch (Throwable t) {
                Logger.e(t);
            }
            AndroidHelpers.showToast(activity, Translator.get(Keys.AiDictationPermissionNeeded));
            return;
        }

        File cacheDir = activity.getCacheDir();
        final File tempFile;
        try {
            tempFile = File.createTempFile("tv_dict_", ".m4a", cacheDir);
        } catch (Throwable t) {
            Logger.e(t);
            AndroidHelpers.showToast(activity, Translator.get(Keys.AiGenericError));
            return;
        }

        final MediaRecorder recorder = createConfiguredRecorder(activity, tempFile);
        if (recorder == null) {
            safeDeleteTempFile(tempFile);
            AndroidHelpers.showToast(activity, Translator.get(Keys.AiGenericError));
            return;
        }

        final WeakReference<Activity> actRef = new WeakReference<>(activity);
        final WeakReference<Object> chatRef = new WeakReference<>(chatFrag);
        final boolean localOnly = PrivacyContext.isLocalOnlyRequired(account, dialogId, true);
        final AtomicBoolean finished = new AtomicBoolean(false);
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final AtomicBoolean completed = new AtomicBoolean(false);
        final AiCallHandle callHandle = new AiCallHandle();
        final Handler main = new Handler(Looper.getMainLooper());
        final long startMs = System.currentTimeMillis();

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf, Translator.get(Keys.AiDictationTitle), null, 0.42f, 340)
                .setFixedHeight(false);

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(UiSheetComponents.dp(activity, 20), UiSheetComponents.dp(activity, 20),
                UiSheetComponents.dp(activity, 20), UiSheetComponents.dp(activity, 20));

        TextView statusTv = new TextView(activity);
        statusTv.setText(Translator.get(Keys.AiDictationRecording));
        statusTv.setTextColor(p.tokens.dangerRed);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        statusTv.setTypeface(mediumTf);
        statusTv.setGravity(Gravity.CENTER);
        card.addView(statusTv, UiSheetComponents.matchWrap());

        TextView timerTv = new TextView(activity);
        timerTv.setText("00:00");
        timerTv.setTextColor(p.textPrimary);
        timerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f);
        timerTv.setTypeface(mediumTf);
        timerTv.setGravity(Gravity.CENTER);
        card.addView(timerTv, UiSheetComponents.topMarginLp(activity, 8));

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER);

        TextView cancelBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.Cancel), UiSheetComponents.BUTTON_SECONDARY);
        TextView stopBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.AiDictationStop), UiSheetComponents.BUTTON_PRIMARY);

        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btnRow.addView(cancelBtn, b1Lp);
        btnRow.addView(stopBtn, b2Lp);
        card.addView(btnRow, UiSheetComponents.topMarginLp(activity, 18));
        sheet.content.addView(card, UiSheetComponents.matchWrap());

        Runnable[] tickerRef = new Runnable[1];
        tickerRef[0] = () -> {
            if (finished.get()) return;
            timerTv.setText(formatElapsedSeconds(System.currentTimeMillis() - startMs));
            main.postDelayed(tickerRef[0], 250L);
        };

        Runnable stopRecorderQuietly = () -> {
            main.removeCallbacks(tickerRef[0]);
            try {
                recorder.stop();
            } catch (Throwable ignored) {}
            try {
                recorder.release();
            } catch (Throwable ignored) {}
        };

        cancelBtn.setOnClickListener(v -> {
            if (!finished.compareAndSet(false, true)) return;
            cancelled.set(true);
            callHandle.cancel();
            stopRecorderQuietly.run();
            safeDeleteTempFile(tempFile);
            sheet.dismiss();
        });

        stopBtn.setOnClickListener(v -> {
            if (!finished.compareAndSet(false, true)) return;
            stopBtn.setEnabled(false);
            stopBtn.setAlpha(0.55f);
            cancelBtn.setText(Translator.get(Keys.Cancel));
            cancelBtn.setOnClickListener(cv -> {
                cancelled.set(true);
                callHandle.cancel();
                sheet.dismiss();
            });
            statusTv.setTextColor(p.tokens.accentText);
            statusTv.setText(Translator.get(Keys.AiDictationTranscribing));
            stopRecorderQuietly.run();

            AiExecutors.io().execute(() -> {
                try {
                    if (cancelled.get() || callHandle.isCancelled()) return;
                    if (!tempFile.isFile() || tempFile.length() <= 0L) {
                        MainThread.post(() -> {
                            if (cancelled.get() || callHandle.isCancelled()) return;
                            completed.set(true);
                            sheet.dismiss();
                            Activity a = actRef.get();
                            if (a != null && !a.isFinishing()) {
                                AndroidHelpers.showToast(a, Translator.get(Keys.AiVoiceEmptyResult));
                            }
                        });
                        return;
                    }
                    AiSttEngine.SttResult res = AiSttEngine.transcribeFile(
                            tempFile, cacheDir, model, localOnly, callHandle);
                    if (cancelled.get() || callHandle.isCancelled()) return;
                    String transcript = res != null ? res.transcript : "";
                    MainThread.post(() -> {
                        if (cancelled.get() || callHandle.isCancelled()) return;
                        completed.set(true);
                        sheet.dismiss();
                        Activity a = actRef.get();
                        if (TextUtils.isEmpty(transcript)) {
                            if (a != null && !a.isFinishing()) {
                                AndroidHelpers.showToast(a, Translator.get(Keys.AiVoiceEmptyResult));
                            }
                            return;
                        }
                        ComposeTranslateHooks.appendIntoComposer(chatRef.get(), dialogId, transcript);
                    });
                } catch (Throwable err) {
                    if (cancelled.get() || callHandle.isCancelled()) return;
                    Logger.e(err);
                    String msg = err.getMessage() != null && !err.getMessage().trim().isEmpty()
                            ? err.getMessage().trim()
                            : Translator.get(Keys.AiGenericError);
                    MainThread.post(() -> {
                        if (cancelled.get() || callHandle.isCancelled()) return;
                        completed.set(true);
                        sheet.dismiss();
                        Activity a = actRef.get();
                        if (a != null && !a.isFinishing()) {
                            AndroidHelpers.showToast(a, msg);
                        }
                    });
                } finally {
                    safeDeleteTempFile(tempFile);
                }
            });
        });

        sheet.dialog.setOnDismissListener(d -> {
            if (finished.compareAndSet(false, true)) {
                cancelled.set(true);
                callHandle.cancel();
                stopRecorderQuietly.run();
                safeDeleteTempFile(tempFile);
            } else {
                main.removeCallbacks(tickerRef[0]);
                if (shouldCancelOnDismiss(completed.get())) {
                    cancelled.set(true);
                    callHandle.cancel();
                }
            }
        });

        sheet.present(p.light);
        main.postDelayed(tickerRef[0], 250L);
    }

    @SuppressWarnings("deprecation")
    private static MediaRecorder createConfiguredRecorder(Activity activity, File outputFile) {
        MediaRecorder recorder = null;
        try {
            recorder = Build.VERSION.SDK_INT >= 31
                    ? new MediaRecorder(activity)
                    : new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioChannels(1);
            recorder.setAudioSamplingRate(SAMPLE_RATE_HZ);
            recorder.setAudioEncodingBitRate(BIT_RATE_BPS);
            recorder.setOutputFile(outputFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            return recorder;
        } catch (Throwable t) {
            Logger.e(t);
            if (recorder != null) {
                try {
                    recorder.release();
                } catch (Throwable ignored) {}
            }
            return null;
        }
    }
}
