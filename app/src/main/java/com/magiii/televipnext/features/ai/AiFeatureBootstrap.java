package com.magiii.televipnext.features.ai;

import com.magiii.televipnext.features.ai.hooks.AiChatCatchupHooks;
import com.magiii.televipnext.features.ai.hooks.AiComposerCopilotHooks;
import com.magiii.televipnext.features.ai.hooks.AiPhotoViewerHooks;
import com.magiii.televipnext.features.ai.hooks.AiVoiceSttHooks;
import com.magiii.televipnext.features.ai.hooks.NativeTelegramAiHooks;
import com.magiii.televipnext.features.ai.tools.AiMcpClient;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.core.logging.Logger;

/**
 * Single startup orchestrator registering all Telegram-native TeleVip AI hooks and MCP/Tool runtimes.
 */
public final class AiFeatureBootstrap {

    private static volatile boolean initialized = false;

    private AiFeatureBootstrap() {}

    public static void init() {
        if (initialized) return;
        initialized = true;

        safeInit("AiMcpClient", AiMcpClient::init);
        safeInit("AiChatCatchupHooks", AiChatCatchupHooks::init);
        safeInit("NativeTelegramAiHooks", NativeTelegramAiHooks::init);
        safeInit("AiVoiceSttHooks", AiVoiceSttHooks::init);
        safeInit("AiPhotoViewerHooks", AiPhotoViewerHooks::init);
        safeInit("AiComposerCopilotHooks", AiComposerCopilotHooks::init);
    }

    private static void safeInit(String name, Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            DiagnosticLogBuffer.recordBreadcrumbDefault("HookFail", name + " -> " + t.getClass().getSimpleName());
            Logger.e(t);
        }
    }
}
