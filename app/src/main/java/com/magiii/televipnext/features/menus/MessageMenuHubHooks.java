package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.features.ai.hooks.AiVoiceSttHooks;
import com.magiii.televipnext.features.chats.ChatSenderSearchHelper;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.ghost.OutgoingReadTimeHook;
import com.magiii.televipnext.features.media.PlaybackHooks;
import com.magiii.televipnext.features.media.SecretMediaMarkViewed;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.menu.MessageMenuConfig;
import com.magiii.televipnext.features.messages.menu.MessageMenuHooks;
import com.magiii.televipnext.features.messages.edits.EditHistory;
import com.magiii.televipnext.features.messages.edits.LocalMessageEditHooks;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    private static final class CapturedNativeSnapshot {
        final WeakReference<Object> msgObjRef;
        final List<MessageMenuConfig.CapturedNativeOption> hiddenNative;
        final List<MessageMenuConfig.CapturedNativeOption> visibleNative;

        CapturedNativeSnapshot(
                Object msgObj,
                List<MessageMenuConfig.CapturedNativeOption> hiddenNative,
                List<MessageMenuConfig.CapturedNativeOption> visibleNative) {
            this.msgObjRef = new WeakReference<>(msgObj);
            this.hiddenNative = Collections.unmodifiableList(new ArrayList<>(hiddenNative));
            this.visibleNative = Collections.unmodifiableList(new ArrayList<>(visibleNative));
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
        public final List<MessageMenuConfig.CapturedNativeOption> hiddenNativeOptions;
        public final List<MessageMenuConfig.CapturedNativeOption> visibleNativeOptions;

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
                List<MessageMenuConfig.CapturedNativeOption> hiddenNativeOptions,
                List<MessageMenuConfig.CapturedNativeOption> visibleNativeOptions) {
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
            this.hiddenNativeOptions = hiddenNativeOptions != null
                    ? Collections.unmodifiableList(hiddenNativeOptions)
                    : Collections.emptyList();
            this.visibleNativeOptions = visibleNativeOptions != null
                    ? Collections.unmodifiableList(visibleNativeOptions)
                    : Collections.emptyList();
        }
    }

    public static final class MessageMenuAction {
        public final String id;
        public final int optionId;
        public final String group;
        public final String titleKey;
        public final String[] iconNames;
        public final int vectorIcon;
        public final int accentColor;
        public final boolean danger;
        public final Predicate<MessageMenuContext> isAvailable;
        private final Function<MessageMenuContext, String> labelResolver;
        public final Consumer<MessageMenuContext> executor;

        MessageMenuAction(
                String id,
                int optionId,
                String group,
                String titleKey,
                String[] iconNames,
                int vectorIcon,
                int accentColor,
                boolean danger,
                Predicate<MessageMenuContext> isAvailable,
                Function<MessageMenuContext, String> labelResolver,
                Consumer<MessageMenuContext> executor) {
            this.id = id;
            this.optionId = optionId;
            this.group = group;
            this.titleKey = titleKey;
            this.iconNames = iconNames;
            this.vectorIcon = vectorIcon;
            this.accentColor = accentColor;
            this.danger = danger;
            this.isAvailable = isAvailable;
            this.labelResolver = labelResolver;
            this.executor = executor;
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
                MenuHubConfig.GROUP_MSG_SAVE_FORWARD, Keys.MsgMenuSaveToSaved,
                new String[]{"msg_saved", "msg_fave", "msg_forward"},
                UiVectorIcons.ICON_MESSAGES, 0xFF3B82F6, null));

        list.add(packAction(
                MenuHubConfig.MSG_FORWARD_NO_QUOTE, MessageMenuHooks.OPTION_FORWARD_NO_QUOTE,
                MenuHubConfig.GROUP_MSG_SAVE_FORWARD, Keys.MsgMenuForwardNoQuote,
                new String[]{"msg_forward", "msg_share"},
                UiVectorIcons.ICON_MESSAGES, 0xFF3B82F6, null));

        list.add(packAction(
                MenuHubConfig.MSG_FORWARD_PLAIN_TEXT, MessageMenuHooks.OPTION_FORWARD_PLAIN_TEXT,
                MenuHubConfig.GROUP_MSG_SAVE_FORWARD, Keys.MsgMenuForwardPlainText,
                new String[]{"msg_share", "msg_forward", "msg_copy"},
                UiVectorIcons.ICON_MESSAGES, 0xFF0EA5E9, null));

        list.add(packAction(
                MenuHubConfig.MSG_REPEAT, MessageMenuHooks.OPTION_REPEAT_MESSAGE,
                MenuHubConfig.GROUP_MSG_SAVE_FORWARD, Keys.MsgMenuRepeat,
                new String[]{"msg_retry", "msg_forward"},
                UiVectorIcons.ICON_MESSAGES, 0xFF10B981, null));

        list.add(packAction(
                MenuHubConfig.MSG_COPY_PART, MessageMenuHooks.OPTION_COPY_PART,
                MenuHubConfig.GROUP_MSG_SAVE_FORWARD, Keys.MsgMenuCopyPart,
                new String[]{"msg_copy", "msg_select"},
                UiVectorIcons.ICON_MESSAGES, 0xFF6366F1, null));

        list.add(packAction(
                MenuHubConfig.MSG_REPLY_IN_PRIVATE, MessageMenuHooks.OPTION_REPLY_IN_PRIVATE,
                MenuHubConfig.GROUP_MSG_SAVE_FORWARD, Keys.MsgMenuReplyInPrivate,
                new String[]{"msg_reply", "msg_message"},
                UiVectorIcons.ICON_MESSAGES, 0xFF785CF6, null));

        list.add(packAction(
                MenuHubConfig.MSG_BOOKMARK, MessageMenuHooks.OPTION_BOOKMARK_MESSAGE,
                MenuHubConfig.GROUP_MSG_SAVE_FORWARD, Keys.MsgMenuBookmark,
                new String[]{"msg_fave", "msg_saved", "msg_pin"},
                UiVectorIcons.ICON_MESSAGES, 0xFFEC4899,
                ctx -> Translator.get(
                        MessageBookmarksStore.isBookmarked(ctx.account, ctx.dialogId, ctx.msgId)
                                ? Keys.MsgMenuRemoveBookmark : Keys.MsgMenuBookmark)));

        list.add(packAction(
                MenuHubConfig.MSG_READING_CHECKPOINT, MessageMenuHooks.OPTION_READING_CHECKPOINT,
                MenuHubConfig.GROUP_MSG_SAVE_FORWARD, Keys.MsgMenuReadingCheckpoint,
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
                MenuHubConfig.GROUP_MSG_SAVE_FORWARD, Keys.MsgMenuSaveCoverArt,
                new String[]{"msg_gallery", "msg_download"},
                UiVectorIcons.ICON_MEDIA, 0xFFF59E0B, null));

        // 2. AI & Filtering
        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_AI_ACTIONS, AiMessageMenuHooks.OPTION_AI_ACTIONS,
                MenuHubConfig.GROUP_MSG_AI_FILTER, Keys.AiMessageMenuTitle,
                new String[]{"msg_stars", "msg_summary", "msg_translate"},
                UiVectorIcons.ICON_SPARKLES, 0xFFA855F7, false,
                ctx -> AiMessageMenuHooks.isAiMessageAvailable(ctx.rawMsgObj, ctx.account, ctx.dialogId),
                null,
                ctx -> AiMessageMenuHooks.openAiActionsForMessage(
                        ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_VOICE_STT, AiVoiceSttHooks.OPTION_VOICE_STT,
                MenuHubConfig.GROUP_MSG_AI_FILTER, Keys.AiVoiceTranscribeMenu,
                new String[]{"msg_transcribe", "msg_voice_unmuted", "msg_info"},
                UiVectorIcons.ICON_SPARKLES, 0xFF8B6BFF, false,
                ctx -> AiVoiceSttHooks.isVoiceMessageAvailable(ctx.rawMsgObj, ctx.account, ctx.dialogId),
                null,
                ctx -> AiVoiceSttHooks.openVoiceSttForMessage(
                        ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_FILTER_MESSAGE, MessageFilterHooks.OPTION_FILTER_MESSAGE,
                MenuHubConfig.GROUP_MSG_AI_FILTER, Keys.FilterMessageAction,
                new String[]{"msg_block", "msg_search", "msg_info"},
                UiVectorIcons.ICON_MESSAGES, 0xFF14B8A6, false,
                ctx -> MessageFilterHooks.isFilterMessageAvailable(ctx.rawMsgObj),
                null,
                ctx -> MessageFilterHooks.openFilterForMessage(ctx.rawMsgObj)));

        // 3. Inspect & Manage
        list.add(packAction(
                MenuHubConfig.MSG_DETAILS, MessageMenuHooks.OPTION_MESSAGE_DETAILS,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.MsgMenuDetails,
                new String[]{"msg_info", "msg_help"},
                UiVectorIcons.ICON_CODE, 0xFF14B8A6, null));

        list.add(packAction(
                MenuHubConfig.MSG_SEND_READ_HERE, MessageMenuHooks.OPTION_SEND_READ_HERE,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.MsgMenuSendReadHere,
                new String[]{"msg_markread", "msg_seen"},
                UiVectorIcons.ICON_GHOST, 0xFF10B981, null));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_OUTGOING_READ_TIME, OutgoingReadTimeHook.OPTION_OUTGOING_READ_TIME,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.ShowOutgoingReadTime,
                new String[]{"msg_seen", "msg_markread", "msg_info"},
                UiVectorIcons.ICON_GHOST, 0xFF10B981, false,
                ctx -> ctx.readTimeLabel != null && !ctx.readTimeLabel.isEmpty(),
                ctx -> ctx.readTimeLabel,
                ctx -> OutgoingReadTimeHook.openReadTimeDetails(ctx.rawMsgObj, ctx.account, ctx.dialogId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_EDITS_HISTORY, EditHistory.OPTION_EDIT_HISTORY,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.EditsHistory,
                new String[]{"msg_edit", "msg_log", "msg_info"},
                UiVectorIcons.ICON_VAULT, 0xFFD99B00, false,
                ctx -> EditHistory.hasEditHistoryForMessage(ctx.rawMsgObj, ctx.account),
                null,
                ctx -> EditHistory.openEditHistoryForMessage(ctx.rawMsgObj, ctx.account)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_LOCAL_EDIT, LocalMessageEditHooks.OPTION_LOCAL_EDIT,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.LocalEditAction,
                new String[]{"msg_edit", "msg_info"},
                UiVectorIcons.ICON_MESSAGES, 0xFFF59E0B, false,
                ctx -> LocalMessageEditHooks.isAvailableForMessage(ctx.rawMsgObj, ctx.account, ctx.dialogId, ctx.msgId),
                null,
                ctx -> LocalMessageEditHooks.openLocalEditDialog(ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_DELETED_INFO, ShowDeletedMessages.OPTION_DELETED_INFO,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.DeletedMessageInfo,
                new String[]{"msg_info", "msg_log", "msg_help"},
                UiVectorIcons.ICON_VAULT, 0xFFEF4444, false,
                ctx -> ShowDeletedMessages.isDeletedMessage(ctx.rawMsgObj),
                null,
                ctx -> ShowDeletedMessages.openDeletedInfoForMessage(ctx.rawMsgObj, ctx.account)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_LOCAL_DELETE, ShowDeletedMessages.OPTION_LOCAL_DELETE,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.DeleteLocally,
                new String[]{"msg_delete", "msg_clear"},
                UiVectorIcons.ICON_VAULT, DANGER_LABEL_COLOR, true,
                ctx -> ShowDeletedMessages.isDeletedMessage(ctx.rawMsgObj),
                null,
                ctx -> ShowDeletedMessages.deleteMessageLocally(ctx.rawMsgObj, ctx.account)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_MARK_SECRET_VIEWED, SecretMediaMarkViewed.OPTION_MARK_SECRET_VIEWED,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.MarkAsViewed,
                new String[]{"msg_seen", "msg_markread", "msg_info"},
                UiVectorIcons.ICON_MEDIA, 0xFF8B6BFF, false,
                ctx -> SecretMediaMarkViewed.isEligibleForMessage(ctx.rawMsgObj, ctx.account),
                null,
                ctx -> SecretMediaMarkViewed.executeMarkAsViewed(ctx.rawMsgObj, ctx.account)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_VIEW_LYRICS, PlaybackHooks.OPTION_VIEW_LYRICS,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.PlaybackViewLyrics,
                new String[]{"msg_media", "msg_info"},
                UiVectorIcons.ICON_MEDIA, 0xFFFF4D7E, false,
                ctx -> PlaybackHooks.isLyricsAvailable(ctx.rawMsgObj),
                null,
                ctx -> PlaybackHooks.openLyricsForMessage(ctx.rawMsgObj)));

        list.add(packAction(
                MenuHubConfig.MSG_DELETE_FROM_CACHE, MessageMenuHooks.OPTION_DELETE_FROM_CACHE,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.MsgMenuDeleteFromCache,
                new String[]{"msg_clear", "msg_delete"},
                UiVectorIcons.ICON_MEDIA, 0xFFF59E0B, null));

        list.add(packAction(
                MenuHubConfig.MSG_HIDE_FOR_ME, MessageMenuHooks.OPTION_HIDE_FOR_ME,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.MsgMenuHideForMe,
                new String[]{"msg_stories_stealth", "msg_block", "msg_delete"},
                UiVectorIcons.ICON_VAULT, 0xFF6366F1, null));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_SEARCH_SENDER, ChatSenderSearchHelper.OPTION_SEARCH_SENDER_MESSAGES,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.SearchSenderMessages,
                new String[]{"msg_search", "msg_contacts"},
                UiVectorIcons.ICON_MESSAGES, 0xFF0EA5E9, false,
                ctx -> ctx.dialogId < 0L && ctx.senderUserId != 0L,
                null,
                ctx -> ChatSenderSearchHelper.triggerSearchBySender(ctx.chatFrag, ctx.account, ctx.senderUserId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_SENDER_MEDIA, ChatSenderSearchHelper.OPTION_SEARCH_SENDER_MEDIA,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.SearchSenderMedia,
                new String[]{"msg_photos", "msg_gallery", "msg_media"},
                UiVectorIcons.ICON_MEDIA, 0xFF06B6D4, false,
                ctx -> ctx.dialogId < 0L && ctx.senderUserId != 0L,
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
            String group,
            String titleKey,
            String[] iconNames,
            int vectorIcon,
            int accentColor,
            Function<MessageMenuContext, String> labelResolver) {
        return new MessageMenuAction(
                id, optionId, group, titleKey, iconNames, vectorIcon, accentColor, false,
                ctx -> MessageMenuHooks.isPackActionAvailable(
                        id, ctx.account, ctx.dialogId, ctx.msgId,
                        !TextUtils.isEmpty(ctx.text), ctx.hasMedia, ctx.hasAudioOrVideo,
                        ctx.isOutgoing, ctx.senderUserId),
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

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            PopupMenuStyler.ensureMessagePopupLayoutHook();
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
                    try {
                        MessageMenuConfig.State msgCfg = MessageMenuConfig.load();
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

                        // Capture live Telegram native options & prune hidden + unpinned items from outer menu
                        List<MessageMenuConfig.CapturedNativeOption> capturedHidden = new ArrayList<>();
                        List<MessageMenuConfig.CapturedNativeOption> capturedVisible = new ArrayList<>();
                        MessageMenuConfig.applyNativeMenuConfig(
                                items, options, icons, msgCfg, hubCfg.messageMenuMode,
                                capturedVisible, capturedHidden);
                        if (!msgCfg.nativeOptionOrder.isEmpty()) {
                            MessageMenuConfig.reorderNativeOptions(
                                    items, options, icons, msgCfg.nativeOptionOrder);
                            MessageMenuConfig.sortCapturedNativeOptions(
                                    capturedHidden, msgCfg.nativeOptionOrder);
                            MessageMenuConfig.sortCapturedNativeOptions(
                                    capturedVisible, msgCfg.nativeOptionOrder);
                        }
                        lastNativeSnapshot = new CapturedNativeSnapshot(
                                rawMsgObj, capturedHidden, capturedVisible);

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

                        int unpinnedNativeCount = 0;
                        if (MenuHubConfig.clampMode(hubCfg.messageMenuMode) == MenuHubConfig.MODE_HUB) {
                            for (MessageMenuConfig.CapturedNativeOption opt : capturedVisible) {
                                int canonicalId = MessageMenuConfig.canonicalNativeOptionId(opt.optionId);
                                if (MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.containsKey(canonicalId)
                                        && !MessageMenuConfig.isNativePinned(msgCfg, opt.optionId)) {
                                    unpinnedNativeCount++;
                                }
                            }
                        }

                        MessageMenuContext ctx = buildContext(
                                param.thisObject, rawMsgObj, account, dialogId,
                                capturedHidden, capturedVisible);
                        MenuHubConfig.RoutingResult routing = resolveRoutingForContext(
                                hubCfg, ctx, !capturedHidden.isEmpty() || unpinnedNativeCount > 0);

                        boolean hasNativeBefore = !items.isEmpty();
                        boolean attachedDividerMarker = false;

                        for (String directId : routing.directIds) {
                            MessageMenuAction action = ACTION_BY_ID.get(directId);
                            if (action == null || options.contains(action.optionId)) continue;
                            boolean attachDivider = hasNativeBefore && !attachedDividerMarker;
                            appendMenuOption(items, options, icons, action, ctx, attachDivider);
                            if (attachDivider) {
                                attachedDividerMarker = true;
                            }
                        }

                        if (routing.showHubEntry && !options.contains(OPTION_MESSAGE_MENU_HUB)) {
                            int activeCount = routing.directIds.size() + routing.hubIds.size() + unpinnedNativeCount;
                            int subtextCount = activeCount > 0
                                    ? activeCount
                                    : (routing.hiddenIds.size() + capturedHidden.size());
                            String subtext = PopupMenuOrdering.formatHubSubtext(
                                    Translator.get(Keys.MenuHubActionsCount), subtextCount, "actions");
                            SpannableString hubLabel = new SpannableString(PopupMenuStyler.HUB_BRAND_TITLE);
                            hubLabel.setSpan(
                                    new PopupMenuStyler.HubItemMarker(subtext),
                                    0, hubLabel.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            if (hasNativeBefore && !attachedDividerMarker) {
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
                        List<MessageMenuConfig.CapturedNativeOption> hiddenNative = Collections.emptyList();
                        List<MessageMenuConfig.CapturedNativeOption> visibleNative = Collections.emptyList();
                        if (snap != null && snap.msgObjRef.get() == rawMsgObj) {
                            hiddenNative = snap.hiddenNative;
                            visibleNative = snap.visibleNative;
                        }

                        // Capture frozen message context synchronously before Telegram clears selectedObject
                        final MessageMenuContext ctx = buildContext(
                                chatFrag, rawMsgObj, account, dialogId, hiddenNative, visibleNative);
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
        if (ctx == null || ctx.chatFrag == null || ctx.rawMsgObj == null) return;
        try {
            String selField = Obfuscate.getFieldName("ChatActivity", "selectedObject");
            if (selField != null && !selField.isEmpty()) {
                ReflectHelper.setObjectField(ctx.chatFrag, selField, ctx.rawMsgObj);
            }
            String procMethod = Obfuscate.getMethodName("ChatActivity", "processSelectedOption");
            Method m = ReflectHelper.findMethodInHierarchy(ctx.chatFrag.getClass(), procMethod, int.class);
            if (m != null) {
                m.setAccessible(true);
                m.invoke(ctx.chatFrag, optionId);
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
            List<MessageMenuConfig.CapturedNativeOption> hiddenNativeOptions,
            List<MessageMenuConfig.CapturedNativeOption> visibleNativeOptions) {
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
                hiddenNativeOptions, visibleNativeOptions);
    }

    private static MenuHubConfig.RoutingResult resolveRoutingForContext(
            MenuHubConfig.State hubCfg, MessageMenuContext ctx, boolean hasHiddenNative) {
        List<String> availableIds = new ArrayList<>();
        for (MessageMenuAction action : resolveOrderedActions(hubCfg)) {
            try {
                if (action.isAvailable.test(ctx)) {
                    availableIds.add(action.id);
                }
            } catch (Throwable ignored) {}
        }
        return MenuHubConfig.resolveMessageRouting(hubCfg, availableIds, hasHiddenNative);
    }

    static List<MessageMenuAction> resolveOrderedActions(MenuHubConfig.State hubCfg) {
        List<String> orderedIds = MenuHubConfig.getOrderedMessageIds(hubCfg);
        List<MessageMenuAction> out = new ArrayList<>(orderedIds.size());
        for (String id : orderedIds) {
            MessageMenuAction action = ACTION_BY_ID.get(id);
            if (action != null) {
                out.add(action);
            }
        }
        return out;
    }

    static List<MessageMenuAction> resolveAvailableActionsForContext(
            MenuHubConfig.State hubCfg, MessageMenuContext ctx) {
        List<MessageMenuAction> out = new ArrayList<>();
        for (MessageMenuAction action : resolveOrderedActions(hubCfg)) {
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
        if (param.args != null && param.args.length > 0) {
            Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
            if (moCls != null) {
                for (Object a : param.args) {
                    if (a != null && moCls.isInstance(a)) return a;
                }
            }
        }
        try {
            ChatActivity chat = new ChatActivity(param.thisObject);
            MessageObject sel = chat.getSelectedObject();
            if (sel != null && sel.getMessageObject() != null) return sel.getMessageObject();
        } catch (Throwable ignored) {}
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
