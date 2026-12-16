package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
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
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Providers tab for {@link AiSettingsSheet}: displays configured providers with live enable
 * toggles and offers 1-tap preset onboarding tiles when no provider is configured yet.
 */
final class AiProvidersTabPage {

    static final String[][] PRESETS = {
            {"OpenAI", AiProtocol.OPENAI_RESPONSES.id, "https://api.openai.com/v1"},
            {"Gemini", AiProtocol.GEMINI_NATIVE.id, "https://generativelanguage.googleapis.com/v1beta"},
            {"Anthropic", AiProtocol.ANTHROPIC.id, "https://api.anthropic.com/v1"},
            {"DeepSeek", AiProtocol.OPENAI_CHAT_COMPLETIONS.id, "https://api.deepseek.com/v1"},
            {"OpenRouter", AiProtocol.OPENAI_CHAT_COMPLETIONS.id, "https://openrouter.ai/api/v1"},
            {"Groq", AiProtocol.OPENAI_CHAT_COMPLETIONS.id, "https://api.groq.com/openai/v1"},
            {"Ollama", AiProtocol.OPENAI_CHAT_COMPLETIONS.id, "http://127.0.0.1:11434/v1"}
    };

    private AiProvidersTabPage() {}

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
        AiConfig.State state = AiConfig.getState();
        int padH = AndroidHelpers.dp(activity, 16);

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
            lp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 10));
            listCard.addView(empty, lp);

            // 1-tap Preset onboarding grid directly in empty state
            AiSettingsSheet.addFieldLabel(activity, p, mediumTf, rtl, listCard,
                    Translator.get(Keys.AiQuickPresetsLabel), padH, AndroidHelpers.dp(activity, 2));
            UiWrapFlowLayout presetGrid = new UiWrapFlowLayout(activity, 7f, 7f, rtl);
            for (String[] preset : PRESETS) {
                TextView chip = AiSettingsSheet.buildSelectChip(activity, p, mediumTf, preset[0], false);
                chip.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    AiProvider prefilled = AiProvider.createBlank(
                            AiConfig.generateProviderId(), AiProtocol.fromId(preset[1]));
                    prefilled.name = preset[0];
                    prefilled.baseUrl = preset[2];
                    AiProviderEditorPage.open(
                            activity, sheet, p, mediumTf, rtl, prefilled, true,
                            main, dismissed, showToast, callbacks);
                });
                presetGrid.addView(chip);
            }
            LinearLayout.LayoutParams pgLp = UiSheetComponents.matchWrap();
            pgLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 12));
            listCard.addView(presetGrid, pgLp);
        } else {
            AiResolvedModel def = state.resolveModel(AiTaskSlot.DEFAULT_CHAT);
            String defaultProvId = def != null ? def.getProviderId() : "";
            for (int i = 0; i < state.providers.size(); i++) {
                final AiProvider prov = state.providers.get(i);
                listCard.addView(UiSheetComponents.createDivider(activity, p));
                listCard.addView(buildProviderRow(
                        activity, p, mediumTf, rtl, prov, prov.id.equals(defaultProvId),
                        () -> AiProviderEditorPage.open(
                                activity, sheet, p, mediumTf, rtl, prov.copy(), false,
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

        ui.actionText(listCard, AiSettingsSheet.OPT_ADD_PROVIDER.id,
                "+ " + Translator.get(Keys.AiAddProvider), p.tokens.accentText, true,
                () -> AiProviderEditorPage.open(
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
        String modelCountLabel = Translator.get(Keys.AiModelCount, prov.getEnabledModels().size());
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
        FrameLayout swHolder = AiSettingsSheet.wrapSwitchTouchTarget(activity, sw, v -> {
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
}
