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
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.ui.DesignStudioSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultModels;
import com.magiii.televipnext.features.vault.ui.VaultSheet;
import com.magiii.televipnext.settings.SettingsDeepLinkHooks;
import com.magiii.televipnext.settings.SettingsScreenSchema;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.ui.RestartTrampolineActivity;

/**
 * Unified schema-driven builder for all top-level Settings entry cards and the Safe Mode banner.
 */
final class SettingsEntryCardBuilder {

    private SettingsEntryCardBuilder() {}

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

    /**
     * Builds any schema-declared {@link SettingsScreenSchema.EntryCardBlock} through one shared
     * path: icon badge, localized title/subtitle, optional native hint chip, status pill from
     * {@link SettingsSheetRouter}, long-press deep link, and automatic Search registration.
     */
    static LinearLayout buildEntryCard(
            SettingsActivity host,
            SettingsScreenSchema.EntryCardBlock block,
            UiDesign.Palette p) {
        final String sheetId = block.sheetId;
        final String title = Translator.get(sheetId);
        final boolean isDesignStudio = Keys.DesignStudio.equals(sheetId);
        final boolean isVault = Keys.Vault.equals(sheetId);

        LinearLayout card = host.createSurfaceCard(p);
        LinearLayout row = createEntryRow(host, p);

        int badgeBg = block.badgeColorRgb != 0 ? block.badgeColorRgb : p.accentBlue;
        int badgeFg = block.badgeColorRgb != 0 ? ContrastGuard.bestOnColor(badgeBg) : p.tokens.onAccentText;
        ImageView iconBadge = new ImageView(host.context);
        iconBadge.setImageDrawable(UiDesign.badgeDrawable(
                p, badgeBg, host.dp(9), SettingsSheetRouter.toVectorIcon(block.icon), badgeFg));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(host.dp(34), host.dp(34));

        LinearLayout textCol = createEntryTextColumn(host);
        textCol.addView(createEntryTitle(host, p, title));

        AtmospherePack activePack = isDesignStudio ? AtmosphereEngine.resolveActivePack() : null;
        String subtitle = isDesignStudio
                ? DesignStudioSheet.formatEntrySubtitle(DesignConfig.getState(), activePack)
                : Translator.getOrDefault(block.subtitleKey, null);
        final TextView subTv;
        if (subtitle != null && !subtitle.isEmpty()) {
            subTv = createEntrySubtitle(host, p, subtitle);
            if (isDesignStudio) {
                subTv.setMaxLines(2);
                subTv.setEllipsize(TextUtils.TruncateAt.END);
            }
            textCol.addView(subTv, createEntrySubtitleLp(host));
        } else {
            subTv = null;
        }

        final ConfigItem backedItem = ConfigManager.getItem(sheetId);
        if (backedItem != null && backedItem.hasNativeEquivalent()) {
            host.nativeChipController.attachNativeHintChip(
                    textCol, null, backedItem, backedItem.getNativeTarget(), p);
        }

        int pillMaxWidth = isDesignStudio ? 120 : (Keys.LiquidGlass.equals(sheetId) ? 145 : 135);
        final TextView statusPill = createEntryStatusPill(
                host, p, SettingsSheetRouter.resolveSummaryLabel(host.context, sheetId), pillMaxWidth);

        View trailingView = buildTrailingView(host, p, statusPill, activePack);
        assembleEntryRow(host, row, iconBadge, iconLp, textCol, trailingView);

        final Runnable vaultRefresh = (isVault && subTv != null)
                ? attachVaultSubtitleStats(host, subTv, block.subtitleKey)
                : null;

        final Runnable refreshPill = () -> {
            String next = SettingsSheetRouter.resolveSummaryLabel(host.context, sheetId);
            if (next != null && !next.isEmpty()) {
                statusPill.setText(next);
            }
        };
        host.rowUiSyncRunners.put(sheetId, refreshPill);

        final Runnable openSheet = () -> SettingsSheetRouter.openSheet(
                host.context, sheetId, backedItem, p, new SettingsSheetRouter.HostCallbacks() {
                    @Override
                    public void onLabelChanged(String newLabel) {
                        if (newLabel != null) {
                            statusPill.setText(newLabel);
                        } else if (vaultRefresh != null) {
                            vaultRefresh.run();
                        }
                    }

                    @Override
                    public void onDesignChanged() {
                        host.onDesignChanged();
                    }

                    @Override
                    public void onRebuildRequested() {
                        host.rebuildUi();
                    }

                    @Override
                    public void onShowToast(String message, long durationMs) {
                        host.showFloatingToast(message, durationMs);
                    }

                    @Override
                    public void onNativeItemEnabled(ConfigItem target) {
                        host.nativeChipController.onTeleVipItemEnabled(target);
                    }

                    @Override
                    public void onRefreshNativeChips() {
                        host.nativeChipController.refreshNativeChipStates();
                    }
                });

        row.setOnClickListener(v -> openSheet.run());
        host.searchController.registerSheetOpenRunner(sheetId, openSheet);
        SettingsDeepLinkHooks.attachCopyLongClick(
                row, host.context, sheetId, title,
                msg -> host.showFloatingToast(msg, 2100L));
        card.addView(row);

        String searchSubtitle = Translator.getOrDefault(block.subtitleKey, subtitle);
        host.searchController.registerSearchEntry(
                sheetId, card, title, searchSubtitle, null,
                SettingsSheetRouter.resolveExtraSearchTerms(sheetId));
        return card;
    }

    private static View buildTrailingView(
            SettingsActivity host,
            UiDesign.Palette p,
            TextView statusPill,
            AtmospherePack activePack) {
        if (activePack == null || !activePack.isActive()) {
            return statusPill;
        }
        LinearLayout trailingBox = new LinearLayout(host.context);
        trailingBox.setOrientation(LinearLayout.HORIZONTAL);
        trailingBox.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        trailingBox.setGravity(Gravity.CENTER_VERTICAL);

        int packAccent = p.light ? activePack.accentLight : activePack.accentDark;
        ImageView packIv = new ImageView(host.context);
        packIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(activePack, packAccent));
        LinearLayout.LayoutParams pkLp = new LinearLayout.LayoutParams(host.dp(18), host.dp(18));
        if (host.isRtl) {
            pkLp.leftMargin = host.dp(6);
            trailingBox.addView(statusPill);
            trailingBox.addView(packIv, pkLp);
        } else {
            pkLp.rightMargin = host.dp(6);
            trailingBox.addView(packIv, pkLp);
            trailingBox.addView(statusPill);
        }
        return trailingBox;
    }

    private static Runnable attachVaultSubtitleStats(
            SettingsActivity host, TextView subTv, String fallbackSubtitleKey) {
        final Runnable refreshSummary = () -> {
            final int account = UserConfig.getSelectedAccount();
            ModuleStorage.getStorage().post(() -> {
                VaultDatabase db = VaultDatabase.getInstance();
                if (db == null) return;
                final VaultModels.VaultStats st = db.getStats(
                        account, HiddenChatsSession.getConcealedDialogs(account));
                MainThread.post(() -> {
                    if (!host.isViewAttached() || !subTv.isAttachedToWindow()) return;
                    if (st.totalItems() > 0) {
                        subTv.setText(Translator.get(Keys.VaultCardSummaryFormat,
                                st.deletedCount, st.editedMessageCount, VaultSheet.formatSize(st.totalBytes())));
                    } else {
                        subTv.setText(Translator.get(fallbackSubtitleKey));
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
            public void onViewDetachedFromWindow(View v) {}
        });
        if (subTv.isAttachedToWindow()) {
            refreshSummary.run();
        }
        return refreshSummary;
    }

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
