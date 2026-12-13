package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiKeyStore;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Providers tab and provider/model editor sub-pages extracted from {@link AiPlatformSheet}.
 */
final class AiProvidersTabPage {

    private static final int SYNC_MODELS_PAGE_LIMIT = 120;
    private static final long SEARCH_DEBOUNCE_MS = 120L;

    private AiProvidersTabPage() {}

    static void rebuild(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout page,
            Handler main,
            AtomicBoolean dismissed,
            BiConsumer<String, Boolean> showToast,
            AiPlatformSheet.SheetCallbacks callbacks) {
        page.removeAllViews();
        AiConfig.State state = AiConfig.getState();

        LinearLayout listCard = UiSheetComponents.createCard(activity, p);
        listCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiTabProviders),
                Color.rgb(124, 77, 255), UiVectorIcons.ICON_SPARKLES));

        if (state.providers.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText(Translator.get(Keys.AiNoProviders));
            empty.setTextColor(p.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            empty.setLineSpacing(AndroidHelpers.dp(activity, 2f), 1f);
            empty.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            empty.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
            lp.setMargins(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 4),
                    AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12));
            listCard.addView(empty, lp);
        } else {
            AiResolvedModel def = state.resolveModel(AiTaskSlot.DEFAULT_CHAT);
            String defaultProvId = def != null ? def.getProviderId() : "";
            for (int i = 0; i < state.providers.size(); i++) {
                final AiProvider prov = state.providers.get(i);
                listCard.addView(UiSheetComponents.createDivider(activity, p));
                listCard.addView(buildProviderRow(
                        activity, p, mediumTf, rtl, prov, prov.id.equals(defaultProvId),
                        () -> openProviderDetailPage(activity, sheet, p, mediumTf, rtl, prov.copy(), false,
                                main, dismissed, showToast, callbacks),
                        enabled -> {
                            AiConfig.State next = AiConfig.getMutableCopy();
                            AiProvider found = next.findProviderById(prov.id);
                            if (found != null) {
                                found.enabled = enabled;
                                AiConfig.saveState(next);
                                callbacks.onProviderToggled();
                            }
                        }));
            }
        }

        UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, listCard,
                "+ " + Translator.get(Keys.AiAddProvider), p.tokens.accentText, true,
                () -> openProviderDetailPage(
                        activity, sheet, p, mediumTf, rtl,
                        AiProvider.createBlank(AiConfig.generateProviderId(), AiProtocol.OPENAI_RESPONSES), true,
                        main, dismissed, showToast, callbacks));

        page.addView(listCard, UiSheetComponents.matchWrap());
    }

    private static View buildProviderRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiProvider prov,
            boolean isDefaultProvider,
            Runnable onOpen,
            Consumer<Boolean> onToggleEnabled) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 56));
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(activity);
        title.setText(prov.name + (isDefaultProvider ? "  \u2605" : ""));
        title.setTextColor(prov.enabled ? p.textPrimary : p.textMuted);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        title.setTypeface(mediumTf);
        title.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        title.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(title, UiSheetComponents.matchWrap());

        int keyCount = prov.getApiKeyPool().size();
        String authBit = prov.isLocalEndpoint()
                ? "Local"
                : (keyCount > 0 ? (keyCount == 1 ? "Key OK" : keyCount + " keys") : "No key");
        String modelCountLabel = String.format(Locale.US,
                Translator.get(Keys.AiModelCount), prov.getEnabledModels().size());
        TextView sub = new TextView(activity);
        sub.setText(modelCountLabel + "  \u00B7  " + prov.resolveProtocol().displayName + "  \u00B7  " + authBit);
        sub.setTextColor(p.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        sub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        sub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams subLp = UiSheetComponents.matchWrap();
        subLp.topMargin = AndroidHelpers.dp(activity, 2);
        textCol.addView(sub, subLp);

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, prov.enabled, p);
        FrameLayout swHolder = AiPlatformSheet.wrapSwitchTouchTarget(activity, sw, v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            title.setTextColor(next ? p.textPrimary : p.textMuted);
            onToggleEnabled.accept(next);
        });

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            swLp.rightMargin = AndroidHelpers.dp(activity, 10);
            row.addView(swHolder, swLp);
            row.addView(textCol, tLp);
        } else {
            swLp.leftMargin = AndroidHelpers.dp(activity, 10);
            row.addView(textCol, tLp);
            row.addView(swHolder, swLp);
        }
        row.setOnClickListener(v -> onOpen.run());
        return row;
    }

    static void openProviderDetailPage(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiProvider draft,
            boolean isNew,
            Handler main,
            AtomicBoolean dismissed,
            BiConsumer<String, Boolean> showToast,
            AiPlatformSheet.SheetCallbacks callbacks) {
        LinearLayout page = sheet.pushPage(
                Translator.get(isNew ? Keys.AiAddProvider : Keys.AiEditProvider), null);
        if (page == null) return;

        int padH = AndroidHelpers.dp(activity, 16);
        int errorColor = p.tokens.dangerRed;
        int successColor = p.tokens.successGreen;

        // Card 1: Connection & Credentials
        LinearLayout connCard = UiSheetComponents.createCard(activity, p);
        final String[] protoRef = new String[]{draft.protocol};
        final EditText[] urlEtRef = new EditText[1];
        final Runnable[] rebuildProtoRef = new Runnable[1];
        final EditText[] nameEtHolder = new EditText[1];
        if (isNew) {
            AiPlatformSheet.addFieldLabel(activity, p, mediumTf, rtl, connCard,
                    Translator.get(Keys.AiQuickPresetsLabel), padH, AndroidHelpers.dp(activity, 14));
            UiWrapFlowLayout presetGroup = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
            String[][] presets = {
                    {"OpenAI", AiProtocol.OPENAI_RESPONSES.id, "https://api.openai.com/v1"},
                    {"DeepSeek", AiProtocol.OPENAI_CHAT_COMPLETIONS.id, "https://api.deepseek.com/v1"},
                    {"OpenRouter", AiProtocol.OPENAI_CHAT_COMPLETIONS.id, "https://openrouter.ai/api/v1"},
                    {"Groq", AiProtocol.OPENAI_CHAT_COMPLETIONS.id, "https://api.groq.com/openai/v1"},
                    {"Anthropic", AiProtocol.ANTHROPIC.id, "https://api.anthropic.com/v1"},
                    {"Gemini", AiProtocol.GEMINI_NATIVE.id, "https://generativelanguage.googleapis.com/v1beta"},
                    {"Ollama", AiProtocol.OPENAI_CHAT_COMPLETIONS.id, "http://127.0.0.1:11434/v1"}
            };
            for (String[] preset : presets) {
                TextView pChip = AiPlatformSheet.buildSelectChip(activity, p, mediumTf, preset[0], false);
                pChip.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (nameEtHolder[0] != null) nameEtHolder[0].setText(preset[0]);
                    protoRef[0] = preset[1];
                    if (urlEtRef[0] != null) urlEtRef[0].setText(preset[2]);
                    if (rebuildProtoRef[0] != null) rebuildProtoRef[0].run();
                });
                presetGroup.addView(pChip);
            }
            LinearLayout.LayoutParams prLp = UiSheetComponents.matchWrap();
            prLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 4));
            connCard.addView(presetGroup, prLp);
        }
        EditText nameEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiProviderName), draft.name, "OpenRouter / OpenAI / Ollama",
                InputType.TYPE_CLASS_TEXT, padH, AndroidHelpers.dp(activity, isNew ? 8 : 14));
        nameEtHolder[0] = nameEt;

        AiPlatformSheet.addFieldLabel(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiProtocolLabel), padH, AndroidHelpers.dp(activity, 10));
        LinearLayout protoWrap = new LinearLayout(activity);
        protoWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams pwLp = UiSheetComponents.matchWrap();
        pwLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 6));
        connCard.addView(protoWrap, pwLp);
        rebuildProtoRef[0] = () -> {
            protoWrap.removeAllViews();
            UiWrapFlowLayout group = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
            for (AiProtocol pr : AiProtocol.values()) {
                boolean sel = pr.id.equals(protoRef[0]);
                TextView chip = AiPlatformSheet.buildSelectChip(activity, p, mediumTf, pr.displayName, sel);
                chip.setOnClickListener(v -> {
                    if (!pr.id.equals(protoRef[0])) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    protoRef[0] = pr.id;
                    if (urlEtRef[0] != null && AiProtocol.isAnyDefaultBaseUrl(urlEtRef[0].getText().toString())) {
                        urlEtRef[0].setText(pr.defaultBaseUrl);
                    }
                    rebuildProtoRef[0].run();
                });
                group.addView(chip);
            }
            protoWrap.addView(group, UiSheetComponents.matchWrap());
        };
        rebuildProtoRef[0].run();

        EditText urlEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiBaseUrlLabel), draft.baseUrl, AiProtocol.OPENAI_RESPONSES.defaultBaseUrl,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, padH, AndroidHelpers.dp(activity, 10));
        urlEtRef[0] = urlEt;

        final String lockedApiKeys = AiKeyStore.isProtected(draft.apiKeys) ? draft.apiKeys : null;
        final String lockedHeaders = AiKeyStore.isProtected(draft.extraHeadersJson) ? draft.extraHeadersJson : null;

        EditText keysEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiApiKeysLabel), lockedApiKeys != null ? "" : draft.apiKeys,
                Translator.get(Keys.AiApiKeysHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                padH, AndroidHelpers.dp(activity, 10));
        keysEt.setMinLines(1);
        keysEt.setMaxLines(3);
        keysEt.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        keysEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        keysEt.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());

        final boolean[] keysVisible = {false};
        TextView keysVisToggle = new TextView(activity);
        keysVisToggle.setText(Translator.get(Keys.BottomTabsShow));
        keysVisToggle.setTextColor(p.accentBlue);
        keysVisToggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        keysVisToggle.setTypeface(mediumTf);
        keysVisToggle.setPadding(AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 4),
                AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 4));
        keysVisToggle.setBackground(UiDesign.createCardDrawable(p, AndroidHelpers.dp(activity, 8)));
        UiDesign.attachPressScale(keysVisToggle);
        keysVisToggle.setOnClickListener(v -> {
            keysVisible[0] = !keysVisible[0];
            int selStart = keysEt.getSelectionStart();
            int selEnd = keysEt.getSelectionEnd();
            keysEt.setTransformationMethod(keysVisible[0]
                    ? null
                    : android.text.method.PasswordTransformationMethod.getInstance());
            if (selStart >= 0 && selEnd >= 0) {
                keysEt.setSelection(selStart, selEnd);
            }
            keysVisToggle.setText(Translator.get(keysVisible[0] ? Keys.BottomTabsHide : Keys.BottomTabsShow));
        });
        LinearLayout.LayoutParams kvtLp = UiSheetComponents.wrapWrap();
        kvtLp.gravity = rtl ? Gravity.LEFT : Gravity.RIGHT;
        kvtLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 4));
        connCard.addView(keysVisToggle, kvtLp);

        EditText headersEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiExtraHeadersLabel), lockedHeaders != null ? "" : draft.extraHeadersJson,
                "{\"HTTP-Referer\":\"https://example.com\"}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, AndroidHelpers.dp(activity, 10));
        headersEt.setMinLines(1);
        headersEt.setMaxLines(3);
        headersEt.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        headersEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams padBottom = (LinearLayout.LayoutParams) headersEt.getLayoutParams();
        padBottom.bottomMargin = AndroidHelpers.dp(activity, 14);
        headersEt.setLayoutParams(padBottom);

        LinearLayout.LayoutParams ccLp = UiSheetComponents.matchWrap();
        ccLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(connCard, ccLp);

        // Card 2: Managed Models List (1 -> N)
        LinearLayout modelsCard = UiSheetComponents.createCard(activity, p);
        modelsCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiModelsSection),
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_SPARKLES));

        // Sync /models button + Quick Add Model ID row
        LinearLayout addRow = new LinearLayout(activity);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arLp = UiSheetComponents.matchWrap();
        arLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 8));

        EditText manualModelEt = AiPlatformSheet.createInlineInput(
                activity, p, rtl, Translator.get(Keys.AiAddManualModelHint));
        manualModelEt.setSingleLine(true);
        manualModelEt.setImeOptions(EditorInfo.IME_ACTION_DONE);
        addRow.addView(manualModelEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView addManualBtn = AiPlatformSheet.buildPrimaryButton(activity, p, mediumTf, "+");
        addManualBtn.setMinimumWidth(AndroidHelpers.dp(activity, 44));
        LinearLayout.LayoutParams amLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        amLp.setMarginStart(AndroidHelpers.dp(activity, 8));
        addRow.addView(addManualBtn, amLp);
        modelsCard.addView(addRow, arLp);

        TextView syncBtn = AiPlatformSheet.buildTintedAccentButton(
                activity, p, mediumTf, Translator.get(Keys.AiSyncModels));
        LinearLayout.LayoutParams sbLp = UiSheetComponents.matchWrap();
        sbLp.setMargins(padH, 0, padH, AndroidHelpers.dp(activity, 10));
        modelsCard.addView(syncBtn, sbLp);

        LinearLayout modelsListBox = new LinearLayout(activity);
        modelsListBox.setOrientation(LinearLayout.VERTICAL);
        modelsCard.addView(modelsListBox, UiSheetComponents.matchWrap());

        LinearLayout.LayoutParams mcLp = UiSheetComponents.matchWrap();
        mcLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(modelsCard, mcLp);

        // Live mutable working copy of provider models while editing
        Runnable[] rebuildModelsRef = new Runnable[1];
        rebuildModelsRef[0] = () -> {
            modelsListBox.removeAllViews();
            if (draft.models.isEmpty()) {
                TextView empty = new TextView(activity);
                empty.setText(Translator.get(Keys.AiAddManualModelHint));
                empty.setTextColor(p.textMuted);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                empty.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                empty.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                empty.setPadding(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 12));
                modelsListBox.addView(empty, UiSheetComponents.matchWrap());
                return;
            }
            for (int i = 0; i < draft.models.size(); i++) {
                final AiModelEntry m = draft.models.get(i);
                modelsListBox.addView(UiSheetComponents.createDivider(activity, p));
                modelsListBox.addView(buildManagedModelRow(
                        activity, p, mediumTf, rtl, m,
                        () -> openModelDetailPage(activity, sheet, p, mediumTf, rtl, m.copy(),
                                updated -> {
                                    draft.upsertModel(updated);
                                    rebuildModelsRef[0].run();
                                },
                                () -> {
                                    draft.removeModel(m.id);
                                    rebuildModelsRef[0].run();
                                }),
                        en -> m.enabled = en));
            }
        };
        rebuildModelsRef[0].run();

        Runnable doAddManual = () -> {
            String raw = manualModelEt.getText() != null ? manualModelEt.getText().toString().trim() : "";
            if (raw.isEmpty()) return;
            manualModelEt.setText("");
            if (draft.findModel(raw) == null) {
                draft.upsertModel(AiModelEntry.create(raw));
                rebuildModelsRef[0].run();
            }
        };
        addManualBtn.setOnClickListener(v -> doAddManual.run());
        manualModelEt.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                doAddManual.run();
                return true;
            }
            return false;
        });

        Supplier<AiProvider> readDraft = () -> {
            AiProvider out = draft.copy();
            out.name = nameEt.getText().toString().trim();
            out.protocol = protoRef[0];
            out.baseUrl = urlEt.getText().toString().trim();
            String enteredKeys = keysEt.getText().toString().trim();
            out.apiKeys = (enteredKeys.isEmpty() && lockedApiKeys != null) ? lockedApiKeys : enteredKeys;
            String enteredHeaders = headersEt.getText().toString().trim();
            out.extraHeadersJson = (enteredHeaders.isEmpty() && lockedHeaders != null) ? lockedHeaders : enteredHeaders;
            out.normalize();
            return out;
        };

        // Sync /models multi-select catalog
        syncBtn.setOnClickListener(v -> {
            AiProvider snapshot = readDraft.get();
            syncBtn.setEnabled(false);
            syncBtn.setText(Translator.get(Keys.AiFetchingModels));
            AiPlatformSheet.IO_EXECUTOR.execute(() -> {
                try {
                    List<AiModelEntry> discovered = AiHttpClient.fetchModels(snapshot, true);
                    main.post(() -> {
                        if (dismissed.get()) return;
                        syncBtn.setEnabled(true);
                        syncBtn.setText(Translator.get(Keys.AiSyncModels));
                        if (discovered.isEmpty()) {
                            showToast.accept(Translator.get(Keys.AiModelsFailed), true);
                            return;
                        }
                        showToast.accept(String.format(Locale.getDefault(),
                                Translator.get(Keys.AiModelsLoaded), discovered.size()), false);
                        openSyncModelsMultiSelectPage(activity, sheet, p, mediumTf, rtl, main, draft, discovered,
                                () -> rebuildModelsRef[0].run());
                    });
                } catch (Throwable err) {
                    main.post(() -> {
                        if (dismissed.get()) return;
                        syncBtn.setEnabled(true);
                        syncBtn.setText(Translator.get(Keys.AiSyncModels));
                        String msg = err.getMessage() != null ? err.getMessage() : Translator.get(Keys.AiModelsFailed);
                        showToast.accept(msg, true);
                    });
                }
            });
        });

        // Card 3: Test, Save, and optional Delete Provider
        LinearLayout actionCard = UiSheetComponents.createCard(activity, p);
        TextView testStatusTv = new TextView(activity);
        testStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        testStatusTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        testStatusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        testStatusTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams tsLp = UiSheetComponents.matchWrap();
        tsLp.setMargins(padH, AndroidHelpers.dp(activity, 12), padH, 0);
        actionCard.addView(testStatusTv, tsLp);

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = UiSheetComponents.matchWrap();
        brLp.setMargins(padH, AndroidHelpers.dp(activity, 12), padH, AndroidHelpers.dp(activity, 12));

        TextView testBtn = AiPlatformSheet.buildTintedAccentButton(
                activity, p, mediumTf, Translator.get(Keys.AiTestConnection));
        TextView saveBtn = AiPlatformSheet.buildPrimaryButton(
                activity, p, mediumTf, Translator.get(Keys.AiSaveProfile));

        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.setMarginEnd(AndroidHelpers.dp(activity, 10));
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btnRow.addView(testBtn, b1Lp);
        btnRow.addView(saveBtn, b2Lp);
        actionCard.addView(btnRow, brLp);

        if (!isNew) {
            UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, actionCard,
                    Translator.get(Keys.AiDeleteProvider), errorColor, true, () -> {
                        String provLabel = !TextUtils.isEmpty(draft.name) ? draft.name : draft.id;
                        AiPlatformSheet.confirmDelete(
                                activity,
                                Translator.get(Keys.AiDeleteProvider),
                                provLabel,
                                Translator.get(Keys.AiDeleteProvider),
                                () -> {
                                    AiConfig.State st = AiConfig.getMutableCopy();
                                    st.providers.removeIf(item -> item.id.equals(draft.id));
                                    AiConfig.saveState(st);
                                    sheet.popPage();
                                    callbacks.onDataMutated();
                                });
                    });
        }
        page.addView(actionCard, UiSheetComponents.matchWrap());

        testBtn.setOnClickListener(v -> {
            AiProvider snapshot = readDraft.get();
            testBtn.setEnabled(false);
            testStatusTv.setVisibility(View.VISIBLE);
            testStatusTv.setTextColor(p.textSecondary);
            testStatusTv.setText("...");
            AiPlatformSheet.IO_EXECUTOR.execute(() -> {
                AiHttpClient.TestResult res = AiHttpClient.testConnection(snapshot, "");
                main.post(() -> {
                    if (dismissed.get()) return;
                    testBtn.setEnabled(true);
                    if (res.ok) {
                        testStatusTv.setTextColor(successColor);
                        testStatusTv.setText(String.format(Locale.getDefault(),
                                Translator.get(Keys.AiTestSuccess), res.latencyMs, res.preview));
                    } else {
                        testStatusTv.setTextColor(errorColor);
                        testStatusTv.setText(Translator.get(Keys.AiTestFailed) + ": " + res.error);
                    }
                });
            });
        });

        saveBtn.setOnClickListener(v -> {
            String pendingManual = manualModelEt.getText() != null ? manualModelEt.getText().toString().trim() : "";
            if (!pendingManual.isEmpty() && draft.findModel(pendingManual) == null) {
                draft.upsertModel(AiModelEntry.create(pendingManual));
            }
            AiProvider saved = readDraft.get();
            AiConfig.State st = AiConfig.getMutableCopy();
            boolean replaced = false;
            for (int i = 0; i < st.providers.size(); i++) {
                if (st.providers.get(i).id.equals(saved.id)) {
                    st.providers.set(i, saved);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                st.providers.add(saved);
            }
            AiConfig.saveState(st);
            sheet.popPage();
            callbacks.onDataMutated();
        });
    }

    private static View buildManagedModelRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiModelEntry m,
            Runnable onEdit,
            Consumer<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 52));
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(activity);
        title.setText(m.getEffectiveName());
        title.setTextColor(m.enabled ? p.textPrimary : p.textMuted);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        title.setTypeface(mediumTf);
        title.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        title.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        col.addView(title, UiSheetComponents.matchWrap());

        List<String> metaParts = new ArrayList<>();
        if (!m.displayName.isEmpty() && !m.displayName.equals(m.id)) {
            metaParts.add(m.id);
        }
        if (!AiModelEntry.REASONING_AUTO.equals(m.reasoningMode)) {
            metaParts.add("Reasoning: " + m.reasoningMode);
        }
        if (m.temperature != null) {
            metaParts.add("Temp " + m.temperature);
        }
        if (m.maxTokens != null) {
            metaParts.add("Max " + m.maxTokens);
        }
        if (!metaParts.isEmpty()) {
            TextView sub = new TextView(activity);
            sub.setText(TextUtils.join(" \u00B7 ", metaParts));
            sub.setTextColor(p.textSecondary);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            sub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            col.addView(sub, UiSheetComponents.matchWrap());
        }

        if (m.capabilities != null && !m.capabilities.isEmpty()) {
            UiWrapFlowLayout caps = new UiWrapFlowLayout(activity, 5f, 4f, rtl);
            for (String cap : m.capabilities) {
                caps.addView(AiModelPickerPage.buildCapabilityBadge(activity, p, cap));
            }
            LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
            cLp.topMargin = AndroidHelpers.dp(activity, 4);
            col.addView(caps, cLp);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, m.enabled, p);
        FrameLayout swHolder = AiPlatformSheet.wrapSwitchTouchTarget(activity, sw, v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            title.setTextColor(next ? p.textPrimary : p.textMuted);
            onToggle.accept(next);
        });

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            swLp.rightMargin = AndroidHelpers.dp(activity, 8);
            row.addView(swHolder, swLp);
            row.addView(col, tLp);
        } else {
            swLp.leftMargin = AndroidHelpers.dp(activity, 8);
            row.addView(col, tLp);
            row.addView(swHolder, swLp);
        }
        row.setOnClickListener(v -> onEdit.run());
        return row;
    }

    private static void openSyncModelsMultiSelectPage(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            Handler main,
            AiProvider draft,
            List<AiModelEntry> discovered,
            Runnable onApplied) {
        final Runnable[] pendingRenderHolder = new Runnable[1];
        LinearLayout page = sheet.pushPage(Translator.get(Keys.AiSyncModelsTitle), () -> {
            if (pendingRenderHolder[0] != null) main.removeCallbacks(pendingRenderHolder[0]);
        });
        if (page == null) return;

        final Map<String, AiModelEntry> discoveredById = new LinkedHashMap<>();
        for (AiModelEntry e : discovered) {
            discoveredById.put(e.id, e);
        }
        final Set<String> selectedIds = new LinkedHashSet<>();
        for (AiModelEntry existing : draft.models) {
            if (existing != null && !existing.id.isEmpty()) {
                selectedIds.add(existing.id);
            }
        }

        // Apply button bar at top for instant reach
        TextView applyBtn = AiPlatformSheet.buildPrimaryButton(activity, p, mediumTf,
                String.format(Locale.US, Translator.get(Keys.AiSyncModelsApply), selectedIds.size()));
        LinearLayout.LayoutParams aLp = UiSheetComponents.matchWrap();
        aLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(applyBtn, aLp);

        EditText searchEt = AiPlatformSheet.createInlineInput(
                activity, p, rtl, Translator.get(Keys.AiSearchModelsHint));
        searchEt.setSingleLine(true);
        LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
        sLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(searchEt, sLp);

        LinearLayout listCard = UiSheetComponents.createCard(activity, p);
        page.addView(listCard, UiSheetComponents.matchWrap());

        Runnable updateApplyLabel = () -> applyBtn.setText(
                String.format(Locale.US, Translator.get(Keys.AiSyncModelsApply), selectedIds.size()));

        Runnable renderList = () -> {
            String q = searchEt.getText() != null
                    ? searchEt.getText().toString().trim().toLowerCase(Locale.US) : "";
            listCard.removeAllViews();
            int shown = 0;
            int totalMatched = 0;
            for (AiModelEntry entry : discovered) {
                if (!q.isEmpty()
                        && !entry.id.toLowerCase(Locale.US).contains(q)
                        && !entry.displayName.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                totalMatched++;
                if (shown >= SYNC_MODELS_PAGE_LIMIT) continue;

                if (shown > 0) listCard.addView(UiSheetComponents.createDivider(activity, p));
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setMinimumHeight(AndroidHelpers.dp(activity, 48));
                row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11),
                        AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11));
                row.setBackground(UiDesign.createRowRipple(p.ripple));

                boolean checked = selectedIds.contains(entry.id);
                TextView t = new TextView(activity);
                t.setText((checked ? "\u2713  " : "") + entry.getEffectiveName());
                t.setTextColor(checked ? p.tokens.accentText : p.textPrimary);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                t.setTypeface(checked ? mediumTf : Typeface.DEFAULT);
                t.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                row.addView(t, UiSheetComponents.matchWrap());

                if (!entry.displayName.isEmpty() && !entry.displayName.equals(entry.id)) {
                    TextView sub = new TextView(activity);
                    sub.setText(entry.id);
                    sub.setTextColor(p.textSecondary);
                    sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    sub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    sub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    LinearLayout.LayoutParams subLp = UiSheetComponents.matchWrap();
                    subLp.topMargin = AndroidHelpers.dp(activity, 2);
                    row.addView(sub, subLp);
                }
                if (entry.capabilities != null && !entry.capabilities.isEmpty()) {
                    UiWrapFlowLayout caps = new UiWrapFlowLayout(activity, 5f, 4f, rtl);
                    for (String cap : entry.capabilities) {
                        caps.addView(AiModelPickerPage.buildCapabilityBadge(activity, p, cap));
                    }
                    LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
                    cLp.topMargin = AndroidHelpers.dp(activity, 4);
                    row.addView(caps, cLp);
                }

                row.setOnClickListener(v -> {
                    boolean nowSel;
                    if (selectedIds.contains(entry.id)) {
                        selectedIds.remove(entry.id);
                        nowSel = false;
                    } else {
                        selectedIds.add(entry.id);
                        nowSel = true;
                    }
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    t.setText((nowSel ? "\u2713  " : "") + entry.getEffectiveName());
                    t.setTextColor(nowSel ? p.tokens.accentText : p.textPrimary);
                    t.setTypeface(nowSel ? mediumTf : Typeface.DEFAULT);
                    updateApplyLabel.run();
                });
                listCard.addView(row, UiSheetComponents.matchWrap());
                shown++;
            }

            if (totalMatched == 0) {
                TextView empty = new TextView(activity);
                empty.setText(Translator.get(Keys.SearchNoResults));
                empty.setTextColor(p.textSecondary);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 16),
                        AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 16));
                listCard.addView(empty, UiSheetComponents.matchWrap());
            } else if (totalMatched > SYNC_MODELS_PAGE_LIMIT) {
                listCard.addView(UiSheetComponents.createDivider(activity, p));
                TextView more = new TextView(activity);
                more.setText("+" + (totalMatched - SYNC_MODELS_PAGE_LIMIT) + " (" + Translator.get(Keys.AiSearchModelsHint) + ")");
                more.setTextColor(p.textMuted);
                more.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                more.setGravity(Gravity.CENTER);
                more.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10),
                        AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12));
                listCard.addView(more, UiSheetComponents.matchWrap());
            }
        };
        pendingRenderHolder[0] = renderList;
        renderList.run();

        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                main.removeCallbacks(renderList);
                main.postDelayed(renderList, SEARCH_DEBOUNCE_MS);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                main.removeCallbacks(renderList);
            }
        });

        applyBtn.setOnClickListener(v -> {
            main.removeCallbacks(renderList);
            List<AiModelEntry> merged = new ArrayList<>();
            for (String id : selectedIds) {
                AiModelEntry existing = draft.findModel(id);
                if (existing != null) {
                    AiModelEntry copy = existing.copy();
                    AiModelEntry disc = discoveredById.get(id);
                    if (disc != null && disc.capabilities != null) {
                        for (String cap : disc.capabilities) {
                            copy.setCapability(cap, true);
                        }
                    }
                    merged.add(copy);
                } else {
                    AiModelEntry disc = discoveredById.get(id);
                    merged.add(disc != null ? disc.copy() : AiModelEntry.create(id));
                }
            }
            draft.models = merged;
            draft.normalize();
            sheet.popPage();
            if (onApplied != null) onApplied.run();
        });
    }

    private static void openModelDetailPage(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiModelEntry draft,
            Consumer<AiModelEntry> onSave,
            Runnable onRemove) {
        LinearLayout page = sheet.pushPage(Translator.get(Keys.AiEditModel), null);
        if (page == null) return;

        int padH = AndroidHelpers.dp(activity, 16);

        LinearLayout card = UiSheetComponents.createCard(activity, p);

        TextView idBadge = new TextView(activity);
        idBadge.setText(draft.id);
        idBadge.setTextColor(p.tokens.accentText);
        idBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        idBadge.setTypeface(Typeface.MONOSPACE);
        idBadge.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        idBadge.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams idLp = UiSheetComponents.matchWrap();
        idLp.setMargins(padH, AndroidHelpers.dp(activity, 14), padH, 0);
        card.addView(idBadge, idLp);

        EditText displayEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiModelDisplayName), draft.displayName, draft.id,
                InputType.TYPE_CLASS_TEXT, padH, AndroidHelpers.dp(activity, 10));

        // Explicit Capability Tags
        AiPlatformSheet.addFieldLabel(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiModelCapabilities), padH, AndroidHelpers.dp(activity, 12));
        LinearLayout capWrap = new LinearLayout(activity);
        capWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cwLp = UiSheetComponents.matchWrap();
        cwLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 6));
        card.addView(capWrap, cwLp);

        Runnable[] rebuildCapsRef = new Runnable[1];
        rebuildCapsRef[0] = () -> {
            capWrap.removeAllViews();
            UiWrapFlowLayout grp = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
            for (String cap : AiModelEntry.ALL_CAPABILITIES) {
                boolean active = draft.hasCapability(cap);
                TextView ch = AiPlatformSheet.buildSelectChip(
                        activity, p, mediumTf, AiModelPickerPage.formatCapabilityLabel(cap), active);
                ch.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    draft.setCapability(cap, !draft.hasCapability(cap));
                    rebuildCapsRef[0].run();
                });
                grp.addView(ch);
            }
            capWrap.addView(grp, UiSheetComponents.matchWrap());
        };
        rebuildCapsRef[0].run();

        // Reasoning Mode (per-model default; Auto omits from wire)
        AiPlatformSheet.addFieldLabel(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiReasoningLabel), padH, AndroidHelpers.dp(activity, 10));
        final String[] reasonRef = new String[]{draft.reasoningMode};
        LinearLayout reasonWrap = AiPlatformSheet.buildReasoningChipGroup(activity, p, mediumTf, rtl, reasonRef);
        LinearLayout.LayoutParams rwLp = UiSheetComponents.matchWrap();
        rwLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 6));
        card.addView(reasonWrap, rwLp);

        // Temperature & Max Tokens overrides (blank = Auto / SDK default)
        EditText[] numEts = AiPlatformSheet.addTempAndMaxTokensRow(
                activity, p, mediumTf, rtl, card, draft.temperature, draft.maxTokens, padH);
        EditText tempEt = numEts[0];
        EditText maxEt = numEts[1];

        LinearLayout btnBar = new LinearLayout(activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);
        LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
        bLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 16));

        TextView rmBtn = AiPlatformSheet.buildDangerButton(
                activity, p, mediumTf, Translator.get(Keys.AiDeleteAction));
        rmBtn.setOnClickListener(v -> {
            sheet.popPage();
            if (onRemove != null) onRemove.run();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMarginEnd(AndroidHelpers.dp(activity, 8));
        btnBar.addView(rmBtn, rlp);

        TextView saveBtn = AiPlatformSheet.buildPrimaryButton(
                activity, p, mediumTf, Translator.get(Keys.AiSaveProfile));
        saveBtn.setOnClickListener(v -> {
            draft.displayName = displayEt.getText() != null ? displayEt.getText().toString().trim() : "";
            draft.reasoningMode = reasonRef[0];
            draft.temperature = AiPlatformSheet.parseOptionalFloat(tempEt);
            draft.maxTokens = AiPlatformSheet.parseOptionalInt(maxEt);
            draft.normalize();
            sheet.popPage();
            if (onSave != null) onSave.accept(draft);
        });
        btnBar.addView(saveBtn);
        card.addView(btnBar, bLp);

        page.addView(card, UiSheetComponents.matchWrap());
    }
}
