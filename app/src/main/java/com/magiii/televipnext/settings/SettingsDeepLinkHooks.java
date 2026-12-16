package com.magiii.televipnext.settings;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.ScrollView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.XposedCompat;

import java.util.function.Consumer;

/**
 * Intercepts TeleVip Next settings deep links inside Telegram ({@code Browser#openUrlCore} and
 * {@code LaunchActivity} intents) and provides unified long-press copy-link, smooth centered
 * arrival scroll, and two-pulse spotlight highlight helpers shared across Settings and sheets.
 */
public final class SettingsDeepLinkHooks {

    private static final long DEDUP_WINDOW_MS = 500L;
    private static final long PULSE_TOTAL_DURATION_MS = 1440L;
    private static final long PULSE_REDUCED_MOTION_HOLD_MS = 750L;

    private static final int TAG_PULSE_ANIMATOR = 0x5456_5411;
    private static final int TAG_PULSE_ORIG_FG = 0x5456_5412;
    private static final int TAG_SCROLL_ANIMATOR = 0x5456_5413;
    private static final int TAG_COPY_BOUND = 0x5456_5414;
    private static final int TAG_PULSE_FALLBACK_RUNNABLE = 0x5456_5415;
    private static final Object NO_FG_MARKER = new Object();

    private static final Object INIT_LOCK = new Object();
    private static volatile boolean initialized = false;
    private static volatile String lastDispatchedKey = null;
    private static volatile long lastDispatchElapsedMs = 0L;

    private SettingsDeepLinkHooks() {}

    /**
     * Installs unconditional {@code Browser} interception so tapping a TeleVip Next deep link in
     * any chat, channel, Saved Messages, or bio opens the setting directly even when Clean Links
     * is disabled.
     */
    public static void init() {
        SettingsSheetNavigationHost.install();
        if (initialized) return;
        synchronized (INIT_LOCK) {
            if (initialized) return;
            initialized = true;
            try {
                Class<?> browserCls = ClassLoad.getClass(ClassNames.BROWSER, Utils.classLoader, false);
                if (browserCls == null) return;

                String coreName = Obfuscate.getMethodName("Browser", "openUrlCore");
                if (coreName != null && !coreName.isEmpty()) {
                    XposedCompat.hookAllMethods(browserCls, coreName, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (param.args == null || param.args.length < 2) return;
                            String url = extractUrlArg(param.args[1]);
                            String targetKey = SettingsDeepLink.parseTargetKey(url);
                            if (targetKey != null) {
                                param.setResult(null);
                                dispatchTargetKey(targetKey);
                            }
                        }
                    });
                }

                String openUrlName = Obfuscate.getMethodName("Browser", "openUrl");
                if (openUrlName != null && !openUrlName.isEmpty() && !openUrlName.equals(coreName)) {
                    XposedCompat.hookAllMethods(browserCls, openUrlName, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (param.args == null || param.args.length < 2) return;
                            String url = extractUrlArg(param.args[1]);
                            String targetKey = SettingsDeepLink.parseTargetKey(url);
                            if (targetKey != null) {
                                param.setResult(null);
                                dispatchTargetKey(targetKey);
                            }
                        }
                    });
                }
            } catch (Throwable t) {
                initialized = false;
                Logger.e(t);
            }
        }
    }

    /**
     * Extracts and consumes a TeleVip Next settings deep link from a Telegram {@code LaunchActivity}
     * {@link Intent} (cold start or {@code onNewIntent}). Clears the intent data when matched so
     * Telegram does not also resolve {@code @televipnext}.
     *
     * @return the normalized setting token if consumed, or {@code null} if not a settings deep link
     */
    public static String consumeDeepLinkFromIntent(Intent intent) {
        if (intent == null) return null;
        String data = intent.getDataString();
        String targetKey = SettingsDeepLink.parseTargetKey(data);
        if (targetKey == null) return null;
        try {
            intent.setData(null);
            if (Intent.ACTION_VIEW.equals(intent.getAction())) {
                intent.setAction(Intent.ACTION_MAIN);
            }
        } catch (Throwable ignored) {}
        return targetKey;
    }

    /**
     * Dispatches navigation to a parsed setting token on the main thread with 500ms deduplication.
     */
    public static void dispatchTargetKey(String targetKey) {
        final String normalized = SettingsDeepLink.normalizeTargetKey(targetKey);
        if (normalized == null) return;
        long now = SystemClock.elapsedRealtime();
        if (normalized.equalsIgnoreCase(lastDispatchedKey) && (now - lastDispatchElapsedMs) < DEDUP_WINDOW_MS) {
            return;
        }
        lastDispatchedKey = normalized;
        lastDispatchElapsedMs = now;
        MainThread.post(() -> {
            try {
                SettingsController sc = SettingsManager.getSettingsController();
                if (sc != null) {
                    sc.openSettingByKey(normalized);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    /**
     * Copies a top-level TeleVip Next setting deep link to the clipboard, triggers long-press
     * haptics, and displays a localized confirmation toast.
     */
    public static boolean copySettingLink(
            Context ctx,
            View anchor,
            String settingKey,
            String displayTitle,
            Consumer<String> toastSink) {
        return copyUrlWithFeedback(ctx, anchor, SettingsDeepLink.buildUrl(settingKey), displayTitle, toastSink);
    }

    /**
     * Copies a sub-option TeleVip Next deep link ({@code ?setting=Sheet.Option}) to the clipboard.
     */
    public static boolean copySettingOptionLink(
            Context ctx,
            View anchor,
            String sheetKey,
            String optionKey,
            String displayTitle,
            Consumer<String> toastSink) {
        return copyUrlWithFeedback(
                ctx, anchor, SettingsDeepLink.buildOptionUrl(sheetKey, optionKey), displayTitle, toastSink);
    }

    private static boolean copyUrlWithFeedback(
            Context ctx,
            View anchor,
            String url,
            String displayTitle,
            Consumer<String> toastSink) {
        if (url == null || ctx == null) return false;
        try {
            if (anchor != null) {
                anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            }
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("TeleVip Next", url));
            }
            String label = !TextUtils.isEmpty(displayTitle) ? displayTitle : url;
            String msg = Translator.get(Keys.SettingsLinkCopied, label);
            if (toastSink != null) {
                toastSink.accept(msg);
            } else {
                AndroidHelpers.showToast(ctx.getApplicationContext(), msg);
            }
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    /**
     * Attaches a long-press listener to {@code view} that copies the deep link for {@code settingKey}.
     */
    public static void attachCopyLongClick(
            View view,
            Context ctx,
            String settingKey,
            String displayTitle,
            Consumer<String> toastSink) {
        if (view == null || settingKey == null || settingKey.isEmpty()) return;
        View.OnLongClickListener listener = v -> copySettingLink(ctx, v, settingKey, displayTitle, toastSink);
        bindLongClick(view, listener, false);
    }

    /**
     * Attaches a long-press listener to {@code view} (and its interactive leaf children such as
     * switches or chips) that copies the {@code Sheet.Option} deep link.
     */
    public static void attachCopyOptionLongClick(
            View view,
            Context ctx,
            String sheetKey,
            String optionKey,
            String displayTitle,
            Consumer<String> toastSink) {
        if (view == null || sheetKey == null || sheetKey.isEmpty() || optionKey == null || optionKey.isEmpty()) {
            return;
        }
        View.OnLongClickListener listener = v ->
                copySettingOptionLink(ctx, v, sheetKey, optionKey, displayTitle, toastSink);
        bindLongClick(view, listener, true);
    }

    private static void bindLongClick(View view, View.OnLongClickListener listener, boolean propagateToClickableChildren) {
        view.setTag(TAG_COPY_BOUND, Boolean.TRUE);
        view.setLongClickable(true);
        view.setOnLongClickListener(listener);
        if (propagateToClickableChildren && view instanceof ViewGroup) {
            attachToInteractiveDescendants((ViewGroup) view, listener);
        }
    }

    private static void attachToInteractiveDescendants(ViewGroup group, View.OnLongClickListener listener) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (Boolean.TRUE.equals(child.getTag(TAG_COPY_BOUND))) continue;
            if (child instanceof android.widget.EditText) continue;
            if (child.isClickable() || child.hasOnClickListeners()) {
                child.setLongClickable(true);
                child.setOnLongClickListener(listener);
            }
            if (child instanceof ViewGroup) {
                attachToInteractiveDescendants((ViewGroup) child, listener);
            }
        }
    }

    /**
     * Smoothly scrolls {@code scroll} so {@code target} lands comfortably at upper-center eye level,
     * then invokes {@code onArrived}. Yields immediately if the user drags the scroll view.
     */
    public static void smoothScrollToView(
            final ScrollView scroll,
            final View target,
            final ViewGroup container,
            boolean smooth,
            final Runnable onArrived) {
        if (scroll == null || target == null || container == null || !scroll.isAttachedToWindow()) {
            if (onArrived != null) onArrived.run();
            return;
        }
        cancelScrollAnimator(scroll);

        int relTop = computeRelativeTop(target, container);
        int viewportH = scroll.getHeight();
        int maxScroll = Math.max(0, container.getHeight() - viewportH);
        int minTopInset = AndroidHelpers.dp(scroll.getContext(), 20);
        int targetY = computeCenteredScrollY(relTop, target.getHeight(), viewportH, maxScroll, minTopInset);
        int startY = scroll.getScrollY();
        int delta = Math.abs(targetY - startY);

        if (!smooth || !areAnimatorsEnabled() || delta <= 4) {
            scroll.scrollTo(0, targetY);
            if (onArrived != null) onArrived.run();
            return;
        }

        float density = scroll.getResources().getDisplayMetrics().density;
        long duration = computeScrollDurationMs(delta, density);
        final int[] lastAppliedY = {startY};
        ValueAnimator anim = ValueAnimator.ofInt(startY, targetY);
        anim.setDuration(duration);
        anim.setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f));
        anim.addUpdateListener(a -> {
            if (!scroll.isAttachedToWindow()) {
                a.cancel();
                return;
            }
            if (Math.abs(scroll.getScrollY() - lastAppliedY[0]) > 16) {
                a.cancel();
                return;
            }
            int nextY = (Integer) a.getAnimatedValue();
            lastAppliedY[0] = nextY;
            scroll.scrollTo(0, nextY);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
                if (scroll.getTag(TAG_SCROLL_ANIMATOR) == animation) {
                    scroll.setTag(TAG_SCROLL_ANIMATOR, null);
                }
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (scroll.getTag(TAG_SCROLL_ANIMATOR) == animation) {
                    scroll.setTag(TAG_SCROLL_ANIMATOR, null);
                }
                if (!cancelled && onArrived != null && scroll.isAttachedToWindow()) {
                    onArrived.run();
                }
            }
        });
        scroll.setTag(TAG_SCROLL_ANIMATOR, anim);
        anim.start();
    }

    private static void cancelScrollAnimator(ScrollView scroll) {
        Object prev = scroll.getTag(TAG_SCROLL_ANIMATOR);
        if (prev instanceof ValueAnimator) {
            scroll.setTag(TAG_SCROLL_ANIMATOR, null);
            ((ValueAnimator) prev).cancel();
        }
    }

    private static int computeRelativeTop(View view, ViewGroup ancestor) {
        int top = 0;
        View current = view;
        while (current != null && current != ancestor) {
            top += current.getTop();
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return top;
    }

    /**
     * Pulses an unmistakable, rounded two-beat accent spotlight overlay over {@code target} after
     * deep-link or search navigation settles.
     */
    public static void pulseHighlightView(final View target, UiDesign.Palette p) {
        if (target == null || p == null || !target.isAttachedToWindow()) return;

        Object oldAnim = target.getTag(TAG_PULSE_ANIMATOR);
        if (oldAnim instanceof ValueAnimator) {
            ((ValueAnimator) oldAnim).cancel();
        }
        Object oldFallback = target.getTag(TAG_PULSE_FALLBACK_RUNNABLE);
        if (oldFallback instanceof Runnable) {
            MainThread.removeCallbacks((Runnable) oldFallback);
            target.setTag(TAG_PULSE_FALLBACK_RUNNABLE, null);
        }

        Object storedOrig = target.getTag(TAG_PULSE_ORIG_FG);
        if (storedOrig == null) {
            Drawable orig = target.getForeground();
            storedOrig = orig != null ? orig : NO_FG_MARKER;
            target.setTag(TAG_PULSE_ORIG_FG, storedOrig);
        }
        final Drawable prevFg = storedOrig == NO_FG_MARKER ? null : (Drawable) storedOrig;

        final Context ctx = target.getContext();
        final float radiusPx = AndroidHelpers.dp(ctx, 11f);
        final int strokePx = Math.max(2, AndroidHelpers.dp(ctx, 1.5f));
        final int maxFillAlpha = p.light ? 84 : 104;
        final int maxStrokeAlpha = p.light ? 195 : 220;
        final int accentR = Color.red(p.accentBlue);
        final int accentG = Color.green(p.accentBlue);
        final int accentB = Color.blue(p.accentBlue);

        final GradientDrawable overlay = new GradientDrawable();
        overlay.setShape(GradientDrawable.RECTANGLE);
        overlay.setCornerRadius(radiusPx);
        overlay.setColor(Color.argb(0, accentR, accentG, accentB));
        overlay.setStroke(strokePx, Color.argb(0, accentR, accentG, accentB));
        target.setForeground(overlay);

        if (!areAnimatorsEnabled()) {
            int fillA = Math.round(maxFillAlpha * 0.85f);
            int strokeA = Math.round(maxStrokeAlpha * 0.85f);
            overlay.setColor(Color.argb(fillA, accentR, accentG, accentB));
            overlay.setStroke(strokePx, Color.argb(strokeA, accentR, accentG, accentB));
            target.invalidate();
            Runnable clear = () -> {
                if (target.getTag(TAG_PULSE_FALLBACK_RUNNABLE) != null) {
                    target.setTag(TAG_PULSE_FALLBACK_RUNNABLE, null);
                    target.setTag(TAG_PULSE_ORIG_FG, null);
                    target.setForeground(prevFg);
                }
            };
            target.setTag(TAG_PULSE_FALLBACK_RUNNABLE, clear);
            MainThread.postDelayed(clear, PULSE_REDUCED_MOTION_HOLD_MS);
            return;
        }

        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(PULSE_TOTAL_DURATION_MS);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float intensity = computeHighlightPulseIntensity(t);
            int fillA = Math.max(0, Math.min(255, Math.round(maxFillAlpha * intensity)));
            int strokeA = Math.max(0, Math.min(255, Math.round(maxStrokeAlpha * intensity)));
            overlay.setColor(Color.argb(fillA, accentR, accentG, accentB));
            overlay.setStroke(strokePx, Color.argb(strokeA, accentR, accentG, accentB));
            target.invalidate();
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private void restore() {
                if (target.getTag(TAG_PULSE_ANIMATOR) == anim) {
                    target.setTag(TAG_PULSE_ANIMATOR, null);
                    target.setTag(TAG_PULSE_ORIG_FG, null);
                    target.setForeground(prevFg);
                }
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                restore();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                restore();
            }
        });
        target.setTag(TAG_PULSE_ANIMATOR, anim);
        anim.start();
    }

    // -------------------------------------------------------------------------
    // Pure, unit-testable animation & scroll math helpers
    // -------------------------------------------------------------------------

    static int computeCenteredScrollY(int relTop, int targetH, int viewportH, int maxScroll, int minTopInsetPx) {
        if (maxScroll <= 0) return 0;
        int desiredOffset = viewportH > 0
                ? Math.max(minTopInsetPx, (viewportH - Math.max(0, targetH)) / 3)
                : minTopInsetPx;
        int raw = relTop - desiredOffset;
        return Math.max(0, Math.min(maxScroll, raw));
    }

    static long computeScrollDurationMs(int distancePx, float density) {
        if (distancePx <= 0) return 180L;
        float d = Math.max(1f, density);
        long ms = Math.round(150f + distancePx / (4.5f * d));
        return Math.max(180L, Math.min(380L, ms));
    }

    /**
     * Evaluates the two-beat breathing spotlight curve over normalized progress {@code t in [0, 1]}.
     * Beat 1 rises to 1.0, dips softly to 0.28, Beat 2 rises to 0.92, then decays smoothly to 0.0.
     */
    static float computeHighlightPulseIntensity(float t) {
        if (t <= 0f || t >= 1f) return 0f;
        if (t < 0.12f) {
            return easeOutCubic(t / 0.12f);
        }
        if (t < 0.22f) {
            return 1f;
        }
        if (t < 0.40f) {
            float u = (t - 0.22f) / 0.18f;
            return 1f - 0.72f * easeInOutSine(u);
        }
        if (t < 0.52f) {
            float u = (t - 0.40f) / 0.12f;
            return 0.28f + 0.64f * easeOutCubic(u);
        }
        if (t < 0.64f) {
            return 0.92f;
        }
        float u = (t - 0.64f) / 0.36f;
        return 0.92f * (1f - easeOutCubic(u));
    }

    private static float easeOutCubic(float u) {
        float c = Math.max(0f, Math.min(1f, u));
        float inv = 1f - c;
        return 1f - inv * inv * inv;
    }

    private static float easeInOutSine(float u) {
        float c = Math.max(0f, Math.min(1f, u));
        return (float) (0.5 * (1.0 - Math.cos(Math.PI * c)));
    }

    private static boolean areAnimatorsEnabled() {
        try {
            return ValueAnimator.areAnimatorsEnabled();
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static String extractUrlArg(Object arg) {
        if (arg instanceof String) return (String) arg;
        if (arg instanceof Uri) return arg.toString();
        return null;
    }
}
