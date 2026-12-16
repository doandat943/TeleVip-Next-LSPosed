package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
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

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.net.URI;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Modern 4-tab AI Settings Sheet coordinator:
 * <ul>
 *     <li><b>Providers</b> ({@link AiProvidersTabPage}): Decoupled {@code Provider (1) -> Models (N)} catalog.</li>
 *     <li><b>Models</b>: Role-based default model routing (Chat, Translate, Summary, Vision, Audio)
 *         and optional automatic Fallback Model failover.</li>
 *     <li><b>Actions</b> ({@link AiActionsTabPage}): Contextual Telegram Quick Actions (Writing Tools).</li>
 *     <li><b>Tools</b> ({@link AiToolsTabPage}): Modular Remote MCP / REST Search connectors, Telegram
 *         integrations, and dedicated Privacy &amp; Guardrails controls.</li>
 * </ul>
 */
public final class AiSettingsSheet {

    private static final UiOptionSpec OPT_ADD_PROVIDER =
            UiOptionSpec.of("AddProvider", Keys.AiAddProvider);
    private static final UiOptionSpec OPT_FALLBACK_MODEL =
            UiOptionSpec.of("FallbackModel", Keys.AiFallbackModel, Keys.AiFallbackModelDesc);
    private static final UiOptionSpec OPT_ADD_ACTION =
            UiOptionSpec.of("AddAction", Keys.AiAddAction);
    private static final UiOptionSpec OPT_ADD_TOOL_CONNECTOR =
            UiOptionSpec.of("AddToolConnector", Keys.AiAddToolConnector);
    private static final UiOptionSpec OPT_REPLACE_NATIVE_TELEGRAM =
            UiOptionSpec.of("ReplaceNativeTelegram", Keys.AiReplaceNativeTelegram, Keys.AiReplaceNativeTelegramDesc);
    private static final UiOptionSpec OPT_HIJACK_NATIVE_TRANSCRIBE =
            UiOptionSpec.of("HijackNativeTranscribe", Keys.AiHijackNativeTranscribe, Keys.AiHijackNativeTranscribeDesc);
    private static final UiOptionSpec OPT_STT_CLEANUP_PASS =
            UiOptionSpec.of("SttCleanupPass", Keys.AiSttCleanupPass, Keys.AiSttCleanupPassDesc);
    private static final UiOptionSpec OPT_VOICE_DICTATION =
            UiOptionSpec.of("VoiceDictation", Keys.AiVoiceDictation, Keys.AiVoiceDictationDesc);
    private static final UiOptionSpec OPT_PRIVACY_SECRET_CHATS =
            UiOptionSpec.of("PrivacySecretChats", Keys.AiPrivacySecretChats, Keys.AiPrivacySecretChatsDesc);
    private static final UiOptionSpec OPT_PRIVACY_HIDDEN_CHATS =
            UiOptionSpec.of("PrivacyHiddenChats", Keys.AiPrivacyHiddenChats, Keys.AiPrivacyHiddenChatsDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.card(
                    Keys.AiSettings, UiSheetSpec.TAB_TOOLS, Keys.AiSettings)
            .keywords("ai llm openai claude anthropic gemini deepseek groq openrouter xai mistral ollama local model api key provider routing mcp transcribe dictation voice catchup copilot vision web search")
            .options(
                    OPT_ADD_PROVIDER,
                    OPT_FALLBACK_MODEL,
                    OPT_ADD_ACTION,
                    OPT_ADD_TOOL_CONNECTOR,
                    OPT_REPLACE_NATIVE_TELEGRAM,
                    OPT_HIJACK_NATIVE_TRANSCRIBE,
                    OPT_STT_CLEANUP_PASS,
                    OPT_VOICE_DICTATION,
                    OPT_PRIVACY_SECRET_CHATS,
                    OPT_PRIVACY_HIDDEN_CHATS)
            .build();

    public static final int TAB_PROVIDERS = 0;

    static final ExecutorService IO_EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tv-ai-ui");
        t.setDaemon(true);
        return t;
    });

    /** Optional hook registered by the MCP client to discover {@code tools/list} from a connector. */
    public interface ToolDiscoveryHook {
        List<AiToolConnector.ToolSpec> discoverTools(AiToolConnector connector) throws Exception;
    }

    /** Granular refresh callbacks so in-place switch toggles never wipe active tab animations. */
    interface SheetCallbacks {
        void onProviderToggled();
        void onDataMutated();
        void onExternalChanged();
    }

    private static volatile ToolDiscoveryHook toolDiscoveryHook;

    public static void setToolDiscoveryHook(ToolDiscoveryHook hook) {
        toolDiscoveryHook = hook;
    }

    static ToolDiscoveryHook getToolDiscoveryHook() {
        return toolDiscoveryHook;
    }

    private AiSettingsSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        show(ctx, p, TAB_PROVIDERS, null, onChanged);
    }

    public static void openProviderDirect(Context ctx, UiDesign.Palette p, String providerId, Runnable onChanged) {
        show(ctx, p != null ? p : UiDesign.Palette.of(Theme.isLight()), TAB_PROVIDERS, providerId, onChanged);
    }

    private static void show(
            Context ctx,
            UiDesign.Palette p,
            int initialTab,
            String directProviderId,
            Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            Handler main = new Handler(Looper.getMainLooper());
            AtomicBoolean dismissed = new AtomicBoolean(false);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.AiSettings), 0.92f, 760)
                    .setStartExpanded(true);
            final UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();

            BiConsumer<String, Boolean> showToast = (msg, isErr) -> {
                if (!dismissed.get()) {
                    sheet.showToast(msg, Boolean.TRUE.equals(isErr));
                }
            };

            UiBottomSheet.TabController tabs = ui.tabs(
                    initialTab,
                    Keys.AiTabProviders,
                    Keys.AiTabModels,
                    Keys.AiTabActions,
                    Keys.AiTabTools);
            LinearLayout providersPage = tabs.pages[0];
            LinearLayout modelsPage = tabs.pages[1];
            LinearLayout actionsPage = tabs.pages[2];
            LinearLayout toolsPage = tabs.pages[3];

            Runnable[] refreshAllRef = new Runnable[1];
            Runnable[] refreshModelsRef = new Runnable[1];
            SheetCallbacks callbacks = new SheetCallbacks() {
                @Override
                public void onProviderToggled() {
                    if (refreshModelsRef[0] != null) refreshModelsRef[0].run();
                    if (onChanged != null) onChanged.run();
                }

                @Override
                public void onDataMutated() {
                    if (refreshAllRef[0] != null) refreshAllRef[0].run();
                    if (onChanged != null) onChanged.run();
                }

                @Override
                public void onExternalChanged() {
                    if (onChanged != null) onChanged.run();
                }
            };

            refreshModelsRef[0] = () -> rebuildModelsTab(
                    activity, sheet, p, mediumTf, rtl, modelsPage, callbacks, ui);

            refreshAllRef[0] = () -> {
                ui.clearBindings();
                ui.bindTab(0, Keys.AiTabProviders);
                ui.bindTab(1, Keys.AiTabModels);
                ui.bindTab(2, Keys.AiTabActions);
                ui.bindTab(3, Keys.AiTabTools);
                AiProvidersTabPage.rebuild(activity, sheet, p, mediumTf, rtl, providersPage, main, dismissed,
                        showToast, callbacks);
                bindProvidersTabOptions(providersPage, ui);
                refreshModelsRef[0].run();
                AiActionsTabPage.rebuild(activity, sheet, p, mediumTf, rtl, actionsPage, main, dismissed,
                        showToast, callbacks);
                bindActionsTabOptions(actionsPage, ui);
                AiToolsTabPage.rebuild(activity, sheet, p, mediumTf, rtl, toolsPage, main, dismissed,
                        showToast, callbacks);
                bindToolsTabOptions(toolsPage, ui);
            };
            refreshAllRef[0].run();

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                main.removeCallbacksAndMessages(null);
                if (onChanged != null) onChanged.run();
            });
            sheet.present(p.light);

            if (!TextUtils.isEmpty(directProviderId)) {
                AiProvider target = AiConfig.getState().findProviderById(directProviderId);
                if (target != null) {
                    main.postDelayed(() -> {
                        if (!dismissed.get()) {
                            AiProvidersTabPage.openProviderDetailPage(
                                    activity, sheet, p, mediumTf, rtl, target.copy(), false,
                                    main, dismissed, showToast, callbacks);
                        }
                    }, 180L);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // =========================================================================
    // TAB 1: DEFAULT MODELS & FALLBACK
    // =========================================================================

    private static void rebuildModelsTab(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout page,
            SheetCallbacks callbacks,
            UiSheetScope ui) {
        page.removeAllViews();
        AiConfig.State state = AiConfig.getState();

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiTabRouting),
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_CONNECTIONS));

        Object[][] slots = new Object[][]{
                {AiTaskSlot.DEFAULT_CHAT, Keys.AiSlotDefault, Keys.AiSlotDefaultDesc},
                {AiTaskSlot.FAST_TRANSLATE, Keys.AiSlotTranslate, Keys.AiSlotTranslateDesc},
                {AiTaskSlot.DEEP_TRANSLATE, Keys.AiSlotDeepTranslate, Keys.AiSlotDeepTranslateDesc},
                {AiTaskSlot.DEEP_SUMMARY, Keys.AiSlotSummary, Keys.AiSlotSummaryDesc},
                {AiTaskSlot.VISION_OCR, Keys.AiSlotVision, Keys.AiSlotVisionDesc},
                {AiTaskSlot.AUDIO_STT, Keys.AiSlotAudio, Keys.AiSlotAudioDesc}
        };

        for (Object[] entry : slots) {
            final AiTaskSlot slot = (AiTaskSlot) entry[0];
            final String titleStr = Translator.get((String) entry[1]);
            final String descStr = Translator.get((String) entry[2]);

            card.addView(UiSheetComponents.createDivider(activity, p));
            AiModelRef assignedRef = state.taskRoutes.get(slot.id);
            AiResolvedModel assigned = state.resolveRef(assignedRef);
            String pillLabel;
            if (assigned != null) {
                pillLabel = assigned.getModelDisplayName();
            } else if (slot != AiTaskSlot.DEFAULT_CHAT) {
                pillLabel = Translator.get(Keys.AiInheritDefault);
            } else {
                pillLabel = Translator.get(Keys.AiStatusUnconfigured);
            }

            View slotRow = buildPickerSummaryRow(activity, p, mediumTf, rtl, titleStr, descStr, pillLabel, () ->
                    AiModelPickerPage.push(
                            activity, sheet, p, mediumTf, rtl, titleStr,
                            assignedRef,
                            slot != AiTaskSlot.DEFAULT_CHAT ? Translator.get(Keys.AiInheritDefault) : null,
                            false,
                            picked -> {
                                AiConfig.State next = AiConfig.getMutableCopy();
                                if (picked == null || picked.isEmpty()) {
                                    next.taskRoutes.remove(slot.id);
                                } else {
                                    next.taskRoutes.put(slot.id, picked);
                                }
                                AiConfig.saveState(next);
                                callbacks.onDataMutated();
                            }));
            card.addView(slotRow);
            ui.bind(slotRow, (String) entry[1]);
        }

        LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
        cLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(card, cLp);

        // Card 2: Automatic Failover / Fallback Model
        LinearLayout fbCard = UiSheetComponents.createCard(activity, p);
        fbCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiFallbackSection),
                Color.rgb(245, 158, 11), UiVectorIcons.ICON_CONNECTIONS));
        fbCard.addView(UiSheetComponents.createDivider(activity, p));

        AiResolvedModel fbResolved = state.resolveRef(state.fallbackModel);
        String fbPill = fbResolved != null ? fbResolved.getModelDisplayName() : Translator.get(Keys.AiNone);
        View fbRow = buildPickerSummaryRow(
                activity, p, mediumTf, rtl,
                Translator.get(Keys.AiFallbackModel),
                Translator.get(Keys.AiFallbackModelDesc),
                fbPill,
                () -> AiModelPickerPage.push(
                        activity, sheet, p, mediumTf, rtl,
                        Translator.get(Keys.AiFallbackModel),
                        state.fallbackModel,
                        Translator.get(Keys.AiNone),
                        false,
                        picked -> {
                            AiConfig.State next = AiConfig.getMutableCopy();
                            next.fallbackModel = picked;
                            AiConfig.saveState(next);
                            callbacks.onDataMutated();
                        }));
        fbCard.addView(fbRow);
        ui.bind(fbRow, OPT_FALLBACK_MODEL);
        page.addView(fbCard, UiSheetComponents.matchWrap());
    }

    private static void bindProvidersTabOptions(LinearLayout page, UiSheetScope ui) {
        if (page == null || ui == null) return;
        View addRow = findDescendantByText(page, "+ " + Translator.get(OPT_ADD_PROVIDER.titleKey));
        if (addRow != null) {
            ui.bind(addRow, OPT_ADD_PROVIDER);
        }
    }

    private static void bindActionsTabOptions(LinearLayout page, UiSheetScope ui) {
        if (page == null || ui == null) return;
        String addActionLabel = "+ " + Translator.get(OPT_ADD_ACTION.titleKey);
        LinearLayout customCard = findDirectLinearCard(page, addActionLabel);
        if (customCard != null) {
            if (customCard.getChildCount() > 0) {
                ui.bind(customCard.getChildAt(0), Keys.AiActionsCustomSection);
            }
            ui.bind(findDescendantByText(customCard, addActionLabel), OPT_ADD_ACTION);
            ui.bind(findDescendantByText(customCard, Translator.get(Keys.AiGenerateAction)), Keys.AiGenerateAction);
            ui.bind(findDescendantByText(customCard, Translator.get(Keys.AiExportActions)), Keys.AiExportActions);
            ui.bind(findDescendantByText(customCard, Translator.get(Keys.AiImportActions)), Keys.AiImportActions);
        }

        LinearLayout msgCard = findDirectLinearCard(page, Translator.get(Keys.AiActionsMessageSection));
        if (msgCard != null) {
            ui.bind(msgCard, Keys.AiActionsMessageSection);
        }

        LinearLayout mediaCard = findDirectLinearCard(page, Translator.get(Keys.AiActionsMediaSection));
        if (mediaCard != null) {
            ui.bind(mediaCard, Keys.AiActionsMediaSection);
        }
    }

    private static void bindToolsTabOptions(LinearLayout page, UiSheetScope ui) {
        if (page == null || ui == null) return;
        LinearLayout toolsCard = findDirectLinearCard(page, Translator.get(Keys.AiToolsMcpSection));
        if (toolsCard != null) {
            if (toolsCard.getChildCount() > 0) {
                ui.bind(toolsCard.getChildAt(0), Keys.AiToolsMcpSection);
            }
            View addToolRow = findDescendantByText(toolsCard, "+ " + Translator.get(OPT_ADD_TOOL_CONNECTOR.titleKey));
            if (addToolRow != null) {
                ui.bind(addToolRow, OPT_ADD_TOOL_CONNECTOR);
            }
        }

        LinearLayout intCard = findDirectLinearCard(page, Translator.get(Keys.AiIntegrationsSection));
        if (intCard != null) {
            if (intCard.getChildCount() > 0) {
                ui.bind(intCard.getChildAt(0), Keys.AiIntegrationsSection);
            }
            ui.bind(findChildContainingText(intCard, Translator.get(OPT_REPLACE_NATIVE_TELEGRAM.titleKey)),
                    OPT_REPLACE_NATIVE_TELEGRAM);
            ui.bind(findChildContainingText(intCard, Translator.get(OPT_HIJACK_NATIVE_TRANSCRIBE.titleKey)),
                    OPT_HIJACK_NATIVE_TRANSCRIBE);
            ui.bind(findChildContainingText(intCard, Translator.get(OPT_STT_CLEANUP_PASS.titleKey)),
                    OPT_STT_CLEANUP_PASS);
            ui.bind(findChildContainingText(intCard, Translator.get(OPT_VOICE_DICTATION.titleKey)),
                    OPT_VOICE_DICTATION);
        }

        LinearLayout privCard = findDirectLinearCard(page, Translator.get(Keys.AiTabPrivacy));
        if (privCard != null) {
            if (privCard.getChildCount() > 0) {
                ui.bind(privCard.getChildAt(0), Keys.AiTabPrivacy);
            }
            ui.bind(findChildContainingText(privCard, Translator.get(OPT_PRIVACY_SECRET_CHATS.titleKey)),
                    OPT_PRIVACY_SECRET_CHATS);
            ui.bind(findChildContainingText(privCard, Translator.get(OPT_PRIVACY_HIDDEN_CHATS.titleKey)),
                    OPT_PRIVACY_HIDDEN_CHATS);
            bindChipGroupAfterLabel(privCard, Keys.AiMaxConcurrency, ui);
            bindChipGroupAfterLabel(privCard, Keys.AiDefaultContextMessages, ui);
        }
    }

    private static void bindChipGroupAfterLabel(LinearLayout card, String key, UiSheetScope ui) {
        String label = Translator.get(key);
        for (int i = 0; i < card.getChildCount(); i++) {
            View child = card.getChildAt(i);
            if (child instanceof TextView && label.equals(String.valueOf(((TextView) child).getText()))) {
                for (int j = i + 1; j < card.getChildCount(); j++) {
                    View next = card.getChildAt(j);
                    if (next instanceof UiWrapFlowLayout) {
                        ui.bind(next, key);
                        return;
                    }
                }
                ui.bind(child, key);
                return;
            }
        }
    }

    private static LinearLayout findDirectLinearCard(LinearLayout container, String targetText) {
        if (container == null || TextUtils.isEmpty(targetText)) return null;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (child instanceof LinearLayout && containsExactText(child, targetText)) {
                return (LinearLayout) child;
            }
        }
        return null;
    }

    private static View findChildContainingText(ViewGroup container, String targetText) {
        if (container == null || TextUtils.isEmpty(targetText)) return null;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (containsExactText(child, targetText)) {
                return child;
            }
        }
        return null;
    }

    private static View findDescendantByText(View root, String targetText) {
        if (root == null || TextUtils.isEmpty(targetText)) return null;
        if (root instanceof TextView) {
            CharSequence cs = ((TextView) root).getText();
            return cs != null && targetText.equals(cs.toString()) ? root : null;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View match = findDescendantByText(vg.getChildAt(i), targetText);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static boolean containsExactText(View view, String targetText) {
        return findDescendantByText(view, targetText) != null;
    }

    private static View buildPickerSummaryRow(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            String title, String desc, String pillLabel, Runnable onClick) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 54));
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView tTv = new TextView(activity);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tTv.setTypeface(mediumTf);
        tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(tTv, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(desc)) {
            TextView dTv = new TextView(activity);
            dTv.setText(desc);
            dTv.setTextColor(p.textSecondary);
            dTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            dTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            dTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams dlp = UiSheetComponents.matchWrap();
            dlp.topMargin = AndroidHelpers.dp(activity, 2);
            textCol.addView(dTv, dlp);
        }

        TextView pill = new TextView(activity);
        pill.setText(pillLabel);
        pill.setTextColor(p.tokens.accentText);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        pill.setTypeface(mediumTf);
        pill.setSingleLine(true);
        pill.setMaxWidth(AndroidHelpers.dp(activity, 150));
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setPadding(AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 5), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 5));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(p.accentSoft);
        pillBg.setCornerRadius(AndroidHelpers.dp(activity, 10));
        pill.setBackground(pillBg);

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            pLp.rightMargin = AndroidHelpers.dp(activity, 10);
            row.addView(pill, pLp);
            row.addView(textCol, tLp);
        } else {
            pLp.leftMargin = AndroidHelpers.dp(activity, 10);
            row.addView(textCol, tLp);
            row.addView(pill, pLp);
        }
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    // =========================================================================
    // Shared form & control helpers (package-private for extracted tab pages)
    // =========================================================================

    static void confirmDelete(
            Activity activity, String title, String message, String confirmLabel, Runnable onConfirm) {
        new UiDialog.Builder(activity)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .setPositiveButton(confirmLabel, onConfirm)
                .show();
    }

    static FrameLayout wrapSwitchTouchTarget(
            Activity activity, UiDesign.PillSwitchView sw, View.OnClickListener onClick) {
        FrameLayout holder = new FrameLayout(activity);
        holder.setMinimumWidth(AndroidHelpers.dp(activity, 48));
        holder.setMinimumHeight(AndroidHelpers.dp(activity, 44));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                AndroidHelpers.dp(activity, 48), AndroidHelpers.dp(activity, 28), Gravity.CENTER);
        holder.addView(sw, lp);
        holder.setOnClickListener(onClick);
        sw.setOnClickListener(onClick);
        return holder;
    }

    static LinearLayout buildReasoningChipGroup(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl, String[] reasonRef) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        final String[][] opts = new String[][]{
                {AiModelEntry.REASONING_AUTO, Translator.get(Keys.AiReasoningAuto)},
                {AiModelEntry.REASONING_OFF, Translator.get(Keys.AiReasoningOff)},
                {AiModelEntry.REASONING_LOW, Translator.get(Keys.AiReasoningLow)},
                {AiModelEntry.REASONING_MEDIUM, Translator.get(Keys.AiReasoningMedium)},
                {AiModelEntry.REASONING_HIGH, Translator.get(Keys.AiReasoningHigh)}
        };
        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            wrap.removeAllViews();
            UiWrapFlowLayout grp = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
            for (String[] opt : opts) {
                TextView ch = buildSelectChip(activity, p, mediumTf, opt[1], opt[0].equals(reasonRef[0]));
                ch.setOnClickListener(v -> {
                    if (!opt[0].equals(reasonRef[0])) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    reasonRef[0] = opt[0];
                    rebuild[0].run();
                });
                grp.addView(ch);
            }
            wrap.addView(grp, UiSheetComponents.matchWrap());
        };
        rebuild[0].run();
        return wrap;
    }

    static EditText[] addTempAndMaxTokensRow(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            LinearLayout parent, Float temp, Integer maxTokens, int padH) {
        LinearLayout numRow = new LinearLayout(activity);
        numRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams nrLp = UiSheetComponents.matchWrap();
        nrLp.setMargins(padH, AndroidHelpers.dp(activity, 8), padH, AndroidHelpers.dp(activity, 12));

        LinearLayout tempCol = new LinearLayout(activity);
        tempCol.setOrientation(LinearLayout.VERTICAL);
        EditText tempEt = addLabeledField(activity, p, mediumTf, rtl, tempCol,
                Translator.get(Keys.AiTemperatureLabel),
                temp != null ? String.valueOf(temp) : "",
                "Auto", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 0, 0);

        LinearLayout maxCol = new LinearLayout(activity);
        maxCol.setOrientation(LinearLayout.VERTICAL);
        EditText maxEt = addLabeledField(activity, p, mediumTf, rtl, maxCol,
                Translator.get(Keys.AiMaxTokensLabel),
                maxTokens != null ? String.valueOf(maxTokens) : "",
                "Auto", InputType.TYPE_CLASS_NUMBER, 0, 0);

        LinearLayout.LayoutParams halfLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        halfLp1.setMarginEnd(AndroidHelpers.dp(activity, 10));
        LinearLayout.LayoutParams halfLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        numRow.addView(tempCol, halfLp1);
        numRow.addView(maxCol, halfLp2);
        parent.addView(numRow, nrLp);
        return new EditText[]{tempEt, maxEt};
    }

    static Float parseOptionalFloat(EditText et) {
        String s = et != null && et.getText() != null ? et.getText().toString().trim() : "";
        if (s.isEmpty()) return null;
        try { return Float.parseFloat(s); } catch (Throwable ignored) { return null; }
    }

    static Integer parseOptionalInt(EditText et) {
        String s = et != null && et.getText() != null ? et.getText().toString().trim() : "";
        if (s.isEmpty()) return null;
        try { return Integer.parseInt(s); } catch (Throwable ignored) { return null; }
    }

    static String extractHost(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return "";
        try {
            String host = URI.create(rawUrl.trim()).getHost();
            return host != null ? host : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    static EditText createInlineInput(Activity activity, UiDesign.Palette p, boolean rtl, String hint) {
        EditText et = new EditText(activity);
        et.setHint(hint);
        et.setHintTextColor(p.textMuted);
        et.setTextColor(p.textPrimary);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        et.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        et.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        et.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        et.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 9), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 9));
        et.setBackground(UiDesign.createInsetSurfaceDrawable(p, AndroidHelpers.dp(activity, 10)));
        return et;
    }

    static void addFieldLabel(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            LinearLayout parent, String label, int padH, int topMargin) {
        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(mediumTf);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
        lp.setMargins(padH, topMargin, padH, AndroidHelpers.dp(activity, 4));
        parent.addView(tv, lp);
    }

    static EditText addLabeledField(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            LinearLayout parent, String label, String initial, String hint,
            int inputType, int padH, int topMargin) {
        addFieldLabel(activity, p, mediumTf, rtl, parent, label, padH, topMargin);
        EditText et = createInlineInput(activity, p, rtl, hint);
        et.setText(initial != null ? initial : "");
        et.setInputType(inputType);
        LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
        lp.setMargins(padH, 0, padH, 0);
        parent.addView(et, lp);
        return et;
    }

    static TextView buildSelectChip(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, String text, boolean selected) {
        TextView chip = new TextView(activity);
        chip.setText(text);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMinimumHeight(AndroidHelpers.dp(activity, 40));
        chip.setMinimumWidth(AndroidHelpers.dp(activity, 40));
        chip.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8));
        styleSelectChip(activity, p, mediumTf, chip, selected);
        UiDesign.attachPressScale(chip);
        return chip;
    }

    static void styleSelectChip(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, TextView chip, boolean selected) {
        float r = AndroidHelpers.dp(activity, 14);
        chip.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        if (selected) {
            chip.setTextColor(p.tokens.onAccentText);
            chip.setBackground(UiDesign.createPrimaryButtonDrawable(p, r));
            chip.setForeground(UiDesign.createPillRippleOverlay(
                    ContrastGuard.withAlpha(p.tokens.onAccentText, 46), r));
        } else {
            chip.setTextColor(p.textPrimary);
            chip.setBackground(UiDesign.createPillDrawable(p, r));
            chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        }
    }

    static TextView buildPrimaryButton(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, String text) {
        float r = AndroidHelpers.dp(activity, p.usesFloatingChrome ? 12f : 10f);
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(p.tokens.onAccentText);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        btn.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        btn.setBackground(UiDesign.createPrimaryButtonDrawable(p, r));
        btn.setForeground(UiDesign.createPillRippleOverlay(
                ContrastGuard.withAlpha(p.tokens.onAccentText, 46), r));
        UiDesign.attachPressScale(btn);
        return btn;
    }

    static TextView buildTintedAccentButton(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, String text) {
        float r = AndroidHelpers.dp(activity, p.usesFloatingChrome ? 12f : 10f);
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(p.tokens.accentText);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        btn.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.accentSoft);
        bg.setCornerRadius(r);
        btn.setBackground(bg);
        btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        UiDesign.attachPressScale(btn);
        return btn;
    }

    static TextView buildDangerButton(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, String text) {
        float r = AndroidHelpers.dp(activity, p.usesFloatingChrome ? 12f : 10f);
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(p.tokens.dangerRed);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        btn.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ContrastGuard.withAlpha(p.tokens.dangerRed, p.light ? 26 : 40));
        bg.setCornerRadius(r);
        btn.setBackground(bg);
        btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        UiDesign.attachPressScale(btn);
        return btn;
    }
}
