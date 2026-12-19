package com.magiii.televipnext.features.system;

import android.content.Context;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ai.hooks.AiVoiceSttHooks;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.magiii.televipnext.core.utils.MainThread;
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

    static final int SILENT_TL_ERROR_CODE = 406;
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

    private static final Set<String> SKIP_ERROR_EXPLAINER_RPCS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "TL_messages_readHistory",
            "TL_channels_readHistory",
            "TL_messages_readContents",
            "TL_messages_readMessageContents",
            "TL_messages_readMentions",
            "TL_messages_readReactions",
            "TL_messages_setTyping",
            "TL_account_updateStatus",
            "TL_updates_getDifference",
            "TL_updates_getChannelDifference",
            "TL_updates_getState"
    )));

    private static final String[] PERSONAL_PREMIUM_CANONICAL_NAMES = {
            "org.telegram.tgnet.tl.TL_account$updateEmojiStatus",
            "org.telegram.tgnet.tl.TL_account$updateColor",
            "org.telegram.tgnet.tl.TL_account$updatePersonalChannel",
            "org.telegram.tgnet.TLRPC$TL_messages_toggleDialogFilterTags",
            "org.telegram.tgnet.tl.TL_account$updateBusinessWorkHours",
            "org.telegram.tgnet.tl.TL_account$updateBusinessLocation",
            "org.telegram.tgnet.tl.TL_account$updateBusinessGreetingMessage",
            "org.telegram.tgnet.tl.TL_account$updateBusinessAwayMessage",
            "org.telegram.tgnet.tl.TL_account$updateBusinessIntro",
            "org.telegram.tgnet.tl.TL_account$toggleConnectedBotPaused",
            "org.telegram.tgnet.tl.TL_account$updateConnectedBot"
    };

    private static final String[] SKIP_ERROR_EXPLAINER_CANONICAL_NAMES = {
            ClassNames.TL_MESSAGES_READ_HISTORY,
            ClassNames.TL_CHANNELS_READ_HISTORY,
            ClassNames.TL_MESSAGES_READ_MESSAGE_CONTENTS,
            ClassNames.TL_MESSAGES_READ_MENTIONS,
            ClassNames.TL_MESSAGES_READ_REACTIONS,
            ClassNames.TL_MESSAGES_SET_TYPING
    };

    private static final class TlRule {
        final Class<?> cls;
        final String disc;

        TlRule(Class<?> cls, String disc) {
            this.cls = cls;
            this.disc = disc;
        }

        boolean matches(Object obj) {
            if (obj == null || cls == null || !cls.equals(obj.getClass())) return false;
            return disc == null || ClassLoad.matchesTlDiscriminator(obj, cls, disc);
        }
    }

    private static final class TlRuleCache {
        final Object epochRef;
        final List<TlRule> personalPremiumRules;
        final List<TlRule> skipErrorExplainerRules;

        TlRuleCache(Object epochRef, List<TlRule> personal, List<TlRule> skip) {
            this.epochRef = epochRef;
            this.personalPremiumRules = personal;
            this.skipErrorExplainerRules = skip;
        }
    }

    private static volatile boolean initialized = false;
    private static volatile long lastToastMs = 0L;
    private static volatile TlRuleCache cachedTlRules;

    private LocalPremiumServerGuard() {}

    public static synchronized void init() {
        if (initialized) return;
        OutgoingRpcPipeline.register("local_premium_server_guard", OutgoingRpcPipeline.PRIORITY_LOCAL_PREMIUM_GUARD, ctx -> {
            try {
                if (!isEnabled() || !TelePremium.isLocalPremiumEnabled() || ctx.request == null) {
                    return;
                }
                // Bail out before consulting account state for file-transfer/push non-generic connections.
                if (ctx.args != null && ctx.args.length > 7 && ctx.args[7] instanceof Integer
                        && ((((Integer) ctx.args[7]) & 1) == 0)) {
                    return;
                }
                if (TelePremium.isRealServerPremium(ctx.account)) {
                    return;
                }

                final Object origDelegate = ctx.getDelegate();
                String reqClassName = ctx.request.getClass().getName();
                TlRuleCache rules = getRuleCache();
                boolean isPersonal = matchesAnyRule(ctx.request, rules.personalPremiumRules)
                        || (!ClientManager.isTgnetObfuscated() && isServerOnlyPersonalPremiumRequest(reqClassName));
                if (isPersonal) {
                    ctx.cancelWithSyntheticId();
                    postRateLimitedToast(Translator.get(Keys.LocalPremiumServerOnlyToast));
                    if (origDelegate != null) {
                        final Object syntheticErr = createSyntheticPremiumError();
                        MainThread.post(() -> new RequestDelegate(origDelegate).run(null, syntheticErr));
                    }
                    return;
                }

                boolean shouldWrap = !TranslatorHooks.consumeSuppressPremiumGuard(ctx.request)
                        && !matchesAnyRule(ctx.request, rules.skipErrorExplainerRules)
                        && (ClientManager.isTgnetObfuscated() || shouldWrapDelegateForErrorExplainer(reqClassName));
                if (origDelegate != null && shouldWrap) {
                    final boolean isTranscribeReq = ClassLoad.isTlInstance(
                            ctx.request, ClassNames.TL_MESSAGES_TRANSCRIBE_AUDIO, "TL_messages_transcribeAudio");
                    final int reqAccount = ctx.account;
                    final Object reqObj = ctx.request;
                    Object wrapped = RequestDelegate.run((res, err) -> {
                        if (err != null) {
                            String errText = MappedReflect.getString(err, "TL_error", "text");
                            if (isPremiumServerRejection(errText)) {
                                postRateLimitedToast(Translator.get(
                                        Keys.LocalPremiumServerErrorToast,
                                        humanizePremiumError(errText)));
                                if (isTranscribeReq) {
                                    AiVoiceSttHooks.cancelNativeTranscribeForRpc(reqAccount, reqObj);
                                    return;
                                }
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
        initialized = true;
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

    static boolean shouldWrapDelegateForErrorExplainer(String rawClassName) {
        String normalized = normalizeTlTypeName(rawClassName);
        if (normalized.isEmpty()) return false;
        if (normalized.startsWith("TL_upload_") || normalized.startsWith("TL_ping")) {
            return false;
        }
        return !SKIP_ERROR_EXPLAINER_RPCS.contains(normalized);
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

    private static TlRuleCache getRuleCache() {
        Object cur = ObfuscationManager.peekCurrent();
        TlRuleCache cached = cachedTlRules;
        if (cached != null && cached.epochRef == cur) {
            return cached;
        }
        TlRuleCache built = new TlRuleCache(
                cur,
                buildRulesForNames(PERSONAL_PREMIUM_CANONICAL_NAMES),
                buildRulesForNames(SKIP_ERROR_EXPLAINER_CANONICAL_NAMES));
        cachedTlRules = built;
        return built;
    }

    private static List<TlRule> buildRulesForNames(String[] canonicalNames) {
        List<TlRule> rules = new ArrayList<>();
        for (String cn : canonicalNames) {
            String mapped = Obfuscate.getClassName(cn);
            String disc = Obfuscate.getTlDiscriminator(cn);
            if ((mapped != null && !mapped.equals(cn)) || disc != null) {
                Class<?> cls = ClassLoad.getClass(cn, Utils.classLoader, false);
                if (cls != null) {
                    rules.add(new TlRule(cls, disc));
                }
            }
        }
        return Collections.unmodifiableList(rules);
    }

    private static boolean matchesAnyRule(Object req, List<TlRule> rules) {
        for (int i = 0, n = rules.size(); i < n; i++) {
            if (rules.get(i).matches(req)) {
                return true;
            }
        }
        return false;
    }

    static boolean matchesPersonalPremiumRulesForTest(Object req) {
        return matchesAnyRule(req, getRuleCache().personalPremiumRules);
    }

    private static Object createSyntheticPremiumError() {
        return TLRPC.buildTlError(SILENT_TL_ERROR_CODE, "PREMIUM_ACCOUNT_REQUIRED");
    }

    private static void postRateLimitedToast(String msg) {
        if (msg == null || msg.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (now - lastToastMs < TOAST_COOLDOWN_MS) return;
        lastToastMs = now;
        MainThread.post(() -> {
            Context ctx = Utils.getCurrentActivity();
            if (ctx != null) {
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show();
            }
        });
    }
}
