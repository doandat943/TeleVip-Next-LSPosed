package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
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
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.ai.context.ChatContextCollector;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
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
                    OPT_PRIVACY_HIDDEN_CHATS)
            .build();

    private static final long SEARCH_DEBOUNCE_MS = 120L;

    private static final class SlotBinding {
        final AiTaskSlot slot;
        final UiOptionSpec option;

        SlotBinding(AiTaskSlot slot, UiOptionSpec option) {
            this.slot = slot;
            this.option = option;
        }
    }

    private static final SlotBinding[] MODEL_SLOTS = {
            new SlotBinding(AiTaskSlot.DEFAULT_CHAT, OPT_SLOT_DEFAULT),
            new SlotBinding(AiTaskSlot.FAST_TRANSLATE, OPT_SLOT_TRANSLATE),
            new SlotBinding(AiTaskSlot.DEEP_TRANSLATE, OPT_SLOT_DEEP_TRANSLATE),
            new SlotBinding(AiTaskSlot.DEEP_SUMMARY, OPT_SLOT_SUMMARY),
            new SlotBinding(AiTaskSlot.VISION_OCR, OPT_SLOT_VISION),
            new SlotBinding(AiTaskSlot.AUDIO_STT, OPT_SLOT_AUDIO)
    };

    /** Granular refresh callbacks so in-place switch toggles never wipe active tab animations. */
    interface SheetCallbacks {
        void onProviderToggled();
        void onDataMutated();
        void onExternalChanged();
    }

    /** Shared per-sheet session context passed to tab and editor pages. */
    static final class SettingsHost {
        final Activity activity;
        final UiBottomSheet sheet;
        final UiSheetScope ui;
        final UiDesign.Palette p;
        final Typeface mediumTf;
        final boolean rtl;
        final Handler main;
        final AtomicBoolean dismissed;
        final SheetCallbacks callbacks;

        SettingsHost(
                Activity activity,
                UiBottomSheet sheet,
                UiSheetScope ui,
                UiDesign.Palette p,
                Typeface mediumTf,
                boolean rtl,
                Handler main,
                AtomicBoolean dismissed,
                SheetCallbacks callbacks) {
            this.activity = activity;
            this.sheet = sheet;
            this.ui = ui;
            this.p = p;
            this.mediumTf = mediumTf;
            this.rtl = rtl;
            this.main = main;
            this.dismissed = dismissed;
            this.callbacks = callbacks;
        }

        int dp(float v) {
            return AndroidHelpers.dp(activity, v);
        }

        boolean isAlive() {
            return !dismissed.get() && !activity.isFinishing() && !activity.isDestroyed();
        }

        void showToast(String msg, boolean isErr) {
            if (!dismissed.get()) {
                sheet.showToast(msg, isErr);
            }
        }
    }

    /** Reusable pinned search pill with clear button and 120ms debounced query callback. */
    static final class SearchBar {
        final LinearLayout root;
        final EditText input;
        private Runnable onQueryChanged;

        SearchBar(Activity activity, UiDesign.Palette p, boolean rtl, String hint) {
            root = new LinearLayout(activity);
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setMinimumHeight(AndroidHelpers.dp(activity, 42));
            root.setBackground(UiDesign.createInsetSurfaceDrawable(p, AndroidHelpers.dp(activity, 12)));

            ImageView searchIv = new ImageView(activity);
            searchIv.setImageDrawable(UiVectorIcons.searchIcon(p.textMuted));
            searchIv.setScaleType(ImageView.ScaleType.FIT_CENTER);

            input = new EditText(activity);
            input.setHint(hint);
            input.setHintTextColor(p.textMuted);
            input.setTextColor(p.textPrimary);
            input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            input.setSingleLine(true);
            input.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            input.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            input.setBackground(null);
            int pad8 = AndroidHelpers.dp(activity, 8);
            input.setPadding(pad8, pad8, pad8, pad8);

            ImageView clearBtn = new ImageView(activity);
            clearBtn.setImageDrawable(UiVectorIcons.closeIcon(p.textSecondary));
            clearBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int clrPad = AndroidHelpers.dp(activity, 11);
            clearBtn.setPadding(clrPad, clrPad, clrPad, clrPad);
            clearBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 20)));
            UiDesign.attachPressScale(clearBtn);
            clearBtn.setVisibility(View.GONE);

            int iconPx = AndroidHelpers.dp(activity, 18);
            LinearLayout.LayoutParams sIvLp = new LinearLayout.LayoutParams(iconPx, iconPx);
            LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(
                    AndroidHelpers.dp(activity, 38), AndroidHelpers.dp(activity, 38));
            if (rtl) {
                sIvLp.rightMargin = AndroidHelpers.dp(activity, 12);
                clrLp.leftMargin = AndroidHelpers.dp(activity, 2);
                root.addView(clearBtn, clrLp);
                root.addView(input, etLp);
                root.addView(searchIv, sIvLp);
            } else {
                sIvLp.leftMargin = AndroidHelpers.dp(activity, 12);
                clrLp.rightMargin = AndroidHelpers.dp(activity, 2);
                root.addView(searchIv, sIvLp);
                root.addView(input, etLp);
                root.addView(clearBtn, clrLp);
            }

            clearBtn.setOnClickListener(v -> {
                input.setText("");
                if (onQueryChanged != null) {
                    MainThread.removeCallbacks(onQueryChanged);
                    onQueryChanged.run();
                }
            });
            input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    clearBtn.setVisibility(s != null && s.length() > 0 ? View.VISIBLE : View.GONE);
                    if (onQueryChanged != null) {
                        MainThread.removeCallbacks(onQueryChanged);
                        MainThread.postDelayed(onQueryChanged, SEARCH_DEBOUNCE_MS);
                    }
                }
                @Override public void afterTextChanged(Editable s) {}
            });
        }

        void bindQueryChanged(Runnable listener) {
            this.onQueryChanged = listener;
        }

        void cancelDebounce() {
            if (onQueryChanged != null) {
                MainThread.removeCallbacks(onQueryChanged);
            }
        }
    }

    private AiSettingsSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        show(ctx, p, null, onChanged, null);
    }

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged, Runnable onDismiss) {
        show(ctx, p, null, onChanged, onDismiss);
    }

    public static void openProviderDirect(Context ctx, UiDesign.Palette p, String providerId, Runnable onChanged) {
        show(ctx, p != null ? p : UiDesign.Palette.of(Theme.isLight()), providerId, onChanged, null);
    }

    private static void show(
            Context ctx,
            UiDesign.Palette p,
            String directProviderId,
            Runnable onChanged,
            Runnable onDismiss) {
        Activity activity = AndroidHelpers.resolveActivityOrCurrent(ctx);
        if (activity == null) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            Handler main = new Handler(Looper.getMainLooper());
            AtomicBoolean dismissed = new AtomicBoolean(false);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.AiSettings), 0.92f, 760);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();

            UiBottomSheet.TabController tabs = ui.tabs(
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
                    refreshModelsRef[0].run();
                    if (onChanged != null) onChanged.run();
                }

                @Override
                public void onDataMutated() {
                    refreshAllRef[0].run();
                    if (onChanged != null) onChanged.run();
                }

                @Override
                public void onExternalChanged() {
                    if (onChanged != null) onChanged.run();
                }
            };

            SettingsHost host = new SettingsHost(
                    activity, sheet, ui, p, mediumTf, rtl, main, dismissed, callbacks);
            refreshModelsRef[0] = () -> rebuildModelsTab(host, modelsPage);
            refreshAllRef[0] = () -> {
                ui.clearBindings();
                ui.bindTab(0, Keys.AiTabProviders);
                ui.bindTab(1, Keys.AiTabModels);
                ui.bindTab(2, Keys.AiTabActions);
                ui.bindTab(3, Keys.AiTabTools);
                AiProvidersTabPage.rebuild(host, providersPage);
                refreshModelsRef[0].run();
                AiActionsTabPage.rebuild(host, actionsPage);
                AiToolsTabPage.rebuild(host, toolsPage);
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
                        if (host.isAlive()) {
                            AiProviderEditorPage.open(host, target.copy(), false);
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

    private static void rebuildModelsTab(SettingsHost host, LinearLayout page) {
        page.removeAllViews();
        AiConfig.State state = AiConfig.getState();

        LinearLayout card = UiSheetComponents.createCard(host.activity, host.p);
        card.addView(UiSheetComponents.createSectionHeaderRow(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiTabRouting),
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_CONNECTIONS));

        boolean hasAnyReady = state.hasAnyReadyModel();
        for (SlotBinding binding : MODEL_SLOTS) {
            final AiTaskSlot slot = binding.slot;
            final String titleStr = Translator.get(binding.option.titleKey);

            AiModelRef assignedRef = state.taskRoutes.get(slot.id);
            AiResolvedModel assigned = state.resolveRef(assignedRef);
            if (assigned != null && !assigned.isReady()) {
                assigned = null;
            }
            AiResolvedModel effective = state.resolveModel(slot);
            String pillLabel;
            int pillColorOverride = 0;
            if (assigned != null) {
                pillLabel = assigned.getModelDisplayName();
            } else if (slot == AiTaskSlot.DEFAULT_CHAT) {
                if (effective != null) {
                    pillLabel = "\u21B3 " + effective.getModelDisplayName();
                    pillColorOverride = host.p.textSecondary;
                } else {
                    pillLabel = Translator.get(Keys.AiStatusUnconfigured);
                    pillColorOverride = host.p.tokens.dangerRed;
                }
            } else if (effective != null) {
                pillLabel = "\u21B3 " + effective.getModelDisplayName();
                pillColorOverride = host.p.textSecondary;
            } else if (slot == AiTaskSlot.AUDIO_STT && hasAnyReady) {
                pillLabel = Translator.get(Keys.AiSlotNoAudioModel);
                pillColorOverride = host.p.tokens.warningOrange;
            } else {
                pillLabel = Translator.get(Keys.AiInheritDefault);
                pillColorOverride = host.p.textSecondary;
            }

            TextView valTv = host.ui.value(card, binding.option, pillLabel, () ->
                    AiModelPickerPage.push(
                            host.activity, host.sheet, host.p, host.mediumTf, host.rtl, titleStr,
                            assignedRef,
                            slot != AiTaskSlot.DEFAULT_CHAT ? Translator.get(Keys.AiInheritDefault) : null,
                            true,
                            picked -> {
                                AiConfig.update(next -> {
                                    if (picked == null || picked.isEmpty()) {
                                        next.taskRoutes.remove(slot.id);
                                    } else {
                                        next.taskRoutes.put(slot.id, picked);
                                    }
                                });
                                host.callbacks.onDataMutated();
                            }), true);
            if (pillColorOverride != 0) {
                valTv.setTextColor(pillColorOverride);
            }
        }

        LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
        cLp.bottomMargin = host.dp(10);
        page.addView(card, cLp);

        LinearLayout fbCard = UiSheetComponents.createCard(host.activity, host.p);
        fbCard.addView(UiSheetComponents.createSectionHeaderRow(
                host.activity, host.p, host.mediumTf, Translator.get(Keys.AiFallbackSection),
                Color.rgb(245, 158, 11), UiVectorIcons.ICON_CONNECTIONS));

        AiResolvedModel fbResolved = state.resolveRef(state.fallbackModel);
        if (fbResolved != null && !fbResolved.isReady()) {
            fbResolved = null;
        }
        String fbPill = fbResolved != null ? fbResolved.getModelDisplayName() : Translator.get(Keys.AiNone);
        host.ui.value(fbCard, OPT_FALLBACK_MODEL, fbPill, () ->
                AiModelPickerPage.push(
                        host.activity, host.sheet, host.p, host.mediumTf, host.rtl,
                        Translator.get(Keys.AiFallbackModel),
                        state.fallbackModel,
                        Translator.get(Keys.AiNone),
                        true,
                        picked -> {
                            AiConfig.update(next -> next.fallbackModel = picked);
                            host.callbacks.onDataMutated();
                        }), true);
        page.addView(fbCard, UiSheetComponents.matchWrap());
    }

    // =========================================================================
    // Shared form, localization, and dialog helpers
    // =========================================================================

    public static void promptCustomMessageCount(
            Activity activity, int currentValue, IntConsumer onSelected) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || onSelected == null) return;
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
                    int val = ChatContextCollector.parseClampedMessageCount(trimmedText(input), 1, 500, -1);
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

    static void applyRtlGravity(TextView tv, boolean rtl) {
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
    }

    static String trimmedText(EditText et) {
        return et != null && et.getText() != null ? et.getText().toString().trim() : "";
    }

    static String resolveSecret(EditText et, String lockedSecret) {
        String entered = trimmedText(et);
        return (entered.isEmpty() && lockedSecret != null) ? lockedSecret : entered;
    }

    static String localizeReasoningMode(String mode) {
        if (AiModelEntry.REASONING_OFF.equals(mode)) return Translator.get(Keys.AiReasoningOff);
        if (AiModelEntry.REASONING_LOW.equals(mode)) return Translator.get(Keys.AiReasoningLow);
        if (AiModelEntry.REASONING_MEDIUM.equals(mode)) return Translator.get(Keys.AiReasoningMedium);
        if (AiModelEntry.REASONING_HIGH.equals(mode)) return Translator.get(Keys.AiReasoningHigh);
        return Translator.get(Keys.AiReasoningAuto);
    }

    static String localizeTaskSlot(AiTaskSlot slot) {
        if (slot == AiTaskSlot.FAST_TRANSLATE) return Translator.get(Keys.AiSlotTranslate);
        if (slot == AiTaskSlot.DEEP_TRANSLATE) return Translator.get(Keys.AiSlotDeepTranslate);
        if (slot == AiTaskSlot.DEEP_SUMMARY) return Translator.get(Keys.AiSlotSummary);
        if (slot == AiTaskSlot.VISION_OCR) return Translator.get(Keys.AiSlotVision);
        if (slot == AiTaskSlot.AUDIO_STT) return Translator.get(Keys.AiSlotAudio);
        return Translator.get(Keys.AiSlotDefault);
    }

    /**
     * Shared tappable entity row with a trailing pill switch (used by Providers, Managed Models,
     * Quick Actions, and Tool Connectors).
     */
    static View buildSwitchItemRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String titleText,
            String subtitleText,
            int subtitleMaxLines,
            View extraBelow,
            boolean enabled,
            Runnable onTapRow,
            Consumer<Boolean> onToggle) {
        return buildSwitchItemRow(
                activity, p, mediumTf, rtl, null, titleText, subtitleText, 0,
                subtitleMaxLines, extraBelow, enabled, onTapRow, onToggle);
    }

    static View buildSwitchItemRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            View leadingView,
            String titleText,
            String subtitleText,
            int subtitleColorOverride,
            int subtitleMaxLines,
            View extraBelow,
            boolean enabled,
            Runnable onTapRow,
            Consumer<Boolean> onToggle) {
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
        title.setText(titleText);
        title.setTextColor(enabled ? p.textPrimary : p.textMuted);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        title.setTypeface(mediumTf);
        applyRtlGravity(title, rtl);
        col.addView(title, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(subtitleText)) {
            TextView sub = new TextView(activity);
            sub.setText(subtitleText);
            sub.setTextColor(subtitleColorOverride != 0 ? subtitleColorOverride : p.textSecondary);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            if (subtitleMaxLines > 0) {
                sub.setLineSpacing(AndroidHelpers.dp(activity, 1.5f), 1f);
                sub.setMaxLines(subtitleMaxLines);
                sub.setEllipsize(TextUtils.TruncateAt.END);
            }
            applyRtlGravity(sub, rtl);
            col.addView(sub, UiSheetComponents.topMarginLp(activity, 2));
        }

        if (extraBelow != null) {
            LinearLayout.LayoutParams extraLp = extraBelow.getLayoutParams() instanceof LinearLayout.LayoutParams
                    ? (LinearLayout.LayoutParams) extraBelow.getLayoutParams()
                    : UiSheetComponents.topMarginLp(activity, 4);
            col.addView(extraBelow, extraLp);
        }

        if (leadingView != null) {
            leadingView.setAlpha(enabled ? 1f : 0.45f);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, enabled, p);
        FrameLayout swHolder = wrapSwitchTouchTarget(activity, sw, v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            title.setTextColor(next ? p.textPrimary : p.textMuted);
            if (leadingView != null) {
                leadingView.setAlpha(next ? 1f : 0.45f);
            }
            onToggle.accept(next);
        });

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        LinearLayout.LayoutParams leadLp = leadingView != null
                ? (leadingView.getLayoutParams() instanceof LinearLayout.LayoutParams
                        ? (LinearLayout.LayoutParams) leadingView.getLayoutParams()
                        : new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                : null;
        if (rtl) {
            swLp.rightMargin = AndroidHelpers.dp(activity, 10);
            row.addView(swHolder, swLp);
            row.addView(col, colLp);
            if (leadingView != null) {
                leadLp.leftMargin = AndroidHelpers.dp(activity, 12);
                row.addView(leadingView, leadLp);
            }
        } else {
            if (leadingView != null) {
                leadLp.rightMargin = AndroidHelpers.dp(activity, 12);
                row.addView(leadingView, leadLp);
            }
            swLp.leftMargin = AndroidHelpers.dp(activity, 10);
            row.addView(col, colLp);
            row.addView(swHolder, swLp);
        }
        row.setOnClickListener(v -> onTapRow.run());
        return row;
    }

    private static FrameLayout wrapSwitchTouchTarget(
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

    static void addFieldLabel(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            LinearLayout parent, String label, int padH, int topMargin) {
        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(mediumTf);
        applyRtlGravity(tv, rtl);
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
}
