package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiExecutors;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiKeyStore;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Provider editor and per-model settings sub-pages extracted from {@link AiProvidersTabPage}.
 * Keeps routine onboarding concise by collapsing Protocol &amp; Extra Headers behind an expandable
 * Advanced section and prompting to fetch models if a new provider is saved with 0 models.
 */
final class AiProviderEditorPage {

    private AiProviderEditorPage() {}

    static void open(AiSettingsSheet.SettingsHost host, AiProvider draft, boolean isNew) {
        LinearLayout page = host.sheet.pushPage(
                Translator.get(isNew ? Keys.AiAddProvider : Keys.AiEditProvider), null);
        if (page == null) return;

        int padH = host.dp(16);
        int errorColor = host.p.tokens.dangerRed;
        int successColor = host.p.tokens.successGreen;

        // Card 1: Connection & Credentials
        LinearLayout connCard = UiSheetComponents.createCard(host.activity, host.p);
        final String[] protoRef = {draft.protocol};
        final EditText[] nameEtRef = new EditText[1];
        final EditText[] urlEtRef = new EditText[1];
        final Runnable[] syncProtoChipsRef = new Runnable[1];

        if (isNew) {
            AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, connCard,
                    Translator.get(Keys.AiQuickPresetsLabel), padH, host.dp(14));
            UiWrapFlowLayout presetGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
            List<TextView> presetChips = new ArrayList<>();
            for (AiProvidersTabPage.ProviderPreset preset : AiProvidersTabPage.PRESETS) {
                boolean matched = preset.name.equalsIgnoreCase(draft.name);
                TextView pChip = UiSheetComponents.createSelectChip(
                        host.activity, host.p, host.mediumTf, preset.name, matched);
                presetChips.add(pChip);
                pChip.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    for (int i = 0; i < AiProvidersTabPage.PRESETS.length; i++) {
                        UiSheetComponents.styleSelectChip(
                                host.activity, host.p, host.mediumTf,
                                presetChips.get(i), AiProvidersTabPage.PRESETS[i] == preset);
                    }
                    nameEtRef[0].setText(preset.name);
                    protoRef[0] = preset.protocol.id;
                    urlEtRef[0].setText(preset.baseUrl);
                    syncProtoChipsRef[0].run();
                });
                presetGroup.addView(pChip);
            }
            LinearLayout.LayoutParams prLp = UiSheetComponents.matchWrap();
            prLp.setMargins(padH, host.dp(4), padH, host.dp(4));
            connCard.addView(presetGroup, prLp);
        }

        EditText nameEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, connCard,
                Translator.get(Keys.AiProviderName), draft.name, "OpenRouter / OpenAI / Ollama",
                InputType.TYPE_CLASS_TEXT, padH, host.dp(isNew ? 8 : 14));
        nameEtRef[0] = nameEt;

        EditText urlEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, connCard,
                Translator.get(Keys.AiBaseUrlLabel), draft.baseUrl, AiProtocol.OPENAI_RESPONSES.defaultBaseUrl,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, padH, host.dp(10));
        urlEtRef[0] = urlEt;

        final String lockedApiKeys = AiKeyStore.isProtected(draft.apiKeys) ? draft.apiKeys : null;
        final String lockedHeaders = AiKeyStore.isProtected(draft.extraHeadersJson) ? draft.extraHeadersJson : null;

        EditText keysEt = AiSettingsSheet.addSecretField(host.activity, host.p, host.mediumTf, host.rtl, connCard,
                Translator.get(Keys.AiApiKeysLabel),
                lockedApiKeys != null ? "" : draft.apiKeys,
                Translator.get(Keys.AiApiKeysHint),
                true, padH, host.dp(10));

        // Collapsible Advanced section (API Format + Extra Headers)
        boolean startAdvExpanded = !TextUtils.isEmpty(draft.extraHeadersJson)
                || (!isNew && !AiProtocol.isAnyDefaultBaseUrl(draft.baseUrl));
        final boolean[] advExpanded = {startAdvExpanded};

        LinearLayout advToggleRow = new LinearLayout(host.activity);
        advToggleRow.setOrientation(LinearLayout.HORIZONTAL);
        advToggleRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        advToggleRow.setGravity(Gravity.CENTER_VERTICAL);
        advToggleRow.setMinimumHeight(host.dp(44));
        advToggleRow.setPadding(padH, host.dp(8), padH, host.dp(8));
        advToggleRow.setBackground(UiDesign.createRowRipple(host.p.ripple));

        TextView advToggleTv = new TextView(host.activity);
        advToggleTv.setTextColor(host.p.tokens.accentText);
        advToggleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        advToggleTv.setTypeface(host.mediumTf);
        AiSettingsSheet.applyRtlGravity(advToggleTv, host.rtl);
        advToggleRow.addView(advToggleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        connCard.addView(advToggleRow, UiSheetComponents.topMarginLp(host.activity, 6));

        LinearLayout advSection = new LinearLayout(host.activity);
        advSection.setOrientation(LinearLayout.VERTICAL);
        advSection.setVisibility(advExpanded[0] ? View.VISIBLE : View.GONE);

        AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, advSection,
                Translator.get(Keys.AiProtocolLabel), padH, host.dp(4));

        Runnable syncAdvLabel = () -> {
            String protoName = AiProtocol.fromId(protoRef[0]).displayName;
            String arrow = advExpanded[0] ? "\u25B4" : "\u25BE";
            advToggleTv.setText(Translator.get(Keys.AiProtocolLabel) + ": " + protoName + "  " + arrow);
        };

        AiProtocol[] allProtos = AiProtocol.values();
        UiWrapFlowLayout protoGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        List<TextView> protoChips = new ArrayList<>();
        syncProtoChipsRef[0] = () -> {
            for (int i = 0; i < allProtos.length; i++) {
                UiSheetComponents.styleSelectChip(
                        host.activity, host.p, host.mediumTf,
                        protoChips.get(i), allProtos[i].id.equals(protoRef[0]));
            }
            syncAdvLabel.run();
        };
        for (AiProtocol pr : allProtos) {
            TextView chip = UiSheetComponents.createSelectChip(
                    host.activity, host.p, host.mediumTf, pr.displayName, pr.id.equals(protoRef[0]));
            protoChips.add(chip);
            chip.setOnClickListener(v -> {
                if (!pr.id.equals(protoRef[0])) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                protoRef[0] = pr.id;
                if (AiProtocol.isAnyDefaultBaseUrl(AiSettingsSheet.trimmedText(urlEt))) {
                    urlEt.setText(pr.defaultBaseUrl);
                }
                syncProtoChipsRef[0].run();
            });
            protoGroup.addView(chip);
        }
        LinearLayout.LayoutParams pwLp = UiSheetComponents.matchWrap();
        pwLp.setMargins(padH, host.dp(4), padH, host.dp(6));
        advSection.addView(protoGroup, pwLp);
        syncAdvLabel.run();

        EditText headersEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, advSection,
                Translator.get(Keys.AiExtraHeadersLabel),
                lockedHeaders != null ? "" : draft.extraHeadersJson,
                "{\"HTTP-Referer\":\"https://example.com\"}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, host.dp(8));
        headersEt.setMinLines(1);
        headersEt.setMaxLines(3);
        headersEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        headersEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams padBottom = (LinearLayout.LayoutParams) headersEt.getLayoutParams();
        padBottom.bottomMargin = host.dp(14);
        headersEt.setLayoutParams(padBottom);

        advToggleRow.setOnClickListener(v -> {
            advExpanded[0] = !advExpanded[0];
            advSection.setVisibility(advExpanded[0] ? View.VISIBLE : View.GONE);
            syncAdvLabel.run();
        });
        connCard.addView(advSection, UiSheetComponents.matchWrap());

        LinearLayout.LayoutParams ccLp = UiSheetComponents.matchWrap();
        ccLp.bottomMargin = host.dp(10);
        page.addView(connCard, ccLp);

        // Card 2: Managed Models List (1 -> N)
        LinearLayout modelsCard = UiSheetComponents.createCard(host.activity, host.p);
        modelsCard.addView(UiSheetComponents.createSectionHeaderRow(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiModelsSection),
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_SPARKLES));

        LinearLayout addRow = new LinearLayout(host.activity);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arLp = UiSheetComponents.matchWrap();
        arLp.setMargins(padH, host.dp(4), padH, host.dp(8));

        EditText manualModelEt = UiSheetComponents.createInput(
                host.activity, host.p, host.rtl, Translator.get(Keys.AiAddManualModelHint));
        manualModelEt.setSingleLine(true);
        manualModelEt.setMinimumHeight(host.dp(42));
        manualModelEt.setImeOptions(EditorInfo.IME_ACTION_DONE);
        addRow.addView(manualModelEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView addManualBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, "+", UiSheetComponents.BUTTON_PRIMARY);
        addManualBtn.setMinimumWidth(host.dp(44));
        LinearLayout.LayoutParams amLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        amLp.setMarginStart(host.dp(8));
        addRow.addView(addManualBtn, amLp);
        modelsCard.addView(addRow, arLp);

        TextView syncBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiSyncModels), UiSheetComponents.BUTTON_ACCENT_SOFT);
        LinearLayout.LayoutParams sbLp = UiSheetComponents.matchWrap();
        sbLp.setMargins(padH, 0, padH, host.dp(10));
        modelsCard.addView(syncBtn, sbLp);

        LinearLayout modelsListBox = new LinearLayout(host.activity);
        modelsListBox.setOrientation(LinearLayout.VERTICAL);
        modelsCard.addView(modelsListBox, UiSheetComponents.matchWrap());

        LinearLayout.LayoutParams mcLp = UiSheetComponents.matchWrap();
        mcLp.bottomMargin = host.dp(10);
        page.addView(modelsCard, mcLp);

        Runnable[] rebuildModelsRef = new Runnable[1];
        rebuildModelsRef[0] = () -> {
            modelsListBox.removeAllViews();
            if (draft.models.isEmpty()) {
                TextView empty = new TextView(host.activity);
                empty.setText(Translator.get(Keys.AiProviderModelsEmpty));
                empty.setTextColor(host.p.textMuted);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                empty.setLineSpacing(host.dp(2f), 1f);
                AiSettingsSheet.applyRtlGravity(empty, host.rtl);
                empty.setPadding(padH, host.dp(2), padH, host.dp(12));
                modelsListBox.addView(empty, UiSheetComponents.matchWrap());
                return;
            }
            for (AiModelEntry m : draft.models) {
                modelsListBox.addView(UiSheetComponents.createDivider(host.activity, host.p));
                modelsListBox.addView(buildManagedModelRow(
                        host, m,
                        () -> openModelDetailPage(host, m.copy(),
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
            String raw = AiSettingsSheet.trimmedText(manualModelEt);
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
            out.name = AiSettingsSheet.trimmedText(nameEt);
            out.protocol = protoRef[0];
            out.baseUrl = AiSettingsSheet.trimmedText(urlEt);
            out.apiKeys = AiSettingsSheet.resolveSecret(keysEt, lockedApiKeys);
            out.extraHeadersJson = AiSettingsSheet.resolveSecret(headersEt, lockedHeaders);
            out.normalize();
            return out;
        };

        Runnable triggerSyncModels = () -> {
            AiProvider snapshot = readDraft.get();
            syncBtn.setEnabled(false);
            syncBtn.setText(Translator.get(Keys.AiFetchingModels));
            AiExecutors.io().execute(() -> {
                try {
                    List<AiModelEntry> discovered = AiHttpClient.fetchModels(snapshot);
                    host.main.post(() -> {
                        if (!host.isAlive()) return;
                        syncBtn.setEnabled(true);
                        syncBtn.setText(Translator.get(Keys.AiSyncModels));
                        if (discovered.isEmpty()) {
                            host.showToast(Translator.get(Keys.AiModelsFailed), true);
                            return;
                        }
                        host.showToast(Translator.get(Keys.AiModelsLoaded, discovered.size()), false);
                        AiModelSyncPage.open(host, draft, discovered, rebuildModelsRef[0]);
                    });
                } catch (Throwable err) {
                    host.main.post(() -> {
                        if (!host.isAlive()) return;
                        syncBtn.setEnabled(true);
                        syncBtn.setText(Translator.get(Keys.AiSyncModels));
                        String msg = err.getMessage() != null ? err.getMessage() : Translator.get(Keys.AiModelsFailed);
                        host.showToast(msg, true);
                    });
                }
            });
        };
        syncBtn.setOnClickListener(v -> triggerSyncModels.run());

        // Card 3: Test, Save, and optional Delete Provider
        LinearLayout actionCard = UiSheetComponents.createCard(host.activity, host.p);
        TextView testStatusTv = new TextView(host.activity);
        testStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        AiSettingsSheet.applyRtlGravity(testStatusTv, host.rtl);
        testStatusTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams tsLp = UiSheetComponents.matchWrap();
        tsLp.setMargins(padH, host.dp(12), padH, 0);
        actionCard.addView(testStatusTv, tsLp);

        LinearLayout btnRow = new LinearLayout(host.activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = UiSheetComponents.matchWrap();
        brLp.setMargins(padH, host.dp(12), padH, host.dp(12));

        TextView testBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiTestConnection), UiSheetComponents.BUTTON_ACCENT_SOFT);
        TextView saveBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiSaveProfile), UiSheetComponents.BUTTON_PRIMARY);

        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.setMarginEnd(host.dp(10));
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btnRow.addView(testBtn, b1Lp);
        btnRow.addView(saveBtn, b2Lp);
        actionCard.addView(btnRow, brLp);

        if (!isNew) {
            UiSheetComponents.addActionRow(host.activity, host.p, host.mediumTf, host.rtl, actionCard,
                    Translator.get(Keys.AiDeleteProvider), errorColor, true, () -> {
                        String provLabel = !TextUtils.isEmpty(draft.name) ? draft.name : draft.id;
                        AiSettingsSheet.confirmDelete(
                                host.activity,
                                Translator.get(Keys.AiDeleteProvider),
                                provLabel,
                                Translator.get(Keys.AiDeleteProvider),
                                () -> {
                                    AiConfig.update(st -> st.providers.removeIf(item -> item.id.equals(draft.id)));
                                    host.sheet.popPage();
                                    host.callbacks.onDataMutated();
                                });
                    });
        }
        page.addView(actionCard, UiSheetComponents.matchWrap());

        testBtn.setOnClickListener(v -> {
            AiProvider snapshot = readDraft.get();
            testBtn.setEnabled(false);
            testStatusTv.setVisibility(View.VISIBLE);
            testStatusTv.setTextColor(host.p.textSecondary);
            testStatusTv.setText(Translator.get(Keys.AiThinking));
            AiExecutors.io().execute(() -> {
                AiHttpClient.TestResult res = AiHttpClient.testConnection(snapshot);
                host.main.post(() -> {
                    if (!host.isAlive()) return;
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
            AiConfig.update(st -> {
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
                if (saved.enabled && !saved.getEnabledModels().isEmpty()) {
                    AiModelRef currentDef = st.taskRoutes.get(AiTaskSlot.DEFAULT_CHAT.id);
                    if (currentDef == null || st.resolveRef(currentDef) == null) {
                        st.taskRoutes.put(AiTaskSlot.DEFAULT_CHAT.id,
                                new AiModelRef(saved.id, saved.getEnabledModels().get(0).id));
                    }
                }
            });
            host.sheet.popPage();
            host.callbacks.onDataMutated();
        };

        saveBtn.setOnClickListener(v -> {
            String pendingManual = AiSettingsSheet.trimmedText(manualModelEt);
            if (!pendingManual.isEmpty() && draft.findModel(pendingManual) == null) {
                draft.upsertModel(AiModelEntry.create(pendingManual));
                manualModelEt.setText("");
                rebuildModelsRef[0].run();
            }
            AiProvider candidate = readDraft.get();
            if (candidate.models.isEmpty() && candidate.isConnectionReady()) {
                new UiDialog.Builder(host.activity)
                        .setTitle(Translator.get(Keys.AiSyncModels))
                        .setMessage(Translator.get(Keys.AiProviderSaveNoModelsMsg))
                        .setPositiveButton(Translator.get(Keys.AiSyncModels), triggerSyncModels)
                        .setNegativeButton(Translator.get(Keys.AiSaveProfile), commitSave)
                        .show();
                return;
            }
            commitSave.run();
        });
    }

    private static View buildManagedModelRow(
            AiSettingsSheet.SettingsHost host,
            AiModelEntry m,
            Runnable onEdit,
            Consumer<Boolean> onToggle) {
        List<String> metaParts = new ArrayList<>();
        if (!m.displayName.isEmpty() && !m.displayName.equals(m.id)) {
            metaParts.add(m.id);
        }
        if (!AiModelEntry.REASONING_AUTO.equals(m.reasoningMode)) {
            metaParts.add(Translator.get(Keys.AiCapReasoning) + ": "
                    + AiSettingsSheet.localizeReasoningMode(m.reasoningMode));
        }
        if (m.temperature != null) {
            metaParts.add(Translator.get(Keys.AiTemperatureLabel) + " " + m.temperature);
        }
        if (m.maxTokens != null) {
            metaParts.add(Translator.get(Keys.AiMaxTokensLabel) + " " + m.maxTokens);
        }
        String subtitle = metaParts.isEmpty() ? null : TextUtils.join(" \u00B7 ", metaParts);

        View capsView = null;
        if (m.capabilities != null && !m.capabilities.isEmpty()) {
            UiWrapFlowLayout caps = new UiWrapFlowLayout(host.activity, 5f, 4f, host.rtl);
            for (String cap : m.capabilities) {
                caps.addView(AiModelPickerPage.buildCapabilityBadge(host.activity, host.p, cap));
            }
            capsView = caps;
        }

        return AiSettingsSheet.buildSwitchItemRow(
                host.activity, host.p, host.mediumTf, host.rtl,
                m.getEffectiveName(), subtitle, 0, capsView, m.enabled, onEdit, onToggle);
    }

    private static void openModelDetailPage(
            AiSettingsSheet.SettingsHost host,
            AiModelEntry draft,
            Consumer<AiModelEntry> onSave,
            Runnable onRemove) {
        LinearLayout page = host.sheet.pushPage(Translator.get(Keys.AiEditModel), null);
        if (page == null) return;

        int padH = host.dp(16);
        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);

        TextView idBadge = new TextView(host.activity);
        idBadge.setText(draft.id);
        idBadge.setTextColor(host.p.tokens.accentText);
        idBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        idBadge.setTypeface(Typeface.MONOSPACE);
        AiSettingsSheet.applyRtlGravity(idBadge, host.rtl);
        LinearLayout.LayoutParams idLp = UiSheetComponents.matchWrap();
        idLp.setMargins(padH, host.dp(14), padH, 0);
        card.addView(idBadge, idLp);

        EditText displayEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiModelDisplayName), draft.displayName, draft.id,
                InputType.TYPE_CLASS_TEXT, padH, host.dp(10));

        AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiModelCapabilities), padH, host.dp(12));
        final String[] reasonRef = {draft.reasoningMode};
        LinearLayout reasonWrap = new LinearLayout(host.activity);
        reasonWrap.setOrientation(LinearLayout.VERTICAL);
        AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, reasonWrap,
                Translator.get(Keys.AiReasoningLabel), padH, host.dp(10));
        UiWrapFlowLayout reasonGroup = buildReasoningChipGroup(host.activity, host.p, host.mediumTf, host.rtl, reasonRef);
        LinearLayout.LayoutParams rwLp = UiSheetComponents.matchWrap();
        rwLp.setMargins(padH, host.dp(4), padH, host.dp(8));
        reasonWrap.addView(reasonGroup, rwLp);

        Runnable syncReasoningState = () -> {
            boolean hasReason = draft.hasCapability(AiModelEntry.CAP_REASONING);
            reasonWrap.setAlpha(hasReason ? 1f : 0.42f);
            for (int i = 0; i < reasonGroup.getChildCount(); i++) {
                reasonGroup.getChildAt(i).setEnabled(hasReason);
                reasonGroup.getChildAt(i).setClickable(hasReason);
            }
        };

        UiWrapFlowLayout capGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        for (String cap : AiModelEntry.ALL_CAPABILITIES) {
            TextView ch = UiSheetComponents.createSelectChip(
                    host.activity, host.p, host.mediumTf,
                    AiModelPickerPage.formatCapabilityLabel(cap), draft.hasCapability(cap));
            ch.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                boolean next = !draft.hasCapability(cap);
                draft.setCapability(cap, next);
                UiSheetComponents.styleSelectChip(host.activity, host.p, host.mediumTf, ch, next);
                if (AiModelEntry.CAP_REASONING.equals(cap)) {
                    syncReasoningState.run();
                }
            });
            capGroup.addView(ch);
        }
        LinearLayout.LayoutParams cwLp = UiSheetComponents.matchWrap();
        cwLp.setMargins(padH, host.dp(4), padH, host.dp(6));
        card.addView(capGroup, cwLp);

        card.addView(reasonWrap, UiSheetComponents.matchWrap());
        syncReasoningState.run();

        // Temperature & Max Tokens sliders (matching Session Parameters UX with inline direct typing)
        final String autoLbl = Translator.get(Keys.AiReasoningAuto);
        int initTempStep = draft.temperature != null
                ? Math.max(1, Math.min(20, Math.round(draft.temperature * 10f)))
                : 0;
        final int[] chosenTempStep = {initTempStep};
        UiSheetComponents.addSliderRow(
                host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiTemperatureLabel), null,
                0, 20, 1, initTempStep,
                v -> v <= 0 ? autoLbl : String.format(Locale.US, "%.1f", v / 10f),
                v -> v <= 0 ? "0" : String.format(Locale.US, "%.1f", v / 10f),
                AiResponseSubPages::parseTemperatureStepInput,
                true,
                "0.0 \u2013 2.0",
                (v, fromUser, finished) -> chosenTempStep[0] = v,
                true);

        int initTokIdx = AiResponseSubPages.nearestMaxTokenStopIndex(draft.maxTokens);
        final int[] chosenTokIdx = {initTokIdx};
        UiSheetComponents.addSliderRow(
                host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiMaxTokensLabel), null,
                0, AiResponseSubPages.MAX_TOKEN_STOPS.length - 1, 1, initTokIdx,
                idx -> AiResponseSubPages.formatMaxTokensStop(idx, autoLbl),
                idx -> (idx <= 0 || idx >= AiResponseSubPages.MAX_TOKEN_STOPS.length)
                        ? "0" : String.valueOf(AiResponseSubPages.MAX_TOKEN_STOPS[idx]),
                AiResponseSubPages::parseMaxTokensStopInput,
                false,
                "0 = " + autoLbl,
                (idx, fromUser, finished) -> chosenTokIdx[0] = idx,
                true);

        card.addView(UiSheetComponents.createDivider(host.activity, host.p));

        LinearLayout btnBar = new LinearLayout(host.activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);
        LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
        bLp.setMargins(padH, host.dp(12), padH, host.dp(16));

        TextView rmBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiDeleteAction), UiSheetComponents.BUTTON_DANGER);
        rmBtn.setOnClickListener(v -> AiSettingsSheet.confirmDelete(
                host.activity,
                Translator.get(Keys.AiDeleteAction),
                draft.getEffectiveName(),
                Translator.get(Keys.AiDeleteAction),
                () -> {
                    host.sheet.popPage();
                    onRemove.run();
                }));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMarginEnd(host.dp(8));
        btnBar.addView(rmBtn, rlp);

        TextView saveBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiSaveProfile), UiSheetComponents.BUTTON_PRIMARY);
        saveBtn.setOnClickListener(v -> {
            draft.displayName = AiSettingsSheet.trimmedText(displayEt);
            draft.reasoningMode = draft.hasCapability(AiModelEntry.CAP_REASONING)
                    ? reasonRef[0]
                    : AiModelEntry.REASONING_AUTO;
            draft.temperature = chosenTempStep[0] <= 0 ? null : (chosenTempStep[0] / 10f);
            int tokVal = (chosenTokIdx[0] > 0 && chosenTokIdx[0] < AiResponseSubPages.MAX_TOKEN_STOPS.length)
                    ? AiResponseSubPages.MAX_TOKEN_STOPS[chosenTokIdx[0]] : 0;
            draft.maxTokens = tokVal > 0 ? tokVal : null;
            draft.normalize();
            host.sheet.popPage();
            onSave.accept(draft);
        });
        btnBar.addView(saveBtn);
        card.addView(btnBar, bLp);

        page.addView(card, UiSheetComponents.matchWrap());
    }

    private static UiWrapFlowLayout buildReasoningChipGroup(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl, String[] reasonRef) {
        String[] modes = {
                AiModelEntry.REASONING_AUTO,
                AiModelEntry.REASONING_OFF,
                AiModelEntry.REASONING_LOW,
                AiModelEntry.REASONING_MEDIUM,
                AiModelEntry.REASONING_HIGH
        };
        UiWrapFlowLayout grp = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        List<TextView> chips = new ArrayList<>(modes.length);
        for (String mode : modes) {
            TextView ch = UiSheetComponents.createSelectChip(
                    activity, p, mediumTf, AiSettingsSheet.localizeReasoningMode(mode), mode.equals(reasonRef[0]));
            chips.add(ch);
            ch.setOnClickListener(v -> {
                if (!mode.equals(reasonRef[0])) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                reasonRef[0] = mode;
                for (int i = 0; i < modes.length; i++) {
                    UiSheetComponents.styleSelectChip(activity, p, mediumTf, chips.get(i), modes[i].equals(mode));
                }
            });
            grp.addView(ch);
        }
        return grp;
    }
}
