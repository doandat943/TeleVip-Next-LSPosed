package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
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
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Reusable Grouped Searchable Model Picker sub-page pushed onto any {@link UiBottomSheet}.
 * Displays:
 * <ul>
 *     <li>Instant search bar filtering by model ID, display name, provider name, or capability tag.</li>
 *     <li>Optional top clear/inherit row (e.g. {@code Inherit Default} or {@code None}).</li>
 *     <li>MRU <b>Recent</b> models section (when search is empty).</li>
 *     <li>Provider-grouped cards with subtle capability pills ({@code Vision}, {@code Reasoning},
 *         {@code Audio}, {@code Tools}) and checkmark selection state.</li>
 * </ul>
 */
public final class AiModelPickerPage {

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
        LinearLayout page = sheet.pushPage(
                !TextUtils.isEmpty(title) ? title : Translator.get(Keys.AiPickModelTitle), null);
        if (page == null) return;

        // Instant search bar
        EditText searchEt = new EditText(activity);
        searchEt.setHint(Translator.get(Keys.AiSearchModelsHint));
        searchEt.setHintTextColor(p.textMuted);
        searchEt.setTextColor(p.textPrimary);
        searchEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        searchEt.setSingleLine(true);
        searchEt.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10));
        GradientDrawable sBg = new GradientDrawable();
        sBg.setColor(p.light ? 0xFFF1F5F9 : 0xFF1A2230);
        sBg.setCornerRadius(dp(activity, 12));
        sBg.setStroke(Math.max(1, dp(activity, 1)), p.divider);
        searchEt.setBackground(sBg);
        LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
        sLp.bottomMargin = dp(activity, 10);
        page.addView(searchEt, sLp);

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
                cLp.bottomMargin = dp(activity, 10);
                container.addView(clearCard, cLp);
            }

            // 2. Recent MRU section (when search is empty)
            if (q.isEmpty()) {
                List<AiResolvedModel> recents = state.listRecentReadyModels();
                if (!recents.isEmpty()) {
                    LinearLayout recCard = UiSheetComponents.createCard(activity, p);
                    recCard.addView(buildGroupHeader(
                            activity, p, mediumTf, rtl, Translator.get(Keys.AiRecentModels), ""));
                    for (AiResolvedModel rm : recents) {
                        recCard.addView(CreditsSheet.createDivider(activity, p));
                        boolean sel = rm.toRef().equals(currentSelected);
                        recCard.addView(buildModelRow(
                                activity, p, mediumTf, rtl, rm.model, rm.getProviderName(), sel, () -> {
                                    sheet.popPage();
                                    if (onSelected != null) onSelected.accept(rm.toRef());
                                }));
                    }
                    LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
                    rLp.bottomMargin = dp(activity, 10);
                    container.addView(recCard, rLp);
                }
            }

            // 3. Provider-grouped cards
            int totalShown = 0;
            for (AiProvider prov : state.providers) {
                if (prov == null || !prov.enabled) continue;
                if (readyOnly && !prov.isConnectionReady()) continue;
                List<AiModelEntry> enabledModels = prov.getEnabledModels();
                if (enabledModels.isEmpty()) continue;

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
                    provCard.addView(CreditsSheet.createDivider(activity, p));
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
                pLp.bottomMargin = dp(activity, 10);
                container.addView(provCard, pLp);
            }

            if (totalShown == 0) {
                TextView empty = new TextView(activity);
                empty.setText(Translator.get(Keys.AiNoProviders));
                empty.setTextColor(p.textSecondary);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                empty.setPadding(dp(activity, 12), dp(activity, 16), dp(activity, 12), dp(activity, 16));
                empty.setGravity(Gravity.CENTER);
                container.addView(empty, UiSheetComponents.matchWrap());
            }
        };

        render.run();
        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { render.run(); }
            @Override public void afterTextChanged(Editable s) {}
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
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tv.setPadding(dp(activity, 7), dp(activity, 2), dp(activity, 7), dp(activity, 2));
        int tint;
        if (AiModelEntry.CAP_VISION.equals(cap)) tint = p.light ? 0xFF0369A1 : 0xFF38BDF8;
        else if (AiModelEntry.CAP_REASONING.equals(cap)) tint = p.light ? 0xFF6D28D9 : 0xFFA78BFA;
        else if (AiModelEntry.CAP_AUDIO.equals(cap)) tint = p.light ? 0xFF047857 : 0xFF34D399;
        else tint = p.light ? 0xFFB45309 : 0xFFFBBF24;
        tv.setTextColor(tint);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(activity, 8));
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
        row.setPadding(dp(activity, 16), dp(activity, 11), dp(activity, 16), dp(activity, 9));

        TextView t = new TextView(activity);
        t.setText(title);
        t.setTextColor(p.accentBlue);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        t.setTypeface(mediumTf);
        t.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!TextUtils.isEmpty(trailing)) {
            TextView r = new TextView(activity);
            r.setText(trailing);
            r.setTextColor(p.textMuted);
            r.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            row.addView(r);
        }
        return row;
    }

    private static View buildSimpleRow(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            String title, String sub, boolean selected, Runnable onClick) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView t = new TextView(activity);
        t.setText(selected ? ("\u2713  " + title) : title);
        t.setTextColor(selected ? p.accentBlue : p.textPrimary);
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
        row.setPadding(dp(activity, 16), dp(activity, 11), dp(activity, 16), dp(activity, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView t = new TextView(activity);
        String name = m.getEffectiveName();
        t.setText(selected ? ("\u2713  " + name) : name);
        t.setTextColor(selected ? p.accentBlue : p.textPrimary);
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
            slp.topMargin = dp(activity, 2);
            row.addView(s, slp);
        }

        if (m.capabilities != null && !m.capabilities.isEmpty()) {
            WrapChipGroup caps = new WrapChipGroup(activity, 5f, 4f, rtl);
            for (String cap : m.capabilities) {
                caps.addView(buildCapabilityBadge(activity, p, cap));
            }
            LinearLayout.LayoutParams clp = UiSheetComponents.matchWrap();
            clp.topMargin = dp(activity, 5);
            row.addView(caps, clp);
        }

        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private static int dp(Context ctx, float dp) {
        return UiSheetComponents.dp(ctx, dp);
    }
}
