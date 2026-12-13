package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for toggling media file size display overall
 * and choosing which media categories show sizes (corner badge vs inline duration).
 */
public final class MediaFileSizeSheet {

    private interface BoolGetter { boolean get(); }
    private interface BoolSetter { void set(boolean v); }

    private static final class TypeEntry {
        final String key;
        final BoolGetter getter;
        final BoolSetter setter;

        TypeEntry(String key, BoolGetter getter, BoolSetter setter) {
            this.key = key;
            this.getter = getter;
            this.setter = setter;
        }
    }

    private static final TypeEntry[] TYPE_ENTRIES = {
            new TypeEntry(Keys.MediaFileSizePhoto, MediaFileSizeConfig::getPhotoEnabled, MediaFileSizeConfig::setPhotoEnabled),
            new TypeEntry(Keys.MediaFileSizeVideo, MediaFileSizeConfig::getVideoEnabled, MediaFileSizeConfig::setVideoEnabled),
            new TypeEntry(Keys.MediaFileSizeRoundVideo, MediaFileSizeConfig::getRoundVideoEnabled, MediaFileSizeConfig::setRoundVideoEnabled),
            new TypeEntry(Keys.MediaFileSizeGif, MediaFileSizeConfig::getGifEnabled, MediaFileSizeConfig::setGifEnabled),
            new TypeEntry(Keys.MediaFileSizeDocument, MediaFileSizeConfig::getDocumentEnabled, MediaFileSizeConfig::setDocumentEnabled),
            new TypeEntry(Keys.MediaFileSizeMusic, MediaFileSizeConfig::getMusicEnabled, MediaFileSizeConfig::setMusicEnabled),
            new TypeEntry(Keys.MediaFileSizeVoice, MediaFileSizeConfig::getVoiceEnabled, MediaFileSizeConfig::setVoiceEnabled),
            new TypeEntry(Keys.MediaFileSizeSticker, MediaFileSizeConfig::getStickerEnabled, MediaFileSizeConfig::setStickerEnabled),
    };

    private MediaFileSizeSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ShowMediaFileSize), 0.88f, 640);
            LinearLayout content = sheet.content;

            // 1. Live Preview Card
            LinearLayout previewCard = new LinearLayout(activity);
            previewCard.setOrientation(LinearLayout.VERTICAL);
            previewCard.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
            previewCard.setClipToOutline(true);
            previewCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.MediaFileSizePreview),
                    Color.rgb(255, 77, 126), UiVectorIcons.ICON_MEDIA));

            LinearLayout previewBox = new LinearLayout(activity);
            previewBox.setOrientation(LinearLayout.VERTICAL);
            previewBox.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 12));
            previewBox.setBackground(UiDesign.createInsetSurfaceDrawable(p, UiSheetComponents.dp(activity, 14)));

            LinearLayout badgeRow = new LinearLayout(activity);
            badgeRow.setOrientation(LinearLayout.HORIZONTAL);
            badgeRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            badgeRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

            TextView photoPill = createSamplePill(activity, mediumTf);
            TextView videoPill = createSamplePill(activity, mediumTf);
            TextView gifPill = createSamplePill(activity, mediumTf);
            TextView docPill = createSamplePill(activity, mediumTf);
            TextView stickerPill = createSamplePill(activity, mediumTf);
            HorizontalScrollView badgeScroll = new HorizontalScrollView(activity);
            badgeScroll.setHorizontalScrollBarEnabled(false);
            badgeScroll.setFillViewport(true);
            badgeRow.addView(photoPill);
            badgeRow.addView(videoPill, pillMarginLp(activity));
            badgeRow.addView(gifPill, pillMarginLp(activity));
            badgeRow.addView(docPill, pillMarginLp(activity));
            badgeRow.addView(stickerPill, pillMarginLp(activity));
            badgeScroll.addView(badgeRow, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            previewBox.addView(badgeScroll);

            TextView inlineVoiceTv = createInlinePreviewText(activity, p, rtl);
            TextView inlineMusicTv = createInlinePreviewText(activity, p, rtl);
            TextView inlineRoundTv = createInlinePreviewText(activity, p, rtl);
            LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lineLp.topMargin = UiSheetComponents.dp(activity, 8);
            previewBox.addView(inlineVoiceTv, lineLp);
            previewBox.addView(inlineMusicTv, compactLineLp(activity));
            previewBox.addView(inlineRoundTv, compactLineLp(activity));

            LinearLayout.LayoutParams pBoxLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pBoxLp.setMargins(UiSheetComponents.dp(activity, 14), 0, UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 8));
            previewCard.addView(previewBox, pBoxLp);

            TextView hintTv = new TextView(activity);
            hintTv.setText(Translator.get(Keys.MediaFileSizeHint));
            hintTv.setTextColor(p.textSecondary);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            hintTv.setLineSpacing(UiSheetComponents.dp(activity, 2f), 1.0f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hintLp.setMargins(UiSheetComponents.dp(activity, 16), 0, UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
            previewCard.addView(hintTv, hintLp);
            content.addView(previewCard);

            // 2. Master Toggle Card
            LinearLayout toggleCard = new LinearLayout(activity);
            toggleCard.setOrientation(LinearLayout.VERTICAL);
            toggleCard.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
            toggleCard.setClipToOutline(true);

            // 3. Per-Type Toggles Card
            LinearLayout typesCard = new LinearLayout(activity);
            typesCard.setOrientation(LinearLayout.VERTICAL);
            typesCard.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
            typesCard.setClipToOutline(true);
            typesCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.MediaFileSizeTypes),
                    Color.rgb(42, 133, 255), UiVectorIcons.ICON_MEDIA));

            Runnable renderUi = () -> {
                MediaFileSizeConfig.Config cfg = MediaFileSizeConfig.load();
                previewCard.setAlpha(cfg.enabled ? 1.0f : 0.55f);
                typesCard.setAlpha(cfg.enabled ? 1.0f : 0.55f);

                updateSamplePill(photoPill, p, cfg.isKindEnabled(MediaFileSizeConfig.KIND_PHOTO), "2.4 MB");
                updateSamplePill(videoPill, p, cfg.isKindEnabled(MediaFileSizeConfig.KIND_VIDEO), "18.6 MB");
                updateSamplePill(gifPill, p, cfg.isKindEnabled(MediaFileSizeConfig.KIND_GIF), "940.0 KB");
                updateSamplePill(docPill, p, cfg.isKindEnabled(MediaFileSizeConfig.KIND_DOCUMENT), "4.1 MB");
                updateSamplePill(stickerPill, p, cfg.isKindEnabled(MediaFileSizeConfig.KIND_STICKER), "48.2 KB");

                inlineVoiceTv.setText(formatInlinePreview(
                        Keys.MediaFileSizeVoice, "00:23", "142.3 KB",
                        cfg.isKindEnabled(MediaFileSizeConfig.KIND_VOICE)));
                inlineMusicTv.setText(formatInlinePreview(
                        Keys.MediaFileSizeMusic, "0:00 / 3:42", "8.4 MB",
                        cfg.isKindEnabled(MediaFileSizeConfig.KIND_MUSIC)));
                inlineRoundTv.setText(formatInlinePreview(
                        Keys.MediaFileSizeRoundVideo, "00:12", "1.2 MB",
                        cfg.isKindEnabled(MediaFileSizeConfig.KIND_ROUND_VIDEO)));
            };
            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable refreshAll = () -> {
                renderUi.run();
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!MediaFileSizeConfig.isEnabled()) {
                    MediaFileSizeConfig.setEnabled(true);
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = addToggleRow(activity, p, rtl, toggleCard, Keys.ShowMediaFileSize,
                    MediaFileSizeConfig::isEnabled, MediaFileSizeConfig::setEnabled, refreshAll, false);

            LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            toggleLp.topMargin = UiSheetComponents.dp(activity, 12);
            content.addView(toggleCard, toggleLp);

            for (TypeEntry entry : TYPE_ENTRIES) {
                addToggleRow(activity, p, rtl, typesCard, entry.key,
                        entry.getter, v -> { if (v) ensureMasterEnabled.run(); entry.setter.set(v); }, refreshAll, true);
            }

            LinearLayout.LayoutParams typesLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            typesLp.topMargin = UiSheetComponents.dp(activity, 12);
            content.addView(typesCard, typesLp);

            renderUi.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String formatInlinePreview(
            String typeKey, String duration, String size, boolean enabled) {
        String value = enabled ? MediaFileSizeConfig.formatDurationWithSize(duration, size) : duration;
        return Translator.get(typeKey) + ": " + value;
    }

    private static TextView createSamplePill(Context ctx, Typeface mediumTf) {
        TextView tv = new TextView(ctx);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTypeface(mediumTf);
        tv.setSingleLine(true);
        tv.setPadding(UiSheetComponents.dp(ctx, 7), UiSheetComponents.dp(ctx, 3),
                UiSheetComponents.dp(ctx, 7), UiSheetComponents.dp(ctx, 3));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(UiSheetComponents.dp(ctx, 10));
        tv.setBackground(bg);
        return tv;
    }

    private static void updateSamplePill(
            TextView tv, UiDesign.Palette p, boolean active, String sizeText) {
        tv.setText(sizeText);
        tv.setTextColor(active ? Color.WHITE : p.textSecondary);
        GradientDrawable bg = (GradientDrawable) tv.getBackground();
        bg.setColor(active ? Color.argb(175, 0, 0, 0) : p.pillFillTop);
    }

    private static LinearLayout.LayoutParams pillMarginLp(Context ctx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(UiSheetComponents.dp(ctx, 6));
        return lp;
    }

    private static TextView createInlinePreviewText(Context ctx, UiDesign.Palette p, boolean rtl) {
        TextView tv = new TextView(ctx);
        tv.setTextColor(p.textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return tv;
    }

    private static LinearLayout.LayoutParams compactLineLp(Context ctx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiSheetComponents.dp(ctx, 3);
        return lp;
    }

    private static UiDesign.PillSwitchView addToggleRow(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            LinearLayout card,
            String titleKey,
            BoolGetter getter,
            BoolSetter setter,
            Runnable onUpdate,
            boolean withDivider) {
        return UiSheetComponents.addToggleRow(activity, p, null, rtl, card,
                Translator.get(titleKey), null, getter::get, setter::set, onUpdate, withDivider);
    }
}
