package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.ui.AiModelPickerPage;
import com.magiii.televipnext.features.ai.ui.AiSettingsSheet;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;
import com.magiii.televipnext.features.translator.TranslatorEngine;
import com.magiii.televipnext.features.translator.TranslatorEngine.TranslationResponse;
import com.magiii.televipnext.features.translator.TranslatorHooks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Configuration bottom sheet for TeleVip Next's Third-Party Translator Provider and Quick Bubble
 * Translate: provider picker (Google, Bing, Yandex, DeepL/DeepLX, AI Core), inline AI model
 * selection, dynamic credentials, shared vs native/compose options, and Live Test sandbox.
 */
public final class TranslatorSheet {

    private static final String SAMPLE_DEFAULT = "TeleVip Next is awesome!";
    private static final String SAMPLE_FOR_ENGLISH = "Bonjour, TeleVip Next fonctionne tr\u00E8s bien !";
    private static final int[] CONTEXT_WINDOW_VALUES = new int[]{0, 3, 5, 10};

    private static final UiOptionSpec OPT_ENABLE =
            UiOptionSpec.of("Enable", Keys.TranslatorEnable, Keys.TranslatorEnableDesc);
    private static final UiOptionSpec OPT_HIDE_TRANSLATE_BAR =
            UiOptionSpec.of("HideTranslateBar", Keys.TranslatorHideTranslateBar, Keys.TranslatorHideTranslateBarDesc);
    private static final UiOptionSpec OPT_BUBBLE_TRANSLATE =
            UiOptionSpec.of("BubbleTranslate", Keys.BubbleTranslate, Keys.BubbleTranslateDesc);
    private static final UiOptionSpec OPT_BUBBLE_TRANSLATE_SMART_FILTER =
            UiOptionSpec.of("BubbleTranslateSmartFilter", Keys.BubbleTranslateSmartFilter, Keys.BubbleTranslateSmartFilterDesc);
    private static final UiOptionSpec OPT_BUBBLE_TRANSLATE_OUTGOING =
            UiOptionSpec.of("BubbleTranslateOutgoing", Keys.BubbleTranslateOutgoing, Keys.BubbleTranslateOutgoingDesc);
    private static final UiOptionSpec OPT_BUBBLE_TRANSLATE_HOLD_MS =
            UiOptionSpec.of("BubbleTranslateHoldMs", Keys.BubbleTranslateHoldMs, Keys.BubbleTranslateHoldMsDesc);
    private static final UiOptionSpec OPT_DEEP_AI_MODEL =
            UiOptionSpec.of("DeepAiModel", Keys.AiSlotDeepTranslate, Keys.AiSlotDeepTranslateDesc);
    private static final UiOptionSpec OPT_PROVIDER =
            UiOptionSpec.of("Provider", Keys.TranslatorSectionProvider);
    private static final UiOptionSpec OPT_FAST_AI_MODEL =
            UiOptionSpec.of("FastAiModel", Keys.AiSlotTranslate, Keys.AiSlotTranslateDesc);
    private static final UiOptionSpec OPT_CONFIGURE_AI =
            UiOptionSpec.of("ConfigureAi", Keys.TranslatorConfigureAi);
    private static final UiOptionSpec OPT_AI_PROMPT =
            UiOptionSpec.of("AiPrompt", Keys.TranslatorOpenAIPromptLabel);
    private static final UiOptionSpec OPT_TARGET_LANG =
            UiOptionSpec.of("TargetLang", Keys.TranslatorTargetLang);
    private static final UiOptionSpec OPT_BILINGUAL_MODE =
            UiOptionSpec.of("BilingualMode", Keys.TranslatorBilingualMode, Keys.TranslatorBilingualModeDesc);
    private static final UiOptionSpec OPT_AUTO_FALLBACK =
            UiOptionSpec.of("AutoFallback", Keys.TranslatorAutoFallback, Keys.TranslatorAutoFallbackDesc);
    private static final UiOptionSpec OPT_CONTEXT_WINDOW =
            UiOptionSpec.of("ContextWindow", Keys.TranslatorContextWindow, Keys.TranslatorContextWindowDesc);
    private static final UiOptionSpec OPT_UNLOCK_CHAT =
            UiOptionSpec.of("UnlockChat", Keys.TranslatorUnlockChat, Keys.TranslatorUnlockChatDesc);
    private static final UiOptionSpec OPT_FORCE_GLOBAL =
            UiOptionSpec.of("ForceGlobal", Keys.TranslatorForceGlobal, Keys.TranslatorForceGlobalDesc);
    private static final UiOptionSpec OPT_ALWAYS_SHOW =
            UiOptionSpec.of("AlwaysShow", Keys.TranslatorAlwaysShow, Keys.TranslatorAlwaysShowDesc);
    private static final UiOptionSpec OPT_COMPOSE_BUTTON =
            UiOptionSpec.of("ComposeButton", Keys.TranslatorComposeButton, Keys.TranslatorComposeBtnDesc);
    private static final UiOptionSpec OPT_BEFORE_SEND =
            UiOptionSpec.of("BeforeSend", Keys.TranslatorBeforeSend, Keys.TranslatorBeforeSendDesc);
    private static final UiOptionSpec OPT_BEFORE_SEND_REVIEW =
            UiOptionSpec.of("BeforeSendReview", Keys.TranslatorBeforeSendReview, Keys.TranslatorBeforeSendReviewDesc);
    private static final UiOptionSpec OPT_LIVE_TEST =
            UiOptionSpec.of("LiveTest", Keys.TranslatorSectionTest);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
            Keys.Translator, UiSheetSpec.TAB_CHATS, Keys.MessagesSettings)
            .keywords("google bing yandex deepl deeplx openai chatgpt gemini deepseek translate compose outgoing banner hide bar bubble quick inline deep")
            .options(
                    OPT_ENABLE,
                    OPT_HIDE_TRANSLATE_BAR,
                    OPT_BUBBLE_TRANSLATE,
                    OPT_BUBBLE_TRANSLATE_SMART_FILTER,
                    OPT_BUBBLE_TRANSLATE_OUTGOING,
                    OPT_BUBBLE_TRANSLATE_HOLD_MS,
                    OPT_DEEP_AI_MODEL,
                    OPT_PROVIDER,
                    OPT_FAST_AI_MODEL,
                    OPT_CONFIGURE_AI,
                    OPT_AI_PROMPT,
                    OPT_TARGET_LANG,
                    OPT_BILINGUAL_MODE,
                    OPT_AUTO_FALLBACK,
                    OPT_CONTEXT_WINDOW,
                    OPT_UNLOCK_CHAT,
                    OPT_FORCE_GLOBAL,
                    OPT_ALWAYS_SHOW,
                    OPT_COMPOSE_BUTTON,
                    OPT_BEFORE_SEND,
                    OPT_BEFORE_SEND_REVIEW,
                    OPT_LIVE_TEST)
            .build();

    private static final ExecutorService TEST_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tv-translator-test");
        t.setDaemon(true);
        return t;
    });

    /**
     * Container that dims and blocks interaction/focus when gated OFF without blocking vertical
     * scrolling on the parent {@link android.widget.ScrollView}.
     */
    private static final class GatedCardLayout extends LinearLayout {
        private boolean interactionEnabled = true;

        GatedCardLayout(Context ctx) {
            super(ctx);
        }

        void setInteractionEnabled(boolean enabled) {
            this.interactionEnabled = enabled;
            setAlpha(enabled ? 1.0f : 0.48f);
            setDescendantFocusability(enabled
                    ? ViewGroup.FOCUS_AFTER_DESCENDANTS
                    : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            return !interactionEnabled || super.onInterceptTouchEvent(ev);
        }
    }

    private TranslatorSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            int errorColor = p.tokens.dangerRed;
            int successColor = p.tokens.successGreen;
            int warnColor = p.restartBadgeText;
            Handler mainHandler = new Handler(Looper.getMainLooper());
            AtomicBoolean dismissed = new AtomicBoolean(false);
            AtomicBoolean testing = new AtomicBoolean(false);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.Translator), 0.92f, 760)
                    .setFixedHeight(true);
            final UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            Runnable notifyChanged = () -> {
                if (onChanged != null) onChanged.run();
            };

            java.util.function.BiConsumer<String, Boolean> showToast = (msg, isErr) -> {
                if (!dismissed.get()) {
                    sheet.showToast(msg, Boolean.TRUE.equals(isErr));
                }
            };

            final State working = TranslatorConfig.getMutableCopy();
            final EditText[] deeplKeyEtRef = new EditText[1];
            final EditText[] deeplUrlEtRef = new EditText[1];
            final EditText[] openaiPromptEtRef = new EditText[1];
            final boolean[] langExpanded = new boolean[]{false};

            java.util.function.BooleanSupplier captureCredentialEdits = () -> {
                boolean changed = false;
                if (deeplKeyEtRef[0] != null) {
                    String v = deeplKeyEtRef[0].getText().toString().trim();
                    if (!v.equals(working.deeplApiKey)) { working.deeplApiKey = v; changed = true; }
                }
                if (deeplUrlEtRef[0] != null) {
                    String v = deeplUrlEtRef[0].getText().toString().trim();
                    if (!v.equals(working.deeplCustomUrl)) { working.deeplCustomUrl = v; changed = true; }
                }
                if (openaiPromptEtRef[0] != null) {
                    String v = openaiPromptEtRef[0].getText().toString().trim();
                    if (!v.equals(working.openaiPrompt)) { working.openaiPrompt = v; changed = true; }
                }
                return changed;
            };

            Runnable persistStateAsync = () -> {
                final State snap = working.copy();
                ModuleStorage.getStorage().post(() -> {
                    TranslatorConfig.saveState(snap);
                    MainThread.post(notifyChanged);
                });
            };

            Runnable persistBubbleStateAsync = () -> {
                final State snap = working.copy();
                ModuleStorage.getStorage().post(() -> {
                    TranslatorConfig.saveState(snap);
                    MainThread.post(() -> {
                        if (snap.bubbleTranslateEnabled || snap.hideTranslateBar) {
                            TranslatorHooks.init();
                        }
                        TranslatorHooks.refreshVisibleBubbleCells();
                        notifyChanged.run();
                    });
                });
            };

            Runnable flushCredentialEdits = () -> {
                if (captureCredentialEdits.getAsBoolean()) {
                    persistStateAsync.run();
                }
            };

            // 1. Master Toggle Card (global third-party translator + bar visibility)
            LinearLayout toggleCard = UiSheetComponents.createCard(activity, p);
            content.addView(toggleCard, UiSheetComponents.matchWrap());

            // 1b. Quick Bubble Translate Card (independent entry point; unlocks shared engine/options)
            LinearLayout bubbleCard = UiSheetComponents.createCard(activity, p);
            LinearLayout.LayoutParams bubbleLp = UiSheetComponents.matchWrap();
            bubbleLp.topMargin = AndroidHelpers.dp(activity, 12);
            content.addView(bubbleCard, bubbleLp);

            // 2. Provider Picker Card (active whenever Master OR Bubble Translate is ON)
            GatedCardLayout providerCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams cardGap = UiSheetComponents.matchWrap();
            cardGap.topMargin = AndroidHelpers.dp(activity, 12);
            content.addView(providerCard, cardGap);

            // 3. Dynamic Credentials Card (DeepL / AI Core only)
            GatedCardLayout credsCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams credsLp = UiSheetComponents.matchWrap();
            credsLp.topMargin = AndroidHelpers.dp(activity, 12);
            content.addView(credsCard, credsLp);

            // 4. Options Card (shared options gated by isEngineActive; native/compose gated by enabled)
            GatedCardLayout optionsCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams optLp = UiSheetComponents.matchWrap();
            optLp.topMargin = AndroidHelpers.dp(activity, 12);
            content.addView(optionsCard, optLp);

            // 5. Live Test Card (active whenever Master OR Bubble Translate is ON)
            GatedCardLayout testCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams testLp = UiSheetComponents.matchWrap();
            testLp.topMargin = AndroidHelpers.dp(activity, 12);
            content.addView(testCard, testLp);

            final GatedCardLayout[] nativeOptionsGroupRef = new GatedCardLayout[1];
            final GatedCardLayout[] unlockChatGroupRef = new GatedCardLayout[1];
            final LinearLayout[] ctxWindowWrapRef = new LinearLayout[1];
            final TextView[] bubbleDeepValRef = new TextView[1];
            final Runnable[] rebuildProviderAndCreds = new Runnable[1];

            Runnable syncContextualState = () -> {
                boolean engineActive = working.isEngineActive();
                boolean nativeActive = working.enabled;
                providerCard.setInteractionEnabled(engineActive);
                credsCard.setInteractionEnabled(engineActive);
                optionsCard.setInteractionEnabled(engineActive);
                testCard.setInteractionEnabled(engineActive);
                if (nativeOptionsGroupRef[0] != null) {
                    nativeOptionsGroupRef[0].setInteractionEnabled(nativeActive);
                }
                if (unlockChatGroupRef[0] != null) {
                    unlockChatGroupRef[0].setInteractionEnabled(nativeActive && !working.hideTranslateBar);
                }
                if (ctxWindowWrapRef[0] != null) {
                    boolean showCtx = TranslatorConfig.PROVIDER_OPENAI.equals(working.provider)
                            || working.bubbleTranslateEnabled;
                    ctxWindowWrapRef[0].setVisibility(showCtx ? View.VISIBLE : View.GONE);
                }
                if (bubbleDeepValRef[0] != null) {
                    bubbleDeepValRef[0].setText(formatSlotPillLabel(AiTaskSlot.DEEP_TRANSLATE));
                }
            };

            java.util.function.BiConsumer<AiTaskSlot, String> openSlotPicker = (slot, pickerTitle) -> {
                sheet.hideKeyboard();
                flushCredentialEdits.run();
                if (!AiConfig.isConfigured()) {
                    AiSettingsSheet.show(activity, p, () -> {
                        notifyChanged.run();
                        if (rebuildProviderAndCreds[0] != null) rebuildProviderAndCreds[0].run();
                        syncContextualState.run();
                    });
                    return;
                }
                AiModelRef currentRef = AiConfig.getState().taskRoutes.get(slot.id);
                AiModelPickerPage.push(
                        activity, sheet, p, mediumTf, rtl, pickerTitle,
                        currentRef,
                        Translator.get(Keys.AiInheritDefault),
                        false,
                        picked -> {
                            AiConfig.State nextAi = AiConfig.getMutableCopy();
                            if (picked == null || picked.isEmpty()) {
                                nextAi.taskRoutes.remove(slot.id);
                            } else {
                                nextAi.taskRoutes.put(slot.id, picked);
                            }
                            ModuleStorage.getStorage().post(() -> {
                                AiConfig.saveState(nextAi);
                                MainThread.post(() -> {
                                    notifyChanged.run();
                                    if (rebuildProviderAndCreds[0] != null) rebuildProviderAndCreds[0].run();
                                    syncContextualState.run();
                                });
                            });
                        });
            };

            // Build Live Test Card
            testCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorSectionTest),
                    Color.rgb(16, 185, 129), UiVectorIcons.ICON_MESSAGES));
            testCard.addView(UiSheetComponents.createDivider(activity, p));

            LinearLayout testBody = new LinearLayout(activity);
            testBody.setOrientation(LinearLayout.VERTICAL);
            testBody.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12),
                    AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 14));

            LinearLayout testInputRow = new LinearLayout(activity);
            testInputRow.setOrientation(LinearLayout.HORIZONTAL);
            testInputRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            testInputRow.setGravity(Gravity.CENTER_VERTICAL);

            EditText testEt = createInputField(activity, p, rtl,
                    Translator.get(Keys.TranslatorTestHint), false);
            testEt.setText(defaultSampleForTarget(resolveEffectiveTestTargetLang(working)));

            TextView testBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorTestBtn), UiSheetComponents.BUTTON_PRIMARY);
            LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (rtl) {
                btnLp.rightMargin = AndroidHelpers.dp(activity, 8);
                testInputRow.addView(testBtn, btnLp);
                testInputRow.addView(testEt, etLp);
            } else {
                etLp.rightMargin = AndroidHelpers.dp(activity, 8);
                testInputRow.addView(testEt, etLp);
                testInputRow.addView(testBtn, btnLp);
            }
            testBody.addView(testInputRow, UiSheetComponents.matchWrap());

            TextView testResultTv = new TextView(activity);
            testResultTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            testResultTv.setLineSpacing(AndroidHelpers.dp(activity, 2), 1f);
            testResultTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            testResultTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            testResultTv.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10),
                    AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10));
            testResultTv.setBackground(UiDesign.createInsetSurfaceDrawable(p, AndroidHelpers.dp(activity, 12)));
            testResultTv.setVisibility(View.GONE);
            LinearLayout.LayoutParams resLp = UiSheetComponents.matchWrap();
            resLp.topMargin = AndroidHelpers.dp(activity, 10);
            testBody.addView(testResultTv, resLp);
            testCard.addView(testBody, UiSheetComponents.matchWrap());

            testBtn.setOnClickListener(v -> {
                if (testing.get()) return;
                sheet.hideKeyboard();
                flushCredentialEdits.run();
                final State snap = working.copy();
                final String reqLang = resolveEffectiveTestTargetLang(snap);
                String sample = testEt.getText().toString().trim();
                if (sample.isEmpty()) {
                    sample = defaultSampleForTarget(reqLang);
                    testEt.setText(sample);
                }
                final String query = sample;

                testing.set(true);
                testBtn.setAlpha(0.6f);
                testResultTv.setVisibility(View.VISIBLE);
                testResultTv.setTextColor(p.textSecondary);
                testResultTv.setText(Translator.get(Keys.TranslatorTesting));

                TEST_EXECUTOR.execute(() -> {
                    try {
                        TranslationResponse resp = TranslatorEngine.translateSingle(snap, query, reqLang);
                        String translated = resp.texts.isEmpty() ? "" : resp.texts.get(0);
                        String meta = TranslatorConfig.getProviderDisplayName(resp.usedProvider)
                                + " \u00B7 " + resp.latencyMs + " ms";
                        mainHandler.post(() -> {
                            testing.set(false);
                            testBtn.setAlpha(1f);
                            if (dismissed.get()) return;
                            if (resp.usedFallback) {
                                String primaryErr = resp.primaryError != null && !resp.primaryError.isEmpty()
                                        ? resp.primaryError
                                        : TranslatorConfig.getProviderDisplayName(snap.provider);
                                testResultTv.setTextColor(warnColor);
                                testResultTv.setText(translated + "\n(" + meta + " \u00B7 Fallback: " + primaryErr + ")");
                            } else {
                                testResultTv.setTextColor(successColor);
                                testResultTv.setText(translated + "\n(" + meta + ")");
                            }
                        });
                    } catch (Throwable err) {
                        String msg = err.getMessage() != null ? err.getMessage() : err.getClass().getSimpleName();
                        mainHandler.post(() -> {
                            testing.set(false);
                            testBtn.setAlpha(1f);
                            if (dismissed.get()) return;
                            testResultTv.setTextColor(errorColor);
                            testResultTv.setText(Translator.get(Keys.TranslatorTestError, msg));
                        });
                    }
                });
            });
            ui.bind(testCard, OPT_LIVE_TEST);

            // Build Master Toggle Card once
            ui.toggle(
                    toggleCard, OPT_ENABLE,
                    () -> working.enabled,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.enabled = next;
                        syncContextualState.run();
                    },
                    persistStateAsync,
                    false);
            ui.toggle(
                    toggleCard, OPT_HIDE_TRANSLATE_BAR,
                    () -> working.hideTranslateBar,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.hideTranslateBar = next;
                        syncContextualState.run();
                    },
                    persistBubbleStateAsync,
                    true);

            // Build Quick Bubble Translate Card (always active; sub-options dim when OFF)
            ui.sectionHeader(bubbleCard, Keys.BubbleTranslateSectionTitle,
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_LANGUAGE);

            GatedCardLayout bubbleSubCard = new GatedCardLayout(activity);
            bubbleSubCard.setOrientation(LinearLayout.VERTICAL);

            final UiSheetComponents.SliderRow[] holdRowHolder = new UiSheetComponents.SliderRow[1];
            Runnable syncBubbleSubState = () -> {
                boolean active = working.bubbleTranslateEnabled;
                bubbleSubCard.setInteractionEnabled(active);
                if (holdRowHolder[0] != null) {
                    holdRowHolder[0].setInteractive(active);
                }
                syncContextualState.run();
            };

            ui.toggle(
                    bubbleCard, OPT_BUBBLE_TRANSLATE,
                    () -> working.bubbleTranslateEnabled,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.bubbleTranslateEnabled = next;
                        syncBubbleSubState.run();
                    },
                    persistBubbleStateAsync,
                    true);

            ui.toggle(
                    bubbleSubCard, OPT_BUBBLE_TRANSLATE_SMART_FILTER,
                    () -> working.bubbleTranslateSmartLangFilter,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.bubbleTranslateSmartLangFilter = next;
                    },
                    persistBubbleStateAsync,
                    true);

            ui.toggle(
                    bubbleSubCard, OPT_BUBBLE_TRANSLATE_OUTGOING,
                    () -> working.bubbleTranslateOutgoing,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.bubbleTranslateOutgoing = next;
                    },
                    persistBubbleStateAsync,
                    true);

            holdRowHolder[0] = ui.slider(
                    bubbleSubCard, OPT_BUBBLE_TRANSLATE_HOLD_MS,
                    300, 1000, 50, working.bubbleTranslateHoldMs,
                    v -> v + " ms",
                    (val, fromUser, finished) -> {
                        if (finished) {
                            captureCredentialEdits.getAsBoolean();
                            working.bubbleTranslateHoldMs = val;
                            persistBubbleStateAsync.run();
                        }
                    },
                    true);

            bubbleDeepValRef[0] = ui.value(
                    bubbleSubCard, OPT_DEEP_AI_MODEL,
                    formatSlotPillLabel(AiTaskSlot.DEEP_TRANSLATE),
                    () -> openSlotPicker.accept(
                            AiTaskSlot.DEEP_TRANSLATE,
                            Translator.get(Keys.AiSlotDeepTranslate)),
                    true);

            bubbleCard.addView(bubbleSubCard, UiSheetComponents.matchWrap());

            // Dynamic Provider & Credentials Rebuild Controller (flushes edits before rebuilding)
            rebuildProviderAndCreds[0] = () -> {
                State st = working;

                // 2. Provider Picker
                providerCard.removeAllViews();
                providerCard.addView(UiSheetComponents.createSectionHeaderRow(
                        activity, p, mediumTf, Translator.get(Keys.TranslatorSectionProvider),
                        Color.rgb(59, 130, 246), UiVectorIcons.ICON_LANGUAGE));
                for (String prov : TranslatorConfig.ALL_PROVIDERS) {
                    providerCard.addView(UiSheetComponents.createDivider(activity, p));
                    boolean selected = prov.equals(st.provider);
                    providerCard.addView(buildProviderRow(
                            activity, p, mediumTf, rtl,
                            TranslatorConfig.getProviderDisplayName(prov),
                            providerDescription(prov),
                            selected,
                            () -> {
                                captureCredentialEdits.getAsBoolean();
                                working.provider = prov;
                                persistStateAsync.run();
                                rebuildProviderAndCreds[0].run();
                            }));
                }
                ui.bind(providerCard, OPT_PROVIDER);

                // 3. Dynamic Credentials Card
                credsCard.removeAllViews();
                deeplKeyEtRef[0] = null;
                deeplUrlEtRef[0] = null;
                openaiPromptEtRef[0] = null;

                if (TranslatorConfig.PROVIDER_DEEPL.equals(st.provider)) {
                    credsCard.setVisibility(View.VISIBLE);
                    credsCard.addView(UiSheetComponents.createSectionHeaderRow(
                            activity, p, mediumTf, Translator.get(Keys.TranslatorSectionCredentials),
                            Color.rgb(245, 158, 11), UiVectorIcons.ICON_CODE));
                    credsCard.addView(UiSheetComponents.createDivider(activity, p));

                    LinearLayout body = new LinearLayout(activity);
                    body.setOrientation(LinearLayout.VERTICAL);
                    body.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12),
                            AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 14));

                    body.addView(makeFieldLabel(activity, p, mediumTf, rtl, Translator.get(Keys.TranslatorApiKeyLabel)));
                    EditText keyEt = createInputField(activity, p, rtl,
                            Translator.get(Keys.TranslatorDeepLKeyHint), true);
                    keyEt.setText(st.deeplApiKey);
                    deeplKeyEtRef[0] = keyEt;
                    body.addView(keyEt, fieldMarginLp(activity, 6));

                    body.addView(makeFieldLabel(activity, p, mediumTf, rtl, Translator.get(Keys.TranslatorDeepLUrlLabel)),
                            fieldMarginLp(activity, 12));
                    EditText urlEt = createInputField(activity, p, rtl,
                            Translator.get(Keys.TranslatorDeepLUrlHint), false);
                    urlEt.setText(st.deeplCustomUrl);
                    deeplUrlEtRef[0] = urlEt;
                    body.addView(urlEt, fieldMarginLp(activity, 6));

                    TextView saveBtn = UiSheetComponents.createActionButton(
                            activity, p, mediumTf, Translator.get(Keys.TranslatorSaveConfig), UiSheetComponents.BUTTON_PRIMARY);
                    saveBtn.setOnClickListener(v -> {
                        sheet.hideKeyboard();
                        flushCredentialEdits.run();
                        showToast.accept(Translator.get(Keys.TranslatorConfigSaved), false);
                    });
                    LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    sLp.topMargin = AndroidHelpers.dp(activity, 12);
                    body.addView(saveBtn, sLp);

                    credsCard.addView(body, UiSheetComponents.matchWrap());
                } else if (TranslatorConfig.PROVIDER_OPENAI.equals(st.provider)) {
                    credsCard.setVisibility(View.VISIBLE);
                    credsCard.addView(UiSheetComponents.createSectionHeaderRow(
                            activity, p, mediumTf, Translator.get(Keys.TranslatorAiCoreTitle),
                            Color.rgb(124, 77, 255), UiVectorIcons.ICON_SPARKLES));

                    AiResolvedModel activeModel = AiConfig.resolveModel(AiTaskSlot.FAST_TRANSLATE);
                    boolean aiReady = activeModel != null && activeModel.isReady();
                    TextView fastVal = ui.value(
                            credsCard, OPT_FAST_AI_MODEL,
                            formatSlotPillLabel(AiTaskSlot.FAST_TRANSLATE),
                            () -> openSlotPicker.accept(
                                    AiTaskSlot.FAST_TRANSLATE,
                                    Translator.get(Keys.AiSlotTranslate)),
                            true);
                    if (!aiReady) {
                        fastVal.setTextColor(errorColor);
                    }

                    credsCard.addView(UiSheetComponents.createDivider(activity, p));
                    LinearLayout body = new LinearLayout(activity);
                    body.setOrientation(LinearLayout.VERTICAL);
                    body.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12),
                            AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 14));

                    LinearLayout promptSection = new LinearLayout(activity);
                    promptSection.setOrientation(LinearLayout.VERTICAL);
                    promptSection.addView(makeFieldLabel(activity, p, mediumTf, rtl, Translator.get(Keys.TranslatorOpenAIPromptLabel)));
                    EditText promptEt = createInputField(activity, p, rtl,
                            Translator.get(Keys.TranslatorPromptHint), false);
                    promptEt.setSingleLine(false);
                    promptEt.setEllipsize(null);
                    promptEt.setInputType(InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                    promptEt.setMinLines(2);
                    promptEt.setMaxLines(3);
                    promptEt.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
                    promptEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    promptEt.setText(st.openaiPrompt);
                    openaiPromptEtRef[0] = promptEt;
                    promptSection.addView(promptEt, fieldMarginLp(activity, 6));
                    body.addView(promptSection, UiSheetComponents.matchWrap());
                    ui.bind(promptSection, OPT_AI_PROMPT);

                    LinearLayout btnRow = new LinearLayout(activity);
                    btnRow.setOrientation(LinearLayout.HORIZONTAL);
                    btnRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

                    TextView openAiBtn = UiSheetComponents.createActionButton(
                            activity, p, mediumTf, Translator.get(Keys.TranslatorConfigureAi),
                            aiReady ? UiSheetComponents.BUTTON_SECONDARY : UiSheetComponents.BUTTON_PRIMARY);
                    openAiBtn.setOnClickListener(v -> {
                        sheet.hideKeyboard();
                        flushCredentialEdits.run();
                        AiSettingsSheet.show(activity, p, () -> {
                            notifyChanged.run();
                            rebuildProviderAndCreds[0].run();
                        });
                    });
                    ui.bind(openAiBtn, OPT_CONFIGURE_AI);

                    TextView saveBtn = UiSheetComponents.createActionButton(
                            activity, p, mediumTf, Translator.get(Keys.TranslatorSaveConfig),
                            aiReady ? UiSheetComponents.BUTTON_PRIMARY : UiSheetComponents.BUTTON_SECONDARY);
                    saveBtn.setOnClickListener(v -> {
                        sheet.hideKeyboard();
                        flushCredentialEdits.run();
                        showToast.accept(Translator.get(Keys.TranslatorConfigSaved), false);
                    });

                    LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    leftLp.rightMargin = AndroidHelpers.dp(activity, 8);
                    if (rtl) {
                        btnRow.addView(saveBtn, leftLp);
                        btnRow.addView(openAiBtn, rightLp);
                    } else {
                        btnRow.addView(openAiBtn, leftLp);
                        btnRow.addView(saveBtn, rightLp);
                    }
                    body.addView(btnRow, fieldMarginLp(activity, 12));

                    credsCard.addView(body, UiSheetComponents.matchWrap());
                } else {
                    credsCard.setVisibility(View.GONE);
                }

                syncContextualState.run();
            };

            // 4. Build Options Card once (shared engine options at top, native/compose options gated below)
            ui.sectionHeader(optionsCard, Keys.TranslatorSectionOptions,
                    Color.rgb(139, 92, 246), UiVectorIcons.ICON_SPARKLES);

            // 4a. Shared options (apply to BOTH global translation AND Quick Bubble Translate)
            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            LinearLayout langRow = new LinearLayout(activity);
            langRow.setOrientation(LinearLayout.HORIZONTAL);
            langRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            langRow.setGravity(Gravity.CENTER_VERTICAL);
            langRow.setMinimumHeight(AndroidHelpers.dp(activity, 52));
            langRow.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10),
                    AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
            langRow.setBackground(UiDesign.createRowRipple(p.ripple));

            TextView langTitle = new TextView(activity);
            langTitle.setText(Translator.get(Keys.TranslatorTargetLang));
            langTitle.setTextColor(p.textPrimary);
            langTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            langTitle.setTypeface(mediumTf);
            langTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            langTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

            final String autoText = Translator.get(Keys.TranslatorTargetLangAuto);
            final String[] selectedLangCode = new String[]{working.targetLangOverride};
            TextView langPill = makeSmallChip(activity, p, mediumTf,
                    TranslatorConfig.getTargetLangLabel(selectedLangCode[0], autoText) + " \u25BE", true);

            LinearLayout.LayoutParams ltLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                langRow.addView(langPill);
                ltLp.leftMargin = AndroidHelpers.dp(activity, 10);
                langRow.addView(langTitle, ltLp);
            } else {
                ltLp.rightMargin = AndroidHelpers.dp(activity, 10);
                langRow.addView(langTitle, ltLp);
                langRow.addView(langPill);
            }
            optionsCard.addView(langRow, UiSheetComponents.matchWrap());

            UiWrapFlowLayout langGrid = new UiWrapFlowLayout(activity, 7f, 7f, rtl);
            langGrid.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 4),
                    AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 14));
            langGrid.setVisibility(View.GONE);

            Runnable syncLangPill = () -> {
                String lbl = TranslatorConfig.getTargetLangLabel(selectedLangCode[0], autoText);
                langPill.setText(lbl + (langExpanded[0] ? " \u25B4" : " \u25BE"));
            };

            List<TextView> langChipViews = new ArrayList<>();
            for (String[] opt : TranslatorConfig.TARGET_LANG_OPTIONS) {
                String code = opt[0];
                String display = code.isEmpty() ? autoText : opt[1];
                boolean active = code.equalsIgnoreCase(selectedLangCode[0]);
                TextView chip = makeSmallChip(activity, p, mediumTf, display, active);
                langChipViews.add(chip);
                chip.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    captureCredentialEdits.getAsBoolean();
                    selectedLangCode[0] = code;
                    working.targetLangOverride = code;
                    String curSample = testEt.getText().toString().trim();
                    if (curSample.isEmpty() || SAMPLE_DEFAULT.equals(curSample) || SAMPLE_FOR_ENGLISH.equals(curSample)) {
                        testEt.setText(defaultSampleForTarget(resolveEffectiveTestTargetLang(working)));
                    }
                    persistStateAsync.run();
                    for (int k = 0; k < TranslatorConfig.TARGET_LANG_OPTIONS.length; k++) {
                        String optCode = TranslatorConfig.TARGET_LANG_OPTIONS[k][0];
                        styleSmallChip(activity, p, langChipViews.get(k), optCode.equalsIgnoreCase(code));
                    }
                    langExpanded[0] = false;
                    langGrid.setVisibility(View.GONE);
                    syncLangPill.run();
                });
                langGrid.addView(chip);
            }
            optionsCard.addView(langGrid, UiSheetComponents.matchWrap());

            View.OnClickListener toggleLangGrid = v -> {
                flushCredentialEdits.run();
                langExpanded[0] = !langExpanded[0];
                langGrid.setVisibility(langExpanded[0] ? View.VISIBLE : View.GONE);
                syncLangPill.run();
            };
            langRow.setOnClickListener(toggleLangGrid);
            langPill.setOnClickListener(toggleLangGrid);
            ui.bind(langRow, OPT_TARGET_LANG);

            ui.toggle(
                    optionsCard, OPT_BILINGUAL_MODE,
                    () -> working.bilingualMode,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.bilingualMode = next;
                    },
                    persistStateAsync,
                    true);

            ui.toggle(
                    optionsCard, OPT_AUTO_FALLBACK,
                    () -> working.autoFallback,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.autoFallback = next;
                    },
                    persistStateAsync,
                    true);

            // AI Conversation Context Window (visible whenever AI Core OR Quick Bubble Translate is active)
            LinearLayout ctxWindowWrap = new LinearLayout(activity);
            ctxWindowWrap.setOrientation(LinearLayout.VERTICAL);
            String[] ctxLabels = new String[]{
                    Translator.get(Keys.CopyAttrOff), "3", "5", "10"
            };
            ui.chips(
                    ctxWindowWrap, OPT_CONTEXT_WINDOW, ctxLabels,
                    () -> contextWindowIndex(working.contextWindow),
                    idx -> {
                        captureCredentialEdits.getAsBoolean();
                        working.contextWindow = CONTEXT_WINDOW_VALUES[Math.max(0, Math.min(idx, CONTEXT_WINDOW_VALUES.length - 1))];
                        persistStateAsync.run();
                    },
                    true);
            optionsCard.addView(ctxWindowWrap, UiSheetComponents.matchWrap());
            ctxWindowWrapRef[0] = ctxWindowWrap;

            // 4b. Native Telegram & Compose options (gated by working.enabled)
            GatedCardLayout nativeOptionsGroup = new GatedCardLayout(activity);
            nativeOptionsGroup.setOrientation(LinearLayout.VERTICAL);
            nativeOptionsGroupRef[0] = nativeOptionsGroup;

            GatedCardLayout unlockChatGroup = new GatedCardLayout(activity);
            unlockChatGroup.setOrientation(LinearLayout.VERTICAL);
            unlockChatGroupRef[0] = unlockChatGroup;
            ui.toggle(
                    unlockChatGroup, OPT_UNLOCK_CHAT,
                    () -> working.unlockChatTranslate,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.unlockChatTranslate = next;
                    },
                    persistStateAsync,
                    true);
            nativeOptionsGroup.addView(unlockChatGroup, UiSheetComponents.matchWrap());

            ui.toggle(
                    nativeOptionsGroup, OPT_FORCE_GLOBAL,
                    () -> working.forceGlobalTranslate,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.forceGlobalTranslate = next;
                    },
                    persistStateAsync,
                    true);

            ui.toggle(
                    nativeOptionsGroup, OPT_ALWAYS_SHOW,
                    () -> working.alwaysShowTranslate,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.alwaysShowTranslate = next;
                    },
                    persistStateAsync,
                    true);

            // Compose translation controls grouped together cleanly
            ui.toggle(
                    nativeOptionsGroup, OPT_COMPOSE_BUTTON,
                    () -> working.showComposeTranslateButton,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.showComposeTranslateButton = next;
                    },
                    persistStateAsync,
                    true);

            final LinearLayout reviewWrap = new LinearLayout(activity);
            reviewWrap.setOrientation(LinearLayout.VERTICAL);
            ui.toggle(
                    reviewWrap, OPT_BEFORE_SEND_REVIEW,
                    () -> working.translateBeforeSendReview,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.translateBeforeSendReview = next;
                    },
                    persistStateAsync,
                    true);
            reviewWrap.setVisibility(working.translateBeforeSend ? View.VISIBLE : View.GONE);

            ui.toggle(
                    nativeOptionsGroup, OPT_BEFORE_SEND,
                    () -> working.translateBeforeSend,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.translateBeforeSend = next;
                        reviewWrap.setVisibility(next ? View.VISIBLE : View.GONE);
                    },
                    persistStateAsync,
                    true);
            nativeOptionsGroup.addView(reviewWrap, UiSheetComponents.matchWrap());

            optionsCard.addView(nativeOptionsGroup, UiSheetComponents.matchWrap());

            syncBubbleSubState.run();
            rebuildProviderAndCreds[0].run();

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                flushCredentialEdits.run();
                mainHandler.removeCallbacksAndMessages(null);
            });
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String formatSlotPillLabel(AiTaskSlot slot) {
        AiConfig.State aiState = AiConfig.getState();
        AiModelRef explicit = aiState.taskRoutes.get(slot.id);
        AiResolvedModel assigned = aiState.resolveRef(explicit);
        if (assigned != null && assigned.isReady()) {
            return assigned.getModelDisplayName();
        }
        AiResolvedModel effective = aiState.resolveModel(slot);
        if (effective != null && effective.isReady()) {
            return Translator.get(Keys.AiInheritDefault) + " (" + effective.getModelDisplayName() + ")";
        }
        return Translator.get(Keys.AiStatusUnconfigured);
    }

    private static String resolveEffectiveTestTargetLang(State state) {
        if (state != null && state.targetLangOverride != null && !state.targetLangOverride.trim().isEmpty()) {
            return state.targetLangOverride.trim();
        }
        String fallbackLang = Locale.getDefault().getLanguage();
        return (fallbackLang == null || fallbackLang.isEmpty()) ? "en" : fallbackLang;
    }

    private static String defaultSampleForTarget(String targetLang) {
        if (targetLang != null) {
            String lower = targetLang.trim().toLowerCase(Locale.US);
            if ("en".equals(lower) || lower.startsWith("en-") || lower.startsWith("en_")) {
                return SAMPLE_FOR_ENGLISH;
            }
        }
        return SAMPLE_DEFAULT;
    }

    private static int contextWindowIndex(int count) {
        for (int i = 0; i < CONTEXT_WINDOW_VALUES.length; i++) {
            if (CONTEXT_WINDOW_VALUES[i] == count) return i;
        }
        return count <= 0 ? 0 : (count <= 3 ? 1 : (count <= 5 ? 2 : 3));
    }

    private static String providerDescription(String provider) {
        switch (TranslatorConfig.normalizeProvider(provider)) {
            case TranslatorConfig.PROVIDER_BING:
                return Translator.get(Keys.TranslatorBingDesc);
            case TranslatorConfig.PROVIDER_YANDEX:
                return Translator.get(Keys.TranslatorYandexDesc);
            case TranslatorConfig.PROVIDER_DEEPL:
                return Translator.get(Keys.TranslatorDeepLDesc);
            case TranslatorConfig.PROVIDER_OPENAI:
                return Translator.get(Keys.TranslatorOpenAIDesc);
            case TranslatorConfig.PROVIDER_GOOGLE:
            default:
                return Translator.get(Keys.TranslatorGoogleDesc);
        }
    }

    private static GatedCardLayout createGatedCard(Activity activity, UiDesign.Palette p) {
        GatedCardLayout card = new GatedCardLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, AndroidHelpers.dp(activity, p.cardRadiusDp)));
        card.setClipToOutline(true);
        return card;
    }

    private static View buildProviderRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            String subtitle,
            boolean selected,
            Runnable onSelect) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 56));
        row.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onSelect.run();
        });

        View radio = new View(activity);
        GradientDrawable rBg = new GradientDrawable();
        rBg.setShape(GradientDrawable.OVAL);
        if (selected) {
            rBg.setColor(p.accentBlue);
            rBg.setStroke(AndroidHelpers.dp(activity, 4), p.accentSoft);
        } else {
            rBg.setColor(Color.TRANSPARENT);
            rBg.setStroke(Math.max(2, AndroidHelpers.dp(activity, 1.8f)), p.textMuted);
        }
        radio.setBackground(rBg);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                AndroidHelpers.dp(activity, 20), AndroidHelpers.dp(activity, 20));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView tTv = new TextView(activity);
        tTv.setText(title);
        tTv.setTextColor(selected ? p.tokens.accentText : p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tTv.setTypeface(mediumTf);
        tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(tTv, UiSheetComponents.matchWrap());

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sTv = new TextView(activity);
            sTv.setText(subtitle);
            sTv.setTextColor(p.textSecondary);
            sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
            sLp.topMargin = AndroidHelpers.dp(activity, 2);
            textCol.addView(sTv, sLp);
        }

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            tLp.rightMargin = AndroidHelpers.dp(activity, 12);
            row.addView(textCol, tLp);
            row.addView(radio, rLp);
        } else {
            rLp.rightMargin = AndroidHelpers.dp(activity, 12);
            row.addView(radio, rLp);
            row.addView(textCol, tLp);
        }
        return row;
    }

    private static TextView makeFieldLabel(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl, String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(mediumTf);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return tv;
    }

    private static EditText createInputField(
            Activity activity, UiDesign.Palette p, boolean rtl, String hint, boolean isSecret) {
        EditText et = UiSheetComponents.createInput(activity, p, rtl, hint);
        et.setEllipsize(TextUtils.TruncateAt.END);
        et.setInputType(isSecret
                ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        et.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        return et;
    }

    private static TextView makeSmallChip(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, String text, boolean active) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(mediumTf);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMinimumHeight(AndroidHelpers.dp(activity, 40));
        tv.setMinimumWidth(AndroidHelpers.dp(activity, 40));
        tv.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8),
                AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8));
        styleSmallChip(activity, p, tv, active);
        tv.setForeground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 10)));
        UiDesign.attachPressScale(tv);
        return tv;
    }

    private static void styleSmallChip(Activity activity, UiDesign.Palette p, TextView tv, boolean active) {
        float r = AndroidHelpers.dp(activity, 10);
        if (active) {
            tv.setTextColor(p.tokens.accentText);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(r);
            bg.setColor(p.accentSoft);
            bg.setStroke(Math.max(1, AndroidHelpers.dp(activity, 1f)), p.accentBlue);
            tv.setBackground(bg);
        } else {
            tv.setTextColor(p.textSecondary);
            tv.setBackground(UiDesign.createPillDrawable(p, r));
        }
    }

    private static LinearLayout.LayoutParams fieldMarginLp(Activity activity, float topDp) {
        LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
        lp.topMargin = AndroidHelpers.dp(activity, topDp);
        return lp;
    }
}
