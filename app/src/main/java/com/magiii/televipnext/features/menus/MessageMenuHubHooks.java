package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.features.ai.hooks.AiVoiceSttHooks;
import com.magiii.televipnext.features.ai.media.AiMediaResolver;
import com.magiii.televipnext.features.chats.ChatSenderSearchHelper;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.filters.MessageSnapshotExtractor;
import com.magiii.televipnext.features.ghost.GhostPolicy;
import com.magiii.televipnext.features.ghost.OutgoingReadTimeHook;
import com.magiii.televipnext.features.media.KeepDisappearingMedia;
import com.magiii.televipnext.features.media.PlaybackHooks;
import com.magiii.televipnext.features.media.SecretMediaMarkViewed;
import com.magiii.televipnext.features.media.SecretMediaSave;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.menu.MessageMenuHooks;
import com.magiii.televipnext.features.messages.tts.MessageTtsController;
import com.magiii.televipnext.features.messages.edits.EditHistory;
import com.magiii.televipnext.features.messages.edits.LocalMessageEditHooks;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Unified orchestrator for {@code ChatActivity#fillMessageMenu} and {@code processSelectedOption}.
 * Replaces 9 separate message-menu hook registrations with one registry, native option pruning,
 * one "TeleVip Next" hub entry ({@link #OPTION_MESSAGE_MENU_HUB}), optional pinned/contextual
 * direct entries, and {@link MessageActionsHubSheet}.
 */
public final class MessageMenuHubHooks {

    public static final int OPTION_MESSAGE_MENU_HUB = 8353900;
    private static final int DANGER_LABEL_COLOR = 0xFFE53935;

    public static final class CapturedMessageNative {
        public final String unifiedId;
        public final int optionId;
        public final CharSequence rawLabel;
        public final String label;
        public final int iconRes;
        public final String iconName;

        public CapturedMessageNative(
                String unifiedId,
                int optionId,
                CharSequence rawLabel,
                String label,
                int iconRes,
                String iconName) {
            this.unifiedId = unifiedId;
            this.optionId = optionId;
            this.rawLabel = rawLabel != null ? rawLabel : "";
            this.label = label != null ? label : "";
            this.iconRes = iconRes;
            this.iconName = iconName != null ? iconName : "";
        }
    }

    private static final class CapturedNativeSnapshot {
        final WeakReference<Object> msgObjRef;
        final List<CapturedMessageNative> liveNativeOptions;

        CapturedNativeSnapshot(Object msgObj, List<CapturedMessageNative> liveNativeOptions) {
            this.msgObjRef = new WeakReference<>(msgObj);
            this.liveNativeOptions = Collections.unmodifiableList(new ArrayList<>(liveNativeOptions));
        }
    }

    public static final class MessageMenuContext {
        public final Object chatFrag;
        public final Object rawMsgObj;
        public final int account;
        public final long dialogId;
        public final int msgId;
        public final String text;
        public final boolean hasMedia;
        public final boolean hasAudioOrVideo;
        public final boolean isOutgoing;
        public final long senderUserId;
        public final String readTimeLabel;
        public final List<CapturedMessageNative> liveNativeOptions;

        public MessageMenuContext(
                Object chatFrag,
                Object rawMsgObj,
                int account,
                long dialogId,
                int msgId,
                String text,
                boolean hasMedia,
                boolean hasAudioOrVideo,
                boolean isOutgoing,
                long senderUserId,
                String readTimeLabel,
                List<CapturedMessageNative> liveNativeOptions) {
            this.chatFrag = chatFrag;
            this.rawMsgObj = rawMsgObj;
            this.account = account;
            this.dialogId = dialogId;
            this.msgId = msgId;
            this.text = text != null ? text : "";
            this.hasMedia = hasMedia;
            this.hasAudioOrVideo = hasAudioOrVideo;
            this.isOutgoing = isOutgoing;
            this.senderUserId = senderUserId;
            this.readTimeLabel = readTimeLabel;
            this.liveNativeOptions = liveNativeOptions != null
                    ? Collections.unmodifiableList(new ArrayList<>(liveNativeOptions))
                    : Collections.emptyList();
        }
    }

    public static final class MessageMenuAction {
        public final String id;
        public final int optionId;
        public final String titleKey;
        public final String[] iconNames;
        public final int vectorIcon;
        public final int accentColor;
        public final boolean danger;
        public final Predicate<MessageMenuContext> isAvailable;
        public final String settingKey;
        public final Predicate<MessageMenuContext> canPromptSettings;
        private final Function<MessageMenuContext, String> labelResolver;
        public final Consumer<MessageMenuContext> executor;

        MessageMenuAction(
                String id,
                int optionId,
                String titleKey,
                String[] iconNames,
                int vectorIcon,
                int accentColor,
                boolean danger,
                Predicate<MessageMenuContext> isAvailable,
                String settingKey,
                Predicate<MessageMenuContext> canPromptSettings,
                Function<MessageMenuContext, String> labelResolver,
                Consumer<MessageMenuContext> executor) {
            this.id = id;
            this.optionId = optionId;
            this.titleKey = titleKey;
            this.iconNames = iconNames;
            this.vectorIcon = vectorIcon;
            this.accentColor = accentColor;
            this.danger = danger;
            this.isAvailable = isAvailable;
            this.settingKey = settingKey;
            this.canPromptSettings = canPromptSettings;
            this.labelResolver = labelResolver;
            this.executor = executor;
        }

        public String resolveDisabledSettingKey() {
            if (settingKey == null) return null;
            switch (id) {
                case MenuHubConfig.MSG_AI_ACTIONS:
                case MenuHubConfig.MSG_AI_CALIBRATE:
                case MenuHubConfig.MSG_VOICE_STT:
                    return AiConfig.isConfigured() ? null : settingKey;
                case MenuHubConfig.MSG_FILTER_MESSAGE:
                    return MessageFilterHooks.isFeatureEnabled() ? null : settingKey;
                case MenuHubConfig.MSG_SEND_READ_HERE:
                    return GhostPolicy.isAnyGhostConfigured() ? null : settingKey;
                case MenuHubConfig.MSG_OUTGOING_READ_TIME:
                    return OutgoingReadTimeHook.isEnabled() ? null : settingKey;
                case MenuHubConfig.MSG_EDITS_HISTORY:
                    return (ConfigManager.editHistory != null && ConfigManager.editHistory.isEnable())
                            ? null : settingKey;
                case MenuHubConfig.MSG_LOCAL_EDIT:
                    return LocalMessageEditHooks.isEnabled() ? null : settingKey;
                case MenuHubConfig.MSG_DELETED_INFO:
                case MenuHubConfig.MSG_LOCAL_DELETE:
                    return ShowDeletedMessages.isAnyScopeEnabled() ? null : settingKey;
                case MenuHubConfig.MSG_MARK_SECRET_VIEWED:
                    return KeepDisappearingMedia.isEnabled() ? null : settingKey;
                default:
                    return null;
            }
        }

        public String resolveLabel(MessageMenuContext ctx) {
            if (labelResolver != null) {
                String v = labelResolver.apply(ctx);
                if (v != null && !v.isEmpty()) return v;
            }
            return Translator.get(titleKey);
        }
    }

    private static final List<MessageMenuAction> ACTIONS;
    private static final Map<String, MessageMenuAction> ACTION_BY_ID;
    private static final Map<Integer, MessageMenuAction> ACTION_BY_OPTION_ID;

    static {
        List<MessageMenuAction> list = new ArrayList<>();

        // 1. Save & Forward (Pack items)
        list.add(packAction(
                MenuHubConfig.MSG_SAVE_TO_SAVED, MessageMenuHooks.OPTION_SAVE_TO_SAVED,
                Keys.MsgMenuSaveToSaved,
                new String[]{"msg_saved", "msg_fave", "msg_forward"},
                UiVectorIcons.ICON_MESSAGES, 0xFF3B82F6, null));

        list.add(packAction(
                MenuHubConfig.MSG_FORWARD_NO_QUOTE, MessageMenuHooks.OPTION_FORWARD_NO_QUOTE,
                Keys.MsgMenuForwardNoQuote,
                new String[]{"msg_forward", "msg_share"},
                UiVectorIcons.ICON_MESSAGES, 0xFF3B82F6, null));

        list.add(packAction(
                MenuHubConfig.MSG_FORWARD_PLAIN_TEXT, MessageMenuHooks.OPTION_FORWARD_PLAIN_TEXT,
                Keys.MsgMenuForwardPlainText,
                new String[]{"msg_share", "msg_forward", "msg_copy"},
                UiVectorIcons.ICON_MESSAGES, 0xFF0EA5E9, null));

        list.add(packAction(
                MenuHubConfig.MSG_REPEAT, MessageMenuHooks.OPTION_REPEAT_MESSAGE,
                Keys.MsgMenuRepeat,
                new String[]{"msg_retry", "msg_forward"},
                UiVectorIcons.ICON_MESSAGES, 0xFF10B981, null));

        list.add(packAction(
                MenuHubConfig.MSG_COPY_PART, MessageMenuHooks.OPTION_COPY_PART,
                Keys.MsgMenuCopyPart,
                new String[]{"msg_copy", "msg_select"},
                UiVectorIcons.ICON_MESSAGES, 0xFF6366F1, null));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_SPEAK_TEXT, MessageMenuHooks.OPTION_SPEAK_TEXT,
                Keys.MsgMenuSpeak,
                new String[]{"msg_voice_speaker", "msg_voice_unmuted", "msg_unmute"},
                UiVectorIcons.ICON_MEDIA, 0xFF0EA5E9, false,
                ctx -> MessageTtsController.hasSpeakableText(ctx.text),
                null, null,
                ctx -> Translator.get(
                        MessageTtsController.isSpeakingMessage(ctx.account, ctx.dialogId, ctx.msgId)
                                ? Keys.MsgMenuStopSpeaking : Keys.MsgMenuSpeak),
                ctx -> MessageTtsController.toggleSpeakMessage(
                        Utils.getCurrentActivity(), ctx.account, ctx.dialogId, ctx.msgId, ctx.rawMsgObj, ctx.text)));

        list.add(packAction(
                MenuHubConfig.MSG_REPLY_IN_PRIVATE, MessageMenuHooks.OPTION_REPLY_IN_PRIVATE,
                Keys.MsgMenuReplyInPrivate,
                new String[]{"msg_reply", "msg_message"},
                UiVectorIcons.ICON_MESSAGES, 0xFF785CF6, null));

        list.add(packAction(
                MenuHubConfig.MSG_BOOKMARK, MessageMenuHooks.OPTION_BOOKMARK_MESSAGE,
                Keys.MsgMenuBookmark,
                new String[]{"msg_fave", "msg_saved", "msg_pin"},
                UiVectorIcons.ICON_MESSAGES, 0xFFEC4899,
                ctx -> Translator.get(
                        MessageBookmarksStore.isBookmarked(ctx.account, ctx.dialogId, ctx.msgId)
                                ? Keys.MsgMenuRemoveBookmark : Keys.MsgMenuBookmark)));

        list.add(packAction(
                MenuHubConfig.MSG_READING_CHECKPOINT, MessageMenuHooks.OPTION_READING_CHECKPOINT,
                Keys.MsgMenuReadingCheckpoint,
                new String[]{"msg_saved", "msg_fave", "msg_pin"},
                UiVectorIcons.ICON_MESSAGES, 0xFF0EA5E9,
                ctx -> {
                    long topicId = ctx.chatFrag != null ? new ChatActivity(ctx.chatFrag).getTopicId() : 0L;
                    long groupedId = MessageMenuHooks.resolveGroupedId(ctx.rawMsgObj);
                    return Translator.get(
                            MessageBookmarksStore.isReadingCheckpoint(
                                    ctx.account, ctx.dialogId, topicId, ctx.msgId, groupedId)
                                    ? Keys.MsgMenuRemoveReadingCheckpoint : Keys.MsgMenuReadingCheckpoint);
                }));

        list.add(packAction(
                MenuHubConfig.MSG_SAVE_COVER_ART, MessageMenuHooks.OPTION_SAVE_COVER_ART,
                Keys.MsgMenuSaveCoverArt,
                new String[]{"msg_gallery", "msg_download"},
                UiVectorIcons.ICON_MEDIA, 0xFFF59E0B, null));

        // 2. AI & Filtering
        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_AI_ACTIONS, AiMessageMenuHooks.OPTION_AI_ACTIONS,
                Keys.AiMessageMenuTitle,
                new String[]{"msg_stars", "msg_summary", "msg_translate"},
                UiVectorIcons.ICON_SPARKLES, 0xFFA855F7, false,
                ctx -> AiMessageMenuHooks.isAiMessageAvailable(ctx.rawMsgObj, ctx.account, ctx.dialogId),
                Keys.AiSettings,
                ctx -> ctx.rawMsgObj != null && !AiConfig.isConfigured()
                        && !PrivacyContext.isExternalAiBlocked(ctx.account, ctx.dialogId)
                        && (!TextUtils.isEmpty(ctx.text) || AiMediaResolver.hasInspectableImageMetadata(ctx.rawMsgObj)),
                null,
                ctx -> AiMessageMenuHooks.openAiActionsForMessage(
                        ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_AI_CALIBRATE, AiMessageMenuHooks.OPTION_AI_CALIBRATE,
                Keys.AiCalibrateTitle,
                new String[]{"msg_translate", "msg_stars", "msg_edit"},
                UiVectorIcons.ICON_LANGUAGE, 0xFF0EA5E9, false,
                ctx -> AiMessageMenuHooks.isAiCalibrateAvailable(ctx.rawMsgObj, ctx.account, ctx.dialogId),
                Keys.AiSettings, null,
                null,
                ctx -> AiMessageMenuHooks.openAiCalibrateForMessage(
                        ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_VOICE_STT, AiVoiceSttHooks.OPTION_VOICE_STT,
                Keys.AiVoiceTranscribeMenu,
                new String[]{"msg_transcribe", "msg_voice_unmuted", "msg_info"},
                UiVectorIcons.ICON_SPARKLES, 0xFF8B6BFF, false,
                ctx -> AiVoiceSttHooks.isVoiceMessageAvailable(ctx.rawMsgObj, ctx.account, ctx.dialogId),
                Keys.AiSettings,
                ctx -> ctx.rawMsgObj != null && !AiConfig.isConfigured()
                        && !PrivacyContext.isExternalAiBlocked(ctx.account, ctx.dialogId)
                        && MessageObject.isVoiceOrRoundVideo(ctx.rawMsgObj),
                null,
                ctx -> AiVoiceSttHooks.openVoiceSttForMessage(
                        ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_FILTER_MESSAGE, MessageFilterHooks.OPTION_FILTER_MESSAGE,
                Keys.FilterMessageAction,
                new String[]{"msg_block", "msg_search", "msg_info"},
                UiVectorIcons.ICON_MESSAGES, 0xFF14B8A6, false,
                ctx -> MessageFilterHooks.isFilterMessageAvailable(ctx.rawMsgObj),
                Keys.MessageFilters,
                ctx -> ctx.rawMsgObj != null && !MessageFilterHooks.isFeatureEnabled()
                        && MessageSnapshotExtractor.fromMessageObject(ctx.rawMsgObj, null) != null,
                null,
                ctx -> MessageFilterHooks.openFilterForMessage(ctx.rawMsgObj)));

        // 3. Inspect & Manage
        list.add(packAction(
                MenuHubConfig.MSG_DETAILS, MessageMenuHooks.OPTION_MESSAGE_DETAILS,
                Keys.MsgMenuDetails,
                new String[]{"msg_info", "msg_help"},
                UiVectorIcons.ICON_CODE, 0xFF14B8A6, null));

        list.add(packAction(
                MenuHubConfig.MSG_SEND_READ_HERE, MessageMenuHooks.OPTION_SEND_READ_HERE,
                Keys.MsgMenuSendReadHere,
                new String[]{"msg_markread", "msg_seen"},
                UiVectorIcons.ICON_GHOST, 0xFF10B981, Keys.HideSeen, null));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_OUTGOING_READ_TIME, OutgoingReadTimeHook.OPTION_OUTGOING_READ_TIME,
                Keys.ShowOutgoingReadTime,
                new String[]{"msg_seen", "msg_markread", "msg_info"},
                UiVectorIcons.ICON_GHOST, 0xFF10B981, false,
                ctx -> ctx.readTimeLabel != null && !ctx.readTimeLabel.isEmpty(),
                Keys.ShowOutgoingReadTime,
                ctx -> {
                    if (!ctx.isOutgoing || ctx.dialogId == 0L || ctx.msgId <= 0 || OutgoingReadTimeHook.isEnabled()) {
                        return false;
                    }
                    long selfId = 0L;
                    try {
                        selfId = UserConfig.getInstance(ctx.account).getClientUserId();
                    } catch (Throwable ignored) {}
                    return selfId == 0L || ctx.dialogId != selfId;
                },
                ctx -> ctx.readTimeLabel,
                ctx -> OutgoingReadTimeHook.openReadTimeDetails(ctx.rawMsgObj, ctx.account, ctx.dialogId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_EDITS_HISTORY, EditHistory.OPTION_EDIT_HISTORY,
                Keys.EditsHistory,
                new String[]{"msg_edit", "msg_log", "msg_info"},
                UiVectorIcons.ICON_VAULT, 0xFFD99B00, false,
                ctx -> EditHistory.hasEditHistoryForMessage(ctx.rawMsgObj, ctx.account),
                Keys.EditHistory,
                ctx -> (ConfigManager.editHistory == null || !ConfigManager.editHistory.isEnable())
                        && ctx.rawMsgObj != null && ctx.msgId > 0
                        && !ShowDeletedMessages.isDeletedMessage(ctx.rawMsgObj),
                null,
                ctx -> EditHistory.openEditHistoryForMessage(ctx.rawMsgObj, ctx.account)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_LOCAL_EDIT, LocalMessageEditHooks.OPTION_LOCAL_EDIT,
                Keys.LocalEditAction,
                new String[]{"msg_edit", "msg_info"},
                UiVectorIcons.ICON_MESSAGES, 0xFFF59E0B, false,
                ctx -> LocalMessageEditHooks.isAvailableForMessage(ctx.rawMsgObj, ctx.account, ctx.dialogId, ctx.msgId),
                Keys.LocalMessageEdit,
                ctx -> !LocalMessageEditHooks.isEnabled()
                        && ctx.rawMsgObj != null && ctx.dialogId != 0L && ctx.msgId > 0
                        && !ShowDeletedMessages.isDeletedMessage(ctx.rawMsgObj)
                        && !TextUtils.isEmpty(ctx.text),
                null,
                ctx -> LocalMessageEditHooks.openLocalEditDialog(ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_DELETED_INFO, ShowDeletedMessages.OPTION_DELETED_INFO,
                Keys.DeletedMessageInfo,
                new String[]{"msg_info", "msg_log", "msg_help"},
                UiVectorIcons.ICON_VAULT, 0xFFEF4444, false,
                ctx -> ShowDeletedMessages.isDeletedMessage(ctx.rawMsgObj),
                Keys.DeletedMessages, null,
                null,
                ctx -> ShowDeletedMessages.openDeletedInfoForMessage(ctx.rawMsgObj, ctx.account)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_LOCAL_DELETE, ShowDeletedMessages.OPTION_LOCAL_DELETE,
                Keys.DeleteLocally,
                new String[]{"msg_delete", "msg_clear"},
                UiVectorIcons.ICON_VAULT, DANGER_LABEL_COLOR, true,
                ctx -> ShowDeletedMessages.isDeletedMessage(ctx.rawMsgObj),
                Keys.DeletedMessages, null,
                null,
                ctx -> ShowDeletedMessages.deleteMessageLocally(ctx.rawMsgObj, ctx.account)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_MARK_SECRET_VIEWED, SecretMediaMarkViewed.OPTION_MARK_SECRET_VIEWED,
                Keys.MarkAsViewed,
                new String[]{"msg_seen", "msg_markread", "msg_info"},
                UiVectorIcons.ICON_MEDIA, 0xFF8B6BFF, false,
                ctx -> SecretMediaMarkViewed.isEligibleForMessage(ctx.rawMsgObj, ctx.account),
                Keys.KeepDisappearingMedia,
                ctx -> {
                    if (ctx.rawMsgObj == null || KeepDisappearingMedia.isEnabled()) return false;
                    com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC.Message owner =
                            new MessageObject(ctx.rawMsgObj).getMessageOwner();
                    return owner != null && owner.get_Message() != null
                            && SecretMediaSave.hasSecretTtl(owner.get_Message());
                },
                null,
                ctx -> SecretMediaMarkViewed.executeMarkAsViewed(ctx.rawMsgObj, ctx.account)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_VIEW_LYRICS, PlaybackHooks.OPTION_VIEW_LYRICS,
                Keys.PlaybackViewLyrics,
                new String[]{"msg_media", "msg_info"},
                UiVectorIcons.ICON_MEDIA, 0xFFFF4D7E, false,
                ctx -> PlaybackHooks.isLyricsAvailable(ctx.rawMsgObj),
                null, null,
                null,
                ctx -> PlaybackHooks.openLyricsForMessage(ctx.rawMsgObj)));

        list.add(packAction(
                MenuHubConfig.MSG_DELETE_FROM_CACHE, MessageMenuHooks.OPTION_DELETE_FROM_CACHE,
                Keys.MsgMenuDeleteFromCache,
                new String[]{"msg_clear", "msg_delete"},
                UiVectorIcons.ICON_MEDIA, 0xFFF59E0B, null));

        list.add(packAction(
                MenuHubConfig.MSG_HIDE_FOR_ME, MessageMenuHooks.OPTION_HIDE_FOR_ME,
                Keys.MsgMenuHideForMe,
                new String[]{"msg_stories_stealth", "msg_block", "msg_delete"},
                UiVectorIcons.ICON_VAULT, 0xFF6366F1, null));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_SEARCH_SENDER, ChatSenderSearchHelper.OPTION_SEARCH_SENDER_MESSAGES,
                Keys.SearchSenderMessages,
                new String[]{"msg_search", "msg_contacts"},
                UiVectorIcons.ICON_MESSAGES, 0xFF0EA5E9, false,
                ctx -> ctx.dialogId < 0L && ctx.senderUserId != 0L,
                null, null,
                null,
                ctx -> ChatSenderSearchHelper.triggerSearchBySender(ctx.chatFrag, ctx.account, ctx.senderUserId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_SENDER_MEDIA, ChatSenderSearchHelper.OPTION_SEARCH_SENDER_MEDIA,
                Keys.SearchSenderMedia,
                new String[]{"msg_photos", "msg_gallery", "msg_media"},
                UiVectorIcons.ICON_MEDIA, 0xFF06B6D4, false,
                ctx -> ctx.dialogId < 0L && ctx.senderUserId != 0L,
                null, null,
                null,
                ctx -> ChatSenderSearchHelper.showSenderMediaSheet(
                        ctx.chatFrag, ctx.account, ctx.dialogId, ctx.senderUserId, null)));

        ACTIONS = Collections.unmodifiableList(list);
        Map<String, MessageMenuAction> byId = new LinkedHashMap<>();
        Map<Integer, MessageMenuAction> byOpt = new LinkedHashMap<>();
        for (MessageMenuAction a : list) {
            byId.put(a.id, a);
            byOpt.put(a.optionId, a);
        }
        ACTION_BY_ID = Collections.unmodifiableMap(byId);
        ACTION_BY_OPTION_ID = Collections.unmodifiableMap(byOpt);
    }

    private static MessageMenuAction packAction(
            String id,
            int optionId,
            String titleKey,
            String[] iconNames,
            int vectorIcon,
            int accentColor,
            Function<MessageMenuContext, String> labelResolver) {
        return packAction(id, optionId, titleKey, iconNames, vectorIcon, accentColor, null, labelResolver);
    }

    private static MessageMenuAction packAction(
            String id,
            int optionId,
            String titleKey,
            String[] iconNames,
            int vectorIcon,
            int accentColor,
            String settingKey,
            Function<MessageMenuContext, String> labelResolver) {
        return new MessageMenuAction(
                id, optionId, titleKey, iconNames, vectorIcon, accentColor, false,
                ctx -> MessageMenuHooks.isPackActionAvailable(
                        id, ctx.account, ctx.dialogId, ctx.msgId,
                        !TextUtils.isEmpty(ctx.text), ctx.hasMedia, ctx.hasAudioOrVideo,
                        ctx.isOutgoing, ctx.senderUserId),
                settingKey, null,
                labelResolver,
                ctx -> MessageMenuHooks.executePackOption(
                        optionId, ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId));
    }

    private static volatile boolean initialized = false;
    private static volatile WeakReference<Object> lastMsgObjRef;
    private static volatile CapturedNativeSnapshot lastNativeSnapshot;
    private static volatile long lastDialogId;
    private static volatile int lastAccount = -1;

    private MessageMenuHubHooks() {}

    public static List<MessageMenuAction> getRegisteredActions() {
        return ACTIONS;
    }

    private static final class PendingMessageMenu {
        final WeakReference<Object> chatFragRef;
        final WeakReference<Object> rawMsgObjRef;
        final int account;
        final long dialogId;
        final ArrayList<CharSequence> items;
        final ArrayList<Integer> options;
        final ArrayList<Integer> icons;
        final List<CapturedMessageNative> liveNativeOptions;
        final List<String> liveNativeIds;
        final Map<String, CapturedMessageNative> liveNativeById;
        final List<Integer> emittedOptionsSnapshot;
        final long createdUptimeMs;

        PendingMessageMenu(
                Object chatFrag,
                Object rawMsgObj,
                int account,
                long dialogId,
                ArrayList<CharSequence> items,
                ArrayList<Integer> options,
                ArrayList<Integer> icons,
                List<CapturedMessageNative> liveNativeOptions,
                List<String> liveNativeIds,
                Map<String, CapturedMessageNative> liveNativeById,
                List<Integer> emittedOptionsSnapshot,
                long createdUptimeMs) {
            this.chatFragRef = new WeakReference<>(chatFrag);
            this.rawMsgObjRef = new WeakReference<>(rawMsgObj);
            this.account = account;
            this.dialogId = dialogId;
            this.items = items;
            this.options = options;
            this.icons = icons;
            this.liveNativeOptions = liveNativeOptions;
            this.liveNativeIds = liveNativeIds;
            this.liveNativeById = liveNativeById;
            this.emittedOptionsSnapshot = emittedOptionsSnapshot;
            this.createdUptimeMs = createdUptimeMs;
        }
    }

    private static final ThreadLocal<PendingMessageMenu> PENDING_MENU = new ThreadLocal<>();
    private static volatile boolean popupLayoutReconcileHooked = false;

    public static List<Integer> extractPostFillNativeOptionIndices(
            List<Integer> currentOptions, List<Integer> emittedSnapshot, Set<Integer> teleVipOptionIds) {
        if (currentOptions == null || currentOptions.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Integer> emitted = emittedSnapshot != null ? new HashSet<>(emittedSnapshot) : Collections.emptySet();
        List<Integer> extraIndices = new ArrayList<>();
        for (int i = 0, n = currentOptions.size(); i < n; i++) {
            Integer optObj = currentOptions.get(i);
            if (optObj == null) continue;
            if (emitted.contains(optObj)) continue;
            if (teleVipOptionIds != null && teleVipOptionIds.contains(optObj)) continue;
            extraIndices.add(i);
        }
        return extraIndices;
    }

    private static void ensurePopupLayoutReconcileHook() {
        if (popupLayoutReconcileHooked) return;
        Class<?> popupLayoutCls = PopupMenuStyler.resolvePopupLayoutClass();
        if (popupLayoutCls == null) return;
        popupLayoutReconcileHooked = true;
        try {
            BaseMethodHook reconcileHook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    reconcilePendingMessageMenu();
                }
            };
            for (Constructor<?> ctor : popupLayoutCls.getDeclaredConstructors()) {
                HMethod.hookConstructor(ctor, reconcileHook);
            }
        } catch (Throwable t) {
            popupLayoutReconcileHooked = false;
            Logger.e(t);
        }
    }

    private static void reconcilePendingMessageMenu() {
        PendingMessageMenu pending = PENDING_MENU.get();
        if (pending == null) return;
        PENDING_MENU.remove();
        try {
            if (SystemClock.uptimeMillis() - pending.createdUptimeMs > 1500L) return;
            Object chatFrag = pending.chatFragRef.get();
            Object rawMsgObj = pending.rawMsgObjRef.get();
            if (chatFrag == null || rawMsgObj == null) return;
            if (pending.items.size() != pending.options.size()) return;

            Set<Integer> teleVipIds = new HashSet<>(ACTION_BY_OPTION_ID.keySet());
            teleVipIds.add(OPTION_MESSAGE_MENU_HUB);
            List<Integer> extraIndices = extractPostFillNativeOptionIndices(
                    pending.options, pending.emittedOptionsSnapshot, teleVipIds);
            if (extraIndices.isEmpty()) return;

            Activity appCtx = Utils.getCurrentActivity();
            Map<String, MenuHubConfig.KnownNativeMeta> observed = new LinkedHashMap<>();
            boolean addedAny = false;
            for (int idx : extraIndices) {
                if (idx < 0 || idx >= pending.items.size() || idx >= pending.options.size()) continue;
                Integer optIdObj = pending.options.get(idx);
                if (optIdObj == null) continue;
                int optId = optIdObj;
                String unifiedId = MenuHubConfig.nativeMsgId(optId);
                if (pending.liveNativeById.containsKey(unifiedId)) continue;
                CharSequence rawLabel = pending.items.get(idx);
                String label = rawLabel != null ? String.valueOf(rawLabel).trim() : "";
                int iconRes = (pending.icons != null && idx < pending.icons.size() && pending.icons.get(idx) != null)
                        ? pending.icons.get(idx) : 0;
                String iconName = PopupMenuStyler.resolveResourceEntryName(appCtx, iconRes);
                CapturedMessageNative nat = new CapturedMessageNative(
                        unifiedId, optId, rawLabel, label, iconRes, iconName);
                pending.liveNativeOptions.add(nat);
                pending.liveNativeIds.add(unifiedId);
                pending.liveNativeById.put(unifiedId, nat);
                observed.put(unifiedId, new MenuHubConfig.KnownNativeMeta(label, iconName));
                addedAny = true;
            }
            if (!addedAny) return;

            MenuHubConfig.State hubCfg = MenuHubConfig.load();
            if (MenuHubConfig.recordKnownNative(hubCfg, MenuHubConfig.Scope.MESSAGE, observed)) {
                MenuHubConfig.save(hubCfg);
            }
            lastNativeSnapshot = new CapturedNativeSnapshot(rawMsgObj, pending.liveNativeOptions);
            MessageMenuContext ctx = buildContext(
                    chatFrag, rawMsgObj, pending.account, pending.dialogId, pending.liveNativeOptions);
            applyRoutingToMenuLists(
                    hubCfg, ctx, pending.items, pending.options, pending.icons,
                    pending.liveNativeIds, pending.liveNativeById);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void applyRoutingToMenuLists(
            MenuHubConfig.State hubCfg,
            MessageMenuContext ctx,
            ArrayList<CharSequence> items,
            ArrayList<Integer> options,
            ArrayList<Integer> icons,
            List<String> liveNativeIds,
            Map<String, CapturedMessageNative> liveNativeById) {
        List<String> liveIds = new ArrayList<>(liveNativeIds);
        for (MessageMenuAction action : ACTIONS) {
            try {
                if (action.isAvailable.test(ctx)) {
                    liveIds.add(action.id);
                }
            } catch (Throwable ignored) {}
        }

        MenuHubConfig.RoutingResult routing = MenuHubConfig.resolveRouting(
                hubCfg, MenuHubConfig.Scope.MESSAGE, liveIds, liveNativeIds);
        boolean interleaved = MenuHubConfig.hasInterleavedDirectOrder(routing.directIds);

        items.clear();
        options.clear();
        if (icons != null) {
            icons.clear();
        }

        boolean dividerAttached = false;
        for (String directId : routing.directIds) {
            if (MenuHubConfig.isNativeId(directId)) {
                CapturedMessageNative nat = liveNativeById.get(directId);
                if (nat == null) continue;
                items.add(nat.rawLabel);
                options.add(nat.optionId);
                if (icons != null) {
                    icons.add(nat.iconRes);
                }
            } else {
                MessageMenuAction action = ACTION_BY_ID.get(directId);
                if (action == null) continue;
                boolean attachDivider = !interleaved && !items.isEmpty() && !dividerAttached;
                appendMenuOption(items, options, icons, action, ctx, attachDivider);
                if (attachDivider) {
                    dividerAttached = true;
                }
            }
        }

        if (!routing.isEmpty()) {
            SpannableString hubLabel = new SpannableString(PopupMenuStyler.HUB_BRAND_TITLE);
            hubLabel.setSpan(
                    new PopupMenuStyler.HubItemMarker(null),
                    0, hubLabel.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (!items.isEmpty() && !dividerAttached) {
                hubLabel.setSpan(
                        new PopupMenuStyler.DividerBeforeMarker(),
                        0, hubLabel.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            items.add(hubLabel);
            options.add(OPTION_MESSAGE_MENU_HUB);
            if (icons != null && icons.size() == items.size() - 1) {
                int hubIcon = TelegramDrawableResolver.resolveDrawableId(
                        "msg_list", "msg_settings", "msg_info");
                if (hubIcon == 0) hubIcon = fallbackIconFromList(icons);
                icons.add(hubIcon);
            }
        }
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            PopupMenuStyler.ensureMessagePopupLayoutHook();
            ensurePopupLayoutReconcileHook();
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) {
                initialized = false;
                return;
            }

            // 1. Single unified ChatActivity#fillMessageMenu hook
            String fillMenuMethod = Obfuscate.getMethodName("ChatActivity", "fillMessageMenu");
            XposedCompat.hookAllMethods(chatCls, fillMenuMethod, new BaseMethodHook() {
                @Override
                @SuppressWarnings("unchecked")
                protected void afterMethod(MethodHookParam param) {
                    PENDING_MENU.remove();
                    try {
                        MenuHubConfig.State hubCfg = MenuHubConfig.load();
                        Object rawMsgObj = extractSelectedMessageObject(param);
                        if (rawMsgObj == null) return;

                        List<ArrayList<?>> allLists = new ArrayList<>();
                        if (param.args != null) {
                            for (Object arg : param.args) {
                                if (arg instanceof ArrayList) allLists.add((ArrayList<?>) arg);
                            }
                        }
                        if (allLists.size() < 2) return;

                        ArrayList<CharSequence> items = null;
                        ArrayList<Integer> icons = null;
                        ArrayList<Integer> options = null;
                        List<ArrayList<Integer>> intLists = new ArrayList<>();

                        for (ArrayList<?> list : allLists) {
                            Object first = firstNonNull(list);
                            if (first instanceof CharSequence) {
                                if (items == null) items = (ArrayList<CharSequence>) list;
                            } else if (first instanceof Integer) {
                                intLists.add((ArrayList<Integer>) list);
                            }
                        }
                        if (items == null) return;

                        final int itemCount = items.size();
                        List<ArrayList<Integer>> alignedIntLists = new ArrayList<>();
                        for (ArrayList<Integer> intList : intLists) {
                            if (intList.size() == itemCount) {
                                alignedIntLists.add(intList);
                            }
                        }

                        for (ArrayList<Integer> intList : alignedIntLists) {
                            if (hasResourceId(intList)) {
                                if (icons == null) icons = intList;
                            } else if (options == null) {
                                options = intList;
                            }
                        }
                        if (options == null) {
                            for (ArrayList<Integer> intList : alignedIntLists) {
                                if (intList != icons) {
                                    options = intList;
                                    break;
                                }
                            }
                        }
                        if (options == null || options.size() != itemCount) return;
                        if (icons != null && (icons == options || icons.size() != itemCount)) {
                            icons = null;
                        }

                        // Dynamically capture ALL Telegram native message options (no hardcoded 17-ID allowlist)
                        Activity appCtx = Utils.getCurrentActivity();
                        List<CapturedMessageNative> liveNativeOptions = new ArrayList<>();
                        List<String> liveNativeIds = new ArrayList<>();
                        Map<String, CapturedMessageNative> liveNativeById = new LinkedHashMap<>();
                        Map<String, MenuHubConfig.KnownNativeMeta> observed = new LinkedHashMap<>();

                        int n = Math.min(items.size(), options.size());
                        for (int i = 0; i < n; i++) {
                            Integer optIdObj = options.get(i);
                            if (optIdObj == null) continue;
                            int optId = optIdObj;
                            if (optId == OPTION_MESSAGE_MENU_HUB || ACTION_BY_OPTION_ID.containsKey(optId)) {
                                continue;
                            }
                            CharSequence rawLabel = items.get(i);
                            String label = rawLabel != null ? String.valueOf(rawLabel).trim() : "";
                            int iconRes = (icons != null && i < icons.size() && icons.get(i) != null)
                                    ? icons.get(i) : 0;
                            String unifiedId = MenuHubConfig.nativeMsgId(optId);
                            if (liveNativeById.containsKey(unifiedId)) continue;
                            String iconName = PopupMenuStyler.resolveResourceEntryName(appCtx, iconRes);
                            CapturedMessageNative nat = new CapturedMessageNative(
                                    unifiedId, optId, rawLabel, label, iconRes, iconName);
                            liveNativeOptions.add(nat);
                            liveNativeIds.add(unifiedId);
                            liveNativeById.put(unifiedId, nat);
                            observed.put(unifiedId, new MenuHubConfig.KnownNativeMeta(label, iconName));
                        }

                        if (MenuHubConfig.recordKnownNative(hubCfg, MenuHubConfig.Scope.MESSAGE, observed)) {
                            MenuHubConfig.save(hubCfg);
                        }
                        lastNativeSnapshot = new CapturedNativeSnapshot(rawMsgObj, liveNativeOptions);

                        ChatActivity chat = new ChatActivity(param.thisObject);
                        int rawAcc = MappedReflect.getInt(param.thisObject, "BaseFragment", "currentAccount", -1);
                        int account = MessageMenuHooks.resolveAccountSafe(rawAcc, lastAccount);
                        long dialogId = chat.getDialogId();
                        if (dialogId == 0L) {
                            dialogId = new MessageObject(rawMsgObj).getDialogId();
                        }

                        lastMsgObjRef = new WeakReference<>(rawMsgObj);
                        lastDialogId = dialogId;
                        lastAccount = account;

                        MessageMenuContext ctx = buildContext(
                                param.thisObject, rawMsgObj, account, dialogId, liveNativeOptions);

                        applyRoutingToMenuLists(
                                hubCfg, ctx, items, options, icons, liveNativeIds, liveNativeById);
                        PENDING_MENU.set(new PendingMessageMenu(
                                param.thisObject,
                                rawMsgObj,
                                account,
                                dialogId,
                                items,
                                options,
                                icons,
                                liveNativeOptions,
                                liveNativeIds,
                                liveNativeById,
                                new ArrayList<>(options),
                                SystemClock.uptimeMillis()));
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });

            // 2. Single unified ChatActivity#processSelectedOption hook
            String processOptionMethod = Obfuscate.getMethodName("ChatActivity", "processSelectedOption");
            XposedCompat.hookAllMethods(chatCls, processOptionMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) {
                            return;
                        }
                        int opt = (Integer) param.args[0];
                        MessageMenuAction action = opt == OPTION_MESSAGE_MENU_HUB ? null : ACTION_BY_OPTION_ID.get(opt);
                        if (opt != OPTION_MESSAGE_MENU_HUB && action == null) {
                            return;
                        }
                        param.setResult(null);

                        Object chatFrag = param.thisObject;
                        ChatActivity chat = new ChatActivity(chatFrag);
                        int rawAccount = MappedReflect.getInt(chatFrag, "BaseFragment", "currentAccount", -1);
                        int account = MessageMenuHooks.resolveAccountSafe(rawAccount, lastAccount);
                        long dialogId = chat.getDialogId();
                        Object rawMsgObj = null;
                        try {
                            MessageObject sel = chat.getSelectedObject();
                            if (sel != null && sel.getMessageObject() != null) {
                                rawMsgObj = sel.getMessageObject();
                            }
                        } catch (Throwable ignored) {}
                        if (rawMsgObj == null && lastMsgObjRef != null) {
                            rawMsgObj = lastMsgObjRef.get();
                        }
                        if (dialogId == 0L) dialogId = lastDialogId;
                        if (rawMsgObj == null) return;

                        CapturedNativeSnapshot snap = lastNativeSnapshot;
                        List<CapturedMessageNative> liveNativeOptions = Collections.emptyList();
                        if (snap != null && snap.msgObjRef.get() == rawMsgObj) {
                            liveNativeOptions = snap.liveNativeOptions;
                        }

                        // Capture frozen message context synchronously before Telegram clears selectedObject
                        final MessageMenuContext ctx = buildContext(
                                chatFrag, rawMsgObj, account, dialogId, liveNativeOptions);
                        try {
                            chat.closeMenu(true);
                        } catch (Throwable ignored) {}
                        if (opt == OPTION_MESSAGE_MENU_HUB) {
                            MainThread.post(() -> {
                                Activity act = Utils.getCurrentActivity();
                                if (act == null || act.isFinishing()) return;
                                MessageActionsHubSheet.show(act, ctx);
                            });
                        } else {
                            MainThread.post(() -> {
                                try {
                                    action.executor.accept(ctx);
                                } catch (Throwable t) {
                                    Logger.e(t);
                                }
                            });
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    public static void executeNativeOption(MessageMenuContext ctx, int optionId) {
        if (ctx == null) return;
        executeNativeOption(ctx.chatFrag, ctx.rawMsgObj, optionId);
    }

    public static void executeNativeOption(Object chatFrag, Object rawMsgObj, int optionId) {
        if (chatFrag == null || rawMsgObj == null) return;
        try {
            String selField = Obfuscate.getFieldName("ChatActivity", "selectedObject");
            if (selField != null && !selField.isEmpty()) {
                ReflectHelper.setObjectField(chatFrag, selField, rawMsgObj);
            }
            String procMethod = Obfuscate.getMethodName("ChatActivity", "processSelectedOption");
            Method m = ReflectHelper.findMethodInHierarchy(chatFrag.getClass(), procMethod, int.class);
            if (m != null) {
                m.setAccessible(true);
                m.invoke(chatFrag, optionId);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static MessageMenuContext buildContext(
            Object chatFrag,
            Object rawMsgObj,
            int account,
            long dialogId,
            List<CapturedMessageNative> liveNativeOptions) {
        int msgId = MessageMenuHooks.resolveMessageId(rawMsgObj);
        String text = com.magiii.televipnext.telegram.virtuals.messenger.MessageObject.extractText(rawMsgObj);
        boolean hasMedia = MessageMenuHooks.hasDownloadableMediaInMemory(rawMsgObj);
        boolean hasAudioOrVideo = MessageMenuHooks.hasAudioOrVideoDocumentInMemory(rawMsgObj);
        boolean isOutgoing = MessageMenuHooks.isOutgoingMessage(rawMsgObj);
        long senderUid = ChatSenderSearchHelper.resolveMessageSenderPeerId(rawMsgObj);
        String readTimeLabel = isOutgoing
                ? OutgoingReadTimeHook.resolveReadTimeLabel(rawMsgObj, account, dialogId)
                : null;
        return new MessageMenuContext(
                chatFrag, rawMsgObj, account, dialogId, msgId,
                text, hasMedia, hasAudioOrVideo, isOutgoing, senderUid, readTimeLabel,
                liveNativeOptions);
    }

    static List<MessageMenuAction> resolveAvailableActionsForContext(MessageMenuContext ctx) {
        List<MessageMenuAction> out = new ArrayList<>();
        for (MessageMenuAction action : ACTIONS) {
            try {
                if (action.isAvailable.test(ctx)) {
                    out.add(action);
                }
            } catch (Throwable ignored) {}
        }
        return out;
    }

    private static void appendMenuOption(
            ArrayList<CharSequence> items,
            ArrayList<Integer> options,
            ArrayList<Integer> icons,
            MessageMenuAction action,
            MessageMenuContext ctx,
            boolean attachDivider) {
        String label = action.resolveLabel(ctx);
        if (action.danger || attachDivider) {
            SpannableString styled = new SpannableString(label);
            if (action.danger) {
                styled.setSpan(
                        new ForegroundColorSpan(DANGER_LABEL_COLOR),
                        0, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (attachDivider) {
                styled.setSpan(
                        new PopupMenuStyler.DividerBeforeMarker(),
                        0, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            items.add(styled);
        } else {
            items.add(label);
        }
        options.add(action.optionId);
        if (icons != null && icons.size() == items.size() - 1) {
            int iconRes = action.iconNames != null
                    ? TelegramDrawableResolver.resolveDrawableId(action.iconNames)
                    : 0;
            if (iconRes == 0) {
                iconRes = fallbackIconFromList(icons);
            }
            icons.add(iconRes);
        }
    }

    private static Object extractSelectedMessageObject(BaseMethodHook.MethodHookParam param) {
        try {
            ChatActivity chat = new ChatActivity(param.thisObject);
            MessageObject sel = chat.getSelectedObject();
            if (sel != null && sel.getMessageObject() != null) return sel.getMessageObject();
        } catch (Throwable ignored) {}
        if (param.args != null && param.args.length > 0) {
            Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
            if (moCls != null) {
                for (Object a : param.args) {
                    if (a != null && moCls.isInstance(a)) return a;
                }
            }
        }
        return null;
    }

    private static Object firstNonNull(List<?> list) {
        if (list == null) return null;
        for (Object o : list) if (o != null) return o;
        return null;
    }

    private static boolean hasResourceId(List<Integer> list) {
        if (list == null) return false;
        for (Integer v : list) {
            if (v != null && v >= 0x01000000) return true;
        }
        return false;
    }

    private static int fallbackIconFromList(List<Integer> icons) {
        if (icons != null) {
            for (Integer v : icons) {
                if (v != null && v != 0) return v;
            }
        }
        return TelegramDrawableResolver.getIconSettings();
    }
}
