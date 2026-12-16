package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Reusable Grouped Searchable Model Picker sub-page pushed onto any {@link UiBottomSheet}.
 * Pins its debounced search bar and capability filter chips above the scrolling catalog so large
 * multi-provider model lists stay fast and ergonomic.
 */
public final class AiModelPickerPage {

    private static final long SEARCH_DEBOUNCE_MS = 120L;

    private AiModelPickerPage() {}

    public static void push(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            AiModelRef currentSelected,
            String clearOptionLabel,
            boolean readyOnly,
            Consumer<AiModelRef> onSelected) {
        push(activity, sheet, p, mediumTf, rtl, title, currentSelected, clearOptionLabel, readyOnly, false, onSelected);
    }

    public static void push(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            AiModelRef currentSelected,
            String clearOptionLabel,
            boolean readyOnly,
            boolean localOnly,
            Consumer<AiModelRef> onSelected) {
        final Runnable[] pendingRenderRef = new Runnable[1];

        LinearLayout page = sheet.pushPage(
                !TextUtils.isEmpty(title) ? title : Translator.get(Keys.AiPickModelTitle),
                () -> {
                    if (pendingRenderRef[0] != null) {
                        MainThread.removeCallbacks(pendingRenderRef[0]);
                    }
                });
        if (page == null) return;

        // Pinned header: search pill + capability filter bar
        LinearLayout pinnedTop = new LinearLayout(activity);
        pinnedTop.setOrientation(LinearLayout.VERTICAL);
        int padH = AndroidHelpers.dp(activity, 14);
        pinnedTop.setPadding(padH, 0, padH, AndroidHelpers.dp(activity, 8));

        LinearLayout searchWrap = new LinearLayout(activity);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        searchWrap.setBackground(UiDesign.createInsetSurfaceDrawable(p, AndroidHelpers.dp(activity, 12)));

        ImageView searchIv = new ImageView(activity);
        searchIv.setImageDrawable(UiVectorIcons.searchIcon(p.textMuted));
        searchIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int sIconSize = AndroidHelpers.dp(activity, 18);

        EditText searchEt = new EditText(activity);
        searchEt.setHint(Translator.get(Keys.AiSearchModelsHint));
        searchEt.setHintTextColor(p.textMuted);
        searchEt.setTextColor(p.textPrimary);
        searchEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        searchEt.setSingleLine(true);
        searchEt.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        searchEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        searchEt.setBackground(null);
        searchEt.setPadding(
                AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 8),
                AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 8));

        ImageView clearBtn = new ImageView(activity);
        clearBtn.setImageDrawable(UiVectorIcons.closeIcon(p.textSecondary));
        clearBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int clearPad = AndroidHelpers.dp(activity, 11);
        clearBtn.setPadding(clearPad, clearPad, clearPad, clearPad);
        clearBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 20)));
        UiDesign.attachPressScale(clearBtn);
        clearBtn.setVisibility(View.GONE);

        LinearLayout.LayoutParams sIvLp = new LinearLayout.LayoutParams(sIconSize, sIconSize);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(
                AndroidHelpers.dp(activity, 38), AndroidHelpers.dp(activity, 38));
        if (rtl) {
            sIvLp.rightMargin = AndroidHelpers.dp(activity, 12);
            clrLp.leftMargin = AndroidHelpers.dp(activity, 2);
            searchWrap.addView(clearBtn, clrLp);
            searchWrap.addView(searchEt, etLp);
            searchWrap.addView(searchIv, sIvLp);
        } else {
            sIvLp.leftMargin = AndroidHelpers.dp(activity, 12);
            clrLp.rightMargin = AndroidHelpers.dp(activity, 2);
            searchWrap.addView(searchIv, sIvLp);
            searchWrap.addView(searchEt, etLp);
            searchWrap.addView(clearBtn, clrLp);
        }
        pinnedTop.addView(searchWrap, UiSheetComponents.matchWrap());

        // Capability filter chip rail (All | Vision | Reasoning | Audio | Tools)
        final String[] activeCap = new String[]{""};
        final String[] capKeys = new String[]{
                "", AiModelEntry.CAP_VISION, AiModelEntry.CAP_REASONING,
                AiModelEntry.CAP_AUDIO, AiModelEntry.CAP_TOOLS
        };
        HorizontalScrollView capScroll = new HorizontalScrollView(activity);
        capScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout capRow = new LinearLayout(activity);
        capRow.setOrientation(LinearLayout.HORIZONTAL);
        capRow.setGravity(Gravity.CENTER_VERTICAL);
        List<TextView> filterChips = new ArrayList<>();
        Runnable[] renderRef = new Runnable[1];
        for (int i = 0; i < capKeys.length; i++) {
            final String capKey = capKeys[i];
            String label = capKey.isEmpty()
                    ? Translator.get(Keys.AiContextFilterAll)
                    : formatCapabilityLabel(capKey);
            TextView chip = AiSettingsSheet.buildSelectChip(activity, p, mediumTf, label, capKey.isEmpty());
            chip.setMinimumHeight(AndroidHelpers.dp(activity, 32));
            chip.setPadding(AndroidHelpers.dp(activity, 11), AndroidHelpers.dp(activity, 5),
                    AndroidHelpers.dp(activity, 11), AndroidHelpers.dp(activity, 5));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            filterChips.add(chip);
            chip.setOnClickListener(v -> {
                if (!capKey.equals(activeCap[0])) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    activeCap[0] = capKey;
                    for (int k = 0; k < capKeys.length; k++) {
                        AiSettingsSheet.styleSelectChip(activity, p, mediumTf, filterChips.get(k), capKeys[k].equals(capKey));
                    }
                    if (renderRef[0] != null) renderRef[0].run();
                }
            });
            LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) fLp.setMarginStart(AndroidHelpers.dp(activity, 6));
            capRow.addView(chip, fLp);
        }
        capScroll.addView(capRow);
        LinearLayout.LayoutParams csLp = UiSheetComponents.matchWrap();
        csLp.topMargin = AndroidHelpers.dp(activity, 8);
        pinnedTop.addView(capScroll, csLp);

        sheet.addTopPagePinnedHeader(pinnedTop, UiSheetComponents.matchWrap());

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        page.addView(container, UiSheetComponents.matchWrap());

        Runnable render = () -> {
            container.removeAllViews();
            String q = searchEt.getText() != null
                    ? searchEt.getText().toString().trim().toLowerCase(Locale.US) : "";
            String capFilter = activeCap[0];
            boolean unfiltered = q.isEmpty() && capFilter.isEmpty();
            AiConfig.State state = AiConfig.getState();

            // 1. Optional clear / inherit option (when unfiltered)
            if (unfiltered && !TextUtils.isEmpty(clearOptionLabel)) {
                boolean isClearSelected = currentSelected == null || currentSelected.isEmpty();
                LinearLayout clearCard = UiSheetComponents.createCard(activity, p);
                clearCard.addView(buildSimpleRow(
                        activity, p, mediumTf, rtl, clearOptionLabel, "", isClearSelected, () -> {
                            sheet.popPage();
                            if (onSelected != null) onSelected.accept(null);
                        }));
                LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
                cLp.bottomMargin = AndroidHelpers.dp(activity, 10);
                container.addView(clearCard, cLp);
            }

            // 2. Recent MRU section (when unfiltered)
            if (unfiltered) {
                List<AiResolvedModel> recents = state.listRecentReadyModels();
                if (localOnly && !recents.isEmpty()) {
                    List<AiResolvedModel> filteredRecents = new ArrayList<>();
                    for (AiResolvedModel rm : recents) {
                        if (rm != null && rm.isLocalEndpoint()) {
                            filteredRecents.add(rm);
                        }
                    }
                    recents = filteredRecents;
                }
                if (!recents.isEmpty()) {
                    LinearLayout recCard = UiSheetComponents.createCard(activity, p);
                    recCard.addView(buildGroupHeader(
                            activity, p, mediumTf, rtl, Translator.get(Keys.AiRecentModels), ""));
                    for (AiResolvedModel rm : recents) {
                        recCard.addView(UiSheetComponents.createDivider(activity, p));
                        boolean sel = rm.toRef().equals(currentSelected);
                        recCard.addView(buildModelRow(
                                activity, p, mediumTf, rtl, rm.model, rm.getProviderName(), sel, () -> {
                                    sheet.popPage();
                                    if (onSelected != null) onSelected.accept(rm.toRef());
                                }));
                    }
                    LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
                    rLp.bottomMargin = AndroidHelpers.dp(activity, 10);
                    container.addView(recCard, rLp);
                }
            }

            // 3. Provider-grouped cards
            int totalShown = 0;
            boolean hasAnyAvailableModel = false;
            for (AiProvider prov : state.providers) {
                if (prov == null || !prov.enabled) continue;
                if (readyOnly && !prov.isConnectionReady()) continue;
                if (localOnly && !prov.isLocalEndpoint()) continue;
                List<AiModelEntry> enabledModels = prov.getEnabledModels();
                if (enabledModels.isEmpty()) continue;
                hasAnyAvailableModel = true;

                List<AiModelEntry> matched = new ArrayList<>();
                for (AiModelEntry m : enabledModels) {
                    if (!capFilter.isEmpty() && !m.hasCapability(capFilter)) continue;
                    if (matchesQuery(prov, m, q)) {
                        matched.add(m);
                    }
                }
                if (matched.isEmpty()) continue;

                LinearLayout provCard = UiSheetComponents.createCard(activity, p);
                provCard.addView(buildGroupHeader(
                        activity, p, mediumTf, rtl,
                        prov.name, prov.resolveProtocol().displayName));
                for (AiModelEntry m : matched) {
                    provCard.addView(UiSheetComponents.createDivider(activity, p));
                    AiModelRef ref = new AiModelRef(prov.id, m.id);
                    boolean sel = ref.equals(currentSelected);
                    String sub = !m.displayName.isEmpty() && !m.displayName.equals(m.id) ? m.id : "";
                    provCard.addView(buildModelRow(
                            activity, p, mediumTf, rtl, m, sub, sel, () -> {
                                sheet.popPage();
                                if (onSelected != null) onSelected.accept(ref);
                            }));
                    totalShown++;
                }
                LinearLayout.LayoutParams pLp = UiSheetComponents.matchWrap();
                pLp.bottomMargin = AndroidHelpers.dp(activity, 10);
                container.addView(provCard, pLp);
            }

            if (totalShown == 0) {
                LinearLayout emptyCard = UiSheetComponents.createCard(activity, p);
                emptyCard.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 18),
                        AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 18));
                TextView empty = new TextView(activity);
                empty.setText((!unfiltered && hasAnyAvailableModel)
                        ? Translator.get(Keys.AiNoMatchingModels)
                        : Translator.get(Keys.AiNoProviders));
                empty.setTextColor(p.textSecondary);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                empty.setGravity(Gravity.CENTER);
                emptyCard.addView(empty, UiSheetComponents.matchWrap());

                if (!hasAnyAvailableModel) {
                    TextView addBtn = UiSheetComponents.createActionButton(
                            activity, p, mediumTf,
                            "+ " + Translator.get(Keys.AiAddProvider),
                            UiSheetComponents.BUTTON_PRIMARY);
                    addBtn.setOnClickListener(v -> AiSettingsSheet.show(activity, p, () -> {
                        if (renderRef[0] != null) renderRef[0].run();
                    }));
                    LinearLayout.LayoutParams btnLp = UiSheetComponents.matchWrap();
                    btnLp.topMargin = AndroidHelpers.dp(activity, 12);
                    emptyCard.addView(addBtn, btnLp);
                }
                container.addView(emptyCard, UiSheetComponents.matchWrap());
            }
        };
        renderRef[0] = render;
        pendingRenderRef[0] = render;

        render.run();
        clearBtn.setOnClickListener(v -> {
            searchEt.setText("");
            MainThread.removeCallbacks(render);
            render.run();
        });
        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                boolean hasText = s != null && s.length() > 0;
                clearBtn.setVisibility(hasText ? View.VISIBLE : View.GONE);
                MainThread.removeCallbacks(render);
                MainThread.postDelayed(render, SEARCH_DEBOUNCE_MS);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                MainThread.removeCallbacks(render);
            }
        });
    }

    public static String formatCapabilityLabel(String cap) {
        if (AiModelEntry.CAP_VISION.equals(cap)) return Translator.get(Keys.AiCapVision);
        if (AiModelEntry.CAP_REASONING.equals(cap)) return Translator.get(Keys.AiCapReasoning);
        if (AiModelEntry.CAP_AUDIO.equals(cap)) return Translator.get(Keys.AiCapAudio);
        if (AiModelEntry.CAP_TOOLS.equals(cap)) return Translator.get(Keys.AiCapTools);
        return cap != null ? cap : "";
    }

    public static View buildCapabilityBadge(Activity activity, UiDesign.Palette p, String cap) {
        int tint;
        if (AiModelEntry.CAP_VISION.equals(cap)) {
            tint = p.tokens.accentText;
        } else if (AiModelEntry.CAP_REASONING.equals(cap)) {
            tint = p.tokens.accentSecondary;
        } else if (AiModelEntry.CAP_AUDIO.equals(cap)) {
            tint = p.tokens.successGreen;
        } else {
            tint = p.tokens.warningOrange;
        }
        UiDesign.InlineBadge badge = UiDesign.createInlineBadge(
                activity, null, formatCapabilityLabel(cap), Translator.isRtl());
        badge.applyColors(
                ContrastGuard.withAlpha(tint, p.light ? 26 : 42),
                ContrastGuard.withAlpha(tint, p.light ? 56 : 74),
                tint);
        return badge.root;
    }

    private static boolean matchesQuery(AiProvider prov, AiModelEntry m, String q) {
        if (q.isEmpty()) return true;
        if (m.id.toLowerCase(Locale.US).contains(q)) return true;
        if (m.displayName.toLowerCase(Locale.US).contains(q)) return true;
        if (prov.name.toLowerCase(Locale.US).contains(q)) return true;
        if (m.capabilities != null) {
            for (String c : m.capabilities) {
                if (c != null && c.toLowerCase(Locale.US).contains(q)) return true;
            }
        }
        return false;
    }

    private static View buildGroupHeader(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            String title, String trailing) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11),
                AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 9));

        TextView t = new TextView(activity);
        t.setText(title);
        t.setTextColor(p.tokens.accentText);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        t.setTypeface(mediumTf);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!TextUtils.isEmpty(trailing)) {
            TextView r = new TextView(activity);
            r.setText(trailing);
            r.setTextColor(p.textMuted);
            r.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            r.setSingleLine(true);
            r.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (rtl) {
                rLp.rightMargin = AndroidHelpers.dp(activity, 8);
                row.addView(r, rLp);
                row.addView(t, tLp);
            } else {
                tLp.rightMargin = AndroidHelpers.dp(activity, 8);
                row.addView(t, tLp);
                row.addView(r, rLp);
            }
        } else {
            row.addView(t, tLp);
        }
        return row;
    }

    private static View buildSimpleRow(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            String title, String sub, boolean selected, Runnable onClick) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 48));
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView t = new TextView(activity);
        t.setText(selected ? ("\u2713  " + title) : title);
        t.setTextColor(selected ? p.tokens.accentText : p.textPrimary);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        t.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        t.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        row.addView(t, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(sub)) {
            TextView s = new TextView(activity);
            s.setText(sub);
            s.setTextColor(p.textSecondary);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            s.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            s.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            row.addView(s, UiSheetComponents.matchWrap());
        }
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private static View buildModelRow(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            AiModelEntry m, String subtitle, boolean selected, Runnable onClick) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 48));
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11),
                AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView t = new TextView(activity);
        String name = m.getEffectiveName();
        t.setText(selected ? ("\u2713  " + name) : name);
        t.setTextColor(selected ? p.tokens.accentText : p.textPrimary);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        t.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        t.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        row.addView(t, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(subtitle)) {
            TextView s = new TextView(activity);
            s.setText(subtitle);
            s.setTextColor(p.textSecondary);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            s.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            s.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams slp = UiSheetComponents.matchWrap();
            slp.topMargin = AndroidHelpers.dp(activity, 2);
            row.addView(s, slp);
        }

        if (m.capabilities != null && !m.capabilities.isEmpty()) {
            UiWrapFlowLayout caps = new UiWrapFlowLayout(activity, 5f, 4f, rtl);
            for (String cap : m.capabilities) {
                caps.addView(buildCapabilityBadge(activity, p, cap));
            }
            LinearLayout.LayoutParams clp = UiSheetComponents.matchWrap();
            clp.topMargin = AndroidHelpers.dp(activity, 5);
            row.addView(caps, clp);
        }

        row.setOnClickListener(v -> onClick.run());
        return row;
    }
}
