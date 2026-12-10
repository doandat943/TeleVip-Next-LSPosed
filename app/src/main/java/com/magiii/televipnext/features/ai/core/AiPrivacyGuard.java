package com.magiii.televipnext.features.ai.core;

import com.magiii.televipnext.features.ghostMode.GhostPeerResolver;
import com.magiii.televipnext.features.hiddenChats.HiddenChatsConfig;

/**
 * Runtime privacy guard enforcing {@link AiConfig.State#blockSecretChats} and
 * {@link AiConfig.State#blockHiddenChats} across all AI entry points.
 */
public final class AiPrivacyGuard {

    private AiPrivacyGuard() {}

    public static boolean isDialogBlocked(int account, long dialogId) {
        if (dialogId == 0L) return false;
        AiConfig.State st = AiConfig.getState();
        if (st.blockSecretChats && GhostPeerResolver.isEncryptedDialog(dialogId)) {
            return true;
        }
        if (st.blockHiddenChats && HiddenChatsConfig.isHidden(account, dialogId)) {
            return true;
        }
        return false;
    }
}
