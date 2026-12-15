package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Reusable Grouped Searchable Model Picker sub-page pushed onto any {@link UiBottomSheet}.
 * Displays:
 * <ul>
 *     <li>Debounced search bar filtering by model ID, display name, provider name, or capability tag.</li>
 *     <li>Optional top clear/inherit row (e.g. {@code Inherit Default} or {@code None}).</li>
 *     <li>MRU <b>Recent</b> models section (when search is empty).</li>
 *     <li>Provider-grouped cards with subtle capability pills ({@code Vision}, {@code Reasoning},
 *         {@code Audio}, {@code Tools}) and checkmark selection state.</li>
 * </ul>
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

        // Debounced search bar pill with RTL alignment and clear button
        LinearLayout searchWrap = new LinearLayout(activity);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setMinimumHeight(AndroidHelpers.dp(activity, 44));
        searchWrap.setBackground(UiDesign.createInsetSurfaceDrawable(p, AndroidHelpers.dp(activity, 12)));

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
                AndroidHelpers.dp(activity, rtl ? 4 : 14), AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, rtl ? 14 : 4), AndroidHelpers.dp(activity, 10));

        ImageView clearBtn = new ImageView(activity);
        clearBtn.setImageDrawable(UiVectorIcons.closeIcon(p.textSecondary));
        clearBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int clearPad = AndroidHelpers.dp(activity, 11);
        clearBtn.setPadding(clearPad, clearPad, clearPad, clearPad);
        clearBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 20)));
        UiDesign.attachPressScale(clearBtn);
        clearBtn.setVisibility(View.GONE);

        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 40), AndroidHelpers.dp(activity, 40));
        if (rtl) {
            clrLp.leftMargin = AndroidHelpers.dp(activity, 2);
            searchWrap.addView(clearBtn, clrLp);
            searchWrap.addView(searchEt, etLp);
        } else {
            clrLp.rightMargin = AndroidHelpers.dp(activity, 2);
            searchWrap.addView(searchEt, etLp);
            searchWrap.addView(clearBtn, clrLp);
        }

        LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
        sLp.bottomMargin = AndroidHelpers.dp(activity, 10);
        page.addView(searchWrap, sLp);

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        page.addView(container, UiSheetComponents.matchWrap());

        Runnable render = () -> {
            container.removeAllViews();
            String q = searchEt.getText() != null
                    ? searchEt.getText().toString().trim().toLowerCase(Locale.US) : "";
            AiConfig.State state = AiConfig.getState();

            // 1. Optional clear / inherit option (when search is empty)
            if (q.isEmpty() && !TextUtils.isEmpty(clearOptionLabel)) {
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

            // 2. Recent MRU section (when search is empty)
            if (q.isEmpty()) {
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
                    AiModelRef ref = AiModelRef.of(prov.id, m.id);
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
                TextView empty = new TextView(activity);
                empty.setText((!q.isEmpty() && hasAnyAvailableModel)
                        ? Translator.get(Keys.AiNoMatchingModels)
                        : Translator.get(Keys.AiNoProviders));
                empty.setTextColor(p.textSecondary);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                empty.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 16));
                empty.setGravity(Gravity.CENTER);
                container.addView(empty, UiSheetComponents.matchWrap());
            }
        };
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

    public static TextView buildCapabilityBadge(Activity activity, UiDesign.Palette p, String cap) {
        TextView tv = new TextView(activity);
        tv.setText(formatCapabilityLabel(cap));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(AndroidHelpers.dp(activity, 7), AndroidHelpers.dp(activity, 2), AndroidHelpers.dp(activity, 7), AndroidHelpers.dp(activity, 2));
        int tint;
        if (AiModelEntry.CAP_VISION.equals(cap)) tint = p.light ? 0xFF0369A1 : 0xFF38BDF8;
        else if (AiModelEntry.CAP_REASONING.equals(cap)) tint = p.light ? 0xFF6D28D9 : 0xFFA78BFA;
        else if (AiModelEntry.CAP_AUDIO.equals(cap)) tint = p.light ? 0xFF047857 : 0xFF34D399;
        else tint = p.light ? 0xFFB45309 : 0xFFFBBF24;
        tv.setTextColor(tint);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidHelpers.dp(activity, 8));
        bg.setColor((tint & 0x00FFFFFF) | (p.light ? 0x1A000000 : 0x29000000));
        tv.setBackground(bg);
        return tv;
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
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 9));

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
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12));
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
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11));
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
