package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.QuickSetupPresets;
import com.magiii.televipnext.core.config.SettingsBackupManager;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.ui.DesignStudioSheet;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.ui.LiquidGlass;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.vault.VaultDatabase;
import com.magiii.televipnext.vault.VaultModels;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.util.List;
import java.util.Locale;

/**
 * Package-internal builders for top-level entry cards, quick-setup presets, standalone action cards,
 * and safe-mode banners rendered by {@link SettingsActivity}.
 */
final class SettingsEntryCardBuilder {

    private SettingsEntryCardBuilder() {}

    static LinearLayout buildQuickPresetsCard(SettingsActivity host, UiDesign.Palette p) {
        Activity hostAct = host.context instanceof Activity
                ? (Activity) host.context
                : Utils.getCurrentActivity();
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        LinearLayout card = host.createSurfaceCard(p);
        card.addView(UiSheetComponents.createSectionHeaderRow(
                hostAct, p, mediumTf,
                Translator.get(Keys.QuickPresetsSection),
                Color.rgb(52, 199, 89), UiDesign.ICON_PALETTE));

        UiSheetComponents.addCardHint(host.context, p, host.isRtl, card, Translator.get(Keys.QuickPresetsHint));

        LinearLayout btnRow = new LinearLayout(host.context);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutDirection(host.isRtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        btnRow.setPadding(host.dp(16), host.dp(2), host.dp(16), host.dp(14));

        TextView quietBtn = UiSheetComponents.createActionButton(
                host.context, p, mediumTf, Translator.get(Keys.QuickPresetQuietBtn), UiSheetComponents.BUTTON_SECONDARY);
        TextView privacyBtn = UiSheetComponents.createActionButton(
                host.context, p, mediumTf, Translator.get(Keys.QuickPresetPrivacyBtn), UiSheetComponents.BUTTON_PRIMARY);

        quietBtn.setOnClickListener(v -> confirmAndApplyQuickPreset(
                host, QuickSetupPresets.Preset.QUIET_AND_CLEAN, Translator.get(Keys.QuickPresetQuietBtn)));
        privacyBtn.setOnClickListener(v -> confirmAndApplyQuickPreset(
                host, QuickSetupPresets.Preset.PRIVACY_FORTRESS, Translator.get(Keys.QuickPresetPrivacyBtn)));

        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1.setMarginEnd(host.dp(8));
        btnRow.addView(quietBtn, b1);
        btnRow.addView(privacyBtn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(btnRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private static void confirmAndApplyQuickPreset(
            SettingsActivity host, QuickSetupPresets.Preset preset, String label) {
        new UiDialog.Builder(host.context)
                .setTitle(label)
                .setMessage(Translator.get(Keys.QuickPresetsHint))
                .setPositiveButton(Translator.get(Keys.SettingsBackupApplyBtn), () -> {
                    int applied = SettingsBackupManager.applyQuickPreset(preset);
                    if (applied > 0) {
                        host.onDesignChanged();
                        host.showFloatingToast(Translator.get(Keys.QuickPresetAppliedToast, label), 2200L);
                    }
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    static LinearLayout buildActionsCard(SettingsActivity host, List<ConfigItem> actions, UiDesign.Palette p) {
        LinearLayout card = host.createSurfaceCard(p);
        for (int i = 0; i < actions.size(); i++) {
            card.addView(SettingsRowBuilder.buildTextItemContainer(host, actions.get(i), p, i == 0));
        }
        return card;
    }

    private static TextView createEntryStatusPill(
            SettingsActivity host, UiDesign.Palette p, String text, int maxWidthDp) {
        TextView pill = new TextView(host.context);
        if (text != null) {
            pill.setText(text);
        }
        pill.setTextColor(p.tokens.accentText);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pill.setGravity(Gravity.CENTER);
        pill.setSingleLine(true);
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setMaxWidth(host.dp(maxWidthDp));
        pill.setMinHeight(host.dp(26));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(p.accentSoft);
        pillBg.setCornerRadius(host.dp(10));
        pill.setBackground(pillBg);
        pill.setPadding(host.dp(10), host.dp(4.5f), host.dp(10), host.dp(4.5f));
        return pill;
    }

    static LinearLayout buildSafeModeWarningBanner(SettingsActivity host, UiDesign.Palette p) {
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        LinearLayout card = new LinearLayout(host.context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(host.dp(16), host.dp(14), host.dp(16), host.dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(host.dp(p.cardRadiusDp));
        bg.setColor(p.restartBadgeBg);
        bg.setStroke(Math.max(1, host.dp(1f)), p.restartBadgeBorder);
        card.setBackground(bg);

        TextView titleTv = new TextView(host.context);
        titleTv.setText(Translator.get(Keys.SafeModeActiveTitle));
        titleTv.setTextColor(p.restartBadgeText);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        card.addView(titleTv);

        TextView descTv = new TextView(host.context);
        descTv.setText(Translator.get(Keys.SafeModeActiveDesc));
        descTv.setTextColor(p.textSecondary);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        descTv.setLineSpacing(host.dp(2f), 1.0f);
        descTv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
        descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = host.dp(4);
        card.addView(descTv, descLp);

        TextView btn = new TextView(host.context);
        btn.setText(Translator.get(Keys.SafeModeDisableRestartBtn));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(host.dp(14), host.dp(9), host.dp(14), host.dp(9));
        int fillColor = ContrastGuard.ensureContrast(p.tokens.warningOrange, Color.WHITE, ContrastGuard.MIN_TEXT_CONTRAST);
        btn.setTextColor(ContrastGuard.bestOnColor(fillColor));
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(fillColor);
        btnBg.setCornerRadius(host.dp(12));
        btn.setBackground(btnBg);
        btn.setOnClickListener(v -> {
            ConfigManager.setPauseTeleVipHooksEnabled(false);
            RestartTrampolineActivity.restartHost(Utils.getCurrentActivity());
        });
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btnLp.topMargin = host.dp(10);
        card.addView(btn, btnLp);
        return card;
    }

    static LinearLayout buildDesignStudioEntryCard(SettingsActivity host, UiDesign.Palette p) {
        DesignConfig.State cfg = DesignConfig.getState();
        SurfaceMaterial activeMaterial = cfg.resolveMaterial();
        AtmospherePack activePack = AtmosphereEngine.resolveActivePack();

        LinearLayout card = host.createSurfaceCard(p);
        LinearLayout row = createEntryRow(host, p);

        ImageView iconBadge = new ImageView(host.context);
        iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, p.accentBlue, host.dp(9), UiDesign.ICON_PALETTE, p.tokens.onAccentText));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(host.dp(34), host.dp(34));

        LinearLayout textCol = createEntryTextColumn(host);
        textCol.addView(createEntryTitle(host, p, Translator.get(Keys.DesignStudioTitle)));

        TextView subTv = createEntrySubtitle(host, p, DesignStudioSheet.formatEntrySubtitle(cfg, activePack));
        subTv.setMaxLines(2);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(subTv, createEntrySubtitleLp(host));

        LinearLayout trailingBox = new LinearLayout(host.context);
        trailingBox.setOrientation(LinearLayout.HORIZONTAL);
        trailingBox.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        trailingBox.setGravity(Gravity.CENTER_VERTICAL);

        TextView materialPill = createEntryStatusPill(host, p, Translator.get(activeMaterial.labelKey), 120);

        if (activePack.isActive()) {
            int packAccent = p.light ? activePack.accentLight : activePack.accentDark;
            ImageView packIv = new ImageView(host.context);
            packIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(activePack, packAccent));
            LinearLayout.LayoutParams pkLp = new LinearLayout.LayoutParams(host.dp(18), host.dp(18));
            if (host.isRtl) {
                pkLp.leftMargin = host.dp(6);
                trailingBox.addView(materialPill);
                trailingBox.addView(packIv, pkLp);
            } else {
                pkLp.rightMargin = host.dp(6);
                trailingBox.addView(packIv, pkLp);
                trailingBox.addView(materialPill);
            }
        } else {
            trailingBox.addView(materialPill);
        }

        assembleEntryRow(host, row, iconBadge, iconLp, textCol, trailingBox);
        row.setOnClickListener(v -> DesignStudioSheet.show(host.context, host::onDesignChanged));
        card.addView(row);
        return card;
    }

    static LinearLayout buildLiquidGlassEntryCard(SettingsActivity host, UiDesign.Palette p) {
        LinearLayout card = host.createSurfaceCard(p);
        LinearLayout row = createEntryRow(host, p);

        int glassBadgeBg = Color.rgb(14, 165, 233);
        ImageView iconBadge = new ImageView(host.context);
        iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, glassBadgeBg, host.dp(9), UiDesign.ICON_GLASS, ContrastGuard.bestOnColor(glassBadgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(host.dp(34), host.dp(34));

        LinearLayout textCol = createEntryTextColumn(host);
        textCol.addView(createEntryTitle(host, p, Translator.get(Keys.LiquidGlassSettings)));

        String subtitle = Translator.getOrDefault(Keys.LiquidGlass + "Desc", null);
        if (subtitle != null && !subtitle.isEmpty()) {
            textCol.addView(createEntrySubtitle(host, p, subtitle), createEntrySubtitleLp(host));
        }

        final ConfigItem glassItem = ConfigManager.liquidGlass;
        if (glassItem != null && glassItem.hasNativeEquivalent()) {
            host.nativeChipController.attachNativeHintChip(textCol, null, glassItem, glassItem.getNativeTarget(), p);
        }

        final TextView statusPill = createEntryStatusPill(host, p, null, 145);
        Runnable refreshStatus = () -> statusPill.setText(LiquidGlassSheet.resolveSummaryLabel());
        refreshStatus.run();
        host.rowUiSyncRunners.put(Keys.LiquidGlass, refreshStatus);

        assembleEntryRow(host, row, iconBadge, iconLp, textCol, statusPill);

        row.setOnClickListener(v -> LiquidGlassSheet.show(host.context, p, () -> {
            refreshStatus.run();
            if (glassItem != null) {
                if (LiquidGlass.hasActiveOverride(LiquidGlass.getMode(), LiquidGlass.isDefaultTuning())) {
                    host.nativeChipController.onTeleVipItemEnabled(glassItem);
                } else {
                    host.nativeChipController.refreshNativeChipStates();
                }
            }
            host.updateHeaderRestartIndicator();
        }));
        card.addView(row);
        return card;
    }

    static LinearLayout buildVaultEntryCard(SettingsActivity host, UiDesign.Palette p) {
        LinearLayout card = host.createSurfaceCard(p);
        LinearLayout row = createEntryRow(host, p);

        int vaultBadgeBg = Color.rgb(124, 77, 255);
        ImageView iconBadge = new ImageView(host.context);
        iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, vaultBadgeBg, host.dp(9), UiDesign.ICON_VAULT, ContrastGuard.bestOnColor(vaultBadgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(host.dp(34), host.dp(34));

        LinearLayout textCol = createEntryTextColumn(host);
        textCol.addView(createEntryTitle(host, p, Translator.get(Keys.VaultTitle)));

        final TextView subTv = createEntrySubtitle(host, p, Translator.get(Keys.VaultSubtitle));
        textCol.addView(subTv, createEntrySubtitleLp(host));

        TextView openPill = createEntryStatusPill(host, p, Translator.get(Keys.VaultOpenBtn), 135);
        assembleEntryRow(host, row, iconBadge, iconLp, textCol, openPill);

        final Runnable refreshSummary = () -> {
            final int account = UserConfig.getSelectedAccount();
            MessageStorage.getStorage().post(() -> {
                VaultDatabase db = VaultDatabase.getInstance();
                if (db == null) return;
                final VaultModels.VaultStats st = db.getStats(account, HiddenChatsSession.getConcealedDialogs(account));
                host.uiHandler.post(() -> {
                    if (!host.isViewAttached() || !subTv.isAttachedToWindow()) return;
                    if (st.totalItems() > 0) {
                        subTv.setText(String.format(Locale.getDefault(),
                                Translator.get(Keys.VaultCardSummaryFormat),
                                st.deletedCount, st.editedMessageCount, VaultSheet.formatSize(st.totalBytes())));
                    } else {
                        subTv.setText(Translator.get(Keys.VaultSubtitle));
                    }
                });
            });
        };
        refreshSummary.run();

        row.setOnClickListener(v -> VaultSheet.show(host.context, p, refreshSummary));
        card.addView(row);
        return card;
    }

    static LinearLayout buildSettingsBackupEntryCard(SettingsActivity host, UiDesign.Palette p) {
        LinearLayout card = host.createSurfaceCard(p);
        LinearLayout row = createEntryRow(host, p);

        int backupBadgeBg = Color.rgb(14, 165, 233);
        ImageView iconBadge = new ImageView(host.context);
        iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, backupBadgeBg, host.dp(9), UiDesign.ICON_BACKUP, ContrastGuard.bestOnColor(backupBadgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(host.dp(34), host.dp(34));

        LinearLayout textCol = createEntryTextColumn(host);
        textCol.addView(createEntryTitle(host, p, Translator.get(Keys.SettingsBackupTitle)));
        textCol.addView(createEntrySubtitle(host, p, Translator.get(Keys.SettingsBackupSubtitle)), createEntrySubtitleLp(host));

        TextView openPill = createEntryStatusPill(host, p, Translator.get(Keys.VaultOpenBtn), 135);
        assembleEntryRow(host, row, iconBadge, iconLp, textCol, openPill);

        row.setOnClickListener(v -> SettingsBackupSheet.show(host.context, p, host::onDesignChanged));
        card.addView(row);
        return card;
    }

    static LinearLayout buildAiPlatformEntryCard(SettingsActivity host, UiDesign.Palette p) {
        LinearLayout card = host.createSurfaceCard(p);
        LinearLayout row = createEntryRow(host, p);

        int aiBadgeBg = Color.rgb(124, 77, 255);
        ImageView iconBadge = new ImageView(host.context);
        iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, aiBadgeBg, host.dp(9), UiDesign.ICON_SPARKLES, ContrastGuard.bestOnColor(aiBadgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(host.dp(34), host.dp(34));

        LinearLayout textCol = createEntryTextColumn(host);
        textCol.addView(createEntryTitle(host, p, Translator.get(Keys.AiPlatform)));
        textCol.addView(createEntrySubtitle(host, p, Translator.get(Keys.AiPlatformDesc)), createEntrySubtitleLp(host));

        final TextView statusPill = createEntryStatusPill(host, p, null, 135);
        Runnable refreshStatus = () -> statusPill.setText(AiConfig.formatSummaryLabel(
                AiConfig.getState(), Translator.get(Keys.VaultOpenBtn)));
        refreshStatus.run();

        assembleEntryRow(host, row, iconBadge, iconLp, textCol, statusPill);
        row.setOnClickListener(v -> AiPlatformSheet.show(host.context, p, refreshStatus));
        card.addView(row);
        return card;
    }

    private static LinearLayout createEntryRow(SettingsActivity host, UiDesign.Palette p) {
        LinearLayout row = new LinearLayout(host.context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(host.dp(16), host.dp(14), host.dp(16), host.dp(14));
        row.setMinimumHeight(host.dp(60));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        return row;
    }

    private static LinearLayout createEntryTextColumn(SettingsActivity host) {
        LinearLayout textCol = new LinearLayout(host.context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
        return textCol;
    }

    private static TextView createEntryTitle(SettingsActivity host, UiDesign.Palette p, String text) {
        TextView titleTv = new TextView(host.context);
        titleTv.setText(text);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return titleTv;
    }

    private static TextView createEntrySubtitle(SettingsActivity host, UiDesign.Palette p, String text) {
        TextView subTv = new TextView(host.context);
        subTv.setText(text);
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        subTv.setLineSpacing(host.dp(2f), 1.0f);
        subTv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return subTv;
    }

    private static LinearLayout.LayoutParams createEntrySubtitleLp(SettingsActivity host) {
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = host.dp(2f);
        return subLp;
    }

    private static void assembleEntryRow(
            SettingsActivity host,
            LinearLayout row,
            ImageView iconBadge,
            LinearLayout.LayoutParams iconLp,
            LinearLayout textCol,
            View trailingView) {
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams trailLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (host.isRtl) {
            trailLp.rightMargin = host.dp(12);
            iconLp.leftMargin = host.dp(14);
            row.addView(trailingView, trailLp);
            row.addView(textCol, textLp);
            row.addView(iconBadge, iconLp);
        } else {
            iconLp.rightMargin = host.dp(14);
            trailLp.leftMargin = host.dp(10);
            row.addView(iconBadge, iconLp);
            row.addView(textCol, textLp);
            row.addView(trailingView, trailLp);
        }
    }
}
