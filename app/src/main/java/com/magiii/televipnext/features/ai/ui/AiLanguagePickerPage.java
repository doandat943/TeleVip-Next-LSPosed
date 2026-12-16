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
import com.magiii.televipnext.features.translator.TranslatorConfig;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * Reusable searchable Target Language picker sub-page pushed onto any {@link UiBottomSheet}.
 * Shared by {@link AiResponseSheet}, {@code AiChatCatchupHooks}, and the in-chat Translate sheet.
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

        LinearLayout listCard = UiSheetComponents.createCard(activity, p);
        page.addView(listCard, UiSheetComponents.matchWrap());

        String normalizedCur = currentCode != null ? currentCode.trim() : "";

        Runnable render = () -> {
            listCard.removeAllViews();
            String q = AiSettingsSheet.trimmedText(searchBar.input).toLowerCase(Locale.US);
            int shown = 0;
            for (String[] opt : TranslatorConfig.TARGET_LANG_OPTIONS) {
                String code = opt[0];
                if (code.isEmpty() && TextUtils.isEmpty(autoOptionLabel)) {
                    continue;
                }
                String label = code.isEmpty() ? autoOptionLabel : opt[1];
                if (!q.isEmpty()
                        && !code.toLowerCase(Locale.US).contains(q)
                        && !label.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                if (shown > 0) {
                    listCard.addView(UiSheetComponents.createDivider(activity, p));
                }
                boolean selected = code.equalsIgnoreCase(normalizedCur);
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setMinimumHeight(AndroidHelpers.dp(activity, 48));
                row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12),
                        AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12));
                row.setBackground(UiDesign.createRowRipple(p.ripple));

                TextView tv = new TextView(activity);
                tv.setText(selected ? ("\u2713  " + label) : label);
                tv.setTextColor(selected ? p.tokens.accentText : p.textPrimary);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                tv.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
                AiSettingsSheet.applyRtlGravity(tv, rtl);
                row.addView(tv, UiSheetComponents.matchWrap());

                if (!code.isEmpty()) {
                    TextView sub = new TextView(activity);
                    sub.setText(code.toUpperCase(Locale.US));
                    sub.setTextColor(p.textSecondary);
                    sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    AiSettingsSheet.applyRtlGravity(sub, rtl);
                    row.addView(sub, UiSheetComponents.topMarginLp(activity, 2));
                }

                row.setOnClickListener(v -> {
                    searchBar.cancelDebounce();
                    sheet.popPage();
                    if (onSelected != null) {
                        onSelected.accept(code);
                    }
                });
                listCard.addView(row, UiSheetComponents.matchWrap());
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
                listCard.addView(empty, UiSheetComponents.matchWrap());
            }
        };
        searchBar.bindQueryChanged(render);
        render.run();
    }
}
