package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertNotNull;

public class Telegram1346MappingIntegrationTest {

    private static final String TG_1346_APK =
            "/home/doandat943/.gemini/antigravity/brain/91a4a84d-dba7-4c56-9d7f-ce525b14e653/scratch/tg_1346/tg_web_1346.apk";

    @Test
    public void resolvesTranslateControllerChatInfoAndMainTabsOnTg1346() throws Exception {
        File apk = new File(TG_1346_APK);
        Assume.assumeTrue("TG 13.4.6 APK fixture not present", apk.isFile());

        Map<String, String> classMap = new HashMap<>();
        Map<String, String> fieldMap = new HashMap<>();
        Map<String, String> methodMap = new HashMap<>();
        Map<String, String> tlDiscMap = new HashMap<>();
        MappingContext ctx = new MappingContext(classMap, fieldMap, methodMap, tlDiscMap);

        DexScanner scanner = new DexScanner(apk.getAbsolutePath());
        MappingPipeline.resolveAll(ctx, scanner, Telegram1346MappingIntegrationTest.class.getClassLoader());

        assertNotNull("TranslateController class", classMap.get(ClassNames.TRANSLATE_CONTROLLER));
        assertNotNull("TranslateController#isLanguageRestricted", methodMap.get("TranslateController#isLanguageRestricted"));
        assertNotNull("TranslateController#isContextTranslateEnabled", methodMap.get("TranslateController#isContextTranslateEnabled"));
        assertNotNull("TranslateController#isDialogTranslatable", methodMap.get("TranslateController#isDialogTranslatable"));
        assertNotNull("TranslateController#isTranslateDialogHidden", methodMap.get("TranslateController#isTranslateDialogHidden"));
        assertNotNull("ChatActivity#currentChatInfo", fieldMap.get("ChatActivity#currentChatInfo"));
        assertNotNull("MainTabsActivity#checkUi_callTabVisible", methodMap.get("MainTabsActivity#checkUi_callTabVisible"));
        assertNotNull("MessagesController#isNewsFeedAvailable", methodMap.get("MessagesController#isNewsFeedAvailable"));
        assertNotNull("MainTabsActivity#checkOptionalTabs", methodMap.get("MainTabsActivity#checkOptionalTabs"));
        assertNotNull("SendingMediaInfo#thumbPath", fieldMap.get("SendingMediaInfo#thumbPath"));
    }
}
