package com.magiii.televipnext.core.privacy;

import android.app.Activity;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.core.utils.Utils;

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
        try {
            if (Utils.classLoader == null) return false;
            Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            if (scCls == null) return false;
            return MappedReflect.getStaticBoolean(scCls, "SharedConfig", "appLocked", false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean shouldEnforceFlagSecure(Activity activity) {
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
        AiConfig.State st = AiConfig.getState();
        if (dialogId != 0L) {
            return isExternalAiBlocked(account, dialogId);
        }
        return failClosedOnUnknownDialog && st != null && (st.blockSecretChats || st.blockHiddenChats);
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
        AiConfig.State st = AiConfig.getState();
        AiResolvedModel model = (st != null && slot != null) ? st.resolveModel(slot) : null;
        return isExternalAiBlockedForModel(account, dialogId, model, failClosedOnUnknownDialog);
    }
}
