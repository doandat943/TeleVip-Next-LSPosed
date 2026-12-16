package com.magiii.televipnext.features.ai.ui;

import android.graphics.Color;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.net.SsrfGuard;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiExecutors;
import com.magiii.televipnext.features.ai.core.AiKeyStore;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.features.ai.tools.AiMcpClient;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * Remote MCP connectors, Telegram &amp; Voice integrations, and Privacy guardrails tab
 * built directly on {@link AiSettingsSheet.SettingsHost} with zero cross-layer hook imports.
 */
final class AiToolsTabPage {

    static final class McpPreset {
        final String name;
        final String endpointUrl;
        final String extraHeadersJson;
        final String defaultToolName;

        McpPreset(String name, String endpointUrl, String extraHeadersJson, String defaultToolName) {
            this.name = name;
            this.endpointUrl = endpointUrl;
            this.extraHeadersJson = extraHeadersJson;
            this.defaultToolName = defaultToolName;
        }
    }

    static final McpPreset[] PRESETS = {
            new McpPreset("Exa", "https://mcp.exa.ai/mcp", "", "web_search_exa"),
            new McpPreset("Tavily", "https://mcp.tavily.com/mcp", "{\"X-Tavily-Access-Mode\":\"keyless\"}", "tavily_search"),
            new McpPreset("Perplexity", "https://api.perplexity.ai/mcp", "", "perplexity_search"),
            new McpPreset("Context7", "https://mcp.context7.com/mcp", "", "resolve-library-id")
    };

    private AiToolsTabPage() {}

    static void rebuild(AiSettingsSheet.SettingsHost host, LinearLayout page) {
        page.removeAllViews();
        int padH = host.dp(16);
        AiConfig.State state = AiConfig.getState();

        // Card 1: Remote MCP Connectors
        LinearLayout toolsCard = UiSheetComponents.createCard(host.activity, host.p);
        toolsCard.addView(UiSheetComponents.createSectionHeaderRow(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiToolsMcpSection),
                Color.rgb(245, 158, 11), UiVectorIcons.ICON_CONNECTIONS));

        if (state.toolConnectors.isEmpty()) {
            TextView empty = new TextView(host.activity);
            empty.setText(Translator.get(Keys.AiNoToolConnectors));
            empty.setTextColor(host.p.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            empty.setLineSpacing(host.dp(2f), 1f);
            AiSettingsSheet.applyRtlGravity(empty, host.rtl);
            LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
            lp.setMargins(padH, host.dp(4), padH, host.dp(10));
            toolsCard.addView(empty, lp);

            AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, toolsCard,
                    Translator.get(Keys.AiQuickPresetsLabel), padH, host.dp(2));
            UiWrapFlowLayout presetGrid = new UiWrapFlowLayout(host.activity, 7f, 7f, host.rtl);
            for (McpPreset preset : PRESETS) {
                TextView chip = UiSheetComponents.createSelectChip(
                        host.activity, host.p, host.mediumTf, preset.name, false);
                chip.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    AiToolConnector prefilled = AiToolConnector.createBlank(AiConfig.generateToolConnectorId());
                    prefilled.name = preset.name;
                    prefilled.endpointUrl = preset.endpointUrl;
                    prefilled.extraHeadersJson = preset.extraHeadersJson;
                    prefilled.defaultToolName = preset.defaultToolName;
                    openToolConnectorEditor(host, prefilled, true);
                });
                presetGrid.addView(chip);
            }
            LinearLayout.LayoutParams pgLp = UiSheetComponents.matchWrap();
            pgLp.setMargins(padH, host.dp(4), padH, host.dp(12));
            toolsCard.addView(presetGrid, pgLp);
        } else {
            for (AiToolConnector tc : state.toolConnectors) {
                toolsCard.addView(UiSheetComponents.createDivider(host.activity, host.p));
                String hostName = extractHost(tc.endpointUrl);
                String countBit = !tc.discoveredTools.isEmpty()
                        ? Translator.get(Keys.AiToolDiscoveredCount, tc.discoveredTools.size())
                        : "";
                String subtitle;
                if (!hostName.isEmpty() && !countBit.isEmpty()) {
                    subtitle = hostName + " \u00B7 " + countBit;
                } else if (!hostName.isEmpty()) {
                    subtitle = hostName;
                } else {
                    subtitle = countBit;
                }
                toolsCard.addView(AiSettingsSheet.buildSwitchItemRow(
                        host.activity, host.p, host.mediumTf, host.rtl,
                        tc.name, subtitle, 0, null, tc.enabled,
                        () -> openToolConnectorEditor(host, tc.copy(), false),
                        en -> {
                            AiConfig.update(next -> {
                                AiToolConnector match = next.findToolConnectorById(tc.id);
                                if (match != null) match.enabled = en;
                            });
                            host.callbacks.onExternalChanged();
                        }));
            }
        }

        host.ui.actionText(toolsCard, AiSettingsSheet.OPT_ADD_TOOL_CONNECTOR.id,
                "+ " + Translator.get(Keys.AiAddToolConnector), host.p.tokens.accentText, true,
                () -> openToolConnectorEditor(
                        host,
                        AiToolConnector.createBlank(AiConfig.generateToolConnectorId()),
                        true));

        LinearLayout.LayoutParams tcLp = UiSheetComponents.matchWrap();
        tcLp.bottomMargin = host.dp(10);
        page.addView(toolsCard, tcLp);

        // Card 2: Telegram & Voice Integrations
        LinearLayout intCard = UiSheetComponents.createCard(host.activity, host.p);
        intCard.addView(UiSheetComponents.createSectionHeaderRow(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiIntegrationsSection),
                Color.rgb(99, 102, 241), UiVectorIcons.ICON_SPARKLES));

        host.ui.toggle(intCard, AiSettingsSheet.OPT_REPLACE_NATIVE_TELEGRAM,
                () -> AiConfig.getState().replaceNativeTelegramAi,
                val -> AiConfig.update(st -> st.replaceNativeTelegramAi = val),
                host.callbacks::onExternalChanged, true);

        final View[] cleanupRowRef = new View[1];
        Runnable syncCleanupDim = () -> {
            AiConfig.State cur = AiConfig.getState();
            host.ui.applyEnabledAlpha(cur.hijackNativeTranscribe || cur.enableVoiceDictation, cleanupRowRef[0]);
        };

        String sttDesc = Translator.get(Keys.AiHijackNativeTranscribeDesc);
        if (AiSttEngine.isAudioSttAnthropic()) {
            sttDesc = sttDesc + "\n" + Translator.get(Keys.AiVoiceAnthropicNote);
        }
        host.ui.toggleText(intCard, AiSettingsSheet.OPT_HIJACK_NATIVE_TRANSCRIBE.id,
                Translator.get(Keys.AiHijackNativeTranscribe), sttDesc,
                () -> AiConfig.getState().hijackNativeTranscribe,
                val -> {
                    AiConfig.update(st -> st.hijackNativeTranscribe = val);
                    syncCleanupDim.run();
                },
                host.callbacks::onExternalChanged, true);

        host.ui.toggle(intCard, AiSettingsSheet.OPT_VOICE_DICTATION,
                () -> AiConfig.getState().enableVoiceDictation,
                val -> {
                    AiConfig.update(st -> st.enableVoiceDictation = val);
                    syncCleanupDim.run();
                },
                host.callbacks::onExternalChanged, true);

        host.ui.toggle(intCard, AiSettingsSheet.OPT_STT_CLEANUP_PASS,
                () -> AiConfig.getState().sttCleanupPass,
                val -> AiConfig.update(st -> st.sttCleanupPass = val),
                host.callbacks::onExternalChanged, true);
        cleanupRowRef[0] = intCard.getChildAt(intCard.getChildCount() - 1);
        syncCleanupDim.run();

        LinearLayout.LayoutParams icLp = UiSheetComponents.matchWrap();
        icLp.bottomMargin = host.dp(10);
        page.addView(intCard, icLp);

        // Card 3: Privacy & Guardrails
        LinearLayout privCard = UiSheetComponents.createCard(host.activity, host.p);
        privCard.addView(UiSheetComponents.createSectionHeaderRow(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiTabPrivacy),
                Color.rgb(52, 199, 89), UiVectorIcons.ICON_VAULT));

        host.ui.toggle(privCard, AiSettingsSheet.OPT_PRIVACY_SECRET_CHATS,
                () -> AiConfig.getState().blockSecretChats,
                val -> AiConfig.update(st -> st.blockSecretChats = val),
                host.callbacks::onExternalChanged, true);

        host.ui.toggle(privCard, AiSettingsSheet.OPT_PRIVACY_HIDDEN_CHATS,
                () -> AiConfig.getState().blockHiddenChats,
                val -> AiConfig.update(st -> st.blockHiddenChats = val),
                host.callbacks::onExternalChanged, true);

        page.addView(privCard, UiSheetComponents.matchWrap());
    }

    private static String extractHost(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return "";
        try {
            String host = URI.create(rawUrl.trim()).getHost();
            return host != null ? host : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static void openToolConnectorEditor(
            AiSettingsSheet.SettingsHost host, AiToolConnector draft, boolean isNew) {
        LinearLayout sub = host.sheet.pushPage(
                Translator.get(isNew ? Keys.AiAddToolConnector : Keys.AiEditToolConnector), null);
        if (sub == null) return;

        int padH = host.dp(16);
        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);

        final EditText[] nameEtRef = new EditText[1];
        final EditText[] urlEtRef = new EditText[1];
        final EditText[] headersEtRef = new EditText[1];
        final EditText[] toolNameEtRef = new EditText[1];
        final TextView[] discStatusRef = new TextView[1];
        final boolean[] advExpanded = {!TextUtils.isEmpty(draft.extraHeadersJson)};
        final Runnable[] syncAdvVisibilityRef = new Runnable[1];

        if (isNew) {
            AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, card,
                    Translator.get(Keys.AiQuickPresetsLabel), padH, host.dp(14));
            UiWrapFlowLayout presetGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
            List<TextView> presetChips = new ArrayList<>(PRESETS.length);
            for (McpPreset preset : PRESETS) {
                boolean matched = preset.name.equalsIgnoreCase(draft.name);
                TextView pChip = UiSheetComponents.createSelectChip(
                        host.activity, host.p, host.mediumTf, preset.name, matched);
                presetChips.add(pChip);
                pChip.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    for (int i = 0; i < PRESETS.length; i++) {
                        UiSheetComponents.styleSelectChip(
                                host.activity, host.p, host.mediumTf,
                                presetChips.get(i), PRESETS[i] == preset);
                    }
                    nameEtRef[0].setText(preset.name);
                    urlEtRef[0].setText(preset.endpointUrl);
                    headersEtRef[0].setText(preset.extraHeadersJson);
                    toolNameEtRef[0].setText(preset.defaultToolName);
                    draft.discoveredTools.clear();
                    if (discStatusRef[0] != null) {
                        discStatusRef[0].setText("");
                        discStatusRef[0].setVisibility(View.GONE);
                    }
                    advExpanded[0] = !preset.extraHeadersJson.isEmpty();
                    if (syncAdvVisibilityRef[0] != null) syncAdvVisibilityRef[0].run();
                });
                presetGroup.addView(pChip);
            }
            LinearLayout.LayoutParams prLp = UiSheetComponents.matchWrap();
            prLp.setMargins(padH, host.dp(4), padH, host.dp(4));
            card.addView(presetGroup, prLp);
        }

        EditText nameEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiToolNameLabel), draft.name, Translator.get(Keys.AiToolNameHint),
                InputType.TYPE_CLASS_TEXT, padH, host.dp(isNew ? 8 : 14));
        nameEtRef[0] = nameEt;

        EditText urlEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiWebSearchEndpointLabel), draft.endpointUrl,
                "https://mcp.exa.ai/mcp",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, padH, host.dp(10));
        urlEtRef[0] = urlEt;

        final String lockedApiKey = AiKeyStore.isProtected(draft.apiKey) ? draft.apiKey : null;
        final String lockedHeaders = AiKeyStore.isProtected(draft.extraHeadersJson) ? draft.extraHeadersJson : null;

        EditText keyEt = AiSettingsSheet.addSecretField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiWebSearchApiKeyLabel),
                lockedApiKey != null ? "" : draft.apiKey,
                Translator.get(Keys.AiToolApiKeyHint),
                false, padH, host.dp(10));

        // Collapsible Advanced section (Extra Headers JSON + fallback Tool Name)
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
        card.addView(advToggleRow, UiSheetComponents.topMarginLp(host.activity, 6));

        LinearLayout advSection = new LinearLayout(host.activity);
        advSection.setOrientation(LinearLayout.VERTICAL);

        EditText headersEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, advSection,
                Translator.get(Keys.AiExtraHeadersLabel),
                lockedHeaders != null ? "" : draft.extraHeadersJson,
                "{\"X-API-Key\":\"...\"}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, host.dp(4));
        headersEt.setMinLines(1);
        headersEt.setMaxLines(2);
        headersEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        headersEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        headersEtRef[0] = headersEt;

        EditText toolNameEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, advSection,
                Translator.get(Keys.AiWebSearchToolNameLabel), draft.defaultToolName,
                "web_search",
                InputType.TYPE_CLASS_TEXT, padH, host.dp(10));
        toolNameEtRef[0] = toolNameEt;

        Runnable syncAdvVisibility = () -> {
            advSection.setVisibility(advExpanded[0] ? View.VISIBLE : View.GONE);
            String arrow = advExpanded[0] ? "\u25B4" : "\u25BE";
            advToggleTv.setText(Translator.get(Keys.AiAdvancedOptions) + "  " + arrow);
        };
        syncAdvVisibilityRef[0] = syncAdvVisibility;
        syncAdvVisibility.run();
        advToggleRow.setOnClickListener(v -> {
            advExpanded[0] = !advExpanded[0];
            syncAdvVisibility.run();
        });
        card.addView(advSection, UiSheetComponents.matchWrap());

        // MCP tool discovery status + button
        TextView discStatusTv = new TextView(host.activity);
        discStatusRef[0] = discStatusTv;
        discStatusTv.setTextColor(host.p.tokens.successGreen);
        discStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        AiSettingsSheet.applyRtlGravity(discStatusTv, host.rtl);
        if (!draft.discoveredTools.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (AiToolConnector.ToolSpec ts : draft.discoveredTools) names.add(ts.name);
            discStatusTv.setText(Translator.get(Keys.AiToolsDiscovered, names.size(), TextUtils.join(", ", names)));
            discStatusTv.setVisibility(View.VISIBLE);
        } else {
            discStatusTv.setVisibility(View.GONE);
        }
        LinearLayout.LayoutParams dsLp = UiSheetComponents.matchWrap();
        dsLp.setMargins(padH, host.dp(8), padH, 0);
        card.addView(discStatusTv, dsLp);

        TextView discBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiDiscoverTools), UiSheetComponents.BUTTON_ACCENT_SOFT);
        LinearLayout.LayoutParams dbLp = UiSheetComponents.matchWrap();
        dbLp.setMargins(padH, host.dp(10), padH, 0);
        discBtn.setOnClickListener(v -> {
            String u = AiSettingsSheet.trimmedText(urlEt);
            String err = SsrfGuard.validateHttpsEndpointUrlSyntax(u);
            if (err != null) {
                host.showToast(err, true);
                return;
            }
            AiToolConnector probe = draft.copy();
            probe.endpointUrl = u;
            probe.apiKey = AiSettingsSheet.resolveSecret(keyEt, lockedApiKey);
            probe.extraHeadersJson = AiSettingsSheet.resolveSecret(headersEt, lockedHeaders);
            discBtn.setEnabled(false);
            discBtn.setText(Translator.get(Keys.AiThinking));
            AiExecutors.io().execute(() -> {
                try {
                    List<AiToolConnector.ToolSpec> tools = AiMcpClient.discoverTools(probe);
                    host.main.post(() -> {
                        if (!host.isAlive()) return;
                        discBtn.setEnabled(true);
                        discBtn.setText(Translator.get(Keys.AiDiscoverTools));
                        draft.endpointUrl = u;
                        draft.discoveredTools = tools != null ? new ArrayList<>(tools) : new ArrayList<>();
                        List<String> names = new ArrayList<>();
                        for (AiToolConnector.ToolSpec ts : draft.discoveredTools) names.add(ts.name);
                        discStatusTv.setVisibility(View.VISIBLE);
                        discStatusTv.setTextColor(names.isEmpty()
                                ? host.p.textSecondary : host.p.tokens.successGreen);
                        discStatusTv.setText(names.isEmpty()
                                ? Translator.get(Keys.AiToolsNoneReturned)
                                : Translator.get(Keys.AiToolsDiscovered, names.size(), TextUtils.join(", ", names)));
                    });
                } catch (Throwable t) {
                    host.main.post(() -> {
                        if (!host.isAlive()) return;
                        discBtn.setEnabled(true);
                        discBtn.setText(Translator.get(Keys.AiDiscoverTools));
                        host.showToast(t.getMessage() != null ? t.getMessage()
                                : Translator.get(Keys.AiToolsDiscoveryFailed), true);
                    });
                }
            });
        });
        card.addView(discBtn, dbLp);

        LinearLayout btnBar = new LinearLayout(host.activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);

        if (!isNew) {
            TextView delBtn = UiSheetComponents.createActionButton(
                    host.activity, host.p, host.mediumTf, Translator.get(Keys.AiDeleteToolConnector), UiSheetComponents.BUTTON_DANGER);
            delBtn.setOnClickListener(v -> AiSettingsSheet.confirmDelete(
                    host.activity,
                    Translator.get(Keys.AiDeleteToolConnector),
                    !TextUtils.isEmpty(draft.name) ? draft.name : draft.endpointUrl,
                    Translator.get(Keys.AiDeleteToolConnector),
                    () -> {
                        AiConfig.update(st -> st.toolConnectors.removeIf(item -> item.id.equals(draft.id)));
                        host.sheet.popPage();
                        host.callbacks.onDataMutated();
                    }));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.setMarginEnd(host.dp(8));
            btnBar.addView(delBtn, dlp);
        }

        TextView saveBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiSaveWebSearch), UiSheetComponents.BUTTON_PRIMARY);
        saveBtn.setOnClickListener(v -> {
            String url = AiSettingsSheet.trimmedText(urlEt);
            String err = SsrfGuard.validateHttpsEndpointUrlSyntax(url);
            if (err != null) {
                host.showToast(err, true);
                return;
            }
            if (!url.equalsIgnoreCase(draft.endpointUrl)) {
                draft.discoveredTools.clear();
            }
            draft.name = AiSettingsSheet.trimmedText(nameEt);
            draft.endpointUrl = url;
            draft.apiKey = AiSettingsSheet.resolveSecret(keyEt, lockedApiKey);
            draft.extraHeadersJson = AiSettingsSheet.resolveSecret(headersEt, lockedHeaders);
            String toolName = AiSettingsSheet.trimmedText(toolNameEt);
            draft.defaultToolName = toolName.isEmpty() ? "web_search" : toolName;
            draft.normalize();

            AiConfig.update(st -> {
                for (int i = 0; i < st.toolConnectors.size(); i++) {
                    if (st.toolConnectors.get(i).id.equals(draft.id)) {
                        st.toolConnectors.set(i, draft);
                        return;
                    }
                }
                st.toolConnectors.add(draft);
            });
            host.showToast(Translator.get(Keys.AiWebSearchSaved), false);
            host.sheet.popPage();
            host.callbacks.onDataMutated();
        });
        btnBar.addView(saveBtn);

        LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
        bLp.setMargins(padH, host.dp(14), padH, host.dp(16));
        card.addView(btnBar, bLp);

        sub.addView(card, UiSheetComponents.matchWrap());
    }
}
