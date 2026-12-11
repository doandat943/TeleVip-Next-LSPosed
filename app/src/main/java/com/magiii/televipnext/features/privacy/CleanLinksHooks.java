package com.magiii.televipnext.features.privacy;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiDialog;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runtime hooks for Clean Tracking Links &amp; Safe Link Preview across all 21 Telegram clients:
 * <ul>
 *     <li><b>Incoming open</b>: {@code Browser#openUrlCore}, {@code Browser#openInExternalBrowser},
 *         {@code Browser#openInTelegramBrowser} (guarded by re-entrancy depth counter + short-lived
 *         approved URL map for async Instant View callbacks).</li>
 *     <li><b>Outgoing send &amp; edit</b>: {@code SendMessagesHelper#sendMessage(SendMessageParams)}
 *         cleans message text, caption, {@code TL_messageEntityTextUrl#url}, and
 *         {@code TLRPC$WebPage#url}, remapping UTF-16 entity bounds while skipping code blocks.</li>
 *     <li><b>Clipboard copy (opt-in)</b>: {@code AndroidUtilities#addToClipboard(CharSequence)}
 *         cleans standalone single URLs without touching prose or code snippets.</li>
 * </ul>
 */
public final class CleanLinksHooks {

    private static final long APPROVED_URL_TTL_MS = 10_000L;

    private static final Object INIT_LOCK = new Object();
    private static volatile boolean initialized = false;

    private static final ThreadLocal<Integer> IN_OPEN_URL_CORE = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> BYPASS_PREVIEW = new ThreadLocal<>();
    private static final Map<String, Long> APPROVED_URLS = new ConcurrentHashMap<>();

    private static final ExecutorService RESOLVE_EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "TeleVipNext-LinkPreview");
        t.setDaemon(true);
        return t;
    });

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    private interface UrlAction {
        void open(String targetUrl);
    }

    private CleanLinksHooks() {}

    public static void init() {
        if (initialized) return;
        synchronized (INIT_LOCK) {
            if (initialized) return;
            initialized = true;
            try {
                installBrowserHooks();
                installOutgoingHook();
                installClipboardHook();
                installPasteHook();
                installNoAutoSignInHook();
            } catch (Throwable t) {
                initialized = false;
                Logger.e(t);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Incoming link opening & Safe Link Preview
    // -------------------------------------------------------------------------

    private static void installBrowserHooks() {
        Class<?> browserCls = ClassLoad.getClass(ClassNames.BROWSER, Utils.classLoader, false);
        if (browserCls == null) return;

        String coreName = Obfuscate.getMethodName("Browser", "openUrlCore");
        if (coreName != null && !coreName.isEmpty()) {
            XposedCompat.hookAllMethods(browserCls, coreName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 10
                            || !(param.args[0] instanceof Context)
                            || !(param.args[1] instanceof Uri)) {
                        return;
                    }
                    boolean proceedToOriginal = true;
                    try {
                        CleanLinksConfig.State cfg = CleanLinksConfig.load();
                        if (!cfg.enabled || Boolean.TRUE.equals(BYPASS_PREVIEW.get())) {
                            return;
                        }
                        Uri uri = (Uri) param.args[1];
                        String urlStr = uri != null ? uri.toString() : null;
                        if (urlStr == null || urlStr.isEmpty()) return;

                        if (consumeApprovedUrl(urlStr)) {
                            return;
                        }

                        if (cfg.safeLinkPreview && ShortLinkResolver.isShortLink(urlStr)) {
                            Activity act = resolveActivity((Context) param.args[0]);
                            if (act != null) {
                                final Object[] savedArgs = param.args.clone();
                                final Member targetMember = param.method;
                                proceedToOriginal = false;
                                param.setResult(null);
                                launchSafePreview(act, urlStr, cfg.cleanIncomingOpen, resolvedUrl -> {
                                    savedArgs[1] = Uri.parse(resolvedUrl);
                                    reinvokeStaticWithBypass(targetMember, savedArgs, resolvedUrl);
                                });
                                return;
                            }
                        }

                        if (cfg.cleanIncomingOpen) {
                            String cleaned = UrlCleaner.cleanUrlDetailed(urlStr, cfg.unwrapRedirects).url;
                            if (cleaned != null && !cleaned.equals(urlStr)) {
                                urlStr = cleaned;
                                param.args[1] = Uri.parse(cleaned);
                            }
                        }

                        if (cfg.openLinksExternally && shouldForceExternalBrowser(urlStr)) {
                            if (openViaExternalBrowser(browserCls, (Context) param.args[0], urlStr)) {
                                proceedToOriginal = false;
                                param.setResult(null);
                                return;
                            }
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    } finally {
                        if (proceedToOriginal) {
                            pushOpenUrlCoreDepth();
                        }
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length >= 10
                            && param.args[0] instanceof Context
                            && param.args[1] instanceof Uri) {
                        popOpenUrlCoreDepth();
                    }
                }
            });
        }

        String externalName = Obfuscate.getMethodName("Browser", "openInExternalBrowser");
        if (externalName != null && !externalName.isEmpty()) {
            XposedCompat.hookAllMethods(browserCls, externalName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 2
                            || !(param.args[0] instanceof Context)
                            || !(param.args[1] instanceof String)) {
                        return;
                    }
                    if (getOpenUrlCoreDepth() > 0 || Boolean.TRUE.equals(BYPASS_PREVIEW.get())) {
                        return;
                    }
                    handleDirectStringUrlHook(param, (Context) param.args[0], 1, Boolean.FALSE);
                }
            });
        }

        String tgBrowserName = Obfuscate.getMethodName("Browser", "openInTelegramBrowser");
        if (tgBrowserName != null && !tgBrowserName.isEmpty()) {
            XposedCompat.hookAllMethods(browserCls, tgBrowserName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0) return;
                    if (getOpenUrlCoreDepth() > 0 || Boolean.TRUE.equals(BYPASS_PREVIEW.get())) {
                        return;
                    }
                    int strIdx = -1;
                    Context ctx = null;
                    for (int i = 0; i < param.args.length; i++) {
                        if (ctx == null && param.args[i] instanceof Context) {
                            ctx = (Context) param.args[i];
                        }
                        if (strIdx < 0 && param.args[i] instanceof String) {
                            strIdx = i;
                        }
                    }
                    if (strIdx < 0) return;
                    handleDirectStringUrlHook(param, ctx, strIdx, null);
                }
            });
        }
    }

    private static void handleDirectStringUrlHook(
            BaseMethodHook.MethodHookParam param, Context ctx, int urlArgIdx, Object cancelReturnVal) {
        try {
            CleanLinksConfig.State cfg = CleanLinksConfig.load();
            if (!cfg.enabled) return;
            String urlStr = (String) param.args[urlArgIdx];
            if (urlStr == null || urlStr.isEmpty()) return;

            if (consumeApprovedUrl(urlStr)) return;

            if (cfg.safeLinkPreview && ShortLinkResolver.isShortLink(urlStr)) {
                Activity act = resolveActivity(ctx);
                if (act != null) {
                    final Object[] savedArgs = param.args.clone();
                    final Member targetMember = param.method;
                    param.setResult(cancelReturnVal);
                    launchSafePreview(act, urlStr, cfg.cleanIncomingOpen, resolvedUrl -> {
                        savedArgs[urlArgIdx] = resolvedUrl;
                        reinvokeStaticWithBypass(targetMember, savedArgs, resolvedUrl);
                    });
                    return;
                }
            }

            if (cfg.cleanIncomingOpen) {
                String cleaned = UrlCleaner.cleanUrlDetailed(urlStr, cfg.unwrapRedirects).url;
                if (cleaned != null && !cleaned.equals(urlStr)) {
                    param.args[urlArgIdx] = cleaned;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void reinvokeStaticWithBypass(Member member, Object[] args, String approvedUrl) {
        if (!(member instanceof Method)) return;
        Method method = (Method) member;
        method.setAccessible(true);
        markApprovedUrl(approvedUrl);
        BYPASS_PREVIEW.set(Boolean.TRUE);
        try {
            method.invoke(null, args);
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            BYPASS_PREVIEW.remove();
        }
    }

    // -------------------------------------------------------------------------
    // Safe Link Preview UI Dialog (Loading + Result with Security Warnings)
    // -------------------------------------------------------------------------

    private static void launchSafePreview(
            Activity activity, String shortUrl, boolean cleanTrackers, UrlAction onOpen) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog[] loadingRef = new Dialog[1];

        Runnable showLoading = () -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            boolean light = Theme.isLight();
            UiDesign.Palette p = UiDesign.Palette.of(light);

            LinearLayout box = new LinearLayout(activity);
            box.setOrientation(LinearLayout.HORIZONTAL);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setPadding(dp(activity, 4), dp(activity, 8), dp(activity, 4), dp(activity, 8));

            ProgressBar pb = new ProgressBar(activity);
            LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(dp(activity, 26), dp(activity, 26));
            pbLp.rightMargin = dp(activity, 14);
            box.addView(pb, pbLp);

            TextView tv = new TextView(activity);
            tv.setText(shortUrl);
            tv.setTextColor(p.textSecondary);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            tv.setMaxLines(3);
            box.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            loadingRef[0] = new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.SafeLinkPreviewExpanding))
                    .setView(box)
                    .setNegativeButton(Translator.get(Keys.Cancel), () -> cancelled.set(true))
                    .show();
            if (loadingRef[0] != null) {
                loadingRef[0].setOnCancelListener(d -> cancelled.set(true));
            }
        };

        if (Looper.myLooper() == Looper.getMainLooper()) {
            showLoading.run();
        } else {
            MainHandlerHolder.INSTANCE.post(showLoading);
        }

        RESOLVE_EXECUTOR.execute(() -> {
            ShortLinkResolver.ResolveResult res = ShortLinkResolver.resolve(shortUrl, cleanTrackers, cancelled);
            MainHandlerHolder.INSTANCE.post(() -> {
                if (loadingRef[0] != null) {
                    try {
                        loadingRef[0].dismiss();
                    } catch (Throwable ignored) {}
                }
                if (cancelled.get() || activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                showPreviewResultDialog(activity, res, onOpen);
            });
        });
    }

    private static void showPreviewResultDialog(
            Activity activity, ShortLinkResolver.ResolveResult res, UrlAction onOpen) {
        boolean light = Theme.isLight();
        boolean rtl = Translator.isRtl();
        UiDesign.Palette p = UiDesign.Palette.of(light);
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        String targetUrl = res.cleanedFinalUrl != null && !res.cleanedFinalUrl.isEmpty()
                ? res.cleanedFinalUrl
                : res.originalUrl;

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);

        // Short source line
        TextView fromLabel = new TextView(activity);
        fromLabel.setText(Translator.get(Keys.SafeLinkPreviewOriginal));
        fromLabel.setTextColor(p.textSecondary);
        fromLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        fromLabel.setTypeface(mediumTf);
        fromLabel.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        fromLabel.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        body.addView(fromLabel);

        TextView fromUrl = new TextView(activity);
        fromUrl.setText(res.originalUrl);
        fromUrl.setTextColor(p.textSecondary);
        fromUrl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        fromUrl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        fromUrl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams fromLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fromLp.bottomMargin = dp(activity, 10);
        body.addView(fromUrl, fromLp);

        // Destination card
        LinearLayout destCard = new LinearLayout(activity);
        destCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable destBg = new GradientDrawable();
        destBg.setCornerRadius(dp(activity, 12));
        destBg.setColor(p.accentSoft);
        destCard.setBackground(destBg);
        destCard.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));

        TextView destLabel = new TextView(activity);
        destLabel.setText(Translator.get(Keys.SafeLinkPreviewDestination));
        destLabel.setTextColor(p.accentBlue);
        destLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        destLabel.setTypeface(mediumTf);
        destLabel.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        destLabel.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        destCard.addView(destLabel);

        TextView destUrlTv = new TextView(activity);
        destUrlTv.setText(targetUrl);
        destUrlTv.setTextColor(p.textPrimary);
        destUrlTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        destUrlTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        destUrlTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams duLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        duLp.topMargin = dp(activity, 4);
        destCard.addView(destUrlTv, duLp);

        body.addView(destCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Meta info (redirect hops / stripped trackers)
        int hops = Math.max(0, res.chain.size() - 1);
        if (hops > 0 || res.strippedParamCount > 0) {
            StringBuilder meta = new StringBuilder();
            if (hops > 0) {
                meta.append(String.format(Translator.get(Keys.SafeLinkPreviewHops), hops));
            }
            if (res.strippedParamCount > 0) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(String.format(Translator.get(Keys.SafeLinkPreviewStripped), res.strippedParamCount));
            }
            TextView metaTv = new TextView(activity);
            metaTv.setText(meta.toString());
            metaTv.setTextColor(p.textSecondary);
            metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            metaTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            metaTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mLp.topMargin = dp(activity, 8);
            body.addView(metaTv, mLp);
        }

        // Security warning banner if suspicious
        if (res.hasSecurityWarning() || !res.success) {
            String warnText;
            if (res.blockedNonHttpScheme) {
                warnText = Translator.get(Keys.SafeLinkPreviewWarnScheme);
            } else if (res.hasPrivateOrLoopbackHost) {
                warnText = Translator.get(Keys.SafeLinkPreviewWarnPrivate);
            } else if (res.hasPunycodeHost) {
                warnText = Translator.get(Keys.SafeLinkPreviewWarnPunycode);
            } else {
                warnText = Translator.get(Keys.SafeLinkPreviewFailed);
            }
            TextView warnTv = new TextView(activity);
            warnTv.setText(warnText);
            warnTv.setTextColor(Color.rgb(229, 72, 77));
            warnTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            warnTv.setTypeface(mediumTf);
            warnTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            warnTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            GradientDrawable warnBg = new GradientDrawable();
            warnBg.setCornerRadius(dp(activity, 10));
            warnBg.setColor(Color.argb(26, 229, 72, 77));
            warnTv.setBackground(warnBg);
            warnTv.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8));
            LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wLp.topMargin = dp(activity, 8);
            body.addView(warnTv, wLp);
        }

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(body, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        UiDialog.Builder builder = new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.SafeLinkPreviewTitle))
                .setScrollableView(scroll)
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .setNeutralButton(Translator.get(Keys.SafeLinkPreviewCopy), () -> {
                    copyToClipboard(activity, targetUrl);
                    Toast.makeText(activity, Translator.get(Keys.SafeLinkPreviewCopied), Toast.LENGTH_SHORT).show();
                });

        if (!res.blockedNonHttpScheme) {
            builder.setPositiveButton(Translator.get(Keys.SafeLinkPreviewOpen), () -> onOpen.open(targetUrl));
        }
        builder.show();
    }

    // -------------------------------------------------------------------------
    // Outgoing message & edit cleaning
    // -------------------------------------------------------------------------

    private static void installOutgoingHook() {
        Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (smhCls == null || paramsCls == null) return;

        String methodName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageParams");
        Method target = ReflectHelper.findMethodExactIfExists(smhCls, methodName, paramsCls);
        if (target == null && !"sendMessage".equals(methodName)) {
            target = ReflectHelper.findMethodExactIfExists(smhCls, "sendMessage", paramsCls);
        }
        if (target == null) return;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                CleanLinksConfig.State cfg = CleanLinksConfig.load();
                if (!cfg.enabled || (!cfg.cleanOutgoingSend && !cfg.fixLinkPreviews)
                        || param.args == null || param.args.length == 0 || param.args[0] == null) {
                    return;
                }
                try {
                    cleanOutgoingSendParams(param.args[0], cfg);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void cleanOutgoingSendParams(Object paramsObj, CleanLinksConfig.State cfg) {
        Object rawEntitiesObj = readMappedObject(paramsObj, "SendMessageParams", "entities");
        List<?> entities = (rawEntitiesObj instanceof List<?>) ? (List<?>) rawEntitiesObj : null;

        if (cfg.cleanOutgoingSend) {
            // 1. Clean text message (or caption when message is empty) and remap entity offsets
            String message = readMappedString(paramsObj, "SendMessageParams", "message");
            String caption = readMappedString(paramsObj, "SendMessageParams", "caption");

            if (message != null && !message.isEmpty()) {
                List<UrlCleaner.EntityRange> ranges = extractEntityRanges(entities);
                UrlCleaner.TextCleanResult res = UrlCleaner.cleanTextAndRemapEntities(message, ranges);
                if (res.changed) {
                    writeMappedObject(paramsObj, "SendMessageParams", "message", res.text);
                    applyRemappedRanges(entities, ranges);
                }
            } else if (caption != null && !caption.isEmpty()) {
                List<UrlCleaner.EntityRange> ranges = extractEntityRanges(entities);
                UrlCleaner.TextCleanResult res = UrlCleaner.cleanTextAndRemapEntities(caption, ranges);
                if (res.changed) {
                    writeMappedObject(paramsObj, "SendMessageParams", "caption", res.text);
                    applyRemappedRanges(entities, ranges);
                }
            }

            // 2. Clean URLs inside TL_messageEntityTextUrl entities
            if (entities != null) {
                for (Object ent : entities) {
                    if (ent == null) continue;
                    if (ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_TEXT_URL, "TL_messageEntityTextUrl")) {
                        String entUrl = readMappedString(ent, "TLRPC$MessageEntity", "url");
                        if (entUrl != null && !entUrl.isEmpty()) {
                            String cleaned = UrlCleaner.cleanUrlDetailed(entUrl, cfg.unwrapRedirects).url;
                            if (cleaned != null && !cleaned.equals(entUrl)) {
                                writeMappedObject(ent, "TLRPC$MessageEntity", "url", cleaned);
                            }
                        }
                    }
                }
            }
            // 3. Clean attached WebPage preview URL so Telegram generates a clean link preview
            Object webPage = readMappedObject(paramsObj, "SendMessageParams", "webPage");
            if (webPage != null) {
                String wpUrl = readMappedString(webPage, "TLRPC$WebPage", "url");
                if (wpUrl != null && !wpUrl.isEmpty()) {
                    String cleaned = UrlCleaner.cleanUrlDetailed(wpUrl, cfg.unwrapRedirects).url;
                    if (cleaned != null && !cleaned.equals(wpUrl)) {
                        writeMappedObject(webPage, "TLRPC$WebPage", "url", cleaned);
                    }
                }
            }
        }

        // 4. Optional Social Link Preview Fixer (skip secret chats via Telegram's encrypted dialog bitmask)
        if (cfg.fixLinkPreviews) {
            long peer = MappedReflect.getLong(paramsObj, "SendMessageParams", "peer");
            if (!isSecretChatDialogId(peer)) {
                List<LinkPreviewFixer.Rule> rules = LinkPreviewFixer.parseRules(cfg.linkPreviewRules);
                if (!rules.isEmpty()) {
                    for (String fieldKey : new String[]{"message", "caption"}) {
                        String curText = readMappedString(paramsObj, "SendMessageParams", fieldKey);
                        if (curText == null || curText.isEmpty()) continue;
                        List<?> ents = null;
                        Object rawEnts = readMappedObject(paramsObj, "SendMessageParams", "entities");
                        if (rawEnts instanceof List) ents = (List<?>) rawEnts;
                        List<UrlCleaner.EntityRange> ranges = extractEntityRanges(ents);
                        UrlCleaner.TextCleanResult fixed =
                                LinkPreviewFixer.rewriteTextAndRemapEntities(curText, ranges, rules);
                        if (fixed.changed) {
                            writeMappedObject(paramsObj, "SendMessageParams", fieldKey, fixed.text);
                            applyRemappedRanges(ents, ranges);
                        }
                    }
                }
            }
        }
    }

    private static void installPasteHook() {
        try {
            Method menuM = ReflectHelper.findMethodExactIfExists(TextView.class, "onTextContextMenuItem", int.class);
            if (menuM == null) return;
            HMethod.hookMethod(menuM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) return;
                    int id = (Integer) param.args[0];
                    if (id != android.R.id.paste && id != android.R.id.pasteAsPlainText) return;
                    if (!(param.thisObject instanceof TextView)) return;
                    CleanLinksConfig.State cfg = CleanLinksConfig.load();
                    if (!cfg.enabled || !cfg.cleanOnPaste) return;
                    try {
                        TextView tv = (TextView) param.thisObject;
                        ClipboardManager cm = (ClipboardManager) tv.getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm == null || !cm.hasPrimaryClip()) return;
                        ClipData clip = cm.getPrimaryClip();
                        if (clip == null || clip.getItemCount() == 0) return;
                        CharSequence raw = clip.getItemAt(0).coerceToText(tv.getContext());
                        if (raw == null) return;
                        String cleaned = UrlCleaner.cleanStandaloneUrl(raw);
                        if (cleaned != null && !cleaned.equals(raw.toString())) {
                            cm.setPrimaryClip(ClipData.newPlainText("url", cleaned));
                        }
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void installNoAutoSignInHook() {
        Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
        if (cmCls == null) return;
        Class<?>[] expectedTypes = new Class[]{
                ClassLoad.getClass(ClassNames.TL_OBJECT),
                ClassLoad.getClass(ClassNames.REQUEST_DELEGATE),
                ClassLoad.getClass(ClassNames.REQUEST_DELEGATE_TIMESTAMP),
                ClassLoad.getClass(ClassNames.QUICK_ACK_DELEGATE),
                ClassLoad.getClass(ClassNames.WRITE_TO_SOCKET_DELEGATE),
                int.class, int.class, int.class, boolean.class, int.class
        };
        HMethod.hookMethod(
                cmCls,
                Obfuscate.getMethodName("ConnectionsManager", "sendRequestInternal"),
                com.magiii.televipnext.obfuscate.ArgsResolver.merge("sendRequestInternal", expectedTypes, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
                        CleanLinksConfig.State cfg = CleanLinksConfig.load();
                        if (!cfg.enabled || !cfg.noTelegramAutoSignIn) return;
                        Object req = param.args[0];
                        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_REQUEST_URL_AUTH, "TL_messages_requestUrlAuth")
                                || ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_ACCEPT_URL_AUTH, "TL_messages_acceptUrlAuth")) {
                            param.setResult(null);
                        }
                    }
                }));
    }

    /**
     * Telegram encodes secret (encrypted) chat dialog IDs with bit 62 set and sign bit clear
     * ({@code 0x4000000000000000L | (chatId & 0xFFFFFFFFL)}). Modern user IDs {@code >= 2^32}
     * do not have bit 62 set and must NOT be classified as secret chats.
     */
    public static boolean isSecretChatDialogId(long dialogId) {
        return (dialogId & 0x4000000000000000L) != 0L
                && (dialogId & 0x8000000000000000L) == 0L;
    }

    /**
     * Returns {@code true} when an HTTP(S) URL is an ordinary external web page (never Telegram
     * deep links, sign-in OAuth, Fragment, or payment hosts) eligible for external-browser routing.
     */
    public static boolean shouldForceExternalBrowser(String url) {
        if (url == null || url.isEmpty()) return false;
        int schemeEnd;
        if (url.regionMatches(true, 0, "https://", 0, 8)) schemeEnd = 8;
        else if (url.regionMatches(true, 0, "http://", 0, 7)) schemeEnd = 7;
        else return false;
        String host = UrlCleaner.extractHost(url, schemeEnd);
        if (host == null || host.isEmpty()) return false;
        if (UrlCleaner.matchesDomain(host, "t.me")
                || UrlCleaner.matchesDomain(host, "telegram.org")
                || UrlCleaner.matchesDomain(host, "telegram.me")
                || UrlCleaner.matchesDomain(host, "telegram.dog")
                || UrlCleaner.matchesDomain(host, "tx.me")
                || UrlCleaner.matchesDomain(host, "fragment.com")) {
            return false;
        }
        return true;
    }

    private static boolean openViaExternalBrowser(Class<?> browserCls, Context ctx, String url) {
        if (ctx == null || url == null || url.isEmpty()) return false;
        Method m = findExternalBrowserMethod(browserCls);
        if (m != null) {
            try {
                m.setAccessible(true);
                BYPASS_PREVIEW.set(Boolean.TRUE);
                int pc = m.getParameterCount();
                if (pc == 4) {
                    m.invoke(null, ctx, url, Boolean.FALSE, null);
                } else if (pc == 3) {
                    m.invoke(null, ctx, url, Boolean.FALSE);
                } else {
                    m.invoke(null, ctx, url);
                }
                return true;
            } catch (Throwable ignored) {
            } finally {
                BYPASS_PREVIEW.remove();
            }
        }
        // Fallback when R8 renames/inlines all Browser.openInExternalBrowser overloads
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            if (!(ctx instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            ctx.startActivity(intent);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static Method findExternalBrowserMethod(Class<?> browserCls) {
        if (browserCls == null) return null;
        String extName = Obfuscate.getMethodName("Browser", "openInExternalBrowser");
        String[] candidates = (extName != null && !extName.isEmpty() && !"openInExternalBrowser".equals(extName))
                ? new String[]{extName, "openInExternalBrowser"}
                : new String[]{"openInExternalBrowser"};
        for (String name : candidates) {
            Method m4 = ReflectHelper.findMethodExactIfExists(
                    browserCls, name, Context.class, String.class, boolean.class, String.class);
            if (m4 != null && Modifier.isStatic(m4.getModifiers())) return m4;
            Method m3 = ReflectHelper.findMethodExactIfExists(
                    browserCls, name, Context.class, String.class, boolean.class);
            if (m3 != null && Modifier.isStatic(m3.getModifiers())) return m3;
            Method m2 = ReflectHelper.findMethodExactIfExists(
                    browserCls, name, Context.class, String.class);
            if (m2 != null && Modifier.isStatic(m2.getModifiers())) return m2;
        }
        return null;
    }

    private static List<UrlCleaner.EntityRange> extractEntityRanges(List<?> entities) {
        if (entities == null || entities.isEmpty()) return new ArrayList<>();
        List<UrlCleaner.EntityRange> out = new ArrayList<>(entities.size());
        for (int i = 0; i < entities.size(); i++) {
            Object ent = entities.get(i);
            if (ent == null) continue;
            int offset = readMappedInt(ent, "TLRPC$MessageEntity", "offset");
            int length = readMappedInt(ent, "TLRPC$MessageEntity", "length");
            boolean isCode = ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_CODE, "TL_messageEntityCode")
                    || ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_PRE, "TL_messageEntityPre");
            out.add(new UrlCleaner.EntityRange(i, offset, length, isCode));
        }
        return out;
    }

    private static void applyRemappedRanges(List<?> entities, List<UrlCleaner.EntityRange> ranges) {
        if (entities == null || ranges == null) return;
        for (UrlCleaner.EntityRange r : ranges) {
            if (r.index < 0 || r.index >= entities.size()) continue;
            Object ent = entities.get(r.index);
            if (ent == null) continue;
            writeMappedInt(ent, "TLRPC$MessageEntity", "offset", r.offset);
            writeMappedInt(ent, "TLRPC$MessageEntity", "length", r.length);
        }
    }

    // -------------------------------------------------------------------------
    // Opt-in Clipboard Cleaning (standalone single URL only)
    // -------------------------------------------------------------------------

    private static void installClipboardHook() {
        Class<?> auCls = ClassLoad.getClass(ClassNames.ANDROID_UTILITIES, Utils.classLoader, false);
        if (auCls == null) return;
        String methodName = Obfuscate.getMethodName("AndroidUtilities", "addToClipboard");
        Method m = ReflectHelper.findMethodExactIfExists(auCls, methodName, CharSequence.class);
        if (m == null && !"addToClipboard".equals(methodName)) {
            m = ReflectHelper.findMethodExactIfExists(auCls, "addToClipboard", CharSequence.class);
        }
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                CleanLinksConfig.State cfg = CleanLinksConfig.load();
                if (!cfg.enabled || !cfg.cleanClipboardCopy
                        || param.args == null || param.args.length == 0
                        || !(param.args[0] instanceof CharSequence)) {
                    return;
                }
                CharSequence raw = (CharSequence) param.args[0];
                String cleaned = UrlCleaner.cleanStandaloneUrl(raw);
                if (cleaned != null && !cleaned.equals(raw.toString())) {
                    param.args[0] = cleaned;
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    static int getOpenUrlCoreDepth() {
        Integer d = IN_OPEN_URL_CORE.get();
        return d != null ? d : 0;
    }

    static void pushOpenUrlCoreDepth() {
        IN_OPEN_URL_CORE.set(getOpenUrlCoreDepth() + 1);
    }

    static void popOpenUrlCoreDepth() {
        int next = getOpenUrlCoreDepth() - 1;
        if (next <= 0) {
            IN_OPEN_URL_CORE.remove();
        } else {
            IN_OPEN_URL_CORE.set(next);
        }
    }

    private static void markApprovedUrl(String url) {
        if (url == null || url.isEmpty()) return;
        long now = System.currentTimeMillis();
        pruneExpiredApprovals(now);
        APPROVED_URLS.put(url, now + APPROVED_URL_TTL_MS);
    }

    private static boolean consumeApprovedUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        long now = System.currentTimeMillis();
        Long exp = APPROVED_URLS.get(url);
        if (exp == null) return false;
        if (exp >= now) {
            // Keep alive briefly for async Instant View callback re-entering openUrlCore
            return true;
        }
        APPROVED_URLS.remove(url);
        return false;
    }

    private static void pruneExpiredApprovals(long now) {
        if (APPROVED_URLS.size() < 16) return;
        Iterator<Map.Entry<String, Long>> it = APPROVED_URLS.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() < now) {
                it.remove();
            }
        }
    }

    private static Activity resolveActivity(Context ctx) {
        if (ctx instanceof Activity) {
            Activity a = (Activity) ctx;
            if (!a.isFinishing() && !a.isDestroyed()) return a;
        }
        Activity cur = Utils.getCurrentActivity();
        if (cur != null && !cur.isFinishing() && !cur.isDestroyed()) return cur;
        return null;
    }

    private static void copyToClipboard(Context ctx, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("url", text));
            }
        } catch (Throwable ignored) {}
    }

    private static int dp(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    private static Object readMappedObject(Object obj, String classKey, String rawField) {
        return MappedReflect.getObject(obj, classKey, rawField);
    }

    private static String readMappedString(Object obj, String classKey, String rawField) {
        return MappedReflect.getString(obj, classKey, rawField);
    }

    private static int readMappedInt(Object obj, String classKey, String rawField) {
        return MappedReflect.getInt(obj, classKey, rawField);
    }

    private static void writeMappedObject(Object obj, String classKey, String rawField, Object val) {
        MappedReflect.setObject(obj, classKey, rawField, val);
    }

    private static void writeMappedInt(Object obj, String classKey, String rawField, int val) {
        MappedReflect.setInt(obj, classKey, rawField, val);
    }
}
