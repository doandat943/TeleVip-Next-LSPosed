package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.messages.KeywordHighlightConfig;
import com.magiii.televipnext.features.messages.KeywordHighlightConfig.HighlightRule;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

/**
 * Settings sheet for Keyword Highlighting in chat bubbles.
 */
public final class KeywordHighlightSheet {

    private KeywordHighlightSheet() {}

    public static void show(Context context, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = context instanceof Activity ? (Activity) context : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            Handler mainHandler = new Handler(Looper.getMainLooper());
            KeywordHighlightConfig.State state = KeywordHighlightConfig.load();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.KeywordHighlight),
                    null, 0.84f, 660).setFixedHeight(true);
            sheet.enableKeyboardInsets();
            TextView toastView = sheet.attachToastOverlay();
            final Runnable[] hideToast = new Runnable[1];

            LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
            LinearLayout subOptCard = UiSheetComponents.createCard(activity, p);
            LinearLayout addCard = UiSheetComponents.createCard(activity, p);
            LinearLayout rulesHost = new LinearLayout(activity);
            rulesHost.setOrientation(LinearLayout.VERTICAL);

            Runnable syncDimming = () -> {
                float alpha = state.enabled ? 1.0f : 0.55f;
                subOptCard.setAlpha(alpha);
                addCard.setAlpha(alpha);
                rulesHost.setAlpha(alpha);
            };

            Runnable persist = () -> {
                KeywordHighlightConfig.save(state);
                syncDimming.run();
                if (onChanged != null) onChanged.run();
            };

            final UiDesign.PillSwitchView masterSw = UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, masterCard,
                    Translator.get(Keys.KeywordHighlight),
                    Translator.get(Keys.KeywordHighlightDesc),
                    () -> state.enabled,
                    v -> { state.enabled = v; persist.run(); },
                    null, false);
            LinearLayout.LayoutParams mlp = UiSheetComponents.matchWrap();
            mlp.bottomMargin = UiSheetComponents.dp(activity, 10);
            sheet.content.addView(masterCard, mlp);

            UiSheetComponents.addToggleRow(activity, p, null, rtl, subOptCard,
                    Translator.get(Keys.KeywordHighlightTintBubble),
                    null,
                    () -> state.tintBubble,
                    v -> { state.tintBubble = v; persist.run(); },
                    null, false);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, subOptCard,
                    Translator.get(Keys.KeywordHighlightCaseSensitive),
                    null,
                    () -> state.caseSensitive,
                    v -> { state.caseSensitive = v; persist.run(); },
                    null, true);
            LinearLayout.LayoutParams olp = UiSheetComponents.matchWrap();
            olp.bottomMargin = UiSheetComponents.dp(activity, 10);
            sheet.content.addView(subOptCard, olp);

            // Add keyword card with color swatches
            final int[] selectedColor = {KeywordHighlightConfig.PRESET_COLORS[0]};
            int pad = UiSheetComponents.dp(activity, 14);
            addCard.setPadding(pad, pad, pad, pad);

            LinearLayout inputRow = new LinearLayout(activity);
            inputRow.setOrientation(LinearLayout.HORIZONTAL);
            inputRow.setGravity(Gravity.CENTER_VERTICAL);

            EditText kwInput = UiSheetComponents.createInput(activity, p, rtl,
                    Translator.get(Keys.KeywordHighlightInputHint));
            kwInput.setMinimumHeight(UiSheetComponents.dp(activity, 42));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ilp.setMarginEnd(UiSheetComponents.dp(activity, 8));
            inputRow.addView(kwInput, ilp);

            final Runnable[] renderRules = new Runnable[1];
            TextView addBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    "+", UiSheetComponents.BUTTON_PRIMARY);
            addBtn.setMinimumWidth(UiSheetComponents.dp(activity, 48));
            addBtn.setMinimumHeight(UiSheetComponents.dp(activity, 42));
            addBtn.setOnClickListener(v -> {
                String kw = kwInput.getText() != null ? kwInput.getText().toString().trim() : "";
                if (kw.isEmpty()) return;
                for (HighlightRule existing : state.rules) {
                    if (existing == null || existing.keyword == null) continue;
                    boolean dup = state.caseSensitive
                            ? existing.keyword.equals(kw)
                            : existing.keyword.equalsIgnoreCase(kw);
                    if (dup) {
                        UiBottomSheet.showToast(toastView, mainHandler, hideToast,
                                Translator.get(Keys.FilterRuleDuplicate));
                        return;
                    }
                }
                state.rules.add(0, new HighlightRule(kw, selectedColor[0]));
                if (!state.enabled) {
                    state.enabled = true;
                    masterSw.setChecked(true, true);
                }
                kwInput.setText("");
                persist.run();
                if (renderRules[0] != null) renderRules[0].run();
            });
            inputRow.addView(addBtn, UiSheetComponents.wrapWrap());
            addCard.addView(inputRow, UiSheetComponents.matchWrap());

            // Color swatch row (>= 40dp touch targets with RTL-safe margins)
            LinearLayout swatchRow = new LinearLayout(activity);
            swatchRow.setOrientation(LinearLayout.HORIZONTAL);
            swatchRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams slp = UiSheetComponents.matchWrap();
            slp.topMargin = UiSheetComponents.dp(activity, 8);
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
            int touchSz = UiSheetComponents.dp(activity, 40);
            int dotSz = UiSheetComponents.dp(activity, 26);
            int gap = UiSheetComponents.dp(activity, 4);
            for (int i = 0; i < KeywordHighlightConfig.PRESET_COLORS.length; i++) {
                final int col = KeywordHighlightConfig.PRESET_COLORS[i];
                FrameLayout holder = new FrameLayout(activity);
                holder.setForeground(UiDesign.createPillRippleOverlay(p.ripple, touchSz / 2f));
                holder.setClipToOutline(true);
                UiDesign.attachPressScale(holder);

                View dot = new View(activity);
                FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dotSz, dotSz, Gravity.CENTER);
                holder.addView(dot, dotLp);

                holder.setOnClickListener(v -> {
                    if (selectedColor[0] != col) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    selectedColor[0] = col;
                    updateSwatches.run();
                });

                LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(touchSz, touchSz);
                if (i > 0) hlp.setMarginStart(gap);
                swatches[i] = dot;
                swatchRow.addView(holder, hlp);
            }
            updateSwatches.run();
            addCard.addView(swatchRow, slp);

            LinearLayout.LayoutParams aclp = UiSheetComponents.matchWrap();
            aclp.bottomMargin = UiSheetComponents.dp(activity, 10);
            sheet.content.addView(addCard, aclp);

            sheet.content.addView(rulesHost, UiSheetComponents.matchWrap());

            renderRules[0] = () -> {
                rulesHost.removeAllViews();
                if (state.rules.isEmpty()) {
                    LinearLayout emptyCard = UiSheetComponents.createCard(activity, p);
                    int epad = UiSheetComponents.dp(activity, 18);
                    emptyCard.setPadding(epad, epad, epad, epad);
                    TextView emptyTv = new TextView(activity);
                    emptyTv.setText(Translator.get(Keys.FilterKeywordsTitle) + " (0)\n"
                            + Translator.get(Keys.KeywordHighlightInputHint));
                    emptyTv.setTextColor(p.textSecondary);
                    emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                    emptyTv.setLineSpacing(UiSheetComponents.dp(activity, 2f), 1.0f);
                    emptyTv.setGravity(Gravity.CENTER);
                    emptyCard.addView(emptyTv, UiSheetComponents.matchWrap());
                    rulesHost.addView(emptyCard, UiSheetComponents.matchWrap());
                    return;
                }
                LinearLayout card = UiSheetComponents.createCard(activity, p);
                for (int i = 0; i < state.rules.size(); i++) {
                    final int idx = i;
                    HighlightRule r = state.rules.get(i);
                    if (i > 0) card.addView(UiSheetComponents.createDivider(activity, p));
                    LinearLayout row = new LinearLayout(activity);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 8),
                            UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 8));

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
                    LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    tvLp.setMarginEnd(UiSheetComponents.dp(activity, 6));
                    row.addView(tv, tvLp);

                    TextView del = new TextView(activity);
                    del.setText("\u00D7");
                    del.setTextColor(p.textMuted);
                    del.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
                    del.setGravity(Gravity.CENTER);
                    int delSz = UiSheetComponents.dp(activity, 40);
                    del.setMinimumWidth(delSz);
                    del.setMinimumHeight(delSz);
                    int delPad = UiSheetComponents.dp(activity, 8);
                    del.setPadding(delPad, delPad, delPad, delPad);
                    del.setBackground(UiDesign.createPillRippleOverlay(p.ripple, delSz / 2f));
                    UiDesign.attachPressScale(del);
                    del.setOnClickListener(v -> {
                        if (idx >= 0 && idx < state.rules.size()) {
                            state.rules.remove(idx);
                            persist.run();
                            renderRules[0].run();
                        }
                    });
                    row.addView(del);
                    card.addView(row, UiSheetComponents.matchWrap());
                }
                rulesHost.addView(card, UiSheetComponents.matchWrap());
            };
            renderRules[0].run();
            syncDimming.run();

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
