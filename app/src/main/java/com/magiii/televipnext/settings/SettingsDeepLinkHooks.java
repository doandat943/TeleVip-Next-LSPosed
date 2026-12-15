package com.magiii.televipnext.settings;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.View;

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
 * {@code LaunchActivity} intents) and provides unified long-press copy-link and highlight-pulse UI
 * helpers shared across Settings rows, entry cards, search results, and Credits rows.
 */
public final class SettingsDeepLinkHooks {

    private static final long DEDUP_WINDOW_MS = 500L;
    private static final int TAG_PULSE_ANIMATOR = 0x5456_5411;
    private static final int TAG_PULSE_ORIG_FG = 0x5456_5412;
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
     * @return the normalized setting key if consumed, or {@code null} if not a settings deep link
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
     * Dispatches navigation to a parsed setting key on the main thread with 500ms deduplication.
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
     * Copies the canonical TeleVip Next deep link for {@code settingKey} to the system clipboard,
     * triggers long-press haptics, and displays a localized confirmation toast.
     */
    public static boolean copySettingLink(
            Context ctx,
            View anchor,
            String settingKey,
            String displayTitle,
            Consumer<String> toastSink) {
        String url = SettingsDeepLink.buildUrl(settingKey);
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
        view.setLongClickable(true);
        view.setOnLongClickListener(v -> copySettingLink(ctx, v, settingKey, displayTitle, toastSink));
    }

    /**
     * Pulses a subtle accent highlight overlay over a target row/card after deep-link navigation.
     */
    public static void pulseHighlightView(final View target, UiDesign.Palette p) {
        if (target == null || p == null) return;
        Object oldAnim = target.getTag(TAG_PULSE_ANIMATOR);
        if (oldAnim instanceof ValueAnimator) {
            ((ValueAnimator) oldAnim).cancel();
        }
        Object storedOrig = target.getTag(TAG_PULSE_ORIG_FG);
        if (storedOrig == null) {
            Drawable orig = target.getForeground();
            storedOrig = orig != null ? orig : NO_FG_MARKER;
            target.setTag(TAG_PULSE_ORIG_FG, storedOrig);
        }
        final Drawable prevFg = storedOrig == NO_FG_MARKER ? null : (Drawable) storedOrig;
        int startAlpha = p.light ? 56 : 78;
        final ColorDrawable overlay = new ColorDrawable(Color.argb(
                startAlpha,
                Color.red(p.accentBlue),
                Color.green(p.accentBlue),
                Color.blue(p.accentBlue)));
        target.setForeground(overlay);

        ValueAnimator anim = ValueAnimator.ofInt(startAlpha, 0);
        anim.setStartDelay(160);
        anim.setDuration(750);
        anim.addUpdateListener(a -> overlay.setAlpha((Integer) a.getAnimatedValue()));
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

    private static String extractUrlArg(Object arg) {
        if (arg instanceof String) return (String) arg;
        if (arg instanceof Uri) return arg.toString();
        return null;
    }
}
