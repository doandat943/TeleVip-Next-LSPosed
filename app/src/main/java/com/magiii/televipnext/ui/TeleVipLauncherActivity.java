package com.magiii.televipnext.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.BuildConfig;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
/**
 * Standalone module launcher &amp; Safe Mode recovery dashboard.
 * Allows opening TeleVip Next settings directly inside any installed Telegram client or
 * cold-launching a client into Safe Mode (hooks paused) to recover from crashes or conflicts.
 */
public class TeleVipLauncherActivity extends Activity {

    private final ExecutorService clientQueryExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TeleVipNext-LauncherQuery");
        t.setDaemon(true);
        return t;
    });

    private LinearLayout clientsContainer;
    private Switch iconToggleSwitch;
    private AlertDialog hideIconDialog;
    private int refreshGeneration = 0;
    private boolean darkTheme;
    private boolean rtl;

    private int colorBg;
    private int colorCard;
    private int colorCardStroke;
    private int colorTextPrimary;
    private int colorTextSecondary;
    private int colorAccent;
    private int colorAccentSoft;
    private int colorWarning;
    private int colorWarningSoft;
    private int colorNeutralSoft;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        resolveThemeColors();
        rtl = Translator.isRtl();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(colorBg);
        root.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setClipToPadding(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(24));

        content.addView(buildHeroCard(), marginLp(0, 0, 0, dp(16)));

        TextView sectionLabel = new TextView(this);
        sectionLabel.setText(Translator.get(Keys.LauncherInstalledClients));
        sectionLabel.setTextColor(colorAccent);
        sectionLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        sectionLabel.setTypeface(AndroidHelpers.mediumTypeface());
        sectionLabel.setPadding(dp(4), 0, dp(4), dp(8));
        content.addView(sectionLabel);

        clientsContainer = new LinearLayout(this);
        clientsContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(clientsContainer, marginLp(0, 0, 0, dp(14)));

        content.addView(buildLauncherIconCard(), marginLp(0, 0, 0, dp(14)));

        TextView tipTv = new TextView(this);
        tipTv.setText(Translator.get(Keys.LauncherLspTip));
        tipTv.setTextColor(colorTextSecondary);
        tipTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tipTv.setLineSpacing(dp(2f), 1f);
        tipTv.setPadding(dp(6), 0, dp(6), dp(8));
        content.addView(tipTv);

        scrollView.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scrollView.setOnApplyWindowInsetsListener((v, insets) -> {
            int left = 0;
            int top = 0;
            int right = 0;
            int bottom = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                left = sys.left;
                top = sys.top;
                right = sys.right;
                bottom = sys.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(left, top, right, bottom);
            return insets;
        });

        setContentView(root);
        configureSystemBars();
        scrollView.requestApplyInsets();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshClientList();
        syncLauncherSwitchState();
    }

    @Override
    protected void onDestroy() {
        refreshGeneration++;
        if (hideIconDialog != null) {
            try {
                if (hideIconDialog.isShowing()) {
                    hideIconDialog.dismiss();
                }
            } catch (Throwable ignored) {}
            hideIconDialog = null;
        }
        clientQueryExecutor.shutdownNow();
        super.onDestroy();
    }

    private void resolveThemeColors() {
        int nightMask = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        darkTheme = (nightMask == Configuration.UI_MODE_NIGHT_YES);
        if (darkTheme) {
            colorBg = Color.rgb(16, 19, 24);
            colorCard = Color.rgb(26, 31, 39);
            colorCardStroke = Color.argb(44, 255, 255, 255);
            colorTextPrimary = Color.rgb(240, 244, 248);
            colorTextSecondary = Color.rgb(162, 173, 187);
            colorAccent = Color.rgb(96, 165, 250);
            colorAccentSoft = Color.argb(42, 96, 165, 250);
            colorWarning = Color.rgb(251, 191, 36);
            colorWarningSoft = Color.argb(40, 251, 191, 36);
            colorNeutralSoft = Color.argb(34, 255, 255, 255);
        } else {
            colorBg = Color.rgb(244, 246, 250);
            colorCard = Color.WHITE;
            colorCardStroke = Color.argb(26, 15, 23, 42);
            colorTextPrimary = Color.rgb(18, 24, 38);
            colorTextSecondary = Color.rgb(90, 102, 120);
            colorAccent = Color.rgb(37, 99, 235);
            colorAccentSoft = Color.argb(26, 37, 99, 235);
            colorWarning = Color.rgb(217, 119, 6);
            colorWarningSoft = Color.argb(28, 217, 119, 6);
            colorNeutralSoft = Color.argb(18, 15, 23, 42);
        }
    }

    private void configureSystemBars() {
        if (getWindow() == null) return;
        if (Build.VERSION.SDK_INT < 35) {
            getWindow().setStatusBarColor(colorBg);
            getWindow().setNavigationBarColor(colorBg);
        }
        if (Build.VERSION.SDK_INT >= 30 && getWindow().peekDecorView() != null) {
            try {
                WindowInsetsController controller = getWindow().getInsetsController();
                if (controller != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    controller.setSystemBarsAppearance(darkTheme ? 0 : mask, mask);
                }
            } catch (Throwable ignored) {}
        } else if (getWindow().peekDecorView() != null) {
            try {
                View decor = getWindow().getDecorView();
                int flags = decor.getSystemUiVisibility();
                int lightMask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                decor.setSystemUiVisibility(darkTheme ? (flags & ~lightMask) : (flags | lightMask));
            } catch (Throwable ignored) {}
        }
    }

    private LinearLayout buildHeroCard() {
        LinearLayout card = createCard(dp(18));

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView iconIv = new ImageView(this);
        try {
            iconIv.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        } catch (Throwable ignored) {}
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        iconLp.setMarginEnd(dp(14));
        headerRow.addView(iconIv, iconLp);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout nameBadgeRow = new LinearLayout(this);
        nameBadgeRow.setOrientation(LinearLayout.HORIZONTAL);
        nameBadgeRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView nameTv = new TextView(this);
        nameTv.setText("TeleVip Next");
        nameTv.setTextColor(colorTextPrimary);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        nameTv.setTypeface(AndroidHelpers.mediumBoldTypeface());
        nameBadgeRow.addView(nameTv);

        TextView verPill = new TextView(this);
        String verText = "v" + BuildConfig.VERSION_NAME + (BuildConfig.IS_DEV_BUILD ? " DEV" : "");
        verPill.setText(verText);
        verPill.setTextColor(colorAccent);
        verPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        verPill.setTypeface(AndroidHelpers.mediumBoldTypeface());
        verPill.setPadding(dp(8), dp(3), dp(8), dp(3));
        verPill.setBackground(createPillDrawable(colorAccentSoft, 0, dp(8)));
        LinearLayout.LayoutParams verLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        verLp.setMarginStart(dp(8));
        nameBadgeRow.addView(verPill, verLp);

        titleCol.addView(nameBadgeRow);

        TextView subTv = new TextView(this);
        subTv.setText(Translator.get(Keys.LauncherSubtitle));
        subTv.setTextColor(colorTextSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        subTv.setLineSpacing(dp(2f), 1f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        titleCol.addView(subTv, subLp);

        headerRow.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(headerRow);
        return card;
    }

    private static final class ClientRowData {
        final TeleVipLauncherContract.ClientEntry entry;
        final Drawable icon;

        ClientRowData(TeleVipLauncherContract.ClientEntry entry, Drawable icon) {
            this.entry = entry;
            this.icon = icon;
        }
    }

    private void refreshClientList() {
        if (clientsContainer == null) return;
        final int gen = ++refreshGeneration;
        clientQueryExecutor.execute(() -> {
            List<TeleVipLauncherContract.ClientEntry> installed = queryInstalledClients();
            PackageManager pm = getPackageManager();
            List<ClientRowData> rows = new ArrayList<>(installed.size());
            for (TeleVipLauncherContract.ClientEntry entry : installed) {
                Drawable icon = null;
                try {
                    icon = pm.getApplicationIcon(entry.packageName);
                } catch (Throwable ignored) {}
                rows.add(new ClientRowData(entry, icon));
            }
            MainThread.post(() -> {
                if (isFinishing() || isDestroyed() || gen != refreshGeneration || clientsContainer == null) {
                    return;
                }
                clientsContainer.removeAllViews();
                if (rows.isEmpty()) {
                    clientsContainer.addView(buildEmptyClientsCard());
                    return;
                }
                for (int i = 0; i < rows.size(); i++) {
                    ClientRowData rowData = rows.get(i);
                    View card = buildClientCard(rowData.entry, rowData.icon);
                    LinearLayout.LayoutParams lp = marginLp(0, 0, 0, i == rows.size() - 1 ? 0 : dp(12));
                    clientsContainer.addView(card, lp);
                }
            });
        });
    }

    private List<TeleVipLauncherContract.ClientEntry> queryInstalledClients() {
        PackageManager pm = getPackageManager();
        List<TeleVipLauncherContract.ClientEntry> found = new ArrayList<>();
        for (ClientManager.Client c : ClientManager.Client.values()) {
            String pkg = c.getPackageName();
            if (pm.getLaunchIntentForPackage(pkg) == null) {
                continue;
            }
            String version = "";
            try {
                PackageInfo pi = pm.getPackageInfo(pkg, 0);
                if (pi != null && pi.versionName != null) {
                    version = pi.versionName;
                }
            } catch (Throwable ignored) {}
            found.add(new TeleVipLauncherContract.ClientEntry(
                    pkg, c.getDisplayName(), c.getVariantTag(), c.isOfficial(), version));
        }
        return TeleVipLauncherContract.sortClients(found);
    }

    private View buildClientCard(TeleVipLauncherContract.ClientEntry entry, Drawable appIconDrawable) {
        LinearLayout card = createCard(dp(16));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView appIcon = new ImageView(this);
        if (appIconDrawable != null) {
            appIcon.setImageDrawable(appIconDrawable);
        }
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        iconLp.setMarginEnd(dp(12));
        topRow.addView(appIcon, iconLp);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);

        String title = TeleVipLauncherContract.formatClientDisplayTitle(entry.displayName, entry.variantTag);
        TextView titleTv = new TextView(this);
        titleTv.setText(title);
        titleTv.setTextColor(colorTextPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        titleTv.setTypeface(AndroidHelpers.mediumTypeface());
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        infoCol.addView(titleTv);

        String meta = entry.installedVersionName.isEmpty()
                ? entry.packageName
                : entry.packageName + " · v" + entry.installedVersionName;
        TextView metaTv = new TextView(this);
        metaTv.setText(meta);
        metaTv.setTextColor(colorTextSecondary);
        metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        metaTv.setSingleLine(true);
        metaTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = dp(2);
        infoCol.addView(metaTv, metaLp);

        topRow.addView(infoCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(topRow);

        TextView primaryBtn = createActionButton(
                Translator.get(Keys.LauncherOpenSettingsBtn),
                Color.WHITE,
                colorAccent,
                0);
        primaryBtn.setOnClickListener(v -> launchClient(entry, title, TeleVipLauncherContract.ACTION_OPEN_SETTINGS));
        card.addView(primaryBtn, marginLp(0, dp(12), 0, 0));

        LinearLayout recoveryRow = new LinearLayout(this);
        recoveryRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView safeBtn = createActionButton(
                Translator.get(Keys.LauncherSafeModeBtn),
                colorWarning,
                colorWarningSoft,
                colorWarning);
        safeBtn.setOnClickListener(v -> launchClient(entry, title, TeleVipLauncherContract.ACTION_ENABLE_SAFE_MODE));

        TextView exitSafeBtn = createActionButton(
                Translator.get(Keys.LauncherNormalModeBtn),
                colorTextPrimary,
                colorNeutralSoft,
                colorCardStroke);
        exitSafeBtn.setOnClickListener(v -> launchClient(entry, title, TeleVipLauncherContract.ACTION_DISABLE_SAFE_MODE));

        LinearLayout.LayoutParams halfLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        halfLp1.setMarginEnd(dp(8));
        LinearLayout.LayoutParams halfLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        recoveryRow.addView(safeBtn, halfLp1);
        recoveryRow.addView(exitSafeBtn, halfLp2);
        card.addView(recoveryRow, marginLp(0, dp(8), 0, 0));

        TextView bugReportBtn = createActionButton(
                Translator.get(Keys.LauncherReportBugSafeBtn),
                colorWarning,
                colorWarningSoft,
                colorCardStroke);
        bugReportBtn.setOnClickListener(v -> launchClient(entry, title, TeleVipLauncherContract.ACTION_OPEN_BUG_REPORT));
        card.addView(bugReportBtn, marginLp(0, dp(8), 0, 0));

        return card;
    }

    private View buildEmptyClientsCard() {
        LinearLayout card = createCard(dp(16));
        TextView titleTv = new TextView(this);
        titleTv.setText(Translator.get(Keys.LauncherNoClientsTitle));
        titleTv.setTextColor(colorTextPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTypeface(AndroidHelpers.mediumTypeface());
        card.addView(titleTv);

        TextView descTv = new TextView(this);
        descTv.setText(Translator.get(Keys.LauncherNoClientsDesc));
        descTv.setTextColor(colorTextSecondary);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        descTv.setLineSpacing(dp(2f), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        card.addView(descTv, lp);
        return card;
    }

    private View buildLauncherIconCard() {
        LinearLayout card = createCard(dp(14));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(this);
        titleTv.setText(Translator.get(Keys.LauncherShowIconTitle));
        titleTv.setTextColor(colorTextPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setTypeface(AndroidHelpers.mediumTypeface());
        textCol.addView(titleTv);

        TextView descTv = new TextView(this);
        descTv.setText(Translator.get(Keys.LauncherShowIconDesc));
        descTv.setTextColor(colorTextSecondary);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        descTv.setLineSpacing(dp(1.5f), 1f);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = dp(2);
        textCol.addView(descTv, dLp);

        iconToggleSwitch = new Switch(this);
        iconToggleSwitch.setClickable(false);
        iconToggleSwitch.setFocusable(false);
        syncLauncherSwitchState();

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.setMarginEnd(dp(12));
        row.addView(textCol, textLp);
        row.addView(iconToggleSwitch);

        row.setOnClickListener(v -> {
            if (isLauncherIconEnabled()) {
                int dialogTheme = darkTheme
                        ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                        : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
                if (hideIconDialog != null) {
                    try {
                        if (hideIconDialog.isShowing()) hideIconDialog.dismiss();
                    } catch (Throwable ignored) {}
                }
                hideIconDialog = new AlertDialog.Builder(this, dialogTheme)
                        .setTitle(Translator.get(Keys.LauncherHideIconConfirmTitle))
                        .setMessage(Translator.get(Keys.LauncherHideIconConfirmMsg))
                        .setPositiveButton(android.R.string.ok, (d, which) -> setLauncherIconEnabled(false))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setOnDismissListener(d -> hideIconDialog = null)
                        .show();
            } else {
                setLauncherIconEnabled(true);
            }
        });

        card.addView(row);
        return card;
    }

    private void launchClient(TeleVipLauncherContract.ClientEntry entry, String title, String action) {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(entry.packageName);
            if (launch == null) {
                Toast.makeText(this, Translator.get(Keys.LauncherLaunchFailed, title), Toast.LENGTH_SHORT).show();
                return;
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            launch.putExtra(TeleVipLauncherContract.EXTRA_ACTION, action);
            startActivity(launch);
        } catch (Throwable t) {
            Toast.makeText(this, Translator.get(Keys.LauncherLaunchFailed, title), Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isLauncherIconEnabled() {
        ComponentName alias = new ComponentName(this, TeleVipLauncherContract.LAUNCHER_ALIAS_CLASS);
        int state = getPackageManager().getComponentEnabledSetting(alias);
        return state != PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
    }

    private void setLauncherIconEnabled(boolean enabled) {
        ComponentName alias = new ComponentName(this, TeleVipLauncherContract.LAUNCHER_ALIAS_CLASS);
        int targetState = enabled
                ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        getPackageManager().setComponentEnabledSetting(alias, targetState, PackageManager.DONT_KILL_APP);
        syncLauncherSwitchState();
    }

    private void syncLauncherSwitchState() {
        if (iconToggleSwitch != null) {
            iconToggleSwitch.setChecked(isLauncherIconEnabled());
        }
    }

    private TextView createActionButton(String label, int textColor, int fillColor, int strokeColor) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(AndroidHelpers.mediumTypeface());
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setPadding(dp(12), dp(10), dp(12), dp(10));
        btn.setBackground(createPillDrawable(fillColor, strokeColor, dp(11)));
        return btn;
    }

    private LinearLayout createCard(int paddingPx) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(paddingPx, paddingPx, paddingPx, paddingPx);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(colorCard);
        bg.setCornerRadius(dp(16));
        bg.setStroke(Math.max(1, dp(1f)), colorCardStroke);
        card.setBackground(bg);
        return card;
    }

    private GradientDrawable createPillDrawable(int fillColor, int strokeColor, int radiusPx) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fillColor);
        bg.setCornerRadius(radiusPx);
        if (strokeColor != 0) {
            bg.setStroke(Math.max(1, dp(1f)), strokeColor);
        }
        return bg;
    }

    private LinearLayout.LayoutParams marginLp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private int dp(float v) {
        return AndroidHelpers.dp(this, v);
    }
}
