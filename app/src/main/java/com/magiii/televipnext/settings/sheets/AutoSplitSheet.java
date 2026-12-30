package com.magiii.televipnext.settings.sheets;

import android.content.Context;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitConfig;

/**
 * Declarative bottom sheet for configuring Auto-Split Long Messages: master switch, chunk size
 * preset, sequential delivery delay, reply-on-first-chunk, and silent follow-up chunks.
 */
public final class AutoSplitSheet {

    private static final UiSheetSchema<AutoSplitConfig.State> SCHEMA = UiSheetSchema
            .<AutoSplitConfig.State>row(Keys.AutoSplit, UiSheetSpec.TAB_CHATS, Keys.SendingInteractionSettings)
            .keywords("split long message caption chunk 4096 1024 2048 markdown paragraph")
            .sheetHeight(0.85f, 640)
            .state(() -> AutoSplitConfig.load().copy(), AutoSplitConfig::save)
            .inlineMasterCard(Keys.AutoSplitHint, s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.AutoSplitOptionsSection, 0xFF007AFF, UiVectorIcons.ICON_MESSAGES, c -> c
                    .intValue("ChunkSize", Keys.AutoSplitChunkSize, null,
                            AutoSplitConfig.MIN_CHUNK_LENGTH, AutoSplitConfig.MAX_CHUNK_LENGTH, 100,
                            AutoSplitConfig.CHUNK_SIZE_PRESETS, true,
                            String::valueOf,
                            s -> s.maxChunkLength, (s, v) -> s.maxChunkLength = v)
                    .intValue("ChunkDelay", Keys.AutoSplitChunkDelay, null,
                            0, AutoSplitConfig.MAX_CHUNK_DELAY_MS, 50,
                            AutoSplitConfig.DELAY_MS_PRESETS, true,
                            ms -> ms <= 0
                                    ? Translator.get(Keys.AutoSplitDelayInstant)
                                    : (ms >= 1000 && ms % 1000 == 0 ? (ms / 1000) + "s" : ms + "ms"),
                            s -> s.chunkDelayMs, (s, v) -> s.chunkDelayMs = v)
                    .toggle("SplitLongCaptions", Keys.AutoSplitSplitCaptions, Keys.AutoSplitSplitCaptionsDesc,
                            s -> s.splitLongCaptions, (s, v) -> s.splitLongCaptions = v)
                    .toggle("ReplyFirstOnly", Keys.AutoSplitReplyFirstOnly, Keys.AutoSplitReplyFirstOnlyDesc,
                            s -> s.replyFirstChunkOnly, (s, v) -> s.replyFirstChunkOnly = v)
                    .toggle("SilentFollowUp", Keys.AutoSplitSilentFollowUp, Keys.AutoSplitSilentFollowUpDesc,
                            s -> s.silentFollowUpChunks, (s, v) -> s.silentFollowUpChunks = v))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private AutoSplitSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
    }
}
