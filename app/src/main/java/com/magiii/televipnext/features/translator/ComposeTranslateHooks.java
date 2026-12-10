package com.magiii.televipnext.features.translator;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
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
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.CreditsSheet;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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

    /** Signed-byte menu ID (-128..-2) for R8 ActionBarMenuItem narrowing compatibility. */
    private static final int ID_TRANSLATE_DRAFT = -116;
    private static final int MAX_CHATS_STORED = 200;

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tv-compose-tr");
        t.setDaemon(true);
        return t;
    });

    private static volatile boolean initialized = false;
    private static volatile Method sendParamsMethodObj;

    private static final Set<Class<?>> HOOKED_LISTENERS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final Map<Long, WeakReference<Object>> ACTIVE_CHAT_FRAGMENTS = new ConcurrentHashMap<>();
    private static final Set<Object> BYPASS_PARAMS = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Anti-double-translate guard (dialogId -> last translated text inserted into composer). */
    private static final Map<Long, String> LAST_TRANSLATED_DRAFT = new ConcurrentHashMap<>();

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

    // -------------------------------------------------------------------------
    // 1. ChatActivity 3-dot overflow menu & active fragment tracking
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
                    ACTIVE_CHAT_FRAGMENTS.put(dialogId, new WeakReference<>(param.thisObject));

                    if (!isActive()) return;

                    ActionBarMenuItem headerItem = chat.getHeaderItem();
                    if (headerItem.getActionBarMenuItem() != null) {
                        int icon = SettingsIconResolver.resolveDrawableId("msg_translate", "msg_language", "msg_edit");
                        headerItem.lazilyAddSubItem(
                                ID_TRANSLATE_DRAFT, icon, Translator.get(Keys.TranslatorBeforeSendDraft));
                    }

                    Object actionBar = chat.getActionBar();
                    if (actionBar == null) return;
                    String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                    if (ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) == null) return;
                    Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                    if (listener != null) {
                        hookOnItemClick(listener.getClass());
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void hookOnItemClick(Class<?> listenerCls) {
        if (listenerCls == null || !HOOKED_LISTENERS.add(listenerCls)) return;
        String methodName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
        Method m = ReflectHelper.findMethodInHierarchy(listenerCls, methodName, int.class);
        if (m == null && !"onItemClick".equals(methodName)) {
            m = ReflectHelper.findMethodInHierarchy(listenerCls, "onItemClick", int.class);
        }
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) return;
                    int id = (Integer) param.args[0];
                    if (id != ID_TRANSLATE_DRAFT) return;
                    param.setResult(null);

                    Object chatFrag = resolveOuterChatActivity(param.thisObject);
                    if (chatFrag == null) return;
                    ChatActivity chat = new ChatActivity(chatFrag);
                    long dialogId = chat.getDialogId();
                    if (dialogId != 0L) {
                        ACTIVE_CHAT_FRAGMENTS.put(dialogId, new WeakReference<>(chatFrag));
                        showOutgoingTranslateSheet(chatFrag, dialogId);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static Object resolveOuterChatActivity(Object listenerObj) {
        if (listenerObj == null) return null;
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return null;
        for (Class<?> c = listenerObj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (chatCls.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(listenerObj);
                        if (v != null) return v;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // 2. SendMessagesHelper#sendMessage(SendMessageParams): Auto-translate hook
    // -------------------------------------------------------------------------

    private static void hookSendMessageParams() {
        Class<?> helperCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (helperCls == null || paramsCls == null) return;

        String methodName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageParams");
        Method m = ReflectHelper.findMethodInHierarchy(helperCls, methodName, paramsCls);
        if (m == null) {
            m = ReflectHelper.findMethodInHierarchy(helperCls, "sendMessage", paramsCls);
        }
        if (m == null) return;
        sendParamsMethodObj = m;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    if (!isActive() || param.args == null || param.args.length == 0) return;
                    Object paramsObj = param.args[0];
                    if (paramsObj == null) return;
                    synchronized (BYPASS_PARAMS) {
                        if (BYPASS_PARAMS.remove(paramsObj)) return;
                    }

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
                        return;
                    }

                    final String targetLang = resolveEffectiveOutgoingLang(peer);
                    final State snapshotState = TranslatorConfig.getMutableCopy();
                    // Force requested outgoing language rather than incoming targetLangOverride
                    snapshotState.targetLangOverride = targetLang;
                    final Object helperInstance = param.thisObject;
                    final boolean reviewFirst = snapshotState.translateBeforeSendReview;

                    param.setResult(null);

                    EXECUTOR.execute(() -> {
                        try {
                            TranslationResponse res = TranslatorEngine.translateSingle(snapshotState, text, targetLang);
                            String translated = res.texts != null && !res.texts.isEmpty() ? res.texts.get(0) : "";
                            if (translated == null || translated.trim().isEmpty()) {
                                dispatchOriginal(helperInstance, paramsObj);
                                return;
                            }
                            if (reviewFirst) {
                                MAIN.post(() -> {
                                    EditText editText = findComposerEditText(peer);
                                    if (editText != null) {
                                        LAST_TRANSLATED_DRAFT.put(peer, translated);
                                        editText.setText(translated);
                                        editText.setSelection(translated.length());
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
                            dispatchOriginal(helperInstance, paramsObj);
                        }
                    });
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void dispatchOriginal(Object helperInstance, Object paramsObj) {
        Method m = sendParamsMethodObj;
        if (m == null || helperInstance == null || paramsObj == null) return;
        MAIN.post(() -> {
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

    private static void showOutgoingTranslateSheet(Object chatFrag, long dialogId) {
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
            draftCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorBeforeSendDraft),
                    Color.rgb(14, 165, 233), UiDesign.ICON_MESSAGES));

            UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, draftCard,
                    Translator.get(Keys.TranslatorBeforeSendDraft) + " (" + langRef[0].toUpperCase(Locale.US) + ")",
                    p.accentBlue, true, () -> {
                        EditText et = findComposerEditTextForFragment(chatFrag);
                        if (et == null) et = findComposerEditText(dialogId);
                        Editable editable = et != null ? et.getText() : null;
                        String draft = editable != null ? editable.toString() : "";
                        if (draft.trim().isEmpty()) {
                            showShortToast(Translator.get(Keys.TranslatorBeforeSendEmpty));
                            return;
                        }
                        final EditText targetEt = et;
                        final String targetLang = langRef[0];
                        sheet.dismiss();
                        State st = TranslatorConfig.getMutableCopy();
                        st.targetLangOverride = targetLang;
                        EXECUTOR.execute(() -> {
                            try {
                                TranslationResponse res = TranslatorEngine.translateSingle(st, draft, targetLang);
                                String translated = res.texts != null && !res.texts.isEmpty() ? res.texts.get(0) : "";
                                if (translated != null && !translated.trim().isEmpty()) {
                                    MAIN.post(() -> {
                                        LAST_TRANSLATED_DRAFT.put(dialogId, translated);
                                        targetEt.setText(translated);
                                        targetEt.setSelection(translated.length());
                                        showShortToast(String.format(
                                                Locale.getDefault(),
                                                Translator.get(Keys.TranslatorBeforeSendToast),
                                                targetLang.toUpperCase(Locale.US)));
                                    });
                                }
                            } catch (Throwable err) {
                                Logger.e(err);
                                showShortToast(err.getMessage() != null ? err.getMessage() : "Translate failed");
                            }
                        });
                    });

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
            langCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorBeforeSendLang),
                    Color.rgb(120, 92, 246), UiDesign.ICON_UI));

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
                    chip.setTextColor(selected ? Color.WHITE : p.textPrimary);
                    chip.setPadding(UiSheetComponents.dp(activity, 11), UiSheetComponents.dp(activity, 6),
                            UiSheetComponents.dp(activity, 11), UiSheetComponents.dp(activity, 6));
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(selected ? p.accentBlue : p.accentSoft);
                    bg.setCornerRadius(UiSheetComponents.dp(activity, 14));
                    chip.setBackground(bg);
                    UiDesign.attachPressScale(chip);
                    chip.setOnClickListener(v -> {
                        langRef[0] = code;
                        setChatConfig(dialogId, autoRef[0], langRef[0]);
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

    public static EditText findComposerEditText(long dialogId) {
        WeakReference<Object> ref = ACTIVE_CHAT_FRAGMENTS.get(dialogId);
        Object chatFrag = ref != null ? ref.get() : null;
        return findComposerEditTextForFragment(chatFrag);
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
        MAIN.post(() -> {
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
        if (obj == null) return null;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        if (mapped != null && !mapped.isEmpty()) {
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), mapped);
                if (f != null) {
                    f.setAccessible(true);
                    Object v = f.get(obj);
                    if (v != null) return v;
                }
            } catch (Throwable ignored) {}
        }
        if (!fieldKey.equals(mapped)) {
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), fieldKey);
                if (f != null) {
                    f.setAccessible(true);
                    return f.get(obj);
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static long readMappedLong(Object obj, String classKey, String fieldKey, long def) {
        if (obj == null) return def;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        if (mapped != null && !mapped.isEmpty()) {
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), mapped);
                if (f != null) {
                    f.setAccessible(true);
                    return f.getLong(obj);
                }
            } catch (Throwable ignored) {}
        }
        if (!fieldKey.equals(mapped)) {
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), fieldKey);
                if (f != null) {
                    f.setAccessible(true);
                    return f.getLong(obj);
                }
            } catch (Throwable ignored) {}
        }
        return def;
    }

    private static void writeMappedField(Object obj, String classKey, String fieldKey, Object val) {
        if (obj == null) return;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        if (mapped != null && !mapped.isEmpty()) {
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), mapped);
                if (f != null) {
                    f.setAccessible(true);
                    f.set(obj, val);
                    return;
                }
            } catch (Throwable ignored) {}
        }
        if (!fieldKey.equals(mapped)) {
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), fieldKey);
                if (f != null) {
                    f.setAccessible(true);
                    f.set(obj, val);
                }
            } catch (Throwable ignored) {}
        }
    }
}
