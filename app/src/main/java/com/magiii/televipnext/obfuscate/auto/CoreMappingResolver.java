package com.magiii.televipnext.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.List;

/**
 * Top-level orchestrator delegating AutoMapping resolution to focused domain resolvers.
 */
final class CoreMappingResolver {

    private CoreMappingResolver() {}

    static void resolveAll(MappingContext ctx, DexScanner scanner, ClassLoader classLoader) {
        // 1. BaseController, ApplicationLoader, LaunchActivity, BaseFragment, ActionBar
        CoreBaseFragmentMappingResolver.BaseTargets base =
                CoreBaseFragmentMappingResolver.resolveBaseAndFragment(ctx, scanner, classLoader);

        // 2. PhotoViewer, SecretMediaViewer, MessageObject, ChatActivity, PhotoViewerProvider
        CorePhotoAndChatMappingResolver.PhotoChatTargets pc =
                CorePhotoAndChatMappingResolver.resolvePhotoAndChat(ctx, scanner, base.baseFragmentDesc);

        // 3. BaseController subclasses & TGNet core
        CoreControllersMappingResolver.ControllerTargets ctrl =
                CoreControllersMappingResolver.resolveControllers(
                        ctx, scanner, base.baseControllerDesc, base.baseFragmentDesc, pc.msgObjDesc, pc.chatActDesc);

        // 4. LocaleController, Stories, Profile, Dialogs, MainTabs, SharedConfig, Browser, Theme
        CoreThemeAndLocaleMappingResolver.resolveLocaleController(ctx, scanner, pc.chatActDesc);
        StoriesMappingResolver.resolveStoryItemHolder(ctx, scanner);
        ProfileMappingResolver.resolveProfileActivity(ctx, scanner, ctrl.msgCtrlDesc);
        ProfileMappingResolver.resolveProfileIdDc(ctx, scanner);
        UiMappingResolver.resolveDialogsActivityProxy(ctx, scanner, base.baseFragmentDesc, base.actionBarDesc, pc.chatActDesc);
        CoreChatCellMappingResolver.resolveDialogCell(ctx, scanner, pc.msgObjDesc);
        UiMappingResolver.resolveMainTabs(ctx, scanner, ctrl.userConfigDesc);
        StoriesMappingResolver.resolveStoriesController(ctx, scanner);
        StoriesMappingResolver.resolveStoryPostingGuard(ctx, scanner);

        String sharedConfigDesc = CoreThemeAndLocaleMappingResolver.resolveSharedConfigAndBrowser(
                ctx, scanner, base.launchActDesc);
        String themeDesc = CoreThemeAndLocaleMappingResolver.resolveTheme(ctx, scanner);

        // 5. NotificationCenter, AndroidUtilities, ActionBarMenuOnItemClick, FileLoadOperation, FileUploadOperation, ChatMessageCell
        CoreThemeAndLocaleMappingResolver.resolveCoreUtilitiesAndFileLoadOp(ctx, scanner);
        CoreBaseFragmentMappingResolver.resolveActionBarMenuCallback(ctx, scanner, base.actionBarDesc);
        CoreMediaMappingResolver.resolveFileUploadOperation(ctx, scanner);
        CoreChatCellMappingResolver.resolveChatMessageCell(ctx, scanner, pc.chatActDesc, pc.msgObjDesc, themeDesc);

        // 6. SettingsActivity, SettingCell$Factory, UItem, DrawerLayoutAdapter
        UiMappingResolver.resolveSettingsClasses(ctx, scanner);
        UiMappingResolver.resolveDrawerClasses(ctx, scanner, base.launchActDesc);

        // 7. SQLite, obfuscated chat flags & sponsored messages
        TgnetMappingResolver.resolveSQLite(ctx, scanner);
        if (ctrl.tgnetObfuscated) {
            TgnetMappingResolver.resolveObfuscatedChatFlags(ctx, scanner);
        }
        TgnetMappingResolver.resolveSponsoredMessagesMethod(ctx, scanner, ctrl.msgCtrlDesc, ctrl.sponsoredReqDescHint);

        // 8. RecyclerView, HidePhone, Spoiler, AutoSplit, Privacy/UX extras & Client Native Settings
        UiMappingResolver.resolveRecyclerView(ctx, scanner);
        UiMappingResolver.resolveHidePhoneTargets(ctx, scanner);
        UiMappingResolver.resolveSpoilerTargets(ctx, scanner);
        UiMappingResolver.resolveAutoSplitTargets(ctx, scanner, ctrl.msgCtrlDesc);
        CorePrivacyAndStorageMappingResolver.resolvePrivacyAndUxExtras(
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
        ClientNativeSettingsResolver.resolveClientNativeSettings(ctx, scanner, base.baseFragmentDesc);
        LoginAndAuthMappingResolver.resolveLoginAndAuth(
                ctx, scanner, base.baseFragmentDesc, ctx.resolvedDescOrRaw(ClassNames.BUILD_VARS));
    }

    static String extractVideoInfoLayoutFromOnLayoutWrites(List<String> slWrites) {
        return CoreChatCellMappingResolver.extractVideoInfoLayoutFromOnLayoutWrites(slWrites);
    }
}
