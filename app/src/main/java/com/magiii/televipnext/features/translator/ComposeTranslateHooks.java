package com.magiii.televipnext.features.translator;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;
import com.magiii.televipnext.features.translator.TranslatorEngine.TranslationResponse;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.hooks.SendMessagePipeline;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Translate Before Send (composer draft translation + per-chat outgoing auto-translate):
 * <ul>
 *     <li>Injects a R8-safe signed-byte overflow action ({@code -116}) in {@code ChatActivity}
 *         to translate the current draft on demand, choose per-chat outgoing language, or toggle
 *         per-chat automatic outgoing translation.</li>
 *     <li>Hooks {@code SendMessagesHelper#sendMessage(SendMessageParams)} for chats with
 *         auto-translate enabled, supporting Momogram-style two-step review
 *         (replace composer draft -&gt; tap Send again to dispatch) or instant translate-and-send.</li>
 * </ul>
 */
public final class ComposeTranslateHooks {

    private static final int MAX_CHATS_STORED = 200;

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tv-compose-tr");
        t.setDaemon(true);
        return t;
    });

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    private static void postMain(Runnable r) {
        MainHandlerHolder.INSTANCE.post(r);
    }

    private static volatile boolean initialized = false;

    private static final Map<Long, WeakReference<Object>> ACTIVE_CHAT_FRAGMENTS = new ConcurrentHashMap<>();
    private static final Set<Object> BYPASS_PARAMS = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Anti-double-translate guard (dialogId -> last translated text inserted into composer). */
    private static final Map<Long, String> LAST_TRANSLATED_DRAFT = Collections.synchronizedMap(
            new LinkedHashMap<Long, String>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, String> eldest) {
                    return size() > 64;
                }
            });

    static final class DraftUndoEntry {
        final String original;
        final String translated;
        final String targetLang;

        DraftUndoEntry(String original, String translated, String targetLang) {
            this.original = original;
            this.translated = translated;
            this.targetLang = targetLang;
        }
    }

    /** Bounded per-dialog 1-tap undo buffer (dialogId -> original & translated draft). */
    private static final Map<Long, DraftUndoEntry> LAST_DRAFT_UNDO = Collections.synchronizedMap(
            new LinkedHashMap<Long, DraftUndoEntry>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, DraftUndoEntry> eldest) {
                    return size() > 32;
                }
            });

    static String formatComposeBadgeLabel(String targetLang, boolean undoAvailable) {
        if (undoAvailable) {
            return "\u21A9";
        }
        String normalized = targetLang != null ? targetLang.trim().toUpperCase(Locale.US) : "";
        if (normalized.isEmpty()) {
            normalized = "EN";
        }
        return "\u6587\u00B7" + normalized;
    }

    static boolean isUndoMatchingDraft(DraftUndoEntry entry, String currentText) {
        return entry != null
                && entry.original != null
                && entry.translated != null
                && currentText != null
                && currentText.equals(entry.translated);
    }

    private static final Object CFG_LOCK = new Object();
    private static volatile Map<Long, ChatOutgoingConfig> outgoingConfigs;

    public static final class ChatOutgoingConfig {
        public boolean auto;
        public String lang;

        public ChatOutgoingConfig(boolean auto, String lang) {
            this.auto = auto;
            this.lang = lang != null ? lang.trim() : "";
        }
    }

    private ComposeTranslateHooks() {}

    public static void invalidateCache() {
        synchronized (CFG_LOCK) {
            outgoingConfigs = null;
        }
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookChatActivityMenu();
            hookSendMessageParams();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static boolean isActive() {
        return TranslatorHooks.isFeatureEnabled() && TranslatorConfig.getState().translateBeforeSend;
    }

    // -------------------------------------------------------------------------
    // Per-chat outgoing translate config persistence
    // -------------------------------------------------------------------------

    private static Map<Long, ChatOutgoingConfig> loadConfigs() {
        Map<Long, ChatOutgoingConfig> map = outgoingConfigs;
        if (map != null) return map;
        synchronized (CFG_LOCK) {
            if (outgoingConfigs != null) return outgoingConfigs;
            LinkedHashMap<Long, ChatOutgoingConfig> loaded = new LinkedHashMap<>();
            try {
                if (ConfigPreferences.isInitialized()) {
                    String raw = ConfigPreferences.getString(Keys.TranslatorOutgoingData);
                    if (raw != null && !raw.trim().isEmpty()) {
                        JsonElement el = JsonParser.parseString(raw);
                        if (el.isJsonObject()) {
                            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                                try {
                                    long did = Long.parseLong(e.getKey());
                                    if (e.getValue().isJsonObject()) {
                                        JsonObject obj = e.getValue().getAsJsonObject();
                                        boolean auto = obj.has("auto") && obj.get("auto").getAsBoolean();
                                        String lang = obj.has("lang") && obj.get("lang").isJsonPrimitive()
                                                ? obj.get("lang").getAsString() : "";
                                        loaded.put(did, new ChatOutgoingConfig(auto, lang));
                                    }
                                } catch (Throwable ignored) {}
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
            outgoingConfigs = loaded;
            return loaded;
        }
    }

    public static ChatOutgoingConfig getChatConfig(long dialogId) {
        synchronized (CFG_LOCK) {
            ChatOutgoingConfig c = loadConfigs().get(dialogId);
            if (c != null) return new ChatOutgoingConfig(c.auto, c.lang);
            return new ChatOutgoingConfig(false, "");
        }
    }

    public static void setChatConfig(long dialogId, boolean auto, String lang) {
        if (dialogId == 0L) return;
        String cleanLang = lang != null ? lang.trim() : "";
        synchronized (CFG_LOCK) {
            Map<Long, ChatOutgoingConfig> map = loadConfigs();
            if (!auto && cleanLang.isEmpty()) {
                map.remove(dialogId);
            } else {
                map.put(dialogId, new ChatOutgoingConfig(auto, cleanLang));
                while (map.size() > MAX_CHATS_STORED) {
                    Long first = map.keySet().iterator().next();
                    map.remove(first);
                }
            }
            try {
                if (ConfigPreferences.isInitialized()) {
                    ConfigPreferences.putString(Keys.TranslatorOutgoingData, GSON.toJson(map));
                }
            } catch (Throwable ignored) {}
        }
    }

    private static String resolveEffectiveOutgoingLang(long dialogId) {
        ChatOutgoingConfig c = getChatConfig(dialogId);
        if (c.lang != null && !c.lang.isEmpty()) return c.lang;
        String globalOverride = TranslatorConfig.getState().targetLangOverride;
        if (globalOverride != null && !globalOverride.trim().isEmpty()) return globalOverride.trim();
        return "en";
    }

    public static boolean isTranslateDraftAvailable(int account, long dialogId) {
        if (!isActive() || dialogId == 0L) return false;
        return TranslatorHooks.preparePrivacySafeState(account, dialogId, TranslatorConfig.getMutableCopy()) != null;
    }

    public static void openOutgoingTranslateForChat(Object chatFrag, int account, long dialogId) {
        if (!isTranslateDraftAvailable(account, dialogId)) return;
        if (chatFrag != null) {
            pruneDeadChatFragments();
            ACTIVE_CHAT_FRAGMENTS.put(dialogId, new WeakReference<>(chatFrag));
        }
        postMain(() -> showOutgoingTranslateSheet(chatFrag, account, dialogId));
    }

    // -------------------------------------------------------------------------
    // 1. Compose Translate Button (文A) & active fragment tracking
    // -------------------------------------------------------------------------

    private static void hookChatActivityMenu() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
        Method createViewMethod = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
        if (createViewMethod == null) return;

        HMethod.hookMethod(createViewMethod, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                try {
                    ChatActivity chat = new ChatActivity(param.thisObject);
                    long dialogId = chat.getDialogId();
                    if (dialogId == 0L) return;
                    pruneDeadChatFragments();
                    ACTIVE_CHAT_FRAGMENTS.put(dialogId, new WeakReference<>(param.thisObject));

                    if (!isActive() && !(TranslatorHooks.isFeatureEnabled() && TranslatorConfig.getState().showComposeTranslateButton)) {
                        return;
                    }
                    int account = chat.getCurrentAccount();
                    if (TranslatorHooks.preparePrivacySafeState(account, dialogId, TranslatorConfig.getMutableCopy()) == null) {
                        return;
                    }

                    if (TranslatorConfig.getState().showComposeTranslateButton) {
                        Object enterView = readMappedObject(param.thisObject, "ChatActivity", "chatActivityEnterView");
                        if (enterView instanceof View) {
                            final Object chatFragRef = param.thisObject;
                            ((View) enterView).post(() ->
                                    attachComposeTranslateButton((View) enterView, chatFragRef, account, dialogId));
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // 2. SendMessagesHelper#sendMessage(SendMessageParams): Auto-translate hook
    // -------------------------------------------------------------------------

    private static void hookSendMessageParams() {
        SendMessagePipeline.register("compose_translate", SendMessagePipeline.PRIORITY_COMPOSE_TRANSLATE, ctx -> {
            try {
                Object paramsObj = ctx.sendParams;
                // Always drain BYPASS_PARAMS before checking isActive() so mid-flight toggle-OFF never leaks entries
                synchronized (BYPASS_PARAMS) {
                    if (BYPASS_PARAMS.remove(paramsObj)) return;
                }
                if (!isActive()) return;

                long peer = readMappedLong(paramsObj, "SendMessageParams", "peer", 0L);
                if (peer == 0L) return;

                ChatOutgoingConfig chatCfg = getChatConfig(peer);
                if (!chatCfg.auto) return;

                // Only intercept pure outgoing text (skip edits, retries, and media attachments)
                if (readMappedObject(paramsObj, "SendMessageParams", "editingMessageObject") != null
                        || readMappedObject(paramsObj, "SendMessageParams", "retryMessageObject") != null
                        || readMappedObject(paramsObj, "SendMessageParams", "path") != null
                        || readMappedObject(paramsObj, "SendMessageParams", "photo") != null
                        || readMappedObject(paramsObj, "SendMessageParams", "document") != null) {
                    return;
                }

                Object rawMsg = readMappedObject(paramsObj, "SendMessageParams", "message");
                if (!(rawMsg instanceof String)) return;
                String text = (String) rawMsg;
                if (text.trim().isEmpty() || TranslatorEngine.shouldSkipTranslation(text)) return;

                // Anti-double-translate guard (if user already reviewed this exact translated text)
                String prevTranslated = LAST_TRANSLATED_DRAFT.get(peer);
                if (prevTranslated != null && prevTranslated.equals(text)) {
                    LAST_TRANSLATED_DRAFT.remove(peer);
                    LAST_DRAFT_UNDO.remove(peer);
                    postMain(() -> refreshComposerBadgeForDialog(peer));
                    return;
                }

                final int account = ctx.account;
                final String targetLang = resolveEffectiveOutgoingLang(peer);
                final State rawState = TranslatorConfig.getMutableCopy();
                // Force requested outgoing language rather than incoming targetLangOverride
                rawState.targetLangOverride = targetLang;
                final State effectiveState = TranslatorHooks.preparePrivacySafeState(account, peer, rawState);
                if (effectiveState == null) {
                    // Privacy guard blocks cloud translation on Secret/Hidden chats — do not leak to cloud
                    return;
                }

                final Object helperInstance = ctx.helper;
                final boolean reviewFirst = effectiveState.translateBeforeSendReview;

                ctx.cancel();

                EXECUTOR.execute(() -> {
                    try {
                        TranslationResponse res = TranslatorEngine.translateSingle(effectiveState, text, targetLang);
                        String translated = res.texts != null && !res.texts.isEmpty() ? res.texts.get(0) : "";
                        if (translated == null || translated.trim().isEmpty()) {
                            showShortToast("Translation returned empty text; message not sent");
                            return;
                        }
                        if (reviewFirst) {
                            postMain(() -> {
                                EditText editText = findComposerEditText(peer);
                                if (editText != null) {
                                    LAST_TRANSLATED_DRAFT.put(peer, translated);
                                    LAST_DRAFT_UNDO.put(peer, new DraftUndoEntry(text, translated, targetLang));
                                    setComposerTextClamped(editText, translated);
                                    refreshComposerBadgeForDialog(peer);
                                    showShortToast(String.format(
                                            Locale.getDefault(),
                                            Translator.get(Keys.TranslatorBeforeSendToast),
                                            targetLang.toUpperCase(Locale.US)));
                                } else {
                                    // Composer unavailable -> dispatch translated directly
                                    writeMappedField(paramsObj, "SendMessageParams", "message", translated);
                                    dispatchOriginal(helperInstance, paramsObj);
                                }
                            });
                        } else {
                            writeMappedField(paramsObj, "SendMessageParams", "message", translated);
                            dispatchOriginal(helperInstance, paramsObj);
                        }
                    } catch (Throwable err) {
                        Logger.e(err);
                        showShortToast(err.getMessage() != null ? err.getMessage() : "Translate failed; message not sent");
                    }
                });
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static void dispatchOriginal(Object helperInstance, Object paramsObj) {
        Method m = SendMessagePipeline.getTargetMethod();
        if (m == null || helperInstance == null || paramsObj == null) return;
        postMain(() -> {
            try {
                synchronized (BYPASS_PARAMS) {
                    BYPASS_PARAMS.add(paramsObj);
                }
                m.setAccessible(true);
                m.invoke(helperInstance, paramsObj);
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    // -------------------------------------------------------------------------
    // 3. In-Chat Translate Draft & Outgoing Language Sheet
    // -------------------------------------------------------------------------

    private static void showOutgoingTranslateSheet(Object chatFrag, int account, long dialogId) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorBeforeSend), 0.78f, 600);

            ChatOutgoingConfig current = getChatConfig(dialogId);
            final boolean[] autoRef = new boolean[]{current.auto};
            final String[] langRef = new String[]{resolveEffectiveOutgoingLang(dialogId)};

            // 1. One-tap Translate Current Draft card
            LinearLayout draftCard = UiSheetComponents.createCard(activity, p);
            draftCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorBeforeSendDraft),
                    Color.rgb(14, 165, 233), UiDesign.ICON_MESSAGES));

            EditText initialEt = findComposerEditTextForFragment(chatFrag);
            if (initialEt == null) initialEt = findComposerEditText(dialogId);
            Editable initialEditable = initialEt != null ? initialEt.getText() : null;
            String initialDraft = initialEditable != null ? initialEditable.toString() : "";
            final int[] capturedRange = initialEt != null
                    ? normalizeSelectionRange(initialDraft, initialEt.getSelectionStart(), initialEt.getSelectionEnd())
                    : null;
            final String draftActionKey = capturedRange != null
                    ? Keys.TranslatorBeforeSendSelection
                    : Keys.TranslatorBeforeSendDraft;

            final TextView[] draftRowRef = new TextView[1];
            draftRowRef[0] = UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, draftCard,
                    Translator.get(draftActionKey) + " (" + langRef[0].toUpperCase(Locale.US) + ")",
                    p.accentBlue, true, () -> {
                        EditText et = findComposerEditTextForFragment(chatFrag);
                        if (et == null) et = findComposerEditText(dialogId);
                        Editable editable = et != null ? et.getText() : null;
                        String draft = editable != null ? editable.toString() : "";
                        if (draft.trim().isEmpty()) {
                            showShortToast(Translator.get(Keys.TranslatorBeforeSendEmpty));
                            return;
                        }
                        translateDraftInPlace(chatFrag, et, account, dialogId, langRef[0],
                                capturedRange, sheet::dismiss, null);
                    });

            EditText sheetEt = initialEt;
            Editable sheetEditable = initialEditable;
            String sheetDraft = initialDraft;
            DraftUndoEntry sheetUndo = LAST_DRAFT_UNDO.get(dialogId);
            if (sheetEt != null && isUndoMatchingDraft(sheetUndo, sheetDraft)) {
                final EditText undoEt = sheetEt;
                UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, draftCard,
                        Translator.get(Keys.TranslatorBeforeSendUndo),
                        p.tokens.accentText, true, () -> {
                            LAST_DRAFT_UNDO.remove(dialogId);
                            LAST_TRANSLATED_DRAFT.remove(dialogId);
                            setComposerTextClamped(undoEt, sheetUndo.original);
                            refreshComposerBadgeForDialog(dialogId);
                            showShortToast(Translator.get(Keys.TranslatorBeforeSendRestored));
                            sheet.dismiss();
                        });
            }

            UiSheetComponents.addToggleRow(activity, p, null, rtl, draftCard,
                    Translator.get(Keys.TranslatorBeforeSendAuto), null,
                    () -> autoRef[0],
                    val -> {
                        autoRef[0] = val;
                        setChatConfig(dialogId, autoRef[0], langRef[0]);
                    },
                    null, true);
            sheet.content.addView(draftCard, UiSheetComponents.matchWrap());

            // 2. Per-Chat Outgoing Language Picker
            LinearLayout langCard = UiSheetComponents.createCard(activity, p);
            langCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorBeforeSendLang),
                    Color.rgb(120, 92, 246), UiDesign.ICON_LANGUAGE));

            LinearLayout chipsContainer = new LinearLayout(activity);
            chipsContainer.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
            cLp.setMargins(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 4),
                    UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 14));
            langCard.addView(chipsContainer, cLp);

            final Runnable[] rebuildLangs = new Runnable[1];
            rebuildLangs[0] = () -> {
                chipsContainer.removeAllViews();
                WrapChipGroup group = new WrapChipGroup(activity, 8f, 8f, rtl);
                for (String[] opt : TranslatorConfig.TARGET_LANG_OPTIONS) {
                    if (opt[0].isEmpty()) continue; // skip Auto for outgoing target
                    String code = opt[0];
                    String label = opt[1];
                    boolean selected = code.equalsIgnoreCase(langRef[0]);
                    TextView chip = new TextView(activity);
                    chip.setText(label);
                    chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                    chip.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
                    chip.setTextColor(selected ? p.tokens.onAccentText : p.textPrimary);
                    chip.setSingleLine(true);
                    chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    chip.setPadding(UiSheetComponents.dp(activity, 11), UiSheetComponents.dp(activity, 6),
                            UiSheetComponents.dp(activity, 11), UiSheetComponents.dp(activity, 6));
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(selected ? p.accentBlue : p.accentSoft);
                    bg.setCornerRadius(UiSheetComponents.dp(activity, 14));
                    chip.setBackground(bg);
                    chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 14)));
                    UiDesign.attachPressScale(chip);
                    chip.setOnClickListener(v -> {
                        langRef[0] = code;
                        setChatConfig(dialogId, autoRef[0], langRef[0]);
                        if (draftRowRef[0] != null) {
                            draftRowRef[0].setText(Translator.get(draftActionKey)
                                    + " (" + langRef[0].toUpperCase(Locale.US) + ")");
                        }
                        refreshComposerBadgeForDialog(dialogId);
                        rebuildLangs[0].run();
                    });
                    group.addView(chip);
                }
                chipsContainer.addView(group, UiSheetComponents.matchWrap());
            };
            rebuildLangs[0].run();
            sheet.content.addView(langCard, UiSheetComponents.topMarginLp(activity, 12));

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // Composer EditText lookup (R8-proof DFS over ChatActivity#chatActivityEnterView)
    // -------------------------------------------------------------------------

    private static void setComposerTextClamped(EditText editText, String text) {
        if (editText == null || text == null) return;
        setComposerTextWithCaret(editText, text, text.length());
    }

    private static void setComposerTextWithCaret(EditText editText, String text, int caretPos) {
        if (editText == null || text == null) return;
        editText.setText(text);
        Editable cur = editText.getText();
        int actualLen = cur != null ? cur.length() : 0;
        int safeCaret = Math.max(0, Math.min(Math.min(caretPos, text.length()), actualLen));
        editText.setSelection(safeCaret);
    }

    private static void pruneDeadChatFragments() {
        if (ACTIVE_CHAT_FRAGMENTS.size() <= 16) return;
        for (Map.Entry<Long, WeakReference<Object>> e : ACTIVE_CHAT_FRAGMENTS.entrySet()) {
            WeakReference<Object> ref = e.getValue();
            if (ref == null || ref.get() == null) {
                ACTIVE_CHAT_FRAGMENTS.remove(e.getKey(), ref);
            }
        }
    }

    public static EditText findComposerEditText(long dialogId) {
        WeakReference<Object> ref = ACTIVE_CHAT_FRAGMENTS.get(dialogId);
        Object chatFrag = ref != null ? ref.get() : null;
        return findComposerEditTextForFragment(chatFrag);
    }

    private static final String TAG_COMPOSE_TR_BTN = "tv_compose_translate_btn";
    private static final Set<EditText> WATCHED_EDIT_TEXTS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Map<EditText, Integer> BASE_EDIT_TEXT_PAD_END =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EditText, Integer> LAST_APPLIED_PAD_END =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<View> WATCHED_LAYOUT_VIEWS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<ViewGroup> WATCHED_PRE_DRAW_PARENTS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Map<ViewGroup, ComposerBinding> COMPOSER_BINDINGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EditText, ViewGroup> EDIT_TO_PARENT =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final class ComposerBinding {
        volatile int account;
        volatile long dialogId;
        volatile WeakReference<Object> chatFragRef;
        volatile boolean translating;
        final TextView btn;
        final EditText et;
        final ViewGroup parent;
        final AtomicBoolean pendingSync = new AtomicBoolean(false);
        final int btnMinW;
        final int btnH;
        final int fallbackBottomMargin;
        final int maxRowHeightPx;
        final int textGapPx;
        final int idleGapPx;
        final Runnable syncLayout;
        private boolean lastUndoStyle;
        private boolean lastLightTheme = Theme.isLight();
        private boolean styledInitialized;

        ComposerBinding(
                Object chatFrag,
                int account,
                long dialogId,
                TextView btn,
                EditText et,
                ViewGroup parent,
                int btnMinW,
                int btnH,
                int fallbackBottomMargin,
                int maxRowHeightPx,
                int textGapPx,
                int idleGapPx) {
            this.chatFragRef = new WeakReference<>(chatFrag);
            this.account = account;
            this.dialogId = dialogId;
            this.btn = btn;
            this.et = et;
            this.parent = parent;
            this.btnMinW = btnMinW;
            this.btnH = btnH;
            this.fallbackBottomMargin = fallbackBottomMargin;
            this.maxRowHeightPx = maxRowHeightPx;
            this.textGapPx = textGapPx;
            this.idleGapPx = idleGapPx;
            this.syncLayout = this::performSyncLayout;
        }

        private int measureOrGetButtonWidth(boolean labelChanged) {
            if (!labelChanged) {
                int w = btn.getWidth();
                if (w > 0) return w;
            }
            btn.measure(
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(btnH, View.MeasureSpec.EXACTLY));
            return Math.max(btnMinW, btn.getMeasuredWidth());
        }

        private void applyBadgeVisuals(boolean undoAvail, String targetLang) {
            boolean labelChanged = false;
            if (!translating) {
                String wantLabel = formatComposeBadgeLabel(targetLang, undoAvail);
                CharSequence curLabel = btn.getText();
                if (curLabel == null || !wantLabel.contentEquals(curLabel)) {
                    btn.setText(wantLabel);
                    labelChanged = true;
                }
            }
            boolean isLight = Theme.isLight();
            if (!styledInitialized || lastUndoStyle != undoAvail || lastLightTheme != isLight) {
                styledInitialized = true;
                lastUndoStyle = undoAvail;
                lastLightTheme = isLight;
                styleComposeBadgeButton(btn, isLight, undoAvail);
            }
            if (labelChanged) {
                btn.requestLayout();
            }
        }

        private void performSyncLayout() {
            pendingSync.set(false);
            boolean allowed = TranslatorHooks.isFeatureEnabled()
                    && TranslatorConfig.getState().showComposeTranslateButton
                    && TranslatorHooks.preparePrivacySafeState(
                            account, dialogId, TranslatorConfig.getMutableCopy()) != null;
            Editable editable = et.getText();
            String currentText = editable != null ? editable.toString() : "";
            boolean show = allowed && !currentText.trim().isEmpty();

            boolean undoAvail = false;
            boolean labelChanged = false;
            if (show && !translating) {
                DraftUndoEntry undoEntry = LAST_DRAFT_UNDO.get(dialogId);
                undoAvail = isUndoMatchingDraft(undoEntry, currentText);
                CharSequence beforeLabel = btn.getText();
                applyBadgeVisuals(undoAvail, resolveEffectiveOutgoingLang(dialogId));
                CharSequence afterLabel = btn.getText();
                labelChanged = beforeLabel == null || !beforeLabel.equals(afterLabel);
            } else if (show) {
                applyBadgeVisuals(false, resolveEffectiveOutgoingLang(dialogId));
            }

            int targetVis = show ? View.VISIBLE : View.GONE;
            if (btn.getVisibility() != targetVis) {
                btn.setVisibility(targetVis);
            }
            if (parent instanceof FrameLayout && btn.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams btnLp = (FrameLayout.LayoutParams) btn.getLayoutParams();
                int[] want = computeDesiredBtnMargins(
                        parent, et, btn, btnH, fallbackBottomMargin, idleGapPx, maxRowHeightPx);
                int desiredMarginEnd = want[0];
                int desiredBottomMargin = want[1];
                if (btnLp.getMarginEnd() != desiredMarginEnd || btnLp.bottomMargin != desiredBottomMargin) {
                    btnLp.setMarginEnd(desiredMarginEnd);
                    btnLp.bottomMargin = desiredBottomMargin;
                    btn.setLayoutParams(btnLp);
                }

                int currentPadEnd = et.getPaddingEnd();
                Integer lastApplied = LAST_APPLIED_PAD_END.get(et);
                if (lastApplied == null || lastApplied != currentPadEnd) {
                    BASE_EDIT_TEXT_PAD_END.put(et, currentPadEnd);
                }
                Integer savedPad = BASE_EDIT_TEXT_PAD_END.get(et);
                int basePadEnd = savedPad != null ? savedPad : currentPadEnd;

                boolean rtl = parent.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                int etEdgeGapPx;
                if (et.getWidth() > 0 && parent.getWidth() > 0) {
                    etEdgeGapPx = !rtl
                            ? Math.max(0, parent.getWidth() - et.getRight())
                            : Math.max(0, et.getLeft());
                } else {
                    ViewGroup.LayoutParams rawEtLp = et.getLayoutParams();
                    if (rawEtLp instanceof ViewGroup.MarginLayoutParams) {
                        ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) rawEtLp;
                        etEdgeGapPx = Math.max(0, mlp.isMarginRelative()
                                ? mlp.getMarginEnd()
                                : (rtl ? mlp.leftMargin : mlp.rightMargin));
                    } else {
                        etEdgeGapPx = 0;
                    }
                }

                int liveBtnW = show ? measureOrGetButtonWidth(labelChanged) : btnMinW;
                int desiredPadEnd = computeEditTextPaddingEnd(
                        basePadEnd, etEdgeGapPx, desiredMarginEnd, liveBtnW, textGapPx, show);
                if (show) {
                    if (currentPadEnd != desiredPadEnd) {
                        et.setPaddingRelative(
                                et.getPaddingStart(), et.getPaddingTop(), desiredPadEnd, et.getPaddingBottom());
                    }
                    LAST_APPLIED_PAD_END.put(et, desiredPadEnd);
                } else {
                    if (lastApplied != null && currentPadEnd == lastApplied && currentPadEnd != basePadEnd) {
                        et.setPaddingRelative(
                                et.getPaddingStart(), et.getPaddingTop(), basePadEnd, et.getPaddingBottom());
                    }
                    LAST_APPLIED_PAD_END.remove(et);
                }
            }
        }

        void requestSync() {
            if (pendingSync.compareAndSet(false, true)) {
                parent.post(syncLayout);
            }
        }
    }

    private static final View.OnLayoutChangeListener SHARED_LAYOUT_LISTENER =
            (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (left == oldLeft && top == oldTop && right == oldRight && bottom == oldBottom) {
                    return;
                }
                ComposerBinding b = COMPOSER_BINDINGS.get(v);
                if (b == null && v.getParent() instanceof ViewGroup) {
                    b = COMPOSER_BINDINGS.get(v.getParent());
                }
                if (b != null) {
                    b.requestSync();
                }
            };

    static int computeComposeButtonMarginEnd(int maxTrailingOccupiedPx, int idleGapPx) {
        return maxTrailingOccupiedPx > 0 ? maxTrailingOccupiedPx : Math.max(0, idleGapPx);
    }

    static int computeComposeButtonBottomMargin(int referenceRowHeightPx, int btnHeightPx, int fallbackMarginPx) {
        if (referenceRowHeightPx <= btnHeightPx || referenceRowHeightPx <= 0) {
            return Math.max(0, fallbackMarginPx);
        }
        return Math.max(0, (referenceRowHeightPx - btnHeightPx) / 2);
    }

    static int computeEditTextPaddingEnd(
            int basePadEndPx,
            int etMarginEndPx,
            int btnMarginEndPx,
            int btnWidthPx,
            int textGapPx,
            boolean btnVisible) {
        if (!btnVisible) {
            return Math.max(0, basePadEndPx);
        }
        int requiredFromParentEnd = Math.max(0, btnMarginEndPx) + Math.max(0, btnWidthPx) + Math.max(0, textGapPx);
        int neededPadding = requiredFromParentEnd - Math.max(0, etMarginEndPx);
        return Math.max(Math.max(0, basePadEndPx), neededPadding);
    }

    private static int measureComposerRowHeightPx(ViewGroup parent, EditText et, View btn, int maxRowHeightPx) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View sibling = parent.getChildAt(i);
            if (sibling == et || sibling == btn) continue;
            if (sibling.getVisibility() == View.VISIBLE) {
                int h = sibling.getHeight();
                if (h > 0 && h <= maxRowHeightPx) {
                    return h;
                }
            }
        }
        int parentH = parent.getHeight();
        return parentH > 0 ? Math.min(parentH, maxRowHeightPx) : 0;
    }

    private static int[] computeDesiredBtnMargins(
            ViewGroup parent, EditText et, View btn, int btnH, int fallbackBottomMargin, int idleGapPx, int maxRowHeightPx) {
        int marginEnd = computeComposeButtonMarginEnd(measureTrailingSiblingsExtentPx(parent, et, btn), idleGapPx);
        int bottomMargin = computeComposeButtonBottomMargin(
                measureComposerRowHeightPx(parent, et, btn, maxRowHeightPx), btnH, fallbackBottomMargin);
        return new int[]{marginEnd, bottomMargin};
    }

    private static boolean hasVisibleDescendant(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() == View.VISIBLE && child.getAlpha() > 0.05f && child.getWidth() > 0) {
                return true;
            }
        }
        return false;
    }

    private static int measureTrailingSiblingsExtentPx(ViewGroup parent, EditText et, View btn) {
        int parentWidth = parent.getWidth();
        if (parentWidth <= 0) return 0;
        boolean rtl = parent.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int maxExtent = 0;
        int halfParent = parentWidth / 2;
        int fullThreshold = (parentWidth * 2) / 3;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View sibling = parent.getChildAt(i);
            if (sibling == et || sibling == btn) continue;
            if (sibling.getVisibility() != View.VISIBLE
                    || sibling.getAlpha() <= 0.05f
                    || sibling.getWidth() <= 0
                    || sibling.getHeight() <= 0) {
                continue;
            }
            if (sibling.getWidth() >= fullThreshold) continue;
            if (sibling instanceof ViewGroup && !hasVisibleDescendant((ViewGroup) sibling)) continue;

            int extent;
            if (!rtl) {
                if (sibling.getLeft() < halfParent) continue;
                extent = parentWidth - Math.round(sibling.getLeft() + sibling.getTranslationX());
            } else {
                if (sibling.getRight() > halfParent) continue;
                extent = Math.round(sibling.getRight() + sibling.getTranslationX());
            }
            if (extent < 0) extent = 0;
            if (extent > halfParent) extent = halfParent;
            if (extent > maxExtent) maxExtent = extent;
        }
        return maxExtent;
    }

    static int[] normalizeSelectionRange(String fullText, int selStart, int selEnd) {
        if (fullText == null || fullText.isEmpty() || selStart < 0 || selEnd < 0 || selStart == selEnd) {
            return null;
        }
        int len = fullText.length();
        int start = Math.max(0, Math.min(Math.min(selStart, selEnd), len));
        int end = Math.max(0, Math.min(Math.max(selStart, selEnd), len));
        if (end <= start || (start == 0 && end == len)) {
            return null;
        }
        if (fullText.substring(start, end).trim().isEmpty()) {
            return null;
        }
        return new int[]{start, end};
    }

    static String spliceTranslatedSelection(String fullText, int start, int end, String translatedSlice) {
        if (fullText == null) return translatedSlice != null ? translatedSlice : "";
        int len = fullText.length();
        int s = Math.max(0, Math.min(start, len));
        int e = Math.max(s, Math.min(end, len));
        String rep = translatedSlice != null ? translatedSlice : "";
        return fullText.substring(0, s) + rep + fullText.substring(e);
    }

    private static boolean translateDraftInPlace(
            Object chatFrag,
            EditText et,
            int account,
            long dialogId,
            String targetLang,
            Runnable onBeforeStart,
            Runnable onFinishUi) {
        return translateDraftInPlace(chatFrag, et, account, dialogId, targetLang, null, onBeforeStart, onFinishUi);
    }

    private static boolean translateDraftInPlace(
            Object chatFrag,
            EditText et,
            int account,
            long dialogId,
            String targetLang,
            int[] explicitSelection,
            Runnable onBeforeStart,
            Runnable onFinishUi) {
        Editable editable = et != null ? et.getText() : null;
        String draft = editable != null ? editable.toString() : "";
        if (draft.trim().isEmpty()) {
            showShortToast(Translator.get(Keys.TranslatorBeforeSendEmpty));
            return false;
        }
        final int[] range;
        if (explicitSelection != null && explicitSelection.length >= 2) {
            range = normalizeSelectionRange(draft, explicitSelection[0], explicitSelection[1]);
        } else if (et != null) {
            range = normalizeSelectionRange(draft, et.getSelectionStart(), et.getSelectionEnd());
        } else {
            range = null;
        }
        final boolean partial = range != null;
        final String sourceText = partial ? draft.substring(range[0], range[1]) : draft;

        State rawSt = TranslatorConfig.getMutableCopy();
        rawSt.targetLangOverride = targetLang;
        final State safeSt = TranslatorHooks.preparePrivacySafeState(account, dialogId, rawSt);
        if (safeSt == null) {
            showShortToast(Translator.get(Keys.AiCatchupPrivacyBlocked));
            return false;
        }
        if (onBeforeStart != null) onBeforeStart.run();
        EXECUTOR.execute(() -> {
            try {
                TranslationResponse res = TranslatorEngine.translateSingle(safeSt, sourceText, targetLang);
                String translated = res.texts != null && !res.texts.isEmpty() ? res.texts.get(0) : "";
                if (translated != null && !translated.trim().isEmpty()) {
                    postMain(() -> {
                        String updatedFull = partial
                                ? spliceTranslatedSelection(draft, range[0], range[1], translated)
                                : translated;
                        int caretPos = partial
                                ? range[0] + translated.length()
                                : updatedFull.length();
                        LAST_TRANSLATED_DRAFT.put(dialogId, updatedFull);
                        LAST_DRAFT_UNDO.put(dialogId, new DraftUndoEntry(draft, updatedFull, targetLang));
                        setComposerTextWithCaret(et, updatedFull, caretPos);
                        refreshComposerBadgeForDialog(dialogId);
                        String toastKey = partial
                                ? Keys.TranslatorBeforeSendSelectionToast
                                : Keys.TranslatorBeforeSendToast;
                        showShortToast(String.format(
                                Locale.getDefault(),
                                Translator.get(toastKey),
                                targetLang.toUpperCase(Locale.US)));
                    });
                }
            } catch (Throwable err) {
                Logger.e(err);
                showShortToast(err.getMessage() != null ? err.getMessage() : "Translate failed");
            } finally {
                if (onFinishUi != null) {
                    postMain(onFinishUi);
                }
            }
        });
        return true;
    }

    private static void attachComposeTranslateButton(View enterView, Object chatFrag, int account, long dialogId) {
        if (!(enterView instanceof ViewGroup)) return;
        EditText et = findPrimaryEditText((ViewGroup) enterView);
        if (et == null) return;
        ViewGroup parent = et.getParent() instanceof ViewGroup ? (ViewGroup) et.getParent() : null;
        if (parent == null) return;

        Context ctx = parent.getContext();
        final int btnMinW = UiSheetComponents.dp(ctx, 42);
        final int btnH = UiSheetComponents.dp(ctx, 26);
        final int fallbackBottomMargin = UiSheetComponents.dp(ctx, 11);
        final int maxRowHeightPx = UiSheetComponents.dp(ctx, 56);
        final int textGapPx = UiSheetComponents.dp(ctx, 6);
        final int idleGapPx = UiSheetComponents.dp(ctx, 6);

        TextView existing = parent.findViewWithTag(TAG_COMPOSE_TR_BTN);
        TextView btn = existing != null ? existing : createComposeTranslateBadgeButton(ctx, btnMinW);
        if (existing == null) {
            if (parent instanceof LinearLayout) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, btnH);
                lp.gravity = Gravity.BOTTOM;
                lp.bottomMargin = fallbackBottomMargin;
                lp.setMarginStart(UiSheetComponents.dp(ctx, 4));
                lp.setMarginEnd(UiSheetComponents.dp(ctx, 4));
                int etIdx = parent.indexOfChild(et);
                parent.addView(btn, etIdx >= 0 ? etIdx + 1 : parent.getChildCount(), lp);
            } else if (parent instanceof FrameLayout) {
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, btnH, Gravity.END | Gravity.BOTTOM);
                lp.bottomMargin = fallbackBottomMargin;
                lp.setMarginEnd(idleGapPx);
                parent.addView(btn, lp);
            } else {
                return;
            }
        }

        ComposerBinding existingBinding = COMPOSER_BINDINGS.get(parent);
        final ComposerBinding binding;
        if (existingBinding != null && existingBinding.btn == btn && existingBinding.et == et) {
            existingBinding.chatFragRef = new WeakReference<>(chatFrag);
            existingBinding.account = account;
            existingBinding.dialogId = dialogId;
            binding = existingBinding;
        } else {
            binding = new ComposerBinding(
                    chatFrag, account, dialogId, btn, et, parent,
                    btnMinW, btnH, fallbackBottomMargin, maxRowHeightPx, textGapPx, idleGapPx);
            COMPOSER_BINDINGS.put(parent, binding);
        }
        EDIT_TO_PARENT.put(et, parent);

        binding.syncLayout.run();
        binding.requestSync();

        if (parent instanceof FrameLayout) {
            if (WATCHED_LAYOUT_VIEWS.add(parent)) {
                parent.addOnLayoutChangeListener(SHARED_LAYOUT_LISTENER);
            }
            for (int i = 0; i < parent.getChildCount(); i++) {
                View sibling = parent.getChildAt(i);
                if (sibling != et && sibling != btn && WATCHED_LAYOUT_VIEWS.add(sibling)) {
                    sibling.addOnLayoutChangeListener(SHARED_LAYOUT_LISTENER);
                }
            }
            if (WATCHED_PRE_DRAW_PARENTS.add(parent)) {
                final WeakReference<ViewGroup> parentRef = new WeakReference<>(parent);
                parent.getViewTreeObserver().addOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) () -> {
                    ViewGroup p = parentRef.get();
                    ComposerBinding b = p != null ? COMPOSER_BINDINGS.get(p) : null;
                    if (b != null
                            && b.btn.getVisibility() == View.VISIBLE
                            && b.btn.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                        FrameLayout.LayoutParams btnLp = (FrameLayout.LayoutParams) b.btn.getLayoutParams();
                        int[] want = computeDesiredBtnMargins(
                                b.parent, b.et, b.btn, b.btnH, b.fallbackBottomMargin, b.idleGapPx, b.maxRowHeightPx);
                        if (btnLp.getMarginEnd() != want[0] || btnLp.bottomMargin != want[1]) {
                            b.requestSync();
                        }
                    }
                    return true;
                });
            }
        }

        btn.setOnClickListener(v -> {
            long activeDid = binding.dialogId;
            DraftUndoEntry undo = LAST_DRAFT_UNDO.get(activeDid);
            Editable curEditable = et.getText();
            String curText = curEditable != null ? curEditable.toString() : "";
            if (isUndoMatchingDraft(undo, curText)) {
                LAST_DRAFT_UNDO.remove(activeDid);
                LAST_TRANSLATED_DRAFT.remove(activeDid);
                setComposerTextClamped(et, undo.original);
                showShortToast(Translator.get(Keys.TranslatorBeforeSendRestored));
                binding.syncLayout.run();
                binding.requestSync();
                return;
            }

            binding.translating = true;
            btn.setEnabled(false);
            btn.setText("\u2026");
            int activeAcc = binding.account;
            Object activeFrag = binding.chatFragRef.get();
            String targetLang = resolveEffectiveOutgoingLang(activeDid);
            boolean started = translateDraftInPlace(activeFrag, et, activeAcc, activeDid, targetLang, null, () -> {
                binding.translating = false;
                btn.setEnabled(true);
                binding.syncLayout.run();
                binding.requestSync();
            });
            if (!started) {
                binding.translating = false;
                btn.setEnabled(true);
                binding.syncLayout.run();
                binding.requestSync();
            }
        });
        btn.setOnLongClickListener(v -> {
            showOutgoingTranslateSheet(binding.chatFragRef.get(), binding.account, binding.dialogId);
            return true;
        });

        if (WATCHED_EDIT_TEXTS.add(et)) {
            final WeakReference<EditText> etRef = new WeakReference<>(et);
            et.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override
                public void afterTextChanged(Editable s) {
                    EditText edit = etRef.get();
                    ViewGroup ownerParent = edit != null ? EDIT_TO_PARENT.get(edit) : null;
                    ComposerBinding b = ownerParent != null ? COMPOSER_BINDINGS.get(ownerParent) : null;
                    if (b != null) {
                        DraftUndoEntry undo = LAST_DRAFT_UNDO.get(b.dialogId);
                        String text = s != null ? s.toString() : "";
                        if (undo != null && !isUndoMatchingDraft(undo, text)) {
                            LAST_DRAFT_UNDO.remove(b.dialogId);
                        }
                        b.syncLayout.run();
                        b.requestSync();
                    }
                }
            });
        }
    }

    private static void refreshComposerBadgeForDialog(long dialogId) {
        java.util.List<ComposerBinding> matches = new java.util.ArrayList<>(2);
        synchronized (COMPOSER_BINDINGS) {
            for (ComposerBinding b : COMPOSER_BINDINGS.values()) {
                if (b != null && b.dialogId == dialogId) {
                    matches.add(b);
                }
            }
        }
        for (ComposerBinding b : matches) {
            b.syncLayout.run();
            b.requestSync();
        }
    }

    private static void styleComposeBadgeButton(TextView btn, boolean isLight, boolean undoAvail) {
        UiDesign.Palette p = UiDesign.Palette.of(isLight);
        btn.setTextColor(p.accentBlue);
        btn.setContentDescription(Translator.get(
                undoAvail ? Keys.TranslatorBeforeSendUndo : Keys.TranslatorBeforeSendDraft));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(undoAvail ? p.accentSoft : p.nativeChipBg);
        bg.setCornerRadius(UiSheetComponents.dp(btn.getContext(), 13));
        bg.setStroke(Math.max(1, UiSheetComponents.dp(btn.getContext(), 1)),
                undoAvail ? p.accentBlue : p.nativeChipBorder);
        btn.setBackground(bg);
    }

    private static TextView createComposeTranslateBadgeButton(Context ctx, int minWidthPx) {
        TextView btn = new TextView(ctx);
        btn.setTag(TAG_COMPOSE_TR_BTN);
        btn.setMinWidth(minWidthPx);
        int hPad = UiSheetComponents.dp(ctx, 7);
        btn.setPadding(hPad, 0, hPad, 0);
        btn.setSingleLine(true);
        btn.setText(formatComposeBadgeLabel(TranslatorConfig.getState().targetLangOverride, false));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setGravity(Gravity.CENTER);
        styleComposeBadgeButton(btn, Theme.isLight(), false);
        UiDesign.attachPressScale(btn);
        return btn;
    }

    public static EditText findComposerEditTextForFragment(Object chatFrag) {
        if (chatFrag == null) return null;
        try {
            Object enterView = readMappedObject(chatFrag, "ChatActivity", "chatActivityEnterView");
            if (enterView instanceof ViewGroup) {
                return findPrimaryEditText((ViewGroup) enterView);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static EditText findPrimaryEditText(ViewGroup root) {
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof EditText && child.getVisibility() == View.VISIBLE) {
                return (EditText) child;
            }
            if (child instanceof ViewGroup) {
                EditText found = findPrimaryEditText((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void showShortToast(String msg) {
        if (msg == null || msg.trim().isEmpty()) return;
        postMain(() -> {
            try {
                Context ctx = Utils.getCurrentActivity();
                if (ctx != null) {
                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable ignored) {}
        });
    }

    // -------------------------------------------------------------------------
    // Reflection helpers
    // -------------------------------------------------------------------------

    private static Object readMappedObject(Object obj, String classKey, String fieldKey) {
        return MappedReflect.getObject(obj, classKey, fieldKey);
    }

    private static long readMappedLong(Object obj, String classKey, String fieldKey, long def) {
        return MappedReflect.getLong(obj, classKey, fieldKey, def);
    }

    private static void writeMappedField(Object obj, String classKey, String fieldKey, Object val) {
        MappedReflect.setObject(obj, classKey, fieldKey, val);
    }
}
