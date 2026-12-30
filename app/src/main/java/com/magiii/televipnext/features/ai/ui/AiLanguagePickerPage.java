package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.translator.TargetLanguageCatalog;
import com.magiii.televipnext.features.translator.TargetLanguageCatalog.Entry;
import com.magiii.televipnext.features.translator.TranslatorConfig;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Reusable searchable Target Language picker sub-page pushed onto any {@link UiBottomSheet}.
 * Backed dynamically by {@link TargetLanguageCatalog} (ICU {@link Locale#getISOLanguages()})
 * with personalized MRU quick picks and diacritic-insensitive multilingual search.
 * Shared by {@link AiResponseSheet}, {@code AiChatCatchupHooks}, {@code TranslatorSheet},
 * and the in-chat Translate sheet.
 */
public final class AiLanguagePickerPage {

    private AiLanguagePickerPage() {}

    public static void push(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            String currentCode,
            String autoOptionLabel,
            Consumer<String> onSelected) {
        AiSettingsSheet.SearchBar searchBar = new AiSettingsSheet.SearchBar(
                activity, p, rtl, Translator.get(Keys.TranslatorTargetLang) + "\u2026");
        LinearLayout page = sheet.pushPage(
                !TextUtils.isEmpty(title) ? title : Translator.get(Keys.TranslatorTargetLang),
                searchBar::cancelDebounce);
        if (page == null) return;

        LinearLayout.LayoutParams shLp = UiSheetComponents.matchWrap();
        shLp.setMargins(AndroidHelpers.dp(activity, 14), 0,
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 8));
        sheet.addTopPagePinnedHeader(searchBar.root, shLp);

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        page.addView(container, UiSheetComponents.matchWrap());

        String normalizedCur = TargetLanguageCatalog.canonicalizeCode(currentCode);
        String uiLangCode = Translator.getCurrentLangCode();
        Locale uiLocale = TargetLanguageCatalog.resolveUiLocale(uiLangCode);
        String deviceLangCode = Locale.getDefault().getLanguage();

        Consumer<String> pickCode = code -> {
            searchBar.cancelDebounce();
            if (code != null && !code.isEmpty()) {
                TranslatorConfig.recordRecentTargetLang(code);
            }
            sheet.popPage();
            if (onSelected != null) {
                onSelected.accept(code);
            }
        };

        Runnable render = () -> {
            container.removeAllViews();
            String q = AiSettingsSheet.trimmedText(searchBar.input);
            boolean unfiltered = q.isEmpty();

            if (unfiltered) {
                if (!TextUtils.isEmpty(autoOptionLabel)) {
                    LinearLayout autoCard = UiSheetComponents.createCard(activity, p);
                    addOptionRow(activity, p, mediumTf, rtl, autoCard,
                            autoOptionLabel, null, normalizedCur.isEmpty(), () -> pickCode.accept(""));
                    LinearLayout.LayoutParams aLp = UiSheetComponents.matchWrap();
                    aLp.bottomMargin = AndroidHelpers.dp(activity, 10);
                    container.addView(autoCard, aLp);
                }

                TranslatorConfig.State trState = TranslatorConfig.getState();
                List<String> quickCodes = TargetLanguageCatalog.resolveQuickLangCodes(
                        trState.recentTargetLangs, uiLangCode, deviceLangCode,
                        trState.targetLangOverride, normalizedCur,
                        TargetLanguageCatalog.DEFAULT_MAX_QUICK_CHIPS);
                List<Entry> quickEntries = new ArrayList<>(quickCodes.size());
                Set<String> pinnedLowerCodes = new LinkedHashSet<>();
                for (String code : quickCodes) {
                    Entry e = TargetLanguageCatalog.findByCode(code, uiLocale);
                    if (e != null) {
                        quickEntries.add(e);
                        pinnedLowerCodes.add(e.code.toLowerCase(Locale.ROOT));
                    }
                }
                if (!quickEntries.isEmpty()) {
                    LinearLayout quickCard = UiSheetComponents.createCard(activity, p);
                    for (int i = 0; i < quickEntries.size(); i++) {
                        if (i > 0) quickCard.addView(UiSheetComponents.createDivider(activity, p));
                        Entry e = quickEntries.get(i);
                        boolean selected = e.code.equalsIgnoreCase(normalizedCur);
                        addOptionRow(activity, p, mediumTf, rtl, quickCard,
                                e.nativeName, e.formatSubtitle(), selected, () -> pickCode.accept(e.code));
                    }
                    LinearLayout.LayoutParams qLp = UiSheetComponents.matchWrap();
                    qLp.bottomMargin = AndroidHelpers.dp(activity, 10);
                    container.addView(quickCard, qLp);
                }

                LinearLayout allCard = UiSheetComponents.createCard(activity, p);
                int shown = 0;
                for (Entry e : TargetLanguageCatalog.listAll(uiLocale)) {
                    if (pinnedLowerCodes.contains(e.code.toLowerCase(Locale.ROOT))) {
                        continue;
                    }
                    if (shown > 0) allCard.addView(UiSheetComponents.createDivider(activity, p));
                    boolean selected = e.code.equalsIgnoreCase(normalizedCur);
                    addOptionRow(activity, p, mediumTf, rtl, allCard,
                            e.nativeName, e.formatSubtitle(), selected, () -> pickCode.accept(e.code));
                    shown++;
                }
                if (shown > 0) {
                    container.addView(allCard, UiSheetComponents.matchWrap());
                }
                return;
            }

            LinearLayout resultCard = UiSheetComponents.createCard(activity, p);
            int shown = 0;
            if (!TextUtils.isEmpty(autoOptionLabel)) {
                String qFolded = TargetLanguageCatalog.foldForSearch(q);
                if (!qFolded.isEmpty()
                        && ("auto".contains(qFolded)
                                || TargetLanguageCatalog.foldForSearch(autoOptionLabel).contains(qFolded))) {
                    addOptionRow(activity, p, mediumTf, rtl, resultCard,
                            autoOptionLabel, null, normalizedCur.isEmpty(), () -> pickCode.accept(""));
                    shown++;
                }
            }

            for (Entry e : TargetLanguageCatalog.search(q, uiLocale)) {
                if (shown > 0) resultCard.addView(UiSheetComponents.createDivider(activity, p));
                boolean selected = e.code.equalsIgnoreCase(normalizedCur);
                addOptionRow(activity, p, mediumTf, rtl, resultCard,
                        e.nativeName, e.formatSubtitle(), selected, () -> pickCode.accept(e.code));
                shown++;
            }

            if (shown == 0) {
                TextView empty = new TextView(activity);
                empty.setText(Translator.get(Keys.SearchNoResults));
                empty.setTextColor(p.textSecondary);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 16),
                        AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 16));
                resultCard.addView(empty, UiSheetComponents.matchWrap());
            }
            container.addView(resultCard, UiSheetComponents.matchWrap());
        };
        searchBar.bindQueryChanged(render);
        render.run();
    }

    /**
     * Multi-select searchable language picker reusing {@link TargetLanguageCatalog}, returning
     * a normalized set of ISO-639 base language codes when the user taps Done.
     */
    public static void pushMultiSelect(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            Set<String> initialCodes,
            Consumer<Set<String>> onSaved) {
        AiSettingsSheet.SearchBar searchBar = new AiSettingsSheet.SearchBar(
                activity, p, rtl, Translator.get(Keys.TranslatorTargetLang) + "\u2026");
        LinearLayout page = sheet.pushPage(
                !TextUtils.isEmpty(title) ? title : Translator.get(Keys.TranslatorIgnoredLangs),
                searchBar::cancelDebounce);
        if (page == null) return;

        LinearLayout headerWrap = new LinearLayout(activity);
        headerWrap.setOrientation(LinearLayout.VERTICAL);
        headerWrap.setPadding(AndroidHelpers.dp(activity, 14), 0,
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 8));
        headerWrap.addView(searchBar.root, UiSheetComponents.matchWrap());

        LinearLayout actionsRow = new LinearLayout(activity);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView clearBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.TranslatorIgnoredLangsClear),
                UiSheetComponents.BUTTON_SECONDARY);
        TextView doneBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.Done),
                UiSheetComponents.BUTTON_PRIMARY);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.setMarginEnd(AndroidHelpers.dp(activity, 8));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        actionsRow.addView(clearBtn, cLp);
        actionsRow.addView(doneBtn, dLp);
        headerWrap.addView(actionsRow, UiSheetComponents.topMarginLp(activity, 8));
        sheet.addTopPagePinnedHeader(headerWrap, UiSheetComponents.matchWrap());

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        page.addView(container, UiSheetComponents.matchWrap());

        final Set<String> selected = TranslatorConfig.normalizeIgnoredLanguages(initialCodes);
        final String uiLangCode = Translator.getCurrentLangCode();
        final Locale uiLocale = TargetLanguageCatalog.resolveUiLocale(uiLangCode);

        final Runnable[] renderRef = new Runnable[1];
        renderRef[0] = () -> {
            container.removeAllViews();
            String q = AiSettingsSheet.trimmedText(searchBar.input);
            List<Entry> entries = q.isEmpty()
                    ? TargetLanguageCatalog.listAll(uiLocale)
                    : TargetLanguageCatalog.search(q, uiLocale);

            List<Entry> chosen = new ArrayList<>();
            List<Entry> others = new ArrayList<>();
            for (Entry e : entries) {
                String base = com.magiii.televipnext.features.translator.BubbleLangDetector.toBaseLangCode(e.code);
                if (!base.isEmpty() && selected.contains(base)) {
                    chosen.add(e);
                } else {
                    others.add(e);
                }
            }

            if (!chosen.isEmpty()) {
                LinearLayout selCard = UiSheetComponents.createCard(activity, p);
                for (int i = 0; i < chosen.size(); i++) {
                    if (i > 0) selCard.addView(UiSheetComponents.createDivider(activity, p));
                    Entry e = chosen.get(i);
                    String base = com.magiii.televipnext.features.translator.BubbleLangDetector.toBaseLangCode(e.code);
                    addOptionRow(activity, p, mediumTf, rtl, selCard,
                            e.nativeName, e.formatSubtitle(), true, () -> {
                                selected.remove(base);
                                renderRef[0].run();
                            });
                }
                LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
                sLp.bottomMargin = AndroidHelpers.dp(activity, 10);
                container.addView(selCard, sLp);
            }

            LinearLayout listCard = UiSheetComponents.createCard(activity, p);
            if (others.isEmpty() && chosen.isEmpty()) {
                TextView empty = new TextView(activity);
                empty.setText(Translator.get(Keys.SearchNoResults));
                empty.setTextColor(p.textSecondary);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 16),
                        AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 16));
                listCard.addView(empty, UiSheetComponents.matchWrap());
                container.addView(listCard, UiSheetComponents.matchWrap());
            } else if (!others.isEmpty()) {
                for (int i = 0; i < others.size(); i++) {
                    if (i > 0) listCard.addView(UiSheetComponents.createDivider(activity, p));
                    Entry e = others.get(i);
                    String base = com.magiii.televipnext.features.translator.BubbleLangDetector.toBaseLangCode(e.code);
                    addOptionRow(activity, p, mediumTf, rtl, listCard,
                            e.nativeName, e.formatSubtitle(), false, () -> {
                                if (!base.isEmpty()) selected.add(base);
                                renderRef[0].run();
                            });
                }
                container.addView(listCard, UiSheetComponents.matchWrap());
            }
        };

        clearBtn.setOnClickListener(v -> {
            selected.clear();
            renderRef[0].run();
        });
        doneBtn.setOnClickListener(v -> {
            searchBar.cancelDebounce();
            sheet.popPage();
            if (onSaved != null) {
                onSaved.accept(new LinkedHashSet<>(selected));
            }
        });
        searchBar.bindQueryChanged(renderRef[0]);
        renderRef[0].run();
    }

    private static void addOptionRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            String title,
            String subtitle,
            boolean selected,
            Runnable onClick) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 48));
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView tv = new TextView(activity);
        tv.setText(selected ? ("\u2713  " + title) : title);
        tv.setTextColor(selected ? p.tokens.accentText : p.textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tv.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        AiSettingsSheet.applyRtlGravity(tv, rtl);
        row.addView(tv, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(subtitle)) {
            TextView sub = new TextView(activity);
            sub.setText(subtitle);
            sub.setTextColor(p.textSecondary);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            AiSettingsSheet.applyRtlGravity(sub, rtl);
            row.addView(sub, UiSheetComponents.topMarginLp(activity, 2));
        }

        row.setOnClickListener(v -> onClick.run());
        card.addView(row, UiSheetComponents.matchWrap());
    }
}
