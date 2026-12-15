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

import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.features.ai.tools.AiWebSearchClient;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Tools &amp; MCP connectors, Telegram AI integrations, and Privacy &amp; Guardrails tab
 * extracted from {@link AiPlatformSheet}.
 */
final class AiToolsTabPage {

    private AiToolsTabPage() {}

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

        UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, toolsCard,
                "+ " + Translator.get(Keys.AiAddToolConnector), p.tokens.accentText, true,
                () -> openToolConnectorEditor(
                        activity, sheet, p, mediumTf, rtl,
                        AiToolConnector.createBlank(AiConfig.generateToolConnectorId(), AiToolConnector.TYPE_MCP_HTTP),
                        true, main, dismissed, showToast, callbacks));

        LinearLayout.LayoutParams tcLp = UiSheetComponents.matchWrap();
        tcLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(toolsCard, tcLp);

        // Card 2: Telegram Integrations (in-place switch updates keep 180ms slide animation smooth)
        LinearLayout intCard = UiSheetComponents.createCard(activity, p);
        intCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiIntegrationsSection),
                Color.rgb(99, 102, 241), UiVectorIcons.ICON_SPARKLES));

        UiSheetComponents.addToggleRow(activity, p, null, rtl, intCard,
                Translator.get(Keys.AiReplaceNativeTelegram), Translator.get(Keys.AiReplaceNativeTelegramDesc),
                () -> AiConfig.getState().replaceNativeTelegramAi,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.replaceNativeTelegramAi = val;
                    AiConfig.saveState(st);
                },
                callbacks::onExternalChanged, true);

        String sttDesc = Translator.get(Keys.AiHijackNativeTranscribeDesc);
        if (AiSttEngine.isAudioSttAnthropic()) {
            sttDesc = sttDesc + "\n" + Translator.get(Keys.AiVoiceAnthropicNote);
        }
        UiSheetComponents.addToggleRow(activity, p, null, rtl, intCard,
                Translator.get(Keys.AiHijackNativeTranscribe), sttDesc,
                () -> AiConfig.getState().hijackNativeTranscribe,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.hijackNativeTranscribe = val;
                    AiConfig.saveState(st);
                },
                callbacks::onExternalChanged, true);

        UiSheetComponents.addToggleRow(activity, p, null, rtl, intCard,
                Translator.get(Keys.AiSttCleanupPass), Translator.get(Keys.AiSttCleanupPassDesc),
                () -> AiConfig.getState().sttCleanupPass,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.sttCleanupPass = val;
                    AiConfig.saveState(st);
                },
                callbacks::onExternalChanged, true);

        UiSheetComponents.addToggleRow(activity, p, null, rtl, intCard,
                Translator.get(Keys.AiVoiceDictation), Translator.get(Keys.AiVoiceDictationDesc),
                () -> AiConfig.getState().enableVoiceDictation,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.enableVoiceDictation = val;
                    AiConfig.saveState(st);
                },
                callbacks::onExternalChanged, true);

        LinearLayout.LayoutParams icLp = UiSheetComponents.matchWrap();
        icLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(intCard, icLp);

        // Card 3: Privacy & Guardrails
        LinearLayout privCard = UiSheetComponents.createCard(activity, p);
        privCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiTabPrivacy),
                Color.rgb(52, 199, 89), UiVectorIcons.ICON_VAULT));

        UiSheetComponents.addToggleRow(activity, p, null, rtl, privCard,
                Translator.get(Keys.AiPrivacySecretChats), Translator.get(Keys.AiPrivacySecretChatsDesc),
                () -> AiConfig.getState().blockSecretChats,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.blockSecretChats = val;
                    AiConfig.saveState(st);
                },
                callbacks::onExternalChanged, true);

        UiSheetComponents.addToggleRow(activity, p, null, rtl, privCard,
                Translator.get(Keys.AiPrivacyHiddenChats), Translator.get(Keys.AiPrivacyHiddenChatsDesc),
                () -> AiConfig.getState().blockHiddenChats,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.blockHiddenChats = val;
                    AiConfig.saveState(st);
                },
                callbacks::onExternalChanged, true);

        privCard.addView(UiSheetComponents.createDivider(activity, p));
        AiPlatformSheet.addFieldLabel(activity, p, mediumTf, rtl, privCard,
                Translator.get(Keys.AiMaxConcurrency), padH, AndroidHelpers.dp(activity, 12));
        TextView cDesc = new TextView(activity);
        cDesc.setText(Translator.get(Keys.AiMaxConcurrencyDesc));
        cDesc.setTextColor(p.textSecondary);
        cDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        cDesc.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        cDesc.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams cdLp = UiSheetComponents.matchWrap();
        cdLp.setMargins(padH, AndroidHelpers.dp(activity, 2), padH, AndroidHelpers.dp(activity, 8));
        privCard.addView(cDesc, cdLp);

        UiWrapFlowLayout cGroup = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
        int[] concOpts = new int[]{1, 2, 4, 6, 8};
        final int[] activeConc = new int[]{AiConfig.getState().maxConcurrency};
        List<TextView> concChips = new ArrayList<>();
        for (int n : concOpts) {
            TextView chip = AiPlatformSheet.buildSelectChip(activity, p, mediumTf, String.valueOf(n), n == activeConc[0]);
            concChips.add(chip);
            chip.setOnClickListener(v -> {
                if (activeConc[0] != n) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                activeConc[0] = n;
                AiConfig.State st = AiConfig.getMutableCopy();
                st.maxConcurrency = n;
                AiConfig.saveState(st);
                for (int k = 0; k < concOpts.length; k++) {
                    AiPlatformSheet.styleSelectChip(activity, p, mediumTf, concChips.get(k), concOpts[k] == n);
                }
                callbacks.onExternalChanged();
            });
            cGroup.addView(chip);
        }
        LinearLayout.LayoutParams cgLp = UiSheetComponents.matchWrap();
        cgLp.setMargins(padH, 0, padH, AndroidHelpers.dp(activity, 14));
        privCard.addView(cGroup, cgLp);

        privCard.addView(UiSheetComponents.createDivider(activity, p));
        AiPlatformSheet.addFieldLabel(activity, p, mediumTf, rtl, privCard,
                Translator.get(Keys.AiDefaultContextMessages), padH, AndroidHelpers.dp(activity, 12));
        TextView ctxDesc = new TextView(activity);
        ctxDesc.setText(Translator.get(Keys.AiDefaultContextMessagesDesc));
        ctxDesc.setTextColor(p.textSecondary);
        ctxDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        ctxDesc.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        ctxDesc.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams ctxDescLp = UiSheetComponents.matchWrap();
        ctxDescLp.setMargins(padH, AndroidHelpers.dp(activity, 2), padH, AndroidHelpers.dp(activity, 8));
        privCard.addView(ctxDesc, ctxDescLp);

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
                AiPlatformSheet.styleSelectChip(activity, p, mediumTf, ctxChips.get(k), sel);
            }
            if (customCtxChipRef[0] != null) {
                boolean customSel = !matchesPreset && activeCtx[0] > 0;
                customCtxChipRef[0].setText(customSel
                        ? Translator.get(Keys.AiContextCustomCountValue, activeCtx[0])
                        : Translator.get(Keys.AiContextCustomCount));
                AiPlatformSheet.styleSelectChip(activity, p, mediumTf, customCtxChipRef[0], customSel);
            }
        };
        for (int n : ctxOpts) {
            TextView chip = AiPlatformSheet.buildSelectChip(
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
        customCtxChipRef[0] = AiPlatformSheet.buildSelectChip(
                activity, p, mediumTf, Translator.get(Keys.AiContextCustomCount), false);
        customCtxChipRef[0].setOnClickListener(v -> AiMessageMenuHooks.promptCustomMessageCount(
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
        privCard.addView(ctxGroup, dcgLp);

        page.addView(privCard, UiSheetComponents.matchWrap());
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

        String host = AiPlatformSheet.extractHost(tc.endpointUrl);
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
            AiPlatformSheet.SheetCallbacks callbacks) {
        LinearLayout sub = sheet.pushPage(
                Translator.get(isNew ? Keys.AiAddToolConnector : Keys.AiEditToolConnector), null);
        if (sub == null) return;

        int padH = AndroidHelpers.dp(activity, 16);

        LinearLayout card = UiSheetComponents.createCard(activity, p);

        EditText nameEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiToolNameLabel), draft.name, "e.g. Tavily MCP / Brave Search",
                InputType.TYPE_CLASS_TEXT, padH, AndroidHelpers.dp(activity, 14));

        // Connector Type selector
        AiPlatformSheet.addFieldLabel(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiToolTypeLabel), padH, AndroidHelpers.dp(activity, 10));
        final String[] typeRef = {draft.type};
        LinearLayout typeWrap = new LinearLayout(activity);
        typeWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams twLp = UiSheetComponents.matchWrap();
        twLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 6));
        card.addView(typeWrap, twLp);
        Runnable[] rebuildType = new Runnable[1];
        rebuildType[0] = () -> {
            typeWrap.removeAllViews();
            UiWrapFlowLayout grp = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
            String[][] opts = new String[][]{
                    {AiToolConnector.TYPE_MCP_HTTP, Translator.get(Keys.AiToolTypeMcp)},
                    {AiToolConnector.TYPE_REST_SEARCH, Translator.get(Keys.AiToolTypeRest)}
            };
            for (String[] o : opts) {
                TextView ch = AiPlatformSheet.buildSelectChip(activity, p, mediumTf, o[1], o[0].equals(typeRef[0]));
                ch.setOnClickListener(v -> {
                    if (!o[0].equals(typeRef[0])) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    typeRef[0] = o[0];
                    rebuildType[0].run();
                });
                grp.addView(ch);
            }
            typeWrap.addView(grp, UiSheetComponents.matchWrap());
        };
        rebuildType[0].run();

        EditText urlEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiWebSearchEndpointLabel), draft.endpointUrl,
                "https://mcp.example.com/mcp",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, padH, AndroidHelpers.dp(activity, 10));

        EditText keyEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiWebSearchApiKeyLabel), draft.apiKey,
                "Optional Bearer API key",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, padH, AndroidHelpers.dp(activity, 10));

        EditText headersEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiExtraHeadersLabel), draft.extraHeadersJson,
                "{\"X-API-Key\":\"...\"}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, AndroidHelpers.dp(activity, 10));
        headersEt.setMinLines(1);
        headersEt.setMaxLines(2);
        headersEt.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        headersEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        EditText toolNameEt = AiPlatformSheet.addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiWebSearchToolNameLabel), draft.defaultToolName,
                "web_search",
                InputType.TYPE_CLASS_TEXT, padH, AndroidHelpers.dp(activity, 10));

        // Optional live MCP tools/list discovery button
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
        card.addView(discStatusTv, dsLp);

        AiPlatformSheet.ToolDiscoveryHook discHook = AiPlatformSheet.getToolDiscoveryHook();
        if (discHook != null) {
            TextView discBtn = AiPlatformSheet.buildTintedAccentButton(
                    activity, p, mediumTf, Translator.get(Keys.AiDiscoverTools));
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
                probe.apiKey = keyEt.getText() != null ? keyEt.getText().toString().trim() : "";
                probe.extraHeadersJson = headersEt.getText() != null ? headersEt.getText().toString().trim() : "";
                discBtn.setEnabled(false);
                discBtn.setText(Translator.get(Keys.AiThinking));
                AiPlatformSheet.IO_EXECUTOR.execute(() -> {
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
                            showToast.accept(t.getMessage() != null ? t.getMessage() : Translator.get(Keys.AiToolsDiscoveryFailed), true);
                        });
                    }
                });
            });
            card.addView(discBtn, dbLp);
        }

        LinearLayout btnBar = new LinearLayout(activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);

        if (!isNew) {
            TextView delBtn = AiPlatformSheet.buildDangerButton(
                    activity, p, mediumTf, Translator.get(Keys.AiDeleteToolConnector));
            delBtn.setOnClickListener(v -> {
                String connName = !TextUtils.isEmpty(draft.name) ? draft.name : draft.endpointUrl;
                AiPlatformSheet.confirmDelete(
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

        TextView saveBtn = AiPlatformSheet.buildPrimaryButton(
                activity, p, mediumTf, Translator.get(Keys.AiSaveWebSearch));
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
            draft.apiKey = keyEt.getText() != null ? keyEt.getText().toString().trim() : "";
            draft.extraHeadersJson = headersEt.getText() != null ? headersEt.getText().toString().trim() : "";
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
