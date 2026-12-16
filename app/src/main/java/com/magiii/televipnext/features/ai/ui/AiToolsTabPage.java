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
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiKeyStore;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.features.ai.tools.AiWebSearchClient;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Tools &amp; MCP connectors, Telegram AI integrations, and Privacy &amp; Guardrails tab
 * built directly on {@link UiSheetScope} with zero cross-layer hook imports.
 */
final class AiToolsTabPage {

    private static final int[] CONCURRENCY_VALUES = new int[]{1, 2, 4, 6, 8};

    private AiToolsTabPage() {}

    static void rebuild(
            Activity activity,
            UiBottomSheet sheet,
            UiSheetScope ui,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout page,
            Handler main,
            AtomicBoolean dismissed,
            BiConsumer<String, Boolean> showToast,
            AiSettingsSheet.SheetCallbacks callbacks) {
        page.removeAllViews();
        int padH = AndroidHelpers.dp(activity, 16);
        AiConfig.State state = AiConfig.getState();

        // Card 1: Modular Tools & MCP Connectors
        LinearLayout toolsCard = UiSheetComponents.createCard(activity, p);
        toolsCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiToolsMcpSection),
                Color.rgb(245, 158, 11), UiVectorIcons.ICON_CONNECTIONS));

        if (state.toolConnectors.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText(Translator.get(Keys.AiNoToolConnectors));
            empty.setTextColor(p.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            empty.setLineSpacing(AndroidHelpers.dp(activity, 2f), 1f);
            empty.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            empty.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
            lp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 10));
            toolsCard.addView(empty, lp);
        } else {
            for (AiToolConnector tc : state.toolConnectors) {
                toolsCard.addView(UiSheetComponents.createDivider(activity, p));
                toolsCard.addView(buildToolConnectorRow(
                        activity, p, mediumTf, rtl, tc,
                        () -> openToolConnectorEditor(
                                activity, sheet, p, mediumTf, rtl, tc.copy(), false,
                                main, dismissed, showToast, callbacks),
                        en -> {
                            AiConfig.State next = AiConfig.getMutableCopy();
                            AiToolConnector match = next.findToolConnectorById(tc.id);
                            if (match != null) {
                                match.enabled = en;
                                AiConfig.saveState(next);
                                callbacks.onExternalChanged();
                            }
                        }));
            }
        }

        ui.actionText(toolsCard, AiSettingsSheet.OPT_ADD_TOOL_CONNECTOR.id,
                "+ " + Translator.get(Keys.AiAddToolConnector), p.tokens.accentText, true,
                () -> openToolConnectorEditor(
                        activity, sheet, p, mediumTf, rtl,
                        AiToolConnector.createBlank(AiConfig.generateToolConnectorId(), AiToolConnector.TYPE_MCP_HTTP),
                        true, main, dismissed, showToast, callbacks));

        LinearLayout.LayoutParams tcLp = UiSheetComponents.matchWrap();
        tcLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(toolsCard, tcLp);

        // Card 2: Telegram Integrations
        LinearLayout intCard = UiSheetComponents.createCard(activity, p);
        intCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiIntegrationsSection),
                Color.rgb(99, 102, 241), UiVectorIcons.ICON_SPARKLES));

        ui.toggle(intCard, AiSettingsSheet.OPT_REPLACE_NATIVE_TELEGRAM,
                () -> AiConfig.getState().replaceNativeTelegramAi,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.replaceNativeTelegramAi = val;
                    AiConfig.saveState(st);
                },
                callbacks::onExternalChanged, true);

        final View[] cleanupRowRef = new View[1];
        Runnable syncCleanupDim = () -> {
            AiConfig.State cur = AiConfig.getState();
            boolean sttActive = cur.hijackNativeTranscribe || cur.enableVoiceDictation;
            ui.applyEnabledAlpha(sttActive, cleanupRowRef[0]);
        };

        String sttDesc = Translator.get(Keys.AiHijackNativeTranscribeDesc);
        if (AiSttEngine.isAudioSttAnthropic()) {
            sttDesc = sttDesc + "\n" + Translator.get(Keys.AiVoiceAnthropicNote);
        }
        ui.toggleText(intCard, AiSettingsSheet.OPT_HIJACK_NATIVE_TRANSCRIBE.id,
                Translator.get(Keys.AiHijackNativeTranscribe), sttDesc,
                () -> AiConfig.getState().hijackNativeTranscribe,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.hijackNativeTranscribe = val;
                    AiConfig.saveState(st);
                    syncCleanupDim.run();
                },
                callbacks::onExternalChanged, true);

        ui.toggle(intCard, AiSettingsSheet.OPT_VOICE_DICTATION,
                () -> AiConfig.getState().enableVoiceDictation,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.enableVoiceDictation = val;
                    AiConfig.saveState(st);
                    syncCleanupDim.run();
                },
                callbacks::onExternalChanged, true);

        ui.toggle(intCard, AiSettingsSheet.OPT_STT_CLEANUP_PASS,
                () -> AiConfig.getState().sttCleanupPass,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.sttCleanupPass = val;
                    AiConfig.saveState(st);
                },
                callbacks::onExternalChanged, true);
        cleanupRowRef[0] = intCard.getChildCount() > 0 ? intCard.getChildAt(intCard.getChildCount() - 1) : null;
        syncCleanupDim.run();

        LinearLayout.LayoutParams icLp = UiSheetComponents.matchWrap();
        icLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(intCard, icLp);

        // Card 3: Privacy & Guardrails
        LinearLayout privCard = UiSheetComponents.createCard(activity, p);
        privCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiTabPrivacy),
                Color.rgb(52, 199, 89), UiVectorIcons.ICON_VAULT));

        ui.toggle(privCard, AiSettingsSheet.OPT_PRIVACY_SECRET_CHATS,
                () -> AiConfig.getState().blockSecretChats,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.blockSecretChats = val;
                    AiConfig.saveState(st);
                },
                callbacks::onExternalChanged, true);

        ui.toggle(privCard, AiSettingsSheet.OPT_PRIVACY_HIDDEN_CHATS,
                () -> AiConfig.getState().blockHiddenChats,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.blockHiddenChats = val;
                    AiConfig.saveState(st);
                },
                callbacks::onExternalChanged, true);

        ui.chips(privCard, AiSettingsSheet.OPT_MAX_CONCURRENCY,
                new String[]{"1", "2", "4", "6", "8"},
                () -> concurrencyIndex(AiConfig.getState().maxConcurrency),
                idx -> {
                    int chosen = CONCURRENCY_VALUES[Math.max(0, Math.min(idx, CONCURRENCY_VALUES.length - 1))];
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.maxConcurrency = chosen;
                    AiConfig.saveState(st);
                    callbacks.onExternalChanged();
                },
                true);

        // Default Context Messages (presets + custom numeric dialog)
        privCard.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout ctxBlock = new LinearLayout(activity);
        ctxBlock.setOrientation(LinearLayout.VERTICAL);

        AiSettingsSheet.addFieldLabel(activity, p, mediumTf, rtl, ctxBlock,
                Translator.get(Keys.AiDefaultContextMessages), padH, AndroidHelpers.dp(activity, 12));
        TextView ctxDesc = new TextView(activity);
        ctxDesc.setText(Translator.get(Keys.AiDefaultContextMessagesDesc));
        ctxDesc.setTextColor(p.textSecondary);
        ctxDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        ctxDesc.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        ctxDesc.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams ctxDescLp = UiSheetComponents.matchWrap();
        ctxDescLp.setMargins(padH, AndroidHelpers.dp(activity, 2), padH, AndroidHelpers.dp(activity, 8));
        ctxBlock.addView(ctxDesc, ctxDescLp);

        UiWrapFlowLayout ctxGroup = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
        int[] ctxOpts = new int[]{0, 10, 20, 40};
        final int[] activeCtx = new int[]{Math.max(0, Math.min(500, AiConfig.getState().defaultContextMessages))};
        List<TextView> ctxChips = new ArrayList<>();
        final TextView[] customCtxChipRef = new TextView[1];
        Runnable refreshDefaultCtxChips = () -> {
            boolean matchesPreset = false;
            for (int k = 0; k < ctxOpts.length; k++) {
                boolean sel = ctxOpts[k] == activeCtx[0];
                if (sel) matchesPreset = true;
                AiSettingsSheet.styleSelectChip(activity, p, mediumTf, ctxChips.get(k), sel);
            }
            if (customCtxChipRef[0] != null) {
                boolean customSel = !matchesPreset && activeCtx[0] > 0;
                customCtxChipRef[0].setText(customSel
                        ? Translator.get(Keys.AiContextCustomCountValue, activeCtx[0])
                        : Translator.get(Keys.AiContextCustomCount));
                AiSettingsSheet.styleSelectChip(activity, p, mediumTf, customCtxChipRef[0], customSel);
            }
        };
        for (int n : ctxOpts) {
            TextView chip = AiSettingsSheet.buildSelectChip(
                    activity, p, mediumTf, String.valueOf(n), n == activeCtx[0]);
            ctxChips.add(chip);
            chip.setOnClickListener(v -> {
                if (activeCtx[0] != n) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                activeCtx[0] = n;
                AiConfig.State st = AiConfig.getMutableCopy();
                st.defaultContextMessages = n;
                AiConfig.saveState(st);
                refreshDefaultCtxChips.run();
                callbacks.onExternalChanged();
            });
            ctxGroup.addView(chip);
        }
        customCtxChipRef[0] = AiSettingsSheet.buildSelectChip(
                activity, p, mediumTf, Translator.get(Keys.AiContextCustomCount), false);
        customCtxChipRef[0].setOnClickListener(v -> AiSettingsSheet.promptCustomMessageCount(
                activity,
                activeCtx[0] > 0 ? activeCtx[0] : 20,
                chosen -> {
                    activeCtx[0] = chosen;
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.defaultContextMessages = chosen;
                    AiConfig.saveState(st);
                    refreshDefaultCtxChips.run();
                    callbacks.onExternalChanged();
                }));
        ctxGroup.addView(customCtxChipRef[0]);
        refreshDefaultCtxChips.run();

        LinearLayout.LayoutParams dcgLp = UiSheetComponents.matchWrap();
        dcgLp.setMargins(padH, 0, padH, AndroidHelpers.dp(activity, 14));
        ctxBlock.addView(ctxGroup, dcgLp);
        privCard.addView(ctxBlock, UiSheetComponents.matchWrap());
        ui.bind(ctxBlock, AiSettingsSheet.OPT_DEFAULT_CONTEXT_MESSAGES);

        page.addView(privCard, UiSheetComponents.matchWrap());
    }

    private static int concurrencyIndex(int value) {
        for (int i = 0; i < CONCURRENCY_VALUES.length; i++) {
            if (CONCURRENCY_VALUES[i] == value) return i;
        }
        return 2;
    }

    private static View buildToolConnectorRow(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            AiToolConnector tc, Runnable onEdit, Consumer<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 54));
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(activity);
        title.setText(tc.name);
        title.setTextColor(tc.enabled ? p.textPrimary : p.textMuted);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        title.setTypeface(mediumTf);
        title.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        title.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        col.addView(title, UiSheetComponents.matchWrap());

        String host = AiSettingsSheet.extractHost(tc.endpointUrl);
        String typeLabel = tc.isMcp()
                ? Translator.get(Keys.AiToolTypeMcp)
                : Translator.get(Keys.AiToolTypeRest);
        String countBit = !tc.discoveredTools.isEmpty()
                ? (" \u00B7 " + Translator.get(Keys.AiToolDiscoveredCount, tc.discoveredTools.size()))
                : "";
        TextView sub = new TextView(activity);
        sub.setText(typeLabel + (host.isEmpty() ? "" : (" \u00B7 " + host)) + countBit);
        sub.setTextColor(p.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        sub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        sub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        col.addView(sub, UiSheetComponents.matchWrap());

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, tc.enabled, p);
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

    private static void openToolConnectorEditor(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiToolConnector draft,
            boolean isNew,
            Handler main,
            AtomicBoolean dismissed,
            BiConsumer<String, Boolean> showToast,
            AiSettingsSheet.SheetCallbacks callbacks) {
        LinearLayout sub = sheet.pushPage(
                Translator.get(isNew ? Keys.AiAddToolConnector : Keys.AiEditToolConnector), null);
        if (sub == null) return;

        int padH = AndroidHelpers.dp(activity, 16);
        LinearLayout card = UiSheetComponents.createCard(activity, p);

        EditText nameEt = AiSettingsSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiToolNameLabel), draft.name, "e.g. Tavily MCP / Brave Search",
                InputType.TYPE_CLASS_TEXT, padH, AndroidHelpers.dp(activity, 14));

        AiSettingsSheet.addFieldLabel(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiToolTypeLabel), padH, AndroidHelpers.dp(activity, 10));
        final String[] typeRef = {draft.type};
        LinearLayout typeWrap = new LinearLayout(activity);
        typeWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams twLp = UiSheetComponents.matchWrap();
        twLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 6));
        card.addView(typeWrap, twLp);

        final LinearLayout[] mcpSectionRef = new LinearLayout[1];
        Runnable syncMcpVisibility = () -> {
            if (mcpSectionRef[0] != null) {
                boolean isMcp = AiToolConnector.TYPE_MCP_HTTP.equals(typeRef[0]);
                mcpSectionRef[0].setVisibility(isMcp ? View.VISIBLE : View.GONE);
            }
        };

        Runnable[] rebuildType = new Runnable[1];
        rebuildType[0] = () -> {
            typeWrap.removeAllViews();
            UiWrapFlowLayout grp = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
            String[][] opts = new String[][]{
                    {AiToolConnector.TYPE_MCP_HTTP, Translator.get(Keys.AiToolTypeMcp)},
                    {AiToolConnector.TYPE_REST_SEARCH, Translator.get(Keys.AiToolTypeRest)}
            };
            for (String[] o : opts) {
                TextView ch = AiSettingsSheet.buildSelectChip(activity, p, mediumTf, o[1], o[0].equals(typeRef[0]));
                ch.setOnClickListener(v -> {
                    if (!o[0].equals(typeRef[0])) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    typeRef[0] = o[0];
                    rebuildType[0].run();
                    syncMcpVisibility.run();
                });
                grp.addView(ch);
            }
            typeWrap.addView(grp, UiSheetComponents.matchWrap());
        };
        rebuildType[0].run();

        EditText urlEt = AiSettingsSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiWebSearchEndpointLabel), draft.endpointUrl,
                "https://mcp.example.com/mcp",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, padH, AndroidHelpers.dp(activity, 10));

        final String lockedApiKey = AiKeyStore.isProtected(draft.apiKey) ? draft.apiKey : null;
        final String lockedHeaders = AiKeyStore.isProtected(draft.extraHeadersJson) ? draft.extraHeadersJson : null;

        EditText keyEt = AiSettingsSheet.addSecretField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiWebSearchApiKeyLabel),
                lockedApiKey != null ? "" : draft.apiKey,
                "Optional Bearer API key",
                false, padH, AndroidHelpers.dp(activity, 10));

        EditText headersEt = AiSettingsSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiExtraHeadersLabel),
                lockedHeaders != null ? "" : draft.extraHeadersJson,
                "{\"X-API-Key\":\"...\"}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, AndroidHelpers.dp(activity, 10));
        headersEt.setMinLines(1);
        headersEt.setMaxLines(2);
        headersEt.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        headersEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        // MCP-only fields (hidden cleanly when REST Search is chosen)
        LinearLayout mcpSection = new LinearLayout(activity);
        mcpSection.setOrientation(LinearLayout.VERTICAL);
        mcpSectionRef[0] = mcpSection;

        EditText toolNameEt = AiSettingsSheet.addLabeledField(activity, p, mediumTf, rtl, mcpSection,
                Translator.get(Keys.AiWebSearchToolNameLabel), draft.defaultToolName,
                "web_search",
                InputType.TYPE_CLASS_TEXT, padH, AndroidHelpers.dp(activity, 10));

        TextView discStatusTv = new TextView(activity);
        discStatusTv.setTextColor(p.textSecondary);
        discStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        discStatusTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        discStatusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        if (!draft.discoveredTools.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (AiToolConnector.ToolSpec ts : draft.discoveredTools) names.add(ts.name);
            discStatusTv.setText(Translator.get(Keys.AiToolsDiscovered, names.size(), TextUtils.join(", ", names)));
            discStatusTv.setVisibility(View.VISIBLE);
        } else {
            discStatusTv.setVisibility(View.GONE);
        }
        LinearLayout.LayoutParams dsLp = UiSheetComponents.matchWrap();
        dsLp.setMargins(padH, AndroidHelpers.dp(activity, 8), padH, 0);
        mcpSection.addView(discStatusTv, dsLp);

        AiSettingsSheet.ToolDiscoveryHook discHook = AiSettingsSheet.getToolDiscoveryHook();
        if (discHook != null) {
            TextView discBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.AiDiscoverTools), UiSheetComponents.BUTTON_ACCENT_SOFT);
            LinearLayout.LayoutParams dbLp = UiSheetComponents.matchWrap();
            dbLp.setMargins(padH, AndroidHelpers.dp(activity, 10), padH, 0);
            discBtn.setOnClickListener(v -> {
                String u = urlEt.getText() != null ? urlEt.getText().toString().trim() : "";
                String err = AiWebSearchClient.validateEndpointUrlSyntax(u);
                if (err != null) {
                    showToast.accept(err, true);
                    return;
                }
                AiToolConnector probe = draft.copy();
                probe.type = typeRef[0];
                probe.endpointUrl = u;
                String enteredKey = keyEt.getText() != null ? keyEt.getText().toString().trim() : "";
                probe.apiKey = (enteredKey.isEmpty() && lockedApiKey != null) ? lockedApiKey : enteredKey;
                String enteredHdr = headersEt.getText() != null ? headersEt.getText().toString().trim() : "";
                probe.extraHeadersJson = (enteredHdr.isEmpty() && lockedHeaders != null) ? lockedHeaders : enteredHdr;
                discBtn.setEnabled(false);
                discBtn.setText(Translator.get(Keys.AiThinking));
                AiSettingsSheet.IO_EXECUTOR.execute(() -> {
                    try {
                        List<AiToolConnector.ToolSpec> tools = discHook.discoverTools(probe);
                        main.post(() -> {
                            if (dismissed.get()) return;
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
                        main.post(() -> {
                            if (dismissed.get()) return;
                            discBtn.setEnabled(true);
                            discBtn.setText(Translator.get(Keys.AiDiscoverTools));
                            showToast.accept(t.getMessage() != null ? t.getMessage()
                                    : Translator.get(Keys.AiToolsDiscoveryFailed), true);
                        });
                    }
                });
            });
            mcpSection.addView(discBtn, dbLp);
        }

        card.addView(mcpSection, UiSheetComponents.matchWrap());
        syncMcpVisibility.run();

        LinearLayout btnBar = new LinearLayout(activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);

        if (!isNew) {
            TextView delBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.AiDeleteToolConnector), UiSheetComponents.BUTTON_DANGER);
            delBtn.setOnClickListener(v -> {
                String connName = !TextUtils.isEmpty(draft.name) ? draft.name : draft.endpointUrl;
                AiSettingsSheet.confirmDelete(
                        activity,
                        Translator.get(Keys.AiDeleteToolConnector),
                        connName,
                        Translator.get(Keys.AiDeleteToolConnector),
                        () -> {
                            AiConfig.State st = AiConfig.getMutableCopy();
                            st.toolConnectors.removeIf(item -> item.id.equals(draft.id));
                            AiConfig.saveState(st);
                            sheet.popPage();
                            callbacks.onDataMutated();
                        });
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.setMarginEnd(AndroidHelpers.dp(activity, 8));
            btnBar.addView(delBtn, dlp);
        }

        TextView saveBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.AiSaveWebSearch), UiSheetComponents.BUTTON_PRIMARY);
        saveBtn.setOnClickListener(v -> {
            String url = urlEt.getText() != null ? urlEt.getText().toString().trim() : "";
            String err = AiWebSearchClient.validateEndpointUrlSyntax(url);
            if (err != null) {
                showToast.accept(err, true);
                return;
            }
            draft.name = nameEt.getText() != null ? nameEt.getText().toString().trim() : "";
            draft.type = typeRef[0];
            draft.endpointUrl = url;
            String enteredKey = keyEt.getText() != null ? keyEt.getText().toString().trim() : "";
            draft.apiKey = (enteredKey.isEmpty() && lockedApiKey != null) ? lockedApiKey : enteredKey;
            String enteredHdr = headersEt.getText() != null ? headersEt.getText().toString().trim() : "";
            draft.extraHeadersJson = (enteredHdr.isEmpty() && lockedHeaders != null) ? lockedHeaders : enteredHdr;
            draft.defaultToolName = toolNameEt.getText() != null ? toolNameEt.getText().toString().trim() : "web_search";
            draft.normalize();

            AiConfig.State st = AiConfig.getMutableCopy();
            boolean replaced = false;
            for (int i = 0; i < st.toolConnectors.size(); i++) {
                if (st.toolConnectors.get(i).id.equals(draft.id)) {
                    st.toolConnectors.set(i, draft);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) st.toolConnectors.add(draft);
            AiConfig.saveState(st);
            showToast.accept(Translator.get(Keys.AiWebSearchSaved), false);
            sheet.popPage();
            callbacks.onDataMutated();
        });
        btnBar.addView(saveBtn);

        LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
        bLp.setMargins(padH, AndroidHelpers.dp(activity, 14), padH, AndroidHelpers.dp(activity, 16));
        card.addView(btnBar, bLp);

        sub.addView(card, UiSheetComponents.matchWrap());
    }
}
