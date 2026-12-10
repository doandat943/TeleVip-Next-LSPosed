package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.features.privacy.CleanLinksConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

/**
 * Bottom sheet for configuring Clean Tracking Links &amp; Safe Link Preview.
 */
final class CleanLinksSheet {

    private CleanLinksSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.CleanTrackingLinks), 0.85f, 620);
            LinearLayout content = sheet.content;

            final CleanLinksConfig.State state = CleanLinksConfig.load().copy();

            // 1. Master Toggle Card
            LinearLayout toggleCard = UiSheetComponents.createCard(activity, p);

            // 2. Options Card
            LinearLayout optionsCard = UiSheetComponents.createCard(activity, p);
            optionsCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.CleanLinksOptionsSection),
                    Color.rgb(139, 107, 255), UiDesign.ICON_GHOST));

            Runnable persistAndRefresh = () -> {
                CleanLinksConfig.save(state);
                optionsCard.setAlpha(state.enabled ? 1.0f : 0.55f);
                if (onChanged != null) onChanged.run();
            };

            UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, toggleCard,
                    Translator.get(Keys.CleanTrackingLinks), null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh, false);
            UiSheetComponents.addCardHint(activity, p, rtl, toggleCard,
                    Translator.get(Keys.CleanTrackingLinksHint));

            content.addView(toggleCard, UiSheetComponents.matchWrap());

            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksIncoming), Translator.get(Keys.CleanLinksIncomingDesc),
                    () -> state.cleanIncomingOpen, v -> state.cleanIncomingOpen = v,
                    persistAndRefresh, true);

            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksOutgoing), Translator.get(Keys.CleanLinksOutgoingDesc),
                    () -> state.cleanOutgoingSend, v -> state.cleanOutgoingSend = v,
                    persistAndRefresh, true);

            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksSafePreview), Translator.get(Keys.CleanLinksSafePreviewDesc),
                    () -> state.safeLinkPreview, v -> state.safeLinkPreview = v,
                    persistAndRefresh, true);

            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksClipboard), Translator.get(Keys.CleanLinksClipboardDesc),
                    () -> state.cleanClipboardCopy, v -> state.cleanClipboardCopy = v,
                    persistAndRefresh, true);

            content.addView(optionsCard, UiSheetComponents.topMarginLp(activity, 12));

            optionsCard.setAlpha(state.enabled ? 1.0f : 0.55f);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
