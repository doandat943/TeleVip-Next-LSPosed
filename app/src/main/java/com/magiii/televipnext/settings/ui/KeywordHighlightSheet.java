package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.messages.KeywordHighlightConfig;
import com.magiii.televipnext.features.messages.KeywordHighlightConfig.HighlightRule;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;

/**
 * Settings sheet for Keyword Highlighting in chat bubbles.
 */
public final class KeywordHighlightSheet {

    private KeywordHighlightSheet() {}

    public static void show(Context context, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = context instanceof Activity ? (Activity) context : null;
        if (activity == null || activity.isFinishing()) return;

        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        boolean rtl = Translator.isRtl();
        KeywordHighlightConfig.State state = KeywordHighlightConfig.load();

        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf,
                Translator.get(Keys.KeywordHighlight),
                null, 0.84f, 660).setFixedHeight(true);
        sheet.enableKeyboardInsets();

        Runnable persist = () -> {
            KeywordHighlightConfig.save(state);
            if (onChanged != null) onChanged.run();
        };

        LinearLayout optCard = UiSheetComponents.createCard(activity, p);
        UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, optCard,
                Translator.get(Keys.KeywordHighlight),
                Translator.get(Keys.KeywordHighlightDesc),
                () -> state.enabled,
                v -> { state.enabled = v; persist.run(); },
                null, false);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, optCard,
                Translator.get(Keys.KeywordHighlightTintBubble),
                null,
                () -> state.tintBubble,
                v -> { state.tintBubble = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, optCard,
                Translator.get(Keys.KeywordHighlightCaseSensitive),
                null,
                () -> state.caseSensitive,
                v -> { state.caseSensitive = v; persist.run(); },
                null, true);
        LinearLayout.LayoutParams olp = UiSheetComponents.matchWrap();
        olp.bottomMargin = UiSheetComponents.dp(activity, 10);
        sheet.content.addView(optCard, olp);

        // Add keyword card with color swatches
        final int[] selectedColor = {KeywordHighlightConfig.PRESET_COLORS[0]};
        LinearLayout addCard = UiSheetComponents.createCard(activity, p);
        int pad = UiSheetComponents.dp(activity, 14);
        addCard.setPadding(pad, pad, pad, pad);

        LinearLayout inputRow = new LinearLayout(activity);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText kwInput = UiSheetComponents.createInput(activity, p, rtl,
                Translator.get(Keys.KeywordHighlightInputHint));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, UiSheetComponents.dp(activity, 42), 1f);
        ilp.rightMargin = UiSheetComponents.dp(activity, 8);
        inputRow.addView(kwInput, ilp);

        final Runnable[] renderRules = new Runnable[1];
        TextView addBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                "+", UiSheetComponents.BUTTON_PRIMARY);
        addBtn.setOnClickListener(v -> {
            String kw = kwInput.getText().toString().trim();
            if (kw.isEmpty()) return;
            state.rules.add(0, new HighlightRule(kw, selectedColor[0]));
            if (!state.enabled) state.enabled = true;
            kwInput.setText("");
            persist.run();
            if (renderRules[0] != null) renderRules[0].run();
        });
        inputRow.addView(addBtn, new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 48), UiSheetComponents.dp(activity, 42)));
        addCard.addView(inputRow, UiSheetComponents.matchWrap());

        // Color swatch row
        LinearLayout swatchRow = new LinearLayout(activity);
        swatchRow.setOrientation(LinearLayout.HORIZONTAL);
        swatchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams slp = UiSheetComponents.matchWrap();
        slp.topMargin = UiSheetComponents.dp(activity, 10);
        View[] swatches = new View[KeywordHighlightConfig.PRESET_COLORS.length];
        Runnable updateSwatches = () -> {
            for (int i = 0; i < swatches.length; i++) {
                int c = KeywordHighlightConfig.PRESET_COLORS[i];
                GradientDrawable gd = new GradientDrawable();
                gd.setShape(GradientDrawable.OVAL);
                gd.setColor(c);
                if (c == selectedColor[0]) {
                    gd.setStroke(UiSheetComponents.dp(activity, 3), p.textPrimary);
                }
                swatches[i].setBackground(gd);
            }
        };
        for (int i = 0; i < KeywordHighlightConfig.PRESET_COLORS.length; i++) {
            final int col = KeywordHighlightConfig.PRESET_COLORS[i];
            View dot = new View(activity);
            int sz = UiSheetComponents.dp(activity, 26);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(sz, sz);
            dlp.rightMargin = UiSheetComponents.dp(activity, 10);
            dot.setOnClickListener(v -> {
                selectedColor[0] = col;
                updateSwatches.run();
            });
            swatches[i] = dot;
            swatchRow.addView(dot, dlp);
        }
        updateSwatches.run();
        addCard.addView(swatchRow, slp);

        LinearLayout.LayoutParams aclp = UiSheetComponents.matchWrap();
        aclp.bottomMargin = UiSheetComponents.dp(activity, 10);
        sheet.content.addView(addCard, aclp);

        LinearLayout rulesHost = new LinearLayout(activity);
        rulesHost.setOrientation(LinearLayout.VERTICAL);
        sheet.content.addView(rulesHost, UiSheetComponents.matchWrap());

        renderRules[0] = () -> {
            rulesHost.removeAllViews();
            if (state.rules.isEmpty()) return;
            LinearLayout card = UiSheetComponents.createCard(activity, p);
            for (int i = 0; i < state.rules.size(); i++) {
                final int idx = i;
                HighlightRule r = state.rules.get(i);
                if (i > 0) card.addView(UiSheetComponents.createDivider(activity, p));
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 10),
                        UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 10));

                View dot = new View(activity);
                GradientDrawable gd = new GradientDrawable();
                gd.setShape(GradientDrawable.OVAL);
                gd.setColor(r.colorArgb);
                dot.setBackground(gd);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 14));
                dlp.setMarginEnd(UiSheetComponents.dp(activity, 10));
                row.addView(dot, dlp);

                TextView tv = new TextView(activity);
                tv.setText(r.keyword);
                tv.setTextColor(p.textPrimary);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                tv.setSingleLine(true);
                tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView del = new TextView(activity);
                del.setText("×");
                del.setTextColor(p.textMuted);
                del.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
                del.setGravity(Gravity.CENTER);
                del.setMinimumWidth(UiSheetComponents.dp(activity, 32));
                del.setMinimumHeight(UiSheetComponents.dp(activity, 32));
                del.setPadding(UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 4),
                        UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 4));
                del.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 16)));
                del.setOnClickListener(v -> {
                    state.rules.remove(idx);
                    persist.run();
                    renderRules[0].run();
                });
                row.addView(del);
                card.addView(row, UiSheetComponents.matchWrap());
            }
            rulesHost.addView(card, UiSheetComponents.matchWrap());
        };
        renderRules[0].run();

        sheet.present(p.light);
    }
}
