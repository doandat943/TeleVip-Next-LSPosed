package com.magiii.televipnext.features.ai.core;

import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;

/**
 * Runtime privacy guard enforcing {@link AiConfig.State#blockSecretChats} and
 * {@link AiConfig.State#blockHiddenChats} across all AI entry points.
 */
public final class AiPrivacyGuard {

    private AiPrivacyGuard() {}

    public static boolean isDialogBlocked(int account, long dialogId) {
        return com.magiii.televipnext.core.privacy.PrivacyContext.isExternalAiBlocked(account, dialogId);
    }

    public static boolean isDialogBlockedFailClosed(
            int account, long dialogId, AiTaskSlot slot) {
        return com.magiii.televipnext.core.privacy.PrivacyContext
                .isExternalAiBlockedForModel(account, dialogId, slot, true);
    }
}
