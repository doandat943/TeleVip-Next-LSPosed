package com.magiii.televipnext.features.ai;

import com.magiii.televipnext.features.ai.hooks.AiChatCatchupHooks;
import com.magiii.televipnext.features.ai.hooks.AiComposerCopilotHooks;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.features.ai.hooks.AiPhotoViewerHooks;
import com.magiii.televipnext.features.ai.hooks.AiVoiceSttHooks;
import com.magiii.televipnext.features.ai.hooks.NativeTelegramAiHooks;
import com.magiii.televipnext.features.ai.tools.AiMcpClient;
import com.magiii.televipnext.features.ai.tools.AiWebSearchClient;
import com.magiii.televipnext.logging.Logger;

/**
 * Single startup orchestrator registering all Telegram-native TeleVip AI hooks and MCP/Tool runtimes.
 */
public final class AiFeatureBootstrap {

    private static volatile boolean initialized = false;

    private AiFeatureBootstrap() {}

    public static void init() {
        if (initialized) return;
        initialized = true;

        safeInit(AiWebSearchClient::init);
        safeInit(AiMcpClient::init);
        safeInit(AiMessageMenuHooks::init);
        safeInit(AiChatCatchupHooks::init);
        safeInit(NativeTelegramAiHooks::init);
        safeInit(AiVoiceSttHooks::init);
        safeInit(AiPhotoViewerHooks::init);
        safeInit(AiComposerCopilotHooks::init);
    }

    private static void safeInit(Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
