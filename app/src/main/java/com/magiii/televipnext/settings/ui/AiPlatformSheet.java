package com.magiii.televipnext.settings.ui;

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
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;

import java.net.URI;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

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
public final class AiPlatformSheet {

    public static final int TAB_PROVIDERS = 0;
    public static final int TAB_MODELS = 1;
    public static final int TAB_ACTIONS = 2;
    public static final int TAB_TOOLS = 3;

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

    private AiPlatformSheet() {}

    public static void show(Context ctx, Runnable onChanged) {
        show(ctx, UiDesign.Palette.of(Theme.isLight()), TAB_PROVIDERS, null, onChanged);
    }

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        show(ctx, p, TAB_PROVIDERS, null, onChanged);
    }

    public static void show(Context ctx, UiDesign.Palette p, int initialTab, Runnable onChanged) {
        show(ctx, p, initialTab, null, onChanged);
    }

    public static void openProviderDirect(Context ctx, UiDesign.Palette p, String providerId, Runnable onChanged) {
        show(ctx, p != null ? p : UiDesign.Palette.of(Theme.isLight()), TAB_PROVIDERS, providerId, onChanged);
    }

    private static void show(
            Context ctx, UiDesign.Palette p, int initialTab, String directProviderId, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            Handler main = new Handler(Looper.getMainLooper());
            AtomicBoolean dismissed = new AtomicBoolean(false);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.AiPlatform), 0.92f, 760)
                    .setFixedHeight(true);
            sheet.enableKeyboardInsets();
            TextView toastView = sheet.attachToastOverlay();
            Runnable[] hideToastRef = new Runnable[1];

            BiConsumer<String, Boolean> showToast = (msg, isErr) -> {
                if (dismissed.get() || msg == null || msg.trim().isEmpty()) return;
                main.post(() -> {
                    if (dismissed.get()) return;
                    toastView.animate().cancel();
                    if (hideToastRef[0] != null) {
                        main.removeCallbacks(hideToastRef[0]);
                        hideToastRef[0] = null;
                    }
                    if (Boolean.TRUE.equals(isErr)) {
                        int errBg = p.tokens.dangerRed;
                        GradientDrawable bg = new GradientDrawable();
                        bg.setCornerRadius(dp(activity, 20));
                        bg.setColor(errBg);
                        toastView.setBackground(bg);
                        toastView.setTextColor(ContrastGuard.bestOnColor(errBg));
                        int slidePx = dp(activity, 12);
                        toastView.setText(msg);
                        toastView.setVisibility(View.VISIBLE);
                        toastView.setAlpha(0f);
                        toastView.setTranslationY(slidePx);
                        toastView.animate()
                                .alpha(1f)
                                .translationY(0f)
                                .setDuration(180)
                                .start();
                        Runnable hide = () -> {
                            if (dismissed.get()) return;
                            toastView.animate()
                                    .alpha(0f)
                                    .translationY(slidePx)
                                    .setDuration(160)
                                    .withEndAction(() -> toastView.setVisibility(View.GONE))
                                    .start();
                        };
                        hideToastRef[0] = hide;
                        main.postDelayed(hide, 2400L);
                    } else {
                        toastView.setBackground(UiDesign.createFloatingToastDrawable(p, dp(activity, 20)));
                        toastView.setTextColor(Color.WHITE);
                        UiBottomSheet.showToast(toastView, main, hideToastRef, msg);
                    }
                });
            };

            UiBottomSheet.TabController tabs = sheet.setupTabs(
                    new String[]{
                            Translator.get(Keys.AiTabProviders),
                            Translator.get(Keys.AiTabModels),
                            Translator.get(Keys.AiTabActions),
                            Translator.get(Keys.AiTabTools)
                    },
                    initialTab);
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
                    activity, sheet, p, mediumTf, rtl, modelsPage, callbacks);

            refreshAllRef[0] = () -> {
                AiProvidersTabPage.rebuild(activity, sheet, p, mediumTf, rtl, providersPage, main, dismissed,
                        showToast, callbacks);
                refreshModelsRef[0].run();
                AiActionsTabPage.rebuild(activity, sheet, p, mediumTf, rtl, actionsPage, main, dismissed,
                        showToast, callbacks);
                AiToolsTabPage.rebuild(activity, sheet, p, mediumTf, rtl, toolsPage, main, dismissed,
                        showToast, callbacks);
            };
            refreshAllRef[0].run();

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                toastView.animate().cancel();
                if (hideToastRef[0] != null) {
                    main.removeCallbacks(hideToastRef[0]);
                    hideToastRef[0] = null;
                }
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
            SheetCallbacks callbacks) {
        page.removeAllViews();
        AiConfig.State state = AiConfig.getState();

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiTabRouting),
                Color.rgb(14, 165, 233), UiDesign.ICON_CONNECTIONS));

        Object[][] slots = new Object[][]{
                {AiTaskSlot.DEFAULT_CHAT, Keys.AiSlotDefault, Keys.AiSlotDefaultDesc},
                {AiTaskSlot.FAST_TRANSLATE, Keys.AiSlotTranslate, Keys.AiSlotTranslateDesc},
                {AiTaskSlot.DEEP_SUMMARY, Keys.AiSlotSummary, Keys.AiSlotSummaryDesc},
                {AiTaskSlot.VISION_OCR, Keys.AiSlotVision, Keys.AiSlotVisionDesc},
                {AiTaskSlot.AUDIO_STT, Keys.AiSlotAudio, Keys.AiSlotAudioDesc}
        };

        for (Object[] entry : slots) {
            final AiTaskSlot slot = (AiTaskSlot) entry[0];
            final String titleStr = Translator.get((String) entry[1]);
            final String descStr = Translator.get((String) entry[2]);

            card.addView(CreditsSheet.createDivider(activity, p));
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

            card.addView(buildPickerSummaryRow(activity, p, mediumTf, rtl, titleStr, descStr, pillLabel, () ->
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
                            })));
        }

        LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
        cLp.bottomMargin = dp(activity, 10);
        page.addView(card, cLp);

        // Card 2: Automatic Failover / Fallback Model
        LinearLayout fbCard = UiSheetComponents.createCard(activity, p);
        fbCard.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiFallbackSection),
                Color.rgb(245, 158, 11), UiDesign.ICON_CONNECTIONS));
        fbCard.addView(CreditsSheet.createDivider(activity, p));

        AiResolvedModel fbResolved = state.resolveRef(state.fallbackModel);
        String fbPill = fbResolved != null ? fbResolved.getModelDisplayName() : Translator.get(Keys.AiNone);
        fbCard.addView(buildPickerSummaryRow(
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
                        })));
        page.addView(fbCard, UiSheetComponents.matchWrap());
    }

    private static View buildPickerSummaryRow(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            String title, String desc, String pillLabel, Runnable onClick) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(activity, 54));
        row.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12));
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
            dlp.topMargin = dp(activity, 2);
            textCol.addView(dTv, dlp);
        }

        TextView pill = new TextView(activity);
        pill.setText(pillLabel);
        pill.setTextColor(p.tokens.accentText);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        pill.setTypeface(mediumTf);
        pill.setSingleLine(true);
        pill.setMaxWidth(dp(activity, 150));
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setPadding(dp(activity, 10), dp(activity, 5), dp(activity, 10), dp(activity, 5));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(p.accentSoft);
        pillBg.setCornerRadius(dp(activity, 10));
        pill.setBackground(pillBg);

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            pLp.rightMargin = dp(activity, 10);
            row.addView(pill, pLp);
            row.addView(textCol, tLp);
        } else {
            pLp.leftMargin = dp(activity, 10);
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
        holder.setMinimumWidth(dp(activity, 48));
        holder.setMinimumHeight(dp(activity, 44));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(activity, 48), dp(activity, 28), Gravity.CENTER);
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
            WrapChipGroup grp = new WrapChipGroup(activity, 6f, 6f, rtl);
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
        nrLp.setMargins(padH, dp(activity, 8), padH, dp(activity, 12));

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
        halfLp1.setMarginEnd(dp(activity, 10));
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
        et.setMinimumHeight(dp(activity, 42));
        et.setPadding(dp(activity, 12), dp(activity, 9), dp(activity, 12), dp(activity, 9));
        et.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(activity, 10)));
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
        lp.setMargins(padH, topMargin, padH, dp(activity, 4));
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
        chip.setMinimumHeight(dp(activity, 40));
        chip.setMinimumWidth(dp(activity, 40));
        chip.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8));
        styleSelectChip(activity, p, mediumTf, chip, selected);
        UiDesign.attachPressScale(chip);
        return chip;
    }

    static void styleSelectChip(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, TextView chip, boolean selected) {
        float r = dp(activity, 14);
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
        float r = dp(activity, p.usesFloatingChrome ? 12f : 10f);
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(p.tokens.onAccentText);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(dp(activity, 42));
        btn.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10));
        btn.setBackground(UiDesign.createPrimaryButtonDrawable(p, r));
        btn.setForeground(UiDesign.createPillRippleOverlay(
                ContrastGuard.withAlpha(p.tokens.onAccentText, 46), r));
        UiDesign.attachPressScale(btn);
        return btn;
    }

    static TextView buildTintedAccentButton(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, String text) {
        float r = dp(activity, p.usesFloatingChrome ? 12f : 10f);
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(p.tokens.accentText);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(dp(activity, 42));
        btn.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10));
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
        float r = dp(activity, p.usesFloatingChrome ? 12f : 10f);
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(p.tokens.dangerRed);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(dp(activity, 42));
        btn.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ContrastGuard.withAlpha(p.tokens.dangerRed, p.light ? 26 : 40));
        bg.setCornerRadius(r);
        btn.setBackground(bg);
        btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        UiDesign.attachPressScale(btn);
        return btn;
    }

    static int dp(Context ctx, float dp) {
        return UiSheetComponents.dp(ctx, dp);
    }
}
