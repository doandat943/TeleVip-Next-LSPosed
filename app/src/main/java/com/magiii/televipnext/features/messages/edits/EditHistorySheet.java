package com.magiii.televipnext.features.messages.edits;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.features.storage.SmartSavePathBuilder;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.vault.VaultMediaStore;
import java.io.File;
import java.util.Locale;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Edits History bottom sheet styled to match TeleVip Next Settings
 * using shared {@link UiDesign} surfaces, segmented tabs, icon badges, and line+word diff.
 */
public final class EditHistorySheet {

    public static final class VersionEntry {
        public final int versionNumber;
        public final String text;
        public final String formattedDate;
        public final boolean isCurrent;
        public final String mediaSummary;
        public final String mediaPath;

        public VersionEntry(int versionNumber, String text, String formattedDate, boolean isCurrent) {
            this(versionNumber, text, formattedDate, isCurrent, "", "");
        }

        public VersionEntry(
                int versionNumber,
                String text,
                String formattedDate,
                boolean isCurrent,
                String mediaSummary,
                String mediaPath) {
            this.versionNumber = versionNumber;
            this.text = text != null ? text : "";
            this.formattedDate = formattedDate != null ? formattedDate : "";
            this.isCurrent = isCurrent;
            this.mediaSummary = mediaSummary != null ? mediaSummary : "";
            this.mediaPath = mediaPath != null ? mediaPath : "";
        }
    }

    private static final Pattern WORD_TOKEN_PATTERN = Pattern.compile("\\S+|[ \\t]+");

    private static final int OP_SAME = 0;
    private static final int OP_DEL = 1;
    private static final int OP_ADD = 2;

    private static final class LineOp {
        final int op;
        final String text;

        LineOp(int op, String text) {
            this.op = op;
            this.text = text;
        }
    }

    private static final class DiffColors {
        final int copyBg;
        final int copyText;
        final int delBg;
        final int delText;
        final int addBg;
        final int addText;

        DiffColors(UiDesign.Palette p) {
            copyBg = p.accentSoft;
            copyText = ContrastGuard.ensureContrast(
                    p.tokens.accentText,
                    ContrastGuard.compositeOver(p.accentSoft, p.cardFillTop),
                    ContrastGuard.MIN_TEXT_CONTRAST);
            if (p.light) {
                delBg = Color.argb(24, 220, 38, 38);
                delText = Color.rgb(148, 60, 60);
                addBg = Color.argb(28, 22, 163, 74);
                addText = Color.rgb(16, 118, 56);
            } else {
                delBg = Color.argb(36, 248, 113, 113);
                delText = Color.rgb(230, 130, 130);
                addBg = Color.argb(36, 52, 211, 153);
                addText = Color.rgb(74, 222, 128);
            }
        }
    }

    private EditHistorySheet() {}

    public static void show(Activity activity, String title, int msgId, List<VersionEntry> chronologicalEntries) {
        show(activity, title, msgId, chronologicalEntries, null);
    }

    public static void show(
            Activity activity,
            String title,
            int msgId,
            List<VersionEntry> chronologicalEntries,
            final Runnable onJump) {
        if (activity == null || activity.isFinishing()
                || chronologicalEntries == null || chronologicalEntries.isEmpty()) return;

        final boolean light = Theme.isLight();
        final boolean rtl = Translator.isRtl();
        final UiDesign.Palette p = UiDesign.Palette.of(light);
        final DiffColors dc = new DiffColors(p);
        final Typeface mediumTf = AndroidHelpers.mediumTypeface();
        final Typeface boldTf = Typeface.DEFAULT_BOLD;

        final int[] tabState = new int[]{0}; // 0 = History, 1 = Changes
        final boolean[] showUnchangedDiff = new boolean[]{true};
        final Runnable[] pendingRerender = new Runnable[1];
        final AtomicBoolean dismissed = new AtomicBoolean(false);

        String headerTitle = !TextUtils.isEmpty(title) ? title : Translator.get(Keys.EditsHistory);
        int total = chronologicalEntries.size();
        String subStr;
        if (msgId > 0) {
            String fmtKey = total == 1 ? Keys.MessageVersionSummaryOne : Keys.MessageVersionSummaryMany;
            subStr = String.format(Translator.get(fmtKey), msgId, total);
        } else {
            String fmtKey = total == 1 ? Keys.VersionsCountOne : Keys.VersionsCountMany;
            subStr = String.format(Translator.get(fmtKey), total);
        }

        UiBottomSheet bottomSheet = UiBottomSheet.create(
                activity, p, mediumTf, headerTitle, subStr, 0.84f, 700);
        bottomSheet.dialog.setOnDismissListener(d -> {
            dismissed.set(true);
            if (pendingRerender[0] != null) {
                MainThread.removeCallbacks(pendingRerender[0]);
                pendingRerender[0] = null;
            }
        });

        // Segmented Pill Tabs ("History" | "Changes") with swipeable independent scroll views
        if (total >= 2) {
            UiBottomSheet.TabController tabs = bottomSheet.setupTabs(
                    new String[]{
                            Translator.get(Keys.HistoryTab),
                            Translator.get(Keys.ChangesTab)
                    },
                    tabState[0]);
            final LinearLayout historyStack = tabs.pages[0];
            final LinearLayout changesStack = tabs.pages[1];

            renderCardsStack(
                    activity, bottomSheet, historyStack, p, dc, mediumTf, boldTf, rtl,
                    chronologicalEntries, false, showUnchangedDiff,
                    onJump, dismissed, pendingRerender, null);

            final Runnable renderChanges = new Runnable() {
                @Override
                public void run() {
                    if (dismissed.get() || activity.isFinishing()) return;
                    renderCardsStack(
                            activity, bottomSheet, changesStack, p, dc, mediumTf, boldTf, rtl,
                            chronologicalEntries, true, showUnchangedDiff,
                            onJump, dismissed, pendingRerender, this);
                }
            };
            renderChanges.run();
            tabs.setOnTabChangedListener(index -> tabState[0] = index);
        } else {
            renderCardsStack(
                    activity, bottomSheet, bottomSheet.content, p, dc, mediumTf, boldTf, rtl,
                    chronologicalEntries, false, showUnchangedDiff,
                    onJump, dismissed, pendingRerender, null);
        }

        bottomSheet.present(light);
    }

    private static void renderCardsStack(
            final Activity activity,
            final UiBottomSheet bottomSheet,
            final LinearLayout stack,
            final UiDesign.Palette p,
            final DiffColors dc,
            final Typeface mediumTf,
            final Typeface boldTf,
            final boolean rtl,
            final List<VersionEntry> chronologicalEntries,
            final boolean isChangesTab,
            final boolean[] showUnchangedDiff,
            final Runnable onJump,
            final AtomicBoolean dismissed,
            final Runnable[] pendingRerender,
            final Runnable rerenderCards) {

        stack.removeAllViews();
        final int total = chronologicalEntries.size();
        final int accentTitleColor = ContrastGuard.ensureContrast(
                p.tokens.accentText, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST);

        // Card 0 (Changes tab only): "Show unchanged lines" switch card
        if (isChangesTab) {
            LinearLayout filterCard = new LinearLayout(activity);
            filterCard.setOrientation(LinearLayout.HORIZONTAL);
            filterCard.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            filterCard.setGravity(Gravity.CENTER_VERTICAL);
            filterCard.setBackground(UiDesign.createCardDrawable(p, AndroidHelpers.dp(activity, p.cardRadiusDp)));
            filterCard.setForeground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, p.cardRadiusDp)));
            filterCard.setClipToOutline(true);
            filterCard.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10));
            LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fLp.bottomMargin = AndroidHelpers.dp(activity, 12);
            stack.addView(filterCard, fLp);

            View badge = new View(activity);
            badge.setBackground(createBadgeDrawable(activity, p, Color.parseColor("#26A6C8"), gitCompareGlyph()));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 28), AndroidHelpers.dp(activity, 28));
            bLp.setMarginEnd(AndroidHelpers.dp(activity, 10));
            filterCard.addView(badge, bLp);

            LinearLayout textCol = new LinearLayout(activity);
            textCol.setOrientation(LinearLayout.VERTICAL);
            filterCard.addView(textCol, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView ft = new TextView(activity);
            ft.setText(Translator.get(Keys.ShowUnchangedLines));
            ft.setTextColor(p.textPrimary);
            ft.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            ft.setTypeface(mediumTf);
            ft.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            ft.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            textCol.addView(ft);

            TextView fs = new TextView(activity);
            fs.setText(Translator.get(Keys.HideContextLines));
            fs.setTextColor(p.textMuted);
            fs.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            fs.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            fs.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            textCol.addView(fs);

            final UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, showUnchangedDiff[0], p);
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 48), AndroidHelpers.dp(activity, 28));
            swLp.setMarginStart(AndroidHelpers.dp(activity, 10));
            filterCard.addView(sw, swLp);

            Runnable toggleFilter = () -> {
                showUnchangedDiff[0] = !showUnchangedDiff[0];
                sw.setChecked(showUnchangedDiff[0], true);
                sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (pendingRerender[0] != null) {
                    MainThread.removeCallbacks(pendingRerender[0]);
                }
                Runnable scheduled = () -> {
                    pendingRerender[0] = null;
                    if (!dismissed.get() && !activity.isFinishing() && rerenderCards != null) {
                        rerenderCards.run();
                    }
                };
                pendingRerender[0] = scheduled;
                MainThread.postDelayed(scheduled, 200L);
            };
            filterCard.setOnClickListener(v -> toggleFilter.run());
            sw.setOnClickListener(v -> toggleFilter.run());
        }

        // Card 1: Current Version Card
        final VersionEntry currentEntry = chronologicalEntries.get(total - 1);
        final VersionEntry prevToCurrent = total >= 2 ? chronologicalEntries.get(total - 2) : null;

        LinearLayout currentCard = new LinearLayout(activity);
        currentCard.setOrientation(LinearLayout.VERTICAL);
        currentCard.setBackground(UiDesign.createCardDrawable(p, AndroidHelpers.dp(activity, p.cardRadiusDp)));
        currentCard.setClipToOutline(true);
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ccLp.bottomMargin = AndroidHelpers.dp(activity, 12);
        stack.addView(currentCard, ccLp);

        LinearLayout ccHeader = new LinearLayout(activity);
        ccHeader.setOrientation(LinearLayout.HORIZONTAL);
        ccHeader.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        ccHeader.setGravity(Gravity.CENTER_VERTICAL);
        ccHeader.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 13), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10));
        currentCard.addView(ccHeader, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View ccBadge = new View(activity);
        ccBadge.setBackground(createBadgeDrawable(activity, p, Color.parseColor("#26A6C8"), checkCircleGlyph()));
        LinearLayout.LayoutParams ccbLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 28), AndroidHelpers.dp(activity, 28));
        ccbLp.setMarginEnd(AndroidHelpers.dp(activity, 10));
        ccHeader.addView(ccBadge, ccbLp);

        LinearLayout titleWrap = new LinearLayout(activity);
        titleWrap.setOrientation(LinearLayout.HORIZONTAL);
        titleWrap.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        titleWrap.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams twLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        twLp.setMarginEnd(AndroidHelpers.dp(activity, 8));

        TextView ccTitle = new TextView(activity);
        ccTitle.setText(Translator.get(Keys.CurrentVersion));
        ccTitle.setTextColor(accentTitleColor);
        ccTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        ccTitle.setTypeface(boldTf);
        ccTitle.setSingleLine(true);
        ccTitle.setEllipsize(TextUtils.TruncateAt.END);
        ccTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        ccTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams cctLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cctLp.setMarginEnd(AndroidHelpers.dp(activity, 8));
        titleWrap.addView(ccTitle, cctLp);

        TextView latestPill = new TextView(activity);
        latestPill.setText(Translator.get(Keys.LatestBadge));
        latestPill.setTextColor(dc.copyText);
        latestPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        latestPill.setTypeface(boldTf);
        latestPill.setSingleLine(true);
        latestPill.setEllipsize(TextUtils.TruncateAt.END);
        latestPill.setPadding(AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 2), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 2));
        latestPill.setBackground(createSolidPillBg(dc.copyBg, AndroidHelpers.dp(activity, 12)));
        titleWrap.addView(latestPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ccHeader.addView(titleWrap, twLp);

        final String copyLabel = Translator.get(Keys.CopyAction);
        View ccCopy = buildCopyPillButton(activity, dc, p.ripple, rtl, copyLabel, copyGlyph(dc.copyText), v -> {
            AndroidHelpers.copyToClipboard(activity, currentEntry.text);
            bottomSheet.showToast(Translator.get(Keys.CopiedCurrent));
        });
        ccHeader.addView(ccCopy);

        addDivider(activity, currentCard, p.divider);

        LinearLayout ccBody = new LinearLayout(activity);
        ccBody.setOrientation(LinearLayout.VERTICAL);
        ccBody.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 14));
        currentCard.addView(ccBody, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (!TextUtils.isEmpty(currentEntry.formattedDate)) {
            TextView dateTv = new TextView(activity);
            dateTv.setText(currentEntry.formattedDate);
            dateTv.setTextColor(p.textMuted);
            dateTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            dateTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            dateTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.bottomMargin = AndroidHelpers.dp(activity, 6);
            ccBody.addView(dateTv, dLp);
        }

        renderVersionMediaAttachment(activity, bottomSheet, ccBody, p, dc, rtl, currentEntry, dismissed);

        TextView currentTextTv = new TextView(activity);
        currentTextTv.setTextColor(p.textPrimary);
        currentTextTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        currentTextTv.setLineSpacing(AndroidHelpers.dp(activity, 2), 1.32f);
        currentTextTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        currentTextTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        currentTextTv.setTextIsSelectable(true);
        if (isChangesTab && prevToCurrent != null) {
            CharSequence diff = buildLineWordDiff(prevToCurrent.text, currentEntry.text, dc, p, showUnchangedDiff[0]);
            if (TextUtils.isEmpty(diff)) {
                currentTextTv.setTextColor(p.textMuted);
                if (!prevToCurrent.mediaSummary.equals(currentEntry.mediaSummary)) {
                    currentTextTv.setText(Translator.get(Keys.VaultMediaChanged));
                } else {
                    currentTextTv.setText(currentEntry.text.isEmpty()
                            ? Translator.get(Keys.VaultCaptionEmpty) : Translator.get(Keys.NoTextChangesPrev));
                }
            } else {
                currentTextTv.setText(diff);
            }
        } else if (currentEntry.text.isEmpty()) {
            currentTextTv.setTextColor(p.textMuted);
            currentTextTv.setTypeface(null, Typeface.ITALIC);
            currentTextTv.setText(Translator.get(Keys.VaultCaptionEmpty));
        } else {
            currentTextTv.setText(currentEntry.text);
        }
        ccBody.addView(currentTextTv, UiSheetComponents.matchWrap());

        // Card 2: Previous Edits Card (when >= 2 versions exist)
        if (total >= 2) {
            LinearLayout prevCard = new LinearLayout(activity);
            prevCard.setOrientation(LinearLayout.VERTICAL);
            prevCard.setBackground(UiDesign.createCardDrawable(p, AndroidHelpers.dp(activity, p.cardRadiusDp)));
            prevCard.setClipToOutline(true);
            LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stack.addView(prevCard, pcLp);

            LinearLayout pcHeader = new LinearLayout(activity);
            pcHeader.setOrientation(LinearLayout.HORIZONTAL);
            pcHeader.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            pcHeader.setGravity(Gravity.CENTER_VERTICAL);
            pcHeader.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 13), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10));
            prevCard.addView(pcHeader, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            View pcBadge = new View(activity);
            pcBadge.setBackground(createBadgeDrawable(activity, p, Color.parseColor("#7C4DFF"), historyGlyph()));
            LinearLayout.LayoutParams pcbLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 28), AndroidHelpers.dp(activity, 28));
            pcbLp.setMarginEnd(AndroidHelpers.dp(activity, 10));
            pcHeader.addView(pcBadge, pcbLp);

            TextView pcTitle = new TextView(activity);
            pcTitle.setText(Translator.get(Keys.PreviousEdits));
            pcTitle.setTextColor(accentTitleColor);
            pcTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            pcTitle.setTypeface(boldTf);
            pcTitle.setSingleLine(true);
            pcTitle.setEllipsize(TextUtils.TruncateAt.END);
            pcTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            pcTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams pctLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            pctLp.setMarginEnd(AndroidHelpers.dp(activity, 8));
            pcHeader.addView(pcTitle, pctLp);

            View copyAllBtn = buildCopyPillButton(activity, dc, p.ripple, rtl,
                    Translator.get(Keys.CopyAllAction),
                    copyCheckGlyph(dc.copyText), v -> {
                StringBuilder all = new StringBuilder();
                for (int r = total - 1; r >= 0; r--) {
                    VersionEntry e = chronologicalEntries.get(r);
                    if (all.length() > 0) all.append("\n\n");
                    String lbl = formatVersionLabel(e, r);
                    all.append("[").append(lbl);
                    if (!TextUtils.isEmpty(e.formattedDate)) {
                        all.append(" \u00B7 ").append(e.formattedDate);
                    }
                    all.append("]\n").append(e.text);
                }
                AndroidHelpers.copyToClipboard(activity, all.toString());
                bottomSheet.showToast(String.format(Translator.get(Keys.CopiedAllVersions), total));
            });
            pcHeader.addView(copyAllBtn);

            for (int rev = total - 2; rev >= 0; rev--) {
                final int idx = rev;
                final VersionEntry entry = chronologicalEntries.get(idx);
                final VersionEntry prevEntry = idx > 0 ? chronologicalEntries.get(idx - 1) : null;
                final String rowLabel = formatVersionLabel(entry, idx);

                addDivider(activity, prevCard, p.divider);

                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12));
                prevCard.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout metaRow = new LinearLayout(activity);
                metaRow.setOrientation(LinearLayout.HORIZONTAL);
                metaRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                metaRow.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mLp.bottomMargin = AndroidHelpers.dp(activity, 6);
                row.addView(metaRow, mLp);

                LinearLayout labelCol = new LinearLayout(activity);
                labelCol.setOrientation(LinearLayout.HORIZONTAL);
                labelCol.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                labelCol.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lcLp.setMarginEnd(AndroidHelpers.dp(activity, 8));
                metaRow.addView(labelCol, lcLp);

                TextView lblTv = new TextView(activity);
                lblTv.setText(rowLabel);
                lblTv.setTextColor(p.textPrimary);
                lblTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                lblTv.setTypeface(boldTf);
                lblTv.setSingleLine(true);
                lblTv.setEllipsize(TextUtils.TruncateAt.END);
                labelCol.addView(lblTv);

                if (!TextUtils.isEmpty(entry.formattedDate)) {
                    TextView tsTv = new TextView(activity);
                    tsTv.setText("  \u00B7  " + entry.formattedDate);
                    tsTv.setTextColor(p.textMuted);
                    tsTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    tsTv.setSingleLine(true);
                    tsTv.setEllipsize(TextUtils.TruncateAt.END);
                    labelCol.addView(tsTv);
                }

                View rowCopy = buildCopyPillButton(activity, dc, p.ripple, rtl, copyLabel, copyGlyph(dc.copyText), v -> {
                    AndroidHelpers.copyToClipboard(activity, entry.text);
                    bottomSheet.showToast(String.format(Translator.get(Keys.CopiedItem), rowLabel));
                });
                metaRow.addView(rowCopy);

                renderVersionMediaAttachment(activity, bottomSheet, row, p, dc, rtl, entry, dismissed);

                TextView bodyTv = new TextView(activity);
                bodyTv.setTextColor(p.textPrimary);
                bodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                bodyTv.setLineSpacing(AndroidHelpers.dp(activity, 2), 1.32f);
                bodyTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                bodyTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                bodyTv.setTextIsSelectable(true);
                if (isChangesTab && prevEntry != null) {
                    CharSequence diff = buildLineWordDiff(prevEntry.text, entry.text, dc, p, showUnchangedDiff[0]);
                    if (TextUtils.isEmpty(diff)) {
                        bodyTv.setTextColor(p.textMuted);
                        if (!prevEntry.mediaSummary.equals(entry.mediaSummary)) {
                            bodyTv.setText(Translator.get(Keys.VaultMediaChanged));
                        } else {
                            bodyTv.setText(entry.text.isEmpty()
                                    ? Translator.get(Keys.VaultCaptionEmpty) : Translator.get(Keys.NoTextChanges));
                        }
                    } else {
                        bodyTv.setText(diff);
                    }
                } else if (entry.text.isEmpty()) {
                    bodyTv.setTextColor(p.textMuted);
                    bodyTv.setTypeface(null, Typeface.ITALIC);
                    bodyTv.setText(Translator.get(Keys.VaultCaptionEmpty));
                } else {
                    bodyTv.setText(entry.text);
                }
                row.addView(bodyTv, UiSheetComponents.matchWrap());
            }
        }

        if (onJump != null) {
            int jumpFg = ContrastGuard.ensureContrast(
                    p.tokens.successGreen,
                    ContrastGuard.compositeOver(p.nativeChipOnBg, p.baseBg),
                    ContrastGuard.MIN_TEXT_CONTRAST);
            TextView jumpBtn = new TextView(activity);
            jumpBtn.setText(Translator.get(Keys.DeletedJumpToMessage));
            jumpBtn.setTextColor(jumpFg);
            jumpBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            jumpBtn.setTypeface(mediumTf);
            jumpBtn.setGravity(Gravity.CENTER);
            jumpBtn.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10));
            jumpBtn.setBackground(createSolidPillBg(p.nativeChipOnBg, AndroidHelpers.dp(activity, 14)));
            jumpBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 14)));
            UiDesign.attachPressScale(jumpBtn);
            jumpBtn.setOnClickListener(v -> {
                bottomSheet.dismiss();
                onJump.run();
            });
            LinearLayout.LayoutParams jLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 44));
            jLp.topMargin = AndroidHelpers.dp(activity, 12);
            stack.addView(jumpBtn, jLp);
        }

        // Muted Settings-Style Footer Note
        TextView noteTv = new TextView(activity);
        noteTv.setText(Translator.get(Keys.EditHistoryFooterNote));
        noteTv.setTextColor(p.textMuted);
        noteTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        noteTv.setLineSpacing(0f, 1.35f);
        noteTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        noteTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteLp.setMargins(AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8), 0);
        stack.addView(noteTv, noteLp);
    }

    private static void renderVersionMediaAttachment(
            final Activity activity,
            final UiBottomSheet bottomSheet,
            final LinearLayout container,
            final UiDesign.Palette p,
            final DiffColors dc,
            final boolean rtl,
            final VersionEntry entry,
            final AtomicBoolean dismissed) {
        if (entry == null) return;
        boolean hasSaved = VaultMediaStore.hasSavedFile(entry.mediaPath);
        if (entry.mediaSummary.isEmpty() && !hasSaved) return;

        LinearLayout mediaWrap = new LinearLayout(activity);
        mediaWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mwLp = UiSheetComponents.matchWrap();
        mwLp.bottomMargin = AndroidHelpers.dp(activity, 6);

        if (hasSaved && VaultMediaStore.isImageFile(entry.mediaPath)) {
            final ImageView iv = new ImageView(activity);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setAdjustViewBounds(true);
            iv.setMaxHeight(AndroidHelpers.dp(activity, 160));
            iv.setBackground(createSolidPillBg(p.nativeMutedPillBg, AndroidHelpers.dp(activity, 10)));
            iv.setClipToOutline(true);
            iv.setVisibility(View.GONE);
            LinearLayout.LayoutParams ivLp = UiSheetComponents.matchWrap();
            ivLp.bottomMargin = AndroidHelpers.dp(activity, 6);
            mediaWrap.addView(iv, ivLp);
            final String path = entry.mediaPath;
            ModuleStorage.getStorage().post(() -> {
                Bitmap bmp = VaultMediaStore.decodeSampledBitmap(path, 512);
                if (bmp == null) return;
                MainThread.post(() -> {
                    if (dismissed.get() || activity.isFinishing()) {
                        bmp.recycle();
                        return;
                    }
                    iv.setImageBitmap(bmp);
                    iv.setVisibility(View.VISIBLE);
                });
            });
        }

        LinearLayout infoBar = new LinearLayout(activity);
        infoBar.setOrientation(LinearLayout.HORIZONTAL);
        infoBar.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        infoBar.setGravity(Gravity.CENTER_VERTICAL);

        if (!entry.mediaSummary.isEmpty()) {
            TextView pill = new TextView(activity);
            pill.setText(entry.mediaSummary);
            pill.setTextColor(dc.copyText);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            pill.setTypeface(Typeface.DEFAULT_BOLD);
            pill.setPadding(AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 3),
                    AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 3));
            pill.setBackground(createSolidPillBg(dc.copyBg, AndroidHelpers.dp(activity, 10)));
            LinearLayout.LayoutParams pLp = UiSheetComponents.wrapWrap();
            pLp.setMarginEnd(AndroidHelpers.dp(activity, 8));
            infoBar.addView(pill, pLp);
        }

        if (hasSaved) {
            final File mediaFile = new File(entry.mediaPath);
            View openPill = buildCopyPillButton(
                    activity, dc, p.ripple, rtl, Translator.get(Keys.DeletedOpenMedia), null, v ->
                            ModuleStorage.getStorage().post(() -> {
                                String relPath = SmartSavePathBuilder.buildVaultExportRelativePath(StoragePathConfig.load());
                                VaultMediaStore.ExportResult res = VaultMediaStore.exportToDownloads(activity, mediaFile, relPath);
                                MainThread.post(() -> {
                                    if (dismissed.get() || activity.isFinishing()) return;
                                    if (res == null) {
                                        bottomSheet.showToast(Translator.get(Keys.DeletedExportFailed));
                                        return;
                                    }
                                    if (res.contentUri != null) {
                                        try {
                                            Intent viewIntent = new Intent(Intent.ACTION_VIEW);
                                            viewIntent.setDataAndType(res.contentUri, res.mimeType);
                                            viewIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                                            activity.startActivity(viewIntent);
                                            return;
                                        } catch (Throwable ignored) {}
                                    }
                                    bottomSheet.showToast(String.format(Locale.getDefault(),
                                            Translator.get(Keys.DeletedMediaSavedTo), res.displayTarget));
                                });
                            }));
            infoBar.addView(openPill);
        }

        if (infoBar.getChildCount() > 0) {
            mediaWrap.addView(infoBar, UiSheetComponents.matchWrap());
        }
        container.addView(mediaWrap, mwLp);
    }

    private static String formatVersionLabel(VersionEntry entry, int chronologicalIndex) {
        if (entry.isCurrent) return Translator.get(Keys.CurrentVersion);
        if (chronologicalIndex == 0) return Translator.get(Keys.OriginalVersion);
        return String.format(Translator.get(Keys.EditVersionNum), entry.versionNumber);
    }

    private static View buildCopyPillButton(
            Context ctx,
            DiffColors dc,
            int rippleColor,
            boolean rtl,
            String text,
            Drawable icon,
            View.OnClickListener onClick) {
        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        pill.setGravity(Gravity.CENTER);
        pill.setMinimumHeight(AndroidHelpers.dp(ctx, 40));
        pill.setPadding(AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 8));
        float r = AndroidHelpers.dp(ctx, 10);
        pill.setBackground(createSolidPillBg(dc.copyBg, r));
        pill.setForeground(UiDesign.createPillRippleOverlay(rippleColor, r));
        UiDesign.attachPressScale(pill);
        pill.setOnClickListener(onClick);

        if (icon != null) {
            ImageView iv = new ImageView(ctx);
            iv.setImageDrawable(icon);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(ctx, 13), AndroidHelpers.dp(ctx, 13));
            iLp.setMarginEnd(AndroidHelpers.dp(ctx, 5));
            pill.addView(iv, iLp);
        }

        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(dc.copyText);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        pill.addView(tv);
        return pill;
    }

    private static void addDivider(Context ctx, LinearLayout parent, int color) {
        View d = new View(ctx);
        d.setBackgroundColor(color);
        int h = Math.max(1, Math.round(ctx.getResources().getDisplayMetrics().density * 0.7f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h);
        lp.leftMargin = AndroidHelpers.dp(ctx, 16);
        lp.rightMargin = AndroidHelpers.dp(ctx, 16);
        parent.addView(d, lp);
    }

    /**
     * Line-by-line LCS diff with inline word-level diff when a delete block pairs cleanly with an add block.
     */
    private static CharSequence buildLineWordDiff(
            String prevText, String currText, DiffColors dc, UiDesign.Palette p, boolean showUnchanged) {
        if (prevText == null) prevText = "";
        if (currText == null) currText = "";

        List<String> linesA = splitLines(prevText);
        List<String> linesB = splitLines(currText);
        if (linesA.size() > 200 || linesB.size() > 200) {
            return currText;
        }

        int n = linesA.size();
        int m = linesB.size();
        int[][] lcs = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                if (linesA.get(i).equals(linesB.get(j))) {
                    lcs[i][j] = lcs[i + 1][j + 1] + 1;
                } else {
                    lcs[i][j] = Math.max(lcs[i + 1][j], lcs[i][j + 1]);
                }
            }
        }

        List<LineOp> ops = new ArrayList<>();
        int i = 0, j = 0;
        while (i < n && j < m) {
            if (linesA.get(i).equals(linesB.get(j))) {
                ops.add(new LineOp(OP_SAME, linesA.get(i)));
                i++;
                j++;
            } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
                ops.add(new LineOp(OP_DEL, linesA.get(i)));
                i++;
            } else {
                ops.add(new LineOp(OP_ADD, linesB.get(j)));
                j++;
            }
        }
        while (i < n) ops.add(new LineOp(OP_DEL, linesA.get(i++)));
        while (j < m) ops.add(new LineOp(OP_ADD, linesB.get(j++)));

        SpannableStringBuilder ssb = new SpannableStringBuilder();
        int idx = 0;
        while (idx < ops.size()) {
            LineOp op = ops.get(idx);
            if (op.op == OP_SAME) {
                if (showUnchanged) {
                    appendLineBreakIfNeeded(ssb);
                    int s = ssb.length();
                    ssb.append(op.text);
                    ssb.setSpan(new ForegroundColorSpan(p.textPrimary), s, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                idx++;
                continue;
            }

            List<String> dels = new ArrayList<>();
            while (idx < ops.size() && ops.get(idx).op == OP_DEL) {
                dels.add(ops.get(idx).text);
                idx++;
            }
            List<String> adds = new ArrayList<>();
            while (idx < ops.size() && ops.get(idx).op == OP_ADD) {
                adds.add(ops.get(idx).text);
                idx++;
            }

            int pairCount = Math.min(dels.size(), adds.size());
            int k = 0;
            for (; k < pairCount; k++) {
                appendLineBreakIfNeeded(ssb);
                appendInlineWordDiff(ssb, dels.get(k), adds.get(k), dc, p);
            }
            for (int d = k; d < dels.size(); d++) {
                appendLineBreakIfNeeded(ssb);
                appendDiffSpan(ssb, dels.get(d), dc.delBg, dc.delText, true);
            }
            for (int a = k; a < adds.size(); a++) {
                appendLineBreakIfNeeded(ssb);
                appendDiffSpan(ssb, adds.get(a), dc.addBg, dc.addText, false);
            }
        }
        return ssb;
    }

    private static void appendInlineWordDiff(
            SpannableStringBuilder ssb, String lineA, String lineB, DiffColors dc, UiDesign.Palette p) {
        List<String> a = tokenizeWords(lineA);
        List<String> b = tokenizeWords(lineB);
        if (a.size() > 120 || b.size() > 120) {
            appendDiffSpan(ssb, lineA, dc.delBg, dc.delText, true);
            ssb.append(" ");
            appendDiffSpan(ssb, lineB, dc.addBg, dc.addText, false);
            return;
        }

        int n = a.size();
        int m = b.size();
        int[][] dp = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                if (a.get(i).equals(b.get(j))) {
                    dp[i][j] = dp[i + 1][j + 1] + 1;
                } else {
                    dp[i][j] = Math.max(dp[i + 1][j], dp[i][j + 1]);
                }
            }
        }

        List<LineOp> segs = new ArrayList<>();
        int i = 0, j = 0;
        while (i < n && j < m) {
            if (a.get(i).equals(b.get(j))) {
                segs.add(new LineOp(OP_SAME, a.get(i)));
                i++;
                j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                segs.add(new LineOp(OP_DEL, a.get(i)));
                i++;
            } else {
                segs.add(new LineOp(OP_ADD, b.get(j)));
                j++;
            }
        }
        while (i < n) segs.add(new LineOp(OP_DEL, a.get(i++)));
        while (j < m) segs.add(new LineOp(OP_ADD, b.get(j++)));

        List<LineOp> merged = new ArrayList<>();
        for (LineOp s : segs) {
            if (!merged.isEmpty() && merged.get(merged.size() - 1).op == s.op) {
                LineOp last = merged.remove(merged.size() - 1);
                merged.add(new LineOp(s.op, last.text + s.text));
            } else {
                merged.add(s);
            }
        }

        for (LineOp seg : merged) {
            String t = seg.text;
            if (isOnlySpaces(t)) {
                ssb.append(t);
                continue;
            }
            if (seg.op == OP_DEL) {
                appendDiffSpan(ssb, t.trim(), dc.delBg, dc.delText, true);
                if (t.endsWith(" ")) ssb.append(" ");
            } else if (seg.op == OP_ADD) {
                if (t.startsWith(" ")) ssb.append(" ");
                appendDiffSpan(ssb, t.trim(), dc.addBg, dc.addText, false);
                if (t.endsWith(" ") && t.trim().length() > 0) ssb.append(" ");
            } else {
                int start = ssb.length();
                ssb.append(t);
                ssb.setSpan(new ForegroundColorSpan(p.textPrimary), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }

    private static void appendLineBreakIfNeeded(SpannableStringBuilder ssb) {
        if (ssb.length() > 0) ssb.append("\n");
    }

    private static void appendDiffSpan(
            SpannableStringBuilder ssb, String text, int bg, int fg, boolean strike) {
        if (text == null || text.isEmpty()) return;
        int start = ssb.length();
        ssb.append(" ").append(text).append(" ");
        int end = ssb.length();
        ssb.setSpan(new BackgroundColorSpan(bg), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ssb.setSpan(new ForegroundColorSpan(fg), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (strike) {
            ssb.setSpan(new StrikethroughSpan(), start + 1, end - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static List<String> splitLines(String text) {
        return new ArrayList<>(Arrays.asList(text.split("\n", -1)));
    }

    private static List<String> tokenizeWords(String text) {
        List<String> out = new ArrayList<>();
        Matcher matcher = WORD_TOKEN_PATTERN.matcher(text);
        while (matcher.find()) {
            out.add(matcher.group());
        }
        return out;
    }

    private static boolean isOnlySpaces(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isWhitespace(s.charAt(i))) return false;
        }
        return true;
    }

    private static Drawable createSolidPillBg(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private static Drawable createBadgeDrawable(Context ctx, UiDesign.Palette p, int bgColor, VectorGlyph glyph) {
        boolean solid = p != null && p.usesSolidBadges;
        GradientDrawable bg = new GradientDrawable();
        final int fgColor;
        if (solid) {
            bg.setColor(bgColor);
            fgColor = ContrastGuard.bestOnColor(bgColor);
        } else {
            int tintBg = ContrastGuard.withAlpha(bgColor, (p != null && p.light) ? 30 : 44);
            bg.setColor(tintBg);
            int cardBase = p != null ? p.cardFillTop : 0xFFFFFFFF;
            int effBg = ContrastGuard.compositeOver(tintBg, cardBase);
            fgColor = ContrastGuard.ensureContrast(bgColor, effBg, ContrastGuard.MIN_TEXT_CONTRAST);
        }
        bg.setCornerRadius(AndroidHelpers.dp(ctx, 8));
        Drawable fg = new VectorDrawable24(fgColor, glyph);
        return new LayerDrawable(new Drawable[]{bg, fg});
    }

    private interface VectorGlyph {
        void draw24(Canvas c, Paint stroke, Paint fill);
    }

    private static VectorGlyph checkCircleGlyph() {
        return (c, stroke, fill) -> {
            stroke.setStrokeWidth(2.0f);
            c.drawCircle(12f, 12f, 8.5f, stroke);
            Path p = new Path();
            p.moveTo(8.5f, 12.2f);
            p.lineTo(10.8f, 14.5f);
            p.lineTo(15.6f, 9.6f);
            c.drawPath(p, stroke);
        };
    }

    private static VectorGlyph historyGlyph() {
        return (c, stroke, fill) -> {
            stroke.setStrokeWidth(2.0f);
            RectF r = new RectF(4.2f, 4.2f, 19.8f, 19.8f);
            c.drawArc(r, -155f, 295f, false, stroke);
            Path arrow = new Path();
            arrow.moveTo(4.2f, 6.2f);
            arrow.lineTo(4.2f, 9.6f);
            arrow.lineTo(7.6f, 9.6f);
            c.drawPath(arrow, stroke);
            c.drawLine(12f, 7.8f, 12f, 12.2f, stroke);
            c.drawLine(12f, 12.2f, 15.2f, 14.0f, stroke);
        };
    }

    private static VectorGlyph gitCompareGlyph() {
        return (c, stroke, fill) -> {
            stroke.setStrokeWidth(2.0f);
            c.drawCircle(17.5f, 17.5f, 2.5f, stroke);
            c.drawCircle(6.5f, 6.5f, 2.5f, stroke);
            Path p1 = new Path();
            p1.moveTo(12.5f, 6.5f);
            p1.lineTo(15.5f, 6.5f);
            p1.quadTo(17.5f, 6.5f, 17.5f, 8.5f);
            p1.lineTo(17.5f, 15.0f);
            c.drawPath(p1, stroke);
            Path p2 = new Path();
            p2.moveTo(11.5f, 17.5f);
            p2.lineTo(8.5f, 17.5f);
            p2.quadTo(6.5f, 17.5f, 6.5f, 15.5f);
            p2.lineTo(6.5f, 9.0f);
            c.drawPath(p2, stroke);
        };
    }

    private static Drawable copyGlyph(final int color) {
        return new VectorDrawable24(color, (c, stroke, fill) -> {
            stroke.setStrokeWidth(2.0f);
            c.drawRoundRect(new RectF(8.5f, 8.5f, 20f, 20f), 2.5f, 2.5f, stroke);
            Path back = new Path();
            back.moveTo(5.8f, 15.5f);
            back.lineTo(5.2f, 15.5f);
            back.quadTo(4f, 15.5f, 4f, 14.3f);
            back.lineTo(4f, 5.2f);
            back.quadTo(4f, 4f, 5.2f, 4f);
            back.lineTo(14.3f, 4f);
            back.quadTo(15.5f, 4f, 15.5f, 5.2f);
            back.lineTo(15.5f, 5.8f);
            c.drawPath(back, stroke);
        });
    }

    private static Drawable copyCheckGlyph(final int color) {
        return new VectorDrawable24(color, (c, stroke, fill) -> {
            stroke.setStrokeWidth(2.0f);
            c.drawRoundRect(new RectF(8.5f, 8.5f, 20f, 20f), 2.5f, 2.5f, stroke);
            Path tick = new Path();
            tick.moveTo(11.5f, 14.4f);
            tick.lineTo(13.4f, 16.3f);
            tick.lineTo(17.1f, 12.2f);
            c.drawPath(tick, stroke);
            Path back = new Path();
            back.moveTo(5.8f, 15.5f);
            back.lineTo(5.2f, 15.5f);
            back.quadTo(4f, 15.5f, 4f, 14.3f);
            back.lineTo(4f, 5.2f);
            back.quadTo(4f, 4f, 5.2f, 4f);
            back.lineTo(14.3f, 4f);
            back.quadTo(15.5f, 4f, 15.5f, 5.2f);
            back.lineTo(15.5f, 5.8f);
            c.drawPath(back, stroke);
        });
    }

    private static final class VectorDrawable24 extends Drawable {
        private final VectorGlyph glyph;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        VectorDrawable24(int color, VectorGlyph glyph) {
            this.glyph = glyph;
            stroke.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setColor(color);
            fill.setStyle(Paint.Style.FILL);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float size = Math.min(b.width(), b.height());
            if (size <= 0f) return;
            canvas.save();
            canvas.translate(b.left + (b.width() - size) * 0.5f, b.top + (b.height() - size) * 0.5f);
            float scale = size / 24f;
            canvas.scale(scale, scale);
            glyph.draw24(canvas, stroke, fill);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

}
