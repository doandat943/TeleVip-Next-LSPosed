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
 * Tools &amp; MCP connectors, Telegram AI integrations, and Privacy &amp; Guardrails tab
 * built directly on {@link AiSettingsSheet.SettingsHost} with zero cross-layer hook imports.
 */
final class AiToolsTabPage {

    private static final int[] CONCURRENCY_VALUES = {1, 2, 4, 6, 8};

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

        host.ui.chips(privCard, AiSettingsSheet.OPT_MAX_CONCURRENCY,
                new String[]{"1", "2", "4", "6", "8"},
                () -> concurrencyIndex(AiConfig.getState().maxConcurrency),
                idx -> {
                    int chosen = CONCURRENCY_VALUES[Math.max(0, Math.min(idx, CONCURRENCY_VALUES.length - 1))];
                    AiConfig.update(st -> st.maxConcurrency = chosen);
                    host.callbacks.onExternalChanged();
                },
                true);

        // Default Context Messages (presets + custom numeric dialog)
        privCard.addView(UiSheetComponents.createDivider(host.activity, host.p));
        LinearLayout ctxBlock = new LinearLayout(host.activity);
        ctxBlock.setOrientation(LinearLayout.VERTICAL);

        AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, ctxBlock,
                Translator.get(Keys.AiDefaultContextMessages), padH, host.dp(12));
        TextView ctxDesc = new TextView(host.activity);
        ctxDesc.setText(Translator.get(Keys.AiDefaultContextMessagesDesc));
        ctxDesc.setTextColor(host.p.textSecondary);
        ctxDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        AiSettingsSheet.applyRtlGravity(ctxDesc, host.rtl);
        LinearLayout.LayoutParams ctxDescLp = UiSheetComponents.matchWrap();
        ctxDescLp.setMargins(padH, host.dp(2), padH, host.dp(8));
        ctxBlock.addView(ctxDesc, ctxDescLp);

        UiWrapFlowLayout ctxGroup = new UiWrapFlowLayout(host.activity, 8f, 8f, host.rtl);
        int[] ctxOpts = {0, 10, 20, 40};
        final int[] activeCtx = {Math.max(0, Math.min(500, AiConfig.getState().defaultContextMessages))};
        List<TextView> ctxChips = new ArrayList<>(ctxOpts.length);
        TextView customCtxChip = UiSheetComponents.createSelectChip(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiContextCustomCount), false);

        Runnable refreshDefaultCtxChips = () -> {
            boolean matchesPreset = false;
            for (int k = 0; k < ctxOpts.length; k++) {
                boolean sel = ctxOpts[k] == activeCtx[0];
                if (sel) matchesPreset = true;
                UiSheetComponents.styleSelectChip(host.activity, host.p, host.mediumTf, ctxChips.get(k), sel);
            }
            boolean customSel = !matchesPreset && activeCtx[0] > 0;
            customCtxChip.setText(customSel
                    ? Translator.get(Keys.AiContextCustomCountValue, activeCtx[0])
                    : Translator.get(Keys.AiContextCustomCount));
            UiSheetComponents.styleSelectChip(host.activity, host.p, host.mediumTf, customCtxChip, customSel);
        };
        for (int n : ctxOpts) {
            TextView chip = UiSheetComponents.createSelectChip(
                    host.activity, host.p, host.mediumTf, String.valueOf(n), n == activeCtx[0]);
            ctxChips.add(chip);
            chip.setOnClickListener(v -> {
                if (activeCtx[0] != n) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                activeCtx[0] = n;
                AiConfig.update(st -> st.defaultContextMessages = n);
                refreshDefaultCtxChips.run();
                host.callbacks.onExternalChanged();
            });
            ctxGroup.addView(chip);
        }
        customCtxChip.setOnClickListener(v -> AiSettingsSheet.promptCustomMessageCount(
                host.activity,
                activeCtx[0] > 0 ? activeCtx[0] : 20,
                chosen -> {
                    activeCtx[0] = chosen;
                    AiConfig.update(st -> st.defaultContextMessages = chosen);
                    refreshDefaultCtxChips.run();
                    host.callbacks.onExternalChanged();
                }));
        ctxGroup.addView(customCtxChip);
        refreshDefaultCtxChips.run();

        LinearLayout.LayoutParams dcgLp = UiSheetComponents.matchWrap();
        dcgLp.setMargins(padH, 0, padH, host.dp(14));
        ctxBlock.addView(ctxGroup, dcgLp);
        privCard.addView(ctxBlock, UiSheetComponents.matchWrap());
        host.ui.bind(ctxBlock, AiSettingsSheet.OPT_DEFAULT_CONTEXT_MESSAGES);

        page.addView(privCard, UiSheetComponents.matchWrap());
    }

    private static int concurrencyIndex(int value) {
        for (int i = 0; i < CONCURRENCY_VALUES.length; i++) {
            if (CONCURRENCY_VALUES[i] == value) return i;
        }
        return 2;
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
                Translator.get(Keys.AiToolNameLabel), draft.name, "e.g. Tavily MCP / Brave Search",
                InputType.TYPE_CLASS_TEXT, padH, host.dp(14));

        AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiToolTypeLabel), padH, host.dp(10));
        final String[] typeRef = {draft.type};

        LinearLayout mcpSection = new LinearLayout(host.activity);
        mcpSection.setOrientation(LinearLayout.VERTICAL);
        Runnable syncMcpVisibility = () -> mcpSection.setVisibility(
                AiToolConnector.TYPE_MCP_HTTP.equals(typeRef[0]) ? View.VISIBLE : View.GONE);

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
                syncMcpVisibility.run();
            });
            typeGroup.addView(ch);
        }
        LinearLayout.LayoutParams twLp = UiSheetComponents.matchWrap();
        twLp.setMargins(padH, host.dp(4), padH, host.dp(6));
        card.addView(typeGroup, twLp);

        EditText urlEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiWebSearchEndpointLabel), draft.endpointUrl,
                "https://mcp.example.com/mcp",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, padH, host.dp(10));

        final String lockedApiKey = AiKeyStore.isProtected(draft.apiKey) ? draft.apiKey : null;
        final String lockedHeaders = AiKeyStore.isProtected(draft.extraHeadersJson) ? draft.extraHeadersJson : null;

        EditText keyEt = AiSettingsSheet.addSecretField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiWebSearchApiKeyLabel),
                lockedApiKey != null ? "" : draft.apiKey,
                "Optional Bearer API key",
                false, padH, host.dp(10));

        EditText headersEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, card,
                Translator.get(Keys.AiExtraHeadersLabel),
                lockedHeaders != null ? "" : draft.extraHeadersJson,
                "{\"X-API-Key\":\"...\"}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, host.dp(10));
        headersEt.setMinLines(1);
        headersEt.setMaxLines(2);
        headersEt.setGravity(Gravity.TOP | (host.rtl ? Gravity.RIGHT : Gravity.LEFT));
        headersEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        // MCP-only fields (hidden cleanly when REST Search is chosen)
        EditText toolNameEt = AiSettingsSheet.addLabeledField(host.activity, host.p, host.mediumTf, host.rtl, mcpSection,
                Translator.get(Keys.AiWebSearchToolNameLabel), draft.defaultToolName,
                "web_search",
                InputType.TYPE_CLASS_TEXT, padH, host.dp(10));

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
        syncMcpVisibility.run();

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
