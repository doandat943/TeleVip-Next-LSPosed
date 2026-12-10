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
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ghostMode.GhostChatMenu;
import com.magiii.televipnext.features.ghostMode.GhostConfig;
import com.magiii.televipnext.features.ghostMode.GhostMode;
import com.magiii.televipnext.features.hiddenChats.HiddenChatsSession;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.util.Map;

/**
 * Bottom sheet for managing per-chat Ghost Mode overrides:
 * <ul>
 *     <li><b>Always ghost</b>: hides read receipts, typing, and story views even when global switches are off.</li>
 *     <li><b>Always visible</b>: disables Ghost Mode for these chats even when global switches are on.</li>
 *     <li><b>Custom per-chat rules</b>: lists chats with granular capability overrides (tap chip to edit).</li>
 * </ul>
 */
final class GhostExceptionsSheet {

    private GhostExceptionsSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.GhostChatExceptions), 0.88f, 620);
            LinearLayout content = sheet.content;

            final Runnable[] refreshHolder = new Runnable[1];
            Runnable notifyAll = () -> {
                GhostMode.init();
                if (refreshHolder[0] != null) refreshHolder[0].run();
                if (onChanged != null) onChanged.run();
            };

            LinearLayout forceCard = buildModeCard(
                    activity, sheet, p, mediumTf, rtl,
                    Keys.GhostAlwaysHide, Keys.GhostAlwaysHideDesc,
                    Color.rgb(139, 107, 255), UiDesign.ICON_GHOST,
                    GhostConfig.OVERRIDE_FORCE_GHOST, notifyAll);

            LinearLayout visibleCard = buildModeCard(
                    activity, sheet, p, mediumTf, rtl,
                    Keys.GhostAlwaysVisible, Keys.GhostAlwaysVisibleDesc,
                    Color.rgb(52, 199, 89), UiDesign.ICON_MESSAGES,
                    GhostConfig.OVERRIDE_ALWAYS_VISIBLE, notifyAll);

            LinearLayout customCard = buildCustomCard(activity, p, mediumTf, rtl);

            refreshHolder[0] = () -> {
                populateModeChips(activity, p, mediumTf, rtl, forceCard, GhostConfig.OVERRIDE_FORCE_GHOST, notifyAll);
                populateModeChips(activity, p, mediumTf, rtl, visibleCard, GhostConfig.OVERRIDE_ALWAYS_VISIBLE, notifyAll);
                populateCustomChips(activity, p, mediumTf, rtl, customCard, notifyAll);
            };

            content.addView(forceCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams visLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            visLp.topMargin = dp(activity, 12);
            content.addView(visibleCard, visLp);

            LinearLayout.LayoutParams cusLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cusLp.topMargin = dp(activity, 12);
            content.addView(customCard, cusLp);

            refreshHolder[0].run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static LinearLayout buildModeCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String titleKey,
            String descKey,
            int badgeColor,
            int badgeIcon,
            int mode,
            Runnable onUpdated) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, dp(activity, p.cardRadiusDp)));
        card.setClipToOutline(true);

        card.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(titleKey), badgeColor, badgeIcon));

        TextView descTv = new TextView(activity);
        descTv.setText(Translator.get(descKey));
        descTv.setTextColor(p.textSecondary);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        descTv.setLineSpacing(dp(activity, 2f), 1.0f);
        descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descLp.setMargins(dp(activity, 16), 0, dp(activity, 16), dp(activity, 8));
        card.addView(descTv, descLp);

        LinearLayout chipsHolder = new LinearLayout(activity);
        chipsHolder.setOrientation(LinearLayout.VERTICAL);
        chipsHolder.setTag("chips_holder");
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chLp.setMargins(dp(activity, 16), 0, dp(activity, 16), dp(activity, 8));
        card.addView(chipsHolder, chLp);

        card.addView(CreditsSheet.createDivider(activity, p));

        TextView addBtn = new TextView(activity);
        addBtn.setText("+ " + Translator.get(Keys.GhostAddChat));
        addBtn.setTextColor(p.accentBlue);
        addBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        addBtn.setTypeface(mediumTf);
        addBtn.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        addBtn.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        addBtn.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12));
        addBtn.setBackground(UiDesign.createRowRipple(p.ripple));
        addBtn.setOnClickListener(v -> openPicker(activity, sheet, p, mediumTf, rtl, titleKey, mode, onUpdated));
        card.addView(addBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return card;
    }

    private static LinearLayout buildCustomCard(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, dp(activity, p.cardRadiusDp)));
        card.setClipToOutline(true);

        card.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.GhostCustomRules),
                Color.rgb(14, 165, 233), UiDesign.ICON_SPARKLES));

        TextView descTv = new TextView(activity);
        descTv.setText(Translator.get(Keys.GhostCustomRulesDesc));
        descTv.setTextColor(p.textSecondary);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        descTv.setLineSpacing(dp(activity, 2f), 1.0f);
        descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descLp.setMargins(dp(activity, 16), 0, dp(activity, 16), dp(activity, 8));
        card.addView(descTv, descLp);

        LinearLayout chipsHolder = new LinearLayout(activity);
        chipsHolder.setOrientation(LinearLayout.VERTICAL);
        chipsHolder.setTag("chips_holder");
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chLp.setMargins(dp(activity, 16), 0, dp(activity, 16), dp(activity, 12));
        card.addView(chipsHolder, chLp);

        return card;
    }

    private static void populateModeChips(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            int mode,
            Runnable onUpdated) {
        LinearLayout holder = card.findViewWithTag("chips_holder");
        if (holder == null) return;
        holder.removeAllViews();

        int account = UserConfig.getSelectedAccount();
        Map<Long, String> dialogs = GhostConfig.getDialogsWithMode(mode);
        WrapChipGroup group = new WrapChipGroup(activity, dp(activity, 8), dp(activity, 8), rtl);
        int visibleCount = 0;
        for (Map.Entry<Long, String> e : dialogs.entrySet()) {
            final long did = e.getKey();
            if (HiddenChatsSession.shouldConcealDialog(account, did)) continue;
            String display = UiChatPickerPage.resolveChatDisplayName(did, e.getValue());
            if (display == null || display.isEmpty()) display = "Chat " + did;

            TextView chip = buildChip(activity, p, mediumTf, display + "  ×");
            chip.setOnClickListener(v -> {
                GhostConfig.removeChatOverride(did);
                onUpdated.run();
            });
            group.addView(chip);
            visibleCount++;
        }
        if (visibleCount == 0) {
            addEmptyHint(activity, p, rtl, holder);
            return;
        }
        holder.addView(group, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static void populateCustomChips(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            Runnable onUpdated) {
        LinearLayout holder = card.findViewWithTag("chips_holder");
        if (holder == null) return;
        holder.removeAllViews();

        Map<Long, GhostConfig.OverrideEntry> custom = GhostConfig.getCustomDialogs();
        WrapChipGroup group = new WrapChipGroup(activity, dp(activity, 8), dp(activity, 8), rtl);
        int account = UserConfig.getSelectedAccount();
        int visibleCount = 0;
        for (Map.Entry<Long, GhostConfig.OverrideEntry> e : custom.entrySet()) {
            final long did = e.getKey();
            if (HiddenChatsSession.shouldConcealDialog(account, did)) continue;
            GhostConfig.OverrideEntry entry = e.getValue();
            String display = UiChatPickerPage.resolveChatDisplayName(did, entry.title);
            if (display == null || display.isEmpty()) display = "Chat " + did;

            TextView chip = buildChip(activity, p, mediumTf, display + "  ⚙");
            chip.setOnClickListener(v -> GhostChatMenu.showPerChatGhostDialog(account, did, onUpdated));
            group.addView(chip);
            visibleCount++;
        }
        card.setVisibility(visibleCount == 0 ? View.GONE : View.VISIBLE);
        if (visibleCount == 0) return;
        holder.addView(group, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static TextView buildChip(Activity activity, UiDesign.Palette p, Typeface mediumTf, String text) {
        TextView chip = new TextView(activity);
        chip.setText(text);
        chip.setTextColor(p.textPrimary);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        chip.setTypeface(mediumTf);
        chip.setSingleLine(true);
        chip.setPadding(dp(activity, 11), dp(activity, 6), dp(activity, 11), dp(activity, 6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.accentSoft);
        bg.setCornerRadius(dp(activity, 14));
        chip.setBackground(bg);
        return chip;
    }

    private static void addEmptyHint(Activity activity, UiDesign.Palette p, boolean rtl, LinearLayout holder) {
        TextView emptyTv = new TextView(activity);
        emptyTv.setText(Translator.get(Keys.GhostNoExceptions));
        emptyTv.setTextColor(p.textSecondary);
        emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        emptyTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        emptyTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        holder.addView(emptyTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static void openPicker(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String titleKey,
            int mode,
            Runnable onUpdated) {
        UiChatPickerPage.open(
                activity,
                sheet,
                p,
                mediumTf,
                rtl,
                Translator.get(titleKey),
                new UiChatPickerPage.SelectionAdapter() {
                    @Override
                    public Map<Long, String> getSelectedSnapshot() {
                        return GhostConfig.getDialogsWithMode(mode);
                    }

                    @Override
                    public boolean isSelected(long dialogId) {
                        return GhostConfig.getChatOverride(dialogId) == mode;
                    }

                    @Override
                    public void setSelected(long dialogId, String title, boolean selected) {
                        if (selected) {
                            GhostConfig.setChatOverride(dialogId, mode, title);
                        } else if (GhostConfig.getChatOverride(dialogId) == mode) {
                            GhostConfig.removeChatOverride(dialogId);
                        }
                    }
                },
                onUpdated);
    }

    private static int dp(Context ctx, float dp) {
        return CreditsSheet.dp(ctx, dp);
    }
}
