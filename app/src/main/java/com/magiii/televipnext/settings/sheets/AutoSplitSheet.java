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
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for configuring Auto-Split Long Messages: master switch, chunk size preset,
 * sequential delivery delay, reply-on-first-chunk, and silent follow-up chunks.
 */
public final class AutoSplitSheet {

    private static final UiOptionSpec OPT_CHUNK_SIZE = UiOptionSpec.of("ChunkSize", Keys.AutoSplitChunkSize);
    private static final UiOptionSpec OPT_CHUNK_DELAY = UiOptionSpec.of("ChunkDelay", Keys.AutoSplitChunkDelay);
    private static final UiOptionSpec OPT_REPLY_FIRST_ONLY = UiOptionSpec.of(
            "ReplyFirstOnly", Keys.AutoSplitReplyFirstOnly, Keys.AutoSplitReplyFirstOnlyDesc);
    private static final UiOptionSpec OPT_SILENT_FOLLOW_UP = UiOptionSpec.of(
            "SilentFollowUp", Keys.AutoSplitSilentFollowUp, Keys.AutoSplitSilentFollowUpDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.AutoSplit, UiSheetSpec.TAB_CHATS, Keys.SendingInteractionSettings)
            .keywords("split long message chunk 4096 markdown paragraph")
            .options(
                    OPT_CHUNK_SIZE,
                    OPT_CHUNK_DELAY,
                    OPT_REPLY_FIRST_ONLY,
                    OPT_SILENT_FOLLOW_UP)
            .build();

    private AutoSplitSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.AutoSplit), 0.85f, 620);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            LinearLayout content = sheet.content;

            final AutoSplitConfig.State state = AutoSplitConfig.load().copy();

            LinearLayout toggleCard = ui.card();

            LinearLayout optionsCard = ui.card();
            ui.sectionHeader(optionsCard, Keys.AutoSplitOptionsSection,
                    Color.rgb(0, 122, 255), UiVectorIcons.ICON_MESSAGES);

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final Runnable[] refreshChips = new Runnable[2];
            Runnable persistAndRefresh = () -> {
                AutoSplitConfig.save(state);
                ui.applyEnabledAlpha(state.enabled, optionsCard);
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

            masterSwRef[0] = UiSheetComponents.addToggleRow(activity, p, mediumTf, ui.rtl, toggleCard,
                    Translator.get(Keys.AutoSplit), null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh, false);
            ui.bindMaster(masterSwRef[0]);
            ui.hint(toggleCard, Keys.AutoSplitHint);

            content.addView(toggleCard, UiSheetComponents.matchWrap());

            String[] sizeLabels = new String[AutoSplitConfig.CHUNK_SIZE_PRESETS.length];
            for (int i = 0; i < AutoSplitConfig.CHUNK_SIZE_PRESETS.length; i++) {
                sizeLabels[i] = String.valueOf(AutoSplitConfig.CHUNK_SIZE_PRESETS[i]);
            }
            refreshChips[0] = ui.chips(
                    optionsCard, OPT_CHUNK_SIZE,
                    sizeLabels,
                    () -> indexOfInt(AutoSplitConfig.CHUNK_SIZE_PRESETS, state.maxChunkLength, 3),
                    idx -> {
                        state.maxChunkLength = AutoSplitConfig.CHUNK_SIZE_PRESETS[idx];
                        ensureMasterEnabled.run();
                        persistAndRefresh.run();
                    },
                    true);

            String[] delayLabels = {
                    Translator.get(Keys.AutoSplitDelayInstant),
                    "250ms",
                    "500ms",
                    "1s"
            };
            refreshChips[1] = ui.chips(
                    optionsCard, OPT_CHUNK_DELAY,
                    delayLabels,
                    () -> indexOfInt(AutoSplitConfig.DELAY_MS_PRESETS, state.chunkDelayMs, 1),
                    idx -> {
                        state.chunkDelayMs = AutoSplitConfig.DELAY_MS_PRESETS[idx];
                        ensureMasterEnabled.run();
                        persistAndRefresh.run();
                    },
                    true);

            ui.toggle(optionsCard, OPT_REPLY_FIRST_ONLY,
                    () -> state.replyFirstChunkOnly, v -> { if (v) ensureMasterEnabled.run(); state.replyFirstChunkOnly = v; },
                    persistAndRefresh);

            ui.toggle(optionsCard, OPT_SILENT_FOLLOW_UP,
                    () -> state.silentFollowUpChunks, v -> { if (v) ensureMasterEnabled.run(); state.silentFollowUpChunks = v; },
                    persistAndRefresh);

            content.addView(optionsCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.applyEnabledAlpha(state.enabled, optionsCard);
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
