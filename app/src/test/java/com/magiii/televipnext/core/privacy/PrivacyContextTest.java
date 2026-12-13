package com.magiii.televipnext.core.privacy;

import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PrivacyContextTest {

    private static final long SECRET_DIALOG_ID = GhostPeerResolver.makeEncryptedDialogId(42);
    private static final long HIDDEN_DIALOG_ID = -100555L;
    private static final long NORMAL_USER_ID = 123456L;
    private static final long NORMAL_CHANNEL_ID = -100999888L;

    @Before
    @After
    public void resetPrivacyState() {
        AiConfig.resetForTests(null);
        HiddenChatsSession.lockNow();
        HiddenChatsConfig.save(new HiddenChatsConfig.State());
        for (int i = 0; i < 5; i++) {
            HiddenChatsSession.unregisterProtectedDialog();
        }
    }

    private static AiConfig.State makeAiState(boolean localEndpoint, boolean blockSecret, boolean blockHidden) {
        AiConfig.State st = new AiConfig.State();
        st.blockSecretChats = blockSecret;
        st.blockHiddenChats = blockHidden;

        AiProvider p = AiProvider.createBlank(localEndpoint ? "local" : "cloud", AiProtocol.OPENAI_CHAT_COMPLETIONS);
        p.name = localEndpoint ? "Ollama" : "OpenAI";
        p.baseUrl = localEndpoint ? "http://127.0.0.1:11434/v1" : "https://api.openai.com/v1";
        p.apiKeys = localEndpoint ? "" : "sk-cloud-secret";
        AiModelEntry m = AiModelEntry.create(localEndpoint ? "llama3" : "gpt-4.1");
        p.upsertModel(m);
        p.normalize();
        st.providers.add(p);
        st.taskRoutes.put(AiTaskSlot.DEFAULT_CHAT.id, new AiModelRef(p.id, m.id));
        return st;
    }

    private static void configureHiddenDialog(long dialogId) {
        HiddenChatsConfig.State hState = new HiddenChatsConfig.State();
        String[] pin = HiddenChatsConfig.hashPin("1357");
        hState.pinHash = pin[0];
        hState.pinSalt = pin[1];
        hState.enabled = true;
        hState.hiddenDialogs.put("0", Collections.singletonList(dialogId));
        HiddenChatsConfig.save(hState);
    }

    @Test
    public void distinguishesEncryptedAndHiddenDialogsAndRespectsLockState() {
        assertTrue(PrivacyContext.isEncryptedDialog(SECRET_DIALOG_ID));
        assertFalse(PrivacyContext.isEncryptedDialog(NORMAL_USER_ID));
        assertFalse(PrivacyContext.isEncryptedDialog(NORMAL_CHANNEL_ID));
        assertFalse(PrivacyContext.isEncryptedDialog(0L));

        configureHiddenDialog(HIDDEN_DIALOG_ID);
        assertTrue(PrivacyContext.isHiddenDialog(0, HIDDEN_DIALOG_ID));
        assertFalse(PrivacyContext.isHiddenDialog(1, HIDDEN_DIALOG_ID));
        assertFalse(PrivacyContext.isHiddenDialog(0, 0L));

        // Locked session conceals configured hidden dialogs but not non-hidden dialogs
        assertFalse(PrivacyContext.isHiddenSessionRealUnlocked());
        assertTrue(PrivacyContext.isConcealedDialog(0, HIDDEN_DIALOG_ID));
        assertFalse(PrivacyContext.isConcealedDialog(0, NORMAL_USER_ID));
        assertFalse(PrivacyContext.isConcealedDialog(0, 0L));

        // Real unlock state reveals hidden dialogs whereas disabled config reveals none as hidden
        HiddenChatsSession.markUnlocked(false);
        assertTrue(PrivacyContext.isHiddenSessionRealUnlocked());
        assertFalse(PrivacyContext.isConcealedDialog(0, HIDDEN_DIALOG_ID));

        HiddenChatsSession.lockNow();
        HiddenChatsConfig.State st = HiddenChatsConfig.load();
        st.enabled = false;
        HiddenChatsConfig.save(st);
        assertFalse(PrivacyContext.isHiddenDialog(0, HIDDEN_DIALOG_ID));
        assertFalse(PrivacyContext.isConcealedDialog(0, HIDDEN_DIALOG_ID));
    }

    @Test
    public void failsClosedForCloudAiAndAllowsVerifiedLocalModels() {
        configureHiddenDialog(HIDDEN_DIALOG_ID);

        // Cloud model with guards enabled -> blocks secret, hidden, and unknown (0L) dialogs
        AiConfig.resetForTests(makeAiState(false, true, true));
        assertTrue(PrivacyContext.isExternalAiBlocked(0, SECRET_DIALOG_ID));
        assertTrue(PrivacyContext.isExternalAiBlocked(0, HIDDEN_DIALOG_ID));
        assertFalse(PrivacyContext.isExternalAiBlocked(0, NORMAL_USER_ID));

        assertTrue(PrivacyContext.isExternalAiBlockedForModel(0, SECRET_DIALOG_ID, AiTaskSlot.DEFAULT_CHAT, true));
        assertTrue(PrivacyContext.isExternalAiBlockedForModel(0, HIDDEN_DIALOG_ID, AiTaskSlot.DEFAULT_CHAT, true));
        assertTrue(PrivacyContext.isExternalAiBlockedForModel(0, 0L, AiTaskSlot.DEFAULT_CHAT, true));
        assertFalse(PrivacyContext.isExternalAiBlockedForModel(0, 0L, AiTaskSlot.DEFAULT_CHAT, false));
        assertFalse(PrivacyContext.isExternalAiBlockedForModel(0, NORMAL_USER_ID, AiTaskSlot.DEFAULT_CHAT, true));

        // Local 127.0.0.1 model -> permitted even on secret, hidden, and unknown dialogs
        AiConfig.resetForTests(makeAiState(true, true, true));
        assertFalse(PrivacyContext.isExternalAiBlockedForModel(0, SECRET_DIALOG_ID, AiTaskSlot.DEFAULT_CHAT, true));
        assertFalse(PrivacyContext.isExternalAiBlockedForModel(0, HIDDEN_DIALOG_ID, AiTaskSlot.DEFAULT_CHAT, true));
        assertFalse(PrivacyContext.isExternalAiBlockedForModel(0, 0L, AiTaskSlot.DEFAULT_CHAT, true));

        // Cloud model with both privacy toggles disabled -> unknown dialog allowed
        AiConfig.resetForTests(makeAiState(false, false, false));
        assertFalse(PrivacyContext.isExternalAiBlockedForModel(0, SECRET_DIALOG_ID, AiTaskSlot.DEFAULT_CHAT, true));
        assertFalse(PrivacyContext.isExternalAiBlockedForModel(0, HIDDEN_DIALOG_ID, AiTaskSlot.DEFAULT_CHAT, true));
        assertFalse(PrivacyContext.isExternalAiBlockedForModel(0, 0L, AiTaskSlot.DEFAULT_CHAT, true));

        // Concrete-model overload defeats slot/UI model-picker override
        AiConfig.State localSlotWithGuards = makeAiState(true, true, true);
        AiConfig.resetForTests(localSlotWithGuards);
        AiResolvedModel localModel = localSlotWithGuards.resolveModel(AiTaskSlot.DEFAULT_CHAT);
        AiResolvedModel cloudModel = makeAiState(false, true, true).resolveModel(AiTaskSlot.DEFAULT_CHAT);
        assertFalse(PrivacyContext.isExternalAiBlockedForModel(0, SECRET_DIALOG_ID, localModel, true));
        assertTrue(PrivacyContext.isExternalAiBlockedForModel(0, SECRET_DIALOG_ID, cloudModel, true));
    }

    @Test
    public void flagSecureTracksProtectedDialogsWithoutUnderflow() {
        assertFalse(PrivacyContext.shouldEnforceFlagSecure(null));

        HiddenChatsSession.unregisterProtectedDialog();
        assertFalse(PrivacyContext.shouldEnforceFlagSecure(null));

        HiddenChatsSession.registerProtectedDialog();
        assertTrue(PrivacyContext.shouldEnforceFlagSecure(null));

        HiddenChatsSession.unregisterProtectedDialog();
        assertFalse(PrivacyContext.shouldEnforceFlagSecure(null));
    }
}
