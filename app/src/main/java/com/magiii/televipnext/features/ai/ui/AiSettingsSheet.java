package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.text.method.PasswordTransformationMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.context.ChatContextCollector;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiExecutors;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.net.URI;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;

/**
 * 4-tab AI Settings Sheet coordinator built directly on {@link UiSheetScope} and UIKit primitives:
 * <ul>
 *     <li><b>Providers</b> ({@link AiProvidersTabPage} / {@link AiProviderEditorPage} / {@link AiModelSyncPage})</li>
 *     <li><b>Models</b>: Role-based task routing and automatic failover model</li>
 *     <li><b>Actions</b> ({@link AiActionsTabPage}): Contextual Telegram Quick Actions</li>
 *     <li><b>Tools</b> ({@link AiToolsTabPage}): Remote MCP / REST Search, Telegram integrations, and Privacy</li>
 * </ul>
 */
public final class AiSettingsSheet {

    static final UiOptionSpec OPT_ADD_PROVIDER =
            UiOptionSpec.of("AddProvider", Keys.AiAddProvider);
    static final UiOptionSpec OPT_SLOT_DEFAULT =
            UiOptionSpec.of("SlotDefault", Keys.AiSlotDefault, Keys.AiSlotDefaultDesc);
    static final UiOptionSpec OPT_SLOT_TRANSLATE =
            UiOptionSpec.of("SlotTranslate", Keys.AiSlotTranslate, Keys.AiSlotTranslateDesc);
    static final UiOptionSpec OPT_SLOT_DEEP_TRANSLATE =
            UiOptionSpec.of("SlotDeepTranslate", Keys.AiSlotDeepTranslate, Keys.AiSlotDeepTranslateDesc);
    static final UiOptionSpec OPT_SLOT_SUMMARY =
            UiOptionSpec.of("SlotSummary", Keys.AiSlotSummary, Keys.AiSlotSummaryDesc);
    static final UiOptionSpec OPT_SLOT_VISION =
            UiOptionSpec.of("SlotVision", Keys.AiSlotVision, Keys.AiSlotVisionDesc);
    static final UiOptionSpec OPT_SLOT_AUDIO =
            UiOptionSpec.of("SlotAudio", Keys.AiSlotAudio, Keys.AiSlotAudioDesc);
    static final UiOptionSpec OPT_FALLBACK_MODEL =
            UiOptionSpec.of("FallbackModel", Keys.AiFallbackModel, Keys.AiFallbackModelDesc);
    static final UiOptionSpec OPT_ADD_ACTION =
            UiOptionSpec.of("AddAction", Keys.AiAddAction);
    static final UiOptionSpec OPT_GENERATE_ACTION =
            UiOptionSpec.of("GenerateAction", Keys.AiGenerateAction);
    static final UiOptionSpec OPT_EXPORT_ACTIONS =
            UiOptionSpec.of("ExportActions", Keys.AiExportActions);
    static final UiOptionSpec OPT_IMPORT_ACTIONS =
            UiOptionSpec.of("ImportActions", Keys.AiImportActions);
    static final UiOptionSpec OPT_ADD_TOOL_CONNECTOR =
            UiOptionSpec.of("AddToolConnector", Keys.AiAddToolConnector);
    static final UiOptionSpec OPT_REPLACE_NATIVE_TELEGRAM =
            UiOptionSpec.of("ReplaceNativeTelegram", Keys.AiReplaceNativeTelegram, Keys.AiReplaceNativeTelegramDesc);
    static final UiOptionSpec OPT_HIJACK_NATIVE_TRANSCRIBE =
            UiOptionSpec.of("HijackNativeTranscribe", Keys.AiHijackNativeTranscribe, Keys.AiHijackNativeTranscribeDesc);
    static final UiOptionSpec OPT_STT_CLEANUP_PASS =
            UiOptionSpec.of("SttCleanupPass", Keys.AiSttCleanupPass, Keys.AiSttCleanupPassDesc);
    static final UiOptionSpec OPT_VOICE_DICTATION =
            UiOptionSpec.of("VoiceDictation", Keys.AiVoiceDictation, Keys.AiVoiceDictationDesc);
    static final UiOptionSpec OPT_PRIVACY_SECRET_CHATS =
            UiOptionSpec.of("PrivacySecretChats", Keys.AiPrivacySecretChats, Keys.AiPrivacySecretChatsDesc);
    static final UiOptionSpec OPT_PRIVACY_HIDDEN_CHATS =
            UiOptionSpec.of("PrivacyHiddenChats", Keys.AiPrivacyHiddenChats, Keys.AiPrivacyHiddenChatsDesc);
    static final UiOptionSpec OPT_MAX_CONCURRENCY =
            UiOptionSpec.of("MaxConcurrency", Keys.AiMaxConcurrency, Keys.AiMaxConcurrencyDesc);
    static final UiOptionSpec OPT_DEFAULT_CONTEXT_MESSAGES =
            UiOptionSpec.of("DefaultContextMessages", Keys.AiDefaultContextMessages, Keys.AiDefaultContextMessagesDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.card(
                    Keys.AiSettings, UiSheetSpec.TAB_TOOLS, Keys.AiSettings)
            .keywords("ai llm openai claude anthropic gemini deepseek groq openrouter xai mistral ollama local model api key provider routing mcp transcribe dictation voice catchup copilot vision web search")
            .options(
                    OPT_ADD_PROVIDER,
                    OPT_SLOT_DEFAULT,
                    OPT_SLOT_TRANSLATE,
                    OPT_SLOT_DEEP_TRANSLATE,
                    OPT_SLOT_SUMMARY,
                    OPT_SLOT_VISION,
                    OPT_SLOT_AUDIO,
                    OPT_FALLBACK_MODEL,
                    OPT_ADD_ACTION,
                    OPT_GENERATE_ACTION,
                    OPT_EXPORT_ACTIONS,
                    OPT_IMPORT_ACTIONS,
                    OPT_ADD_TOOL_CONNECTOR,
                    OPT_REPLACE_NATIVE_TELEGRAM,
                    OPT_HIJACK_NATIVE_TRANSCRIBE,
                    OPT_STT_CLEANUP_PASS,
                    OPT_VOICE_DICTATION,
                    OPT_PRIVACY_SECRET_CHATS,
                    OPT_PRIVACY_HIDDEN_CHATS,
                    OPT_MAX_CONCURRENCY,
                    OPT_DEFAULT_CONTEXT_MESSAGES)
            .build();

    public static final int TAB_PROVIDERS = 0;

    static final ExecutorService IO_EXECUTOR = AiExecutors.io();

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
        show(ctx, p, TAB_PROVIDERS, null, onChanged, null);
    }

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged, Runnable onDismiss) {
        show(ctx, p, TAB_PROVIDERS, null, onChanged, onDismiss);
    }

    public static void openProviderDirect(Context ctx, UiDesign.Palette p, String providerId, Runnable onChanged) {
        show(ctx, p != null ? p : UiDesign.Palette.of(Theme.isLight()), TAB_PROVIDERS, providerId, onChanged, null);
    }

    private static void show(
            Context ctx,
            UiDesign.Palette p,
            int initialTab,
            String directProviderId,
            Runnable onChanged,
            Runnable onDismiss) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            Handler main = new Handler(Looper.getMainLooper());
            AtomicBoolean dismissed = new AtomicBoolean(false);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.AiSettings), 0.92f, 760);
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
                AiProvidersTabPage.rebuild(activity, sheet, ui, p, mediumTf, rtl, providersPage, main,
                        dismissed, showToast, callbacks);
                refreshModelsRef[0].run();
                AiActionsTabPage.rebuild(activity, sheet, ui, p, mediumTf, rtl, actionsPage, main,
                        dismissed, showToast, callbacks);
                AiToolsTabPage.rebuild(activity, sheet, ui, p, mediumTf, rtl, toolsPage, main,
                        dismissed, showToast, callbacks);
            };
            refreshAllRef[0].run();

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                main.removeCallbacksAndMessages(null);
                if (onChanged != null) onChanged.run();
                if (onDismiss != null) onDismiss.run();
            });
            sheet.present(p.light);

            if (!TextUtils.isEmpty(directProviderId)) {
                AiProvider target = AiConfig.getState().findProviderById(directProviderId);
                if (target != null) {
                    main.postDelayed(() -> {
                        if (!dismissed.get()) {
                            AiProviderEditorPage.open(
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
                {AiTaskSlot.DEFAULT_CHAT, OPT_SLOT_DEFAULT},
                {AiTaskSlot.FAST_TRANSLATE, OPT_SLOT_TRANSLATE},
                {AiTaskSlot.DEEP_TRANSLATE, OPT_SLOT_DEEP_TRANSLATE},
                {AiTaskSlot.DEEP_SUMMARY, OPT_SLOT_SUMMARY},
                {AiTaskSlot.VISION_OCR, OPT_SLOT_VISION},
                {AiTaskSlot.AUDIO_STT, OPT_SLOT_AUDIO}
        };

        for (Object[] entry : slots) {
            final AiTaskSlot slot = (AiTaskSlot) entry[0];
            final UiOptionSpec opt = (UiOptionSpec) entry[1];
            final String titleStr = Translator.get(opt.titleKey);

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

            TextView valTv = ui.value(card, opt, pillLabel, () ->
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
                            }), true);
            if (slot == AiTaskSlot.DEFAULT_CHAT && assigned == null) {
                valTv.setTextColor(p.tokens.dangerRed);
            }
        }

        LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
        cLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(card, cLp);

        // Card 2: Automatic Failover / Fallback Model
        LinearLayout fbCard = UiSheetComponents.createCard(activity, p);
        fbCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiFallbackSection),
                Color.rgb(245, 158, 11), UiVectorIcons.ICON_CONNECTIONS));

        AiResolvedModel fbResolved = state.resolveRef(state.fallbackModel);
        String fbPill = fbResolved != null ? fbResolved.getModelDisplayName() : Translator.get(Keys.AiNone);
        ui.value(fbCard, OPT_FALLBACK_MODEL, fbPill, () ->
                AiModelPickerPage.push(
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
                        }), true);
        page.addView(fbCard, UiSheetComponents.matchWrap());
    }

    // =========================================================================
    // Shared form & dialog helpers (package-private / reusable across AI UI & hooks)
    // =========================================================================

    public static void promptCustomMessageCount(
            Activity activity, int currentValue, IntConsumer onSelected) {
        if (activity == null || activity.isFinishing() || onSelected == null) return;
        EditText input = UiDialog.createEditText(
                activity,
                Translator.get(Keys.AiContextCustomCountHint),
                InputType.TYPE_CLASS_NUMBER);
        if (currentValue > 0) {
            String v = String.valueOf(Math.max(1, Math.min(500, currentValue)));
            input.setText(v);
            input.setSelection(v.length());
        }
        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.AiContextCustomCountTitle))
                .setView(input)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    int val = ChatContextCollector.parseClampedMessageCount(
                            input.getText() != null ? input.getText().toString() : "",
                            1, 500, -1);
                    if (val > 0) {
                        onSelected.accept(val);
                    }
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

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
                Translator.get(Keys.AiReasoningAuto),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 0, 0);

        LinearLayout maxCol = new LinearLayout(activity);
        maxCol.setOrientation(LinearLayout.VERTICAL);
        EditText maxEt = addLabeledField(activity, p, mediumTf, rtl, maxCol,
                Translator.get(Keys.AiMaxTokensLabel),
                maxTokens != null ? String.valueOf(maxTokens) : "",
                Translator.get(Keys.AiReasoningAuto),
                InputType.TYPE_CLASS_NUMBER, 0, 0);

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
        EditText et = UiSheetComponents.createInput(activity, p, rtl, hint);
        et.setSingleLine((inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0);
        et.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        et.setText(initial != null ? initial : "");
        et.setInputType(inputType);
        LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
        lp.setMargins(padH, 0, padH, 0);
        parent.addView(et, lp);
        return et;
    }

    /**
     * Adds a labeled masked secret field with a clean inline eye / eye-off reveal toggle inside a
     * single inset pill container (works cleanly for both single-line and multi-line API key pools).
     */
    static EditText addSecretField(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            LinearLayout parent, String label, String initial, String hint,
            boolean multiLine, int padH, int topMargin) {
        addFieldLabel(activity, p, mediumTf, rtl, parent, label, padH, topMargin);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setMinimumHeight(AndroidHelpers.dp(activity, 44));
        box.setBackground(UiDesign.createPillDrawable(
                p, AndroidHelpers.dp(activity, p.usesFloatingChrome ? 12f : 10f)));

        EditText et = new EditText(activity);
        et.setHint(hint);
        et.setHintTextColor(p.textSecondary);
        et.setTextColor(p.textPrimary);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        et.setBackground(null);
        et.setSingleLine(!multiLine);
        if (multiLine) {
            et.setMinLines(1);
            et.setMaxLines(3);
            et.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            et.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        } else {
            et.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_PASSWORD
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            et.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        }
        et.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        et.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 9),
                AndroidHelpers.dp(activity, 4), AndroidHelpers.dp(activity, 9));
        et.setText(initial != null ? initial : "");
        et.setTransformationMethod(PasswordTransformationMethod.getInstance());

        final boolean[] visible = {false};
        ImageView eyeBtn = new ImageView(activity);
        eyeBtn.setImageDrawable(UiVectorIcons.eyeIcon(p.textSecondary));
        eyeBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int eyePad = AndroidHelpers.dp(activity, 10);
        eyeBtn.setPadding(eyePad, eyePad, eyePad, eyePad);
        eyeBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 20)));
        UiDesign.attachPressScale(eyeBtn);
        eyeBtn.setOnClickListener(v -> {
            visible[0] = !visible[0];
            int s = et.getSelectionStart();
            int e = et.getSelectionEnd();
            et.setTransformationMethod(visible[0] ? null : PasswordTransformationMethod.getInstance());
            if (s >= 0 && e >= 0) {
                et.setSelection(s, e);
            }
            eyeBtn.setImageDrawable(visible[0]
                    ? UiVectorIcons.eyeOffIcon(p.tokens.accentText)
                    : UiVectorIcons.eyeIcon(p.textSecondary));
        });

        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams eyeLp = new LinearLayout.LayoutParams(
                AndroidHelpers.dp(activity, 40), AndroidHelpers.dp(activity, 40));
        if (rtl) {
            box.addView(eyeBtn, eyeLp);
            box.addView(et, etLp);
        } else {
            box.addView(et, etLp);
            box.addView(eyeBtn, eyeLp);
        }

        LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
        bLp.setMargins(padH, 0, padH, 0);
        parent.addView(box, bLp);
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
        chip.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8),
                AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8));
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
}
