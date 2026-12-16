package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.text.InputType;
import android.text.TextUtils;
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

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiKeyStore;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Provider editor and per-model settings sub-pages extracted from {@link AiProvidersTabPage}.
 * Keeps routine onboarding concise by collapsing Protocol &amp; Extra Headers behind an expandable
 * Advanced section and prompting to fetch models if a new provider is saved with 0 models.
 */
final class AiProviderEditorPage {

    private AiProviderEditorPage() {}

    static void open(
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
            AiSettingsSheet.SheetCallbacks callbacks) {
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
        final TextView[] advToggleLabelRef = new TextView[1];
        final EditText[] nameEtHolder = new EditText[1];

        if (isNew) {
            AiSettingsSheet.addFieldLabel(activity, p, mediumTf, rtl, connCard,
                    Translator.get(Keys.AiQuickPresetsLabel), padH, AndroidHelpers.dp(activity, 14));
            UiWrapFlowLayout presetGroup = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
            for (String[] preset : AiProvidersTabPage.PRESETS) {
                boolean matched = preset[0].equalsIgnoreCase(draft.name);
                TextView pChip = AiSettingsSheet.buildSelectChip(activity, p, mediumTf, preset[0], matched);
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

        EditText nameEt = AiSettingsSheet.addLabeledField(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiProviderName), draft.name, "OpenRouter / OpenAI / Ollama",
                InputType.TYPE_CLASS_TEXT, padH, AndroidHelpers.dp(activity, isNew ? 8 : 14));
        nameEtHolder[0] = nameEt;

        EditText urlEt = AiSettingsSheet.addLabeledField(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiBaseUrlLabel), draft.baseUrl, AiProtocol.OPENAI_RESPONSES.defaultBaseUrl,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, padH, AndroidHelpers.dp(activity, 10));
        urlEtRef[0] = urlEt;

        final String lockedApiKeys = AiKeyStore.isProtected(draft.apiKeys) ? draft.apiKeys : null;
        final String lockedHeaders = AiKeyStore.isProtected(draft.extraHeadersJson) ? draft.extraHeadersJson : null;

        EditText keysEt = AiSettingsSheet.addSecretField(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiApiKeysLabel),
                lockedApiKeys != null ? "" : draft.apiKeys,
                Translator.get(Keys.AiApiKeysHint),
                true, padH, AndroidHelpers.dp(activity, 10));

        // Collapsible Advanced section (API Format + Extra Headers)
        boolean startAdvExpanded = !TextUtils.isEmpty(draft.extraHeadersJson)
                || (!isNew && !AiProtocol.isAnyDefaultBaseUrl(draft.baseUrl));
        final boolean[] advExpanded = {startAdvExpanded};

        LinearLayout advToggleRow = new LinearLayout(activity);
        advToggleRow.setOrientation(LinearLayout.HORIZONTAL);
        advToggleRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        advToggleRow.setGravity(Gravity.CENTER_VERTICAL);
        advToggleRow.setMinimumHeight(AndroidHelpers.dp(activity, 44));
        advToggleRow.setPadding(padH, AndroidHelpers.dp(activity, 8), padH, AndroidHelpers.dp(activity, 8));
        advToggleRow.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView advToggleTv = new TextView(activity);
        advToggleTv.setTextColor(p.tokens.accentText);
        advToggleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        advToggleTv.setTypeface(mediumTf);
        advToggleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        advToggleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        advToggleLabelRef[0] = advToggleTv;
        advToggleRow.addView(advToggleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams atLp = UiSheetComponents.matchWrap();
        atLp.topMargin = AndroidHelpers.dp(activity, 6);
        connCard.addView(advToggleRow, atLp);

        LinearLayout advSection = new LinearLayout(activity);
        advSection.setOrientation(LinearLayout.VERTICAL);
        advSection.setVisibility(advExpanded[0] ? View.VISIBLE : View.GONE);

        AiSettingsSheet.addFieldLabel(activity, p, mediumTf, rtl, advSection,
                Translator.get(Keys.AiProtocolLabel), padH, AndroidHelpers.dp(activity, 4));
        LinearLayout protoWrap = new LinearLayout(activity);
        protoWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams pwLp = UiSheetComponents.matchWrap();
        pwLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 6));
        advSection.addView(protoWrap, pwLp);

        Runnable syncAdvLabel = () -> {
            String protoName = AiProtocol.fromId(protoRef[0]).displayName;
            String arrow = advExpanded[0] ? "\u25B4" : "\u25BE";
            advToggleTv.setText(Translator.get(Keys.AiProtocolLabel) + ": " + protoName + "  " + arrow);
        };

        rebuildProtoRef[0] = () -> {
            protoWrap.removeAllViews();
            UiWrapFlowLayout group = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
            for (AiProtocol pr : AiProtocol.values()) {
                boolean sel = pr.id.equals(protoRef[0]);
                TextView chip = AiSettingsSheet.buildSelectChip(activity, p, mediumTf, pr.displayName, sel);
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
            syncAdvLabel.run();
        };
        rebuildProtoRef[0].run();

        EditText headersEt = AiSettingsSheet.addLabeledField(activity, p, mediumTf, rtl, advSection,
                Translator.get(Keys.AiExtraHeadersLabel),
                lockedHeaders != null ? "" : draft.extraHeadersJson,
                "{\"HTTP-Referer\":\"https://example.com\"}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, AndroidHelpers.dp(activity, 8));
        headersEt.setMinLines(1);
        headersEt.setMaxLines(3);
        headersEt.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        headersEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams padBottom = (LinearLayout.LayoutParams) headersEt.getLayoutParams();
        padBottom.bottomMargin = AndroidHelpers.dp(activity, 14);
        headersEt.setLayoutParams(padBottom);

        advToggleRow.setOnClickListener(v -> {
            advExpanded[0] = !advExpanded[0];
            advSection.setVisibility(advExpanded[0] ? View.VISIBLE : View.GONE);
            syncAdvLabel.run();
        });
        connCard.addView(advSection, UiSheetComponents.matchWrap());

        LinearLayout.LayoutParams ccLp = UiSheetComponents.matchWrap();
        ccLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(connCard, ccLp);

        // Card 2: Managed Models List (1 -> N)
        LinearLayout modelsCard = UiSheetComponents.createCard(activity, p);
        modelsCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiModelsSection),
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_SPARKLES));

        LinearLayout addRow = new LinearLayout(activity);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arLp = UiSheetComponents.matchWrap();
        arLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 8));

        EditText manualModelEt = UiSheetComponents.createInput(
                activity, p, rtl, Translator.get(Keys.AiAddManualModelHint));
        manualModelEt.setSingleLine(true);
        manualModelEt.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        manualModelEt.setImeOptions(EditorInfo.IME_ACTION_DONE);
        addRow.addView(manualModelEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView addManualBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, "+", UiSheetComponents.BUTTON_PRIMARY);
        addManualBtn.setMinimumWidth(AndroidHelpers.dp(activity, 44));
        LinearLayout.LayoutParams amLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        amLp.setMarginStart(AndroidHelpers.dp(activity, 8));
        addRow.addView(addManualBtn, amLp);
        modelsCard.addView(addRow, arLp);

        TextView syncBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.AiSyncModels), UiSheetComponents.BUTTON_ACCENT_SOFT);
        LinearLayout.LayoutParams sbLp = UiSheetComponents.matchWrap();
        sbLp.setMargins(padH, 0, padH, AndroidHelpers.dp(activity, 10));
        modelsCard.addView(syncBtn, sbLp);

        LinearLayout modelsListBox = new LinearLayout(activity);
        modelsListBox.setOrientation(LinearLayout.VERTICAL);
        modelsCard.addView(modelsListBox, UiSheetComponents.matchWrap());

        LinearLayout.LayoutParams mcLp = UiSheetComponents.matchWrap();
        mcLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(modelsCard, mcLp);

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

        Runnable triggerSyncModels = () -> {
            AiProvider snapshot = readDraft.get();
            syncBtn.setEnabled(false);
            syncBtn.setText(Translator.get(Keys.AiFetchingModels));
            AiSettingsSheet.IO_EXECUTOR.execute(() -> {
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
                        showToast.accept(Translator.get(Keys.AiModelsLoaded, discovered.size()), false);
                        AiModelSyncPage.open(activity, sheet, p, mediumTf, rtl, main, draft, discovered,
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
        };
        syncBtn.setOnClickListener(v -> triggerSyncModels.run());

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

        TextView testBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.AiTestConnection), UiSheetComponents.BUTTON_ACCENT_SOFT);
        TextView saveBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.AiSaveProfile), UiSheetComponents.BUTTON_PRIMARY);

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
                        AiSettingsSheet.confirmDelete(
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
            testStatusTv.setText(Translator.get(Keys.AiThinking));
            AiSettingsSheet.IO_EXECUTOR.execute(() -> {
                AiHttpClient.TestResult res = AiHttpClient.testConnection(snapshot, "");
                main.post(() -> {
                    if (dismissed.get()) return;
                    testBtn.setEnabled(true);
                    if (res.ok) {
                        testStatusTv.setTextColor(successColor);
                        testStatusTv.setText(Translator.get(Keys.AiTestSuccess, res.latencyMs, res.preview));
                    } else {
                        testStatusTv.setTextColor(errorColor);
                        testStatusTv.setText(Translator.get(Keys.AiTestFailed) + ": " + res.error);
                    }
                });
            });
        });

        Runnable commitSave = () -> {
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
        };

        saveBtn.setOnClickListener(v -> {
            String pendingManual = manualModelEt.getText() != null ? manualModelEt.getText().toString().trim() : "";
            if (!pendingManual.isEmpty() && draft.findModel(pendingManual) == null) {
                draft.upsertModel(AiModelEntry.create(pendingManual));
                manualModelEt.setText("");
                rebuildModelsRef[0].run();
            }
            AiProvider candidate = readDraft.get();
            if (candidate.models.isEmpty() && candidate.isConnectionReady()) {
                new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.AiSyncModels))
                        .setMessage(Translator.get(Keys.AiAddManualModelHint))
                        .setPositiveButton(Translator.get(Keys.AiSyncModels), triggerSyncModels)
                        .setNegativeButton(Translator.get(Keys.AiSaveProfile), commitSave)
                        .show();
                return;
            }
            commitSave.run();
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
            metaParts.add(Translator.get(Keys.AiCapReasoning) + ": " + m.reasoningMode);
        }
        if (m.temperature != null) {
            metaParts.add(Translator.get(Keys.AiTemperatureLabel) + " " + m.temperature);
        }
        if (m.maxTokens != null) {
            metaParts.add(Translator.get(Keys.AiMaxTokensLabel) + " " + m.maxTokens);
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
        FrameLayout swHolder = AiSettingsSheet.wrapSwitchTouchTarget(activity, sw, v -> {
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

        EditText displayEt = AiSettingsSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiModelDisplayName), draft.displayName, draft.id,
                InputType.TYPE_CLASS_TEXT, padH, AndroidHelpers.dp(activity, 10));

        AiSettingsSheet.addFieldLabel(activity, p, mediumTf, rtl, card,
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
                TextView ch = AiSettingsSheet.buildSelectChip(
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

        AiSettingsSheet.addFieldLabel(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiReasoningLabel), padH, AndroidHelpers.dp(activity, 10));
        final String[] reasonRef = new String[]{draft.reasoningMode};
        LinearLayout reasonWrap = AiSettingsSheet.buildReasoningChipGroup(activity, p, mediumTf, rtl, reasonRef);
        LinearLayout.LayoutParams rwLp = UiSheetComponents.matchWrap();
        rwLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 6));
        card.addView(reasonWrap, rwLp);

        EditText[] numEts = AiSettingsSheet.addTempAndMaxTokensRow(
                activity, p, mediumTf, rtl, card, draft.temperature, draft.maxTokens, padH);
        EditText tempEt = numEts[0];
        EditText maxEt = numEts[1];

        LinearLayout btnBar = new LinearLayout(activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);
        LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
        bLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 16));

        TextView rmBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.AiDeleteAction), UiSheetComponents.BUTTON_DANGER);
        rmBtn.setOnClickListener(v -> AiSettingsSheet.confirmDelete(
                activity,
                Translator.get(Keys.AiDeleteAction),
                draft.getEffectiveName(),
                Translator.get(Keys.AiDeleteAction),
                () -> {
                    sheet.popPage();
                    if (onRemove != null) onRemove.run();
                }));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMarginEnd(AndroidHelpers.dp(activity, 8));
        btnBar.addView(rmBtn, rlp);

        TextView saveBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.AiSaveProfile), UiSheetComponents.BUTTON_PRIMARY);
        saveBtn.setOnClickListener(v -> {
            draft.displayName = displayEt.getText() != null ? displayEt.getText().toString().trim() : "";
            draft.reasoningMode = reasonRef[0];
            draft.temperature = AiSettingsSheet.parseOptionalFloat(tempEt);
            draft.maxTokens = AiSettingsSheet.parseOptionalInt(maxEt);
            draft.normalize();
            sheet.popPage();
            if (onSave != null) onSave.accept(draft);
        });
        btnBar.addView(saveBtn);
        card.addView(btnBar, bLp);

        page.addView(card, UiSheetComponents.matchWrap());
    }
}
