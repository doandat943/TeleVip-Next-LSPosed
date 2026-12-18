package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetConstructorResolver;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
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

        // Schema 210 regression assertions (B2, B5, B6, B7, B12)
        String sahClass = classMap.get(ClassNames.SEARCH_ADAPTER_HELPER);
        assertEquals("SearchAdapterHelper must unwrap synthetic lambda Les9; to Lhs9;", "hs9", sahClass);
        assertNotEquals("es9", sahClass);
        assertNotNull("LongSparseArray#size", methodMap.get("LongSparseArray#size"));
        assertNotNull("LongSparseArray#keyAt", methodMap.get("LongSparseArray#keyAt"));
        assertNotNull("LongSparseArray#valueAt", methodMap.get("LongSparseArray#valueAt"));
        assertNotNull("LongSparseArray#remove", methodMap.get("LongSparseArray#remove"));
        assertEquals("RecyclerView$Adapter#notifyDataSetChanged", "f", methodMap.get("RecyclerView$Adapter#notifyDataSetChanged"));
        assertEquals("MessageObject#messageText", "v", fieldMap.get("MessageObject#messageText"));
        assertEquals("MessageObject#caption", "y", fieldMap.get("MessageObject#caption"));
        assertEquals("MessagesController#suggestedLangCode", "v3", fieldMap.get("MessagesController#suggestedLangCode"));

        // Schema 212 spoiler preservation mappings
        assertEquals("SendMessageParams#hasMediaSpoilers", "G", fieldMap.get("SendMessageParams#hasMediaSpoilers"));
        assertEquals("SendingMediaInfo#hasMediaSpoilers", "u", fieldMap.get("SendingMediaInfo#hasMediaSpoilers"));
        assertNotNull("TLRPC$MessageMedia#spoiler", fieldMap.get("TLRPC$MessageMedia#spoiler"));

        // Schema 214 DownloadSpeed byte-budget & FileLoadOperation mappings (PR #14 hardened)
        assertEquals("FileLoadOperation#updateParams", "r", methodMap.get("FileLoadOperation#updateParams"));
        assertEquals("FileLoadOperation#updateDownloadByteBudget", "q", methodMap.get("FileLoadOperation#updateDownloadByteBudget"));
        assertEquals("FileLoadOperation#useDownloadByteBudget", "f", fieldMap.get("FileLoadOperation#useDownloadByteBudget"));
        assertEquals("FileLoadOperation#downloadConnectionsCount", "g", fieldMap.get("FileLoadOperation#downloadConnectionsCount"));
        assertEquals("FileLoadOperation#currentMaxDownloadRequests", "k0", fieldMap.get("FileLoadOperation#currentMaxDownloadRequests"));
        assertEquals("FileLoadOperation#currentDownloadChunkSize", "j0", fieldMap.get("FileLoadOperation#currentDownloadChunkSize"));
        assertEquals("FileLoadOperation#isStory", "j", fieldMap.get("FileLoadOperation#isStory"));
        assertEquals("FileLoadOperation#forceSmallChunk", "e", fieldMap.get("FileLoadOperation#forceSmallChunk"));

        // Verify TgnetConstructorResolver resolves all new R8-tgnet constructor IDs directly on TG 13.4.6 DEX
        Map<String, String> tlClasses = new HashMap<>();
        Map<String, String> tlFields = new HashMap<>();
        Map<String, String> tlMethods = new HashMap<>();
        Map<String, String> tlDiscs = new HashMap<>();
        MappingContext tlCtx = new MappingContext(tlClasses, tlFields, tlMethods, tlDiscs);
        TgnetConstructorResolver.resolveObfuscatedTgnetConstructors(tlCtx, scanner, "Lorg/telegram/tgnet/TLObject;");

        assertEquals(ClassNames.TL_MESSAGES_SEARCH, tlClasses.get(ClassNames.TL_MESSAGES_SEARCH));
        assertEquals(ClassNames.TL_INPUT_MESSAGES_FILTER_EMPTY, tlClasses.get(ClassNames.TL_INPUT_MESSAGES_FILTER_EMPTY));
        assertEquals(ClassNames.TL_INPUT_MESSAGES_FILTER_PHOTO_VIDEO, tlClasses.get(ClassNames.TL_INPUT_MESSAGES_FILTER_PHOTO_VIDEO));
        assertEquals(ClassNames.TL_INPUT_MESSAGES_FILTER_DOCUMENT, tlClasses.get(ClassNames.TL_INPUT_MESSAGES_FILTER_DOCUMENT));
        assertEquals(ClassNames.TL_INPUT_MESSAGES_FILTER_URL, tlClasses.get(ClassNames.TL_INPUT_MESSAGES_FILTER_URL));
        assertEquals(ClassNames.TL_INPUT_MESSAGES_FILTER_MUSIC, tlClasses.get(ClassNames.TL_INPUT_MESSAGES_FILTER_MUSIC));
        assertEquals(ClassNames.TL_INPUT_MESSAGES_FILTER_ROUND_VOICE, tlClasses.get(ClassNames.TL_INPUT_MESSAGES_FILTER_ROUND_VOICE));
        assertEquals(ClassNames.TL_INPUT_MESSAGES_FILTER_GIF, tlClasses.get(ClassNames.TL_INPUT_MESSAGES_FILTER_GIF));
        assertEquals(ClassNames.TL_CONTACTS_SPONSORED_PEERS_EMPTY, tlClasses.get(ClassNames.TL_CONTACTS_SPONSORED_PEERS_EMPTY));
        assertEquals(ClassNames.TL_MESSAGES_SPONSORED_MESSAGES_EMPTY, tlClasses.get(ClassNames.TL_MESSAGES_SPONSORED_MESSAGES_EMPTY));
        assertEquals(ClassNames.TL_CONTACTS_FOUND, tlClasses.get(ClassNames.TL_CONTACTS_FOUND));

        // Schema 222 Voice Transcription & TranscribeButton mappings
        assertNotNull("TranscribeButton class", classMap.get(ClassNames.TRANSCRIBE_BUTTON));
        assertNotNull("TranscribeButton#transcribePressed", methodMap.get("TranscribeButton#transcribePressed"));
        assertNotNull("TranscribeButton#onTap", methodMap.get("TranscribeButton#onTap"));
        assertNotNull("TranscribeButton#showTranscribeLock", methodMap.get("TranscribeButton#showTranscribeLock"));
        assertNotNull("TranscribeButton#parent", fieldMap.get("TranscribeButton#parent"));
        assertNotNull("TranscribeButton#premium", fieldMap.get("TranscribeButton#premium"));
        assertNotNull("TLRPC$Message#voiceTranscription", fieldMap.get("TLRPC$Message#voiceTranscription"));
        assertNotNull("TLRPC$Message#voiceTranscriptionFinal", fieldMap.get("TLRPC$Message#voiceTranscriptionFinal"));
        assertNotNull("TranscribeButton#useLocal", methodMap.get("TranscribeButton#useLocal"));
        assertNotNull("DictationAsr class", classMap.get(ClassNames.DICTATION_ASR));
        assertNotNull("DictationAsr#isLocalTranscription", methodMap.get("DictationAsr#isLocalTranscription"));
        assertEquals(ClassNames.TL_MESSAGES_MESSAGES_CONCRETE, tlClasses.get(ClassNames.TL_MESSAGES_MESSAGES_CONCRETE));
        assertEquals(ClassNames.TL_MESSAGES_MESSAGES, tlClasses.get(ClassNames.TL_MESSAGES_MESSAGES));
        // Schema 211 server fast-forward + edit TL constructors
        assertEquals(ClassNames.TL_MESSAGES_FORWARD_MESSAGES, tlClasses.get(ClassNames.TL_MESSAGES_FORWARD_MESSAGES));
        assertEquals(ClassNames.TL_MESSAGES_EDIT_MESSAGE, tlClasses.get(ClassNames.TL_MESSAGES_EDIT_MESSAGE));
        assertEquals(ClassNames.TL_UPDATE_MESSAGE_ID, tlClasses.get(ClassNames.TL_UPDATE_MESSAGE_ID));
        assertEquals(ClassNames.TL_UPDATE_NEW_MESSAGE, tlClasses.get(ClassNames.TL_UPDATE_NEW_MESSAGE));
        assertEquals(ClassNames.TL_UPDATE_NEW_CHANNEL_MESSAGE, tlClasses.get(ClassNames.TL_UPDATE_NEW_CHANNEL_MESSAGE));
        assertEquals(ClassNames.TL_UPDATE_NEW_SCHEDULED_MESSAGE, tlClasses.get(ClassNames.TL_UPDATE_NEW_SCHEDULED_MESSAGE));
        assertEquals(ClassNames.TLRPC_UPDATES, tlClasses.get(ClassNames.TLRPC_UPDATES));
        // Schema 215-216 group self-message deletion TL constructors
        assertEquals(ClassNames.TL_CHANNELS_DELETE_MESSAGES, tlClasses.get(ClassNames.TL_CHANNELS_DELETE_MESSAGES));
        assertEquals(ClassNames.TL_MESSAGES_DELETE_MESSAGES, tlClasses.get(ClassNames.TL_MESSAGES_DELETE_MESSAGES));
        assertEquals(ClassNames.TL_CHANNELS_DELETE_PARTICIPANT_HISTORY,
                tlClasses.get(ClassNames.TL_CHANNELS_DELETE_PARTICIPANT_HISTORY));
        assertEquals(ClassNames.TL_CHAT_ADMIN_RIGHTS, tlClasses.get(ClassNames.TL_CHAT_ADMIN_RIGHTS));
        assertTrue("TLRPC$ChatFull#migrated_from_chat_id",
                MappingContext.hasFieldNamed(scanner, DexScanner.javaToDesc(ClassNames.TLRPC_CHAT_FULL), "migrated_from_chat_id"));
        assertTrue("TLRPC$TL_messages_search#min_date",
                MappingContext.hasFieldNamed(scanner, DexScanner.javaToDesc(ClassNames.TL_MESSAGES_SEARCH), "min_date"));
        assertTrue("TLRPC$TL_messages_search#max_date",
                MappingContext.hasFieldNamed(scanner, DexScanner.javaToDesc(ClassNames.TL_MESSAGES_SEARCH), "max_date"));
        // Schema 218 LocalPinnedChats & DispatchQueue mappings
        assertNotNull("TLRPC$Dialog#pinnedNum", fieldMap.get("TLRPC$Dialog#pinnedNum"));
        assertNotNull("TLRPC$TL_messages_getDialogs#folder_id",
                fieldMap.get("TLRPC$TL_messages_getDialogs#folder_id"));
        assertNotNull("TLRPC$TL_messages_getPinnedDialogs#folder_id",
                fieldMap.get("TLRPC$TL_messages_getPinnedDialogs#folder_id"));
        assertNotNull("TLRPC$TL_messages_reorderPinnedDialogs#folder_id",
                fieldMap.get("TLRPC$TL_messages_reorderPinnedDialogs#folder_id"));
        assertNotNull("TLRPC$TL_messages_reorderPinnedDialogs#order",
                fieldMap.get("TLRPC$TL_messages_reorderPinnedDialogs#order"));
        assertNotNull("DispatchQueue#postRunnable", methodMap.get("DispatchQueue#postRunnable"));
        assertTrue("No dynamic FQCN DispatchQueue keys",
                methodMap.keySet().stream().noneMatch(k -> k.startsWith("DispatchQueue:")));
        // Schema 219 Reading Checkpoint divider & album bottom-row mappings
        assertNotNull("ChatMessageCell#currentPosition", fieldMap.get("ChatMessageCell#currentPosition"));
        assertNotNull("GroupedMessagePosition#flags", fieldMap.get("GroupedMessagePosition#flags"));
        assertNotNull("RecyclerView#invalidateItemDecorations",
                methodMap.get("RecyclerView#invalidateItemDecorations"));
        // Schema 220 ProfileActivity dedicated TeleVip section refresh mapping
        assertNotNull("ProfileActivity#updateListAnimated",
                methodMap.get("ProfileActivity#updateListAnimated"));
    }

    @Test
    public void resolvesForkgramClassicDrawerAndProfileTargetsOnRealApk() throws Exception {
        String path = System.getenv("TELEVIP_FORKGRAM_CLASSIC_APK");
        Assume.assumeTrue("Set TELEVIP_FORKGRAM_CLASSIC_APK to run Forkgram Classic integration test",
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

        // Side drawer R8 resolution (issue #8)
        assertNotNull("DrawerLayoutAdapter", classMap.get(ClassNames.DRAWER_LAYOUT_ADAPTER));
        assertEquals("org.telegram.ui.Adapters.DrawerLayoutAdapter$Item",
                classMap.get("org.telegram.ui.Adapters.DrawerLayoutAdapter$Item"));
        assertNotNull("LaunchActivity$DrawerClickLambda",
                classMap.get("org.telegram.ui.LaunchActivity$DrawerClickLambda"));
        assertNotNull("LaunchActivity$DrawerClickLambda#onItemClick",
                methodMap.get("LaunchActivity$DrawerClickLambda#onItemClick"));
        assertNotNull("DrawerLayoutAdapter#resetItems", methodMap.get("DrawerLayoutAdapter#resetItems"));
        assertNotNull("DrawerLayoutAdapter#getId", methodMap.get("DrawerLayoutAdapter#getId"));
        assertNotNull("DrawerLayoutAdapter#items", fieldMap.get("DrawerLayoutAdapter#items"));
        assertNotNull("DrawerLayoutAdapter$Item#id", fieldMap.get("DrawerLayoutAdapter$Item#id"));
        assertNotNull("DrawerLayoutContainer#closeDrawer", methodMap.get("DrawerLayoutContainer#closeDrawer"));
        assertNotNull("LaunchActivity#drawerLayoutAdapter", fieldMap.get("LaunchActivity#drawerLayoutAdapter"));
        assertNotNull("LaunchActivity#drawerLayoutContainer", fieldMap.get("LaunchActivity#drawerLayoutContainer"));

        // Classic ProfileActivity Settings & CopyNameHook text views
        assertNotNull("ProfileActivity#nameTextView", fieldMap.get("ProfileActivity#nameTextView"));
        assertNotNull("ProfileActivity#onlineTextView", fieldMap.get("ProfileActivity#onlineTextView"));
        assertNotEquals(fieldMap.get("ProfileActivity#nameTextView"), fieldMap.get("ProfileActivity#onlineTextView"));
        assertNotNull("ProfileActivity#updateRowsIds", methodMap.get("ProfileActivity#updateRowsIds"));
        assertNotNull("ProfileActivity$ListAdapter", classMap.get(ClassNames.PROFILE_LIST_ADAPTER));
        assertNotNull("ProfileActivity$DiffCallback", classMap.get(ClassNames.PROFILE_DIFF_CALLBACK));

        // Schema 214 DownloadSpeed byte-budget mappings on Forkgram Classic
        assertNotNull("FileLoadOperation#updateDownloadByteBudget", methodMap.get("FileLoadOperation#updateDownloadByteBudget"));
        assertNotNull("FileLoadOperation#useDownloadByteBudget", fieldMap.get("FileLoadOperation#useDownloadByteBudget"));
        assertNotNull("FileLoadOperation#downloadConnectionsCount", fieldMap.get("FileLoadOperation#downloadConnectionsCount"));
        assertNotNull("FileLoadOperation#currentMaxDownloadRequests", fieldMap.get("FileLoadOperation#currentMaxDownloadRequests"));
        assertNotNull("FileLoadOperation#currentDownloadChunkSize", fieldMap.get("FileLoadOperation#currentDownloadChunkSize"));
        assertNotNull("FileLoadOperation#isStory", fieldMap.get("FileLoadOperation#isStory"));
        assertNotNull("FileLoadOperation#forceSmallChunk", fieldMap.get("FileLoadOperation#forceSmallChunk"));

        // Schema 218 LocalPinnedChats & DispatchQueue mappings on Forkgram Classic
        assertNotNull("TLRPC$Dialog#pinnedNum", fieldMap.get("TLRPC$Dialog#pinnedNum"));
        assertNotNull("TLRPC$TL_messages_getDialogs#folder_id",
                fieldMap.get("TLRPC$TL_messages_getDialogs#folder_id"));
        assertNotNull("TLRPC$TL_messages_getPinnedDialogs#folder_id",
                fieldMap.get("TLRPC$TL_messages_getPinnedDialogs#folder_id"));
        assertNotNull("TLRPC$TL_messages_reorderPinnedDialogs#folder_id",
                fieldMap.get("TLRPC$TL_messages_reorderPinnedDialogs#folder_id"));
        assertNotNull("TLRPC$TL_messages_reorderPinnedDialogs#order",
                fieldMap.get("TLRPC$TL_messages_reorderPinnedDialogs#order"));
        assertNotNull("DispatchQueue#postRunnable", methodMap.get("DispatchQueue#postRunnable"));
        // Schema 219 Reading Checkpoint divider & album bottom-row mappings on Forkgram Classic
        assertNotNull("ChatMessageCell#currentPosition", fieldMap.get("ChatMessageCell#currentPosition"));
        assertNotNull("GroupedMessagePosition#flags", fieldMap.get("GroupedMessagePosition#flags"));
        assertNotNull("RecyclerView#invalidateItemDecorations",
                methodMap.get("RecyclerView#invalidateItemDecorations"));
        // Schema 220 ProfileActivity dedicated TeleVip section refresh mapping on Forkgram Classic
        assertNotNull("ProfileActivity#updateListAnimated",
                methodMap.get("ProfileActivity#updateListAnimated"));
    }
}
