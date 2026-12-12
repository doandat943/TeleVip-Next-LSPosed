package com.magiii.televipnext.settings.ui;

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
import android.view.inputmethod.InputMethodManager;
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
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Configuration bottom sheet for TeleVip Next's Third-Party Translator Provider:
 * provider picker (Google, Bing, Yandex, DeepL/DeepLX, OpenAI-compatible LLM),
 * dynamic API credentials card, whole-chat translation unlock, target language override,
 * and an inline Live Test sandbox.
 */
public final class TranslatorSheet {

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

    public static void show(Context ctx, Runnable onChanged) {
        show(ctx, UiDesign.Palette.of(Theme.isLight()), onChanged);
    }

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            int errorColor = p.tokens.dangerRed;
            int successColor = p.tokens.successGreen;
            Handler mainHandler = new Handler(Looper.getMainLooper());
            Runnable[] hideToastHolder = new Runnable[1];
            AtomicBoolean dismissed = new AtomicBoolean(false);
            AtomicBoolean testing = new AtomicBoolean(false);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorProvider), 0.92f, 760)
                    .setFixedHeight(true);
            sheet.enableKeyboardInsets();
            TextView toastView = sheet.attachToastOverlay();
            LinearLayout content = sheet.content;

            Runnable notifyChanged = () -> {
                if (onChanged != null) onChanged.run();
            };

            java.util.function.BiConsumer<String, Boolean> showToast = (msg, isErr) -> {
                if (dismissed.get() || msg == null || msg.trim().isEmpty()) return;
                mainHandler.post(() -> {
                    if (dismissed.get()) return;
                    toastView.animate().cancel();
                    if (hideToastHolder[0] != null) {
                        mainHandler.removeCallbacks(hideToastHolder[0]);
                        hideToastHolder[0] = null;
                    }
                    if (Boolean.TRUE.equals(isErr)) {
                        GradientDrawable bg = new GradientDrawable();
                        bg.setCornerRadius(dp(activity, 20));
                        bg.setColor(errorColor);
                        toastView.setBackground(bg);
                        toastView.setTextColor(ContrastGuard.bestOnColor(errorColor));
                        int slidePx = dp(activity, 12);
                        toastView.setText(msg);
                        toastView.setVisibility(View.VISIBLE);
                        toastView.setAlpha(0f);
                        toastView.setTranslationY(slidePx);
                        toastView.animate()
                                .alpha(1f)
                                .translationY(0f)
                                .setDuration(180)
                                .start();
                        Runnable hide = () -> {
                            if (dismissed.get()) return;
                            toastView.animate()
                                    .alpha(0f)
                                    .translationY(slidePx)
                                    .setDuration(160)
                                    .withEndAction(() -> toastView.setVisibility(View.GONE))
                                    .start();
                        };
                        hideToastHolder[0] = hide;
                        mainHandler.postDelayed(hide, 2200L);
                    } else {
                        toastView.setBackground(UiDesign.createFloatingToastDrawable(p, dp(activity, 20)));
                        toastView.setTextColor(Color.WHITE);
                        UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, msg);
                    }
                });
            };

            // Mutable references for dynamic credential fields so Save, toggles & Live Test never lose unsaved edits
            final EditText[] deeplKeyEtRef = new EditText[1];
            final EditText[] deeplUrlEtRef = new EditText[1];
            final EditText[] openaiPromptEtRef = new EditText[1];
            final boolean[] langExpanded = new boolean[]{false};

            Runnable flushCredentialEdits = () -> {
                State st = TranslatorConfig.getMutableCopy();
                boolean changed = false;
                if (deeplKeyEtRef[0] != null) {
                    String v = deeplKeyEtRef[0].getText().toString().trim();
                    if (!v.equals(st.deeplApiKey)) { st.deeplApiKey = v; changed = true; }
                }
                if (deeplUrlEtRef[0] != null) {
                    String v = deeplUrlEtRef[0].getText().toString().trim();
                    if (!v.equals(st.deeplCustomUrl)) { st.deeplCustomUrl = v; changed = true; }
                }
                if (openaiPromptEtRef[0] != null) {
                    String v = openaiPromptEtRef[0].getText().toString().trim();
                    if (!v.equals(st.openaiPrompt)) { st.openaiPrompt = v; changed = true; }
                }
                if (changed) {
                    TranslatorConfig.saveState(st);
                    notifyChanged.run();
                }
            };

            // 1. Master Toggle Card (built once so PillSwitchView animates smoothly)
            LinearLayout toggleCard = UiSheetComponents.createCard(activity, p);
            content.addView(toggleCard, matchWrap());

            // 2. Provider Picker Card
            GatedCardLayout providerCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams cardGap = matchWrap();
            cardGap.topMargin = dp(activity, 12);
            content.addView(providerCard, cardGap);

            // 3. Dynamic Credentials Card (DeepL / OpenAI only)
            GatedCardLayout credsCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams credsLp = matchWrap();
            credsLp.topMargin = dp(activity, 12);
            content.addView(credsCard, credsLp);

            // 4. Options Card (built once; toggles & language picker update in place)
            GatedCardLayout optionsCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams optLp = matchWrap();
            optLp.topMargin = dp(activity, 12);
            content.addView(optionsCard, optLp);

            // 5. Live Test Card
            GatedCardLayout testCard = createGatedCard(activity, p);
            LinearLayout.LayoutParams testLp = matchWrap();
            testLp.topMargin = dp(activity, 12);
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
                    Color.rgb(16, 185, 129), UiDesign.ICON_MESSAGES));
            testCard.addView(UiSheetComponents.createDivider(activity, p));

            LinearLayout testBody = new LinearLayout(activity);
            testBody.setOrientation(LinearLayout.VERTICAL);
            testBody.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 14));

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
                btnLp.rightMargin = dp(activity, 8);
                testInputRow.addView(testBtn, btnLp);
                testInputRow.addView(testEt, etLp);
            } else {
                etLp.rightMargin = dp(activity, 8);
                testInputRow.addView(testEt, etLp);
                testInputRow.addView(testBtn, btnLp);
            }
            testBody.addView(testInputRow, matchWrap());

            TextView testResultTv = new TextView(activity);
            testResultTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            testResultTv.setLineSpacing(dp(activity, 2), 1f);
            testResultTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            testResultTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            testResultTv.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
            testResultTv.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(activity, 12)));
            testResultTv.setVisibility(View.GONE);
            LinearLayout.LayoutParams resLp = matchWrap();
            resLp.topMargin = dp(activity, 10);
            testBody.addView(testResultTv, resLp);
            testCard.addView(testBody, matchWrap());

            testBtn.setOnClickListener(v -> {
                if (testing.get()) return;
                hideKeyboard(sheet, activity);
                flushCredentialEdits.run();
                String sample = testEt.getText().toString().trim();
                if (sample.isEmpty()) {
                    sample = "TeleVip Next is awesome!";
                    testEt.setText(sample);
                }
                final String query = sample;
                final State snap = TranslatorConfig.getMutableCopy();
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
                            testResultTv.setText(String.format(Locale.getDefault(),
                                    Translator.get(Keys.TranslatorTestError), msg));
                        });
                    }
                });
            });

            // Build Master Toggle Card once (in-place switch animation + live dimming)
            State initialState = TranslatorConfig.getState();
            toggleCard.addView(buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorEnableTitle),
                    Translator.get(Keys.TranslatorEnableDesc),
                    initialState.enabled,
                    next -> {
                        flushCredentialEdits.run();
                        State cur = TranslatorConfig.getMutableCopy();
                        cur.enabled = next;
                        TranslatorConfig.saveState(cur);
                        applyMasterDimming.accept(next);
                        notifyChanged.run();
                    }));

            // Dynamic Provider & Credentials Rebuild Controller (always flushes before rebuilding)
            Runnable[] rebuildProviderAndCreds = new Runnable[1];
            rebuildProviderAndCreds[0] = () -> {
                State st = TranslatorConfig.getState();

                // 2. Provider Picker
                providerCard.removeAllViews();
                providerCard.addView(UiSheetComponents.createSectionHeaderRow(
                        activity, p, mediumTf, Translator.get(Keys.TranslatorSectionProvider),
                        Color.rgb(59, 130, 246), UiDesign.ICON_LANGUAGE));
                for (String prov : TranslatorConfig.ALL_PROVIDERS) {
                    providerCard.addView(UiSheetComponents.createDivider(activity, p));
                    boolean selected = prov.equals(st.provider);
                    providerCard.addView(buildProviderRow(
                            activity, p, mediumTf, rtl,
                            TranslatorConfig.getProviderDisplayName(prov),
                            providerDescription(prov),
                            selected,
                            () -> {
                                flushCredentialEdits.run();
                                State cur = TranslatorConfig.getMutableCopy();
                                cur.provider = prov;
                                TranslatorConfig.saveState(cur);
                                notifyChanged.run();
                                rebuildProviderAndCreds[0].run();
                            }));
                }

                // 3. Dynamic Credentials Card
                credsCard.removeAllViews();
                deeplKeyEtRef[0] = null;
                deeplUrlEtRef[0] = null;
                openaiPromptEtRef[0] = null;

                if (TranslatorConfig.PROVIDER_DEEPL.equals(st.provider)) {
                    credsCard.setVisibility(View.VISIBLE);
                    credsCard.addView(UiSheetComponents.createSectionHeaderRow(
                            activity, p, mediumTf, Translator.get(Keys.TranslatorSectionCredentials),
                            Color.rgb(245, 158, 11), UiDesign.ICON_CODE));
                    credsCard.addView(UiSheetComponents.createDivider(activity, p));

                    LinearLayout body = new LinearLayout(activity);
                    body.setOrientation(LinearLayout.VERTICAL);
                    body.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 14));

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
                        hideKeyboard(sheet, activity);
                        flushCredentialEdits.run();
                        showToast.accept(Translator.get(Keys.TranslatorConfigSaved), false);
                    });
                    LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    sLp.topMargin = dp(activity, 12);
                    body.addView(saveBtn, sLp);

                    credsCard.addView(body, matchWrap());
                } else if (TranslatorConfig.PROVIDER_OPENAI.equals(st.provider)) {
                    credsCard.setVisibility(View.VISIBLE);
                    credsCard.addView(UiSheetComponents.createSectionHeaderRow(
                            activity, p, mediumTf, Translator.get(Keys.TranslatorAiCoreTitle),
                            Color.rgb(124, 77, 255), UiDesign.ICON_SPARKLES));
                    credsCard.addView(UiSheetComponents.createDivider(activity, p));

                    LinearLayout body = new LinearLayout(activity);
                    body.setOrientation(LinearLayout.VERTICAL);
                    body.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 14));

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
                    activeTv.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
                    activeTv.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(activity, 10)));
                    body.addView(activeTv, fieldMarginLp(activity, 6));

                    TextView openAiBtn = makePrimaryButton(activity, p, mediumTf, Translator.get(Keys.TranslatorConfigureAi));
                    openAiBtn.setOnClickListener(v -> {
                        hideKeyboard(sheet, activity);
                        flushCredentialEdits.run();
                        AiPlatformSheet.show(activity, p, () -> {
                            notifyChanged.run();
                            rebuildProviderAndCreds[0].run();
                        });
                    });
                    LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    openLp.topMargin = dp(activity, 10);
                    body.addView(openAiBtn, openLp);

                    // Conversation Context Window chips (0 / 3 / 5 / 10) updated in place
                    body.addView(makeFieldLabel(activity, p, mediumTf, rtl, Translator.get(Keys.TranslatorContextWindow)),
                            fieldMarginLp(activity, 14));
                    TextView ctxSub = new TextView(activity);
                    ctxSub.setText(Translator.get(Keys.TranslatorContextWindowDesc));
                    ctxSub.setTextColor(p.textSecondary);
                    ctxSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                    ctxSub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    ctxSub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    body.addView(ctxSub, fieldMarginLp(activity, 2));

                    FilterKeywordChips.WrapChipGroup ctxChips = new FilterKeywordChips.WrapChipGroup(activity, 6f, 6f, rtl);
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
                            flushCredentialEdits.run();
                            State cur = TranslatorConfig.getMutableCopy();
                            cur.contextWindow = n;
                            TranslatorConfig.saveState(cur);
                            for (int k = 0; k < ctxOpts.length; k++) {
                                styleSmallChip(activity, p, ctxChipViews.get(k), ctxOpts[k] == n);
                            }
                            notifyChanged.run();
                        });
                        ctxChips.addView(chip);
                    }
                    body.addView(ctxChips, fieldMarginLp(activity, 8));

                    body.addView(makeFieldLabel(activity, p, mediumTf, rtl, Translator.get(Keys.TranslatorOpenAIPromptLabel)),
                            fieldMarginLp(activity, 12));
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
                    body.addView(promptEt, fieldMarginLp(activity, 6));

                    TextView saveBtn = makePrimaryButton(activity, p, mediumTf, Translator.get(Keys.TranslatorSaveConfig));
                    saveBtn.setOnClickListener(v -> {
                        hideKeyboard(sheet, activity);
                        flushCredentialEdits.run();
                        showToast.accept(Translator.get(Keys.TranslatorConfigSaved), false);
                    });
                    LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    sLp.topMargin = dp(activity, 10);
                    body.addView(saveBtn, sLp);

                    credsCard.addView(body, matchWrap());
                } else {
                    credsCard.setVisibility(View.GONE);
                }

                applyMasterDimming.accept(st.enabled);
            };

            // 4. Build Options Card once (in-place switch animations + never wipes unsaved credentials)
            optionsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorSectionOptions),
                    Color.rgb(139, 92, 246), UiDesign.ICON_SPARKLES));

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            optionsCard.addView(buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorUnlockChatTitle),
                    Translator.get(Keys.TranslatorUnlockChatDesc),
                    initialState.unlockChatTranslate,
                    next -> {
                        flushCredentialEdits.run();
                        State cur = TranslatorConfig.getMutableCopy();
                        cur.unlockChatTranslate = next;
                        TranslatorConfig.saveState(cur);
                        notifyChanged.run();
                    }));

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            optionsCard.addView(buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorAutoFallbackTitle),
                    Translator.get(Keys.TranslatorAutoFallbackDesc),
                    initialState.autoFallback,
                    next -> {
                        flushCredentialEdits.run();
                        State cur = TranslatorConfig.getMutableCopy();
                        cur.autoFallback = next;
                        TranslatorConfig.saveState(cur);
                        notifyChanged.run();
                    }));

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            optionsCard.addView(buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorBilingualMode),
                    Translator.get(Keys.TranslatorBilingualModeDesc),
                    initialState.bilingualMode,
                    next -> {
                        flushCredentialEdits.run();
                        State cur = TranslatorConfig.getMutableCopy();
                        cur.bilingualMode = next;
                        TranslatorConfig.saveState(cur);
                        notifyChanged.run();
                    }));

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            optionsCard.addView(buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorForceGlobalTitle),
                    Translator.get(Keys.TranslatorForceGlobalDesc),
                    initialState.forceGlobalTranslate,
                    next -> {
                        flushCredentialEdits.run();
                        State cur = TranslatorConfig.getMutableCopy();
                        cur.forceGlobalTranslate = next;
                        TranslatorConfig.saveState(cur);
                        notifyChanged.run();
                    }));

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            optionsCard.addView(buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorComposeBtnTitle),
                    Translator.get(Keys.TranslatorComposeBtnDesc),
                    initialState.showComposeTranslateButton,
                    next -> {
                        flushCredentialEdits.run();
                        State cur = TranslatorConfig.getMutableCopy();
                        cur.showComposeTranslateButton = next;
                        TranslatorConfig.saveState(cur);
                        notifyChanged.run();
                    }));

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            optionsCard.addView(buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorAlwaysShow),
                    Translator.get(Keys.TranslatorAlwaysShowDesc),
                    initialState.alwaysShowTranslate,
                    next -> {
                        flushCredentialEdits.run();
                        State cur = TranslatorConfig.getMutableCopy();
                        cur.alwaysShowTranslate = next;
                        TranslatorConfig.saveState(cur);
                        notifyChanged.run();
                    }));

            View reviewDivider = UiSheetComponents.createDivider(activity, p);
            View reviewRow = buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorBeforeSendReview),
                    Translator.get(Keys.TranslatorBeforeSendReviewDesc),
                    initialState.translateBeforeSendReview,
                    next -> {
                        flushCredentialEdits.run();
                        State cur = TranslatorConfig.getMutableCopy();
                        cur.translateBeforeSendReview = next;
                        TranslatorConfig.saveState(cur);
                        notifyChanged.run();
                    });
            reviewDivider.setVisibility(initialState.translateBeforeSend ? View.VISIBLE : View.GONE);
            reviewRow.setVisibility(initialState.translateBeforeSend ? View.VISIBLE : View.GONE);

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            optionsCard.addView(buildSwitchRow(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.TranslatorBeforeSend),
                    Translator.get(Keys.TranslatorBeforeSendDesc),
                    initialState.translateBeforeSend,
                    next -> {
                        flushCredentialEdits.run();
                        State cur = TranslatorConfig.getMutableCopy();
                        cur.translateBeforeSend = next;
                        TranslatorConfig.saveState(cur);
                        reviewDivider.setVisibility(next ? View.VISIBLE : View.GONE);
                        reviewRow.setVisibility(next ? View.VISIBLE : View.GONE);
                        notifyChanged.run();
                    }));
            optionsCard.addView(reviewDivider);
            optionsCard.addView(reviewRow);

            // Target Language selector row + collapsible chip grid (updates in place, flushes creds)
            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            LinearLayout langRow = new LinearLayout(activity);
            langRow.setOrientation(LinearLayout.HORIZONTAL);
            langRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            langRow.setGravity(Gravity.CENTER_VERTICAL);
            langRow.setMinimumHeight(dp(activity, 52));
            langRow.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10));
            langRow.setBackground(UiDesign.createRowRipple(p.ripple));

            TextView langTitle = new TextView(activity);
            langTitle.setText(Translator.get(Keys.TranslatorTargetLangTitle));
            langTitle.setTextColor(p.textPrimary);
            langTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            langTitle.setTypeface(mediumTf);
            langTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            langTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

            final String autoText = Translator.get(Keys.TranslatorTargetLangAuto);
            final String[] selectedLangCode = new String[]{initialState.targetLangOverride};
            TextView langPill = makeSmallChip(activity, p, mediumTf,
                    TranslatorConfig.getTargetLangLabel(selectedLangCode[0], autoText) + " \u25BE", true);

            LinearLayout.LayoutParams ltLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                langRow.addView(langPill);
                ltLp.leftMargin = dp(activity, 10);
                langRow.addView(langTitle, ltLp);
            } else {
                ltLp.rightMargin = dp(activity, 10);
                langRow.addView(langTitle, ltLp);
                langRow.addView(langPill);
            }
            optionsCard.addView(langRow, matchWrap());

            FilterKeywordChips.WrapChipGroup langGrid = new FilterKeywordChips.WrapChipGroup(activity, 7f, 7f, rtl);
            langGrid.setPadding(dp(activity, 14), dp(activity, 4), dp(activity, 14), dp(activity, 14));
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
                    flushCredentialEdits.run();
                    selectedLangCode[0] = code;
                    State cur = TranslatorConfig.getMutableCopy();
                    cur.targetLangOverride = code;
                    TranslatorConfig.saveState(cur);
                    for (int k = 0; k < TranslatorConfig.TARGET_LANG_OPTIONS.length; k++) {
                        String optCode = TranslatorConfig.TARGET_LANG_OPTIONS[k][0];
                        styleSmallChip(activity, p, langChipViews.get(k), optCode.equalsIgnoreCase(code));
                    }
                    langExpanded[0] = false;
                    langGrid.setVisibility(View.GONE);
                    syncLangPill.run();
                    notifyChanged.run();
                });
                langGrid.addView(chip);
            }
            optionsCard.addView(langGrid, matchWrap());

            View.OnClickListener toggleLangGrid = v -> {
                flushCredentialEdits.run();
                langExpanded[0] = !langExpanded[0];
                langGrid.setVisibility(langExpanded[0] ? View.VISIBLE : View.GONE);
                syncLangPill.run();
            };
            langRow.setOnClickListener(toggleLangGrid);
            langPill.setOnClickListener(toggleLangGrid);

            rebuildProviderAndCreds[0].run();

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                flushCredentialEdits.run();
                toastView.animate().cancel();
                if (hideToastHolder[0] != null) {
                    mainHandler.removeCallbacks(hideToastHolder[0]);
                    hideToastHolder[0] = null;
                }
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
        card.setBackground(UiDesign.createCardDrawable(p, dp(activity, p.cardRadiusDp)));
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
        row.setMinimumHeight(dp(activity, 56));
        row.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10));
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
            rBg.setStroke(dp(activity, 4), p.accentSoft);
        } else {
            rBg.setColor(Color.TRANSPARENT);
            rBg.setStroke(Math.max(2, dp(activity, 1.8f)), p.textMuted);
        }
        radio.setBackground(rBg);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 20));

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
        textCol.addView(tTv, matchWrap());

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sTv = new TextView(activity);
            sTv.setText(subtitle);
            sTv.setTextColor(p.textSecondary);
            sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams sLp = matchWrap();
            sLp.topMargin = dp(activity, 2);
            textCol.addView(sTv, sLp);
        }

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            tLp.rightMargin = dp(activity, 12);
            row.addView(textCol, tLp);
            row.addView(radio, rLp);
        } else {
            rLp.rightMargin = dp(activity, 12);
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
        row.setMinimumHeight(dp(activity, 56));
        row.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10));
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
        textCol.addView(tTv, matchWrap());

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sTv = new TextView(activity);
            sTv.setText(subtitle);
            sTv.setTextColor(p.textSecondary);
            sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sTv.setLineSpacing(dp(activity, 1.5f), 1f);
            sTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams sLp = matchWrap();
            sLp.topMargin = dp(activity, 2);
            textCol.addView(sTv, sLp);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, initialChecked, p);
        FrameLayout swHolder = new FrameLayout(activity);
        swHolder.setMinimumWidth(dp(activity, 48));
        swHolder.setMinimumHeight(dp(activity, 44));
        swHolder.addView(sw, new FrameLayout.LayoutParams(
                dp(activity, 48), dp(activity, 28), Gravity.CENTER));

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
            swLp.rightMargin = dp(activity, 12);
            row.addView(swHolder, swLp);
            row.addView(textCol, tLp);
        } else {
            tLp.rightMargin = dp(activity, 12);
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
        et.setMinimumHeight(dp(activity, 42));
        et.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        et.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(activity, 12)));
        return et;
    }

    private static TextView makePrimaryButton(Activity activity, UiDesign.Palette p, Typeface mediumTf, String text) {
        float r = dp(activity, 12);
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(p.tokens.onAccentText);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(dp(activity, 42));
        btn.setPadding(dp(activity, 16), dp(activity, 10), dp(activity, 16), dp(activity, 10));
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
        tv.setMinimumHeight(dp(activity, 40));
        tv.setMinimumWidth(dp(activity, 40));
        tv.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8));
        styleSmallChip(activity, p, tv, active);
        tv.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(activity, 10)));
        UiDesign.attachPressScale(tv);
        return tv;
    }

    private static void styleSmallChip(Activity activity, UiDesign.Palette p, TextView tv, boolean active) {
        float r = dp(activity, 10);
        if (active) {
            tv.setTextColor(p.tokens.accentText);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(r);
            bg.setColor(p.accentSoft);
            bg.setStroke(Math.max(1, dp(activity, 1f)), p.accentBlue);
            tv.setBackground(bg);
        } else {
            tv.setTextColor(p.textSecondary);
            tv.setBackground(UiDesign.createPillDrawable(p, r));
        }
    }

    private static void hideKeyboard(UiBottomSheet sheet, Activity activity) {
        try {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            View focus = sheet != null && sheet.dialog != null ? sheet.dialog.getCurrentFocus() : null;
            if (imm != null && focus != null) {
                imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            }
        } catch (Throwable ignored) {}
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams fieldMarginLp(Activity activity, float topDp) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = dp(activity, topDp);
        return lp;
    }

    private static int dp(Context ctx, float v) {
        return UiSheetComponents.dp(ctx, v);
    }
}
