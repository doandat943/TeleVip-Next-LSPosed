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
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiKeyStore;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.features.ai.tools.AiMcpClient;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * Tools &amp; MCP connectors, Telegram AI integrations, and Privacy &amp; Guardrails tab
 * built directly on {@link AiSettingsSheet.SettingsHost} with zero cross-layer hook imports.
 */
final class AiToolsTabPage {

    private AiToolsTabPage() {}

    static void rebuild(AiSettingsSheet.SettingsHost host, LinearLayout page) {
        page.removeAllViews();
        int padH = host.dp(16);
        AiConfig.State state = AiConfig.getState();

        // Card 1: Modular Tools & MCP Connectors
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
        } else {
            for (AiToolConnector tc : state.toolConnectors) {
                toolsCard.addView(UiSheetComponents.createDivider(host.activity, host.p));
                String hostName = extractHost(tc.endpointUrl);
                String typeLabel = tc.isMcp()
                        ? Translator.get(Keys.AiToolTypeMcp)
                        : Translator.get(Keys.AiToolTypeRest);
                String countBit = !tc.discoveredTools.isEmpty()
                        ? (" \u00B7 " + Translator.get(Keys.AiToolDiscoveredCount, tc.discoveredTools.size()))
                        : "";
                String subtitle = typeLabel + (hostName.isEmpty() ? "" : (" \u00B7 " + hostName)) + countBit;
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
                        AiToolConnector.createBlank(AiConfig.generateToolConnectorId(), AiToolConnector.TYPE_MCP_HTTP),
                        true));

        LinearLayout.LayoutParams tcLp = UiSheetComponents.matchWrap();
        tcLp.bottomMargin = host.dp(10);
        page.addView(toolsCard, tcLp);

        // Card 2: Telegram Integrations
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

        EditText nameEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiToolNameLabel), draft.name, Translator.get(Keys.AiToolNameHint),
                InputType.TYPE_CLASS_TEXT, padH, host.dp(14));

        AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiToolTypeLabel), padH, host.dp(10));
        final String[] typeRef = {draft.type};

        LinearLayout mcpSection = new LinearLayout(host.activity);
        mcpSection.setOrientation(LinearLayout.VERTICAL);
        LinearLayout restSection = new LinearLayout(host.activity);
        restSection.setOrientation(LinearLayout.VERTICAL);
        final EditText[] urlEtRef = new EditText[1];
        Runnable syncModeVisibility = () -> {
            boolean isMcp = AiToolConnector.TYPE_MCP_HTTP.equals(typeRef[0]);
            mcpSection.setVisibility(isMcp ? View.VISIBLE : View.GONE);
            restSection.setVisibility(isMcp ? View.GONE : View.VISIBLE);
            if (urlEtRef[0] != null) {
                urlEtRef[0].setHint(isMcp ? "https://mcp.example.com/mcp" : "https://api.tavily.com/search");
            }
        };

        String[] typeIds = {AiToolConnector.TYPE_MCP_HTTP, AiToolConnector.TYPE_REST_SEARCH};
        String[] typeLabels = {Translator.get(Keys.AiToolTypeMcp), Translator.get(Keys.AiToolTypeRest)};
        UiWrapFlowLayout typeGroup = new UiWrapFlowLayout(host.activity, 6f, 6f, host.rtl);
        List<TextView> typeChips = new ArrayList<>(typeIds.length);
        for (int i = 0; i < typeIds.length; i++) {
            final String typeId = typeIds[i];
            TextView ch = UiSheetComponents.createSelectChip(
                    host.activity, host.p, host.mediumTf, typeLabels[i], typeId.equals(typeRef[0]));
            typeChips.add(ch);
            ch.setOnClickListener(v -> {
                if (!typeId.equals(typeRef[0])) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                typeRef[0] = typeId;
                for (int k = 0; k < typeIds.length; k++) {
                    UiSheetComponents.styleSelectChip(
                            host.activity, host.p, host.mediumTf, typeChips.get(k), typeIds[k].equals(typeId));
                }
                syncModeVisibility.run();
            });
            typeGroup.addView(ch);
        }
        LinearLayout.LayoutParams twLp = UiSheetComponents.matchWrap();
        twLp.setMargins(padH, host.dp(4), padH, host.dp(6));
        card.addView(typeGroup, twLp);

        EditText urlEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiWebSearchEndpointLabel), draft.endpointUrl,
                AiToolConnector.TYPE_MCP_HTTP.equals(typeRef[0])
                        ? "https://mcp.example.com/mcp"
                        : "https://api.tavily.com/search",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, padH, host.dp(10));
        urlEtRef[0] = urlEt;

        final String lockedApiKey = AiKeyStore.isProtected(draft.apiKey) ? draft.apiKey : null;
        final String lockedHeaders = AiKeyStore.isProtected(draft.extraHeadersJson) ? draft.extraHeadersJson : null;

        EditText keyEt = AiSettingsSheet.addSecretField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiWebSearchApiKeyLabel),
                lockedApiKey != null ? "" : draft.apiKey,
                Translator.get(Keys.AiToolApiKeyHint),
                false, padH, host.dp(10));

        // Collapsible Advanced section (Extra Headers JSON, auto-expanded only when already populated)
        final boolean[] advExpanded = {!TextUtils.isEmpty(draft.extraHeadersJson)};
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
        advSection.setVisibility(advExpanded[0] ? View.VISIBLE : View.GONE);

        EditText headersEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, advSection,
                Translator.get(Keys.AiExtraHeadersLabel),
                lockedHeaders != null ? "" : draft.extraHeadersJson,
                "{\"X-API-Key\":\"...\"}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, host.dp(4));
        headersEt.setMinLines(1);
        headersEt.setMaxLines(2);
        headersEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        headersEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        Runnable syncAdvLabel = () -> {
            String arrow = advExpanded[0] ? "\u25B4" : "\u25BE";
            advToggleTv.setText(Translator.get(Keys.AiAdvancedOptions) + "  " + arrow);
        };
        syncAdvLabel.run();
        advToggleRow.setOnClickListener(v -> {
            advExpanded[0] = !advExpanded[0];
            advSection.setVisibility(advExpanded[0] ? View.VISIBLE : View.GONE);
            syncAdvLabel.run();
        });
        card.addView(advSection, UiSheetComponents.matchWrap());

        // MCP-only fields (hidden cleanly when REST Search is chosen)
        EditText toolNameEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, mcpSection,
                Translator.get(Keys.AiWebSearchToolNameLabel), draft.defaultToolName,
                "web_search",
                InputType.TYPE_CLASS_TEXT, padH, host.dp(8));

        TextView discStatusTv = new TextView(host.activity);
        discStatusTv.setTextColor(host.p.textSecondary);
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
        mcpSection.addView(discStatusTv, dsLp);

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
            probe.type = typeRef[0];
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
                        draft.discoveredTools = tools != null ? new ArrayList<>(tools) : new ArrayList<>();
                        List<String> names = new ArrayList<>();
                        for (AiToolConnector.ToolSpec ts : draft.discoveredTools) names.add(ts.name);
                        discStatusTv.setVisibility(View.VISIBLE);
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
        mcpSection.addView(discBtn, dbLp);
        card.addView(mcpSection, UiSheetComponents.matchWrap());

        // REST-only connection test section (mirrors Discover Tools for HTTPS Search REST)
        TextView restStatusTv = new TextView(host.activity);
        restStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        AiSettingsSheet.applyRtlGravity(restStatusTv, host.rtl);
        restStatusTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams rsLp = UiSheetComponents.matchWrap();
        rsLp.setMargins(padH, host.dp(8), padH, 0);
        restSection.addView(restStatusTv, rsLp);

        TextView restTestBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiTestConnection), UiSheetComponents.BUTTON_ACCENT_SOFT);
        LinearLayout.LayoutParams rtLp = UiSheetComponents.matchWrap();
        rtLp.setMargins(padH, host.dp(10), padH, 0);
        restTestBtn.setOnClickListener(v -> {
            String u = AiSettingsSheet.trimmedText(urlEt);
            String err = SsrfGuard.validateHttpsEndpointUrlSyntax(u);
            if (err != null) {
                host.showToast(err, true);
                return;
            }
            AiToolConnector probe = draft.copy();
            probe.type = typeRef[0];
            probe.endpointUrl = u;
            probe.apiKey = AiSettingsSheet.resolveSecret(keyEt, lockedApiKey);
            probe.extraHeadersJson = AiSettingsSheet.resolveSecret(headersEt, lockedHeaders);
            restTestBtn.setEnabled(false);
            restStatusTv.setVisibility(View.VISIBLE);
            restStatusTv.setTextColor(host.p.textSecondary);
            restStatusTv.setText(Translator.get(Keys.AiThinking));
            AiExecutors.io().execute(() -> {
                AiHttpClient.TestResult res = AiMcpClient.testRestSearchConnector(probe);
                host.main.post(() -> {
                    if (!host.isAlive()) return;
                    restTestBtn.setEnabled(true);
                    if (res.ok) {
                        restStatusTv.setTextColor(host.p.tokens.successGreen);
                        restStatusTv.setText(Translator.get(Keys.AiTestSuccess, res.latencyMs, res.preview));
                    } else {
                        restStatusTv.setTextColor(host.p.tokens.dangerRed);
                        restStatusTv.setText(Translator.get(Keys.AiTestFailed) + ": " + res.error);
                    }
                });
            });
        });
        restSection.addView(restTestBtn, rtLp);
        card.addView(restSection, UiSheetComponents.matchWrap());

        syncModeVisibility.run();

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
            draft.name = AiSettingsSheet.trimmedText(nameEt);
            draft.type = typeRef[0];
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
