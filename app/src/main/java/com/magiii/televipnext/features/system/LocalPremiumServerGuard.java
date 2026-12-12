package com.magiii.televipnext.features.system;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.hooks.OutgoingRpcPipeline;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.tgnet.RequestDelegate;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Prevents server-only Local Premium RPC rejections from showing confusing native
 * {@code "Unknown error"} dialogs while Local Premium is enabled on a non-Premium account.
 * <ul>
 *     <li><b>Pre-flight guard:</b> short-circuits personal server-only Premium requests (emoji status,
 *     profile color, personal channel, folder tags, Telegram Business) with a clean
 *     {@code PREMIUM_ACCOUNT_REQUIRED} synthetic {@code TL_error} and toast. Channel boost RPCs and
 *     story uploads are intentionally NOT blocked here.</li>
 *     <li><b>Universal error explainer:</b> wraps non-null {@code RequestDelegate}s to surface a clear
 *     toast whenever Telegram returns a server-side Premium limit/requirement {@code TL_error}, while
 *     always forwarding the original response/error to Telegram's callback.</li>
 * </ul>
 */
public final class LocalPremiumServerGuard {

    private static final long TOAST_COOLDOWN_MS = 2_500L;

    private static final Set<String> SERVER_ONLY_PERSONAL_RPCS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "TL_account_updateEmojiStatus",
            "TL_account_updateColor",
            "TL_account_updatePersonalChannel",
            "TL_messages_toggleDialogFilterTags",
            "TL_account_updateBusinessWorkHours",
            "TL_account_updateBusinessLocation",
            "TL_account_updateBusinessGreetingMessage",
            "TL_account_updateBusinessAwayMessage",
            "TL_account_updateBusinessIntro",
            "TL_account_toggleConnectedBotPaused",
            "TL_account_updateConnectedBot"
    )));

    private static final Set<String> PREMIUM_REJECTION_CODES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "PREMIUM_ACCOUNT_REQUIRED",
            "USER_PREMIUM_REQUIRED",
            "PREMIUM_CURRENTLY_UNAVAILABLE",
            "STORIES_TOO_MUCH",
            "STORY_PERIOD_INVALID",
            "STORY_CAPTION_TOO_LONG",
            "DIALOG_FILTERS_TOO_MUCH",
            "PINNED_DIALOGS_TOO_MUCH",
            "SAVED_DIALOGS_TOO_MUCH",
            "REACTIONS_TOO_MANY",
            "CHATS_TOO_MUCH",
            "CHANNELS_TOO_MUCH",
            "FOLDERS_TOO_MUCH",
            "FILTERS_TOO_MUCH",
            "ABOUT_TOO_LONG",
            "MESSAGE_TOO_LONG"
    )));

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    private static volatile boolean initialized = false;
    private static volatile long lastToastMs = 0L;

    private LocalPremiumServerGuard() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        OutgoingRpcPipeline.register("local_premium_server_guard", OutgoingRpcPipeline.PRIORITY_LOCAL_PREMIUM_GUARD, ctx -> {
            try {
                if (!isEnabled() || !TelePremium.isLocalPremiumEnabled() || ctx.request == null) {
                    return;
                }
                if (TelePremium.isRealServerPremium(ctx.account)) {
                    return;
                }

                final Object origDelegate = ctx.getDelegate();
                String reqClassName = ctx.request.getClass().getName();
                if (isServerOnlyPersonalPremiumRequest(reqClassName)) {
                    ctx.cancelWithSyntheticId();
                    postRateLimitedToast(Translator.get(Keys.LocalPremiumServerOnlyToast));
                    if (origDelegate != null) {
                        Object syntheticErr = createSyntheticPremiumError();
                        new RequestDelegate(origDelegate).run(null, syntheticErr);
                    }
                    return;
                }

                if (origDelegate != null) {
                    Object wrapped = RequestDelegate.run((res, err) -> {
                        if (err != null) {
                            String errText = MappedReflect.getString(err, "TL_error", "text");
                            if (isPremiumServerRejection(errText)) {
                                postRateLimitedToast(Translator.get(
                                        Keys.LocalPremiumServerErrorToast,
                                        humanizePremiumError(errText)));
                            }
                        }
                        new RequestDelegate(origDelegate).run(res, err);
                    });
                    if (wrapped != null) {
                        ctx.setDelegate(wrapped);
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    public static boolean isEnabled() {
        if (ConfigManager.localPremiumServerGuard != null) {
            return ConfigManager.localPremiumServerGuard.isEnable();
        }
        return !ConfigPreferences.contains(Keys.LocalPremiumServerGuard)
                || ConfigPreferences.getBoolean(Keys.LocalPremiumServerGuard);
    }

    // -------------------------------------------------------------------------
    // Pure-Java classifiers & formatters
    // -------------------------------------------------------------------------

    static String normalizeTlTypeName(String rawClassName) {
        if (rawClassName == null || rawClassName.trim().isEmpty()) return "";
        String tail = rawClassName.trim();
        int lastDot = tail.lastIndexOf('.');
        if (lastDot >= 0 && lastDot + 1 < tail.length()) {
            tail = tail.substring(lastDot + 1);
        }
        if (tail.startsWith("TLRPC$")) {
            tail = tail.substring("TLRPC$".length());
        }
        return tail.replace('$', '_');
    }

    public static boolean isServerOnlyPersonalPremiumRequest(String rawClassName) {
        String normalized = normalizeTlTypeName(rawClassName);
        if (normalized.isEmpty()) return false;
        return SERVER_ONLY_PERSONAL_RPCS.contains(normalized);
    }

    public static boolean isPremiumServerRejection(String errorText) {
        if (errorText == null || errorText.trim().isEmpty()) return false;
        String upper = errorText.trim().toUpperCase(Locale.ROOT);
        if (PREMIUM_REJECTION_CODES.contains(upper)) {
            return true;
        }
        return upper.contains("PREMIUM_ACCOUNT_REQUIRED")
                || upper.contains("USER_PREMIUM_REQUIRED")
                || upper.endsWith("_TOO_MUCH")
                || upper.equals("STORIES_TOO_MUCH");
    }

    public static String humanizePremiumError(String errorText) {
        if (errorText == null || errorText.trim().isEmpty()) {
            return "PREMIUM_ACCOUNT_REQUIRED";
        }
        return errorText.trim();
    }

    // -------------------------------------------------------------------------
    // Runtime helpers
    // -------------------------------------------------------------------------

    private static Object createSyntheticPremiumError() {
        try {
            Class<?> errCls = ClassLoad.getClass(ClassNames.TL_ERROR, Utils.classLoader, false);
            if (errCls == null) return null;
            Object err = errCls.newInstance();
            MappedReflect.setInt(err, "TL_error", "code", 403);
            MappedReflect.setObject(err, "TL_error", "text", "PREMIUM_ACCOUNT_REQUIRED");
            return err;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void postRateLimitedToast(String msg) {
        if (msg == null || msg.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (now - lastToastMs < TOAST_COOLDOWN_MS) return;
        lastToastMs = now;
        MainHandlerHolder.INSTANCE.post(() -> {
            Context ctx = Utils.getCurrentActivity();
            if (ctx != null) {
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show();
            }
        });
    }
}
