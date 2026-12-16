package com.magiii.televipnext.features.ai.ui;

import android.graphics.Color;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;

/**
 * Providers tab for {@link AiSettingsSheet}: displays configured providers with live enable
 * toggles and offers 1-tap preset onboarding tiles when no provider is configured yet.
 */
final class AiProvidersTabPage {

    static final class ProviderPreset {
        final String name;
        final AiProtocol protocol;
        final String baseUrl;

        ProviderPreset(String name, AiProtocol protocol, String baseUrl) {
            this.name = name;
            this.protocol = protocol;
            this.baseUrl = baseUrl;
        }
    }

    static final ProviderPreset[] PRESETS = {
            new ProviderPreset("OpenAI", AiProtocol.OPENAI_RESPONSES, "https://api.openai.com/v1"),
            new ProviderPreset("Gemini", AiProtocol.GEMINI_NATIVE, "https://generativelanguage.googleapis.com/v1beta"),
            new ProviderPreset("Anthropic", AiProtocol.ANTHROPIC, "https://api.anthropic.com/v1"),
            new ProviderPreset("DeepSeek", AiProtocol.OPENAI_CHAT_COMPLETIONS, "https://api.deepseek.com/v1"),
            new ProviderPreset("OpenRouter", AiProtocol.OPENAI_CHAT_COMPLETIONS, "https://openrouter.ai/api/v1"),
            new ProviderPreset("Groq", AiProtocol.OPENAI_CHAT_COMPLETIONS, "https://api.groq.com/openai/v1"),
            new ProviderPreset("Ollama", AiProtocol.OPENAI_CHAT_COMPLETIONS, "http://127.0.0.1:11434/v1")
    };

    private AiProvidersTabPage() {}

    static void rebuild(AiSettingsSheet.SettingsHost host, LinearLayout page) {
        page.removeAllViews();
        AiConfig.State state = AiConfig.getState();
        int padH = host.dp(16);

        LinearLayout listCard = UiSheetComponents.createCard(host.activity, host.p);
        listCard.addView(UiSheetComponents.createSectionHeaderRow(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiTabProviders),
                Color.rgb(124, 77, 255), UiVectorIcons.ICON_SPARKLES));

        if (state.providers.isEmpty()) {
            TextView empty = new TextView(host.activity);
            empty.setText(Translator.get(Keys.AiNoProviders));
            empty.setTextColor(host.p.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            empty.setLineSpacing(host.dp(2f), 1f);
            AiSettingsSheet.applyRtlGravity(empty, host.rtl);
            LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
            lp.setMargins(padH, host.dp(4), padH, host.dp(10));
            listCard.addView(empty, lp);

            AiSettingsSheet.addFieldLabel(host.activity, host.p, host.mediumTf, host.rtl, listCard,
                    Translator.get(Keys.AiQuickPresetsLabel), padH, host.dp(2));
            UiWrapFlowLayout presetGrid = new UiWrapFlowLayout(host.activity, 7f, 7f, host.rtl);
            for (ProviderPreset preset : PRESETS) {
                TextView chip = UiSheetComponents.createSelectChip(
                        host.activity, host.p, host.mediumTf, preset.name, false);
                chip.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    AiProvider prefilled = AiProvider.createBlank(
                            AiConfig.generateProviderId(), preset.protocol);
                    prefilled.name = preset.name;
                    prefilled.baseUrl = preset.baseUrl;
                    AiProviderEditorPage.open(host, prefilled, true);
                });
                presetGrid.addView(chip);
            }
            LinearLayout.LayoutParams pgLp = UiSheetComponents.matchWrap();
            pgLp.setMargins(padH, host.dp(4), padH, host.dp(12));
            listCard.addView(presetGrid, pgLp);
        } else {
            AiResolvedModel def = state.resolveModel(AiTaskSlot.DEFAULT_CHAT);
            String defaultProvId = def != null ? def.getProviderId() : "";
            for (AiProvider prov : state.providers) {
                listCard.addView(UiSheetComponents.createDivider(host.activity, host.p));
                String title = prov.name + (prov.id.equals(defaultProvId) ? "  \u2605" : "");
                int keyCount = prov.getApiKeyPool().size();
                int enabledModels = prov.getEnabledModels().size();
                String authBit = prov.isLocalEndpoint()
                        ? Translator.get(Keys.AiProviderAuthLocal)
                        : (keyCount > 0
                                ? (keyCount == 1
                                        ? Translator.get(Keys.AiProviderAuthKeyOk)
                                        : Translator.get(Keys.AiProviderAuthKeyCount, keyCount))
                                : Translator.get(Keys.AiProviderAuthNoKey));
                String subtitle = Translator.get(Keys.AiModelCount, enabledModels)
                        + "  \u00B7  " + prov.resolveProtocol().displayName + "  \u00B7  " + authBit;
                int subColor = 0;
                if (prov.enabled && !prov.isConnectionReady()) {
                    subColor = host.p.tokens.dangerRed;
                } else if (prov.enabled && enabledModels == 0) {
                    subColor = host.p.tokens.warningOrange;
                }
                listCard.addView(AiSettingsSheet.buildSwitchItemRow(
                        host.activity, host.p, host.mediumTf, host.rtl,
                        null, title, subtitle, subColor, 0, null, prov.enabled,
                        () -> AiProviderEditorPage.open(host, prov.copy(), false),
                        enabled -> {
                            AiConfig.update(next -> {
                                AiProvider found = next.findProviderById(prov.id);
                                if (found != null) found.enabled = enabled;
                            });
                            host.callbacks.onProviderToggled();
                        }));
            }
        }

        host.ui.actionText(listCard, AiSettingsSheet.OPT_ADD_PROVIDER.id,
                "+ " + Translator.get(Keys.AiAddProvider), host.p.tokens.accentText, true,
                () -> AiProviderEditorPage.open(
                        host,
                        AiProvider.createBlank(AiConfig.generateProviderId(), AiProtocol.OPENAI_RESPONSES),
                        true));

        page.addView(listCard, UiSheetComponents.matchWrap());
    }
}
