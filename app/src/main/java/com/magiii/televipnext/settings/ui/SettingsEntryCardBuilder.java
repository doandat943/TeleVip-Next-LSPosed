package com.magiii.televipnext.settings.ui;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.ui.DesignStudioSheet;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.chats.export.FullAccountHistoryExporter;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultModels;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.features.ai.ui.AiSettingsSheet;
import com.magiii.televipnext.settings.sheets.LiquidGlassSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.features.vault.ui.VaultSheet;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.settings.SettingsDeepLinkHooks;
import com.magiii.televipnext.settings.SettingsSheetNavigationHost;
/**
 * Package-internal builders for top-level entry cards and safe-mode banners
 * rendered by {@link SettingsActivity}.
 */
final class SettingsEntryCardBuilder {

    private SettingsEntryCardBuilder() {}

    private static TextView createEntryStatusPill(
            SettingsActivity host, UiDesign.Palette p, String text, int maxWidthDp) {
        TextView pill = new TextView(host.context);
        if (text != null) {
            pill.setText(text);
        }
        pill.setTextColor(p.tokens.accentText);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        pill.setTypeface(AndroidHelpers.mediumTypeface());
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
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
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
        iconBadge.setImageDrawable(UiDesign.badgeDrawable(
                p, p.accentBlue, host.dp(9), UiVectorIcons.ICON_PALETTE, p.tokens.onAccentText));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(host.dp(34), host.dp(34));

        LinearLayout textCol = createEntryTextColumn(host);
        textCol.addView(createEntryTitle(host, p, Translator.get(Keys.DesignStudio)));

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
        Runnable openSheet = () -> SettingsSheetNavigationHost.runInSheetScope(
                Keys.DesignStudio, null,
                () -> DesignStudioSheet.show(host.context, host::onDesignChanged));
        row.setOnClickListener(v -> openSheet.run());
        host.searchController.registerSheetOpenRunner(Keys.DesignStudio, openSheet);
        SettingsDeepLinkHooks.attachCopyLongClick(
                row, host.context, Keys.DesignStudio, Translator.get(Keys.DesignStudio),
                msg -> host.showFloatingToast(msg, 2100L));
        card.addView(row);
        return card;
    }

    static LinearLayout buildLiquidGlassEntryCard(SettingsActivity host, UiDesign.Palette p) {
        LinearLayout card = host.createSurfaceCard(p);
        LinearLayout row = createEntryRow(host, p);

        int glassBadgeBg = Color.rgb(14, 165, 233);
        ImageView iconBadge = new ImageView(host.context);
        iconBadge.setImageDrawable(UiDesign.badgeDrawable(
                p, glassBadgeBg, host.dp(9), UiVectorIcons.ICON_GLASS, ContrastGuard.bestOnColor(glassBadgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(host.dp(34), host.dp(34));

        LinearLayout textCol = createEntryTextColumn(host);
        textCol.addView(createEntryTitle(host, p, Translator.get(Keys.LiquidGlass)));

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

        Runnable openSheet = () -> SettingsSheetNavigationHost.runInSheetScope(
                Keys.LiquidGlass, null,
                () -> LiquidGlassSheet.show(host.context, p, () -> {
                    refreshStatus.run();
                    if (glassItem != null) {
                        if (LiquidGlass.hasActiveOverride(LiquidGlass.getMode(), LiquidGlass.isDefaultTuning())) {
                            host.nativeChipController.onTeleVipItemEnabled(glassItem);
                        } else {
                            host.nativeChipController.refreshNativeChipStates();
                        }
                    }
                }));
        row.setOnClickListener(v -> openSheet.run());
        host.searchController.registerSheetOpenRunner(Keys.LiquidGlass, openSheet);
        SettingsDeepLinkHooks.attachCopyLongClick(
                row, host.context, Keys.LiquidGlass, Translator.get(Keys.LiquidGlass),
                msg -> host.showFloatingToast(msg, 2100L));
        card.addView(row);
        return card;
    }

    static LinearLayout buildVaultEntryCard(SettingsActivity host, UiDesign.Palette p) {
        LinearLayout card = host.createSurfaceCard(p);
        LinearLayout row = createEntryRow(host, p);

        int vaultBadgeBg = Color.rgb(124, 77, 255);
        ImageView iconBadge = new ImageView(host.context);
        iconBadge.setImageDrawable(UiDesign.badgeDrawable(
                p, vaultBadgeBg, host.dp(9), UiVectorIcons.ICON_VAULT, ContrastGuard.bestOnColor(vaultBadgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(host.dp(34), host.dp(34));

        LinearLayout textCol = createEntryTextColumn(host);
        textCol.addView(createEntryTitle(host, p, Translator.get(Keys.Vault)));

        final TextView subTv = createEntrySubtitle(host, p, Translator.get(Keys.VaultSubtitle));
        textCol.addView(subTv, createEntrySubtitleLp(host));

        TextView openPill = createEntryStatusPill(host, p, Translator.get(Keys.VaultOpenBtn), 135);
        assembleEntryRow(host, row, iconBadge, iconLp, textCol, openPill);

        final Runnable refreshSummary = () -> {
            final int account = UserConfig.getSelectedAccount();
            ModuleStorage.getStorage().post(() -> {
                VaultDatabase db = VaultDatabase.getInstance();
                if (db == null) return;
                final VaultModels.VaultStats st = db.getStats(account, HiddenChatsSession.getConcealedDialogs(account));
                MainThread.post(() -> {
                    if (!host.isViewAttached() || !subTv.isAttachedToWindow()) return;
                    if (st.totalItems() > 0) {
                        subTv.setText(Translator.get(Keys.VaultCardSummaryFormat,
                                st.deletedCount, st.editedMessageCount, VaultSheet.formatSize(st.totalBytes())));
                    } else {
                        subTv.setText(Translator.get(Keys.VaultSubtitle));
                    }
                });
            });
        };
        subTv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                refreshSummary.run();
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
            }
        });
        if (subTv.isAttachedToWindow()) {
            refreshSummary.run();
        }

        Runnable openSheet = () -> SettingsSheetNavigationHost.runInSheetScope(
                Keys.Vault, null,
                () -> VaultSheet.show(host.context, p, refreshSummary));
        row.setOnClickListener(v -> openSheet.run());
        host.searchController.registerSheetOpenRunner(Keys.Vault, openSheet);
        SettingsDeepLinkHooks.attachCopyLongClick(
                row, host.context, Keys.Vault, Translator.get(Keys.Vault),
                msg -> host.showFloatingToast(msg, 2100L));
        card.addView(row);
        return card;
    }

    static LinearLayout buildFullExportEntryCard(SettingsActivity host, UiDesign.Palette p) {
        return buildSimpleActionEntryCard(
                host, p,
                Keys.FullExport,
                Color.rgb(16, 185, 129),
                UiVectorIcons.ICON_MESSAGES,
                Translator.get(Keys.FullExport),
                Translator.get(Keys.FullExportSubtitle),
                Translator.get(Keys.VaultOpenBtn),
                v -> FullAccountHistoryExporter.showFullExportSheet(host.context));
    }

    static LinearLayout buildSettingsBackupEntryCard(SettingsActivity host, UiDesign.Palette p) {
        return buildSimpleActionEntryCard(
                host, p,
                Keys.BackupRestore,
                Color.rgb(14, 165, 233),
                UiVectorIcons.ICON_BACKUP,
                Translator.get(Keys.BackupRestore),
                Translator.get(Keys.SettingsBackupSubtitle),
                Translator.get(Keys.VaultOpenBtn),
                v -> host.openSettingsBackupSheet(p));
    }

    private static LinearLayout buildSimpleActionEntryCard(
            SettingsActivity host,
            UiDesign.Palette p,
            String settingKey,
            int badgeBg,
            int iconType,
            String title,
            String subtitle,
            String pillLabel,
            View.OnClickListener onClick) {
        LinearLayout card = host.createSurfaceCard(p);
        LinearLayout row = createEntryRow(host, p);

        ImageView iconBadge = new ImageView(host.context);
        iconBadge.setImageDrawable(UiDesign.badgeDrawable(
                p, badgeBg, host.dp(9), iconType, ContrastGuard.bestOnColor(badgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(host.dp(34), host.dp(34));

        LinearLayout textCol = createEntryTextColumn(host);
        textCol.addView(createEntryTitle(host, p, title));
        textCol.addView(createEntrySubtitle(host, p, subtitle), createEntrySubtitleLp(host));

        TextView openPill = createEntryStatusPill(host, p, pillLabel, 135);
        assembleEntryRow(host, row, iconBadge, iconLp, textCol, openPill);

        Runnable openSheet = () -> SettingsSheetNavigationHost.runInSheetScope(
                settingKey, null, () -> onClick.onClick(row));
        row.setOnClickListener(v -> openSheet.run());
        host.searchController.registerSheetOpenRunner(settingKey, openSheet);
        SettingsDeepLinkHooks.attachCopyLongClick(
                row, host.context, settingKey, title,
                msg -> host.showFloatingToast(msg, 2100L));
        card.addView(row);
        return card;
    }

    static LinearLayout buildAiPlatformEntryCard(SettingsActivity host, UiDesign.Palette p) {
        LinearLayout card = host.createSurfaceCard(p);
        LinearLayout row = createEntryRow(host, p);

        int aiBadgeBg = Color.rgb(124, 77, 255);
        ImageView iconBadge = new ImageView(host.context);
        iconBadge.setImageDrawable(UiDesign.badgeDrawable(
                p, aiBadgeBg, host.dp(9), UiVectorIcons.ICON_SPARKLES, ContrastGuard.bestOnColor(aiBadgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(host.dp(34), host.dp(34));

        LinearLayout textCol = createEntryTextColumn(host);
        textCol.addView(createEntryTitle(host, p, Translator.get(Keys.AiSettings)));
        textCol.addView(createEntrySubtitle(host, p, Translator.get(Keys.AiSettingsDesc)), createEntrySubtitleLp(host));

        final TextView statusPill = createEntryStatusPill(host, p, null, 135);
        Runnable refreshStatus = () -> statusPill.setText(AiConfig.formatSummaryLabel(
                AiConfig.getState(), Translator.get(Keys.VaultOpenBtn)));
        refreshStatus.run();

        assembleEntryRow(host, row, iconBadge, iconLp, textCol, statusPill);
        Runnable openSheet = () -> SettingsSheetNavigationHost.runInSheetScope(
                Keys.AiSettings, null,
                () -> AiSettingsSheet.show(host.context, p, refreshStatus));
        row.setOnClickListener(v -> openSheet.run());
        host.searchController.registerSheetOpenRunner(Keys.AiSettings, openSheet);
        SettingsDeepLinkHooks.attachCopyLongClick(
                row, host.context, Keys.AiSettings, Translator.get(Keys.AiSettings),
                msg -> host.showFloatingToast(msg, 2100L));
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
        titleTv.setTypeface(AndroidHelpers.mediumTypeface());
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
