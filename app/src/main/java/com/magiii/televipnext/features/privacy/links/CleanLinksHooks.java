package com.magiii.televipnext.features.privacy.links;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.CharacterStyle;
import android.text.style.URLSpan;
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
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;
import com.magiii.televipnext.xposed.pipelines.SendMessagePipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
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
    private static final ThreadLocal<Boolean> BYPASS_MISMATCH = new ThreadLocal<>();
    private static final Map<String, Long> APPROVED_URLS = new ConcurrentHashMap<>();
    private static final Map<String, Long> APPROVED_MISMATCH_URLS = new ConcurrentHashMap<>();

    private static final ExecutorService RESOLVE_EXECUTOR =
            ModuleStorage.newTimeoutDaemonPool(4, 45L, "TeleVipNext-CleanLinks-");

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
                installLinkMismatchHook();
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
                            Activity act = AndroidHelpers.resolveActivityOrCurrent((Context) param.args[0]);
                            if (act != null) {
                                final Object[] savedArgs = param.args.clone();
                                final Member targetMember = param.method;
                                proceedToOriginal = false;
                                param.setResult(null);
                                launchSafePreview(act, urlStr, cfg.cleanIncomingOpen, cfg.unwrapRedirects, resolvedUrl -> {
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
                Activity act = AndroidHelpers.resolveActivityOrCurrent(ctx);
                if (act != null) {
                    final Object[] savedArgs = param.args.clone();
                    final Member targetMember = param.method;
                    param.setResult(cancelReturnVal);
                    launchSafePreview(act, urlStr, cfg.cleanIncomingOpen, cfg.unwrapRedirects, resolvedUrl -> {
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

    // -------------------------------------------------------------------------
    // Phishing / Mismatched Hyperlink Warning (ChatMessageCellDelegate#didPressUrl)
    // -------------------------------------------------------------------------

    private static void installLinkMismatchHook() {
        Class<?> delCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL_DELEGATE, Utils.classLoader, false);
        if (delCls == null) return;
        String methodName = Obfuscate.getMethodName("ChatActivity$ChatMessageCellDelegate", "didPressUrl");
        if (methodName == null || methodName.isEmpty()) return;

        XposedCompat.hookAllMethods(delCls, methodName, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    if (param.args == null || param.args.length < 3 || param.thisObject == null) return;
                    if (!(param.args[1] instanceof CharacterStyle)) return;
                    // 3-arg: (ChatMessageCell, CharacterStyle, boolean longPress)
                    // 4-arg (Telegraph): (ChatMessageCell, CharacterStyle, String url, boolean longPress)
                    boolean longPress;
                    String explicitUrl = null;
                    if (param.args.length == 3 && param.args[2] instanceof Boolean) {
                        longPress = (Boolean) param.args[2];
                    } else if (param.args.length == 4 && param.args[3] instanceof Boolean) {
                        longPress = (Boolean) param.args[3];
                        if (param.args[2] instanceof String) {
                            explicitUrl = (String) param.args[2];
                        }
                    } else {
                        return;
                    }
                    if (longPress) return;

                    CleanLinksConfig.State cfg = CleanLinksConfig.load();
                    if (!cfg.enabled || !cfg.warnMismatchedLinks || Boolean.TRUE.equals(BYPASS_MISMATCH.get())) {
                        return;
                    }

                    CharacterStyle span = (CharacterStyle) param.args[1];
                    String targetUrl = explicitUrl;
                    if ((targetUrl == null || targetUrl.isEmpty()) && span instanceof URLSpan) {
                        targetUrl = ((URLSpan) span).getURL();
                    }
                    if (targetUrl == null || targetUrl.isEmpty()) return;

                    // Ignore internal non-URL spans (@mentions, #hashtags, /botcommands) unless BiDi chars appear
                    if (!isCheckableLinkTarget(targetUrl) && !LinkMismatchDetector.containsBidiControl(targetUrl)) {
                        return;
                    }

                    if (consumeMismatchApprovedUrl(targetUrl)) return;

                    String displayedText = extractDisplayedSpanText(param.args[0], span, targetUrl);
                    LinkMismatchDetector.CheckResult res = LinkMismatchDetector.check(displayedText, targetUrl);
                    if (!res.suspicious) return;

                    Activity act = resolveCellActivity(param.args[0]);
                    if (act == null || act.isFinishing() || act.isDestroyed()) return;

                    final Object targetObj = param.thisObject;
                    final Object[] savedArgs = param.args.clone();
                    final Member targetMember = param.method;
                    final String approvedRaw = targetUrl;
                    final String displayOpenUrl = cfg.cleanIncomingOpen
                            ? UrlCleaner.cleanUrlDetailed(targetUrl, cfg.unwrapRedirects).url
                            : targetUrl;

                    param.setResult(null);
                    showLinkMismatchDialog(act, res, displayOpenUrl, () -> {
                        reinvokeInstanceWithBypass(targetMember, targetObj, savedArgs, approvedRaw);
                    });
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static boolean isCheckableLinkTarget(String url) {
        String lower = url.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("http://")
                || lower.startsWith("https://")
                || lower.startsWith("tg://")
                || lower.startsWith("mailto:")
                || lower.startsWith("javascript:")
                || lower.startsWith("intent:");
    }

    private static Activity resolveCellActivity(Object cellObj) {
        if (cellObj instanceof View) {
            Activity act = AndroidHelpers.resolveActivityOrCurrent(((View) cellObj).getContext());
            if (act != null) return act;
        }
        return Utils.getCurrentActivity();
    }

    private static String extractDisplayedSpanText(Object cellObj, CharacterStyle span, String targetUrl) {
        if (cellObj == null) return "";
        try {
            com.magiii.televipnext.telegram.virtuals.ui.cells.ChatMessageCell cell =
                    new com.magiii.televipnext.telegram.virtuals.ui.cells.ChatMessageCell(cellObj);
            com.magiii.televipnext.telegram.virtuals.messenger.MessageObject mo = cell.getMessageObject();
            Object rawMo = mo != null ? mo.getMessageObject() : null;
            if (rawMo != null) {
                for (String fieldKey : new String[]{"messageText", "caption"}) {
                    Object csObj = MappedReflect.getObject(rawMo, "MessageObject", fieldKey);
                    String hit = extractSpanSubstring(csObj, span);
                    if (hit != null) return hit;
                }
            }
            // Fallback: inspect direct Layout / CharSequence fields on ChatMessageCell (covers quotes, previews, translations)
            for (Field f : cellObj.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> ft = f.getType();
                if (!Layout.class.isAssignableFrom(ft) && !CharSequence.class.isAssignableFrom(ft)) continue;
                f.setAccessible(true);
                Object val = f.get(cellObj);
                if (val instanceof Layout) {
                    String hit = extractSpanSubstring(((Layout) val).getText(), span);
                    if (hit != null) return hit;
                } else if (val instanceof Spanned) {
                    String hit = extractSpanSubstring(val, span);
                    if (hit != null) return hit;
                }
            }
            // Fallback: inspect TL_messageEntityTextUrl matching targetUrl on raw messageOwner
            if (rawMo != null) {
                com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC.Message msg = mo.getMessageOwner();
                Object rawMsg = msg != null ? msg.get_Message() : null;
                if (rawMsg != null) {
                    String text = MappedReflect.getString(rawMsg, "TLRPC$Message", "message");
                    Object entsObj = MappedReflect.getObject(rawMsg, "TLRPC$Message", "entities");
                    if (text != null && entsObj instanceof List<?>) {
                        for (Object ent : (List<?>) entsObj) {
                            if (ent == null) continue;
                            if (!ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_TEXT_URL, "TL_messageEntityTextUrl")) {
                                continue;
                            }
                            String entUrl = MappedReflect.getString(ent, "TLRPC$MessageEntity", "url");
                            if (targetUrl.equals(entUrl)) {
                                int off = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "offset");
                                int len = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "length");
                                if (off >= 0 && len > 0 && off + len <= text.length()) {
                                    return text.substring(off, off + len);
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static String extractSpanSubstring(Object csObj, CharacterStyle span) {
        if (!(csObj instanceof Spanned)) return null;
        Spanned sp = (Spanned) csObj;
        int start = sp.getSpanStart(span);
        int end = sp.getSpanEnd(span);
        if (start >= 0 && end > start && end <= sp.length()) {
            return sp.subSequence(start, end).toString();
        }
        return null;
    }

    private static void showLinkMismatchDialog(
            Activity activity,
            LinkMismatchDetector.CheckResult res,
            String displayOpenUrl,
            Runnable onOpenAnyway) {
        boolean light = Theme.isLight();
        boolean rtl = Translator.isRtl();
        UiDesign.Palette p = UiDesign.Palette.of(light);
        Typeface mediumTf = AndroidHelpers.mediumTypeface();

        String warnKey;
        if (res.reason == LinkMismatchDetector.Reason.BIDI_OVERRIDE) {
            warnKey = Keys.LinkMismatchWarnBidi;
        } else if (res.reason == LinkMismatchDetector.Reason.HOMOGRAPH_OR_PUNYCODE) {
            warnKey = Keys.LinkMismatchWarnHomograph;
        } else {
            warnKey = Keys.LinkMismatchWarnDomain;
        }

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);

        TextView warnTv = new TextView(activity);
        warnTv.setText(Translator.get(warnKey));
        warnTv.setTextColor(Color.rgb(229, 72, 77));
        warnTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        warnTv.setTypeface(mediumTf);
        warnTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        warnTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        GradientDrawable warnBg = new GradientDrawable();
        warnBg.setCornerRadius(AndroidHelpers.dp(activity, 10));
        warnBg.setColor(Color.argb(26, 229, 72, 77));
        warnTv.setBackground(warnBg);
        warnTv.setPadding(AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8),
                AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8));
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        body.addView(warnTv, wLp);

        if (res.displayedText != null && !res.displayedText.isEmpty()) {
            body.addView(buildLinkInfoCard(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.LinkMismatchDisplayed),
                    res.displayedText,
                    p.textPrimary,
                    Color.argb(light ? 14 : 24, 128, 128, 128),
                    false));
        }

        LinearLayout destCard = buildLinkInfoCard(
                activity, p, mediumTf, rtl,
                Translator.get(Keys.LinkMismatchDestination),
                displayOpenUrl,
                p.textPrimary,
                p.accentSoft,
                true);
        LinearLayout.LayoutParams destLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        destLp.topMargin = AndroidHelpers.dp(activity, 8);
        body.addView(destCard, destLp);

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(body, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.LinkMismatchTitle))
                .setScrollableView(scroll)
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .setNeutralButton(Translator.get(Keys.SafeLinkPreviewCopy), () -> {
                    AndroidHelpers.copyToClipboard(activity, displayOpenUrl);
                    Toast.makeText(activity, Translator.get(Keys.SafeLinkPreviewCopied), Toast.LENGTH_SHORT).show();
                })
                .setPositiveButton(Translator.get(Keys.LinkMismatchOpenAnyway), onOpenAnyway)
                .show();
    }

    private static LinearLayout buildLinkInfoCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String label,
            String value,
            int valueColor,
            int bgColor,
            boolean accentLabel) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidHelpers.dp(activity, 12));
        bg.setColor(bgColor);
        card.setBackground(bg);
        card.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10));

        TextView labelTv = new TextView(activity);
        labelTv.setText(label);
        labelTv.setTextColor(accentLabel ? p.accentBlue : p.textSecondary);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        labelTv.setTypeface(mediumTf);
        labelTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        labelTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        card.addView(labelTv);

        TextView valTv = new TextView(activity);
        valTv.setText(value);
        valTv.setTextColor(valueColor);
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        valTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        valTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.topMargin = AndroidHelpers.dp(activity, 4);
        card.addView(valTv, vLp);
        return card;
    }

    private static void reinvokeInstanceWithBypass(
            Member member, Object target, Object[] args, String approvedUrl) {
        if (!(member instanceof Method) || target == null) return;
        Method method = (Method) member;
        method.setAccessible(true);
        markMismatchApprovedUrl(approvedUrl);
        BYPASS_MISMATCH.set(Boolean.TRUE);
        try {
            method.invoke(target, args);
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            BYPASS_MISMATCH.remove();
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
            Activity activity,
            String shortUrl,
            boolean cleanTrackers,
            boolean unwrapRedirects,
            UrlAction onOpen) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog[] loadingRef = new Dialog[1];

        Runnable showLoading = () -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            boolean light = Theme.isLight();
            UiDesign.Palette p = UiDesign.Palette.of(light);

            LinearLayout box = new LinearLayout(activity);
            box.setOrientation(LinearLayout.HORIZONTAL);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setPadding(AndroidHelpers.dp(activity, 4), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 4), AndroidHelpers.dp(activity, 8));

            ProgressBar pb = new ProgressBar(activity);
            LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 26), AndroidHelpers.dp(activity, 26));
            pbLp.rightMargin = AndroidHelpers.dp(activity, 14);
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

        if (MainThread.isMainThread()) {
            showLoading.run();
        } else {
            MainThread.post(showLoading);
        }

        RESOLVE_EXECUTOR.execute(() -> {
            ShortLinkResolver.ResolveResult res =
                    ShortLinkResolver.resolve(shortUrl, cleanTrackers, unwrapRedirects, cancelled);
            MainThread.post(() -> {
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
        Typeface mediumTf = AndroidHelpers.mediumTypeface();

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
        fromLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        body.addView(fromUrl, fromLp);

        // Destination card
        LinearLayout destCard = new LinearLayout(activity);
        destCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable destBg = new GradientDrawable();
        destBg.setCornerRadius(AndroidHelpers.dp(activity, 12));
        destBg.setColor(p.accentSoft);
        destCard.setBackground(destBg);
        destCard.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10));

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
        duLp.topMargin = AndroidHelpers.dp(activity, 4);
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
            mLp.topMargin = AndroidHelpers.dp(activity, 8);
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
            warnBg.setCornerRadius(AndroidHelpers.dp(activity, 10));
            warnBg.setColor(Color.argb(26, 229, 72, 77));
            warnTv.setBackground(warnBg);
            warnTv.setPadding(AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8));
            LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wLp.topMargin = AndroidHelpers.dp(activity, 8);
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
                    AndroidHelpers.copyToClipboard(activity, targetUrl);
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
        SendMessagePipeline.register("clean_links", SendMessagePipeline.PRIORITY_CLEAN_LINKS, ctx -> {
            CleanLinksConfig.State cfg = CleanLinksConfig.load();
            if (!cfg.enabled || (!cfg.cleanOutgoingSend && !cfg.fixLinkPreviews)) {
                return;
            }
            try {
                cleanOutgoingSendParams(ctx.sendParams, cfg);
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static void cleanOutgoingSendParams(Object paramsObj, CleanLinksConfig.State cfg) {
        Object rawEntitiesObj = MappedReflect.getObject(paramsObj, "SendMessageParams", "entities");
        List<?> entities = (rawEntitiesObj instanceof List<?>) ? (List<?>) rawEntitiesObj : null;

        if (cfg.cleanOutgoingSend) {
            // 1. Clean text message (or caption when message is empty) and remap entity offsets
            String message = MappedReflect.getString(paramsObj, "SendMessageParams", "message");
            String caption = MappedReflect.getString(paramsObj, "SendMessageParams", "caption");

            if (message != null && !message.isEmpty()) {
                List<UrlCleaner.EntityRange> ranges = extractEntityRanges(entities);
                UrlCleaner.TextCleanResult res =
                        UrlCleaner.cleanTextAndRemapEntities(message, ranges, cfg.unwrapRedirects);
                if (res.changed) {
                    MappedReflect.setObject(paramsObj, "SendMessageParams", "message", res.text);
                    applyRemappedRanges(entities, ranges);
                }
            } else if (caption != null && !caption.isEmpty()) {
                List<UrlCleaner.EntityRange> ranges = extractEntityRanges(entities);
                UrlCleaner.TextCleanResult res =
                        UrlCleaner.cleanTextAndRemapEntities(caption, ranges, cfg.unwrapRedirects);
                if (res.changed) {
                    MappedReflect.setObject(paramsObj, "SendMessageParams", "caption", res.text);
                    applyRemappedRanges(entities, ranges);
                }
            }

            // 2. Clean URLs inside TL_messageEntityTextUrl entities
            if (entities != null) {
                for (Object ent : entities) {
                    if (ent == null) continue;
                    if (ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_TEXT_URL, "TL_messageEntityTextUrl")) {
                        String entUrl = MappedReflect.getString(ent, "TLRPC$MessageEntity", "url");
                        if (entUrl != null && !entUrl.isEmpty()) {
                            String cleaned = UrlCleaner.cleanUrlDetailed(entUrl, cfg.unwrapRedirects).url;
                            if (cleaned != null && !cleaned.equals(entUrl)) {
                                MappedReflect.setObject(ent, "TLRPC$MessageEntity", "url", cleaned);
                            }
                        }
                    }
                }
            }
            // 3. Clean attached WebPage preview URL so Telegram generates a clean link preview
            Object webPage = MappedReflect.getObject(paramsObj, "SendMessageParams", "webPage");
            if (webPage != null) {
                String wpUrl = MappedReflect.getString(webPage, "TLRPC$WebPage", "url");
                if (wpUrl != null && !wpUrl.isEmpty()) {
                    String cleaned = UrlCleaner.cleanUrlDetailed(wpUrl, cfg.unwrapRedirects).url;
                    if (cleaned != null && !cleaned.equals(wpUrl)) {
                        MappedReflect.setObject(webPage, "TLRPC$WebPage", "url", cleaned);
                    }
                }
            }
        }

        // 4. Optional Social Link Preview Fixer (skip secret chats via Telegram's encrypted dialog bitmask)
        if (cfg.fixLinkPreviews) {
            long peer = MappedReflect.getLong(paramsObj, "SendMessageParams", "peer");
            if (!isSecretChatDialogId(peer)) {
                List<LinkPreviewFixer.Rule> rules = getParsedPreviewRules(cfg.linkPreviewRules);
                if (!rules.isEmpty()) {
                    for (String fieldKey : new String[]{"message", "caption"}) {
                        String curText = MappedReflect.getString(paramsObj, "SendMessageParams", fieldKey);
                        if (curText == null || curText.isEmpty() || !curText.contains("http")) continue;
                        List<?> ents = null;
                        Object rawEnts = MappedReflect.getObject(paramsObj, "SendMessageParams", "entities");
                        if (rawEnts instanceof List) ents = (List<?>) rawEnts;
                        List<UrlCleaner.EntityRange> ranges = extractEntityRanges(ents);
                        UrlCleaner.TextCleanResult fixed =
                                LinkPreviewFixer.rewriteTextAndRemapEntities(curText, ranges, rules);
                        if (fixed.changed) {
                            MappedReflect.setObject(paramsObj, "SendMessageParams", fieldKey, fixed.text);
                            applyRemappedRanges(ents, ranges);
                        }
                    }
                }
            }
        }
    }

    private static volatile String cachedPreviewRulesRaw;
    private static volatile List<LinkPreviewFixer.Rule> cachedPreviewRules = java.util.Collections.emptyList();

    private static List<LinkPreviewFixer.Rule> getParsedPreviewRules(String raw) {
        String key = raw != null ? raw : "";
        if (key.equals(cachedPreviewRulesRaw)) {
            return cachedPreviewRules;
        }
        List<LinkPreviewFixer.Rule> parsed = LinkPreviewFixer.parseRules(key);
        cachedPreviewRules = parsed;
        cachedPreviewRulesRaw = key;
        return parsed;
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
                        String cleaned = UrlCleaner.cleanStandaloneUrl(raw, cfg.unwrapRedirects);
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
        OutgoingRpcPipeline.register("clean_links_no_auth", OutgoingRpcPipeline.PRIORITY_CLEAN_LINKS, ctx -> {
            CleanLinksConfig.State cfg = CleanLinksConfig.load();
            if (!cfg.enabled || !cfg.noTelegramAutoSignIn) return;
            Object req = ctx.request;
            if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_REQUEST_URL_AUTH, "TL_messages_requestUrlAuth")
                    || ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_ACCEPT_URL_AUTH, "TL_messages_acceptUrlAuth")) {
                ctx.cancelVoid();
            }
        });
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

    private static List<UrlCleaner.EntityRange> extractEntityRanges(List<?> entities) {
        if (entities == null || entities.isEmpty()) return new ArrayList<>();
        List<UrlCleaner.EntityRange> out = new ArrayList<>(entities.size());
        for (int i = 0; i < entities.size(); i++) {
            Object ent = entities.get(i);
            if (ent == null) continue;
            int offset = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "offset");
            int length = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "length");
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
            MappedReflect.setInt(ent, "TLRPC$MessageEntity", "offset", r.offset);
            MappedReflect.setInt(ent, "TLRPC$MessageEntity", "length", r.length);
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
                String cleaned = UrlCleaner.cleanStandaloneUrl(raw, cfg.unwrapRedirects);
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
        markApproval(APPROVED_URLS, url);
    }

    private static boolean consumeApprovedUrl(String url) {
        return consumeApproval(APPROVED_URLS, url);
    }

    private static void markMismatchApprovedUrl(String url) {
        markApproval(APPROVED_MISMATCH_URLS, url);
    }

    private static boolean consumeMismatchApprovedUrl(String url) {
        return consumeApproval(APPROVED_MISMATCH_URLS, url);
    }

    private static void markApproval(Map<String, Long> map, String url) {
        if (url == null || url.isEmpty()) return;
        long now = System.currentTimeMillis();
        pruneExpiredApprovals(map, now);
        map.put(url, now + APPROVED_URL_TTL_MS);
    }

    private static boolean consumeApproval(Map<String, Long> map, String url) {
        if (url == null || url.isEmpty()) return false;
        long now = System.currentTimeMillis();
        Long exp = map.get(url);
        if (exp == null) return false;
        if (exp >= now) {
            // Keep alive briefly for async callbacks re-entering the hook
            return true;
        }
        map.remove(url);
        return false;
    }

    private static void pruneExpiredApprovals(Map<String, Long> map, long now) {
        if (map.size() < 16) return;
        Iterator<Map.Entry<String, Long>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() < now) {
                it.remove();
            }
        }
    }

}
