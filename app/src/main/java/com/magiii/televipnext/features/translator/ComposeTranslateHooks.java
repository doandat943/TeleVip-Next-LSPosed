package com.magiii.televipnext.features.translator;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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

import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.ui.AiLanguagePickerPage;
import com.magiii.televipnext.features.ai.ui.AiModelPickerPage;
import com.magiii.televipnext.features.ai.ui.AiSettingsSheet;
import com.magiii.televipnext.features.translator.TranslationEntityCodec.DecodedText;
import com.magiii.televipnext.features.translator.TranslationEntityCodec.EncodedText;
import com.magiii.televipnext.features.translator.TranslationEntityCodec.EntitySpan;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;
import com.magiii.televipnext.features.translator.TranslatorEngine.TranslationResponse;
import com.magiii.televipnext.xposed.pipelines.ActiveChatTracker;
import com.magiii.televipnext.xposed.pipelines.SendMessagePipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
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

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tv-compose-tr");
        t.setDaemon(true);
        return t;
    });

    private static volatile boolean initialized = false;

    private static String dialogKey(int account, long dialogId) {
        return account + ":" + dialogId;
    }

    private static final Set<Object> BYPASS_PARAMS = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Anti-double-translate guard (account:dialogId -> last translated text inserted into composer). */
    private static final Map<String, String> LAST_TRANSLATED_DRAFT = Collections.synchronizedMap(
            new LinkedHashMap<String, String>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > 64;
                }
            });
    /** Tracks dialogs whose current draft has already been reviewed so minor typo edits don't re-translate. */
    private static final Set<String> REVIEWED_DRAFT_DIALOGS = Collections.newSetFromMap(
            Collections.synchronizedMap(new LinkedHashMap<String, Boolean>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                    return size() > 64;
                }
            }));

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

    /** Bounded per-dialog 1-tap undo buffer (account:dialogId -> original & translated draft). */
    private static final Map<String, DraftUndoEntry> LAST_DRAFT_UNDO = Collections.synchronizedMap(
            new LinkedHashMap<String, DraftUndoEntry>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, DraftUndoEntry> eldest) {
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

    static boolean shouldApplyAsyncDraft(
            String expectedOriginal, String currentDraft, boolean allowEmptyAfterSend) {
        if (expectedOriginal == null) return false;
        String cur = currentDraft != null ? currentDraft : "";
        if (cur.isEmpty()) {
            return allowEmptyAfterSend;
        }
        return cur.equals(expectedOriginal);
    }

    static boolean isAlreadyTranslatedDraft(String prevTranslated, String currentText) {
        if (prevTranslated == null || currentText == null) return false;
        String prevNorm = prevTranslated.replace("\r\n", "\n").trim();
        String curNorm = currentText.replace("\r\n", "\n").trim();
        return !prevNorm.isEmpty() && prevNorm.equals(curNorm);
    }

    static boolean shouldDispatchImmediatelyOnReview(String originalText, String translatedText) {
        if (translatedText == null || translatedText.trim().isEmpty()) return true;
        return isAlreadyTranslatedDraft(originalText, translatedText);
    }

    private ComposeTranslateHooks() {}

    public static void invalidateCache() {
        ChatTranslatePrefs.invalidateCache();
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

    private static String resolveEffectiveOutgoingLang(int account, long dialogId) {
        return ChatTranslatePrefs.resolveOutgoingLang(account, dialogId, TranslatorConfig.getState());
    }

    public static boolean isTranslateDraftAvailable(int account, long dialogId) {
        if (dialogId == 0L) return false;
        State st = TranslatorConfig.getState();
        if (!st.isEngineActive()) return false;
        return TranslatorHooks.preparePrivacySafeState(account, dialogId, st) != null;
    }

    public static void openOutgoingTranslateForChat(Object chatFrag, int account, long dialogId) {
        if (!isTranslateDraftAvailable(account, dialogId)) return;
        ActiveChatTracker.record(chatFrag, account, dialogId);
        MainThread.post(() -> showOutgoingTranslateSheet(chatFrag, account, dialogId));
    }

    // -------------------------------------------------------------------------
    // 1. Compose Translate Button (文A) & active fragment tracking
    // -------------------------------------------------------------------------

    private static void hookChatActivityMenu() {
        ActiveChatTracker.registerCreateViewListener((chatFragRef, account, dialogId) -> {
            if (!isActive() && !(TranslatorHooks.isFeatureEnabled() && TranslatorConfig.getState().showComposeTranslateButton)) {
                return;
            }
            if (TranslatorHooks.preparePrivacySafeState(account, dialogId, TranslatorConfig.getState()) == null) {
                return;
            }
            if (TranslatorConfig.getState().showComposeTranslateButton) {
                Object enterView = MappedReflect.getObject(chatFragRef, "ChatActivity", "chatActivityEnterView");
                if (enterView instanceof View) {
                    ((View) enterView).post(() ->
                            attachComposeTranslateButton((View) enterView, chatFragRef, account, dialogId));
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

                long peer = MappedReflect.getLong(paramsObj, "SendMessageParams", "peer", 0L);
                if (peer == 0L) return;

                final int account = ctx.account;
                ChatTranslatePrefs.Entry chatCfg = ChatTranslatePrefs.get(account, peer);
                if (!chatCfg.auto) return;

                // Only intercept pure outgoing text (skip edits, retries, and media attachments)
                if (MappedReflect.getObjectOptional(paramsObj, "SendMessageParams", "editingMessageObject") != null
                        || MappedReflect.getObject(paramsObj, "SendMessageParams", "retryMessageObject") != null
                        || MappedReflect.getObject(paramsObj, "SendMessageParams", "path") != null
                        || MappedReflect.getObject(paramsObj, "SendMessageParams", "photo") != null
                        || MappedReflect.getObject(paramsObj, "SendMessageParams", "document") != null) {
                    return;
                }

                Object rawMsg = MappedReflect.getObject(paramsObj, "SendMessageParams", "message");
                if (!(rawMsg instanceof String)) return;
                String text = (String) rawMsg;
                if (text.trim().isEmpty() || TranslatorEngine.shouldSkipTranslation(text)) return;

                final String dKey = dialogKey(account, peer);
                // Anti-double-translate guard (exact match OR minor typo edits on a reviewed draft)
                String prevTranslated = LAST_TRANSLATED_DRAFT.get(dKey);
                if (isAlreadyTranslatedDraft(prevTranslated, text) || REVIEWED_DRAFT_DIALOGS.remove(dKey)) {
                    LAST_TRANSLATED_DRAFT.remove(dKey);
                    REVIEWED_DRAFT_DIALOGS.remove(dKey);
                    LAST_DRAFT_UNDO.remove(dKey);
                    MainThread.post(() -> refreshComposerBadgeForDialog(account, peer));
                    return;
                }

                final String targetLang = resolveEffectiveOutgoingLang(account, peer);
                final State rawState = ChatTranslatePrefs.applyToState(
                        account, peer, TranslatorConfig.getMutableCopy());
                // Force requested outgoing language rather than incoming targetLangOverride
                rawState.targetLangOverride = targetLang;
                final State effectiveState = TranslatorHooks.preparePrivacySafeState(account, peer, rawState);
                if (effectiveState == null) {
                    // Privacy guard blocks cloud translation on Secret/Hidden chats — do not leak to cloud
                    return;
                }
                final boolean localOnly = PrivacyContext.isLocalOnlyRequired(account, peer, false);

                final List<EntitySpan> sourceSpans = TranslatorHooks.extractEntitySpans(
                        MappedReflect.getObject(paramsObj, "SendMessageParams", "entities"));
                final EncodedText encoded = !sourceSpans.isEmpty()
                        ? TranslationEntityCodec.encode(text, sourceSpans)
                        : null;
                final String inputForTranslator = encoded != null ? encoded.markedText : text;

                final Object helperInstance = ctx.helper;
                final boolean reviewFirst = effectiveState.translateBeforeSendReview;

                ctx.cancel();

                EXECUTOR.execute(() -> {
                    try {
                        TranslationResponse res = TranslatorEngine.translateBatch(
                                effectiveState, Collections.singletonList(inputForTranslator), targetLang,
                                false, null, localOnly);
                        String rawTranslated = res.texts != null && !res.texts.isEmpty() ? res.texts.get(0) : "";
                        if (rawTranslated == null || rawTranslated.trim().isEmpty()) {
                            restoreComposerDraftIfEmpty(account, peer, text);
                            showShortToast(Translator.get(Keys.ComposeTranslateEmptyToast));
                            return;
                        }
                        final String translated;
                        final ArrayList<Object> remappedEntities;
                        if (encoded != null) {
                            DecodedText decoded = TranslationEntityCodec.decode(rawTranslated, encoded.indexedSpans, text);
                            translated = decoded.plainText;
                            if (translated == null || translated.trim().isEmpty()) {
                                restoreComposerDraftIfEmpty(account, peer, text);
                                showShortToast(Translator.get(Keys.ComposeTranslateEmptyToast));
                                return;
                            }
                            ArrayList<Object> entCopies = new ArrayList<>(decoded.spans.size());
                            for (EntitySpan sp : decoded.spans) {
                                Object cloned = TranslatorHooks.cloneEntityWithRange(sp);
                                if (cloned != null) {
                                    entCopies.add(cloned);
                                }
                            }
                            remappedEntities = entCopies;
                        } else {
                            translated = rawTranslated;
                            remappedEntities = null;
                        }

                        if (reviewFirst && !shouldDispatchImmediatelyOnReview(text, translated)) {
                            MainThread.post(() -> {
                                EditText editText = findComposerEditText(account, peer);
                                if (editText != null && editText.isAttachedToWindow()) {
                                    Editable curEd = editText.getText();
                                    String curDraft = curEd != null ? curEd.toString() : "";
                                    if (!shouldApplyAsyncDraft(text, curDraft, true)) {
                                        // User started composing a new draft; dispatch translated message directly so it isn't lost
                                        applyTranslatedToParams(paramsObj, translated, remappedEntities, !sourceSpans.isEmpty());
                                        dispatchOriginal(helperInstance, paramsObj);
                                        return;
                                    }
                                    setComposerTextClamped(editText, translated);
                                    Editable appliedEd = editText.getText();
                                    String storedDraft = (appliedEd != null && !appliedEd.toString().isEmpty())
                                            ? appliedEd.toString()
                                            : translated;
                                    LAST_TRANSLATED_DRAFT.put(dKey, storedDraft);
                                    REVIEWED_DRAFT_DIALOGS.add(dKey);
                                    LAST_DRAFT_UNDO.put(dKey, new DraftUndoEntry(text, storedDraft, targetLang));
                                    refreshComposerBadgeForDialog(account, peer);
                                    showShortToast(Translator.get(Keys.TranslatorBeforeSendToast,
                                            targetLang.toUpperCase(Locale.US)));
                                } else {
                                    // Composer unavailable -> dispatch translated directly
                                    applyTranslatedToParams(paramsObj, translated, remappedEntities, !sourceSpans.isEmpty());
                                    dispatchOriginal(helperInstance, paramsObj);
                                }
                            });
                        } else {
                            applyTranslatedToParams(paramsObj, translated, remappedEntities, !sourceSpans.isEmpty());
                            dispatchOriginal(helperInstance, paramsObj);
                        }
                    } catch (Throwable err) {
                        Logger.e(err);
                        restoreComposerDraftIfEmpty(account, peer, text);
                        showShortToast(err.getMessage() != null ? err.getMessage() : Translator.get(Keys.ComposeTranslateFailedNotSentToast));
                    }
                });
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static void restoreComposerDraftIfEmpty(int account, long dialogId, String originalText) {
        if (originalText == null || originalText.isEmpty()) return;
        MainThread.post(() -> {
            EditText editText = findComposerEditText(account, dialogId);
            if (editText != null && editText.isAttachedToWindow()) {
                Editable cur = editText.getText();
                if (cur == null || cur.length() == 0) {
                    setComposerTextClamped(editText, originalText);
                }
            }
        });
    }

    private static void applyTranslatedToParams(
            Object paramsObj, String translated, ArrayList<Object> remappedEntities, boolean hadSourceEntities) {
        MappedReflect.setObject(paramsObj, "SendMessageParams", "message", translated);
        if (hadSourceEntities || remappedEntities != null) {
            MappedReflect.setObject(
                    paramsObj,
                    "SendMessageParams",
                    "entities",
                    remappedEntities != null ? remappedEntities : new ArrayList<>());
        }
    }

    private static void dispatchOriginal(Object helperInstance, Object paramsObj) {
        Method m = SendMessagePipeline.getTargetMethod();
        if (m == null || helperInstance == null || paramsObj == null) return;
        MainThread.post(() -> {
            synchronized (BYPASS_PARAMS) {
                BYPASS_PARAMS.add(paramsObj);
            }
            try {
                m.setAccessible(true);
                m.invoke(helperInstance, paramsObj);
            } catch (Throwable t) {
                Logger.e(t);
            } finally {
                synchronized (BYPASS_PARAMS) {
                    BYPASS_PARAMS.remove(paramsObj);
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // 3. In-Chat Translation Control Sheet (Engine + AI Model + Incoming/Outgoing)
    // -------------------------------------------------------------------------

    private static final String[] QUICK_LANG_CODES = {"vi", "en", "zh-CN", "ja", "ko", "ru"};

    private static void showOutgoingTranslateSheet(Object chatFrag, int account, long dialogId) {
        Activity activity = AndroidHelpers.resolveActivityOrCurrent(null);
        if (activity == null) return;
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            String chatTitle = LocalDialogCatalog.resolvePeerTitle(account, dialogId);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.TranslatorChatSheetTitle),
                    chatTitle != null && !chatTitle.isEmpty() ? chatTitle : null,
                    0.86f, 700);

            final ChatTranslatePrefs.Entry draft = ChatTranslatePrefs.get(account, dialogId);
            final boolean localOnly = PrivacyContext.isLocalOnlyRequired(account, dialogId, true);
            int padH = AndroidHelpers.dp(activity, 16);

            final Runnable[] syncAllRef = new Runnable[1];
            Runnable persistDraft = () -> {
                ChatTranslatePrefs.save(account, dialogId, draft);
                TranslatorHooks.refreshVisibleBubbleCells();
                refreshComposerBadgeForDialog(account, dialogId);
                if (syncAllRef[0] != null) syncAllRef[0].run();
            };

            // Card 1: Per-Chat Translation Engine & AI Model
            LinearLayout engineCard = UiSheetComponents.createCard(activity, p);
            engineCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorSectionProvider),
                    Color.rgb(59, 130, 246), UiVectorIcons.ICON_SPARKLES));

            String[] provIds = new String[TranslatorConfig.ALL_PROVIDERS.length + 1];
            provIds[0] = "";
            System.arraycopy(TranslatorConfig.ALL_PROVIDERS, 0, provIds, 1, TranslatorConfig.ALL_PROVIDERS.length);

            UiWrapFlowLayout provGroup = new UiWrapFlowLayout(activity, 7f, 7f, rtl);
            List<TextView> provChips = new ArrayList<>(provIds.length);
            for (String provId : provIds) {
                TextView chip = UiSheetComponents.createSelectChip(activity, p, mediumTf, "", false);
                provChips.add(chip);
                chip.setOnClickListener(v -> {
                    draft.provider = provId;
                    persistDraft.run();
                });
                provGroup.addView(chip);
            }
            LinearLayout.LayoutParams pgLp = UiSheetComponents.matchWrap();
            pgLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 12));
            engineCard.addView(provGroup, pgLp);

            LinearLayout aiModelWrap = new LinearLayout(activity);
            aiModelWrap.setOrientation(LinearLayout.VERTICAL);
            TextView aiModelVal = UiSheetComponents.addValueRow(
                    activity, p, mediumTf, rtl, aiModelWrap,
                    Translator.get(Keys.AiPickModelTitle),
                    Translator.get(Keys.AiSlotTranslateDesc),
                    "",
                    () -> {
                        if (!AiConfig.isConfigured()) {
                            AiSettingsSheet.show(activity, p, () -> {
                                if (syncAllRef[0] != null) syncAllRef[0].run();
                            });
                            return;
                        }
                        AiModelPickerPage.push(
                                activity, sheet, p, mediumTf, rtl,
                                Translator.get(Keys.AiPickModelTitle),
                                draft.getAiModelRef(),
                                Translator.get(Keys.AiInheritDefault),
                                true, localOnly,
                                picked -> {
                                    draft.setAiModelRef(picked);
                                    persistDraft.run();
                                });
                    },
                    true);
            engineCard.addView(aiModelWrap, UiSheetComponents.matchWrap());
            sheet.content.addView(engineCard, UiSheetComponents.matchWrap());

            // Card 2: Incoming Reading Language (Quick Bubble 文A, Chat Translate, Deep AI Translate)
            LinearLayout inLangCard = UiSheetComponents.createCard(activity, p);
            inLangCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorChatIncomingLang),
                    Color.rgb(16, 185, 129), UiVectorIcons.ICON_LANGUAGE));

            UiWrapFlowLayout inLangGroup = new UiWrapFlowLayout(activity, 7f, 7f, rtl);
            List<TextView> inQuickChips = new ArrayList<>(QUICK_LANG_CODES.length + 1);
            TextView inDefaultChip = UiSheetComponents.createSelectChip(activity, p, mediumTf, "", false);
            inDefaultChip.setOnClickListener(v -> {
                draft.inLang = "";
                persistDraft.run();
            });
            inQuickChips.add(inDefaultChip);
            inLangGroup.addView(inDefaultChip);

            for (String code : QUICK_LANG_CODES) {
                TextView ch = UiSheetComponents.createSelectChip(
                        activity, p, mediumTf, TranslatorConfig.getTargetLangLabel(code, code), false);
                ch.setOnClickListener(v -> {
                    draft.inLang = code;
                    persistDraft.run();
                });
                inQuickChips.add(ch);
                inLangGroup.addView(ch);
            }
            TextView inMoreChip = UiSheetComponents.createSelectChip(activity, p, mediumTf, "", false);
            inMoreChip.setOnClickListener(v -> AiLanguagePickerPage.push(
                    activity, sheet, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorChatIncomingLang),
                    draft.inLang,
                    Translator.get(Keys.TranslatorTargetLangAuto),
                    picked -> {
                        draft.inLang = picked != null ? picked : "";
                        persistDraft.run();
                    }));
            inLangGroup.addView(inMoreChip);

            LinearLayout.LayoutParams ilp = UiSheetComponents.matchWrap();
            ilp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 14));
            inLangCard.addView(inLangGroup, ilp);
            sheet.content.addView(inLangCard, UiSheetComponents.topMarginLp(activity, 10));

            // Card 3: Outgoing Draft Translate & Language
            LinearLayout draftCard = UiSheetComponents.createCard(activity, p);
            draftCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorBeforeSend),
                    Color.rgb(120, 92, 246), UiVectorIcons.ICON_MESSAGES));

            EditText initialEt = findComposerEditTextForFragment(chatFrag);
            if (initialEt == null) initialEt = findComposerEditText(account, dialogId);
            Editable initialEditable = initialEt != null ? initialEt.getText() : null;
            String initialDraft = initialEditable != null ? initialEditable.toString() : "";
            final int[] capturedRange = initialEt != null
                    ? normalizeSelectionRange(initialDraft, initialEt.getSelectionStart(), initialEt.getSelectionEnd())
                    : null;
            final String draftActionKey = capturedRange != null
                    ? Keys.TranslatorBeforeSendSelection
                    : Keys.TranslatorBeforeSendDraft;

            TextView draftRow = UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, draftCard,
                    "", p.tokens.accentText, true, () -> {
                        EditText et = findComposerEditTextForFragment(chatFrag);
                        if (et == null) et = findComposerEditText(account, dialogId);
                        Editable editable = et != null ? et.getText() : null;
                        String currentText = editable != null ? editable.toString() : "";
                        if (currentText.trim().isEmpty()) {
                            showShortToast(Translator.get(Keys.TranslatorBeforeSendEmpty));
                            return;
                        }
                        String targetOut = ChatTranslatePrefs.resolveOutgoingLang(
                                account, dialogId, TranslatorConfig.getState());
                        translateDraftInPlace(et, account, dialogId, targetOut,
                                capturedRange, sheet::dismiss, null);
                    });

            final String dKey = dialogKey(account, dialogId);
            DraftUndoEntry sheetUndo = LAST_DRAFT_UNDO.get(dKey);
            if (initialEt != null && isUndoMatchingDraft(sheetUndo, initialDraft)) {
                final EditText undoEt = initialEt;
                UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, draftCard,
                        Translator.get(Keys.TranslatorBeforeSendUndo),
                        p.tokens.accentText, true, () -> {
                            LAST_DRAFT_UNDO.remove(dKey);
                            LAST_TRANSLATED_DRAFT.remove(dKey);
                            setComposerTextClamped(undoEt, sheetUndo.original);
                            refreshComposerBadgeForDialog(account, dialogId);
                            showShortToast(Translator.get(Keys.TranslatorBeforeSendRestored));
                            sheet.dismiss();
                        });
            }

            final UiDesign.PillSwitchView autoSw = UiSheetComponents.addToggleRow(activity, p, null, rtl, draftCard,
                    Translator.get(Keys.TranslatorBeforeSendAuto), null,
                    () -> draft.auto,
                    val -> {
                        draft.auto = val;
                        if (val && !TranslatorConfig.getState().translateBeforeSend) {
                            State nextSt = TranslatorConfig.getMutableCopy();
                            nextSt.translateBeforeSend = true;
                            TranslatorConfig.saveState(nextSt);
                        }
                        persistDraft.run();
                    },
                    null, true);

            draftCard.addView(UiSheetComponents.createDivider(activity, p));
            UiWrapFlowLayout outLangGroup = new UiWrapFlowLayout(activity, 7f, 7f, rtl);
            List<TextView> outQuickChips = new ArrayList<>(QUICK_LANG_CODES.length);
            for (String code : QUICK_LANG_CODES) {
                TextView ch = UiSheetComponents.createSelectChip(
                        activity, p, mediumTf, TranslatorConfig.getTargetLangLabel(code, code), false);
                ch.setOnClickListener(v -> {
                    draft.lang = code;
                    persistDraft.run();
                });
                outQuickChips.add(ch);
                outLangGroup.addView(ch);
            }
            TextView outMoreChip = UiSheetComponents.createSelectChip(activity, p, mediumTf, "", false);
            outMoreChip.setOnClickListener(v -> AiLanguagePickerPage.push(
                    activity, sheet, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorBeforeSendLang),
                    ChatTranslatePrefs.resolveOutgoingLang(account, dialogId, TranslatorConfig.getState()),
                    null,
                    picked -> {
                        if (picked != null && !picked.isEmpty()) {
                            draft.lang = picked;
                            persistDraft.run();
                        }
                    }));
            outLangGroup.addView(outMoreChip);

            LinearLayout.LayoutParams olp = UiSheetComponents.matchWrap();
            olp.setMargins(padH, AndroidHelpers.dp(activity, 10), padH, AndroidHelpers.dp(activity, 14));
            draftCard.addView(outLangGroup, olp);
            sheet.content.addView(draftCard, UiSheetComponents.topMarginLp(activity, 10));

            // Bottom quick action bar: Reset this chat / Promote to all chats
            LinearLayout footerRow = new LinearLayout(activity);
            footerRow.setOrientation(LinearLayout.HORIZONTAL);
            footerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

            TextView resetBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.TranslatorChatResetDefault),
                    UiSheetComponents.BUTTON_SECONDARY);
            resetBtn.setOnClickListener(v -> {
                draft.auto = false;
                draft.lang = "";
                draft.inLang = "";
                draft.provider = "";
                draft.setAiModelRef(null);
                autoSw.setChecked(false, true);
                persistDraft.run();
                sheet.showToast(Translator.get(Keys.TranslatorChatResetToast), false);
            });

            TextView saveGlobalBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.TranslatorChatSaveDefault),
                    UiSheetComponents.BUTTON_ACCENT_SOFT);
            saveGlobalBtn.setOnClickListener(v -> {
                State nextGlobal = TranslatorConfig.getMutableCopy();
                if (!draft.provider.isEmpty()) {
                    nextGlobal.provider = draft.provider;
                }
                if (!draft.inLang.isEmpty()) {
                    nextGlobal.targetLangOverride = draft.inLang;
                }
                TranslatorConfig.saveState(nextGlobal);
                AiModelRef ref = draft.getAiModelRef();
                if (ref != null) {
                    AiConfig.update(st -> st.taskRoutes.put(AiTaskSlot.FAST_TRANSLATE.id, ref));
                }
                draft.provider = "";
                draft.inLang = "";
                draft.setAiModelRef(null);
                persistDraft.run();
                sheet.showToast(Translator.get(Keys.TranslatorChatSavedDefaultToast), false);
            });

            LinearLayout.LayoutParams f1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            f1.rightMargin = AndroidHelpers.dp(activity, 8);
            LinearLayout.LayoutParams f2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                footerRow.addView(saveGlobalBtn, f1);
                footerRow.addView(resetBtn, f2);
            } else {
                footerRow.addView(resetBtn, f1);
                footerRow.addView(saveGlobalBtn, f2);
            }
            sheet.content.addView(footerRow, UiSheetComponents.topMarginLp(activity, 12));

            syncAllRef[0] = () -> {
                State globalSt = TranslatorConfig.getState();
                String globalProvShort = TranslatorConfig.getProviderShortName(globalSt.provider);
                for (int i = 0; i < provIds.length; i++) {
                    String pid = provIds[i];
                    String label = pid.isEmpty()
                            ? (Translator.get(Keys.AiInheritDefault) + " (" + globalProvShort + ")")
                            : TranslatorConfig.getProviderShortName(pid);
                    TextView ch = provChips.get(i);
                    ch.setText(label);
                    UiSheetComponents.styleSelectChip(activity, p, mediumTf, ch, pid.equals(draft.provider));
                }

                String effectiveProv = draft.provider.isEmpty() ? globalSt.provider : draft.provider;
                boolean showAiModel = TranslatorConfig.PROVIDER_OPENAI.equals(effectiveProv)
                        || globalSt.bubbleTranslateEnabled;
                aiModelWrap.setVisibility(showAiModel ? View.VISIBLE : View.GONE);
                AiModelRef ref = draft.getAiModelRef();
                AiResolvedModel explicit = ref != null ? AiConfig.getState().resolveRef(ref) : null;
                if (explicit != null && explicit.isReady()) {
                    aiModelVal.setText(explicit.getModelDisplayName());
                } else {
                    AiResolvedModel slotDef = AiConfig.resolveModel(AiTaskSlot.FAST_TRANSLATE);
                    aiModelVal.setText(slotDef != null && slotDef.isReady()
                            ? Translator.get(Keys.AiInheritDefault) + " (" + slotDef.getModelDisplayName() + ")"
                            : Translator.get(Keys.AiStatusUnconfigured));
                }

                String globalInLbl = TranslatorConfig.getTargetLangLabel(
                        globalSt.targetLangOverride, Translator.get(Keys.TranslatorTargetLangAuto));
                inDefaultChip.setText(Translator.get(Keys.AiInheritDefault) + " (" + globalInLbl + ")");
                boolean inMatchedQuick = draft.inLang.isEmpty();
                UiSheetComponents.styleSelectChip(activity, p, mediumTf, inDefaultChip, draft.inLang.isEmpty());
                for (int i = 0; i < QUICK_LANG_CODES.length; i++) {
                    boolean sel = QUICK_LANG_CODES[i].equalsIgnoreCase(draft.inLang);
                    if (sel) inMatchedQuick = true;
                    UiSheetComponents.styleSelectChip(activity, p, mediumTf, inQuickChips.get(i + 1), sel);
                }
                boolean inCustom = !inMatchedQuick && !draft.inLang.isEmpty();
                inMoreChip.setText(inCustom
                        ? (TranslatorConfig.getTargetLangLabel(draft.inLang, draft.inLang) + " \u25BE")
                        : (Translator.get(Keys.AiContextCustomCount) + " \u25BE"));
                UiSheetComponents.styleSelectChip(activity, p, mediumTf, inMoreChip, inCustom);

                String effOut = ChatTranslatePrefs.resolveOutgoingLang(account, dialogId, globalSt);
                draftRow.setText(Translator.get(Keys.CommonLabelParen,
                        Translator.get(draftActionKey), effOut.toUpperCase(Locale.US)));
                boolean outMatchedQuick = false;
                for (int i = 0; i < QUICK_LANG_CODES.length; i++) {
                    boolean sel = QUICK_LANG_CODES[i].equalsIgnoreCase(effOut);
                    if (sel) outMatchedQuick = true;
                    UiSheetComponents.styleSelectChip(activity, p, mediumTf, outQuickChips.get(i), sel);
                }
                outMoreChip.setText(!outMatchedQuick
                        ? (TranslatorConfig.getTargetLangLabel(effOut, effOut) + " \u25BE")
                        : (Translator.get(Keys.AiContextCustomCount) + " \u25BE"));
                UiSheetComponents.styleSelectChip(activity, p, mediumTf, outMoreChip, !outMatchedQuick);

                boolean hasAnyOverride = !draft.isEmpty();
                resetBtn.setEnabled(hasAnyOverride);
                resetBtn.setAlpha(hasAnyOverride ? 1f : 0.45f);
                boolean canPromote = draft.hasIncomingOrEngineOverride();
                saveGlobalBtn.setEnabled(canPromote);
                saveGlobalBtn.setAlpha(canPromote ? 1f : 0.45f);
            };
            syncAllRef[0].run();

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

    public static EditText findComposerEditText(long dialogId) {
        return findComposerEditText(UserConfig.getSelectedAccount(), dialogId);
    }

    public static EditText findComposerEditText(int account, long dialogId) {
        Object chatFrag = ActiveChatTracker.getChatFragment(account, dialogId);
        return findComposerEditTextForFragment(chatFrag);
    }

    /**
     * Inserts {@code text} into the live Telegram composer for {@code chatFrag} / {@code dialogId},
     * falling back to copying the text to clipboard with a confirmation toast when no composer is active.
     */
    public static void insertIntoComposer(Object chatFrag, long dialogId, String text) {
        if (text == null || text.isEmpty()) return;
        MainThread.post(() -> {
            try {
                EditText et = chatFrag != null ? findComposerEditTextForFragment(chatFrag) : null;
                if (et == null && dialogId != 0L) {
                    et = findComposerEditText(dialogId);
                }
                if (et == null) {
                    Object lastChat = ActiveChatTracker.getChatFragmentForDialog(dialogId);
                    if (lastChat != null) {
                        et = findComposerEditTextForFragment(lastChat);
                    }
                }
                if (et != null) {
                    setComposerTextClamped(et, text);
                    et.requestFocus();
                } else {
                    Context ctx = Utils.getCurrentActivity();
                    if (ctx != null) {
                        AndroidHelpers.copyToClipboard(ctx, "TeleVip Next AI", text);
                        AndroidHelpers.showToast(ctx, Translator.get(Keys.AiCopied));
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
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
    private static final Map<EditText, WeakReference<ViewGroup>> EDIT_TO_PARENT =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final class ComposerBinding {
        volatile int account;
        volatile long dialogId;
        volatile WeakReference<Object> chatFragRef;
        volatile boolean translating;
        final WeakReference<TextView> btnRef;
        final WeakReference<EditText> etRef;
        final WeakReference<ViewGroup> parentRef;
        final AtomicBoolean pendingSync = new AtomicBoolean(false);
        final int btnMinW;
        final int btnH;
        final int fallbackBottomMargin;
        final int maxRowHeightPx;
        final int textGapPx;
        final int idleGapPx;
        final Runnable syncLayout;
        volatile ViewTreeObserver.OnPreDrawListener preDrawListener;
        volatile boolean preDrawRegistered;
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
            this.btnRef = new WeakReference<>(btn);
            this.etRef = new WeakReference<>(et);
            this.parentRef = new WeakReference<>(parent);
            this.btnMinW = btnMinW;
            this.btnH = btnH;
            this.fallbackBottomMargin = fallbackBottomMargin;
            this.maxRowHeightPx = maxRowHeightPx;
            this.textGapPx = textGapPx;
            this.idleGapPx = idleGapPx;
            this.syncLayout = this::performSyncLayout;
        }

        TextView btn() {
            return btnRef.get();
        }

        EditText et() {
            return etRef.get();
        }

        ViewGroup parent() {
            return parentRef.get();
        }

        private int measureOrGetButtonWidth(TextView btn, boolean labelChanged) {
            if (!labelChanged) {
                int w = btn.getWidth();
                if (w > 0) return w;
            }
            btn.measure(
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(btnH, View.MeasureSpec.EXACTLY));
            return Math.max(btnMinW, btn.getMeasuredWidth());
        }

        private void applyBadgeVisuals(TextView btn, boolean undoAvail, String targetLang) {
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
            TextView btn = btn();
            EditText et = et();
            ViewGroup parent = parent();
            if (btn == null || et == null || parent == null) return;

            boolean allowed = TranslatorHooks.isFeatureEnabled()
                    && TranslatorConfig.getState().showComposeTranslateButton
                    && TranslatorHooks.preparePrivacySafeState(
                            account, dialogId, TranslatorConfig.getState()) != null;
            Editable editable = et.getText();
            String currentText = editable != null ? editable.toString() : "";
            boolean show = allowed && !currentText.trim().isEmpty();

            boolean undoAvail = false;
            boolean labelChanged = false;
            if (show && !translating) {
                DraftUndoEntry undoEntry = LAST_DRAFT_UNDO.get(dialogKey(account, dialogId));
                undoAvail = isUndoMatchingDraft(undoEntry, currentText);
                CharSequence beforeLabel = btn.getText();
                applyBadgeVisuals(btn, undoAvail, resolveEffectiveOutgoingLang(account, dialogId));
                CharSequence afterLabel = btn.getText();
                labelChanged = beforeLabel == null || !beforeLabel.equals(afterLabel);
            } else if (show) {
                applyBadgeVisuals(btn, false, resolveEffectiveOutgoingLang(account, dialogId));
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

                int liveBtnW = show ? measureOrGetButtonWidth(btn, labelChanged) : btnMinW;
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
            ViewGroup p = parent();
            if (p != null && pendingSync.compareAndSet(false, true)) {
                p.post(syncLayout);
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

        State rawSt = ChatTranslatePrefs.applyToState(
                account, dialogId, TranslatorConfig.getMutableCopy());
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
                    final String dKey = dialogKey(account, dialogId);
                    MainThread.post(() -> {
                        if (et == null || !et.isAttachedToWindow()) return;
                        WeakReference<ViewGroup> pRef = EDIT_TO_PARENT.get(et);
                        ViewGroup ownerParent = pRef != null ? pRef.get() : null;
                        ComposerBinding currentBinding = ownerParent != null ? COMPOSER_BINDINGS.get(ownerParent) : null;
                        if (currentBinding != null && (currentBinding.account != account || currentBinding.dialogId != dialogId)) {
                            return;
                        }
                        Editable curEd = et.getText();
                        String curDraft = curEd != null ? curEd.toString() : "";
                        if (!shouldApplyAsyncDraft(draft, curDraft, false)) {
                            return;
                        }
                        String updatedFull = partial
                                ? spliceTranslatedSelection(draft, range[0], range[1], translated)
                                : translated;
                        int caretPos = partial
                                ? range[0] + translated.length()
                                : updatedFull.length();
                        setComposerTextWithCaret(et, updatedFull, caretPos);
                        Editable appliedEd = et.getText();
                        String storedDraft = (appliedEd != null && !appliedEd.toString().isEmpty())
                                ? appliedEd.toString()
                                : updatedFull;
                        LAST_TRANSLATED_DRAFT.put(dKey, storedDraft);
                        LAST_DRAFT_UNDO.put(dKey, new DraftUndoEntry(draft, storedDraft, targetLang));
                        refreshComposerBadgeForDialog(account, dialogId);
                        String toastKey = partial
                                ? Keys.TranslatorBeforeSendSelectionToast
                                : Keys.TranslatorBeforeSendToast;
                        showShortToast(Translator.get(toastKey,
                                targetLang.toUpperCase(Locale.US)));
                    });
                }
            } catch (Throwable err) {
                Logger.e(err);
                showShortToast(err.getMessage() != null ? err.getMessage() : Translator.get(Keys.ComposeTranslateFailedToast));
            } finally {
                if (onFinishUi != null) {
                    MainThread.post(onFinishUi);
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
        if (existingBinding != null && existingBinding.btn() == btn && existingBinding.et() == et) {
            existingBinding.chatFragRef = new WeakReference<>(chatFrag);
            existingBinding.account = account;
            existingBinding.dialogId = dialogId;
            binding = existingBinding;
        } else {
            binding = new ComposerBinding(
                    chatFrag, account, dialogId, btn, et, parent,
                    btnMinW, btnH, fallbackBottomMargin, maxRowHeightPx, textGapPx, idleGapPx);
            if (existingBinding != null) {
                binding.preDrawListener = existingBinding.preDrawListener;
                binding.preDrawRegistered = existingBinding.preDrawRegistered;
            }
            COMPOSER_BINDINGS.put(parent, binding);
        }
        EDIT_TO_PARENT.put(et, new WeakReference<>(parent));

        binding.syncLayout.run();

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
                final ViewTreeObserver.OnPreDrawListener preDrawListener = () -> {
                    ViewGroup p = parentRef.get();
                    ComposerBinding b = p != null ? COMPOSER_BINDINGS.get(p) : null;
                    if (b == null) return true;
                    TextView bBtn = b.btn();
                    EditText bEt = b.et();
                    ViewGroup bParent = b.parent();
                    if (bBtn != null && bEt != null && bParent != null
                            && bBtn.getVisibility() == View.VISIBLE
                            && bBtn.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                        FrameLayout.LayoutParams btnLp = (FrameLayout.LayoutParams) bBtn.getLayoutParams();
                        int[] want = computeDesiredBtnMargins(
                                bParent, bEt, bBtn, b.btnH, b.fallbackBottomMargin, b.idleGapPx, b.maxRowHeightPx);
                        if (btnLp.getMarginEnd() != want[0] || btnLp.bottomMargin != want[1]) {
                            b.requestSync();
                        }
                    }
                    return true;
                };
                binding.preDrawListener = preDrawListener;
                if (parent.isAttachedToWindow()) {
                    ViewTreeObserver vto = parent.getViewTreeObserver();
                    if (vto != null && vto.isAlive()) {
                        vto.addOnPreDrawListener(preDrawListener);
                        binding.preDrawRegistered = true;
                    }
                }
                parent.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {
                        ComposerBinding b = COMPOSER_BINDINGS.get(v);
                        if (b == null || b.preDrawRegistered || b.preDrawListener == null) return;
                        ViewTreeObserver vto = v.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.addOnPreDrawListener(b.preDrawListener);
                            b.preDrawRegistered = true;
                        }
                    }

                    @Override
                    public void onViewDetachedFromWindow(View v) {
                        ComposerBinding b = COMPOSER_BINDINGS.get(v);
                        if (b == null || !b.preDrawRegistered || b.preDrawListener == null) return;
                        ViewTreeObserver vto = v.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.removeOnPreDrawListener(b.preDrawListener);
                        }
                        b.preDrawRegistered = false;
                    }
                });
            }
        }

        btn.setOnClickListener(v -> {
            int activeAcc = binding.account;
            long activeDid = binding.dialogId;
            String activeKey = dialogKey(activeAcc, activeDid);
            DraftUndoEntry undo = LAST_DRAFT_UNDO.get(activeKey);
            Editable curEditable = et.getText();
            String curText = curEditable != null ? curEditable.toString() : "";
            if (isUndoMatchingDraft(undo, curText)) {
                LAST_DRAFT_UNDO.remove(activeKey);
                LAST_TRANSLATED_DRAFT.remove(activeKey);
                REVIEWED_DRAFT_DIALOGS.remove(activeKey);
                setComposerTextClamped(et, undo.original);
                showShortToast(Translator.get(Keys.TranslatorBeforeSendRestored));
                binding.requestSync();
                return;
            }

            binding.translating = true;
            btn.setEnabled(false);
            btn.setText("\u2026");
            String targetLang = resolveEffectiveOutgoingLang(activeAcc, activeDid);
            boolean started = translateDraftInPlace(et, activeAcc, activeDid, targetLang, null, null, () -> {
                binding.translating = false;
                btn.setEnabled(true);
                binding.requestSync();
            });
            if (!started) {
                binding.translating = false;
                btn.setEnabled(true);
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
                    WeakReference<ViewGroup> pRef = edit != null ? EDIT_TO_PARENT.get(edit) : null;
                    ViewGroup ownerParent = pRef != null ? pRef.get() : null;
                    ComposerBinding b = ownerParent != null ? COMPOSER_BINDINGS.get(ownerParent) : null;
                    if (b != null) {
                        String key = dialogKey(b.account, b.dialogId);
                        DraftUndoEntry undo = LAST_DRAFT_UNDO.get(key);
                        String text = s != null ? s.toString() : "";
                        if (text.trim().isEmpty()) {
                            REVIEWED_DRAFT_DIALOGS.remove(key);
                            LAST_TRANSLATED_DRAFT.remove(key);
                        }
                        if (undo != null && !isUndoMatchingDraft(undo, text)) {
                            LAST_DRAFT_UNDO.remove(key);
                        }
                        b.requestSync();
                    }
                }
            });
        }
    }

    private static void refreshComposerBadgeForDialog(int account, long dialogId) {
        java.util.List<ComposerBinding> matches = new java.util.ArrayList<>(2);
        synchronized (COMPOSER_BINDINGS) {
            for (ComposerBinding b : COMPOSER_BINDINGS.values()) {
                if (b != null && b.account == account && b.dialogId == dialogId) {
                    matches.add(b);
                }
            }
        }
        for (ComposerBinding b : matches) {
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
        btn.setTypeface(AndroidHelpers.mediumTypeface());
        btn.setGravity(Gravity.CENTER);
        styleComposeBadgeButton(btn, Theme.isLight(), false);
        UiDesign.attachPressScale(btn);
        return btn;
    }

    public static EditText findComposerEditTextForFragment(Object chatFrag) {
        if (chatFrag == null) return null;
        try {
            Object enterView = MappedReflect.getObject(chatFrag, "ChatActivity", "chatActivityEnterView");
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
        MainThread.post(() -> {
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

}
