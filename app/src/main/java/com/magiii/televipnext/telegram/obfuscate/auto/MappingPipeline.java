package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.core.BaseFragmentResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ControllersResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.MediaResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ChatActivityResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.CoreUtilitiesResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.LocaleResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.MessageObjectResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.PhotoViewerResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.PrivacyExtrasResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.SharedConfigResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.SystemHooksResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ThemeResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.TranslateResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetStorageResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.ChatCellResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiChatResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiCoreResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiDialogsResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiMainTabsResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.ClientNativeSettingsResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.HidePhoneResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.IMeAdsResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.PlusAdsResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.LocalPremiumResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.LoginAuthResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.ProfileResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.SharedMediaResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.StoriesResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.features.VoiceTranscribeResolver;

/**
 * Top-level orchestrator orchestrating AutoMapping resolution to focused domain resolvers.
 */
public final class MappingPipeline {

    private MappingPipeline() {}

    public static void resolveAll(MappingContext ctx, DexScanner scanner, ClassLoader classLoader) {
        // 1. BaseController, ApplicationLoader, LaunchActivity, BaseFragment, ActionBar, RecyclerView
        BaseFragmentResolver.BaseTargets base =
                BaseFragmentResolver.resolveBaseAndFragment(ctx, scanner, classLoader);
        UiCoreResolver.resolveRecyclerView(ctx, scanner);

        // 2. PhotoViewer, SecretMediaViewer, MessageObject, ChatActivity
        PhotoViewerResolver.PhotoViewerTargets pc =
                PhotoViewerResolver.resolvePhotoViewer(ctx, scanner, base.baseFragmentDesc);
        if (pc.msgObjDesc != null) {
            MessageObjectResolver.resolveMessageObject(ctx, scanner, pc.msgObjDesc);
        }
        if (pc.chatActDesc != null) {
            ChatActivityResolver.resolveChatActivity(ctx, scanner, pc.chatActDesc, pc.msgObjDesc, base.baseFragmentDesc);
        }

        // 3. BaseController subclasses & TGNet core
        ControllersResolver.ControllerTargets ctrl =
                ControllersResolver.resolveControllers(
                        ctx, scanner, base.baseControllerDesc, base.baseFragmentDesc, pc.msgObjDesc, pc.chatActDesc);

        // 3B. TGNet-dependent MessageObject & ChatActivity members
        if (pc.msgObjDesc != null) {
            MessageObjectResolver.resolveTgnetDependentMembers(ctx, scanner, pc.msgObjDesc);
        }
        if (pc.chatActDesc != null) {
            UiChatResolver.resolveChatForwardPanelTargets(ctx, scanner, pc.chatActDesc);
            ChatActivityResolver.resolveChatActivitySearchMethods(ctx, scanner, pc.chatActDesc);
            ChatActivityResolver.resolveChatActivityTopicMembers(ctx, scanner, pc.chatActDesc, pc.msgObjDesc);
        }

        // 4. LocaleController, Stories, Profile, Dialogs, MainTabs, SharedConfig, Browser, Theme
        LocaleResolver.resolveLocaleController(ctx, scanner, pc.chatActDesc);
        StoriesResolver.resolveStoryItemHolder(ctx, scanner);
        ProfileResolver.resolveProfileActivity(ctx, scanner, ctrl.msgCtrlDesc);
        ProfileResolver.resolveProfileIdDc(ctx, scanner);
        UiDialogsResolver.resolveDialogsActivityProxy(ctx, scanner, base.baseFragmentDesc, base.actionBarDesc, pc.chatActDesc);
        ProfileResolver.resolveMemberMenuTargets(ctx, scanner, base.baseFragmentDesc, ctrl.msgCtrlDesc);
        ChatCellResolver.resolveDialogCell(ctx, scanner, pc.msgObjDesc);
        ProfileResolver.resolveUserCell(ctx, scanner);
        UiMainTabsResolver.resolveMainTabs(ctx, scanner, ctrl.userConfigDesc);
        StoriesResolver.resolveStoriesController(ctx, scanner);
        StoriesResolver.resolveStoryPostingGuard(ctx, scanner);
        SharedMediaResolver.resolve(ctx, scanner);
        LocalPremiumResolver.resolveLocalPremiumAllowlist(ctx, scanner);

        String sharedConfigDesc = SharedConfigResolver.resolveSharedConfigAndBrowser(
                ctx, scanner, base.launchActDesc);
        SystemHooksResolver.resolveLoggingHooks(ctx, scanner);
        String themeDesc = ThemeResolver.resolveTheme(ctx, scanner);
        ThemeResolver.resolveThemeBind(ctx, scanner, themeDesc, base.baseFragmentDesc, base.launchActDesc);
        if (pc.chatActDesc != null) {
            ChatActivityResolver.resolveChatActivityThemeDelegate(ctx, scanner, pc.chatActDesc);
        }

        // 5. NotificationCenter, AndroidUtilities, ActionBarMenuOnItemClick, FileLoadOperation, FileUploadOperation, ChatMessageCell
        CoreUtilitiesResolver.resolveCoreUtilities(ctx, scanner, ctrl.deleteMessagesParamDescs);
        UiDialogsResolver.resolveDialogFiltersNotification(ctx, scanner);
        BaseFragmentResolver.resolveActionBarMenuCallback(ctx, scanner, base.actionBarDesc);
        MediaResolver.resolveFileUploadOperation(ctx, scanner);
        ChatCellResolver.resolveChatMessageCell(ctx, scanner, pc.chatActDesc, pc.msgObjDesc, themeDesc);
        VoiceTranscribeResolver.resolveTranscribeButton(ctx, scanner);

        // 6. SettingsActivity, SettingCell$Factory, UItem, DrawerLayoutAdapter
        UiCoreResolver.resolveSettingsClasses(ctx, scanner);
        UiCoreResolver.resolveDrawerClasses(ctx, scanner, base.launchActDesc);

        // 7. SQLite, obfuscated chat flags & sponsored messages
        TgnetStorageResolver.resolveSQLite(ctx, scanner);
        MediaResolver.resolveRecentGifTargets(ctx, scanner);
        TgnetStorageResolver.resolveSponsoredMessagesMethod(ctx, scanner, ctrl.msgCtrlDesc, ctrl.sponsoredReqDescHint);

        // 8. HidePhone, Spoiler, AutoSplit, Privacy/UX extras & Client Native Settings
        HidePhoneResolver.resolveHidePhoneTargets(ctx, scanner);
        UiChatResolver.resolveSpoilerTargets(ctx, scanner);
        UiChatResolver.resolveAutoSplitTargets(ctx, scanner, ctrl.msgCtrlDesc);
        PrivacyExtrasResolver.resolvePrivacyExtras(
                ctx,
                scanner,
                base.baseControllerDesc,
                base.baseFragmentDesc,
                sharedConfigDesc,
                ctx.resolvedDescOrRaw(ClassNames.NOTIFICATIONS_CONTROLLER),
                ctx.resolvedDescOrRaw(ClassNames.MEDIA_CONTROLLER),
                pc.msgObjDesc,
                ctx.resolvedDescOrRaw(ClassNames.PHOTO_VIEWER),
                ctx.resolvedDescOrRaw(ClassNames.CHAT_MESSAGE_CELL));
        TranslateResolver.resolveCaptionComposeTargets(
                ctx,
                scanner,
                base.baseFragmentDesc,
                ctrl.userConfigDesc,
                ctx.resolvedDescOrRaw(ClassNames.PHOTO_VIEWER));
        TranslateResolver.resolveBotGreetingAndInstantViewTargets(ctx, scanner);
        TranslateResolver.resolveVideoCaptionsTargets(ctx, scanner);
        ClientNativeSettingsResolver.resolveClientNativeSettings(ctx, scanner, base.baseFragmentDesc);
        LoginAuthResolver.resolveLoginAndAuth(
                ctx, scanner, base.baseFragmentDesc, ctx.resolvedDescOrRaw(ClassNames.BUILD_VARS));
        IMeAdsResolver.resolveIMeAds(ctx, scanner);
        PlusAdsResolver.resolvePlusAds(ctx, scanner, ctrl.userConfigDesc, ctrl.msgCtrlDesc);
    }
}
