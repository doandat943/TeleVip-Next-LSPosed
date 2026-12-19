package com.magiii.televipnext.settings.about;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.config.NativeFeatureRegistry;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.updater.BuildIdentity;
import com.magiii.televipnext.updater.UpdateManager;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.settings.SettingsSheetNavigationHost;
import com.magiii.televipnext.updater.ui.UpdateReleaseDialog;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Credits & About bottom sheet with module/client versions,
 * update controls, language selector, and data-driven sections from {@code assets/credits.json}.
 */
public final class CreditsSheet {

    static final UiOptionSpec OPT_CHANNEL = UiOptionSpec.of(
            "Channel", Keys.DeveloperChannel, null,
            "channel telegram televipnext news updates");
    static final UiOptionSpec OPT_SOURCE_CODE = UiOptionSpec.of(
            "SourceCode", Keys.CreditsSourceCode, null,
            "github source code repository open source");
    private static final UiOptionSpec OPT_LANGUAGE = UiOptionSpec.of(
            "Language", Keys.Language, Keys.Language + "Desc",
            "language locale translation english vietnamese arabic russian spanish german french");
    private static final UiOptionSpec OPT_CHECK_FOR_UPDATES = UiOptionSpec.of(
            "CheckForUpdates", Keys.CheckForUpdates, Keys.CheckForUpdatesDesc,
            "update version release download install auto check");
    private static final UiOptionSpec OPT_WHATS_NEW = UiOptionSpec.of(
            "WhatsNew", Keys.UpdateWhatsNewTitle, Keys.UpdateWhatsNewDesc,
            "changelog release notes whats new history");
    private static final UiOptionSpec OPT_AUTO_UPDATE_CHECK = UiOptionSpec.of(
            "AutoUpdateCheck", Keys.AutoUpdateCheck, Keys.AutoUpdateCheck + "Desc",
            "auto update background check download apk");
    private static final UiOptionSpec OPT_NATIVE_FEATURES = UiOptionSpec.of(
            "NativeFeatures", Keys.AllowNativeClientFeatures, Keys.AllowNativeClientFeaturesDesc,
            "native client overlap coexistence experimental");
    private static final UiOptionSpec OPT_BUG_REPORT = UiOptionSpec.of(
            "BugReport", Keys.BugReport, Keys.BugReportSubtitle,
            "bug report diagnostics logs export issue crash");
    private static final UiOptionSpec OPT_SUPPORTED_CLIENTS = UiOptionSpec.of(
            "SupportedClients", Keys.SupportedClients, Keys.SupportedClientsSubtitle,
            "supported clients telegram nekogram ayugram forkgram cherrygram nagramx exteragram hihigram nullgram");
    static final UiOptionSpec OPT_CONTRIBUTORS = UiOptionSpec.of(
            "Contributors", Keys.CreditsContributors, Keys.CreditsTagline,
            "credits about contributors authors github source code license");

    public static final UiSheetSpec SPEC = UiSheetSpec.credits(
                    Keys.Credits, UiSheetSpec.TAB_TOOLS, Keys.Credits)
            .keywords("about credits version info module televip")
            .options(
                    OPT_CHANNEL,
                    OPT_SOURCE_CODE,
                    OPT_LANGUAGE,
                    OPT_CHECK_FOR_UPDATES,
                    OPT_WHATS_NEW,
                    OPT_AUTO_UPDATE_CHECK,
                    OPT_NATIVE_FEATURES,
                    OPT_BUG_REPORT,
                    OPT_SUPPORTED_CLIENTS,
                    OPT_CONTRIBUTORS)
            .build();

    private CreditsSheet() {}

    public static void show(Context ctx, Runnable onSettingsChanged) {
        show(ctx, onSettingsChanged, null);
    }

    public static void show(Context ctx, Runnable onSettingsChanged, String initialDestination) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        SettingsSheetNavigationHost.runInSheetScope(Keys.Credits, initialDestination, () -> {
            try {
                boolean light = Theme.isLight();
                UiDesign.Palette p = UiDesign.Palette.of(light);
                Typeface mediumTf = AndroidHelpers.mediumTypeface();
                Typeface boldTf = Typeface.DEFAULT_BOLD;
                UpdateManager.Listener[] updateListenerHolder = new UpdateManager.Listener[1];
                ContributorsRepository.Listener[] contribListenerHolder = new ContributorsRepository.Listener[1];

                UiBottomSheet sheet = UiBottomSheet.create(
                        activity, p, mediumTf, Translator.get(Keys.Credits), 0.86f, 720)
                        .setFixedHeight(true);
                final UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
                Dialog dialog = sheet.dialog;
                dialog.setOnDismissListener(d -> {
                    if (updateListenerHolder[0] != null) {
                        UpdateManager.removeListener(updateListenerHolder[0]);
                        updateListenerHolder[0] = null;
                    }
                    if (contribListenerHolder[0] != null) {
                        ContributorsRepository.removeListener(contribListenerHolder[0]);
                        contribListenerHolder[0] = null;
                    }
                });

                final LinearLayout content = sheet.content;
                final JSONObject json = CreditsItemRenderer.loadCreditsData();
                final String appName = json.optString("name", "TeleVip Next");
                final String supportBot = json.optString("supportBot", DiagnosticReportBuilder.DEFAULT_SUPPORT_BOT);
                final List<JSONObject> specialThanks = CreditsItemRenderer.collectSpecialThanks(json.optJSONArray("specialThanks"));
                final Map<String, JSONObject> contributorMeta = collectContributorMeta(json.optJSONObject("contributorMeta"));
                final JSONArray sections = json.optJSONArray("sections");

                final Runnable[] rebuildRootHolder = new Runnable[1];
                rebuildRootHolder[0] = () -> {
                    if (updateListenerHolder[0] != null) {
                        UpdateManager.removeListener(updateListenerHolder[0]);
                        updateListenerHolder[0] = null;
                    }
                    if (contribListenerHolder[0] != null) {
                        ContributorsRepository.removeListener(contribListenerHolder[0]);
                        contribListenerHolder[0] = null;
                    }
                    sheet.refreshLayoutDirection();
                    sheet.setRootHeader(Translator.get(Keys.Credits), null);
                    content.removeAllViews();
                    ui.clearBindings();

                    String tagline = CreditsItemRenderer.resolveLocalized(json, "taglineKey", "tagline", Translator.get(Keys.CreditsTagline));

                    // 3a. Compact Identity & Client Environment Card
                    View heroCard = buildHeroCard(activity, sheet, p, mediumTf, boldTf, appName, tagline);
                    ui.bindMaster(heroCard);
                    content.addView(heroCard);

                    // 3b. Updates Card (first options section)
                    View updatesCard = buildUpdatesCard(activity, sheet, p, mediumTf, updateListenerHolder, ui);
                    LinearLayout.LayoutParams updatesLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    updatesLp.topMargin = UiSheetComponents.dp(activity, 12);
                    content.addView(updatesCard, updatesLp);

                    // 3c. Experimental Card (only on clients with built-in native equivalents)
                    if (NativeFeatureRegistry.hasAnyForClient(ClientManager.getCurrent())) {
                        View experimentalCard = buildExperimentalCard(activity, sheet, p, mediumTf, onSettingsChanged, ui);
                        LinearLayout.LayoutParams expLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        expLp.topMargin = UiSheetComponents.dp(activity, 12);
                        content.addView(experimentalCard, expLp);
                    }

                    // 3d. Language Card
                    View languageCard = buildLanguageCard(activity, p, mediumTf, sheet, onSettingsChanged, rebuildRootHolder[0]);
                    ui.bindAction(
                            languageCard, OPT_LANGUAGE,
                            () -> pushLanguagePage(activity, sheet, p, mediumTf, onSettingsChanged, rebuildRootHolder[0]));
                    LinearLayout.LayoutParams langLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    langLp.topMargin = UiSheetComponents.dp(activity, 12);
                    content.addView(languageCard, langLp);

                    // 3e. Supported Clients Card
                    View clientsCard = buildSupportedClientsCard(activity, sheet, p, mediumTf, boldTf);
                    ui.bindAction(
                            clientsCard, OPT_SUPPORTED_CLIENTS,
                            () -> SupportedClientsSheet.pushInto(activity, sheet, p, mediumTf, boldTf));
                    LinearLayout.LayoutParams clientsLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    clientsLp.topMargin = UiSheetComponents.dp(activity, 12);
                    content.addView(clientsCard, clientsLp);

                    // 3f. Direct Bug Reporting Card
                    View bugReportCard = buildBugReportCard(activity, sheet, p, mediumTf, supportBot);
                    ui.bindAction(
                            bugReportCard, OPT_BUG_REPORT,
                            () -> BugReportSheet.pushInto(activity, sheet, p, mediumTf, supportBot));
                    LinearLayout.LayoutParams bugLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    bugLp.topMargin = UiSheetComponents.dp(activity, 12);
                    content.addView(bugReportCard, bugLp);

                    // 3g. Data-driven Credits & Links sections + compact Contributors entry row
                    final FrameLayout contribSlot = new FrameLayout(activity);
                    LinearLayout.LayoutParams contribSlotLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    contribSlotLp.topMargin = UiSheetComponents.dp(activity, 12);
                    content.addView(contribSlot, contribSlotLp);
                    ui.bindAction(
                            null, OPT_CONTRIBUTORS,
                            () -> ContributorsSheet.pushInto(
                                    activity, sheet, p, mediumTf, boldTf, contributorMeta, specialThanks));

                    if (sections != null) {
                        for (int i = 0; i < sections.length(); i++) {
                            JSONObject sec = sections.optJSONObject(i);
                            if (sec == null) continue;
                            View card = CreditsItemRenderer.buildSectionCard(
                                    activity, p, mediumTf, boldTf, sec, dialog, sheet);
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            lp.topMargin = UiSheetComponents.dp(activity, 12);
                            content.addView(card, lp);
                        }
                    }

                    CreditsItemRenderer.populateContributorsEntrySlot(
                            contribSlot, activity, sheet, p, mediumTf, boldTf,
                            ContributorsRepository.getCached(), contributorMeta, specialThanks,
                            ContributorsRepository.isLoading());
                    contribListenerHolder[0] = (contributors, loading) -> {
                        if (dialog.isShowing()) {
                            CreditsItemRenderer.populateContributorsEntrySlot(
                                    contribSlot, activity, sheet, p, mediumTf, boldTf,
                                    contributors, contributorMeta, specialThanks, loading);
                        }
                    };
                    ContributorsRepository.addListener(contribListenerHolder[0]);
                    ContributorsRepository.refreshIfNeeded();
                };

                rebuildRootHolder[0].run();
                sheet.present(light);
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static View buildHeroCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            String appName,
            String tagline) {

        final boolean rtl = Translator.isRtl();
        LinearLayout hero = new LinearLayout(activity);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 14));
        float cardR = UiSheetComponents.dp(activity, p.cardRadiusDp);
        hero.setBackground(UiDesign.createCardDrawable(p, cardR));
        hero.setForeground(UiDesign.createPillRippleOverlay(p.ripple, cardR));
        hero.setClipToOutline(true);

        String versionLabel = BuildIdentity.getLoadedVersionWithCode();
        String clientName = ClientManager.getCurrentDisplayName(activity);
        String clientVer = CreditsItemRenderer.resolveClientVersion(activity);
        String clientFull = clientVer.isEmpty() ? clientName : (clientName + " · " + clientVer);

        // Compact horizontal header: [40dp emblem] [AppName + VersionTag / Tagline]
        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView emblem = new ImageView(activity);
        emblem.setImageDrawable(UiDesign.brandEmblemDrawable(p, UiSheetComponents.dp(activity, 10)));
        LinearLayout.LayoutParams emblemLp = new LinearLayout.LayoutParams(UiSheetComponents.dp(activity, 40), UiSheetComponents.dp(activity, 40));

        LinearLayout infoCol = new LinearLayout(activity);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        LinearLayout titleLine = new LinearLayout(activity);
        titleLine.setOrientation(LinearLayout.HORIZONTAL);
        titleLine.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        titleLine.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

        TextView nameTv = new TextView(activity);
        nameTv.setText(appName);
        nameTv.setTextColor(p.textPrimary);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        nameTv.setTypeface(boldTf);
        nameTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        nameTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);

        TextView verPill = new TextView(activity);
        verPill.setText(versionLabel);
        verPill.setTextColor(p.tokens.accentText);
        verPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        verPill.setTypeface(mediumTf);
        verPill.setSingleLine(true);
        verPill.setEllipsize(TextUtils.TruncateAt.END);
        verPill.setPadding(UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 2.5f), UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 2.5f));
        GradientDrawable verBg = new GradientDrawable();
        verBg.setCornerRadius(UiSheetComponents.dp(activity, 6));
        verBg.setColor(p.accentSoft);
        verPill.setBackground(verBg);

        TextView devPill = null;
        if (BuildIdentity.isDevBuild()) {
            devPill = new TextView(activity);
            devPill.setText(BuildIdentity.getDevBadgeLabel());
            devPill.setTextColor(UiDesign.devBadgeTextColor(p));
            devPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            devPill.setTypeface(mediumTf);
            devPill.setSingleLine(true);
            devPill.setEllipsize(TextUtils.TruncateAt.END);
            devPill.setPadding(UiSheetComponents.dp(activity, 7), UiSheetComponents.dp(activity, 2.5f), UiSheetComponents.dp(activity, 7), UiSheetComponents.dp(activity, 2.5f));
            GradientDrawable devBg = new GradientDrawable();
            devBg.setCornerRadius(UiSheetComponents.dp(activity, 6));
            devBg.setColor(UiDesign.devBadgeBgColor(p));
            devPill.setBackground(devBg);
        }

        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams verLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            if (devPill != null) {
                LinearLayout.LayoutParams devLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                devLp.rightMargin = UiSheetComponents.dp(activity, 6);
                titleLine.addView(devPill, devLp);
            }
            verLp.rightMargin = UiSheetComponents.dp(activity, 8);
            titleLine.addView(verPill, verLp);
            titleLine.addView(nameTv, nameLp);
        } else {
            verLp.leftMargin = UiSheetComponents.dp(activity, 8);
            titleLine.addView(nameTv, nameLp);
            titleLine.addView(verPill, verLp);
            if (devPill != null) {
                LinearLayout.LayoutParams devLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                devLp.leftMargin = UiSheetComponents.dp(activity, 6);
                titleLine.addView(devPill, devLp);
            }
        }
        LinearLayout.LayoutParams titleLineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLineLp.gravity = rtl ? Gravity.RIGHT : Gravity.LEFT;
        infoCol.addView(titleLine, titleLineLp);

        TextView tagTv = new TextView(activity);
        tagTv.setText(tagline);
        tagTv.setTextColor(p.textSecondary);
        tagTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tagTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tagTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tagLp.topMargin = UiSheetComponents.dp(activity, 2);
        infoCol.addView(tagTv, tagLp);

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            emblemLp.leftMargin = UiSheetComponents.dp(activity, 12);
            topRow.addView(infoCol, colLp);
            topRow.addView(emblem, emblemLp);
        } else {
            emblemLp.rightMargin = UiSheetComponents.dp(activity, 12);
            topRow.addView(emblem, emblemLp);
            topRow.addView(infoCol, colLp);
        }
        hero.addView(topRow);

        // Host client + version pill below header (+ festive greeting pill during Christmas)
        LinearLayout pillsRow = new LinearLayout(activity);
        pillsRow.setOrientation(LinearLayout.HORIZONTAL);
        pillsRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        pillsRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

        TextView clientPill = new TextView(activity);
        clientPill.setText(clientFull);
        clientPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        clientPill.setTypeface(mediumTf);
        clientPill.setTextColor(p.textSecondary);
        clientPill.setSingleLine(true);
        clientPill.setEllipsize(TextUtils.TruncateAt.END);
        clientPill.setPadding(UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 5), UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 5));
        GradientDrawable clientBg = new GradientDrawable();
        clientBg.setCornerRadius(UiSheetComponents.dp(activity, 8));
        clientBg.setColor(p.pillFillTop);
        clientPill.setBackground(clientBg);

        AtmospherePack activePack = AtmosphereEngine.resolveActivePack();
        if (activePack.isActive()) {
            clientPill.setMaxWidth(UiSheetComponents.dp(activity, 185));
            LinearLayout holidayPill = new LinearLayout(activity);
            holidayPill.setOrientation(LinearLayout.HORIZONTAL);
            holidayPill.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            holidayPill.setGravity(Gravity.CENTER_VERTICAL);
            holidayPill.setPadding(UiSheetComponents.dp(activity, 9), UiSheetComponents.dp(activity, 4.5f), UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 4.5f));
            int rawTint = p.light ? activePack.accentLight : activePack.accentDark;
            int cardSurface = ContrastGuard.compositeOver(p.cardFillTop, p.baseBg);
            int tintText = ContrastGuard.ensureContrast(rawTint, cardSurface, ContrastGuard.MIN_TEXT_CONTRAST);
            GradientDrawable holBg = new GradientDrawable();
            holBg.setCornerRadius(UiSheetComponents.dp(activity, 8));
            holBg.setColor(ContrastGuard.withAlpha(rawTint, p.light ? 26 : 42));
            holBg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.8f)),
                    ContrastGuard.withAlpha(rawTint, p.light ? 64 : 92));
            holidayPill.setBackground(holBg);

            ImageView flakeIv = new ImageView(activity);
            flakeIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(activePack, tintText));
            LinearLayout.LayoutParams flakeLp = new LinearLayout.LayoutParams(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 14));

            String greetText = !activePack.greetingKey.isEmpty()
                    ? Translator.get(activePack.greetingKey)
                    : Translator.get(activePack.titleKey);
            TextView holTv = new TextView(activity);
            holTv.setText(greetText);
            holTv.setTextColor(tintText);
            holTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            holTv.setTypeface(mediumTf);
            holTv.setSingleLine(true);
            holTv.setEllipsize(TextUtils.TruncateAt.END);

            if (rtl) {
                flakeLp.leftMargin = UiSheetComponents.dp(activity, 5);
                holidayPill.addView(holTv);
                holidayPill.addView(flakeIv, flakeLp);
            } else {
                flakeLp.rightMargin = UiSheetComponents.dp(activity, 5);
                holidayPill.addView(flakeIv, flakeLp);
                holidayPill.addView(holTv);
            }

            LinearLayout.LayoutParams clientPillLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            LinearLayout.LayoutParams holLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (rtl) {
                holLp.rightMargin = UiSheetComponents.dp(activity, 8);
                pillsRow.addView(holidayPill, holLp);
                pillsRow.addView(clientPill, clientPillLp);
            } else {
                holLp.leftMargin = UiSheetComponents.dp(activity, 8);
                pillsRow.addView(clientPill, clientPillLp);
                pillsRow.addView(holidayPill, holLp);
            }
        } else {
            pillsRow.addView(clientPill, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        HorizontalScrollView pillsScroll = new HorizontalScrollView(activity);
        pillsScroll.setHorizontalScrollBarEnabled(false);
        pillsScroll.setFillViewport(true);
        pillsScroll.addView(pillsRow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams pillsRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pillsRowLp.topMargin = UiSheetComponents.dp(activity, 12);
        hero.addView(pillsScroll, pillsRowLp);

        hero.setOnClickListener(v -> {
            String pkg = !TextUtils.isEmpty(Utils.pkgName) ? Utils.pkgName : activity.getPackageName();
            String copyText = appName + " " + versionLabel + " • " + clientFull
                    + (!TextUtils.isEmpty(pkg) ? " (" + pkg + ")" : "");
            AndroidHelpers.copyToClipboard(activity, "TeleVip Next Info", copyText);
            sheet.showToast(Translator.get(Keys.CreditsCopiedInfo));
        });

        return hero;
    }

    private static View buildUpdatesCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            UpdateManager.Listener[] updateListenerHolder,
            UiSheetScope ui) {

        final boolean rtl = Translator.isRtl();
        LinearLayout card = CreditsItemRenderer.createOptionsCard(
                activity, p, mediumTf, Color.rgb(48, 209, 88), UiVectorIcons.ICON_UPDATE, Keys.UpdatesSettings);

        // Row 1: Check for Updates
        card.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout checkRow = new LinearLayout(activity);
        checkRow.setOrientation(LinearLayout.HORIZONTAL);
        checkRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        checkRow.setGravity(Gravity.CENTER_VERTICAL);
        checkRow.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
        checkRow.setMinimumHeight(UiSheetComponents.dp(activity, 52));
        checkRow.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout checkTextCol = new LinearLayout(activity);
        checkTextCol.setOrientation(LinearLayout.VERTICAL);
        checkTextCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView checkTitle = new TextView(activity);
        checkTitle.setText(Translator.get(Keys.CheckForUpdates));
        checkTitle.setTextColor(p.textPrimary);
        checkTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        checkTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        checkTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        checkTextCol.addView(checkTitle);

        TextView checkSub = new TextView(activity);
        checkSub.setText(Translator.get(Keys.CheckForUpdatesDesc, UpdateManager.getCurrentVersionTag()));
        checkSub.setTextColor(p.textSecondary);
        checkSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        checkSub.setLineSpacing(UiSheetComponents.dp(activity, 2), 1.0f);
        checkSub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        checkSub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams checkSubLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        checkSubLp.topMargin = UiSheetComponents.dp(activity, 2);
        checkTextCol.addView(checkSub, checkSubLp);

        TextView valTv = new TextView(activity);
        valTv.setTextColor(p.tokens.accentText);
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        valTv.setTypeface(mediumTf);
        valTv.setSingleLine(true);
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(p.accentSoft);
        pillBg.setCornerRadius(UiSheetComponents.dp(activity, 10));
        valTv.setBackground(pillBg);
        valTv.setPadding(UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 4), UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 4));

        bindUpdateStatusPill(valTv, pillBg, p, UpdateManager.getState(), UpdateManager.getLatestRelease());

        LinearLayout.LayoutParams checkTextLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            valLp.rightMargin = UiSheetComponents.dp(activity, 12);
            checkRow.addView(valTv, valLp);
            checkRow.addView(checkTextCol, checkTextLp);
        } else {
            checkTextLp.rightMargin = UiSheetComponents.dp(activity, 12);
            checkRow.addView(checkTextCol, checkTextLp);
            checkRow.addView(valTv, valLp);
        }
        checkRow.setOnClickListener(v -> UpdateManager.onCheckRowClicked(activity));
        ui.bind(checkRow, OPT_CHECK_FOR_UPDATES);
        card.addView(checkRow);

        // Row 2: In-Panel What's New / Changelog preview
        card.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout changelogRow = new LinearLayout(activity);
        changelogRow.setOrientation(LinearLayout.VERTICAL);
        changelogRow.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
        changelogRow.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout changelogHeader = new LinearLayout(activity);
        changelogHeader.setOrientation(LinearLayout.HORIZONTAL);
        changelogHeader.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        changelogHeader.setGravity(Gravity.CENTER_VERTICAL);

        final TextView changelogTitle = new TextView(activity);
        changelogTitle.setTextColor(p.textPrimary);
        changelogTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        changelogTitle.setTypeface(mediumTf);
        changelogTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        changelogTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        final TextView changelogAction = new TextView(activity);
        changelogAction.setText(Translator.get(Keys.UpdateWhatsNewViewFull));
        changelogAction.setTextColor(p.tokens.accentText);
        changelogAction.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        changelogAction.setTypeface(mediumTf);
        changelogAction.setSingleLine(true);

        LinearLayout.LayoutParams chTitleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            changelogHeader.addView(changelogAction);
            changelogHeader.addView(changelogTitle, chTitleLp);
        } else {
            changelogHeader.addView(changelogTitle, chTitleLp);
            changelogHeader.addView(changelogAction);
        }
        changelogRow.addView(changelogHeader);

        final TextView changelogSnippet = new TextView(activity);
        changelogSnippet.setTextColor(p.textSecondary);
        changelogSnippet.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        changelogSnippet.setLineSpacing(UiSheetComponents.dp(activity, 2), 1.0f);
        changelogSnippet.setMaxLines(4);
        changelogSnippet.setEllipsize(TextUtils.TruncateAt.END);
        changelogSnippet.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        changelogSnippet.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams snipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        snipLp.topMargin = UiSheetComponents.dp(activity, 4);
        changelogRow.addView(changelogSnippet, snipLp);

        Runnable bindChangelogPreview = () -> {
            UpdateManager.ReleaseInfo rel = UpdateManager.getCachedOrLatestRelease();
            if (rel != null && !TextUtils.isEmpty(rel.changelog)) {
                String tagSuffix = !TextUtils.isEmpty(rel.tag) ? (" · " + rel.tag) : "";
                changelogTitle.setText(Translator.get(Keys.UpdateWhatsNewTitle) + tagSuffix);
                changelogSnippet.setText(formatChangelogSnippet(rel.changelog));
                changelogAction.setVisibility(View.VISIBLE);
                changelogRow.setOnClickListener(v ->
                        UpdateReleaseDialog.showChangelogOnly(activity, rel.tag, rel.changelog));
            } else {
                changelogTitle.setText(Translator.get(Keys.UpdateWhatsNewTitle));
                changelogSnippet.setText(Translator.get(Keys.UpdateWhatsNewEmpty));
                changelogAction.setVisibility(View.GONE);
                changelogRow.setOnClickListener(v -> UpdateManager.onCheckRowClicked(activity));
            }
        };
        bindChangelogPreview.run();

        if (updateListenerHolder[0] != null) {
            UpdateManager.removeListener(updateListenerHolder[0]);
        }
        updateListenerHolder[0] = (state, release) -> {
            bindUpdateStatusPill(valTv, pillBg, p, state, release);
            bindChangelogPreview.run();
        };
        UpdateManager.addListener(updateListenerHolder[0]);
        ui.bind(changelogRow, OPT_WHATS_NEW);
        card.addView(changelogRow);

        // Row 3: Auto-Check & Download Updates
        card.addView(UiSheetComponents.createDivider(activity, p));
        boolean autoEnabled = !ConfigPreferences.contains(Keys.AutoUpdateCheck)
                || ConfigPreferences.getBoolean(Keys.AutoUpdateCheck);
        View autoUpdateRow = CreditsItemRenderer.createSwitchRow(
                activity, p, OPT_AUTO_UPDATE_CHECK,
                autoEnabled, next -> ConfigPreferences.putBoolean(Keys.AutoUpdateCheck, next), sheet::showToast);
        ui.bind(autoUpdateRow, OPT_AUTO_UPDATE_CHECK);
        card.addView(autoUpdateRow);

        return card;
    }

    public static String formatChangelogSnippet(String rawChangelog) {
        if (rawChangelog == null || rawChangelog.trim().isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        int lines = 0;
        for (String line : rawChangelog.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            // Strip leading markdown header markers and excessive decoration
            while (trimmed.startsWith("#")) trimmed = trimmed.substring(1).trim();
            trimmed = trimmed.replace("**", "").replace("__", "");
            if (trimmed.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(trimmed);
            lines++;
            if (lines >= 4) break;
        }
        return sb.toString();
    }

    private static View buildLanguageCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            UiBottomSheet creditsSheet,
            Runnable onSettingsChanged,
            Runnable onRebuildRoot) {
        return buildEntryNavigationCard(
                activity, p, mediumTf,
                Color.rgb(88, 86, 214), UiVectorIcons.ICON_LANGUAGE,
                Translator.get(Keys.Language),
                Translator.get(Keys.Language + "Desc"),
                Translator.getLanguageDisplayName(Translator.getSelectedLanguage()),
                v -> pushLanguagePage(activity, creditsSheet, p, mediumTf, onSettingsChanged, onRebuildRoot));
    }

    private static View buildSupportedClientsCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf) {
        return buildEntryNavigationCard(
                activity, p, mediumTf,
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_DEVICES,
                Translator.get(Keys.SupportedClients),
                Translator.get(Keys.SupportedClientsSubtitle),
                String.valueOf(ClientManager.Client.values().length),
                v -> SupportedClientsSheet.pushInto(activity, sheet, p, mediumTf, boldTf));
    }

    private static View buildBugReportCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            String supportBot) {
        String handle = DiagnosticReportBuilder.formatDisplayHandle(supportBot);
        return buildEntryNavigationCard(
                activity, p, mediumTf,
                Color.rgb(249, 115, 22), UiVectorIcons.ICON_BUG,
                Translator.get(Keys.BugReport),
                Translator.get(Keys.BugReportSubtitle),
                handle,
                v -> BugReportSheet.pushInto(activity, sheet, p, mediumTf, supportBot));
    }

    private static View buildEntryNavigationCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            int badgeColor,
            int iconType,
            String title,
            String subtitle,
            String pillText,
            View.OnClickListener onClick) {

        final boolean rtl = Translator.isRtl();
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 13), UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 13));
        card.setMinimumHeight(UiSheetComponents.dp(activity, 58));
        float cardR = UiSheetComponents.dp(activity, p.cardRadiusDp);
        card.setBackground(UiDesign.createCardDrawable(p, cardR));
        card.setForeground(UiDesign.createPillRippleOverlay(p.ripple, cardR));
        card.setClipToOutline(true);

        ImageView badge = new ImageView(activity);
        badge.setImageDrawable(UiDesign.badgeDrawable(
                p, badgeColor, UiSheetComponents.dp(activity, 10), iconType, ContrastGuard.bestOnColor(badgeColor)));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(UiSheetComponents.dp(activity, 34), UiSheetComponents.dp(activity, 34));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(activity);
        titleTv.setText(title);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        TextView subTv = new TextView(activity);
        subTv.setText(subtitle);
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        subTv.setLineSpacing(UiSheetComponents.dp(activity, 2), 1.0f);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = UiSheetComponents.dp(activity, 2);
        textCol.addView(subTv, subLp);

        TextView endPill = new TextView(activity);
        endPill.setText(pillText);
        endPill.setTextColor(p.tokens.accentText);
        endPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        endPill.setTypeface(mediumTf);
        endPill.setMaxLines(1);
        endPill.setEllipsize(TextUtils.TruncateAt.END);
        endPill.setPadding(UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 4), UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 4));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(p.accentSoft);
        pillBg.setCornerRadius(UiSheetComponents.dp(activity, 10));
        endPill.setBackground(pillBg);

        ImageView chev = new ImageView(activity);
        chev.setImageDrawable(UiVectorIcons.chevronRight(p.textMuted, rtl));
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 16));

        LinearLayout endGroup = new LinearLayout(activity);
        endGroup.setOrientation(LinearLayout.HORIZONTAL);
        endGroup.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        endGroup.setGravity(Gravity.CENTER_VERTICAL);
        if (rtl) {
            chevLp.rightMargin = UiSheetComponents.dp(activity, 6);
            endGroup.addView(chev, chevLp);
            endGroup.addView(endPill);
        } else {
            chevLp.leftMargin = UiSheetComponents.dp(activity, 6);
            endGroup.addView(endPill);
            endGroup.addView(chev, chevLp);
        }

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams endLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            endLp.rightMargin = UiSheetComponents.dp(activity, 10);
            badgeLp.leftMargin = UiSheetComponents.dp(activity, 12);
            card.addView(endGroup, endLp);
            card.addView(textCol, textLp);
            card.addView(badge, badgeLp);
        } else {
            badgeLp.rightMargin = UiSheetComponents.dp(activity, 12);
            textLp.rightMargin = UiSheetComponents.dp(activity, 10);
            card.addView(badge, badgeLp);
            card.addView(textCol, textLp);
            card.addView(endGroup, endLp);
        }

        card.setOnClickListener(onClick);
        UiDesign.attachPressScale(card);
        return card;
    }

    private static View buildExperimentalCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            Runnable onSettingsChanged,
            UiSheetScope ui) {
        LinearLayout card = CreditsItemRenderer.createOptionsCard(
                activity, p, mediumTf, Color.rgb(255, 149, 0), UiVectorIcons.ICON_EXPERIMENTAL, Keys.ExperimentalSettings);
        card.addView(UiSheetComponents.createDivider(activity, p));
        View nativeRow = CreditsItemRenderer.createSwitchRow(
                activity, p, OPT_NATIVE_FEATURES,
                ConfigManager.isAllowNativeClientFeatures(), next -> {
                    ConfigManager.setAllowNativeClientFeatures(activity, next);
                    if (onSettingsChanged != null) onSettingsChanged.run();
                }, sheet::showToast);
        ui.bind(nativeRow, OPT_NATIVE_FEATURES);
        card.addView(nativeRow);
        return card;
    }

    private static void pushLanguagePage(
            Activity activity,
            UiBottomSheet creditsSheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            Runnable onLanguageChanged,
            Runnable onRebuildRoot) {
        if (activity == null || creditsSheet == null) return;
        LinearLayout page = creditsSheet.pushPage(Translator.get(Keys.Language), null);
        if (page == null) return;

        final boolean rtl = Translator.isRtl();
        final String[] codes = Translator.SUPPORTED_LANGS;
        final String selected = Translator.getSelectedLanguage();

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 8));
        card.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
        card.setClipToOutline(true);

        View selectedRow = null;
        for (int i = 0; i < codes.length; i++) {
            final String chosen = codes[i];
            final boolean isSelected = chosen.equals(selected);

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(UiSheetComponents.dp(activity, 46));
            row.setPadding(UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 10));

            if (isSelected) {
                GradientDrawable selBg = new GradientDrawable();
                selBg.setColor(p.accentSoft);
                selBg.setCornerRadius(UiSheetComponents.dp(activity, 12));
                selBg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.85f)),
                        Color.argb(54, Color.red(p.accentBlue), Color.green(p.accentBlue), Color.blue(p.accentBlue)));
                row.setBackground(selBg);
                row.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 12)));
                selectedRow = row;
            } else {
                row.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 12)));
            }

            TextView labelTv = new TextView(activity);
            labelTv.setText(Translator.getLanguagePickerLabel(chosen));
            labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            labelTv.setTextColor(isSelected ? p.tokens.accentText : p.textPrimary);
            if (isSelected) {
                labelTv.setTypeface(mediumTf);
            }
            labelTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            labelTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            labelTv.setSingleLine(true);
            labelTv.setEllipsize(TextUtils.TruncateAt.END);

            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

            if (isSelected) {
                ImageView checkBadge = new ImageView(activity);
                checkBadge.setBackground(UiDesign.createPrimaryButtonDrawable(p, UiSheetComponents.dp(activity, 11)));
                int pad = UiSheetComponents.dp(activity, 4);
                checkBadge.setPadding(pad, pad, pad, pad);
                checkBadge.setImageDrawable(UiVectorIcons.checkIcon(p.tokens.onAccentText));
                LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(UiSheetComponents.dp(activity, 22), UiSheetComponents.dp(activity, 22));
                if (rtl) {
                    checkLp.rightMargin = UiSheetComponents.dp(activity, 10);
                    row.addView(checkBadge, checkLp);
                    row.addView(labelTv, labelLp);
                } else {
                    labelLp.rightMargin = UiSheetComponents.dp(activity, 10);
                    row.addView(labelTv, labelLp);
                    row.addView(checkBadge, checkLp);
                }
            } else {
                row.addView(labelTv, labelLp);
            }

            row.setOnClickListener(v -> {
                if (chosen.equals(selected)) {
                    creditsSheet.popPage();
                    return;
                }
                Translator.setSelectedLanguage(chosen);
                if (onLanguageChanged != null) {
                    onLanguageChanged.run();
                }
                if (onRebuildRoot != null) {
                    onRebuildRoot.run();
                }
                creditsSheet.popPage();
            });

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                rowLp.topMargin = UiSheetComponents.dp(activity, 2);
            }
            card.addView(row, rowLp);
        }

        page.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (selectedRow != null) {
            final View targetRow = selectedRow;
            page.post(() -> {
                if (page.getParent() instanceof ScrollView) {
                    ScrollView sv = (ScrollView) page.getParent();
                    int h = sv.getHeight();
                    if (h > 0) {
                        sv.scrollTo(0, Math.max(0, targetRow.getTop() - h / 3));
                    }
                }
            });
        }
    }

    private static void bindUpdateStatusPill(
            TextView pillTv,
            GradientDrawable pillBg,
            UiDesign.Palette p,
            UpdateManager.State state,
            UpdateManager.ReleaseInfo info) {
        int readyGreen = p.tokens.successGreen;
        int readyBg = ContrastGuard.withAlpha(readyGreen, p.light ? 28 : 40);
        if (state == UpdateManager.State.READY_TO_INSTALL && info != null) {
            pillTv.setText(Translator.get(Keys.UpdateInstallAction) + " " + info.tag);
            pillTv.setTextColor(readyGreen);
            pillBg.setColor(readyBg);
        } else if (state == UpdateManager.State.INSTALLED_NEEDS_RESTART) {
            pillTv.setText(Translator.get(Keys.UpdateRestartAction));
            pillTv.setTextColor(readyGreen);
            pillBg.setColor(readyBg);
        } else if (state == UpdateManager.State.CHECKING) {
            pillTv.setText(Translator.get(Keys.UpdateChecking));
            pillTv.setTextColor(p.tokens.accentText);
            pillBg.setColor(p.accentSoft);
        } else if (state == UpdateManager.State.DOWNLOADING) {
            pillTv.setText(Translator.get(Keys.UpdateDownloading));
            pillTv.setTextColor(p.tokens.accentText);
            pillBg.setColor(p.accentSoft);
        } else if (BuildIdentity.isDevBuild()) {
            pillTv.setText(BuildIdentity.getDevBadgeLabel());
            pillTv.setTextColor(UiDesign.devBadgeTextColor(p));
            pillBg.setColor(UiDesign.devBadgeBgColor(p));
        } else {
            pillTv.setText(UpdateManager.getCurrentVersionTag());
            pillTv.setTextColor(p.tokens.accentText);
            pillBg.setColor(p.accentSoft);
        }
    }

    public static Map<String, JSONObject> collectContributorMeta(JSONObject obj) {
        if (obj == null) return Collections.emptyMap();
        Map<String, JSONObject> out = new LinkedHashMap<>();
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (key == null) continue;
            JSONObject meta = obj.optJSONObject(key);
            if (meta != null) {
                out.put(key.trim().toLowerCase(Locale.ROOT), meta);
            }
        }
        return out.isEmpty() ? Collections.emptyMap() : Collections.unmodifiableMap(out);
    }
}
