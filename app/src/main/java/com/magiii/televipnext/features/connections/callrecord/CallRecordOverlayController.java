package com.magiii.televipnext.features.connections.callrecord;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.MainThread;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Attaches an unobtrusive translucent floating pill ({@code Rec | 00:42 | Pause}) onto
 * {@code VoIPFragment} (1-on-1 calls) and {@code GroupCallActivity} (group calls) when enabled.
 */
public final class CallRecordOverlayController {

    private static final String TAG_OVERLAY_PILL = "televipnext_call_record_pill";

    private CallRecordOverlayController() {}

    public static void onStateListenerRegistered(Object voipService, Object listener) {
        if (listener == null) return;
        CallRecordConfig.State cfg = CallRecordConfig.load();
        if (!cfg.enabled || !cfg.showInCallButton || CallRecorderEngine.isCurrentCallRtmp()) return;

        MainThread.post(() -> tryAttach(listener, 0));
    }

    private static void tryAttach(Object listener, int attempt) {
        try {
            CallRecordConfig.State cfg = CallRecordConfig.load();
            if (!cfg.enabled || !cfg.showInCallButton || CallRecorderEngine.isCurrentCallRtmp()) return;

            FrameLayout host = resolveCallHostFrame(listener);
            if (host == null) {
                if (attempt < 5) {
                    MainThread.postDelayed(() -> tryAttach(listener, attempt + 1), 180L);
                }
                return;
            }
            if (host.findViewWithTag(TAG_OVERLAY_PILL) != null) return;

            boolean isGroupDialog = listener instanceof Dialog;
            RecordPillView pill = new RecordPillView(host.getContext());
            pill.setTag(TAG_OVERLAY_PILL);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.END);
            float d = host.getResources().getDisplayMetrics().density;
            int safeTop = resolveTopInsetPx(host);
            lp.topMargin = safeTop + Math.round((isGroupDialog ? 54f : 58f) * d);
            lp.setMarginEnd(Math.round(14f * d));
            host.addView(pill, lp);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static FrameLayout resolveCallHostFrame(Object listener) {
        if (listener instanceof Dialog) {
            Dialog d = (Dialog) listener;
            if (d.getWindow() != null) {
                View decor = d.getWindow().getDecorView();
                if (decor instanceof FrameLayout) return (FrameLayout) decor;
            }
        }
        List<FrameLayout> attached = new ArrayList<>();
        List<FrameLayout> unattached = new ArrayList<>();
        for (Class<?> c = listener.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (!ViewGroup.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object val = f.get(listener);
                    if (val instanceof FrameLayout) {
                        FrameLayout fl = (FrameLayout) val;
                        if (isFullOverlayCandidate(fl)) {
                            if (fl.isAttachedToWindow()) attached.add(fl);
                            else unattached.add(fl);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
        List<FrameLayout> pool = !attached.isEmpty() ? attached : unattached;
        if (pool.isEmpty()) return null;
        // Prefer inner fragmentView over outer windowView when both are full-screen containers.
        for (FrameLayout fl : pool) {
            for (FrameLayout other : pool) {
                if (other != fl && fl.getParent() == other) {
                    return fl;
                }
            }
        }
        return pool.get(0);
    }

    private static boolean isFullOverlayCandidate(FrameLayout fl) {
        ViewGroup.LayoutParams lp = fl.getLayoutParams();
        if (lp != null && lp.width > 0 && lp.width < 300) return false;
        int w = fl.getWidth();
        int h = fl.getHeight();
        return (w == 0 && h == 0) || (w >= 400 && h >= 400);
    }

    private static int resolveTopInsetPx(View host) {
        int dimenTop = 0;
        try {
            int resId = host.getContext().getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (resId > 0) dimenTop = host.getContext().getResources().getDimensionPixelSize(resId);
        } catch (Throwable ignored) {}
        int rootTop = 0;
        try {
            WindowInsets wi = host.getRootWindowInsets();
            if (wi != null) {
                if (Build.VERSION.SDK_INT >= 30) {
                    rootTop = wi.getInsets(WindowInsets.Type.statusBars()).top;
                } else {
                    //noinspection deprecation
                    rootTop = wi.getSystemWindowInsetTop();
                }
            }
        } catch (Throwable ignored) {}
        return Math.max(dimenTop, rootTop);
    }

    static String formatTimer(long elapsedMs) {
        long sec = Math.max(0L, elapsedMs) / 1000L;
        long hrs = sec / 3600L;
        long min = (sec / 60L) % 60L;
        long s = sec % 60L;
        if (hrs > 0L) {
            return String.format(Locale.US, "%d:%02d:%02d", hrs, min, s);
        }
        return String.format(Locale.US, "%02d:%02d", min, s);
    }

    private static final class RecordPillView extends LinearLayout implements CallRecorderEngine.StateListener {
        private final DotIndicator dot;
        private final TextView label;
        private final TextView pauseBtn;
        private final Runnable tickRunnable = new Runnable() {
            @Override
            public void run() {
                syncUi();
                if (CallRecorderEngine.isRecordingActive() && isAttachedToWindow()) {
                    postDelayed(this, 500L);
                }
            }
        };

        RecordPillView(Context ctx) {
            super(ctx);
            float d = ctx.getResources().getDisplayMetrics().density;
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(Math.round(10f * d), Math.round(6f * d), Math.round(10f * d), Math.round(6f * d));

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xB8181C22);
            bg.setCornerRadius(Math.round(20f * d));
            bg.setStroke(Math.max(1, Math.round(1f * d)), 0x33FFFFFF);
            setBackground(bg);
            setElevation(Math.round(4f * d));

            dot = new DotIndicator(ctx);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                    Math.round(14f * d), Math.round(14f * d));
            addView(dot, dotLp);

            label = new TextView(ctx);
            label.setTextColor(Color.WHITE);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lblLp.setMarginStart(Math.round(6f * d));
            addView(label, lblLp);

            pauseBtn = new TextView(ctx);
            pauseBtn.setTextColor(0xFFE2E8F0);
            pauseBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            pauseBtn.setTypeface(Typeface.DEFAULT_BOLD);
            pauseBtn.setPadding(Math.round(8f * d), 0, Math.round(2f * d), 0);
            addView(pauseBtn);

            setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                CallRecorderEngine.toggleManualRecording();
                syncUi();
            });
            pauseBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                CallRecorderEngine.togglePause();
                syncUi();
            });
            syncUi();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            CallRecorderEngine.addStateListener(this);
            syncUi();
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(tickRunnable);
            CallRecorderEngine.removeStateListener(this);
            super.onDetachedFromWindow();
        }

        @Override
        public void onRecordingStateChanged() {
            syncUi();
        }

        private void syncUi() {
            if (CallRecorderEngine.isCurrentCallRtmp() || !CallRecordConfig.load().enabled) {
                setVisibility(GONE);
                removeCallbacks(tickRunnable);
                return;
            }
            setVisibility(VISIBLE);
            boolean rec = CallRecorderEngine.isRecordingActive();
            boolean paused = CallRecorderEngine.isPaused();
            dot.setState(rec, paused);
            if (rec) {
                label.setText(formatTimer(CallRecorderEngine.getElapsedMs()));
                pauseBtn.setVisibility(VISIBLE);
                pauseBtn.setText(paused ? "\u25B6" : "\u275A\u275A");
                removeCallbacks(tickRunnable);
                if (!paused) {
                    postDelayed(tickRunnable, 500L);
                }
            } else {
                label.setText(Translator.get(Keys.CallRecordPillIdle));
                pauseBtn.setVisibility(GONE);
                removeCallbacks(tickRunnable);
            }
        }
    }

    private static final class DotIndicator extends View {
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean recording = false;
        private boolean paused = false;

        DotIndicator(Context ctx) {
            super(ctx);
            float d = ctx.getResources().getDisplayMetrics().density;
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(1.5f * d);
            ringPaint.setColor(0xCCFFFFFF);
            dotPaint.setStyle(Paint.Style.FILL);
        }

        void setState(boolean recording, boolean paused) {
            this.recording = recording;
            this.paused = paused;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float r = Math.min(cx, cy) - ringPaint.getStrokeWidth();
            canvas.drawCircle(cx, cy, r, ringPaint);
            dotPaint.setColor(!recording ? 0xFFE5E7EB : (paused ? 0xFFFBBF24 : 0xFFFF3B30));
            canvas.drawCircle(cx, cy, r * (recording ? 0.58f : 0.45f), dotPaint);
        }
    }
}
