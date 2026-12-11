package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ai.actions.AiAction;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiResponse;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.features.ai.tools.AiWebSearchClient;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/**
 * Modern 4-tab AI Settings Sheet:
 * <ul>
 *     <li><b>Providers</b>: Decoupled {@code Provider (1) -> Models (N)} catalog with multi-select
 *         {@code /models} sync, manual model ID entry, capability badges, and per-model SDK overrides.</li>
 *     <li><b>Models</b>: Role-based default model routing (Chat, Translate, Summary, Vision, Audio)
 *         and optional automatic Fallback Model failover.</li>
 *     <li><b>Actions</b>: Contextual Telegram Quick Actions (Writing Tools) for messages, composer,
 *         and media.</li>
 *     <li><b>Tools</b>: Modular Remote MCP / REST Search connectors, Telegram integrations, and
 *         dedicated Privacy &amp; Guardrails controls.</li>
 * </ul>
 */
public final class AiPlatformSheet {

    public static final int TAB_PROVIDERS = 0;
    public static final int TAB_MODELS = 1;
    public static final int TAB_ACTIONS = 2;
    public static final int TAB_TOOLS = 3;

    private static final int ERROR_COLOR_LIGHT = 0xFFD93025;
    private static final int ERROR_COLOR_DARK = 0xFFFF6B6B;
    private static final int SUCCESS_COLOR_LIGHT = 0xFF15803D;
    private static final int SUCCESS_COLOR_DARK = 0xFF4ADE80;

    private static final ExecutorService IO_EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tv-ai-ui");
        t.setDaemon(true);
        return t;
    });

    /** Optional hook registered by Commit 6's MCP client to discover {@code tools/list} from a connector. */
    public interface ToolDiscoveryHook {
        List<AiToolConnector.ToolSpec> discoverTools(AiToolConnector connector) throws Exception;
    }

    private static volatile ToolDiscoveryHook toolDiscoveryHook;

    public static void setToolDiscoveryHook(ToolDiscoveryHook hook) {
        toolDiscoveryHook = hook;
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
            int errorColor = p.light ? ERROR_COLOR_LIGHT : ERROR_COLOR_DARK;
            int successColor = p.light ? SUCCESS_COLOR_LIGHT : SUCCESS_COLOR_DARK;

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
                    if (hideToastRef[0] != null) main.removeCallbacks(hideToastRef[0]);
                    toastView.setText(msg);
                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(dp(activity, 14));
                    bg.setColor(isErr ? errorColor : (p.light ? 0xFF1E293B : 0xFF334155));
                    toastView.setBackground(bg);
                    toastView.setTextColor(Color.WHITE);
                    toastView.setVisibility(View.VISIBLE);
                    toastView.setAlpha(0f);
                    toastView.animate().alpha(1f).setDuration(150).start();
                    hideToastRef[0] = () -> toastView.animate().alpha(0f).setDuration(180)
                            .withEndAction(() -> toastView.setVisibility(View.GONE)).start();
                    main.postDelayed(hideToastRef[0], 2400);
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
            Runnable notifyChanged = () -> {
                if (refreshAllRef[0] != null) refreshAllRef[0].run();
                if (onChanged != null) onChanged.run();
            };

            refreshAllRef[0] = () -> {
                rebuildProvidersTab(activity, sheet, p, mediumTf, rtl, providersPage, main, dismissed,
                        errorColor, successColor, showToast, notifyChanged);
                rebuildModelsTab(activity, sheet, p, mediumTf, rtl, modelsPage, notifyChanged);
                rebuildActionsTab(activity, sheet, p, mediumTf, rtl, actionsPage, main, dismissed,
                        showToast, notifyChanged);
                rebuildToolsTab(activity, sheet, p, mediumTf, rtl, toolsPage, main, dismissed,
                        showToast, notifyChanged);
            };
            refreshAllRef[0].run();

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                if (onChanged != null) onChanged.run();
            });
            sheet.present(p.light);

            if (!TextUtils.isEmpty(directProviderId)) {
                AiProvider target = AiConfig.getState().findProviderById(directProviderId);
                if (target != null) {
                    main.postDelayed(() -> {
                        if (!dismissed.get()) {
                            openProviderDetailPage(activity, sheet, p, mediumTf, rtl, target.copy(), false,
                                    main, dismissed, errorColor, successColor, showToast, notifyChanged);
                        }
                    }, 180L);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // =========================================================================
    // TAB 0: PROVIDERS (1 -> N MODELS)
    // =========================================================================

    private static void rebuildProvidersTab(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout page,
            Handler main,
            AtomicBoolean dismissed,
            int errorColor,
            int successColor,
            BiConsumer<String, Boolean> showToast,
            Runnable onChanged) {
        page.removeAllViews();
        AiConfig.State state = AiConfig.getState();

        LinearLayout listCard = UiSheetComponents.createCard(activity, p);
        listCard.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiTabProviders),
                Color.rgb(124, 77, 255), UiDesign.ICON_SPARKLES));

        if (state.providers.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText(Translator.get(Keys.AiNoProviders));
            empty.setTextColor(p.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            empty.setLineSpacing(dp(activity, 2f), 1f);
            empty.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            empty.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
            lp.setMargins(dp(activity, 16), dp(activity, 4), dp(activity, 16), dp(activity, 12));
            listCard.addView(empty, lp);
        } else {
            AiResolvedModel def = state.resolveModel(AiTaskSlot.DEFAULT_CHAT);
            String defaultProvId = def != null ? def.getProviderId() : "";
            for (int i = 0; i < state.providers.size(); i++) {
                final AiProvider prov = state.providers.get(i);
                listCard.addView(CreditsSheet.createDivider(activity, p));
                listCard.addView(buildProviderRow(
                        activity, p, mediumTf, rtl, prov, prov.id.equals(defaultProvId),
                        () -> openProviderDetailPage(activity, sheet, p, mediumTf, rtl, prov.copy(), false,
                                main, dismissed, errorColor, successColor, showToast, onChanged),
                        enabled -> {
                            AiConfig.State next = AiConfig.getMutableCopy();
                            AiProvider found = next.findProviderById(prov.id);
                            if (found != null) {
                                found.enabled = enabled;
                                AiConfig.saveState(next);
                                onChanged.run();
                            }
                        }));
            }
        }

        UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, listCard,
                "+ " + Translator.get(Keys.AiAddProvider), p.accentBlue, true,
                () -> openProviderDetailPage(
                        activity, sheet, p, mediumTf, rtl,
                        AiProvider.createBlank(AiConfig.generateProviderId(), AiProtocol.OPENAI_RESPONSES), true,
                        main, dismissed, errorColor, successColor, showToast, onChanged));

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
            java.util.function.Consumer<Boolean> onToggleEnabled) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 14), dp(activity, 12));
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
        String modelCountLabel = String.format(Locale.US,
                Translator.get(Keys.AiModelCount), prov.getEnabledModels().size());
        TextView sub = new TextView(activity);
        sub.setText(modelCountLabel + "  \u00B7  " + prov.resolveProtocol().displayName + "  \u00B7  " + authBit);
        sub.setTextColor(p.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        sub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        sub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams subLp = UiSheetComponents.matchWrap();
        subLp.topMargin = dp(activity, 2);
        textCol.addView(sub, subLp);

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, prov.enabled, p);
        sw.setOnClickListener(v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            onToggleEnabled.accept(next);
        });

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(activity, 46), dp(activity, 28));
        if (rtl) {
            swLp.rightMargin = dp(activity, 10);
            row.addView(sw, swLp);
            row.addView(textCol, tLp);
        } else {
            swLp.leftMargin = dp(activity, 10);
            row.addView(textCol, tLp);
            row.addView(sw, swLp);
        }
        row.setOnClickListener(v -> onOpen.run());
        return row;
    }

    private static void openProviderDetailPage(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiProvider draft,
            boolean isNew,
            Handler main,
            AtomicBoolean dismissed,
            int errorColor,
            int successColor,
            BiConsumer<String, Boolean> showToast,
            Runnable onChanged) {
        LinearLayout page = sheet.pushPage(
                Translator.get(isNew ? Keys.AiAddProvider : Keys.AiEditProvider), null);
        if (page == null) return;

        int padH = dp(activity, 16);

        // Card 1: Connection & Credentials
        LinearLayout connCard = UiSheetComponents.createCard(activity, p);
        EditText nameEt = addLabeledField(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiProviderName), draft.name, "OpenRouter / OpenAI / Ollama",
                InputType.TYPE_CLASS_TEXT, padH, dp(activity, 14));

        addFieldLabel(activity, p, mediumTf, rtl, connCard, Translator.get(Keys.AiProtocolLabel), padH, dp(activity, 10));
        final String[] protoRef = new String[]{draft.protocol};
        final EditText[] urlEtRef = new EditText[1];
        LinearLayout protoWrap = new LinearLayout(activity);
        protoWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams pwLp = UiSheetComponents.matchWrap();
        pwLp.setMargins(padH, dp(activity, 4), padH, dp(activity, 6));
        connCard.addView(protoWrap, pwLp);
        Runnable[] rebuildProtoRef = new Runnable[1];
        rebuildProtoRef[0] = () -> {
            protoWrap.removeAllViews();
            WrapChipGroup group = new WrapChipGroup(activity, 6f, 6f, rtl);
            for (AiProtocol pr : AiProtocol.values()) {
                boolean sel = pr.id.equals(protoRef[0]);
                TextView chip = buildSelectChip(activity, p, mediumTf, pr.displayName, sel);
                chip.setOnClickListener(v -> {
                    protoRef[0] = pr.id;
                    if (urlEtRef[0] != null && AiProtocol.isAnyDefaultBaseUrl(urlEtRef[0].getText().toString())) {
                        urlEtRef[0].setText(pr.defaultBaseUrl);
                    }
                    rebuildProtoRef[0].run();
                });
                group.addView(chip);
            }
            protoWrap.addView(group, UiSheetComponents.matchWrap());
        };
        rebuildProtoRef[0].run();

        EditText urlEt = addLabeledField(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiBaseUrlLabel), draft.baseUrl, AiProtocol.OPENAI_RESPONSES.defaultBaseUrl,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, padH, dp(activity, 10));
        urlEtRef[0] = urlEt;

        EditText keysEt = addLabeledField(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiApiKeysLabel), draft.apiKeys, Translator.get(Keys.AiApiKeysHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, dp(activity, 10));
        keysEt.setMinLines(1);
        keysEt.setMaxLines(3);

        EditText headersEt = addLabeledField(activity, p, mediumTf, rtl, connCard,
                Translator.get(Keys.AiExtraHeadersLabel), draft.extraHeadersJson,
                "{\"HTTP-Referer\":\"https://example.com\"}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, dp(activity, 10));
        headersEt.setMinLines(1);
        headersEt.setMaxLines(3);
        LinearLayout.LayoutParams padBottom = (LinearLayout.LayoutParams) headersEt.getLayoutParams();
        padBottom.bottomMargin = dp(activity, 14);
        headersEt.setLayoutParams(padBottom);

        LinearLayout.LayoutParams ccLp = UiSheetComponents.matchWrap();
        ccLp.bottomMargin = dp(activity, 10);
        page.addView(connCard, ccLp);

        // Card 2: Managed Models List (1 -> N)
        LinearLayout modelsCard = UiSheetComponents.createCard(activity, p);
        modelsCard.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiModelsSection),
                Color.rgb(14, 165, 233), UiDesign.ICON_SPARKLES));

        // Sync /models button + Quick Add Model ID row
        LinearLayout addRow = new LinearLayout(activity);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arLp = UiSheetComponents.matchWrap();
        arLp.setMargins(padH, dp(activity, 4), padH, dp(activity, 8));

        EditText manualModelEt = createInlineInput(activity, p, Translator.get(Keys.AiAddManualModelHint));
        manualModelEt.setSingleLine(true);
        manualModelEt.setImeOptions(EditorInfo.IME_ACTION_DONE);
        addRow.addView(manualModelEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView addManualBtn = buildPillButton(activity, p, mediumTf, "+", p.accentBlue, Color.WHITE);
        LinearLayout.LayoutParams amLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        amLp.leftMargin = dp(activity, 8);
        addRow.addView(addManualBtn, amLp);
        modelsCard.addView(addRow, arLp);

        TextView syncBtn = buildPillButton(activity, p, mediumTf,
                Translator.get(Keys.AiSyncModels), p.accentSoft, p.accentBlue);
        syncBtn.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sbLp = UiSheetComponents.matchWrap();
        sbLp.setMargins(padH, 0, padH, dp(activity, 10));
        modelsCard.addView(syncBtn, sbLp);

        LinearLayout modelsListBox = new LinearLayout(activity);
        modelsListBox.setOrientation(LinearLayout.VERTICAL);
        modelsCard.addView(modelsListBox, UiSheetComponents.matchWrap());

        LinearLayout.LayoutParams mcLp = UiSheetComponents.matchWrap();
        mcLp.bottomMargin = dp(activity, 10);
        page.addView(modelsCard, mcLp);

        // Live mutable working copy of provider models while editing
        Runnable[] rebuildModelsRef = new Runnable[1];
        rebuildModelsRef[0] = () -> {
            modelsListBox.removeAllViews();
            if (draft.models.isEmpty()) {
                TextView empty = new TextView(activity);
                empty.setText(Translator.get(Keys.AiAddManualModelHint));
                empty.setTextColor(p.textMuted);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                empty.setPadding(padH, dp(activity, 4), padH, dp(activity, 12));
                modelsListBox.addView(empty, UiSheetComponents.matchWrap());
                return;
            }
            for (int i = 0; i < draft.models.size(); i++) {
                final AiModelEntry m = draft.models.get(i);
                modelsListBox.addView(CreditsSheet.createDivider(activity, p));
                modelsListBox.addView(buildManagedModelRow(
                        activity, p, mediumTf, rtl, m,
                        () -> openModelDetailPage(activity, sheet, p, mediumTf, rtl, m.copy(),
                                updated -> {
                                    draft.upsertModel(updated);
                                    rebuildModelsRef[0].run();
                                },
                                () -> {
                                    draft.removeModel(m.id);
                                    rebuildModelsRef[0].run();
                                }),
                        en -> m.enabled = en));
            }
        };
        rebuildModelsRef[0].run();

        Runnable doAddManual = () -> {
            String raw = manualModelEt.getText() != null ? manualModelEt.getText().toString().trim() : "";
            if (raw.isEmpty()) return;
            manualModelEt.setText("");
            if (draft.findModel(raw) == null) {
                draft.upsertModel(AiModelEntry.create(raw));
                rebuildModelsRef[0].run();
            }
        };
        addManualBtn.setOnClickListener(v -> doAddManual.run());
        manualModelEt.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) { doAddManual.run(); return true; }
            return false;
        });

        java.util.function.Supplier<AiProvider> readDraft = () -> {
            AiProvider out = draft.copy();
            out.name = nameEt.getText().toString().trim();
            out.protocol = protoRef[0];
            out.baseUrl = urlEt.getText().toString().trim();
            out.apiKeys = keysEt.getText().toString().trim();
            out.extraHeadersJson = headersEt.getText().toString().trim();
            out.normalize();
            return out;
        };

        // Sync /models multi-select catalog
        syncBtn.setOnClickListener(v -> {
            AiProvider snapshot = readDraft.get();
            syncBtn.setEnabled(false);
            syncBtn.setText(Translator.get(Keys.AiFetchingModels));
            IO_EXECUTOR.execute(() -> {
                try {
                    List<AiModelEntry> discovered = AiHttpClient.fetchModels(snapshot, true);
                    main.post(() -> {
                        if (dismissed.get()) return;
                        syncBtn.setEnabled(true);
                        syncBtn.setText(Translator.get(Keys.AiSyncModels));
                        if (discovered.isEmpty()) {
                            showToast.accept(Translator.get(Keys.AiModelsFailed), true);
                            return;
                        }
                        showToast.accept(String.format(Locale.getDefault(),
                                Translator.get(Keys.AiModelsLoaded), discovered.size()), false);
                        openSyncModelsMultiSelectPage(activity, sheet, p, mediumTf, rtl, draft, discovered,
                                () -> rebuildModelsRef[0].run());
                    });
                } catch (Throwable err) {
                    main.post(() -> {
                        if (dismissed.get()) return;
                        syncBtn.setEnabled(true);
                        syncBtn.setText(Translator.get(Keys.AiSyncModels));
                        String msg = err.getMessage() != null ? err.getMessage() : Translator.get(Keys.AiModelsFailed);
                        showToast.accept(msg, true);
                    });
                }
            });
        });

        // Card 3: Test, Save, and optional Delete Provider
        LinearLayout actionCard = UiSheetComponents.createCard(activity, p);
        TextView testStatusTv = new TextView(activity);
        testStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        testStatusTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams tsLp = UiSheetComponents.matchWrap();
        tsLp.setMargins(padH, dp(activity, 12), padH, 0);
        actionCard.addView(testStatusTv, tsLp);

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = UiSheetComponents.matchWrap();
        brLp.setMargins(padH, dp(activity, 12), padH, dp(activity, 12));

        TextView testBtn = buildPillButton(activity, p, mediumTf, Translator.get(Keys.AiTestConnection),
                p.accentSoft, p.accentBlue);
        testBtn.setGravity(Gravity.CENTER);
        TextView saveBtn = buildPillButton(activity, p, mediumTf, Translator.get(Keys.AiSaveProfile),
                p.accentBlue, Color.WHITE);
        saveBtn.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, dp(activity, 42), 1f);
        b1Lp.rightMargin = dp(activity, 10);
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, dp(activity, 42), 1f);
        btnRow.addView(testBtn, b1Lp);
        btnRow.addView(saveBtn, b2Lp);
        actionCard.addView(btnRow, brLp);

        if (!isNew) {
            UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, actionCard,
                    Translator.get(Keys.AiDeleteProvider), errorColor, true, () -> {
                        AiConfig.State st = AiConfig.getMutableCopy();
                        st.providers.removeIf(item -> item.id.equals(draft.id));
                        AiConfig.saveState(st);
                        sheet.popPage();
                        onChanged.run();
                    });
        }
        page.addView(actionCard, UiSheetComponents.matchWrap());

        testBtn.setOnClickListener(v -> {
            AiProvider snapshot = readDraft.get();
            testBtn.setEnabled(false);
            testStatusTv.setVisibility(View.VISIBLE);
            testStatusTv.setTextColor(p.textSecondary);
            testStatusTv.setText("...");
            IO_EXECUTOR.execute(() -> {
                AiHttpClient.TestResult res = AiHttpClient.testConnection(snapshot, "");
                main.post(() -> {
                    if (dismissed.get()) return;
                    testBtn.setEnabled(true);
                    if (res.ok) {
                        testStatusTv.setTextColor(successColor);
                        testStatusTv.setText(String.format(Locale.getDefault(),
                                Translator.get(Keys.AiTestSuccess), res.latencyMs, res.preview));
                    } else {
                        testStatusTv.setTextColor(errorColor);
                        testStatusTv.setText(Translator.get(Keys.AiTestFailed) + ": " + res.error);
                    }
                });
            });
        });

        saveBtn.setOnClickListener(v -> {
            // Also include any typed manual model ID the user forgot to tap '+' on
            String pendingManual = manualModelEt.getText() != null ? manualModelEt.getText().toString().trim() : "";
            if (!pendingManual.isEmpty() && draft.findModel(pendingManual) == null) {
                draft.upsertModel(AiModelEntry.create(pendingManual));
            }
            AiProvider saved = readDraft.get();
            AiConfig.State st = AiConfig.getMutableCopy();
            boolean replaced = false;
            for (int i = 0; i < st.providers.size(); i++) {
                if (st.providers.get(i).id.equals(saved.id)) {
                    st.providers.set(i, saved);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                st.providers.add(saved);
            }
            AiConfig.saveState(st);
            sheet.popPage();
            onChanged.run();
        });
    }

    private static View buildManagedModelRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiModelEntry m,
            Runnable onEdit,
            java.util.function.Consumer<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 16), dp(activity, 10), dp(activity, 14), dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(activity);
        title.setText(m.getEffectiveName());
        title.setTextColor(m.enabled ? p.textPrimary : p.textMuted);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        title.setTypeface(mediumTf);
        title.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        title.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        col.addView(title, UiSheetComponents.matchWrap());

        List<String> metaParts = new ArrayList<>();
        if (!m.displayName.isEmpty() && !m.displayName.equals(m.id)) {
            metaParts.add(m.id);
        }
        if (!AiModelEntry.REASONING_AUTO.equals(m.reasoningMode)) {
            metaParts.add("Reasoning: " + m.reasoningMode);
        }
        if (m.temperature != null) {
            metaParts.add("Temp " + m.temperature);
        }
        if (m.maxTokens != null) {
            metaParts.add("Max " + m.maxTokens);
        }
        if (!metaParts.isEmpty()) {
            TextView sub = new TextView(activity);
            sub.setText(TextUtils.join(" · ", metaParts));
            sub.setTextColor(p.textSecondary);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            sub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            col.addView(sub, UiSheetComponents.matchWrap());
        }

        if (m.capabilities != null && !m.capabilities.isEmpty()) {
            WrapChipGroup caps = new WrapChipGroup(activity, 5f, 4f, rtl);
            for (String cap : m.capabilities) {
                caps.addView(AiModelPickerPage.buildCapabilityBadge(activity, p, cap));
            }
            LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
            cLp.topMargin = dp(activity, 4);
            col.addView(caps, cLp);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, m.enabled, p);
        sw.setOnClickListener(v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            title.setTextColor(next ? p.textPrimary : p.textMuted);
            onToggle.accept(next);
        });

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(activity, 46), dp(activity, 28));
        if (rtl) {
            swLp.rightMargin = dp(activity, 8);
            row.addView(sw, swLp);
            row.addView(col, tLp);
        } else {
            swLp.leftMargin = dp(activity, 8);
            row.addView(col, tLp);
            row.addView(sw, swLp);
        }
        row.setOnClickListener(v -> onEdit.run());
        return row;
    }

    private static void openSyncModelsMultiSelectPage(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiProvider draft,
            List<AiModelEntry> discovered,
            Runnable onApplied) {
        LinearLayout page = sheet.pushPage(Translator.get(Keys.AiSyncModelsTitle), null);
        if (page == null) return;

        final Map<String, AiModelEntry> discoveredById = new LinkedHashMap<>();
        for (AiModelEntry e : discovered) {
            discoveredById.put(e.id, e);
        }
        final Set<String> selectedIds = new LinkedHashSet<>();
        for (AiModelEntry existing : draft.models) {
            if (existing != null && !existing.id.isEmpty()) {
                selectedIds.add(existing.id);
            }
        }

        // Apply button bar at top for instant reach
        TextView applyBtn = buildPillButton(activity, p, mediumTf,
                String.format(Locale.US, Translator.get(Keys.AiSyncModelsApply), selectedIds.size()),
                p.accentBlue, Color.WHITE);
        applyBtn.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams aLp = UiSheetComponents.matchWrap();
        aLp.bottomMargin = dp(activity, 10);
        page.addView(applyBtn, aLp);

        EditText searchEt = createInlineInput(activity, p, Translator.get(Keys.AiSearchModelsHint));
        searchEt.setSingleLine(true);
        LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
        sLp.bottomMargin = dp(activity, 10);
        page.addView(searchEt, sLp);

        LinearLayout listCard = UiSheetComponents.createCard(activity, p);
        page.addView(listCard, UiSheetComponents.matchWrap());

        Runnable updateApplyLabel = () -> applyBtn.setText(
                String.format(Locale.US, Translator.get(Keys.AiSyncModelsApply), selectedIds.size()));

        Runnable renderList = () -> {
            String q = searchEt.getText() != null
                    ? searchEt.getText().toString().trim().toLowerCase(Locale.US) : "";
            listCard.removeAllViews();
            int shown = 0;
            for (AiModelEntry entry : discovered) {
                if (!q.isEmpty()
                        && !entry.id.toLowerCase(Locale.US).contains(q)
                        && !entry.displayName.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                if (shown > 0) listCard.addView(CreditsSheet.createDivider(activity, p));
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(activity, 16), dp(activity, 11), dp(activity, 16), dp(activity, 11));
                row.setBackground(UiDesign.createRowRipple(p.ripple));

                boolean checked = selectedIds.contains(entry.id);
                TextView t = new TextView(activity);
                t.setText((checked ? "\u2713  " : "    ") + entry.getEffectiveName());
                t.setTextColor(checked ? p.accentBlue : p.textPrimary);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                t.setTypeface(checked ? mediumTf : Typeface.DEFAULT);
                t.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                row.addView(t, UiSheetComponents.matchWrap());

                if (!entry.displayName.isEmpty() && !entry.displayName.equals(entry.id)) {
                    TextView sub = new TextView(activity);
                    sub.setText("    " + entry.id);
                    sub.setTextColor(p.textSecondary);
                    sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    row.addView(sub, UiSheetComponents.matchWrap());
                }
                if (entry.capabilities != null && !entry.capabilities.isEmpty()) {
                    WrapChipGroup caps = new WrapChipGroup(activity, 5f, 4f, rtl);
                    for (String cap : entry.capabilities) {
                        caps.addView(AiModelPickerPage.buildCapabilityBadge(activity, p, cap));
                    }
                    LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
                    cLp.topMargin = dp(activity, 4);
                    row.addView(caps, cLp);
                }

                row.setOnClickListener(v -> {
                    boolean nowSel;
                    if (selectedIds.contains(entry.id)) {
                        selectedIds.remove(entry.id);
                        nowSel = false;
                    } else {
                        selectedIds.add(entry.id);
                        nowSel = true;
                    }
                    t.setText((nowSel ? "\u2713  " : "    ") + entry.getEffectiveName());
                    t.setTextColor(nowSel ? p.accentBlue : p.textPrimary);
                    t.setTypeface(nowSel ? mediumTf : Typeface.DEFAULT);
                    updateApplyLabel.run();
                });
                listCard.addView(row, UiSheetComponents.matchWrap());
                shown++;
                if (shown >= 120) break;
            }
        };
        renderList.run();

        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { renderList.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        applyBtn.setOnClickListener(v -> {
            // Preserve existing user overrides for kept models; add newly selected discovered entries
            List<AiModelEntry> merged = new ArrayList<>();
            for (String id : selectedIds) {
                AiModelEntry existing = draft.findModel(id);
                if (existing != null) {
                    AiModelEntry copy = existing.copy();
                    // Merge any newly discovered API capabilities without clobbering user tags
                    AiModelEntry disc = discoveredById.get(id);
                    if (disc != null && disc.capabilities != null) {
                        for (String cap : disc.capabilities) {
                            copy.setCapability(cap, true);
                        }
                    }
                    merged.add(copy);
                } else {
                    AiModelEntry disc = discoveredById.get(id);
                    merged.add(disc != null ? disc.copy() : AiModelEntry.create(id));
                }
            }
            draft.models = merged;
            draft.normalize();
            sheet.popPage();
            if (onApplied != null) onApplied.run();
        });
    }

    private static void openModelDetailPage(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiModelEntry draft,
            java.util.function.Consumer<AiModelEntry> onSave,
            Runnable onRemove) {
        LinearLayout page = sheet.pushPage(Translator.get(Keys.AiEditModel), null);
        if (page == null) return;

        int padH = dp(activity, 16);
        int errColor = p.light ? ERROR_COLOR_LIGHT : ERROR_COLOR_DARK;

        LinearLayout card = UiSheetComponents.createCard(activity, p);

        TextView idBadge = new TextView(activity);
        idBadge.setText(draft.id);
        idBadge.setTextColor(p.accentBlue);
        idBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        idBadge.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams idLp = UiSheetComponents.matchWrap();
        idLp.setMargins(padH, dp(activity, 14), padH, 0);
        card.addView(idBadge, idLp);

        EditText displayEt = addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiModelDisplayName), draft.displayName, draft.id,
                InputType.TYPE_CLASS_TEXT, padH, dp(activity, 10));

        // Explicit Capability Tags
        addFieldLabel(activity, p, mediumTf, rtl, card, Translator.get(Keys.AiModelCapabilities), padH, dp(activity, 12));
        LinearLayout capWrap = new LinearLayout(activity);
        capWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cwLp = UiSheetComponents.matchWrap();
        cwLp.setMargins(padH, dp(activity, 4), padH, dp(activity, 6));
        card.addView(capWrap, cwLp);

        Runnable[] rebuildCapsRef = new Runnable[1];
        rebuildCapsRef[0] = () -> {
            capWrap.removeAllViews();
            WrapChipGroup grp = new WrapChipGroup(activity, 6f, 6f, rtl);
            for (String cap : AiModelEntry.ALL_CAPABILITIES) {
                boolean active = draft.hasCapability(cap);
                TextView ch = buildSelectChip(activity, p, mediumTf, AiModelPickerPage.formatCapabilityLabel(cap), active);
                ch.setOnClickListener(v -> {
                    draft.setCapability(cap, !draft.hasCapability(cap));
                    rebuildCapsRef[0].run();
                });
                grp.addView(ch);
            }
            capWrap.addView(grp, UiSheetComponents.matchWrap());
        };
        rebuildCapsRef[0].run();

        // Reasoning Mode (per-model default; Auto omits from wire)
        addFieldLabel(activity, p, mediumTf, rtl, card, Translator.get(Keys.AiReasoningLabel), padH, dp(activity, 10));
        final String[] reasonRef = new String[]{draft.reasoningMode};
        LinearLayout reasonWrap = buildReasoningChipGroup(activity, p, mediumTf, rtl, reasonRef);
        LinearLayout.LayoutParams rwLp = UiSheetComponents.matchWrap();
        rwLp.setMargins(padH, dp(activity, 4), padH, dp(activity, 6));
        card.addView(reasonWrap, rwLp);

        // Temperature & Max Tokens overrides (blank = Auto / SDK default)
        EditText[] numEts = addTempAndMaxTokensRow(
                activity, p, mediumTf, rtl, card, draft.temperature, draft.maxTokens, padH);
        EditText tempEt = numEts[0];
        EditText maxEt = numEts[1];

        LinearLayout btnBar = new LinearLayout(activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);
        LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
        bLp.setMargins(padH, dp(activity, 4), padH, dp(activity, 16));

        TextView rmBtn = buildPillButton(activity, p, mediumTf,
                Translator.get(Keys.AiDeleteAction),
                p.light ? 0x1AD93025 : 0x2EFF6B6B, errColor);
        rmBtn.setOnClickListener(v -> {
            sheet.popPage();
            if (onRemove != null) onRemove.run();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.rightMargin = dp(activity, 8);
        btnBar.addView(rmBtn, rlp);

        TextView saveBtn = buildPillButton(activity, p, mediumTf,
                Translator.get(Keys.AiSaveProfile), p.accentBlue, Color.WHITE);
        saveBtn.setOnClickListener(v -> {
            draft.displayName = displayEt.getText() != null ? displayEt.getText().toString().trim() : "";
            draft.reasoningMode = reasonRef[0];
            draft.temperature = parseOptionalFloat(tempEt);
            draft.maxTokens = parseOptionalInt(maxEt);
            draft.normalize();
            sheet.popPage();
            if (onSave != null) onSave.accept(draft);
        });
        btnBar.addView(saveBtn);
        card.addView(btnBar, bLp);

        page.addView(card, UiSheetComponents.matchWrap());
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
            Runnable onChanged) {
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
                                onChanged.run();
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
                            onChanged.run();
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
        pill.setTextColor(p.accentBlue);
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
    // TAB 2: QUICK ACTIONS (STRUCTURED BY CONTEXT: CUSTOM / MESSAGES / PHOTOS)
    // =========================================================================

    private static void rebuildActionsTab(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout page,
            Handler main,
            AtomicBoolean dismissed,
            BiConsumer<String, Boolean> showToast,
            Runnable onChanged) {
        page.removeAllViews();
        int padH = dp(activity, 16);

        // Concise top usage hint explaining where these actions appear inside Telegram
        TextView introTv = new TextView(activity);
        introTv.setText(Translator.get(Keys.AiActionsIntroHint));
        introTv.setTextColor(p.textSecondary);
        introTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        introTv.setLineSpacing(dp(activity, 2f), 1f);
        introTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        introTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams introLp = UiSheetComponents.matchWrap();
        introLp.setMargins(dp(activity, 4), dp(activity, 2), dp(activity, 4), dp(activity, 10));
        page.addView(introTv, introLp);

        List<AiAction> all = AiActionRegistry.getAllActions();
        List<AiAction> customList = new ArrayList<>();
        List<AiAction> messageBuiltins = new ArrayList<>();
        List<AiAction> mediaBuiltins = new ArrayList<>();
        for (AiAction a : all) {
            if (!a.builtin) {
                customList.add(a);
            } else if (AiAction.SCOPE_MEDIA.equals(a.scope)) {
                mediaBuiltins.add(a);
            } else {
                messageBuiltins.add(a);
            }
        }

        // Card 1: User Custom Actions + Create / AI Generate / Export / Import
        LinearLayout customCard = UiSheetComponents.createCard(activity, p);
        String customHeader = customList.isEmpty()
                ? Translator.get(Keys.AiActionsCustomSection)
                : (Translator.get(Keys.AiActionsCustomSection) + " (" + customList.size() + ")");
        customCard.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, customHeader,
                Color.rgb(124, 77, 255), UiDesign.ICON_SPARKLES));

        // Primary creation row (+ New Action | AI Generate)
        LinearLayout primaryRow = new LinearLayout(activity);
        primaryRow.setOrientation(LinearLayout.HORIZONTAL);
        primaryRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        TextView newBtn = buildPillButton(activity, p, mediumTf,
                "+ " + Translator.get(Keys.AiAddAction), p.accentBlue, Color.WHITE);
        newBtn.setGravity(Gravity.CENTER);
        newBtn.setOnClickListener(v -> openActionEditor(
                activity, sheet, p, mediumTf, rtl,
                new AiAction(AiActionRegistry.generateCustomId(), "", "",
                        "", "{{text}}", AiAction.SCOPE_MESSAGE, AiTaskSlot.DEFAULT_CHAT, false, true, false),
                true, showToast, onChanged));

        TextView genBtn = buildPillButton(activity, p, mediumTf,
                Translator.get(Keys.AiGenerateAction), p.accentSoft, p.accentBlue);
        genBtn.setGravity(Gravity.CENTER);
        genBtn.setOnClickListener(v -> openMetaGeneratorPage(
                activity, sheet, p, mediumTf, rtl, main, dismissed, showToast, onChanged));

        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.rightMargin = dp(activity, 8);
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            primaryRow.addView(genBtn, b1Lp);
            primaryRow.addView(newBtn, b2Lp);
        } else {
            primaryRow.addView(newBtn, b1Lp);
            primaryRow.addView(genBtn, b2Lp);
        }
        LinearLayout.LayoutParams prLp = UiSheetComponents.matchWrap();
        prLp.setMargins(padH, dp(activity, 2), padH, dp(activity, 10));
        customCard.addView(primaryRow, prLp);

        if (customList.isEmpty()) {
            TextView emptyTv = new TextView(activity);
            emptyTv.setText(Translator.get(Keys.AiActionsCustomEmpty));
            emptyTv.setTextColor(p.textMuted);
            emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            emptyTv.setLineSpacing(dp(activity, 2f), 1f);
            emptyTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            emptyTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams elp = UiSheetComponents.matchWrap();
            elp.setMargins(padH, 0, padH, dp(activity, 10));
            customCard.addView(emptyTv, elp);
        } else {
            for (AiAction action : customList) {
                customCard.addView(CreditsSheet.createDivider(activity, p));
                customCard.addView(buildActionItemRow(
                        activity, p, mediumTf, rtl, action, true,
                        () -> openActionEditor(
                                activity, sheet, p, mediumTf, rtl, action.copy(), false, showToast, onChanged)));
            }
        }

        // Secondary JSON import/export utility row
        customCard.addView(CreditsSheet.createDivider(activity, p));
        LinearLayout utilRow = new LinearLayout(activity);
        utilRow.setOrientation(LinearLayout.HORIZONTAL);
        utilRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        int secBg = p.light ? 0xFFF1F5F9 : 0xFF1A2230;
        TextView expBtn = buildPillButton(activity, p, mediumTf,
                Translator.get(Keys.AiExportActions), secBg, p.textSecondary);
        expBtn.setGravity(Gravity.CENTER);
        expBtn.setOnClickListener(v -> {
            try {
                String json = AiActionRegistry.exportCustomActionsJson();
                ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("TeleVip Next AI Actions", json));
                    showToast.accept(Translator.get(Keys.AiActionsExported), false);
                }
            } catch (Throwable t) {
                showToast.accept(String.valueOf(t.getMessage()), true);
            }
        });

        TextView impBtn = buildPillButton(activity, p, mediumTf,
                Translator.get(Keys.AiImportActions), secBg, p.textSecondary);
        impBtn.setGravity(Gravity.CENTER);
        impBtn.setOnClickListener(v -> {
            try {
                ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                CharSequence clip = (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                        && cm.getPrimaryClip().getItemCount() > 0)
                        ? cm.getPrimaryClip().getItemAt(0).coerceToText(activity) : null;
                int count = AiActionRegistry.importCustomActionsJson(clip != null ? clip.toString() : "");
                if (count > 0) {
                    showToast.accept(String.format(Locale.US, Translator.get(Keys.AiActionsImported), count), false);
                    onChanged.run();
                } else {
                    showToast.accept(Translator.get(Keys.AiActionsImportInvalid), true);
                }
            } catch (Throwable t) {
                showToast.accept(Translator.get(Keys.AiActionsImportInvalid), true);
            }
        });

        LinearLayout.LayoutParams u1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        u1Lp.rightMargin = dp(activity, 8);
        LinearLayout.LayoutParams u2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        utilRow.addView(expBtn, u1Lp);
        utilRow.addView(impBtn, u2Lp);
        LinearLayout.LayoutParams urLp = UiSheetComponents.matchWrap();
        urLp.setMargins(padH, dp(activity, 10), padH, dp(activity, 12));
        customCard.addView(utilRow, urLp);

        LinearLayout.LayoutParams c1Lp = UiSheetComponents.matchWrap();
        c1Lp.bottomMargin = dp(activity, 10);
        page.addView(customCard, c1Lp);

        // Card 2: Built-in Message Actions
        LinearLayout msgCard = buildBuiltinActionGroupCard(
                activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.AiActionsMessageSection),
                Translator.get(Keys.AiActionsMessageSectionHint),
                Color.rgb(59, 130, 246), UiDesign.ICON_MESSAGES,
                messageBuiltins, showToast, onChanged);
        LinearLayout.LayoutParams c2Lp = UiSheetComponents.matchWrap();
        c2Lp.bottomMargin = dp(activity, 10);
        page.addView(msgCard, c2Lp);

        // Card 3: Built-in Photo & Vision Actions
        LinearLayout mediaCard = buildBuiltinActionGroupCard(
                activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.AiActionsMediaSection),
                Translator.get(Keys.AiActionsMediaSectionHint),
                Color.rgb(16, 185, 129), UiDesign.ICON_MEDIA,
                mediaBuiltins, showToast, onChanged);
        page.addView(mediaCard, UiSheetComponents.matchWrap());
    }

    private static LinearLayout buildBuiltinActionGroupCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String sectionTitle,
            String sectionHint,
            int iconBgColor,
            int iconType,
            List<AiAction> actions,
            BiConsumer<String, Boolean> showToast,
            Runnable onChanged) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, sectionTitle, iconBgColor, iconType));

        if (!TextUtils.isEmpty(sectionHint)) {
            TextView hintTv = new TextView(activity);
            hintTv.setText(sectionHint);
            hintTv.setTextColor(p.textMuted);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hlp = UiSheetComponents.matchWrap();
            hlp.setMargins(dp(activity, 16), 0, dp(activity, 16), dp(activity, 8));
            card.addView(hintTv, hlp);
        }

        for (AiAction action : actions) {
            card.addView(CreditsSheet.createDivider(activity, p));
            card.addView(buildActionItemRow(
                    activity, p, mediumTf, rtl, action, false,
                    () -> openBuiltinActionDetail(
                            activity, sheet, p, mediumTf, rtl, action, showToast, onChanged)));
        }
        return card;
    }

    private static View buildActionItemRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiAction action,
            boolean showScopeBadge,
            Runnable onTapRow) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 16), dp(activity, 11), dp(activity, 14), dp(activity, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setText(AiActionRegistry.getDisplayTitle(action));
        titleTv.setTextColor(action.enabled ? p.textPrimary : p.textMuted);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        col.addView(titleTv, UiSheetComponents.matchWrap());

        String desc = AiActionRegistry.getDisplayDescription(action);
        if (!TextUtils.isEmpty(desc)) {
            TextView subTv = new TextView(activity);
            subTv.setText(desc);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            subTv.setLineSpacing(dp(activity, 1.5f), 1f);
            subTv.setMaxLines(2);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams slp = UiSheetComponents.matchWrap();
            slp.topMargin = dp(activity, 2);
            col.addView(subTv, slp);
        }

        if (showScopeBadge) {
            TextView badge = new TextView(activity);
            badge.setText(localizeActionScope(action.scope));
            badge.setTextColor(p.accentBlue);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            badge.setTypeface(mediumTf);
            badge.setPadding(dp(activity, 8), dp(activity, 2), dp(activity, 8), dp(activity, 2));
            GradientDrawable bBg = new GradientDrawable();
            bBg.setColor(p.accentSoft);
            bBg.setCornerRadius(dp(activity, 8));
            badge.setBackground(bBg);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = dp(activity, 5);
            blp.gravity = rtl ? Gravity.RIGHT : Gravity.LEFT;
            col.addView(badge, blp);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, action.enabled, p);
        sw.setOnClickListener(v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            titleTv.setTextColor(next ? p.textPrimary : p.textMuted);
            AiActionRegistry.setActionEnabled(action.id, next);
        });

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(activity, 46), dp(activity, 28));
        if (rtl) {
            swLp.rightMargin = dp(activity, 10);
            row.addView(sw, swLp);
            row.addView(col, colLp);
        } else {
            swLp.leftMargin = dp(activity, 10);
            row.addView(col, colLp);
            row.addView(sw, swLp);
        }
        row.setOnClickListener(v -> onTapRow.run());
        return row;
    }

    private static void openBuiltinActionDetail(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiAction action,
            BiConsumer<String, Boolean> showToast,
            Runnable onChanged) {
        String displayTitle = AiActionRegistry.getDisplayTitle(action);
        String displayDesc = AiActionRegistry.getDisplayDescription(action);
        LinearLayout sub = sheet.pushPage(displayTitle, null);
        if (sub == null) return;

        int padH = dp(activity, 16);
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.setPadding(padH, dp(activity, 14), padH, dp(activity, 16));

        // Meta chips: Built-in · Scope · Model Role
        WrapChipGroup metaChips = new WrapChipGroup(activity, 6f, 6f, rtl);
        metaChips.addView(buildReadOnlyBadge(activity, p, mediumTf, Translator.get(Keys.AiBuiltinActionBadge), false));
        metaChips.addView(buildReadOnlyBadge(activity, p, mediumTf, localizeActionScope(action.scope), true));
        metaChips.addView(buildReadOnlyBadge(activity, p, mediumTf, localizeTaskSlot(action.resolveTaskSlot()), false));
        card.addView(metaChips, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(displayDesc)) {
            TextView descTv = new TextView(activity);
            descTv.setText(displayDesc);
            descTv.setTextColor(p.textPrimary);
            descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            descTv.setLineSpacing(dp(activity, 2f), 1f);
            descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams dlp = UiSheetComponents.matchWrap();
            dlp.topMargin = dp(activity, 10);
            card.addView(descTv, dlp);
        }

        // System prompt preview box
        addReadOnlyPromptBlock(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionSystemPromptLabel), action.systemPrompt);

        // User prompt template preview box
        addReadOnlyPromptBlock(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionTemplateLabel), action.userPromptTemplate);

        // Duplicate & Customize CTA
        TextView dupBtn = buildPillButton(activity, p, mediumTf,
                Translator.get(Keys.AiDuplicateAction), p.accentBlue, Color.WHITE);
        dupBtn.setGravity(Gravity.CENTER);
        dupBtn.setOnClickListener(v -> {
            AiAction copy = action.copy();
            copy.id = AiActionRegistry.generateCustomId();
            copy.builtin = false;
            copy.title = displayTitle;
            copy.description = displayDesc;
            sheet.popPageThen(() ->
                    openActionEditor(activity, sheet, p, mediumTf, rtl, copy, true, showToast, onChanged));
        });
        LinearLayout.LayoutParams blp = UiSheetComponents.matchWrap();
        blp.topMargin = dp(activity, 14);
        card.addView(dupBtn, blp);

        sub.addView(card, UiSheetComponents.matchWrap());
    }

    private static TextView buildReadOnlyBadge(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, String label, boolean accent) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(accent ? p.accentBlue : p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTypeface(mediumTf);
        tv.setPadding(dp(ctx, 10), dp(ctx, 4), dp(ctx, 10), dp(ctx, 4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(accent ? p.accentSoft : (p.light ? 0xFFF1F5F9 : 0xFF1A2230));
        bg.setCornerRadius(dp(ctx, 10));
        tv.setBackground(bg);
        return tv;
    }

    private static void addReadOnlyPromptBlock(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            LinearLayout parent, String label, String body) {
        TextView lbl = new TextView(ctx);
        lbl.setText(label);
        lbl.setTextColor(p.textSecondary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        lbl.setTypeface(mediumTf);
        lbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams llp = UiSheetComponents.matchWrap();
        llp.topMargin = dp(ctx, 12);
        parent.addView(lbl, llp);

        TextView box = new TextView(ctx);
        box.setText(body != null ? body : "");
        box.setTextColor(p.textPrimary);
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        box.setTypeface(Typeface.MONOSPACE);
        box.setLineSpacing(dp(ctx, 2f), 1f);
        box.setTextIsSelectable(true);
        box.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.light ? 0xFFF1F5F9 : 0xFF1A2230);
        bg.setCornerRadius(dp(ctx, 10));
        bg.setStroke(Math.max(1, dp(ctx, 0.75f)), p.divider);
        box.setBackground(bg);
        LinearLayout.LayoutParams blp = UiSheetComponents.matchWrap();
        blp.topMargin = dp(ctx, 4);
        parent.addView(box, blp);
    }

    private static String localizeActionScope(String scope) {
        if (AiAction.SCOPE_MEDIA.equals(scope)) return Translator.get(Keys.AiScopeMedia);
        if (AiAction.SCOPE_ALL.equals(scope)) return Translator.get(Keys.AiScopeAll);
        return Translator.get(Keys.AiScopeMessage);
    }

    private static String localizeTaskSlot(AiTaskSlot slot) {
        if (slot == AiTaskSlot.FAST_TRANSLATE) return Translator.get(Keys.AiSlotTranslate);
        if (slot == AiTaskSlot.DEEP_SUMMARY) return Translator.get(Keys.AiSlotSummary);
        if (slot == AiTaskSlot.VISION_OCR) return Translator.get(Keys.AiSlotVision);
        if (slot == AiTaskSlot.AUDIO_STT) return Translator.get(Keys.AiSlotAudio);
        return Translator.get(Keys.AiSlotDefault);
    }

    private static void openActionEditor(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AiAction draft,
            boolean isNew,
            BiConsumer<String, Boolean> showToast,
            Runnable onChanged) {
        LinearLayout sub = sheet.pushPage(
                Translator.get(isNew ? Keys.AiAddAction : Keys.AiEditAction), null);
        if (sub == null) return;

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        int padH = dp(activity, 16);

        EditText titleEt = addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionTitleLabel), draft.title, "e.g. Simplify Technical Jargon",
                InputType.TYPE_CLASS_TEXT, padH, dp(activity, 14));

        EditText descEt = addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionDescLabel), draft.description, "Short subtitle",
                InputType.TYPE_CLASS_TEXT, padH, dp(activity, 10));

        addFieldLabel(activity, p, mediumTf, rtl, card, Translator.get(Keys.AiActionScopeLabel), padH, dp(activity, 12));
        final String[] selectedScope = {
                (AiAction.SCOPE_MEDIA.equals(draft.scope) || AiAction.SCOPE_ALL.equals(draft.scope))
                        ? draft.scope : AiAction.SCOPE_MESSAGE
        };
        WrapChipGroup scopeGroup = new WrapChipGroup(activity, 6f, 6f, rtl);
        String[] scopes = new String[]{
                AiAction.SCOPE_MESSAGE, AiAction.SCOPE_MEDIA, AiAction.SCOPE_ALL
        };
        List<TextView> scopeChips = new ArrayList<>();
        for (String sc : scopes) {
            TextView ch = buildSelectChip(activity, p, mediumTf, localizeActionScope(sc), sc.equals(selectedScope[0]));
            scopeChips.add(ch);
            ch.setOnClickListener(v -> {
                selectedScope[0] = sc;
                for (int k = 0; k < scopes.length; k++) {
                    boolean sel = scopes[k].equals(sc);
                    TextView target = scopeChips.get(k);
                    target.setTypeface(sel ? mediumTf : Typeface.DEFAULT);
                    target.setTextColor(sel ? Color.WHITE : p.textPrimary);
                    GradientDrawable g = new GradientDrawable();
                    g.setColor(sel ? p.accentBlue : p.accentSoft);
                    g.setCornerRadius(dp(activity, 14));
                    target.setBackground(g);
                }
            });
            scopeGroup.addView(ch);
        }
        LinearLayout.LayoutParams sgLp = UiSheetComponents.matchWrap();
        sgLp.setMargins(padH, 0, padH, 0);
        card.addView(scopeGroup, sgLp);

        EditText sysEt = addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionSystemPromptLabel), draft.systemPrompt,
                "System role & rules",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, dp(activity, 12));
        sysEt.setMinLines(3);
        sysEt.setMaxLines(6);
        sysEt.setGravity(Gravity.TOP | Gravity.START);

        EditText tplEt = addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiActionTemplateLabel), draft.userPromptTemplate,
                "{{text}}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, dp(activity, 12));
        tplEt.setMinLines(2);
        tplEt.setMaxLines(5);
        tplEt.setGravity(Gravity.TOP | Gravity.START);

        WrapChipGroup tagGroup = new WrapChipGroup(activity, 6f, 6f, rtl);
        for (String tag : AiActionRegistry.SUPPORTED_TAGS) {
            TextView ch = buildSelectChip(activity, p, mediumTf, tag, false);
            ch.setOnClickListener(v -> {
                int pos = Math.max(0, tplEt.getSelectionStart());
                if (tplEt.getText() != null) {
                    tplEt.getText().insert(pos, tag);
                }
            });
            tagGroup.addView(ch);
        }
        LinearLayout.LayoutParams tgLp = UiSheetComponents.matchWrap();
        tgLp.setMargins(padH, dp(activity, 8), padH, dp(activity, 14));
        card.addView(tagGroup, tgLp);

        LinearLayout btnBar = new LinearLayout(activity);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);

        if (!isNew && !draft.builtin) {
            TextView delBtn = buildPillButton(activity, p, mediumTf,
                    Translator.get(Keys.AiDeleteAction),
                    p.light ? 0x1AD93025 : 0x2EFF6B6B,
                    p.light ? ERROR_COLOR_LIGHT : ERROR_COLOR_DARK);
            delBtn.setOnClickListener(v -> {
                AiActionRegistry.deleteCustomAction(draft.id);
                sheet.popPage();
                onChanged.run();
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.rightMargin = dp(activity, 8);
            btnBar.addView(delBtn, dlp);
        }

        TextView saveBtn = buildPillButton(activity, p, mediumTf,
                Translator.get(Keys.AiSaveAction), p.accentBlue, Color.WHITE);
        saveBtn.setOnClickListener(v -> {
            String t = titleEt.getText() != null ? titleEt.getText().toString().trim() : "";
            if (t.isEmpty()) {
                showToast.accept(Translator.get(Keys.AiActionTitleLabel), true);
                return;
            }
            draft.title = t;
            draft.description = descEt.getText() != null ? descEt.getText().toString().trim() : "";
            draft.scope = selectedScope[0];
            draft.systemPrompt = sysEt.getText() != null ? sysEt.getText().toString().trim() : "";
            draft.userPromptTemplate = tplEt.getText() != null ? tplEt.getText().toString().trim() : "{{text}}";
            AiActionRegistry.upsertCustomAction(draft);
            sheet.popPage();
            onChanged.run();
        });
        btnBar.addView(saveBtn);

        LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
        bLp.setMargins(padH, 0, padH, dp(activity, 16));
        card.addView(btnBar, bLp);

        sub.addView(card, UiSheetComponents.matchWrap());
    }

    private static void openMetaGeneratorPage(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            Handler main,
            AtomicBoolean dismissed,
            BiConsumer<String, Boolean> showToast,
            Runnable onChanged) {
        LinearLayout sub = sheet.pushPage(Translator.get(Keys.AiGenerateAction), null);
        if (sub == null) return;

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        int padH = dp(activity, 16);

        EditText ideaEt = addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiGenerateActionPrompt), "",
                Translator.get(Keys.AiGenerateActionHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, dp(activity, 14));
        ideaEt.setMinLines(3);
        ideaEt.setGravity(Gravity.TOP | Gravity.START);

        TextView runBtn = buildPillButton(activity, p, mediumTf,
                Translator.get(Keys.AiGenerateAction), p.accentBlue, Color.WHITE);
        runBtn.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rlp = UiSheetComponents.matchWrap();
        rlp.setMargins(padH, dp(activity, 12), padH, dp(activity, 16));
        runBtn.setOnClickListener(v -> {
            String idea = ideaEt.getText() != null ? ideaEt.getText().toString().trim() : "";
            if (idea.isEmpty()) return;
            runBtn.setEnabled(false);
            runBtn.setText(Translator.get(Keys.AiThinking));
            IO_EXECUTOR.execute(() -> {
                try {
                    AiResponse resp = AiHttpClient.execute(AiActionRegistry.buildMetaGeneratorRequest(idea));
                    AiAction generated = AiActionRegistry.parseGeneratedActionJson(resp != null ? resp.text : "");
                    main.post(() -> {
                        if (dismissed.get()) return;
                        runBtn.setEnabled(true);
                        runBtn.setText(Translator.get(Keys.AiGenerateAction));
                        if (generated != null) {
                            sheet.popPage();
                            main.postDelayed(() -> openActionEditor(
                                    activity, sheet, p, mediumTf, rtl, generated, true, showToast, onChanged), 240L);
                        } else {
                            showToast.accept(Translator.get(Keys.AiActionsImportInvalid), true);
                        }
                    });
                } catch (Throwable t) {
                    main.post(() -> {
                        if (dismissed.get()) return;
                        runBtn.setEnabled(true);
                        runBtn.setText(Translator.get(Keys.AiGenerateAction));
                        showToast.accept(t.getMessage() != null ? t.getMessage() : "Error", true);
                    });
                }
            });
        });
        card.addView(runBtn, rlp);
        sub.addView(card, UiSheetComponents.matchWrap());
    }

    // =========================================================================
    // TAB 3: TOOLS & MCP + TELEGRAM INTEGRATIONS + PRIVACY
    // =========================================================================

    private static void rebuildToolsTab(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout page,
            Handler main,
            AtomicBoolean dismissed,
            BiConsumer<String, Boolean> showToast,
            Runnable onChanged) {
        page.removeAllViews();
        int padH = dp(activity, 16);
        AiConfig.State state = AiConfig.getState();

        // Card 1: Modular Tools & MCP Connectors
        LinearLayout toolsCard = UiSheetComponents.createCard(activity, p);
        toolsCard.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiToolsMcpSection),
                Color.rgb(245, 158, 11), UiDesign.ICON_CONNECTIONS));

        if (state.toolConnectors.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText(Translator.get(Keys.AiNoToolConnectors));
            empty.setTextColor(p.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            empty.setLineSpacing(dp(activity, 2f), 1f);
            LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
            lp.setMargins(padH, dp(activity, 4), padH, dp(activity, 10));
            toolsCard.addView(empty, lp);
        } else {
            for (AiToolConnector tc : state.toolConnectors) {
                toolsCard.addView(CreditsSheet.createDivider(activity, p));
                toolsCard.addView(buildToolConnectorRow(
                        activity, p, mediumTf, rtl, tc,
                        () -> openToolConnectorEditor(
                                activity, sheet, p, mediumTf, rtl, tc.copy(), false,
                                main, dismissed, showToast, onChanged),
                        en -> {
                            AiConfig.State next = AiConfig.getMutableCopy();
                            AiToolConnector match = next.findToolConnectorById(tc.id);
                            if (match != null) {
                                match.enabled = en;
                                AiConfig.saveState(next);
                                onChanged.run();
                            }
                        }));
            }
        }

        UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, toolsCard,
                "+ " + Translator.get(Keys.AiAddToolConnector), p.accentBlue, true,
                () -> openToolConnectorEditor(
                        activity, sheet, p, mediumTf, rtl,
                        AiToolConnector.createBlank(AiConfig.generateToolConnectorId(), AiToolConnector.TYPE_MCP_HTTP),
                        true, main, dismissed, showToast, onChanged));

        LinearLayout.LayoutParams tcLp = UiSheetComponents.matchWrap();
        tcLp.bottomMargin = dp(activity, 10);
        page.addView(toolsCard, tcLp);

        // Card 2: Telegram Integrations
        LinearLayout intCard = UiSheetComponents.createCard(activity, p);
        intCard.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiIntegrationsSection),
                Color.rgb(99, 102, 241), UiDesign.ICON_SPARKLES));

        UiSheetComponents.addToggleRow(activity, p, null, rtl, intCard,
                Translator.get(Keys.AiReplaceNativeTelegram), Translator.get(Keys.AiReplaceNativeTelegramDesc),
                () -> AiConfig.getState().replaceNativeTelegramAi,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.replaceNativeTelegramAi = val;
                    AiConfig.saveState(st);
                },
                onChanged, true);

        UiSheetComponents.addToggleRow(activity, p, null, rtl, intCard,
                Translator.get(Keys.AiHijackNativeTranscribe), Translator.get(Keys.AiHijackNativeTranscribeDesc),
                () -> AiConfig.getState().hijackNativeTranscribe,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.hijackNativeTranscribe = val;
                    AiConfig.saveState(st);
                },
                onChanged, true);

        UiSheetComponents.addToggleRow(activity, p, null, rtl, intCard,
                Translator.get(Keys.AiSttCleanupPass), Translator.get(Keys.AiSttCleanupPassDesc),
                () -> AiConfig.getState().sttCleanupPass,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.sttCleanupPass = val;
                    AiConfig.saveState(st);
                },
                onChanged, true);

        UiSheetComponents.addToggleRow(activity, p, null, rtl, intCard,
                Translator.get(Keys.AiVoiceDictation), Translator.get(Keys.AiVoiceDictationDesc),
                () -> AiConfig.getState().enableVoiceDictation,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.enableVoiceDictation = val;
                    AiConfig.saveState(st);
                },
                onChanged, true);

        LinearLayout.LayoutParams icLp = UiSheetComponents.matchWrap();
        icLp.bottomMargin = dp(activity, 10);
        page.addView(intCard, icLp);

        // Card 3: Privacy & Guardrails (clean dedicated card)
        LinearLayout privCard = UiSheetComponents.createCard(activity, p);
        privCard.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.AiTabPrivacy),
                Color.rgb(52, 199, 89), UiDesign.ICON_VAULT));

        UiSheetComponents.addToggleRow(activity, p, null, rtl, privCard,
                Translator.get(Keys.AiPrivacySecretChats), Translator.get(Keys.AiPrivacySecretChatsDesc),
                () -> AiConfig.getState().blockSecretChats,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.blockSecretChats = val;
                    AiConfig.saveState(st);
                },
                onChanged, true);

        UiSheetComponents.addToggleRow(activity, p, null, rtl, privCard,
                Translator.get(Keys.AiPrivacyHiddenChats), Translator.get(Keys.AiPrivacyHiddenChatsDesc),
                () -> AiConfig.getState().blockHiddenChats,
                val -> {
                    AiConfig.State st = AiConfig.getMutableCopy();
                    st.blockHiddenChats = val;
                    AiConfig.saveState(st);
                },
                onChanged, true);

        privCard.addView(CreditsSheet.createDivider(activity, p));
        addFieldLabel(activity, p, mediumTf, rtl, privCard, Translator.get(Keys.AiMaxConcurrency), padH, dp(activity, 12));
        TextView cDesc = new TextView(activity);
        cDesc.setText(Translator.get(Keys.AiMaxConcurrencyDesc));
        cDesc.setTextColor(p.textSecondary);
        cDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        LinearLayout.LayoutParams cdLp = UiSheetComponents.matchWrap();
        cdLp.setMargins(padH, dp(activity, 2), padH, dp(activity, 8));
        privCard.addView(cDesc, cdLp);

        WrapChipGroup cGroup = new WrapChipGroup(activity, 8f, 8f, rtl);
        int curConc = AiConfig.getState().maxConcurrency;
        for (int n : new int[]{1, 2, 4, 6, 8}) {
            TextView chip = buildSelectChip(activity, p, mediumTf, String.valueOf(n), n == curConc);
            chip.setOnClickListener(v -> {
                AiConfig.State st = AiConfig.getMutableCopy();
                st.maxConcurrency = n;
                AiConfig.saveState(st);
                rebuildToolsTab(activity, sheet, p, mediumTf, rtl, page, main, dismissed, showToast, onChanged);
            });
            cGroup.addView(chip);
        }
        LinearLayout.LayoutParams cgLp = UiSheetComponents.matchWrap();
        cgLp.setMargins(padH, 0, padH, dp(activity, 14));
        privCard.addView(cGroup, cgLp);

        page.addView(privCard, UiSheetComponents.matchWrap());
    }

    private static View buildToolConnectorRow(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            AiToolConnector tc, Runnable onEdit, java.util.function.Consumer<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 16), dp(activity, 11), dp(activity, 14), dp(activity, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(activity);
        title.setText(tc.name);
        title.setTextColor(tc.enabled ? p.textPrimary : p.textMuted);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        title.setTypeface(mediumTf);
        col.addView(title, UiSheetComponents.matchWrap());

        String host = extractHost(tc.endpointUrl);
        String typeLabel = tc.isMcp()
                ? Translator.get(Keys.AiToolTypeMcp)
                : Translator.get(Keys.AiToolTypeRest);
        String countBit = !tc.discoveredTools.isEmpty()
                ? (" · " + String.format(Locale.US, Translator.get(Keys.AiToolDiscoveredCount), tc.discoveredTools.size()))
                : "";
        TextView sub = new TextView(activity);
        sub.setText(typeLabel + (host.isEmpty() ? "" : (" · " + host)) + countBit);
        sub.setTextColor(p.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        col.addView(sub, UiSheetComponents.matchWrap());

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, tc.enabled, p);
        sw.setOnClickListener(v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            onToggle.accept(next);
        });

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(activity, 46), dp(activity, 28));
        if (rtl) {
            swLp.rightMargin = dp(activity, 8);
            row.addView(sw, swLp);
            row.addView(col, tLp);
        } else {
            swLp.leftMargin = dp(activity, 8);
            row.addView(col, tLp);
            row.addView(sw, swLp);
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
            Runnable onChanged) {
        LinearLayout sub = sheet.pushPage(
                Translator.get(isNew ? Keys.AiAddToolConnector : Keys.AiEditToolConnector), null);
        if (sub == null) return;

        int padH = dp(activity, 16);
        int errColor = p.light ? ERROR_COLOR_LIGHT : ERROR_COLOR_DARK;

        LinearLayout card = UiSheetComponents.createCard(activity, p);

        EditText nameEt = addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiToolNameLabel), draft.name, "e.g. Tavily MCP / Brave Search",
                InputType.TYPE_CLASS_TEXT, padH, dp(activity, 14));

        // Connector Type selector
        addFieldLabel(activity, p, mediumTf, rtl, card, Translator.get(Keys.AiToolTypeLabel), padH, dp(activity, 10));
        final String[] typeRef = {draft.type};
        LinearLayout typeWrap = new LinearLayout(activity);
        typeWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams twLp = UiSheetComponents.matchWrap();
        twLp.setMargins(padH, dp(activity, 4), padH, dp(activity, 6));
        card.addView(typeWrap, twLp);
        Runnable[] rebuildType = new Runnable[1];
        rebuildType[0] = () -> {
            typeWrap.removeAllViews();
            WrapChipGroup grp = new WrapChipGroup(activity, 6f, 6f, rtl);
            String[][] opts = new String[][]{
                    {AiToolConnector.TYPE_MCP_HTTP, Translator.get(Keys.AiToolTypeMcp)},
                    {AiToolConnector.TYPE_REST_SEARCH, Translator.get(Keys.AiToolTypeRest)}
            };
            for (String[] o : opts) {
                TextView ch = buildSelectChip(activity, p, mediumTf, o[1], o[0].equals(typeRef[0]));
                ch.setOnClickListener(v -> {
                    typeRef[0] = o[0];
                    rebuildType[0].run();
                });
                grp.addView(ch);
            }
            typeWrap.addView(grp, UiSheetComponents.matchWrap());
        };
        rebuildType[0].run();

        EditText urlEt = addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiWebSearchEndpointLabel), draft.endpointUrl,
                "https://mcp.example.com/mcp",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, padH, dp(activity, 10));

        EditText keyEt = addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiWebSearchApiKeyLabel), draft.apiKey,
                "Optional Bearer API key",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, padH, dp(activity, 10));

        EditText headersEt = addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiExtraHeadersLabel), draft.extraHeadersJson,
                "{\"X-API-Key\":\"...\"}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, padH, dp(activity, 10));
        headersEt.setMinLines(1);
        headersEt.setMaxLines(2);

        EditText toolNameEt = addLabeledField(activity, p, mediumTf, rtl, card,
                Translator.get(Keys.AiWebSearchToolNameLabel), draft.defaultToolName,
                "web_search",
                InputType.TYPE_CLASS_TEXT, padH, dp(activity, 10));

        // Optional live MCP tools/list discovery button when Commit 6 hook is registered
        TextView discStatusTv = new TextView(activity);
        discStatusTv.setTextColor(p.textSecondary);
        discStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        if (!draft.discoveredTools.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (AiToolConnector.ToolSpec ts : draft.discoveredTools) names.add(ts.name);
            discStatusTv.setText("Tools: " + TextUtils.join(", ", names));
            discStatusTv.setVisibility(View.VISIBLE);
        } else {
            discStatusTv.setVisibility(View.GONE);
        }
        LinearLayout.LayoutParams dsLp = UiSheetComponents.matchWrap();
        dsLp.setMargins(padH, dp(activity, 8), padH, 0);
        card.addView(discStatusTv, dsLp);

        ToolDiscoveryHook discHook = toolDiscoveryHook;
        if (discHook != null) {
            TextView discBtn = buildPillButton(activity, p, mediumTf,
                    Translator.get(Keys.AiDiscoverTools), p.accentSoft, p.accentBlue);
            discBtn.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams dbLp = UiSheetComponents.matchWrap();
            dbLp.setMargins(padH, dp(activity, 10), padH, 0);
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
                IO_EXECUTOR.execute(() -> {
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
                                    ? "No tools returned"
                                    : ("Tools (" + names.size() + "): " + TextUtils.join(", ", names)));
                        });
                    } catch (Throwable t) {
                        main.post(() -> {
                            if (dismissed.get()) return;
                            discBtn.setEnabled(true);
                            discBtn.setText(Translator.get(Keys.AiDiscoverTools));
                            showToast.accept(t.getMessage() != null ? t.getMessage() : "Discovery failed", true);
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
            TextView delBtn = buildPillButton(activity, p, mediumTf,
                    Translator.get(Keys.AiDeleteToolConnector),
                    p.light ? 0x1AD93025 : 0x2EFF6B6B, errColor);
            delBtn.setOnClickListener(v -> {
                AiConfig.State st = AiConfig.getMutableCopy();
                st.toolConnectors.removeIf(item -> item.id.equals(draft.id));
                AiConfig.saveState(st);
                sheet.popPage();
                onChanged.run();
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.rightMargin = dp(activity, 8);
            btnBar.addView(delBtn, dlp);
        }

        TextView saveBtn = buildPillButton(activity, p, mediumTf,
                Translator.get(Keys.AiSaveWebSearch), p.accentBlue, Color.WHITE);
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
            onChanged.run();
        });
        btnBar.addView(saveBtn);

        LinearLayout.LayoutParams bLp = UiSheetComponents.matchWrap();
        bLp.setMargins(padH, dp(activity, 14), padH, dp(activity, 16));
        card.addView(btnBar, bLp);

        sub.addView(card, UiSheetComponents.matchWrap());
    }

    // =========================================================================
    // Shared form helpers
    // =========================================================================

    private static LinearLayout buildReasoningChipGroup(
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

    private static EditText[] addTempAndMaxTokensRow(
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
        halfLp1.rightMargin = dp(activity, 10);
        LinearLayout.LayoutParams halfLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        numRow.addView(tempCol, halfLp1);
        numRow.addView(maxCol, halfLp2);
        parent.addView(numRow, nrLp);
        return new EditText[]{tempEt, maxEt};
    }

    private static Float parseOptionalFloat(EditText et) {
        String s = et != null && et.getText() != null ? et.getText().toString().trim() : "";
        if (s.isEmpty()) return null;
        try { return Float.parseFloat(s); } catch (Throwable ignored) { return null; }
    }

    private static Integer parseOptionalInt(EditText et) {
        String s = et != null && et.getText() != null ? et.getText().toString().trim() : "";
        if (s.isEmpty()) return null;
        try { return Integer.parseInt(s); } catch (Throwable ignored) { return null; }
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

    private static EditText createInlineInput(Activity activity, UiDesign.Palette p, String hint) {
        EditText et = new EditText(activity);
        et.setHint(hint);
        et.setHintTextColor(p.textMuted);
        et.setTextColor(p.textPrimary);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        et.setPadding(dp(activity, 12), dp(activity, 9), dp(activity, 12), dp(activity, 9));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.light ? 0xFFF1F5F9 : 0xFF1A2230);
        bg.setCornerRadius(dp(activity, 10));
        bg.setStroke(Math.max(1, dp(activity, 1)), p.divider);
        et.setBackground(bg);
        return et;
    }

    private static void addFieldLabel(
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

    private static EditText addLabeledField(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            LinearLayout parent, String label, String initial, String hint,
            int inputType, int padH, int topMargin) {
        addFieldLabel(activity, p, mediumTf, rtl, parent, label, padH, topMargin);
        EditText et = createInlineInput(activity, p, hint);
        et.setText(initial != null ? initial : "");
        et.setInputType(inputType);
        LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
        lp.setMargins(padH, 0, padH, 0);
        parent.addView(et, lp);
        return et;
    }

    private static TextView buildSelectChip(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, String text, boolean selected) {
        TextView chip = new TextView(activity);
        chip.setText(text);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        chip.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        chip.setTextColor(selected ? Color.WHITE : p.textPrimary);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setPadding(dp(activity, 11), dp(activity, 6), dp(activity, 11), dp(activity, 6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(selected ? p.accentBlue : p.accentSoft);
        bg.setCornerRadius(dp(activity, 14));
        chip.setBackground(bg);
        UiDesign.attachPressScale(chip);
        return chip;
    }

    private static TextView buildPillButton(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, String text, int bgColor, int textColor) {
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 14), dp(activity, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(activity, 12));
        btn.setBackground(bg);
        UiDesign.attachPressScale(btn);
        return btn;
    }

    private static int dp(Context ctx, float dp) {
        return UiSheetComponents.dp(ctx, dp);
    }
}
