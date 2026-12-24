package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.privacy.screenprivacy.ScreenPrivacyConfig;
import com.magiii.televipnext.features.privacy.screenprivacy.ScreenPrivacyHooks;
import com.magiii.televipnext.features.privacy.screenprivacy.ScreenPrivacyLayoutFactory;

/**
 * Bottom sheet for customizing Screen Privacy Mode (text masking, avatar style including all
 * 17 TeleVip ghost variants with live preview strip, media masking, and granular scopes).
 */
public final class ScreenPrivacySheet {

    private static final int PREVIEW_COUNT = 5;

    private static final UiOptionSpec OPT_TEXT_STYLE =
            UiOptionSpec.of("TextStyle", Keys.ScreenPrivacyTextStyle);
    private static final UiOptionSpec OPT_AVATAR_STYLE =
            UiOptionSpec.of("AvatarStyle", Keys.ScreenPrivacyAvatarStyle);
    private static final UiOptionSpec OPT_MEDIA_STYLE =
            UiOptionSpec.of("MediaStyle", Keys.ScreenPrivacyMediaStyle);
    private static final UiOptionSpec OPT_HIDE_NAMES =
            UiOptionSpec.of("HideNames", Keys.ScreenPrivacyHideNames, Keys.ScreenPrivacyHideNamesDesc);
    private static final UiOptionSpec OPT_HIDE_MESSAGES =
            UiOptionSpec.of("HideMessages", Keys.ScreenPrivacyHideMessages, Keys.ScreenPrivacyHideMessagesDesc);
    private static final UiOptionSpec OPT_HIDE_AVATARS =
            UiOptionSpec.of("HideAvatars", Keys.ScreenPrivacyHideAvatars, Keys.ScreenPrivacyHideAvatarsDesc);
    private static final UiOptionSpec OPT_HIDE_MEDIA =
            UiOptionSpec.of("HideMedia", Keys.ScreenPrivacyHideMedia, Keys.ScreenPrivacyHideMediaDesc);
    private static final UiOptionSpec OPT_HIDE_PROFILE_DETAILS =
            UiOptionSpec.of("HideProfileDetails", Keys.ScreenPrivacyHideProfileDetails, Keys.ScreenPrivacyHideProfileDetailsDesc);
    private static final UiOptionSpec OPT_KEEP_STICKERS =
            UiOptionSpec.of("KeepStickers", Keys.ScreenPrivacyKeepStickers, Keys.ScreenPrivacyKeepStickersDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
            Keys.ScreenPrivacy, UiSheetSpec.TAB_PRIVACY, Keys.PrivacyProtectionSettings)
            .keywords("screen privacy redact anonymize placeholder ghost avatar silhouette blur frosted bug report hide name message media phone bio sticker screenshot recording")
            .options(
                    OPT_TEXT_STYLE,
                    OPT_AVATAR_STYLE,
                    OPT_MEDIA_STYLE,
                    OPT_HIDE_NAMES,
                    OPT_HIDE_MESSAGES,
                    OPT_HIDE_AVATARS,
                    OPT_HIDE_MEDIA,
                    OPT_HIDE_PROFILE_DETAILS,
                    OPT_KEEP_STICKERS)
            .build();

    private ScreenPrivacySheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ScreenPrivacy), 0.88f, 680);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            LinearLayout content = sheet.content;

            final ScreenPrivacyConfig.State state = ScreenPrivacyConfig.loadCopy();
            final int[] previewOffset = {0};
            final ImageView[] previewViews = new ImageView[PREVIEW_COUNT];
            final TextView[] ghostHintRef = new TextView[1];
            final Runnable[] syncKeepStickersRef = new Runnable[1];

            Runnable refreshPreviewStrip = () -> {
                for (int i = 0; i < PREVIEW_COUNT; i++) {
                    if (previewViews[i] != null) {
                        previewViews[i].setImageDrawable(
                                ScreenPrivacyLayoutFactory.createAvatarPreviewDrawable(
                                        state.avatarStyle, previewOffset[0] + i, p.light));
                    }
                }
                if (ghostHintRef[0] != null) {
                    ghostHintRef[0].setVisibility(
                            state.avatarStyle == ScreenPrivacyConfig.AVATAR_STYLE_GHOSTS
                                    ? View.VISIBLE : View.GONE);
                }
            };

            Runnable persistAndRefresh = () -> {
                ScreenPrivacyConfig.save(state);
                refreshPreviewStrip.run();
                if (syncKeepStickersRef[0] != null) syncKeepStickersRef[0].run();
                ScreenPrivacyHooks.refreshLiveViews();
                if (onChanged != null) onChanged.run();
            };

            ui.master(
                    Keys.ScreenPrivacy,
                    Translator.get(Keys.ScreenPrivacyMasterDesc),
                    ScreenPrivacyConfig::isActive,
                    ScreenPrivacyHooks::setActiveFromSheet,
                    () -> {
                        if (onChanged != null) onChanged.run();
                    });

            // Card 1: Masking Style (text, avatars with live preview strip, media)
            LinearLayout styleCard = ui.card();
            ui.sectionHeader(styleCard, Keys.ScreenPrivacyAppearanceSection,
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_PALETTE);

            ui.chips(styleCard, OPT_TEXT_STYLE,
                    new String[]{
                            Translator.get(Keys.ScreenPrivacyStylePlaceholder),
                            Translator.get(Keys.ScreenPrivacyStyleRedact)
                    },
                    () -> ScreenPrivacyConfig.sanitizeTextStyle(state.textStyle),
                    idx -> {
                        state.textStyle = ScreenPrivacyConfig.sanitizeTextStyle(idx);
                        persistAndRefresh.run();
                    },
                    true);

            ui.chips(styleCard, OPT_AVATAR_STYLE,
                    new String[]{
                            Translator.get(Keys.ScreenPrivacyAvatarInitials),
                            Translator.get(Keys.ScreenPrivacyAvatarGhosts),
                            Translator.get(Keys.ScreenPrivacyAvatarSilhouette)
                    },
                    () -> ScreenPrivacyConfig.sanitizeAvatarStyle(state.avatarStyle),
                    idx -> {
                        state.avatarStyle = ScreenPrivacyConfig.sanitizeAvatarStyle(idx);
                        persistAndRefresh.run();
                    },
                    true);

            LinearLayout previewRow = new LinearLayout(activity);
            previewRow.setOrientation(LinearLayout.HORIZONTAL);
            previewRow.setGravity(Gravity.CENTER);
            int avatarSize = UiSheetComponents.dp(activity, 40);
            int avatarGap = UiSheetComponents.dp(activity, 10);
            int sidePad = UiSheetComponents.dp(activity, 14);
            previewRow.setPadding(sidePad, UiSheetComponents.dp(activity, 4), sidePad, UiSheetComponents.dp(activity, 10));
            for (int i = 0; i < PREVIEW_COUNT; i++) {
                ImageView iv = new ImageView(activity);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(avatarSize, avatarSize);
                if (i > 0) lp.setMarginStart(avatarGap);
                previewRow.addView(iv, lp);
                previewViews[i] = iv;
            }
            previewRow.setOnClickListener(v -> {
                if (state.avatarStyle == ScreenPrivacyConfig.AVATAR_STYLE_GHOSTS) {
                    int total = Math.max(1, ScreenPrivacyLayoutFactory.getGhostVariantCount());
                    previewOffset[0] = (previewOffset[0] + PREVIEW_COUNT) % total;
                    refreshPreviewStrip.run();
                }
            });
            styleCard.addView(previewRow, UiSheetComponents.matchWrap());

            TextView ghostHint = new TextView(activity);
            ghostHint.setText(Translator.get(Keys.ScreenPrivacyAvatarGhostsHint));
            ghostHint.setTextColor(p.textSecondary);
            ghostHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            ghostHint.setGravity(Gravity.CENTER);
            ghostHint.setPadding(sidePad, 0, sidePad, UiSheetComponents.dp(activity, 10));
            styleCard.addView(ghostHint, UiSheetComponents.matchWrap());
            ghostHintRef[0] = ghostHint;

            ui.chips(styleCard, OPT_MEDIA_STYLE,
                    new String[]{
                            Translator.get(Keys.ScreenPrivacyMediaFrame),
                            Translator.get(Keys.ScreenPrivacyMediaFrosted)
                    },
                    () -> ScreenPrivacyConfig.sanitizeMediaStyle(state.mediaStyle),
                    idx -> {
                        state.mediaStyle = ScreenPrivacyConfig.sanitizeMediaStyle(idx);
                        persistAndRefresh.run();
                    },
                    true);

            content.addView(styleCard, UiSheetComponents.matchWrap());

            // Card 2: What to Hide (granular scope toggles)
            LinearLayout scopeCard = ui.card();
            ui.sectionHeader(scopeCard, Keys.ScreenPrivacyScopeSection,
                    Color.rgb(42, 196, 155), UiVectorIcons.ICON_VAULT);

            ui.toggle(scopeCard, OPT_HIDE_NAMES,
                    () -> state.hideNames, v -> state.hideNames = v, persistAndRefresh);
            ui.toggle(scopeCard, OPT_HIDE_MESSAGES,
                    () -> state.hideMessages, v -> state.hideMessages = v, persistAndRefresh);
            ui.toggle(scopeCard, OPT_HIDE_AVATARS,
                    () -> state.hideAvatars, v -> state.hideAvatars = v, persistAndRefresh);
            ui.toggle(scopeCard, OPT_HIDE_MEDIA,
                    () -> state.hideMedia, v -> state.hideMedia = v, persistAndRefresh);
            ui.toggle(scopeCard, OPT_HIDE_PROFILE_DETAILS,
                    () -> state.hideProfileDetails, v -> state.hideProfileDetails = v, persistAndRefresh);
            UiDesign.PillSwitchView keepStickersSw = ui.toggle(scopeCard, OPT_KEEP_STICKERS,
                    () -> state.keepStickers, v -> state.keepStickers = v, persistAndRefresh);
            final View keepStickersRow = keepStickersSw.getParent() instanceof View
                    ? (View) keepStickersSw.getParent() : null;
            syncKeepStickersRef[0] = () -> UiSheetComponents.applyConditionDisabled(
                    keepStickersRow, !state.hideMedia);
            syncKeepStickersRef[0].run();

            content.addView(scopeCard, UiSheetComponents.topMarginLp(activity, 12));

            refreshPreviewStrip.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
