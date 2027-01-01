package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingPipeline;

import org.junit.After;
import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class WholeChatTranslatePremiumGateTest {

    private static final String CORPUS_DIR =
            "/home/doandat943/.gemini/antigravity/brain/7399f42c-10ed-43b7-a693-9479115c4843/scratch/client_audit/apks";

    @After
    public void cleanupScopes() {
        for (int i = 0; i < 80; i++) {
            TranslatorHooks.exitWholeChatPremiumScope();
        }
    }

    @Test
    public void parseWholeChatPremiumGatesHandlesValidMalformedAndUnmappedValues() {
        assertTrue(TranslatorHooks.parseWholeChatPremiumGates(null).isEmpty());
        assertTrue(TranslatorHooks.parseWholeChatPremiumGates("").isEmpty());
        assertTrue(TranslatorHooks.parseWholeChatPremiumGates("wholeChatPremiumGates").isEmpty());

        List<TranslatorHooks.WholeChatGateSpec> specs = TranslatorHooks.parseWholeChatPremiumGates(
                "vr1#Bd#1; bad; a#b#; #b#1; a#b#c#1; a#b#-1; ofa#onClick#1 ; org.telegram.ui.LanguageSelectActivity#i0#2");
        assertEquals(3, specs.size());
        assertEquals("vr1", specs.get(0).className);
        assertEquals("Bd", specs.get(0).methodName);
        assertEquals(1, specs.get(0).paramCount);
        assertEquals("ofa", specs.get(1).className);
        assertEquals("onClick", specs.get(1).methodName);
        assertEquals(1, specs.get(1).paramCount);
        assertEquals("org.telegram.ui.LanguageSelectActivity", specs.get(2).className);
        assertEquals("i0", specs.get(2).methodName);
        assertEquals(2, specs.get(2).paramCount);
    }

    @Test
    public void wholeChatPremiumScopeBalancesNestedActiveAndInactiveCalls() {
        assertFalse(TranslatorHooks.isWholeChatPremiumScopeActive(true));

        TranslatorHooks.enterWholeChatPremiumScope(true);
        assertTrue(TranslatorHooks.isWholeChatPremiumScopeActive(true));
        assertFalse(TranslatorHooks.isWholeChatPremiumScopeActive(false));

        TranslatorHooks.enterWholeChatPremiumScope(false);
        assertTrue(TranslatorHooks.isWholeChatPremiumScopeActive(true));

        TranslatorHooks.enterWholeChatPremiumScope(true);
        assertTrue(TranslatorHooks.isWholeChatPremiumScopeActive(true));

        TranslatorHooks.exitWholeChatPremiumScope();
        assertTrue(TranslatorHooks.isWholeChatPremiumScopeActive(true));

        TranslatorHooks.exitWholeChatPremiumScope();
        assertTrue(TranslatorHooks.isWholeChatPremiumScopeActive(true));

        TranslatorHooks.exitWholeChatPremiumScope();
        assertFalse(TranslatorHooks.isWholeChatPremiumScopeActive(true));

        // Extra exits never underflow
        TranslatorHooks.exitWholeChatPremiumScope();
        assertFalse(TranslatorHooks.isWholeChatPremiumScopeActive(true));
    }

    @Test
    public void resolvesExpectedWholeChatGatesOnTelegramWebApk() throws Exception {
        File apk = new File(CORPUS_DIR, "org.telegram.messenger.web.apk");
        Assume.assumeTrue("Telegram Web APK corpus missing", apk.isFile());

        Map<String, String> classMap = new HashMap<>();
        Map<String, String> fieldMap = new HashMap<>();
        Map<String, String> methodMap = new HashMap<>();
        Map<String, String> tlMap = new HashMap<>();
        MappingContext ctx = new MappingContext(classMap, fieldMap, methodMap, tlMap);
        DexScanner scanner = new DexScanner(apk.getAbsolutePath());
        MappingPipeline.resolveAll(ctx, scanner, WholeChatTranslatePremiumGateTest.class.getClassLoader());

        assertEquals("M", methodMap.get("TranslateController#toggleTranslatingDialog"));
        assertEquals("w", methodMap.get("TranslateController#isFeatureAvailable1"));
        assertEquals("p", methodMap.get("TranslateController#isFeatureAvailableDialogMethods"));
        String gates = methodMap.get("TranslateController#wholeChatPremiumGates");
        assertNotNull(gates);
        assertTrue("Expected coe#onClick#1 in " + gates, gates.contains("coe#onClick#1"));
        assertTrue("Expected k0#e#2 in " + gates, gates.contains("k0#e#2"));
        assertTrue("Expected LanguageSelectActivity#q0#2 in " + gates,
                gates.contains("org.telegram.ui.LanguageSelectActivity#q0#2"));
    }

    @Test
    public void excludesChatActivityCreateViewOnMomogramApk() throws Exception {
        File apk = new File(CORPUS_DIR, "momo.gram.apk");
        Assume.assumeTrue("Momogram APK corpus missing", apk.isFile());

        Map<String, String> classMap = new HashMap<>();
        Map<String, String> fieldMap = new HashMap<>();
        Map<String, String> methodMap = new HashMap<>();
        Map<String, String> tlMap = new HashMap<>();
        MappingContext ctx = new MappingContext(classMap, fieldMap, methodMap, tlMap);
        DexScanner scanner = new DexScanner(apk.getAbsolutePath());
        MappingPipeline.resolveAll(ctx, scanner, WholeChatTranslatePremiumGateTest.class.getClassLoader());

        String gates = methodMap.get("TranslateController#wholeChatPremiumGates");
        assertNotNull(gates);
        assertFalse("Must exclude ChatActivity#createView#1, got " + gates,
                gates.contains("org.telegram.ui.ChatActivity#createView#1"));
        assertTrue("Expected LanguageSelectActivity#lambda$createView$0#2 in " + gates,
                gates.contains("org.telegram.ui.LanguageSelectActivity#lambda$createView$0#2"));
    }

    @Test
    public void wholeChatTranslateUnlockHonorsForceGlobalEvenWhenEngineOverrideOff() {
        assertFalse(TranslatorHooks.isWholeChatTranslateUnlockActive(null));

        TranslatorConfig.State st = new TranslatorConfig.State();
        st.enabled = false;
        st.forceGlobalTranslate = false;
        assertFalse(TranslatorHooks.isWholeChatTranslateUnlockActive(st));

        st.enabled = false;
        st.forceGlobalTranslate = true;
        assertTrue(TranslatorHooks.isWholeChatTranslateUnlockActive(st));

        st.enabled = true;
        st.forceGlobalTranslate = false;
        assertTrue(TranslatorHooks.isWholeChatTranslateUnlockActive(st));

        st.enabled = true;
        st.forceGlobalTranslate = true;
        assertTrue(TranslatorHooks.isWholeChatTranslateUnlockActive(st));
    }
}
