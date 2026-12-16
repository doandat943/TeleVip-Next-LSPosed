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
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;
import com.magiii.televipnext.features.translator.TranslatorEngine;
import com.magiii.televipnext.features.translator.TranslatorEngine.TranslationResponse;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.core.utils.Utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.features.ai.ui.AiSettingsSheet;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Configuration bottom sheet for TeleVip Next's Third-Party Translator Provider:
 * provider picker (Google, Bing, Yandex, DeepL/DeepLX, OpenAI-compatible LLM),
 * dynamic API credentials card, whole-chat translation unlock, target language override,
 * and an inline Live Test sandbox.
 */
public final class TranslatorSheet {

    private static final UiOptionSpec OPT_ENABLE =
            UiOptionSpec.of("Enable", Keys.TranslatorEnable);
    private static final UiOptionSpec OPT_HIDE_TRANSLATE_BAR =
            UiOptionSpec.of("HideTranslateBar", Keys.TranslatorHideTranslateBar, Keys.TranslatorHideTranslateBarDesc);
    private static final UiOptionSpec OPT_BUBBLE_TRANSLATE =
            UiOptionSpec.of("BubbleTranslate", Keys.BubbleTranslate);
    private static final UiOptionSpec OPT_BUBBLE_TRANSLATE_SMART_FILTER =
            UiOptionSpec.of("BubbleTranslateSmartFilter", Keys.BubbleTranslateSmartFilter);
    private static final UiOptionSpec OPT_BUBBLE_TRANSLATE_OUTGOING =
            UiOptionSpec.of("BubbleTranslateOutgoing", Keys.BubbleTranslateOutgoing);
    private static final UiOptionSpec OPT_BUBBLE_TRANSLATE_HOLD_MS =
            UiOptionSpec.of("BubbleTranslateHoldMs", Keys.BubbleTranslateHoldMs);
    private static final UiOptionSpec OPT_PROVIDER =
            UiOptionSpec.of("Provider", Keys.TranslatorSectionProvider);
    private static final UiOptionSpec OPT_UNLOCK_CHAT =
            UiOptionSpec.of("UnlockChat", Keys.TranslatorUnlockChat);
    private static final UiOptionSpec OPT_AUTO_FALLBACK =
            UiOptionSpec.of("AutoFallback", Keys.TranslatorAutoFallback);
    private static final UiOptionSpec OPT_BILINGUAL_MODE =
            UiOptionSpec.of("BilingualMode", Keys.TranslatorBilingualMode, Keys.TranslatorBilingualModeDesc);
    private static final UiOptionSpec OPT_FORCE_GLOBAL =
            UiOptionSpec.of("ForceGlobal", Keys.TranslatorForceGlobal);
    private static final UiOptionSpec OPT_COMPOSE_BUTTON =
            UiOptionSpec.of("ComposeButton", Keys.TranslatorComposeButton);
    private static final UiOptionSpec OPT_ALWAYS_SHOW =
            UiOptionSpec.of("AlwaysShow", Keys.TranslatorAlwaysShow, Keys.TranslatorAlwaysShowDesc);
    private static final UiOptionSpec OPT_BEFORE_SEND =
            UiOptionSpec.of("BeforeSend", Keys.TranslatorBeforeSend, Keys.TranslatorBeforeSendDesc);
    private static final UiOptionSpec OPT_BEFORE_SEND_REVIEW =
            UiOptionSpec.of("BeforeSendReview", Keys.TranslatorBeforeSendReview, Keys.TranslatorBeforeSendReviewDesc);
    private static final UiOptionSpec OPT_TARGET_LANG =
            UiOptionSpec.of("TargetLang", Keys.TranslatorTargetLang);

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
                    OPT_PROVIDER,
                    OPT_UNLOCK_CHAT,
                    OPT_AUTO_FALLBACK,
                    OPT_BILINGUAL_MODE,
                    OPT_FORCE_GLOBAL,
                    OPT_COMPOSE_BUTTON,
                    OPT_ALWAYS_SHOW,
                    OPT_BEFORE_SEND,
                    OPT_BEFORE_SEND_REVIEW,
                    OPT_TARGET_LANG)
            .build();

    private static final ExecutorService TEST_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tv-translator-test");
        t.setDaemon(true);
        return t;
    });

    /**
     * Card container that dims and blocks interaction/focus when the master switch is OFF
     * without blocking vertical scrolling on the parent {@link android.widget.ScrollView}.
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

            // Single working snapshot mutated on MainThread and persisted asynchronously on ModuleStorage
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

            // 1. Master Toggle Card (built once so PillSwitchView animates smoothly)
            LinearLayout toggleCard = UiSheetComponents.createCard(activity, p);
            content.addView(toggleCard, UiSheetComponents.matchWrap());

            // 1b. Quick Bubble Translate Card (independent of global TranslatorProvider toggle)
            LinearLayout bubbleCard = UiSheetComponents.createCard(activity, p);
            LinearLayout.LayoutParams bubbleLp = UiSheetComponents.matchWrap();
            bubbleLp.topMargin = AndroidHelpers.dp(activity, 12);
            content.addView(bubbleCard, bubbleLp);

            // 2. Provider Picker Card
            GatedCardLayout providerCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams cardGap = UiSheetComponents.matchWrap();
            cardGap.topMargin = AndroidHelpers.dp(activity, 12);
            content.addView(providerCard, cardGap);

            // 3. Dynamic Credentials Card (DeepL / OpenAI only)
            GatedCardLayout credsCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams credsLp = UiSheetComponents.matchWrap();
            credsLp.topMargin = AndroidHelpers.dp(activity, 12);
            content.addView(credsCard, credsLp);

            // 4. Options Card (built once; toggles & language picker update in place)
            GatedCardLayout optionsCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams optLp = UiSheetComponents.matchWrap();
            optLp.topMargin = AndroidHelpers.dp(activity, 12);
            content.addView(optionsCard, optLp);

            // 5. Live Test Card
            GatedCardLayout testCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams testLp = UiSheetComponents.matchWrap();
            testLp.topMargin = AndroidHelpers.dp(activity, 12);
            content.addView(testCard, testLp);

            java.util.function.Consumer<Boolean> applyMasterDimming = enabled -> {
                boolean active = Boolean.TRUE.equals(enabled);
                providerCard.setInteractionEnabled(active);
                credsCard.setInteractionEnabled(active);
                optionsCard.setInteractionEnabled(active);
                testCard.setInteractionEnabled(active);
            };

            // Build Live Test Card
            testCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorSectionTest),
                    Color.rgb(16, 185, 129), UiVectorIcons.ICON_MESSAGES));
            testCard.addView(UiSheetComponents.createDivider(activity, p));

            LinearLayout testBody = new LinearLayout(activity);
            testBody.setOrientation(LinearLayout.VERTICAL);
            testBody.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 14));

            LinearLayout testInputRow = new LinearLayout(activity);
            testInputRow.setOrientation(LinearLayout.HORIZONTAL);
            testInputRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            testInputRow.setGravity(Gravity.CENTER_VERTICAL);

            EditText testEt = createStyledEditText(activity, p, rtl,
                    Translator.get(Keys.TranslatorTestHint), false);
            testEt.setText("TeleVip Next is awesome!");

            TextView testBtn = makePrimaryButton(activity, p, mediumTf, Translator.get(Keys.TranslatorTestBtn));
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
            testResultTv.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10));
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
                String sample = testEt.getText().toString().trim();
                if (sample.isEmpty()) {
                    sample = "TeleVip Next is awesome!";
                    testEt.setText(sample);
                }
                final String query = sample;
                final State snap = working.copy();
                String fallbackLang = Locale.getDefault().getLanguage();
                if (fallbackLang == null || fallbackLang.isEmpty()) fallbackLang = "en";
                final String reqLang = !snap.targetLangOverride.isEmpty() ? snap.targetLangOverride : fallbackLang;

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
                            testResultTv.setTextColor(successColor);
                            testResultTv.setText(translated + "\n(" + meta + ")");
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
            ui.bind(testCard, Keys.TranslatorSectionTest);

            // Build Master Toggle Card once (in-place switch animation + live dimming)
            View enableRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorEnable),
                    Translator.get(Keys.TranslatorEnableDesc),
                    working.enabled,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.enabled = next;
                        persistStateAsync.run();
                        applyMasterDimming.accept(next);
                    });
            toggleCard.addView(enableRow);
            ui.bind(enableRow, OPT_ENABLE);
            toggleCard.addView(UiSheetComponents.createDivider(activity, p));
            View hideBarRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorHideTranslateBar),
                    Translator.get(Keys.TranslatorHideTranslateBarDesc),
                    working.hideTranslateBar,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.hideTranslateBar = next;
                        persistBubbleStateAsync.run();
                    });
            toggleCard.addView(hideBarRow);
            ui.bind(hideBarRow, OPT_HIDE_TRANSLATE_BAR);

            // Build Quick Bubble Translate Card (always active; sub-options dim when disabled)
            bubbleCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.BubbleTranslateSectionTitle),
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_LANGUAGE));
            bubbleCard.addView(UiSheetComponents.createDivider(activity, p));

            GatedCardLayout bubbleSubCard = new GatedCardLayout(activity);
            bubbleSubCard.setOrientation(LinearLayout.VERTICAL);

            UiDesign.UiSliderView holdSlider = new UiDesign.UiSliderView(
                    activity, p, 300, 1000, 50, working.bubbleTranslateHoldMs, rtl);

            Runnable syncBubbleSubState = () -> {
                boolean active = working.bubbleTranslateEnabled;
                bubbleSubCard.setInteractionEnabled(active);
                holdSlider.setEnabledState(active);
            };

            View bubbleRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.BubbleTranslate),
                    Translator.get(Keys.BubbleTranslateDesc),
                    working.bubbleTranslateEnabled,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.bubbleTranslateEnabled = next;
                        syncBubbleSubState.run();
                        persistBubbleStateAsync.run();
                    });
            bubbleCard.addView(bubbleRow);
            ui.bind(bubbleRow, OPT_BUBBLE_TRANSLATE);

            bubbleSubCard.addView(UiSheetComponents.createDivider(activity, p));
            View smartFilterRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.BubbleTranslateSmartFilter),
                    Translator.get(Keys.BubbleTranslateSmartFilterDesc),
                    working.bubbleTranslateSmartLangFilter,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.bubbleTranslateSmartLangFilter = next;
                        persistBubbleStateAsync.run();
                    });
            bubbleSubCard.addView(smartFilterRow);
            ui.bind(smartFilterRow, OPT_BUBBLE_TRANSLATE_SMART_FILTER);

            bubbleSubCard.addView(UiSheetComponents.createDivider(activity, p));
            View outgoingRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.BubbleTranslateOutgoing),
                    Translator.get(Keys.BubbleTranslateOutgoingDesc),
                    working.bubbleTranslateOutgoing,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.bubbleTranslateOutgoing = next;
                        persistBubbleStateAsync.run();
                    });
            bubbleSubCard.addView(outgoingRow);
            ui.bind(outgoingRow, OPT_BUBBLE_TRANSLATE_OUTGOING);

            bubbleSubCard.addView(UiSheetComponents.createDivider(activity, p));
            View holdRow = buildHoldDurationSliderRow(
                    activity, p, mediumTf, rtl, working, holdSlider,
                    val -> {
                        captureCredentialEdits.getAsBoolean();
                        working.bubbleTranslateHoldMs = val;
                        persistBubbleStateAsync.run();
                    });
            bubbleSubCard.addView(holdRow);
            ui.bind(holdRow, OPT_BUBBLE_TRANSLATE_HOLD_MS);

            bubbleCard.addView(bubbleSubCard, UiSheetComponents.matchWrap());
            syncBubbleSubState.run();

            // Dynamic Provider & Credentials Rebuild Controller (always flushes before rebuilding)
            Runnable[] rebuildProviderAndCreds = new Runnable[1];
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
                    body.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 14));

                    body.addView(makeFieldLabel(activity, p, mediumTf, rtl, Translator.get(Keys.TranslatorApiKeyLabel)));
                    EditText keyEt = createStyledEditText(activity, p, rtl,
                            Translator.get(Keys.TranslatorDeepLKeyHint), true);
                    keyEt.setText(st.deeplApiKey);
                    deeplKeyEtRef[0] = keyEt;
                    body.addView(keyEt, fieldMarginLp(activity, 6));

                    body.addView(makeFieldLabel(activity, p, mediumTf, rtl, Translator.get(Keys.TranslatorDeepLUrlLabel)),
                            fieldMarginLp(activity, 12));
                    EditText urlEt = createStyledEditText(activity, p, rtl,
                            Translator.get(Keys.TranslatorDeepLUrlHint), false);
                    urlEt.setText(st.deeplCustomUrl);
                    deeplUrlEtRef[0] = urlEt;
                    body.addView(urlEt, fieldMarginLp(activity, 6));

                    TextView saveBtn = makePrimaryButton(activity, p, mediumTf, Translator.get(Keys.TranslatorSaveConfig));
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
                    ui.bind(credsCard, Keys.TranslatorSectionCredentials);
                } else if (TranslatorConfig.PROVIDER_OPENAI.equals(st.provider)) {
                    credsCard.setVisibility(View.VISIBLE);
                    credsCard.addView(UiSheetComponents.createSectionHeaderRow(
                            activity, p, mediumTf, Translator.get(Keys.TranslatorAiCoreTitle),
                            Color.rgb(124, 77, 255), UiVectorIcons.ICON_SPARKLES));
                    credsCard.addView(UiSheetComponents.createDivider(activity, p));

                    LinearLayout body = new LinearLayout(activity);
                    body.setOrientation(LinearLayout.VERTICAL);
                    body.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 14));

                    AiResolvedModel activeModel = AiConfig.resolveModel(AiTaskSlot.FAST_TRANSLATE);
                    String activeDesc = activeModel != null && activeModel.isReady()
                            ? (activeModel.getModelDisplayName() + "  \u00B7  " + activeModel.getProviderName()
                            + "  \u00B7  " + activeModel.resolveProtocol().displayName)
                            : Translator.get(Keys.AiStatusUnconfigured);

                    body.addView(makeFieldLabel(activity, p, mediumTf, rtl, Translator.get(Keys.TranslatorActiveProfile)));
                    TextView activeTv = new TextView(activity);
                    activeTv.setText(activeDesc);
                    activeTv.setTextColor(activeModel != null && activeModel.isReady() ? p.textPrimary : errorColor);
                    activeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                    activeTv.setTypeface(mediumTf);
                    activeTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    activeTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    activeTv.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10));
                    activeTv.setBackground(UiDesign.createInsetSurfaceDrawable(p, AndroidHelpers.dp(activity, 10)));
                    body.addView(activeTv, fieldMarginLp(activity, 6));

                    TextView openAiBtn = makePrimaryButton(activity, p, mediumTf, Translator.get(Keys.TranslatorConfigureAi));
                    openAiBtn.setOnClickListener(v -> {
                        sheet.hideKeyboard();
                        flushCredentialEdits.run();
                        AiSettingsSheet.show(activity, p, () -> {
                            notifyChanged.run();
                            rebuildProviderAndCreds[0].run();
                        });
                    });
                    LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    openLp.topMargin = AndroidHelpers.dp(activity, 10);
                    body.addView(openAiBtn, openLp);
                    ui.bind(openAiBtn, Keys.TranslatorConfigureAi);

                    LinearLayout ctxSection = new LinearLayout(activity);
                    ctxSection.setOrientation(LinearLayout.VERTICAL);
                    ctxSection.addView(makeFieldLabel(activity, p, mediumTf, rtl, Translator.get(Keys.TranslatorContextWindow)));
                    TextView ctxSub = new TextView(activity);
                    ctxSub.setText(Translator.get(Keys.TranslatorContextWindowDesc));
                    ctxSub.setTextColor(p.textSecondary);
                    ctxSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                    ctxSub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    ctxSub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    ctxSection.addView(ctxSub, fieldMarginLp(activity, 2));

                    UiWrapFlowLayout ctxChips = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
                    int[] ctxOpts = new int[]{0, 3, 5, 10};
                    final int[] activeCtx = new int[]{st.contextWindow};
                    List<TextView> ctxChipViews = new ArrayList<>();
                    for (int n : ctxOpts) {
                        String lbl = n == 0 ? Translator.get(Keys.CopyAttrOff) : String.valueOf(n);
                        TextView chip = makeSmallChip(activity, p, mediumTf, lbl, activeCtx[0] == n);
                        ctxChipViews.add(chip);
                        chip.setOnClickListener(v -> {
                            if (activeCtx[0] != n) {
                                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            }
                            activeCtx[0] = n;
                            captureCredentialEdits.getAsBoolean();
                            working.contextWindow = n;
                            persistStateAsync.run();
                            for (int k = 0; k < ctxOpts.length; k++) {
                                styleSmallChip(activity, p, ctxChipViews.get(k), ctxOpts[k] == n);
                            }
                        });
                        ctxChips.addView(chip);
                    }
                    ctxSection.addView(ctxChips, fieldMarginLp(activity, 8));
                    body.addView(ctxSection, fieldMarginLp(activity, 14));
                    ui.bind(ctxSection, Keys.TranslatorContextWindow);

                    LinearLayout promptSection = new LinearLayout(activity);
                    promptSection.setOrientation(LinearLayout.VERTICAL);
                    promptSection.addView(makeFieldLabel(activity, p, mediumTf, rtl, Translator.get(Keys.TranslatorOpenAIPromptLabel)));
                    EditText promptEt = createStyledEditText(activity, p, rtl,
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
                    body.addView(promptSection, fieldMarginLp(activity, 12));
                    ui.bind(promptSection, Keys.TranslatorOpenAIPromptLabel);

                    TextView saveBtn = makePrimaryButton(activity, p, mediumTf, Translator.get(Keys.TranslatorSaveConfig));
                    saveBtn.setOnClickListener(v -> {
                        sheet.hideKeyboard();
                        flushCredentialEdits.run();
                        showToast.accept(Translator.get(Keys.TranslatorConfigSaved), false);
                    });
                    LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    sLp.topMargin = AndroidHelpers.dp(activity, 10);
                    body.addView(saveBtn, sLp);

                    credsCard.addView(body, UiSheetComponents.matchWrap());
                    ui.bind(credsCard, Keys.TranslatorAiCoreTitle);
                } else {
                    credsCard.setVisibility(View.GONE);
                }

                applyMasterDimming.accept(st.enabled);
            };

            // 4. Build Options Card once (in-place switch animations + never wipes unsaved credentials)
            optionsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorSectionOptions),
                    Color.rgb(139, 92, 246), UiVectorIcons.ICON_SPARKLES));

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            View unlockChatRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorUnlockChat),
                    Translator.get(Keys.TranslatorUnlockChatDesc),
                    working.unlockChatTranslate,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.unlockChatTranslate = next;
                        persistStateAsync.run();
                    });
            optionsCard.addView(unlockChatRow);
            ui.bind(unlockChatRow, OPT_UNLOCK_CHAT);

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            View autoFallbackRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorAutoFallback),
                    Translator.get(Keys.TranslatorAutoFallbackDesc),
                    working.autoFallback,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.autoFallback = next;
                        persistStateAsync.run();
                    });
            optionsCard.addView(autoFallbackRow);
            ui.bind(autoFallbackRow, OPT_AUTO_FALLBACK);

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            View bilingualRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorBilingualMode),
                    Translator.get(Keys.TranslatorBilingualModeDesc),
                    working.bilingualMode,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.bilingualMode = next;
                        persistStateAsync.run();
                    });
            optionsCard.addView(bilingualRow);
            ui.bind(bilingualRow, OPT_BILINGUAL_MODE);

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            View forceGlobalRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorForceGlobal),
                    Translator.get(Keys.TranslatorForceGlobalDesc),
                    working.forceGlobalTranslate,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.forceGlobalTranslate = next;
                        persistStateAsync.run();
                    });
            optionsCard.addView(forceGlobalRow);
            ui.bind(forceGlobalRow, OPT_FORCE_GLOBAL);

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            View composeBtnRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorComposeButton),
                    Translator.get(Keys.TranslatorComposeBtnDesc),
                    working.showComposeTranslateButton,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.showComposeTranslateButton = next;
                        persistStateAsync.run();
                    });
            optionsCard.addView(composeBtnRow);
            ui.bind(composeBtnRow, OPT_COMPOSE_BUTTON);

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            View alwaysShowRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorAlwaysShow),
                    Translator.get(Keys.TranslatorAlwaysShowDesc),
                    working.alwaysShowTranslate,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.alwaysShowTranslate = next;
                        persistStateAsync.run();
                    });
            optionsCard.addView(alwaysShowRow);
            ui.bind(alwaysShowRow, OPT_ALWAYS_SHOW);

            View reviewDivider = UiSheetComponents.createDivider(activity, p);
            View reviewRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorBeforeSendReview),
                    Translator.get(Keys.TranslatorBeforeSendReviewDesc),
                    working.translateBeforeSendReview,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.translateBeforeSendReview = next;
                        persistStateAsync.run();
                    });
            reviewDivider.setVisibility(working.translateBeforeSend ? View.VISIBLE : View.GONE);
            reviewRow.setVisibility(working.translateBeforeSend ? View.VISIBLE : View.GONE);

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            View beforeSendRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorBeforeSend),
                    Translator.get(Keys.TranslatorBeforeSendDesc),
                    working.translateBeforeSend,
                    next -> {
                        captureCredentialEdits.getAsBoolean();
                        working.translateBeforeSend = next;
                        persistStateAsync.run();
                        reviewDivider.setVisibility(next ? View.VISIBLE : View.GONE);
                        reviewRow.setVisibility(next ? View.VISIBLE : View.GONE);
                    });
            optionsCard.addView(beforeSendRow);
            ui.bind(beforeSendRow, OPT_BEFORE_SEND);
            optionsCard.addView(reviewDivider);
            optionsCard.addView(reviewRow);
            ui.bind(reviewRow, OPT_BEFORE_SEND_REVIEW);

            // Target Language selector row + collapsible chip grid (updates in place, flushes creds)
            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            LinearLayout langRow = new LinearLayout(activity);
            langRow.setOrientation(LinearLayout.HORIZONTAL);
            langRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            langRow.setGravity(Gravity.CENTER_VERTICAL);
            langRow.setMinimumHeight(AndroidHelpers.dp(activity, 52));
            langRow.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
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
            langGrid.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 4), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 14));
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

    private static View buildHoldDurationSliderRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            State working,
            UiDesign.UiSliderView slider,
            java.util.function.IntConsumer onCommit) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(
                AndroidHelpers.dp(activity, 14),
                AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 14),
                AndroidHelpers.dp(activity, 12));

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView tTv = new TextView(activity);
        tTv.setText(Translator.get(Keys.BubbleTranslateHoldMs));
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tTv.setTypeface(mediumTf);
        tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(tTv, UiSheetComponents.matchWrap());

        TextView sTv = new TextView(activity);
        sTv.setText(Translator.get(Keys.BubbleTranslateHoldMsDesc));
        sTv.setTextColor(p.textSecondary);
        sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        sTv.setLineSpacing(AndroidHelpers.dp(activity, 1.5f), 1f);
        sTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
        sLp.topMargin = AndroidHelpers.dp(activity, 2);
        textCol.addView(sTv, sLp);

        TextView valPill = new TextView(activity);
        valPill.setText(working.bubbleTranslateHoldMs + " ms");
        valPill.setTextColor(p.tokens.accentText);
        valPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        valPill.setTypeface(mediumTf);
        valPill.setSingleLine(true);
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(p.accentSoft);
        pillBg.setCornerRadius(AndroidHelpers.dp(activity, 10));
        valPill.setBackground(pillBg);
        valPill.setPadding(
                AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 4),
                AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 4));

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            LinearLayout.LayoutParams vLp = UiSheetComponents.wrapWrap();
            vLp.rightMargin = AndroidHelpers.dp(activity, 12);
            topRow.addView(valPill, vLp);
            topRow.addView(textCol, textLp);
        } else {
            textLp.rightMargin = AndroidHelpers.dp(activity, 12);
            topRow.addView(textCol, textLp);
            topRow.addView(valPill);
        }
        row.addView(topRow, UiSheetComponents.matchWrap());

        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 42));
        slLp.topMargin = AndroidHelpers.dp(activity, 4);
        row.addView(slider, slLp);

        slider.setOnValueChangeListener((value, fromUser, finished) -> {
            valPill.setText(value + " ms");
            if (finished && onCommit != null) {
                onCommit.accept(value);
            }
        });
        return row;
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
        row.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onSelect.run();
        });

        // Clean circular radio indicator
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
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 20), AndroidHelpers.dp(activity, 20));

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

    private static View buildSwitchRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            String subtitle,
            boolean initialChecked,
            java.util.function.Consumer<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 56));
        row.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView tTv = new TextView(activity);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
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
            sTv.setLineSpacing(AndroidHelpers.dp(activity, 1.5f), 1f);
            sTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
            sLp.topMargin = AndroidHelpers.dp(activity, 2);
            textCol.addView(sTv, sLp);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, initialChecked, p);
        FrameLayout swHolder = new FrameLayout(activity);
        swHolder.setMinimumWidth(AndroidHelpers.dp(activity, 48));
        swHolder.setMinimumHeight(AndroidHelpers.dp(activity, 44));
        swHolder.addView(sw, new FrameLayout.LayoutParams(
                AndroidHelpers.dp(activity, 48), AndroidHelpers.dp(activity, 28), Gravity.CENTER));

        View.OnClickListener click = v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onToggle.accept(next);
        };
        row.setOnClickListener(click);
        swHolder.setOnClickListener(click);
        sw.setOnClickListener(click);

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            swLp.rightMargin = AndroidHelpers.dp(activity, 12);
            row.addView(swHolder, swLp);
            row.addView(textCol, tLp);
        } else {
            tLp.rightMargin = AndroidHelpers.dp(activity, 12);
            row.addView(textCol, tLp);
            row.addView(swHolder, swLp);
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

    private static EditText createStyledEditText(
            Activity activity, UiDesign.Palette p, boolean rtl, String hint, boolean isSecret) {
        EditText et = new EditText(activity);
        et.setHint(hint);
        et.setHintTextColor(p.textMuted);
        et.setTextColor(p.textPrimary);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        et.setSingleLine(true);
        et.setEllipsize(TextUtils.TruncateAt.END);
        et.setInputType(isSecret
                ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        et.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        et.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        et.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        et.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10));
        et.setBackground(UiDesign.createInsetSurfaceDrawable(p, AndroidHelpers.dp(activity, 12)));
        return et;
    }

    private static TextView makePrimaryButton(Activity activity, UiDesign.Palette p, Typeface mediumTf, String text) {
        float r = AndroidHelpers.dp(activity, 12);
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(p.tokens.onAccentText);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        btn.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10));
        btn.setBackground(UiDesign.createPrimaryButtonDrawable(p, r));
        btn.setForeground(UiDesign.createPillRippleOverlay(
                ContrastGuard.withAlpha(p.tokens.onAccentText, 46), r));
        UiDesign.attachPressScale(btn);
        return btn;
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
        tv.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8));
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
