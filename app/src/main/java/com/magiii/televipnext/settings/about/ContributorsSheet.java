package com.magiii.televipnext.settings.about;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;

/**
 * Pushes an in-sheet Contributors page displaying live GitHub contributors in a 2-column Bento
 * grid with a proportional contribution share bar, plus Special Thanks entries.
 */
public final class ContributorsSheet {

    private ContributorsSheet() {}

    public static void pushInto(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            Map<String, JSONObject> contributorMeta,
            List<JSONObject> specialThanks) {
        if (activity == null || sheet == null) return;
        try {
            final ContributorsRepository.Listener[] listenerHolder = new ContributorsRepository.Listener[1];
            Runnable onPop = () -> {
                if (listenerHolder[0] != null) {
                    ContributorsRepository.removeListener(listenerHolder[0]);
                    listenerHolder[0] = null;
                }
            };
            LinearLayout page = sheet.pushPage(Translator.get(Keys.CreditsContributors), onPop);
            if (page == null) return;

            final LinearLayout bodyContainer = new LinearLayout(activity);
            bodyContainer.setOrientation(LinearLayout.VERTICAL);
            page.addView(bodyContainer, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            final int[] activeFilter = {-1};
            final boolean[] shareBarAnimated = {false};
            renderBody(
                    activity, p, mediumTf, boldTf, bodyContainer,
                    ContributorsRepository.getCached(), contributorMeta, specialThanks,
                    ContributorsRepository.isLoading(), activeFilter, shareBarAnimated,
                    sheet.dialog);

            listenerHolder[0] = (contributors, loading) -> {
                if (sheet.dialog.isShowing() && bodyContainer.isAttachedToWindow()) {
                    renderBody(
                            activity, p, mediumTf, boldTf, bodyContainer,
                            contributors, contributorMeta, specialThanks, loading, activeFilter,
                            shareBarAnimated, sheet.dialog);
                }
            };
            ContributorsRepository.addListener(listenerHolder[0]);
            ContributorsRepository.refreshIfNeeded();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void renderBody(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            LinearLayout bodyContainer,
            List<ContributorsRepository.Contributor> ghContributors,
            Map<String, JSONObject> contributorMeta,
            List<JSONObject> specialThanks,
            boolean loading,
            int[] activeFilter,
            boolean[] shareBarAnimated,
            Dialog dialog) {
        bodyContainer.removeAllViews();

        if (activeFilter[0] == 1 && specialThanks.isEmpty()) {
            activeFilter[0] = -1;
        }

        final boolean rtl = Translator.isRtl();
        int totalCount = ghContributors.size() + specialThanks.size();
        if (!ghContributors.isEmpty() && !specialThanks.isEmpty() && totalCount >= 6) {
            HorizontalScrollView filterScroll = new HorizontalScrollView(activity);
            filterScroll.setHorizontalScrollBarEnabled(false);
            filterScroll.setFillViewport(true);
            LinearLayout filterRow = new LinearLayout(activity);
            filterRow.setOrientation(LinearLayout.HORIZONTAL);
            filterRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            filterRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

            String[] labels = new String[]{
                    Translator.get(Keys.CommonCountBadge, Translator.get(Keys.DeletedFilterAll), totalCount),
                    Translator.get(Keys.CreditsContributors),
                    Translator.get(Keys.CreditsSpecialThanks)
            };
            float chipR = UiSheetComponents.dp(activity, 14);
            for (int i = 0; i < labels.length; i++) {
                final int target = i - 1;
                boolean selected = target == activeFilter[0];
                TextView chip = new TextView(activity);
                chip.setText(labels[i]);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                chip.setTypeface(mediumTf);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setMinHeight(UiSheetComponents.dp(activity, 40));
                chip.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 9),
                        UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 9));
                chip.setTextColor(selected ? p.tokens.accentText : p.textSecondary);
                if (selected) {
                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(chipR);
                    bg.setColor(p.accentSoft);
                    chip.setBackground(bg);
                } else {
                    chip.setBackground(UiDesign.createPillDrawable(p, chipR));
                }
                chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, chipR));
                UiDesign.attachPressScale(chip);
                chip.setOnClickListener(v -> {
                    if (activeFilter[0] != target) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        activeFilter[0] = target;
                        renderBody(
                                activity, p, mediumTf, boldTf, bodyContainer,
                                ghContributors, contributorMeta, specialThanks, loading, activeFilter,
                                shareBarAnimated, dialog);
                    }
                });
                LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) chipLp.setMarginStart(UiSheetComponents.dp(activity, 8));
                filterRow.addView(chip, chipLp);
            }
            filterScroll.addView(filterRow, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams fsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fsLp.bottomMargin = UiSheetComponents.dp(activity, 12);
            bodyContainer.addView(filterScroll, fsLp);
        }

        boolean addedCard = false;
        if (activeFilter[0] == -1 || activeFilter[0] == 0) {
            LinearLayout ghCard = new LinearLayout(activity);
            ghCard.setOrientation(LinearLayout.VERTICAL);
            ghCard.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
            ghCard.setClipToOutline(true);

            LinearLayout headerRow = UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf,
                    Translator.get(Keys.CreditsContributors),
                    CreditsItemRenderer.parseColorSafe("#2A85FF", p.accentBlue),
                    UiVectorIcons.ICON_CODE);
            if (!ghContributors.isEmpty()) {
                TextView countPill = new TextView(activity);
                countPill.setText(String.valueOf(ghContributors.size()));
                countPill.setTextColor(p.tokens.accentText);
                countPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                countPill.setTypeface(mediumTf);
                countPill.setSingleLine(true);
                countPill.setPadding(UiSheetComponents.dp(activity, 9), UiSheetComponents.dp(activity, 3),
                        UiSheetComponents.dp(activity, 9), UiSheetComponents.dp(activity, 3));
                GradientDrawable pillBg = new GradientDrawable();
                pillBg.setColor(p.accentSoft);
                pillBg.setCornerRadius(UiSheetComponents.dp(activity, 10));
                countPill.setBackground(pillBg);
                View spacer = new View(activity);
                if (rtl) {
                    headerRow.addView(countPill, 0, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    headerRow.addView(spacer, 1, new LinearLayout.LayoutParams(0, 1, 1f));
                } else {
                    headerRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
                    headerRow.addView(countPill, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                ghCard.addView(headerRow);

                boolean shouldAnimateBar = !shareBarAnimated[0];
                shareBarAnimated[0] = true;
                ghCard.addView(buildContributionShareBar(activity, p, ghContributors, rtl, shouldAnimateBar));
                ghCard.addView(UiSheetComponents.createDivider(activity, p));
                ghCard.addView(buildContributorsBentoGrid(
                        activity, p, mediumTf, boldTf, ghContributors, contributorMeta, dialog));
            } else {
                ghCard.addView(headerRow);
                if (loading) {
                    ghCard.addView(UiSheetComponents.createDivider(activity, p));
                    FrameLayout spinnerBox = new FrameLayout(activity);
                    spinnerBox.setPadding(0, UiSheetComponents.dp(activity, 16), 0, UiSheetComponents.dp(activity, 16));
                    ProgressBar progress = new ProgressBar(activity);
                    progress.setIndeterminateTintList(ColorStateList.valueOf(p.accentBlue));
                    FrameLayout.LayoutParams pbLp = new FrameLayout.LayoutParams(
                            UiSheetComponents.dp(activity, 22), UiSheetComponents.dp(activity, 22));
                    pbLp.gravity = Gravity.CENTER;
                    spinnerBox.addView(progress, pbLp);
                    ghCard.addView(spinnerBox, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                } else {
                    ghCard.addView(UiSheetComponents.createDivider(activity, p));
                    JSONObject fallback = new JSONObject();
                    try {
                        fallback.put("name", Translator.get(Keys.CreditsContributors));
                        fallback.put("role", "github.com/doandat943/TeleVip-Next-LSPosed");
                        fallback.put("icon", "code");
                        fallback.put("avatarBg", "#2A85FF");
                        fallback.put("url", ContributorsRepository.CONTRIBUTORS_WEB_URL);
                    } catch (Throwable ignored) {}
                    ghCard.addView(CreditsItemRenderer.buildItemRow(
                            activity, p, mediumTf, boldTf, fallback, dialog));
                }
            }

            bodyContainer.addView(ghCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addedCard = true;
        }

        if (!specialThanks.isEmpty() && (activeFilter[0] == -1 || activeFilter[0] == 1)) {
            LinearLayout specialCard = new LinearLayout(activity);
            specialCard.setOrientation(LinearLayout.VERTICAL);
            specialCard.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
            specialCard.setClipToOutline(true);
            specialCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf,
                    Translator.get(Keys.CreditsSpecialThanks),
                    CreditsItemRenderer.parseColorSafe("#FF9F0A", p.accentBlue),
                    UiVectorIcons.ICON_SPARKLES));
            for (JSONObject item : specialThanks) {
                specialCard.addView(UiSheetComponents.createDivider(activity, p));
                specialCard.addView(CreditsItemRenderer.buildItemRow(
                        activity, p, mediumTf, boldTf, item, dialog, false));
            }
            LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (addedCard) spLp.topMargin = UiSheetComponents.dp(activity, 12);
            bodyContainer.addView(specialCard, spLp);
        }
    }

    private static View buildContributionShareBar(
            Activity activity,
            UiDesign.Palette p,
            List<ContributorsRepository.Contributor> contributors,
            boolean rtl,
            boolean animate) {
        List<ContributorsRepository.ShareSegment> segments =
                ContributorsRepository.computeShareSegments(contributors, 6, 0.03f);

        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        GradientDrawable capsuleBg = new GradientDrawable();
        capsuleBg.setCornerRadius(UiSheetComponents.dp(activity, 3));
        capsuleBg.setColor(p.divider);
        bar.setBackground(capsuleBg);
        bar.setClipToOutline(true);

        int tailColor = p.light ? Color.argb(90, 130, 140, 155) : Color.argb(95, 154, 167, 184);
        int gapPx = UiSheetComponents.dp(activity, 2);
        int count = segments.size();
        for (int idx = 0; idx < count; idx++) {
            int segPos = rtl ? (count - 1 - idx) : idx;
            ContributorsRepository.ShareSegment seg = segments.get(segPos);
            int color = seg.contributorIndex >= 0
                    ? CreditsItemRenderer.resolveAutoAvatarColor(contributors.get(seg.contributorIndex).login, p.accentBlue)
                    : tailColor;

            View segView = new View(activity);
            segView.setBackgroundColor(color);
            LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, Math.max(0.025f, seg.fraction));
            if (idx > 0) {
                segLp.leftMargin = gapPx;
            }
            bar.addView(segView, segLp);
        }

        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiSheetComponents.dp(activity, 6));
        barLp.setMargins(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 2),
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
        bar.setLayoutParams(barLp);

        if (animate && areAnimationsEnabled(activity)) {
            bar.post(() -> {
                if (bar.getWidth() > 0) {
                    bar.setPivotX(rtl ? bar.getWidth() : 0f);
                    bar.setScaleX(0.15f);
                    bar.animate().scaleX(1f).setDuration(260).setInterpolator(new DecelerateInterpolator(2f)).start();
                }
            });
        }
        return bar;
    }

    private static boolean areAnimationsEnabled(Activity activity) {
        try {
            return Settings.Global.getFloat(
                    activity.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static View buildContributorsBentoGrid(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            List<ContributorsRepository.Contributor> contributors,
            Map<String, JSONObject> contributorMeta,
            Dialog dialog) {
        final boolean rtl = Translator.isRtl();
        int totalCommits = 0;
        for (ContributorsRepository.Contributor c : contributors) {
            totalCommits += Math.max(0, c.contributions);
        }

        LinearLayout grid = new LinearLayout(activity);
        grid.setOrientation(LinearLayout.VERTICAL);
        int pad = UiSheetComponents.dp(activity, 12);
        grid.setPadding(pad, pad, pad, pad);

        int gapPx = UiSheetComponents.dp(activity, 10);
        for (int i = 0; i < contributors.size(); i += 2) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

            View firstTile = buildBentoContributorCard(
                    activity, p, mediumTf, boldTf, contributors.get(i), contributorMeta, i, totalCommits, dialog);
            View secondTile;
            if (i + 1 < contributors.size()) {
                secondTile = buildBentoContributorCard(
                        activity, p, mediumTf, boldTf, contributors.get(i + 1), contributorMeta, i + 1, totalCommits, dialog);
            } else {
                secondTile = new View(activity);
                secondTile.setVisibility(View.INVISIBLE);
            }

            LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            rightLp.leftMargin = gapPx;

            if (rtl) {
                row.addView(secondTile, leftLp);
                row.addView(firstTile, rightLp);
            } else {
                row.addView(firstTile, leftLp);
                row.addView(secondTile, rightLp);
            }

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                rowLp.topMargin = gapPx;
            }
            grid.addView(row, rowLp);
        }
        return grid;
    }

    private static View buildBentoContributorCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            ContributorsRepository.Contributor contributor,
            Map<String, JSONObject> contributorMeta,
            int index,
            int totalCommits,
            Dialog dialog) {
        final boolean rtl = Translator.isRtl();
        int avatarColor = CreditsItemRenderer.resolveAutoAvatarColor(contributor.login, p.accentBlue);
        int rank = index + 1;
        int rankAccent = resolveRankAccent(rank, p.light, p.tokens.accentText);
        int baseSurface = ContrastGuard.compositeOver(p.cardFillTop, p.baseBg);
        rankAccent = ContrastGuard.ensureContrast(rankAccent, baseSurface, ContrastGuard.MIN_TEXT_CONTRAST);
        int rankSoft = Color.argb(p.light ? 34 : 46,
                Color.red(rankAccent), Color.green(rankAccent), Color.blue(rankAccent));

        LinearLayout tile = new LinearLayout(activity);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 12));
        float tileRadius = UiSheetComponents.dp(activity, p.usesFloatingChrome ? 16 : 12);
        tile.setBackground(UiDesign.createInsetSurfaceDrawable(p, tileRadius));
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, tileRadius));
        tile.setClipToOutline(true);
        UiDesign.attachPressScale(tile);

        // Top row: 40dp monogram orb + spacer + #rank pill
        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        TextView orb = new TextView(activity);
        orb.setText(CreditsItemRenderer.extractInitial(contributor.login, ""));
        orb.setTextColor(CreditsItemRenderer.monogramTextColor(p, avatarColor));
        orb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        orb.setTypeface(boldTf);
        orb.setGravity(Gravity.CENTER);
        orb.setBackground(CreditsItemRenderer.createMonogramOrbDrawable(p, avatarColor));

        TextView rankPill = new TextView(activity);
        rankPill.setText("#" + rank);
        rankPill.setTextColor(rankAccent);
        rankPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        rankPill.setTypeface(boldTf);
        rankPill.setSingleLine(true);
        rankPill.setPadding(UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 3),
                UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 3));
        GradientDrawable rankBg = new GradientDrawable();
        rankBg.setCornerRadius(UiSheetComponents.dp(activity, 9));
        rankBg.setColor(rankSoft);
        rankPill.setBackground(rankBg);

        LinearLayout.LayoutParams orbLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 40), UiSheetComponents.dp(activity, 40));
        LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(0, 1, 1f);
        LinearLayout.LayoutParams rankLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            topRow.addView(rankPill, rankLp);
            topRow.addView(new View(activity), spacerLp);
            topRow.addView(orb, orbLp);
        } else {
            topRow.addView(orb, orbLp);
            topRow.addView(new View(activity), spacerLp);
            topRow.addView(rankPill, rankLp);
        }
        tile.addView(topRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Middle: GitHub login + optional role/language metadata
        TextView nameTv = new TextView(activity);
        nameTv.setText(contributor.login);
        nameTv.setTextColor(p.textPrimary);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        nameTv.setTypeface(boldTf);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        nameTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLp.topMargin = UiSheetComponents.dp(activity, 10);
        tile.addView(nameTv, nameLp);

        JSONObject meta = contributorMeta != null
                ? contributorMeta.get(contributor.login.toLowerCase(Locale.ROOT))
                : null;
        String roleLabel = meta != null ? CreditsItemRenderer.resolveItemRole(meta) : "";
        if (!TextUtils.isEmpty(roleLabel)) {
            TextView roleTv = new TextView(activity);
            roleTv.setText(roleLabel);
            roleTv.setTextColor(p.tokens.accentText);
            roleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            roleTv.setTypeface(mediumTf);
            roleTv.setSingleLine(true);
            roleTv.setEllipsize(TextUtils.TruncateAt.END);
            roleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            roleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams roleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            roleLp.topMargin = UiSheetComponents.dp(activity, 2);
            tile.addView(roleTv, roleLp);
        }

        tile.addView(new View(activity), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom: colored dot + "<contributions> · <sharePct>%"
        int sharePct = ContributorsRepository.computeSharePercent(contributor.contributions, totalCommits);
        LinearLayout bottomRow = new LinearLayout(activity);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        bottomRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        View dot = new View(activity);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(avatarColor);
        dot.setBackground(dotBg);
        int dotSize = UiSheetComponents.dp(activity, 7);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dotSize, dotSize);

        TextView statsTv = new TextView(activity);
        statsTv.setText(contributor.contributions + " \u00b7 " + sharePct + "%");
        statsTv.setTextColor(p.textSecondary);
        statsTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        statsTv.setTypeface(mediumTf);
        statsTv.setSingleLine(true);
        statsTv.setEllipsize(TextUtils.TruncateAt.END);
        statsTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        statsTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams statsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        if (rtl) {
            dotLp.leftMargin = UiSheetComponents.dp(activity, 6);
            bottomRow.addView(statsTv, statsLp);
            bottomRow.addView(dot, dotLp);
        } else {
            dotLp.rightMargin = UiSheetComponents.dp(activity, 6);
            bottomRow.addView(dot, dotLp);
            bottomRow.addView(statsTv, statsLp);
        }
        LinearLayout.LayoutParams botLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        botLp.topMargin = UiSheetComponents.dp(activity, 6);
        tile.addView(bottomRow, botLp);

        tile.setOnClickListener(v -> CreditsItemRenderer.openUrl(activity, contributor.url, dialog));
        return tile;
    }

    private static int resolveRankAccent(int rank, boolean light, int fallback) {
        if (rank == 1) return light ? Color.rgb(180, 83, 9) : Color.rgb(245, 158, 11);
        if (rank == 2) return light ? Color.rgb(71, 85, 105) : Color.rgb(148, 163, 184);
        if (rank == 3) return light ? Color.rgb(154, 52, 18) : Color.rgb(217, 119, 6);
        return fallback;
    }
}
