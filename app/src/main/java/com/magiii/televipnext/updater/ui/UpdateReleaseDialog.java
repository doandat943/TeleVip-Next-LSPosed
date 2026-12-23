package com.magiii.televipnext.updater.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.updater.ReleaseNotesParser;
import com.magiii.televipnext.updater.ReleaseNotesTranslator;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * "What's New" dialog presented before launching an update installation.
 * Formats GitHub Release Markdown into readable sections, bullets, and inline styling,
 * with on-demand translation into the user's active language.
 */
public final class UpdateReleaseDialog {

    private static final int TRANSLATE_STATE_IDLE = 0;
    private static final int TRANSLATE_STATE_LOADING = 1;
    private static final int TRANSLATE_STATE_TRANSLATED = 2;
    private UpdateReleaseDialog() {}

    /**
     * Opens the formatted, translatable What's New dialog in read-only mode (FR-046).
     */
    public static Dialog showChangelogOnly(Activity activity, String tag, String rawChangelog) {
        return show(activity, tag, rawChangelog, 0L, null, null);
    }

    public static Dialog show(
            Activity activity,
            String tag,
            String rawChangelog,
            long apkSizeBytes,
            Runnable onInstall,
            Runnable onDismissWithoutInstall) {
        return show(activity, tag, rawChangelog, apkSizeBytes, null, onInstall, onDismissWithoutInstall);
    }

    public static Dialog show(
            Activity activity,
            String tag,
            String rawChangelog,
            long apkSizeBytes,
            String positiveButtonLabel,
            Runnable onInstall,
            Runnable onDismissWithoutInstall) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;
        try {
            boolean light = Theme.isLight();
            boolean rtl = Translator.isRtl();
            UiDesign.Palette p = UiDesign.Palette.of(light);
            Typeface mediumTf = AndroidHelpers.mediumTypeface();

            final ReleaseNotesParser.ParsedNotes originalNotes = ReleaseNotesParser.parse(rawChangelog);
            final String targetLang = ReleaseNotesTranslator.resolveTargetLang();
            final boolean canTranslate = ReleaseNotesTranslator.shouldOfferTranslation(originalNotes, targetLang);
            final boolean translatedRtl = Translator.isRtlLang(targetLang);

            final TranslatePillViews translatePill = canTranslate
                    ? buildTranslatePill(activity, p, mediumTf, rtl)
                    : null;

            final LinearLayout headerRow = buildHeaderRow(activity, p, mediumTf, rtl, apkSizeBytes, translatePill);

            final View divider = new View(activity);
            divider.setBackgroundColor(p.divider);

            final ScrollView scroll = new ScrollView(activity);
            scroll.setVerticalScrollBarEnabled(true);
            scroll.setScrollbarFadingEnabled(true);
            scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

            LinearLayout bodyCol = new LinearLayout(activity);
            bodyCol.setOrientation(LinearLayout.VERTICAL);
            bodyCol.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12));
            populateReleaseNotes(activity, bodyCol, p, mediumTf, rtl, originalNotes, false);

            scroll.addView(bodyCol, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            final int dividerH = Math.max(1, AndroidHelpers.dp(activity, 0.7f));
            LinearLayout box = new LinearLayout(activity) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    int w = MeasureSpec.getSize(widthMeasureSpec);
                    int hMode = MeasureSpec.getMode(heightMeasureSpec);
                    int hSize = MeasureSpec.getSize(heightMeasureSpec);
                    int exactW = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY);
                    headerRow.measure(exactW, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    divider.measure(exactW, MeasureSpec.makeMeasureSpec(dividerH, MeasureSpec.EXACTLY));
                    int fixedH = headerRow.getMeasuredHeight() + divider.getMeasuredHeight();
                    int scrollSpec = (hMode == MeasureSpec.UNSPECIFIED)
                            ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                            : MeasureSpec.makeMeasureSpec(Math.max(0, hSize - fixedH), MeasureSpec.AT_MOST);
                    scroll.measure(exactW, scrollSpec);
                    int totalH = fixedH + scroll.getMeasuredHeight();
                    if (hMode == MeasureSpec.EXACTLY) {
                        totalH = hSize;
                    } else if (hMode == MeasureSpec.AT_MOST) {
                        totalH = Math.min(totalH, hSize);
                    }
                    setMeasuredDimension(w, totalH);
                }
            };
            box.setOrientation(LinearLayout.VERTICAL);
            box.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            box.setBackground(UiDesign.createInsetSurfaceDrawable(
                    p, AndroidHelpers.dp(activity, p.usesFloatingChrome ? 16 : 12)));
            box.setClipToOutline(true);

            box.addView(headerRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            box.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dividerH));
            box.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            final AtomicBoolean dismissed = new AtomicBoolean(false);
            if (translatePill != null) {
                final boolean[] showingTranslated = {false};
                final boolean[] translating = {false};
                final ReleaseNotesParser.ParsedNotes[] cachedTranslated = {
                        ReleaseNotesTranslator.getCached(rawChangelog, targetLang)
                };

                translatePill.root.setOnClickListener(v -> {
                    if (translating[0] || dismissed.get()) return;
                    if (showingTranslated[0]) {
                        showingTranslated[0] = false;
                        applyTranslatePillState(activity, translatePill, p, TRANSLATE_STATE_IDLE);
                        renderNotesAnimated(activity, bodyCol, p, mediumTf, rtl, originalNotes, false);
                        return;
                    }
                    if (cachedTranslated[0] != null) {
                        showingTranslated[0] = true;
                        applyTranslatePillState(activity, translatePill, p, TRANSLATE_STATE_TRANSLATED);
                        renderNotesAnimated(activity, bodyCol, p, mediumTf, rtl, cachedTranslated[0], translatedRtl);
                        return;
                    }

                    translating[0] = true;
                    applyTranslatePillState(activity, translatePill, p, TRANSLATE_STATE_LOADING);
                    ReleaseNotesTranslator.executeAsync(() -> {
                        try {
                            ReleaseNotesParser.ParsedNotes translated =
                                    ReleaseNotesTranslator.translate(rawChangelog, originalNotes, targetLang);
                            MainThread.post(() -> {
                                if (dismissed.get() || activity.isFinishing() || activity.isDestroyed()) return;
                                translating[0] = false;
                                if (translated == null || translated.isEmpty()) {
                                    applyTranslatePillState(activity, translatePill, p, TRANSLATE_STATE_IDLE);
                                    Toast.makeText(
                                            activity,
                                            Translator.get(Keys.UpdateTranslateChangelogFailed),
                                            Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                cachedTranslated[0] = translated;
                                showingTranslated[0] = true;
                                applyTranslatePillState(activity, translatePill, p, TRANSLATE_STATE_TRANSLATED);
                                renderNotesAnimated(activity, bodyCol, p, mediumTf, rtl, translated, translatedRtl);
                            });
                        } catch (Throwable t) {
                            Logger.e(t);
                            MainThread.post(() -> {
                                if (dismissed.get() || activity.isFinishing() || activity.isDestroyed()) return;
                                translating[0] = false;
                                applyTranslatePillState(activity, translatePill, p, TRANSLATE_STATE_IDLE);
                                Toast.makeText(
                                        activity,
                                        Translator.get(Keys.UpdateTranslateChangelogFailed),
                                        Toast.LENGTH_SHORT).show();
                            });
                        }
                    });
                });
            }

            final boolean[] installTriggered = {false};
            String title = !TextUtils.isEmpty(tag) ? ("TeleVip Next " + tag) : "TeleVip Next";

            UiDialog.Builder builder = new UiDialog.Builder(activity)
                    .setShowBrandEmblem(true)
                    .setTitle(title)
                    .setScrollableView(box);
            if (onInstall != null) {
                String positiveLabel = !TextUtils.isEmpty(positiveButtonLabel)
                        ? positiveButtonLabel
                        : Translator.get(Keys.UpdateInstallAction);
                builder.setPositiveButton(positiveLabel, () -> {
                    installTriggered[0] = true;
                    onInstall.run();
                }).setNegativeButton(Translator.get(Keys.Cancel), null);
            } else {
                builder.setPositiveButton(Translator.get(Keys.Done), null);
            }
            Dialog dialog = builder.show();

            if (dialog != null) {
                dialog.setOnDismissListener(d -> {
                    dismissed.set(true);
                    if (!installTriggered[0] && onDismissWithoutInstall != null) {
                        onDismissWithoutInstall.run();
                    }
                });
            }
            return dialog;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static final class TranslatePillViews {
        final LinearLayout root;
        final ImageView icon;
        final TextView label;

        TranslatePillViews(LinearLayout root, ImageView icon, TextView label) {
            this.root = root;
            this.icon = icon;
            this.label = label;
        }
    }

    private static TranslatePillViews buildTranslatePill(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl) {
        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setClickable(true);
        pill.setFocusable(true);
        pill.setMinimumHeight(AndroidHelpers.dp(ctx, 40));
        pill.setPadding(AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 8));
        pill.setForeground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(ctx, 8)));
        UiDesign.attachPressScale(pill);

        ImageView icon = new ImageView(ctx);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(ctx, 13), AndroidHelpers.dp(ctx, 13));
        if (rtl) {
            iconLp.leftMargin = AndroidHelpers.dp(ctx, 4);
        } else {
            iconLp.rightMargin = AndroidHelpers.dp(ctx, 4);
        }

        TextView label = new TextView(ctx);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        label.setTypeface(mediumTf);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);

        pill.addView(icon, iconLp);
        pill.addView(label);

        TranslatePillViews views = new TranslatePillViews(pill, icon, label);
        applyTranslatePillState(ctx, views, p, TRANSLATE_STATE_IDLE);
        return views;
    }

    private static void applyTranslatePillState(
            Context ctx,
            TranslatePillViews views,
            UiDesign.Palette p,
            int state) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidHelpers.dp(ctx, 8));
        int strokeW = Math.max(1, AndroidHelpers.dp(ctx, 0.8f));

        final int fgColor;
        final String text;
        final boolean enabled;
        final float alpha;

        if (state == TRANSLATE_STATE_TRANSLATED) {
            bg.setColor(p.accentSoft);
            bg.setStroke(strokeW, Color.argb(
                    96, Color.red(p.accentBlue), Color.green(p.accentBlue), Color.blue(p.accentBlue)));
            fgColor = p.tokens.accentText;
            text = Translator.get(Keys.UpdateShowOriginalChangelog);
            enabled = true;
            alpha = 1f;
        } else if (state == TRANSLATE_STATE_LOADING) {
            bg.setColor(p.nativeChipBg);
            bg.setStroke(strokeW, p.nativeChipBorder);
            fgColor = p.nativeChipText;
            text = Translator.get(Keys.UpdateTranslatingChangelog);
            enabled = false;
            alpha = 0.65f;
        } else {
            bg.setColor(p.nativeChipBg);
            bg.setStroke(strokeW, p.nativeChipBorder);
            fgColor = p.nativeChipText;
            text = Translator.get(Keys.UpdateTranslateChangelog);
            enabled = true;
            alpha = 1f;
        }

        views.root.setBackground(bg);
        views.root.setEnabled(enabled);
        views.root.setAlpha(alpha);
        views.icon.setImageDrawable(UiVectorIcons.translateIcon(fgColor));
        views.label.setText(text);
        views.label.setTextColor(fgColor);
    }

    private static LinearLayout buildHeaderRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            long apkSizeBytes,
            TranslatePillViews translatePill) {
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(AndroidHelpers.dp(ctx, 14), AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 14), AndroidHelpers.dp(ctx, 10));

        TextView whatsNewTv = new TextView(ctx);
        whatsNewTv.setText(Translator.get(Keys.UpdateWhatsNew));
        whatsNewTv.setTextColor(p.tokens.accentText);
        whatsNewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        whatsNewTv.setTypeface(mediumTf);
        whatsNewTv.setSingleLine(true);
        whatsNewTv.setEllipsize(TextUtils.TruncateAt.END);
        whatsNewTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        whatsNewTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            titleLp.leftMargin = AndroidHelpers.dp(ctx, 8);
        } else {
            titleLp.rightMargin = AndroidHelpers.dp(ctx, 8);
        }
        header.addView(whatsNewTv, titleLp);

        String sizeLabel = MediaFileSizeConfig.formatFileSize(apkSizeBytes);
        boolean hasSize = !TextUtils.isEmpty(sizeLabel);

        if (translatePill != null) {
            LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (hasSize) {
                if (rtl) {
                    trLp.leftMargin = AndroidHelpers.dp(ctx, 6);
                } else {
                    trLp.rightMargin = AndroidHelpers.dp(ctx, 6);
                }
            }
            header.addView(translatePill.root, trLp);
        }

        if (hasSize) {
            TextView sizePill = new TextView(ctx);
            sizePill.setText(sizeLabel);
            sizePill.setTextColor(p.textSecondary);
            sizePill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            sizePill.setTypeface(mediumTf);
            sizePill.setSingleLine(true);
            sizePill.setPadding(AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 3.5f), AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 3.5f));
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setColor(p.nativeMutedPillBg);
            pillBg.setCornerRadius(AndroidHelpers.dp(ctx, 8));
            sizePill.setBackground(pillBg);
            header.addView(sizePill);
        }
        return header;
    }

    private static void renderNotesAnimated(
            Context ctx,
            LinearLayout container,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean uiRtl,
            ReleaseNotesParser.ParsedNotes notes,
            boolean contentRtl) {
        container.animate().cancel();
        container.removeAllViews();
        populateReleaseNotes(ctx, container, p, mediumTf, uiRtl, notes, contentRtl);
        container.setAlpha(0.35f);
        container.animate().alpha(1f).setDuration(150).start();
    }

    private static void populateReleaseNotes(
            Context ctx,
            LinearLayout container,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean uiRtl,
            ReleaseNotesParser.ParsedNotes parsed,
            boolean contentRtl) {
        if (parsed == null || parsed.isEmpty()) {
            container.setLayoutDirection(uiRtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            TextView emptyTv = new TextView(ctx);
            emptyTv.setText(Translator.get(Keys.UpdateNoChangelog));
            emptyTv.setTextColor(p.textSecondary);
            emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            emptyTv.setLineSpacing(AndroidHelpers.dp(ctx, 3), 1.0f);
            emptyTv.setGravity(uiRtl ? Gravity.RIGHT : Gravity.LEFT);
            emptyTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            container.addView(emptyTv);
            return;
        }

        int layoutDir = contentRtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
        container.setLayoutDirection(layoutDir);

        List<ReleaseNotesParser.Section> sections = parsed.sections;
        for (int sIdx = 0; sIdx < sections.size(); sIdx++) {
            ReleaseNotesParser.Section section = sections.get(sIdx);
            boolean hasSectionTitle = !section.title.isEmpty();
            if (hasSectionTitle) {
                TextView secTv = new TextView(ctx);
                secTv.setText(section.title);
                secTv.setTextColor(p.tokens.accentText);
                secTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                secTv.setTypeface(mediumTf);
                secTv.setLayoutDirection(layoutDir);
                secTv.setGravity(contentRtl ? Gravity.RIGHT : Gravity.LEFT);
                secTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (sIdx > 0) {
                    secLp.topMargin = AndroidHelpers.dp(ctx, 10);
                }
                secLp.bottomMargin = AndroidHelpers.dp(ctx, 4);
                container.addView(secTv, secLp);
            }

            List<ReleaseNotesParser.Entry> entries = section.entries;
            for (int eIdx = 0; eIdx < entries.size(); eIdx++) {
                ReleaseNotesParser.Entry entry = entries.get(eIdx);
                View itemView = entry.bullet
                        ? buildBulletRow(ctx, p, entry, contentRtl)
                        : createEntryTextView(ctx, p, entry, p.textSecondary, contentRtl);
                LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (eIdx > 0 || (!hasSectionTitle && sIdx > 0)) {
                    itemLp.topMargin = AndroidHelpers.dp(ctx, 4);
                }
                container.addView(itemView, itemLp);
            }
        }
    }

    private static View buildBulletRow(
            Context ctx,
            UiDesign.Palette p,
            ReleaseNotesParser.Entry entry,
            boolean contentRtl) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(contentRtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.TOP);

        TextView dotTv = new TextView(ctx);
        dotTv.setText("\u2022");
        dotTv.setTextColor(p.tokens.accentText);
        dotTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        dotTv.setTypeface(Typeface.DEFAULT_BOLD);
        dotTv.setLineSpacing(AndroidHelpers.dp(ctx, 2.5f), 1.0f);
        dotTv.setGravity(contentRtl ? Gravity.RIGHT : Gravity.LEFT);
        row.addView(dotTv, new LinearLayout.LayoutParams(AndroidHelpers.dp(ctx, 14), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView textTv = createEntryTextView(ctx, p, entry, p.textPrimary, contentRtl);
        row.addView(textTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private static TextView createEntryTextView(
            Context ctx,
            UiDesign.Palette p,
            ReleaseNotesParser.Entry entry,
            int textColor,
            boolean contentRtl) {
        TextView tv = new TextView(ctx);
        tv.setText(buildStyledText(entry, p));
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setLineSpacing(AndroidHelpers.dp(ctx, 2.5f), 1.0f);
        tv.setLayoutDirection(contentRtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        tv.setGravity(contentRtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return tv;
    }

    private static CharSequence buildStyledText(ReleaseNotesParser.Entry entry, UiDesign.Palette p) {
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        for (ReleaseNotesParser.Segment seg : entry.segments) {
            int start = ssb.length();
            ssb.append(seg.text);
            int end = ssb.length();
            if (seg.bold) {
                ssb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new ForegroundColorSpan(p.textPrimary), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (seg.code) {
                ssb.setSpan(new TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new RelativeSizeSpan(0.92f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new ForegroundColorSpan(p.tokens.accentText), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return ssb;
    }

}
