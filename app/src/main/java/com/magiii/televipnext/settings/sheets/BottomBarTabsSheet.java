package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ui.chatlist.BottomBarTabsConfig;
import com.magiii.televipnext.features.ui.chatlist.EnableNewsFeed;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import java.util.ArrayList;
import java.util.List;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for managing each bottom navigation bar slot (Contacts/News, Settings/Calls,
 * Profile) with a live visual bar preview and instant updates on Telegram 13.4+.
 */
public final class BottomBarTabsSheet {

    private static final UiOptionSpec OPT_SLOT2 =
            UiOptionSpec.of("Slot2", Keys.BottomTabsSlot2);
    private static final UiOptionSpec OPT_SLOT3 =
            UiOptionSpec.of("Slot3", Keys.BottomTabsSlot3);
    private static final UiOptionSpec OPT_SLOT4 =
            UiOptionSpec.of("Slot4", Keys.BottomTabsSlot4);
    private static final UiOptionSpec OPT_CHATS_FIRST =
            UiOptionSpec.of("ChatsFirst", Keys.BottomTabsChatsFirst, Keys.BottomTabsChatsFirstDesc);
    private static final UiOptionSpec OPT_COMPACT =
            UiOptionSpec.of("Compact", Keys.BottomTabsCompact, Keys.BottomTabsCompactDesc);
    private static final UiOptionSpec OPT_SIDE_MENU =
            UiOptionSpec.of("SideMenu", Keys.BottomTabsSideMenu, Keys.BottomTabsSideMenuDesc);
    private static final UiOptionSpec OPT_RESET =
            UiOptionSpec.of("Reset", Keys.BottomTabsReset);

    public static final UiSheetSpec SPEC = UiSheetSpec
            .row(Keys.BottomBarTabs, UiSheetSpec.TAB_APPEARANCE, Keys.InterfaceLayoutSettings)
            .keywords("bottom navigation bar tabs hide customize contacts calls settings profile compact swipe quick side menu")
            .options(
                    OPT_SLOT2,
                    OPT_SLOT3,
                    OPT_SLOT4,
                    OPT_CHATS_FIRST,
                    OPT_COMPACT,
                    OPT_SIDE_MENU,
                    OPT_RESET)
            .build();

    private BottomBarTabsSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            boolean newsSupported = EnableNewsFeed.isSupported();
            boolean callsTabSupported = EnableNewsFeed.isCallsTabSupported();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.BottomBarTabs), 0.88f, 680);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            LinearLayout content = sheet.content;

            LinearLayout previewCard = ui.card();
            ui.sectionHeader(previewCard, Keys.BottomTabsPreview,
                    Color.rgb(42, 196, 155), UiVectorIcons.ICON_UI);

            LinearLayout previewShell = new LinearLayout(activity);
            previewShell.setOrientation(LinearLayout.VERTICAL);
            previewShell.setGravity(Gravity.CENTER);
            previewShell.setPadding(UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 12));
            previewShell.setBackground(UiDesign.createInsetSurfaceDrawable(p, UiSheetComponents.dp(activity, 16)));

            LinearLayout barPill = new LinearLayout(activity);
            barPill.setOrientation(LinearLayout.HORIZONTAL);
            barPill.setGravity(Gravity.CENTER);
            barPill.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            barPill.setPadding(UiSheetComponents.dp(activity, 6), UiSheetComponents.dp(activity, 6),
                    UiSheetComponents.dp(activity, 6), UiSheetComponents.dp(activity, 6));
            barPill.setBackground(UiDesign.createPillDrawable(p, UiSheetComponents.dp(activity, 22)));

            previewShell.addView(barPill, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView hiddenBannerTv = new TextView(activity);
            hiddenBannerTv.setText(Translator.get(Keys.BottomTabsBarHiddenHint));
            hiddenBannerTv.setTextColor(p.textSecondary);
            hiddenBannerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            hiddenBannerTv.setTypeface(mediumTf);
            hiddenBannerTv.setGravity(Gravity.CENTER);
            hiddenBannerTv.setPadding(UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 8));
            previewShell.addView(hiddenBannerTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams shellLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            shellLp.setMargins(UiSheetComponents.dp(activity, 14), 0,
                    UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 10));
            previewCard.addView(previewShell, shellLp);

            TextView hintTv = new TextView(activity);
            hintTv.setText(Translator.get(
                    (newsSupported || callsTabSupported) ? Keys.BottomTabsHint : (Keys.BottomBarTabs + "Desc")));
            hintTv.setTextColor(p.textSecondary);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            hintTv.setLineSpacing(UiSheetComponents.dp(activity, 2f), 1.0f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hintLp.setMargins(UiSheetComponents.dp(activity, 16), 0,
                    UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
            previewCard.addView(hintTv, hintLp);
            content.addView(previewCard);

            LinearLayout slotsCard = ui.card();
            ui.sectionHeader(slotsCard, Keys.BottomTabsSlots,
                    Color.rgb(42, 133, 255), UiVectorIcons.ICON_UI);

            final List<Runnable> syncTasks = new ArrayList<>();
            final TextView resetTv = new TextView(activity);
            final LinearLayout resetRow = new LinearLayout(activity);

            Runnable renderUi = () -> {
                for (Runnable r : syncTasks) {
                    r.run();
                }
                BottomBarTabsConfig.Config cfg = BottomBarTabsConfig.load();
                renderPreview(activity, p, mediumTf, barPill, hiddenBannerTv,
                        cfg, newsSupported, callsTabSupported);
                boolean customized = cfg.isCustomized();
                resetTv.setTextColor(customized ? p.tokens.accentText : p.textMuted);
                resetRow.setEnabled(customized);
                resetRow.setClickable(customized);
                resetRow.setAlpha(customized ? 1.0f : 0.55f);
            };

            Runnable refreshAll = () -> {
                renderUi.run();
                if (onChanged != null) {
                    onChanged.run();
                }
            };

            slotsCard.addView(UiSheetComponents.createDivider(activity, p));
            if (newsSupported) {
                syncTasks.add(buildChipRow(
                        activity, p, mediumTf, rtl, slotsCard,
                        Translator.get(OPT_SLOT2.titleKey),
                        new String[]{
                                Translator.get(Keys.BottomTabsAuto),
                                Translator.get(Keys.HideBottomTabContacts),
                                Translator.get(Keys.BottomTabsNews),
                                Translator.get(Keys.BottomTabsHide)
                        },
                        new int[]{
                                BottomBarTabsConfig.SLOT2_AUTO,
                                BottomBarTabsConfig.SLOT2_CONTACTS,
                                BottomBarTabsConfig.SLOT2_NEWS,
                                BottomBarTabsConfig.SLOT2_HIDE
                        },
                        BottomBarTabsConfig::getSlot2Mode,
                        BottomBarTabsConfig::setSlot2Mode,
                        refreshAll));
            } else {
                syncTasks.add(buildChipRow(
                        activity, p, mediumTf, rtl, slotsCard,
                        Translator.get(OPT_SLOT2.titleKey),
                        new String[]{
                                Translator.get(Keys.BottomTabsShow),
                                Translator.get(Keys.BottomTabsHide)
                        },
                        new int[]{
                                BottomBarTabsConfig.SLOT2_AUTO,
                                BottomBarTabsConfig.SLOT2_HIDE
                        },
                        () -> BottomBarTabsConfig.isSlot2Hidden()
                                ? BottomBarTabsConfig.SLOT2_HIDE
                                : BottomBarTabsConfig.SLOT2_AUTO,
                        BottomBarTabsConfig::setSlot2Mode,
                        refreshAll));
            }
            ui.bind(slotsCard.getChildAt(slotsCard.getChildCount() - 1), OPT_SLOT2);

            slotsCard.addView(UiSheetComponents.createDivider(activity, p));
            if (callsTabSupported) {
                syncTasks.add(buildChipRow(
                        activity, p, mediumTf, rtl, slotsCard,
                        Translator.get(OPT_SLOT3.titleKey),
                        new String[]{
                                Translator.get(Keys.BottomTabsAuto),
                                Translator.get(Keys.BottomTabsSettings),
                                Translator.get(Keys.BottomTabsCalls),
                                Translator.get(Keys.BottomTabsHide)
                        },
                        new int[]{
                                BottomBarTabsConfig.SLOT3_AUTO,
                                BottomBarTabsConfig.SLOT3_SETTINGS,
                                BottomBarTabsConfig.SLOT3_CALLS,
                                BottomBarTabsConfig.SLOT3_HIDE
                        },
                        BottomBarTabsConfig::getSlot3Mode,
                        BottomBarTabsConfig::setSlot3Mode,
                        refreshAll));
            } else {
                syncTasks.add(buildChipRow(
                        activity, p, mediumTf, rtl, slotsCard,
                        Translator.get(OPT_SLOT3.titleKey),
                        new String[]{
                                Translator.get(Keys.BottomTabsShow),
                                Translator.get(Keys.BottomTabsHide)
                        },
                        new int[]{
                                BottomBarTabsConfig.SLOT3_AUTO,
                                BottomBarTabsConfig.SLOT3_HIDE
                        },
                        () -> BottomBarTabsConfig.isSlot3Hidden()
                                ? BottomBarTabsConfig.SLOT3_HIDE
                                : BottomBarTabsConfig.SLOT3_AUTO,
                        BottomBarTabsConfig::setSlot3Mode,
                        refreshAll));
            }
            ui.bind(slotsCard.getChildAt(slotsCard.getChildCount() - 1), OPT_SLOT3);

            slotsCard.addView(UiSheetComponents.createDivider(activity, p));
            syncTasks.add(buildChipRow(
                    activity, p, mediumTf, rtl, slotsCard,
                    Translator.get(OPT_SLOT4.titleKey),
                    new String[]{
                            Translator.get(Keys.BottomTabsShow),
                            Translator.get(Keys.BottomTabsHide)
                    },
                    new int[]{0, 1},
                    () -> BottomBarTabsConfig.isProfileHidden() ? 1 : 0,
                    v -> BottomBarTabsConfig.setProfileHidden(v == 1),
                    refreshAll));
            ui.bind(slotsCard.getChildAt(slotsCard.getChildCount() - 1), OPT_SLOT4);

            if (newsSupported) {
                final UiDesign.PillSwitchView chatsFirstSw = ui.toggle(
                        slotsCard,
                        OPT_CHATS_FIRST,
                        BottomBarTabsConfig::isChatsBeforeNews,
                        BottomBarTabsConfig::setChatsBeforeNews,
                        refreshAll);
                syncTasks.add(() -> chatsFirstSw.setChecked(BottomBarTabsConfig.isChatsBeforeNews(), false));
            }

            final UiDesign.PillSwitchView compactSw = ui.toggle(
                    slotsCard,
                    OPT_COMPACT,
                    BottomBarTabsConfig::isCompactBottomBar,
                    BottomBarTabsConfig::setCompactBottomBar,
                    refreshAll);
            syncTasks.add(() -> compactSw.setChecked(BottomBarTabsConfig.isCompactBottomBar(), false));

            final UiDesign.PillSwitchView sideMenuSw = ui.toggle(
                    slotsCard,
                    OPT_SIDE_MENU,
                    BottomBarTabsConfig::isSwipeSideMenu,
                    BottomBarTabsConfig::setSwipeSideMenu,
                    refreshAll);
            syncTasks.add(() -> sideMenuSw.setChecked(BottomBarTabsConfig.isSwipeSideMenu(), false));

            slotsCard.addView(UiSheetComponents.createDivider(activity, p));
            resetRow.setOrientation(LinearLayout.HORIZONTAL);
            resetRow.setGravity(Gravity.CENTER);
            resetRow.setMinimumHeight(UiSheetComponents.dp(activity, 46));
            resetRow.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 10));
            resetRow.setBackground(UiDesign.createRowRipple(p.ripple));
            resetTv.setText(Translator.get(OPT_RESET.titleKey));
            resetTv.setTypeface(mediumTf);
            resetTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            resetRow.addView(resetTv);
            resetRow.setOnClickListener(v -> {
                if (!BottomBarTabsConfig.isCustomized()) return;
                BottomBarTabsConfig.resetToDefaults();
                refreshAll.run();
            });
            slotsCard.addView(resetRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            ui.bind(resetRow, OPT_RESET);

            LinearLayout.LayoutParams slotsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slotsLp.topMargin = UiSheetComponents.dp(activity, 12);
            content.addView(slotsCard, slotsLp);

            renderUi.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void renderPreview(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            LinearLayout barPill,
            TextView hiddenBannerTv,
            BottomBarTabsConfig.Config cfg,
            boolean newsSupported,
            boolean callsTabSupported) {
        if (cfg.isHideEntireBar()) {
            barPill.setVisibility(View.GONE);
            hiddenBannerTv.setVisibility(View.VISIBLE);
            return;
        }
        barPill.setVisibility(View.VISIBLE);
        hiddenBannerTv.setVisibility(View.GONE);
        barPill.removeAllViews();

        List<PreviewTab> tabs = new ArrayList<>(4);
        PreviewTab chatsTab = new PreviewTab(Translator.get(Keys.BottomTabsChats), true);
        PreviewTab slot2Tab = resolveSlot2Preview(cfg.slot2Mode, newsSupported);
        PreviewTab slot3Tab = resolveSlot3Preview(cfg.slot3Mode, callsTabSupported);
        PreviewTab profileTab = cfg.isSlot4Hidden()
                ? null : new PreviewTab(Translator.get(Keys.HideBottomTabProfile), false);

        if (newsSupported && cfg.slot2Mode == BottomBarTabsConfig.SLOT2_NEWS && !cfg.chatsBeforeNews) {
            if (slot2Tab != null) tabs.add(slot2Tab);
            tabs.add(chatsTab);
        } else {
            tabs.add(chatsTab);
            if (slot2Tab != null) tabs.add(slot2Tab);
        }
        if (slot3Tab != null) tabs.add(slot3Tab);
        if (profileTab != null) tabs.add(profileTab);

        for (PreviewTab tab : tabs) {
            TextView itemTv = new TextView(ctx);
            itemTv.setText(tab.label);
            itemTv.setTypeface(mediumTf);
            itemTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            itemTv.setSingleLine(true);
            itemTv.setEllipsize(TextUtils.TruncateAt.END);
            itemTv.setGravity(Gravity.CENTER);
            itemTv.setPadding(UiSheetComponents.dp(ctx, 6), UiSheetComponents.dp(ctx, 7),
                    UiSheetComponents.dp(ctx, 6), UiSheetComponents.dp(ctx, 7));

            if (tab.selected) {
                GradientDrawable activeBg = new GradientDrawable();
                activeBg.setCornerRadius(UiSheetComponents.dp(ctx, 16));
                activeBg.setColor(p.accentSoft);
                itemTv.setBackground(activeBg);
                itemTv.setTextColor(p.tokens.accentText);
            } else {
                itemTv.setTextColor(p.textPrimary);
            }

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            barPill.addView(itemTv, lp);
        }
    }

    private static PreviewTab resolveSlot2Preview(int slot2Mode, boolean newsSupported) {
        if (slot2Mode == BottomBarTabsConfig.SLOT2_HIDE) return null;
        if (newsSupported && slot2Mode == BottomBarTabsConfig.SLOT2_NEWS) {
            return new PreviewTab(Translator.get(Keys.BottomTabsNews), false);
        }
        if (newsSupported && slot2Mode == BottomBarTabsConfig.SLOT2_AUTO) {
            return new PreviewTab(Translator.get(Keys.HideBottomTabContacts) + "*", false);
        }
        return new PreviewTab(Translator.get(Keys.HideBottomTabContacts), false);
    }

    private static PreviewTab resolveSlot3Preview(int slot3Mode, boolean callsTabSupported) {
        if (slot3Mode == BottomBarTabsConfig.SLOT3_HIDE) return null;
        if (callsTabSupported && slot3Mode == BottomBarTabsConfig.SLOT3_CALLS) {
            return new PreviewTab(Translator.get(Keys.BottomTabsCalls), false);
        }
        if (callsTabSupported && slot3Mode == BottomBarTabsConfig.SLOT3_AUTO) {
            return new PreviewTab(Translator.get(Keys.BottomTabsSettings) + "*", false);
        }
        return new PreviewTab(Translator.get(Keys.BottomTabsSettings), false);
    }

    private static final class PreviewTab {
        final String label;
        final boolean selected;

        PreviewTab(String label, boolean selected) {
            this.label = label;
            this.selected = selected;
        }
    }

    private static Runnable buildChipRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout parent,
            String label,
            String[] titles,
            int[] values,
            UiSheetComponents.IntGetter getter,
            UiSheetComponents.IntSetter setter,
            Runnable onUpdate) {
        LinearLayout section = new LinearLayout(activity);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));

        if (!TextUtils.isEmpty(label)) {
            TextView lblTv = new TextView(activity);
            lblTv.setText(label);
            lblTv.setTextColor(p.textSecondary);
            lblTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            lblTv.setTypeface(mediumTf);
            lblTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            lblTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lblLp.bottomMargin = UiSheetComponents.dp(activity, 8);
            section.addView(lblTv, lblLp);
        }

        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        LinearLayout chipRow = new LinearLayout(activity);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        chipRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

        final TextView[] chipViews = new TextView[titles.length];
        final float chipR = UiSheetComponents.dp(activity, 14);

        for (int i = 0; i < titles.length; i++) {
            final int val = values[i];
            TextView chip = new TextView(activity);
            chip.setText(titles[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            chip.setTypeface(mediumTf);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setMinHeight(UiSheetComponents.dp(activity, 40));
            chip.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 9),
                    UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 9));

            chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, chipR));
            chip.setClipToOutline(true);
            UiDesign.attachPressScale(chip);

            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) cLp.setMarginStart(UiSheetComponents.dp(activity, 8));
            chipRow.addView(chip, cLp);

            chipViews[i] = chip;
            chip.setOnClickListener(v -> {
                if (getter.get() == val) return;
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                setter.set(val);
                onUpdate.run();
            });
        }

        scroll.addView(chipRow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        section.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(section, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return () -> {
            int cur = getter.get();
            for (int i = 0; i < chipViews.length; i++) {
                boolean selected = (values[i] == cur);
                chipViews[i].setTextColor(selected ? p.tokens.accentText : p.textSecondary);
                if (selected) {
                    GradientDrawable selBg = new GradientDrawable();
                    selBg.setCornerRadius(chipR);
                    selBg.setColor(p.accentSoft);
                    selBg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.8f)),
                            Color.argb(90, Color.red(p.accentBlue), Color.green(p.accentBlue), Color.blue(p.accentBlue)));
                    chipViews[i].setBackground(selBg);
                } else {
                    chipViews[i].setBackground(UiDesign.createPillDrawable(p, chipR));
                }
            }
        };
    }
}
