package com.magiii.televipnext.bookmark;

import android.app.Activity;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.virtuals.ActionBar.Theme;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Reading-position management built on the module's shared bottom sheet and palette. */
final class BookmarkSheet {

    private BookmarkSheet() {}

    static void show(Activity activity, int savedMessageId,
                     Runnable onJump, Runnable onSelect, Runnable onRemove) {
        if (activity == null || activity.isFinishing()) return;

        UiDesign.Palette palette = UiDesign.Palette.of(Theme.isLight());
        Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        boolean rtl = Translator.isRtl();
        boolean saved = savedMessageId > 0;

        UiBottomSheet sheet = UiBottomSheet.create(
                activity, palette, medium, Translator.get(Keys.ChatBookmarks), 0.70f, 470);
        LinearLayout content = sheet.content;

        LinearLayout savedCard = new LinearLayout(activity);
        savedCard.setOrientation(LinearLayout.VERTICAL);
        savedCard.setPadding(dp(activity, 17), dp(activity, 15),
                dp(activity, 17), dp(activity, 16));
        savedCard.setBackground(UiDesign.createCardDrawable(
                palette, dp(activity, palette.cardRadiusDp)));

        LinearLayout summaryRow = new LinearLayout(activity);
        summaryRow.setOrientation(LinearLayout.HORIZONTAL);
        summaryRow.setGravity(Gravity.CENTER_VERTICAL);
        summaryRow.setLayoutDirection(rtl
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        TextView caption = new TextView(activity);
        caption.setText(Translator.getOrDefault(
                saved ? "BookmarkDivider" : "BookmarkNoSaved",
                saved ? "Read up to here" : "No bookmark saved"));
        caption.setTextColor(palette.textSecondary);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        caption.setTypeface(medium);
        caption.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        caption.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        summaryRow.addView(caption, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView indicator = new ImageView(activity);
        indicator.setImageDrawable(saved
                ? UiDesign.UiIcons.checkIcon(palette.accentBlue)
                : UiDesign.UiIcons.infoIcon(palette.textMuted));
        summaryRow.addView(indicator, new LinearLayout.LayoutParams(
                dp(activity, 19), dp(activity, 19)));
        savedCard.addView(summaryRow, matchWrap());

        if (saved) {
            TextView message = new TextView(activity);
            message.setText("#" + savedMessageId);
            message.setTextColor(palette.accentBlue);
            message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25f);
            message.setTypeface(medium);
            message.setIncludeFontPadding(false);
            message.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            message.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams mlp = matchWrap();
            mlp.topMargin = dp(activity, 10);
            savedCard.addView(message, mlp);
        }

        content.addView(savedCard, matchWrap());

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setBackground(UiDesign.createCardDrawable(
                palette, dp(activity, palette.cardRadiusDp)));
        actions.setClipToOutline(true);

        LinearLayout.LayoutParams actionsLp = matchWrap();
        actionsLp.topMargin = dp(activity, 12);
        content.addView(actions, actionsLp);

        // UiBottomSheet's dismiss animation must finish before navigation or
        // the message picker opens; otherwise the sheet can intercept taps.
        AtomicReference<Runnable> pending = new AtomicReference<>();
        AtomicBoolean clicked = new AtomicBoolean(false);
        sheet.dialog.setOnDismissListener(d -> {
            Runnable action = pending.getAndSet(null);
            if (action != null && !activity.isFinishing()) action.run();
        });

        if (saved) {
            addAction(activity, actions, palette, medium, rtl,
                    Translator.getOrDefault("BookmarkJump", "Jump to bookmark"),
                    palette.accentBlue, () -> schedule(sheet, pending, clicked, onJump));
            addDivider(activity, actions, palette, rtl);
        }
        addAction(activity, actions, palette, medium, rtl,
                Translator.getOrDefault("BookmarkSet", "Set bookmark"),
                palette.textPrimary, () -> schedule(sheet, pending, clicked, onSelect));
        if (saved) {
            addDivider(activity, actions, palette, rtl);
            addAction(activity, actions, palette, medium, rtl,
                    Translator.getOrDefault("BookmarkRemove", "Remove bookmark"),
                    palette.light ? 0xFFD93025 : 0xFFFF6B6B,
                    () -> schedule(sheet, pending, clicked, onRemove));
        }

        sheet.present(palette.light);
    }

    private static void schedule(UiBottomSheet sheet, AtomicReference<Runnable> pending,
                                 AtomicBoolean clicked, Runnable action) {
        if (action == null || !clicked.compareAndSet(false, true)) return;
        pending.set(action);
        sheet.dismiss();
    }

    private static void addAction(Activity activity, LinearLayout card,
                                  UiDesign.Palette p, Typeface medium, boolean rtl,
                                  String text, int color, Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(activity, 52));
        row.setPadding(dp(activity, 16), dp(activity, 12),
                dp(activity, 16), dp(activity, 12));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextColor(color);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        label.setTypeface(medium);
        label.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        label.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        row.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView arrow = new ImageView(activity);
        arrow.setImageDrawable(UiDesign.UiIcons.chevronRight(color, rtl));
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(
                dp(activity, 16), dp(activity, 16));
        arrowLp.setMarginStart(dp(activity, 8));
        row.addView(arrow, arrowLp);

        row.setOnClickListener(v -> action.run());
        card.addView(row, matchWrap());
    }

    private static void addDivider(Activity activity, LinearLayout card,
                                   UiDesign.Palette palette, boolean rtl) {
        View line = new View(activity);
        line.setBackgroundColor(palette.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(activity, 0.7f)));
        if (rtl) lp.rightMargin = dp(activity, 16);
        else lp.leftMargin = dp(activity, 16);
        card.addView(line, lp);
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Activity activity, float dp) {
        return Math.round(activity.getResources().getDisplayMetrics().density * dp);
    }
}
