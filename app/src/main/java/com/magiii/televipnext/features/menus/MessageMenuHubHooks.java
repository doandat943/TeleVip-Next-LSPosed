package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;

import com.magiii.televipnext.base.BaseMethodHook;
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
import com.magiii.televipnext.features.messages.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.features.messages.MessageMenuHooks;
import com.magiii.televipnext.features.messages.SaveEditsHistory;
import com.magiii.televipnext.features.messages.ShowDeletedMessages;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.messenger.MessageObject;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Unified orchestrator for {@code ChatActivity#fillMessageMenu} and {@code processSelectedOption}.
 * Replaces 9 separate message-menu hook registrations with one registry, native option pruning,
 * one "TeleVip Actions" hub entry ({@link #OPTION_MESSAGE_MENU_HUB}), optional pinned/contextual
 * direct entries, and {@link MessageActionsHubSheet}.
 */
public final class MessageMenuHubHooks {

    public static final int OPTION_MESSAGE_MENU_HUB = 8353900;
    private static final int DANGER_LABEL_COLOR = 0xFFE53935;

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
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
                String readTimeLabel) {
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
                new String[]{"msg_forward", "msg_copy"},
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
                MenuHubConfig.MSG_SAVE_COVER_ART, MessageMenuHooks.OPTION_SAVE_COVER_ART,
                MenuHubConfig.GROUP_MSG_SAVE_FORWARD, Keys.MsgMenuSaveCoverArt,
                new String[]{"msg_gallery", "msg_download"},
                UiVectorIcons.ICON_MEDIA, 0xFFF59E0B, null));

        // 2. AI & Filtering
        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_AI_ACTIONS, AiMessageMenuHooks.OPTION_AI_ACTIONS,
                MenuHubConfig.GROUP_MSG_AI_FILTER, Keys.AiMessageMenuTitle,
                new String[]{"msg_translate", "msg_stars", "msg_info"},
                UiVectorIcons.ICON_SPARKLES, 0xFFA855F7, false,
                ctx -> AiMessageMenuHooks.isAiMessageAvailable(ctx.rawMsgObj, ctx.account, ctx.dialogId),
                null,
                ctx -> AiMessageMenuHooks.openAiActionsForMessage(
                        ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId)));

        list.add(new MessageMenuAction(
                MenuHubConfig.MSG_VOICE_STT, AiVoiceSttHooks.OPTION_VOICE_STT,
                MenuHubConfig.GROUP_MSG_AI_FILTER, Keys.AiVoiceTranscribeMenu,
                new String[]{"msg_voice_unmuted", "msg_transcribe", "msg_info"},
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
                MenuHubConfig.MSG_EDITS_HISTORY, SaveEditsHistory.OPTION_EDIT_HISTORY,
                MenuHubConfig.GROUP_MSG_INSPECT, Keys.EditsHistory,
                new String[]{"msg_edit", "msg_log", "msg_info"},
                UiVectorIcons.ICON_VAULT, 0xFFD99B00, false,
                ctx -> SaveEditsHistory.hasEditHistoryForMessage(ctx.rawMsgObj, ctx.account),
                null,
                ctx -> SaveEditsHistory.openEditHistoryForMessage(ctx.rawMsgObj, ctx.account)));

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
                new String[]{"msg_block", "msg_delete"},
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

                        // Always prune hidden native Telegram options first (even if TeleVip pack is off)
                        if (!msgCfg.hiddenNativeOptionIds.isEmpty()) {
                            MessageMenuConfig.pruneHiddenNativeOptions(
                                    items, options, icons, msgCfg.hiddenNativeOptionIds);
                        }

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

                        MessageMenuContext ctx = buildContext(param.thisObject, rawMsgObj, account, dialogId);
                        MenuHubConfig.State hubCfg = MenuHubConfig.load();
                        MenuHubConfig.RoutingResult routing = resolveRoutingForContext(hubCfg, msgCfg, ctx);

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
                            int totalAvailableCount = routing.directIds.size() + routing.hubIds.size();
                            String subtext = PopupMenuOrdering.formatHubSubtext(
                                    Translator.get(Keys.MenuHubActionsCount), totalAvailableCount, "actions");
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
                                int hubIcon = SettingsIconResolver.resolveDrawableId(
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

                        // Capture frozen message context synchronously before Telegram clears selectedObject
                        final MessageMenuContext ctx = buildContext(chatFrag, rawMsgObj, account, dialogId);
                        if (opt == OPTION_MESSAGE_MENU_HUB) {
                            MainHandlerHolder.INSTANCE.post(() -> {
                                Activity act = Utils.getCurrentActivity();
                                if (act == null || act.isFinishing()) return;
                                List<MessageMenuAction> hubActions = resolveAvailableActionsForContext(ctx);
                                if (hubActions.isEmpty()) return;
                                MessageActionsHubSheet.show(act, ctx, hubActions);
                            });
                        } else {
                            MainHandlerHolder.INSTANCE.post(() -> {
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

    private static MessageMenuContext buildContext(
            Object chatFrag, Object rawMsgObj, int account, long dialogId) {
        int msgId = MessageMenuHooks.resolveMessageId(rawMsgObj);
        String text = MessageMenuHooks.extractMessageText(rawMsgObj);
        boolean hasMedia = MessageMenuHooks.hasDownloadableMediaInMemory(rawMsgObj);
        boolean hasAudioOrVideo = MessageMenuHooks.hasAudioOrVideoDocumentInMemory(rawMsgObj);
        boolean isOutgoing = MessageMenuHooks.isOutgoingMessage(rawMsgObj);
        long senderUid = ChatSenderSearchHelper.resolveMessageSenderPeerId(rawMsgObj);
        String readTimeLabel = isOutgoing
                ? OutgoingReadTimeHook.resolveReadTimeLabel(rawMsgObj, account, dialogId)
                : null;
        return new MessageMenuContext(
                chatFrag, rawMsgObj, account, dialogId, msgId,
                text, hasMedia, hasAudioOrVideo, isOutgoing, senderUid, readTimeLabel);
    }

    private static MenuHubConfig.RoutingResult resolveRoutingForContext(
            MenuHubConfig.State hubCfg, MessageMenuConfig.State msgCfg, MessageMenuContext ctx) {
        List<String> availableIds = new ArrayList<>();
        for (MessageMenuAction action : ACTIONS) {
            if (MenuHubConfig.isMessagePackAction(action.id)
                    && msgCfg != null
                    && (!msgCfg.enabled || !MenuHubConfig.isMessagePackActionEnabled(msgCfg, action.id))) {
                continue;
            }
            try {
                if (action.isAvailable.test(ctx)) {
                    availableIds.add(action.id);
                }
            } catch (Throwable ignored) {}
        }
        return MenuHubConfig.resolveMessageRouting(hubCfg, msgCfg, availableIds);
    }

    private static List<MessageMenuAction> resolveAvailableActionsForContext(MessageMenuContext ctx) {
        MessageMenuConfig.State msgCfg = MessageMenuConfig.load();
        List<MessageMenuAction> out = new ArrayList<>();
        for (MessageMenuAction action : ACTIONS) {
            if (MenuHubConfig.isMessagePackAction(action.id)
                    && (!msgCfg.enabled || !MenuHubConfig.isMessagePackActionEnabled(msgCfg, action.id))) {
                continue;
            }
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
                    ? SettingsIconResolver.resolveDrawableId(action.iconNames)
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
        return SettingsIconResolver.getIconSettings();
    }
}
