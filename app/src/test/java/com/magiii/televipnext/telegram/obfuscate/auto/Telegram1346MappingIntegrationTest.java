package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class Telegram1346MappingIntegrationTest {

    @Test
    public void resolvesTranslateControllerChatInfoAndMainTabsOnTg1346() throws Exception {
        String path = System.getenv("TELEVIP_TG_1346_APK");
        Assume.assumeTrue("Set TELEVIP_TG_1346_APK to run integration test",
                path != null && !path.trim().isEmpty());
        File apk = new File(path.trim());
        assertTrue("APK not found: " + apk.getPath(), apk.isFile());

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
        assertTrue("TL_sendMessageTypingAction", MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_SEND_MESSAGE_TYPING_ACTION)));
        assertTrue("TL_sendMessageCancelAction", MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_SEND_MESSAGE_CANCEL_ACTION)));
        assertTrue("TL_sendMessageRecordAudioAction", MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_SEND_MESSAGE_RECORD_AUDIO_ACTION)));
        assertTrue("TL_sendMessageRecordVideoAction", MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_SEND_MESSAGE_RECORD_VIDEO_ACTION)));
        assertTrue("TL_sendMessageRecordRoundAction", MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_SEND_MESSAGE_RECORD_ROUND_ACTION)));

        // ActionBar native floating Liquid Glass mappings
        assertNotNull("BlurredBackgroundDrawableViewFactory", classMap.get(ClassNames.BLURRED_BACKGROUND_FACTORY));
        assertNotNull("BlurredBackgroundColorProviderThemed", classMap.get(ClassNames.BLURRED_BACKGROUND_COLOR_PROVIDER));
        assertNotNull("ActionBar#setupGlass", methodMap.get("ActionBar#setupGlass"));
        assertNotNull("ActionBar#glassEnabled", fieldMap.get("ActionBar#glassEnabled"));
        assertNotNull("ActionBar#glassTitleDrawable", fieldMap.get("ActionBar#glassTitleDrawable"));
        assertNotNull("ActionBar#glassBackDrawable", fieldMap.get("ActionBar#glassBackDrawable"));
        assertNotNull("ActionBar#glassMenuDrawable", fieldMap.get("ActionBar#glassMenuDrawable"));
        assertNotNull("ActionBar#glassFactory", fieldMap.get("ActionBar#glassFactory"));
        assertNotNull("ActionBar#glassColorProvider", fieldMap.get("ActionBar#glassColorProvider"));
        assertNotNull("ActionBar#menu", fieldMap.get("ActionBar#menu"));
        assertNotNull("ActionBar#backButtonImageView", fieldMap.get("ActionBar#backButtonImageView"));
        assertNotNull("ActionBar#updateColors", methodMap.get("ActionBar#updateColors"));
        assertNotNull("ActionBarMenu#setGlassMode", methodMap.get("ActionBarMenu#setGlassMode"));
        assertNotNull("BlurredBackgroundProviderImpl#actionBarGlass", methodMap.get("BlurredBackgroundProviderImpl#actionBarGlass"));
        assertNotNull("BaseFragment#resourceProvider", fieldMap.get("BaseFragment#resourceProvider"));
        assertNotNull("DialogsActivity#iBlur3FactoryGlass", fieldMap.get("DialogsActivity#iBlur3FactoryGlass"));
        assertNotNull("DialogsActivity#searchProgress", fieldMap.get("DialogsActivity#searchProgress"));
        assertNotNull("BlurredBackgroundDrawableViewFactory#create", methodMap.get("BlurredBackgroundDrawableViewFactory#create"));
        assertNotNull("BlurredBackgroundDrawable#setColorProvider", methodMap.get("BlurredBackgroundDrawable#setColorProvider"));
        assertNotNull("BlurredBackgroundDrawable#setPadding", methodMap.get("BlurredBackgroundDrawable#setPadding"));
        assertNotNull("BlurredBackgroundDrawable#setRadius", methodMap.get("BlurredBackgroundDrawable#setRadius"));
    }
}
