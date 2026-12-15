package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.ui.chatappearance.ChatAppearanceConfig;

/**
 * Bottom sheet for Chat Screen &amp; Declutter:
 * UI declutter switches, reactions behavior, and sticker time/cache/scale options.
 */
public final class ChatAppearanceSheet {

    private ChatAppearanceSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ChatAppearancePack), 0.90f, 660);
            LinearLayout content = sheet.content;

            final ChatAppearanceConfig.State state = ChatAppearanceConfig.loadCopy();

            LinearLayout declutterCard = UiSheetComponents.createCard(activity, p);
            LinearLayout reactCard = UiSheetComponents.createCard(activity, p);
            LinearLayout stickersCard = UiSheetComponents.createCard(activity, p);

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persist = () -> {
                ChatAppearanceConfig.save(state);
                float alpha = state.enabled ? 1.0f : 0.55f;
                declutterCard.setAlpha(alpha);
                reactCard.setAlpha(alpha);
                stickersCard.setAlpha(alpha);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = UiSheetComponents.addPinnedMasterCard(
                    activity, sheet, p, mediumTf, rtl,
                    Translator.get(Keys.ChatAppearancePack), null,
                    () -> state.enabled, v -> state.enabled = v, persist);

            // 1. UI & Declutter
            declutterCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxTabDeclutter),
                    Color.rgb(175, 82, 222), UiVectorIcons.ICON_UI));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, declutterCard,
                    Translator.get(Keys.ChatUxHideGreetingStickers), Translator.get(Keys.ChatUxHideGreetingStickersDesc),
                    () -> state.hideGreetingStickers, v -> { if (v) ensureMasterEnabled.run(); state.hideGreetingStickers = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, declutterCard,
                    Translator.get(Keys.ChatUxHideChannelShare), Translator.get(Keys.ChatUxHideChannelShareDesc),
                    () -> state.hideChannelShareButton, v -> { if (v) ensureMasterEnabled.run(); state.hideChannelShareButton = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, declutterCard,
                    Translator.get(Keys.ChatUxHideChannelBarButtons), Translator.get(Keys.ChatUxHideChannelBarButtonsDesc),
                    () -> state.hideChannelBarButtons, v -> { if (v) ensureMasterEnabled.run(); state.hideChannelBarButtons = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, declutterCard,
                    Translator.get(Keys.ChatUxHideSendAs), Translator.get(Keys.ChatUxHideSendAsDesc),
                    () -> state.hideSendAsButton, v -> { if (v) ensureMasterEnabled.run(); state.hideSendAsButton = v; }, persist, true);
            content.addView(declutterCard, UiSheetComponents.matchWrap());

            // 2. Reactions & Effects
            reactCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxTabReactions),
                    Color.rgb(255, 138, 52), UiVectorIcons.ICON_SPARKLES));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, reactCard,
                    Translator.get(Keys.ChatUxDisableDoubleTapReaction), Translator.get(Keys.ChatUxDisableDoubleTapReactionDesc),
                    () -> state.disableDoubleTapReaction, v -> { if (v) ensureMasterEnabled.run(); state.disableDoubleTapReaction = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, reactCard,
                    Translator.get(Keys.ChatUxTurnOffReactionEffects), Translator.get(Keys.ChatUxTurnOffReactionEffectsDesc),
                    () -> state.turnOffReactionEffects, v -> { if (v) ensureMasterEnabled.run(); state.turnOffReactionEffects = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, reactCard,
                    Translator.get(Keys.ChatUxHideReactions), Translator.get(Keys.ChatUxHideReactionsDesc),
                    () -> state.hideReactionsUnderMessages, v -> { if (v) ensureMasterEnabled.run(); state.hideReactionsUnderMessages = v; }, persist, true);
            content.addView(reactCard, UiSheetComponents.topMarginLp(activity, 12));

            // 3. Stickers
            stickersCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxStickersSection),
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_SPARKLES));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, stickersCard,
                    Translator.get(Keys.ChatUxHideTimeOnStickers), Translator.get(Keys.ChatUxHideTimeOnStickersDesc),
                    () -> state.hideTimeOnStickers, v -> { if (v) ensureMasterEnabled.run(); state.hideTimeOnStickers = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, stickersCard,
                    Translator.get(Keys.ChatUxKeepStickersCache), Translator.get(Keys.ChatUxKeepStickersCacheDesc),
                    () -> state.keepDownloadedStickers, v -> { if (v) ensureMasterEnabled.run(); state.keepDownloadedStickers = v; }, persist, true);

            String[] scaleLabels = new String[ChatAppearanceConfig.STICKER_SCALE_PRESETS.length];
            for (int i = 0; i < scaleLabels.length; i++) {
                scaleLabels[i] = ChatAppearanceConfig.STICKER_SCALE_PRESETS[i] + "%";
            }
            UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, stickersCard,
                    Translator.get(Keys.ChatUxStickerScaleTitle),
                    scaleLabels,
                    () -> {
                        int cur = ChatAppearanceConfig.normalizeStickerScale(state.stickerScalePercent);
                        for (int i = 0; i < ChatAppearanceConfig.STICKER_SCALE_PRESETS.length; i++) {
                            if (ChatAppearanceConfig.STICKER_SCALE_PRESETS[i] == cur) return i;
                        }
                        return 2;
                    },
                    idx -> {
                        if (idx >= 0 && idx < ChatAppearanceConfig.STICKER_SCALE_PRESETS.length) {
                            state.stickerScalePercent = ChatAppearanceConfig.STICKER_SCALE_PRESETS[idx];
                            ensureMasterEnabled.run();
                            persist.run();
                        }
                    },
                    true);
            content.addView(stickersCard, UiSheetComponents.topMarginLp(activity, 12));

            float alpha = state.enabled ? 1.0f : 0.55f;
            declutterCard.setAlpha(alpha);
            reactCard.setAlpha(alpha);
            stickersCard.setAlpha(alpha);

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
