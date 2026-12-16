package com.magiii.televipnext.core.privacy;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;

/**
 * Unified privacy &amp; security predicate authority across Hidden Chats, Secret Chats,
 * Passcode lock, {@code FLAG_SECURE} enforcement, and external AI/Translator fail-closed gates.
 */
public final class PrivacyContext {

    private PrivacyContext() {}

    public static boolean isEncryptedDialog(long dialogId) {
        return GhostPeerResolver.isEncryptedDialog(dialogId);
    }

    public static boolean isHiddenDialog(int account, long dialogId) {
        return dialogId != 0L && HiddenChatsConfig.isHidden(account, dialogId);
    }

    public static boolean isConcealedDialog(int account, long dialogId) {
        return dialogId != 0L && HiddenChatsSession.shouldConcealDialog(account, dialogId);
    }

    public static boolean isHiddenSessionRealUnlocked() {
        return HiddenChatsSession.isRealUnlocked();
    }

    public static boolean isTelegramPasscodeLocked() {
        if (Utils.classLoader == null) return false;
        Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
        return scCls != null && MappedReflect.getStaticBoolean(scCls, "SharedConfig", "appLocked", false);
    }

    public static boolean shouldEnforceFlagSecure() {
        return HiddenChatsSession.hasActiveProtectedUi() || isTelegramPasscodeLocked();
    }

    public static boolean isExternalAiBlocked(int account, long dialogId) {
        if (dialogId == 0L) return false;
        AiConfig.State st = AiConfig.getState();
        if (st.blockSecretChats && isEncryptedDialog(dialogId)) {
            return true;
        }
        return st.blockHiddenChats && isHiddenDialog(account, dialogId);
    }

    /**
     * Returns {@code true} when no AI entry point should be shown or allowed for {@code dialogId},
     * permitting local LAN/loopback models (e.g. Ollama) even inside Secret/Hidden chats.
     */
    public static boolean isAiEntryBlocked(int account, long dialogId) {
        return isExternalAiBlocked(account, dialogId) && !AiConfig.hasAnyLocalReadyModel();
    }

    public static boolean isLocalOnlyRequired(int account, long dialogId, boolean failClosedOnUnknownDialog) {
        if (dialogId != 0L) {
            return isExternalAiBlocked(account, dialogId);
        }
        AiConfig.State st = AiConfig.getState();
        return failClosedOnUnknownDialog && (st.blockSecretChats || st.blockHiddenChats);
    }

    /**
     * Fails closed when {@code dialogId} is blocked or unresolvable (if {@code failClosedOnUnknownDialog}
     * is {@code true} and privacy guards are active), permitting ONLY verified local LAN/loopback models.
     */
    public static boolean isExternalAiBlockedForModel(
            int account, long dialogId, AiResolvedModel concreteModel, boolean failClosedOnUnknownDialog) {
        if (!isLocalOnlyRequired(account, dialogId, failClosedOnUnknownDialog)) {
            return false;
        }
        return concreteModel == null || !concreteModel.isLocalEndpoint();
    }

    public static boolean isExternalAiBlockedForModel(
            int account, long dialogId, AiTaskSlot slot, boolean failClosedOnUnknownDialog) {
        AiResolvedModel model = slot != null ? AiConfig.resolveModel(slot) : null;
        return isExternalAiBlockedForModel(account, dialogId, model, failClosedOnUnknownDialog);
    }
}
