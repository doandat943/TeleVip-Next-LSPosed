package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.privacy.CleanLinksConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

/**
 * Bottom sheet for configuring Clean Tracking Links &amp; Safe Link Preview.
 */
final class CleanLinksSheet {

    private CleanLinksSheet() {}

    private interface BoolGetter { boolean get(); }
    private interface BoolSetter { void set(boolean v); }

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.CleanTrackingLinks), 0.85f, 620);
            LinearLayout content = sheet.content;

            final CleanLinksConfig.State state = CleanLinksConfig.load().copy();

            // 1. Master Toggle Card
            LinearLayout toggleCard = new LinearLayout(activity);
            toggleCard.setOrientation(LinearLayout.VERTICAL);
            toggleCard.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(activity, p.cardRadiusDp)));
            toggleCard.setClipToOutline(true);

            // 2. Options Card
            LinearLayout optionsCard = new LinearLayout(activity);
            optionsCard.setOrientation(LinearLayout.VERTICAL);
            optionsCard.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(activity, p.cardRadiusDp)));
            optionsCard.setClipToOutline(true);
            optionsCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.CleanLinksOptionsSection),
                    Color.rgb(139, 107, 255), UiDesign.ICON_GHOST));

            Runnable persistAndRefresh = () -> {
                CleanLinksConfig.save(state);
                optionsCard.setAlpha(state.enabled ? 1.0f : 0.55f);
                if (onChanged != null) onChanged.run();
            };

            addToggleRow(activity, p, rtl, toggleCard, Keys.CleanTrackingLinks, null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh, false);

            TextView hintTv = new TextView(activity);
            hintTv.setText(Translator.get(Keys.CleanTrackingLinksHint));
            hintTv.setTextColor(p.textSecondary);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            hintTv.setLineSpacing(CreditsSheet.dp(activity, 2f), 1.0f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hintLp.setMargins(CreditsSheet.dp(activity, 16), 0, CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));
            toggleCard.addView(hintTv, hintLp);

            content.addView(toggleCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            addToggleRow(activity, p, rtl, optionsCard,
                    Keys.CleanLinksIncoming, Keys.CleanLinksIncomingDesc,
                    () -> state.cleanIncomingOpen, v -> state.cleanIncomingOpen = v,
                    persistAndRefresh, true);

            addToggleRow(activity, p, rtl, optionsCard,
                    Keys.CleanLinksOutgoing, Keys.CleanLinksOutgoingDesc,
                    () -> state.cleanOutgoingSend, v -> state.cleanOutgoingSend = v,
                    persistAndRefresh, true);

            addToggleRow(activity, p, rtl, optionsCard,
                    Keys.CleanLinksSafePreview, Keys.CleanLinksSafePreviewDesc,
                    () -> state.safeLinkPreview, v -> state.safeLinkPreview = v,
                    persistAndRefresh, true);

            addToggleRow(activity, p, rtl, optionsCard,
                    Keys.CleanLinksClipboard, Keys.CleanLinksClipboardDesc,
                    () -> state.cleanClipboardCopy, v -> state.cleanClipboardCopy = v,
                    persistAndRefresh, true);

            LinearLayout.LayoutParams optLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            optLp.topMargin = CreditsSheet.dp(activity, 12);
            content.addView(optionsCard, optLp);

            optionsCard.setAlpha(state.enabled ? 1.0f : 0.55f);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void addToggleRow(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            LinearLayout card,
            String titleKey,
            String descKey,
            BoolGetter getter,
            BoolSetter setter,
            Runnable onUpdate,
            boolean withDivider) {
        if (withDivider) {
            card.addView(CreditsSheet.createDivider(activity, p));
        }
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12),
                CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(titleKey));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (descKey != null) {
            TextView subTv = new TextView(activity);
            subTv.setText(Translator.get(descKey));
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = CreditsSheet.dp(activity, 2);
            textCol.addView(subTv, subLp);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, getter.get(), p);

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            swLp.rightMargin = CreditsSheet.dp(activity, 12);
            row.addView(sw, swLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = CreditsSheet.dp(activity, 12);
            row.addView(textCol, textLp);
            row.addView(sw, swLp);
        }

        Runnable toggle = () -> {
            boolean next = !getter.get();
            setter.set(next);
            sw.setChecked(next, true);
            onUpdate.run();
        };
        row.setOnClickListener(v -> toggle.run());
        sw.setOnClickListener(v -> toggle.run());
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
}
