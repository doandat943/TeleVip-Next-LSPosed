package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.features.messages.autosplit.AutoSplitConfig;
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
 * Bottom sheet for configuring Auto-Split Long Messages: master switch, chunk size preset,
 * sequential delivery delay, reply-on-first-chunk, and silent follow-up chunks.
 */
public final class AutoSplitSheet {

    private AutoSplitSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.AutoSplitLongMessages), 0.85f, 620);
            LinearLayout content = sheet.content;

            final AutoSplitConfig.State state = AutoSplitConfig.load().copy();

            // 1. Master Toggle Card
            LinearLayout toggleCard = UiSheetComponents.createCard(activity, p);

            // 2. Options Card
            LinearLayout optionsCard = UiSheetComponents.createCard(activity, p);
            optionsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.AutoSplitOptionsSection),
                    Color.rgb(0, 122, 255), UiVectorIcons.ICON_MESSAGES));

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final Runnable[] refreshChips = new Runnable[2];
            Runnable persistAndRefresh = () -> {
                AutoSplitConfig.save(state);
                optionsCard.setAlpha(state.enabled ? 1.0f : 0.55f);
                if (refreshChips[0] != null) refreshChips[0].run();
                if (refreshChips[1] != null) refreshChips[1].run();
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, toggleCard,
                    Translator.get(Keys.AutoSplitLongMessages), null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh, false);
            UiSheetComponents.addCardHint(activity, p, rtl, toggleCard,
                    Translator.get(Keys.AutoSplitLongMessagesHint));

            content.addView(toggleCard, UiSheetComponents.matchWrap());

            // Chunk size chip selector
            String[] sizeLabels = new String[AutoSplitConfig.CHUNK_SIZE_PRESETS.length];
            for (int i = 0; i < AutoSplitConfig.CHUNK_SIZE_PRESETS.length; i++) {
                sizeLabels[i] = String.valueOf(AutoSplitConfig.CHUNK_SIZE_PRESETS[i]);
            }
            refreshChips[0] = UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, optionsCard,
                    Translator.get(Keys.AutoSplitChunkSize),
                    sizeLabels,
                    () -> indexOfInt(AutoSplitConfig.CHUNK_SIZE_PRESETS, state.maxChunkLength, 3),
                    idx -> {
                        state.maxChunkLength = AutoSplitConfig.CHUNK_SIZE_PRESETS[idx];
                        ensureMasterEnabled.run();
                        persistAndRefresh.run();
                    },
                    true);

            // Delay chip selector
            String[] delayLabels = {
                    Translator.get(Keys.AutoSplitDelayInstant),
                    "250ms",
                    "500ms",
                    "1s"
            };
            refreshChips[1] = UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, optionsCard,
                    Translator.get(Keys.AutoSplitChunkDelay),
                    delayLabels,
                    () -> indexOfInt(AutoSplitConfig.DELAY_MS_PRESETS, state.chunkDelayMs, 1),
                    idx -> {
                        state.chunkDelayMs = AutoSplitConfig.DELAY_MS_PRESETS[idx];
                        ensureMasterEnabled.run();
                        persistAndRefresh.run();
                    },
                    true);

            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.AutoSplitReplyFirstOnly), Translator.get(Keys.AutoSplitReplyFirstOnlyDesc),
                    () -> state.replyFirstChunkOnly, v -> { if (v) ensureMasterEnabled.run(); state.replyFirstChunkOnly = v; },
                    persistAndRefresh, true);

            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.AutoSplitSilentFollowUp), Translator.get(Keys.AutoSplitSilentFollowUpDesc),
                    () -> state.silentFollowUpChunks, v -> { if (v) ensureMasterEnabled.run(); state.silentFollowUpChunks = v; },
                    persistAndRefresh, true);

            content.addView(optionsCard, UiSheetComponents.topMarginLp(activity, 12));

            optionsCard.setAlpha(state.enabled ? 1.0f : 0.55f);
            if (refreshChips[0] != null) refreshChips[0].run();
            if (refreshChips[1] != null) refreshChips[1].run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static int indexOfInt(int[] arr, int val, int fallback) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == val) return i;
        }
        return fallback;
    }
}
