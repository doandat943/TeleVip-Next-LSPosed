package com.magiii.televipnext.features.ui.chatappearance;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.features.menus.MessageMenuHubHooks;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.menu.MessageMenuHooks;
import com.magiii.televipnext.features.translator.BubbleLangDetector;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig.ChatGestureAction;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.pipelines.BubbleSideButton;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Pure eligibility rules, side-button icon rendering, quick-action picker sheet,
 * and reusable action dispatcher for chat gestures (double-tap, swipe, side button).
 */
public final class ChatGestureActionDispatcher {

    public static final String SIDE_BUTTON_ID = "custom_action";

    public static final int NATIVE_OPT_DELETE = 1;
    public static final int NATIVE_OPT_FORWARD = 2;
    public static final int NATIVE_OPT_COPY = 3;
    public static final int NATIVE_OPT_SAVE_TO_GALLERY = 4;
    public static final int NATIVE_OPT_REPLY = 8;
    public static final int NATIVE_OPT_SAVE_TO_DOWNLOADS = 10;
    public static final int NATIVE_OPT_EDIT = 12;
    public static final int NATIVE_OPT_TRANSLATE = 29;

    static final long EDIT_WINDOW_SEC = 48L * 3600L;

    private static final ChatGestureAction[] PICKER_ORDER = {
            ChatGestureAction.REPLY,
            ChatGestureAction.TRANSLATE,
            ChatGestureAction.FORWARD,
            ChatGestureAction.FORWARD_NO_QUOTE,
            ChatGestureAction.COPY,
            ChatGestureAction.SAVE,
            ChatGestureAction.BOOKMARK,
            ChatGestureAction.DETAILS,
            ChatGestureAction.EDIT,
            ChatGestureAction.DELETE,
            ChatGestureAction.AI_ACTIONS
    };

    private static final Map<ChatGestureAction, Drawable> ICON_CACHE =
            new EnumMap<>(ChatGestureAction.class);
    private static final Map<ChatGestureAction, Boolean> ICON_SCANNED =
            new EnumMap<>(ChatGestureAction.class);
    private static FallbackDraw fallbackDraw;

    private static final class FallbackDraw {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();

        FallbackDraw() {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(Color.WHITE);
        }
    }

    /** Immutable pure-JVM snapshot of message facts used by gesture eligibility rules. */
    public static final class MessageFacts {
        public final int msgId;
        public final long dialogId;
        public final int account;
        public final boolean isService;
        public final boolean isOutgoing;
        public final boolean isDeleted;
        public final boolean isForwarded;
        public final boolean hasText;
        public final boolean translateEligible;
        public final boolean alreadyTranslated;
        public final boolean hasMedia;
        public final boolean isPhotoOrVideo;
        public final boolean isSavedMessages;
        public final boolean isChannelOrGroup;
        public final int dateSec;
        public final long nowSec;
        public final boolean aiAvailable;
        public final boolean isBookmarked;

        public MessageFacts(
                int msgId,
                long dialogId,
                int account,
                boolean isService,
                boolean isOutgoing,
                boolean isDeleted,
                boolean isForwarded,
                boolean hasText,
                boolean translateEligible,
                boolean alreadyTranslated,
                boolean hasMedia,
                boolean isPhotoOrVideo,
                boolean isSavedMessages,
                boolean isChannelOrGroup,
                int dateSec,
                long nowSec,
                boolean aiAvailable,
                boolean isBookmarked) {
            this.msgId = msgId;
            this.dialogId = dialogId;
            this.account = account;
            this.isService = isService;
            this.isOutgoing = isOutgoing;
            this.isDeleted = isDeleted;
            this.isForwarded = isForwarded;
            this.hasText = hasText;
            this.translateEligible = translateEligible;
            this.alreadyTranslated = alreadyTranslated;
            this.hasMedia = hasMedia;
            this.isPhotoOrVideo = isPhotoOrVideo;
            this.isSavedMessages = isSavedMessages;
            this.isChannelOrGroup = isChannelOrGroup;
            this.dateSec = dateSec;
            this.nowSec = nowSec;
            this.aiAvailable = aiAvailable;
            this.isBookmarked = isBookmarked;
        }
    }

    private ChatGestureActionDispatcher() {}

    public static boolean isEditableMessage(
            boolean isService,
            boolean isOutgoing,
            int msgId,
            boolean isDeleted,
            boolean isForwarded,
            boolean hasEditableContent,
            int dateSec,
            long nowSec,
            boolean isSavedMessages,
            boolean isChannelOrGroup) {
        if (isService || !isOutgoing || msgId <= 0 || isDeleted || isForwarded || !hasEditableContent) {
            return false;
        }
        if (isSavedMessages || isChannelOrGroup || dateSec <= 0 || nowSec <= 0L) {
            return true;
        }
        return (nowSec - dateSec) <= EDIT_WINDOW_SEC;
    }

    public static int resolveSaveOptionId(boolean isPhotoOrVideo) {
        return isPhotoOrVideo ? NATIVE_OPT_SAVE_TO_GALLERY : NATIVE_OPT_SAVE_TO_DOWNLOADS;
    }

    public static boolean isActionEligible(ChatGestureAction action, MessageFacts f) {
        if (action == null || f == null || action == ChatGestureAction.DEFAULT || action == ChatGestureAction.NONE) {
            return false;
        }
        if (f.isService || f.msgId <= 0) {
            return false;
        }
        switch (action) {
            case REPLY:
            case FORWARD:
            case DELETE:
            case DETAILS:
            case MULTI_ACTION_PICKER:
                return true;
            case FORWARD_NO_QUOTE:
                return true;
            case COPY:
                return f.hasText;
            case TRANSLATE:
                return f.alreadyTranslated || f.translateEligible;
            case SAVE:
                return f.hasMedia;
            case BOOKMARK:
                return f.dialogId != 0L;
            case EDIT:
                return isEditableMessage(
                        f.isService, f.isOutgoing, f.msgId, f.isDeleted, f.isForwarded,
                        f.hasText || f.hasMedia, f.dateSec, f.nowSec,
                        f.isSavedMessages, f.isChannelOrGroup);
            case AI_ACTIONS:
                return f.aiAvailable;
            default:
                return false;
        }
    }

    public static List<ChatGestureAction> collectPickerActions(MessageFacts f) {
        if (f == null || f.isService || f.msgId <= 0) {
            return Collections.emptyList();
        }
        List<ChatGestureAction> out = new ArrayList<>(PICKER_ORDER.length);
        for (ChatGestureAction a : PICKER_ORDER) {
            if (isActionEligible(a, f)) {
                out.add(a);
            }
        }
        return out;
    }

    public static String[] resolveIconNames(ChatGestureAction action) {
        if (action == null) return new String[]{"msg_info"};
        switch (action) {
            case REPLY: return new String[]{"msg_reply", "menu_reply"};
            case TRANSLATE: return new String[]{"msg_translate", "msg_language"};
            case FORWARD: return new String[]{"msg_forward"};
            case FORWARD_NO_QUOTE: return new String[]{"msg_forward", "msg_share"};
            case COPY: return new String[]{"msg_copy"};
            case SAVE: return new String[]{"msg_download", "msg_gallery", "msg_save"};
            case BOOKMARK: return new String[]{"msg_fave", "msg_saved", "msg_pin"};
            case DETAILS: return new String[]{"msg_info", "msg_help"};
            case EDIT: return new String[]{"msg_edit"};
            case DELETE: return new String[]{"msg_delete"};
            case AI_ACTIONS: return new String[]{"msg_stars", "msg_summary", "msg_translate"};
            case MULTI_ACTION_PICKER: return new String[]{"msg_list", "msg_settings", "msg_info"};
            default: return new String[]{"msg_info"};
        }
    }

    public static int resolveVectorIcon(ChatGestureAction action) {
        if (action == null) return UiVectorIcons.ICON_MESSAGES;
        switch (action) {
            case TRANSLATE: return UiVectorIcons.ICON_LANGUAGE;
            case SAVE: return UiVectorIcons.ICON_MEDIA;
            case DETAILS: return UiVectorIcons.ICON_CODE;
            case AI_ACTIONS: return UiVectorIcons.ICON_SPARKLES;
            case MULTI_ACTION_PICKER: return UiVectorIcons.ICON_UI;
            default: return UiVectorIcons.ICON_MESSAGES;
        }
    }

    public static int resolveAccentColor(ChatGestureAction action) {
        if (action == null) return 0xFF3B82F6;
        switch (action) {
            case REPLY: return 0xFF3B82F6;
            case TRANSLATE: return 0xFF0EA5E9;
            case FORWARD: return 0xFF2563EB;
            case FORWARD_NO_QUOTE: return 0xFF6366F1;
            case COPY: return 0xFF10B981;
            case SAVE: return 0xFFF59E0B;
            case BOOKMARK: return 0xFFEC4899;
            case DETAILS: return 0xFF14B8A6;
            case EDIT: return 0xFFD99B00;
            case DELETE: return 0xFFE53935;
            case AI_ACTIONS: return 0xFFA855F7;
            case MULTI_ACTION_PICKER: return 0xFF785CF6;
            default: return 0xFF3B82F6;
        }
    }

    public static boolean isServiceMessage(Object rawMsgObj) {
        if (rawMsgObj == null) return false;
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (owner == null) return false;
        if (ClassLoad.isTlInstance(owner, "org.telegram.tgnet.TLRPC$TL_messageService", "TL_messageService")) {
            return true;
        }
        Object action = MappedReflect.getObject(owner, "TLRPC$Message", "action");
        if (action != null) {
            String simple = action.getClass().getSimpleName();
            if (!simple.contains("Empty")) {
                return true;
            }
        }
        return false;
    }

    private static Object readMessageMedia(Object rawMsgObj) {
        if (rawMsgObj == null) return null;
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (owner == null) return null;
        return MappedReflect.getObject(owner, "TLRPC$Message", "media");
    }

    public static boolean hasSavableMediaFields(boolean hasPhoto, boolean hasDocument) {
        return hasPhoto || hasDocument;
    }

    public static boolean hasSavableMedia(Object rawMsgObj) {
        Object media = readMessageMedia(rawMsgObj);
        if (media == null) return false;
        boolean hasPhoto = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo") != null;
        boolean hasDocument = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document") != null;
        return hasSavableMediaFields(hasPhoto, hasDocument);
    }

    private static boolean isPhotoOrVideoMedia(Object rawMsgObj) {
        Object media = readMessageMedia(rawMsgObj);
        if (media == null) return false;
        if (MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo") != null) {
            return true;
        }
        Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (doc != null) {
            String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
            if (mime != null && (mime.startsWith("image/") || mime.startsWith("video/"))) {
                return true;
            }
        }
        return false;
    }

    public static MessageFacts buildMessageFacts(Object rawMsgObj, Object chatFrag) {
        if (rawMsgObj == null) return null;
        int account = 0;
        long dialogId = 0L;
        if (chatFrag != null) {
            ChatActivity chat = new ChatActivity(chatFrag);
            account = MessageMenuHooks.resolveAccountSafe(chat.getCurrentAccount(), 0);
            dialogId = chat.getDialogId();
        } else {
            account = MessageMenuHooks.resolveAccountSafe(TranslatorHooks.extractMessageAccount(rawMsgObj), 0);
        }
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (dialogId == 0L) {
            dialogId = MessageObject.resolveDialogId(rawMsgObj, owner);
        }
        int msgId = MessageMenuHooks.resolveMessageId(rawMsgObj);
        boolean service = isServiceMessage(rawMsgObj);
        boolean outgoing = MessageMenuHooks.isOutgoingMessage(rawMsgObj);
        boolean deleted = ShowDeletedMessages.isDeletedMessage(rawMsgObj);
        boolean forwarded = owner != null && MappedReflect.getObject(owner, "TLRPC$Message", "fwd_from") != null;
        int dateSec = owner != null ? MappedReflect.getInt(owner, "TLRPC$Message", "date", 0) : 0;
        String text = MessageObject.extractText(rawMsgObj);
        boolean hasText = !TextUtils.isEmpty(text);
        boolean hasMedia = hasSavableMedia(rawMsgObj);
        boolean photoOrVideo = hasMedia && isPhotoOrVideoMedia(rawMsgObj);

        String msgKey = (dialogId != 0L && msgId > 0) ? (account + ":" + dialogId + ":" + msgId) : null;
        boolean alreadyTranslated = TranslatorHooks.isMessageInlineTranslatedByKey(msgKey, rawMsgObj);
        boolean privacyTranslateOk = TranslatorHooks.preparePrivacySafeState(
                account, dialogId, TranslatorConfig.getState()) != null;
        boolean translateEligible = privacyTranslateOk && BubbleLangDetector.isBubbleTextEligible(text);

        long selfId = 0L;
        try {
            selfId = UserConfig.getInstance(account).getClientUserId();
        } catch (Throwable ignored) {}
        boolean isSaved = selfId != 0L && dialogId == selfId;
        boolean isChannelOrGroup = dialogId < 0L;
        boolean aiAvail = AiMessageMenuHooks.isAiMessageAvailable(rawMsgObj, account, dialogId);
        boolean bookmarked = dialogId != 0L && msgId > 0
                && MessageBookmarksStore.isBookmarked(account, dialogId, msgId);

        return new MessageFacts(
                msgId, dialogId, account,
                service, outgoing, deleted, forwarded,
                hasText, translateEligible, alreadyTranslated,
                hasMedia, photoOrVideo,
                isSaved, isChannelOrGroup,
                dateSec, System.currentTimeMillis() / 1000L,
                aiAvail, bookmarked);
    }

    public static boolean isEligible(ChatGestureAction action, Object rawMsgObj, Object chatFrag) {
        if (action == null || action == ChatGestureAction.DEFAULT || action == ChatGestureAction.NONE) {
            return false;
        }
        MessageFacts facts = buildMessageFacts(rawMsgObj, chatFrag);
        return isActionEligible(action, facts);
    }

    public static BubbleSideButton.ButtonState evaluateSideButton(
            ChatGestureAction action, View cell, Object rawMsgObj, Object chatFrag) {
        if (action == null || action == ChatGestureAction.DEFAULT || action == ChatGestureAction.NONE) {
            return null;
        }
        Object targetMsgObj = action == ChatGestureAction.TRANSLATE
                ? MessageBubblePipeline.resolveAlbumPrimaryTextMessage(cell, rawMsgObj)
                : rawMsgObj;
        MessageFacts facts = buildMessageFacts(targetMsgObj, chatFrag);
        if (!isActionEligible(action, facts)) {
            return null;
        }
        boolean active = (action == ChatGestureAction.BOOKMARK && facts.isBookmarked)
                || (action == ChatGestureAction.TRANSLATE && facts.alreadyTranslated);
        return active ? BubbleSideButton.ButtonState.ACTIVE : BubbleSideButton.ButtonState.IDLE;
    }

    public static void dispatch(ChatGestureAction action, Object chatFrag, View cell, Object rawMsgObj) {
        if (action == null || action == ChatGestureAction.DEFAULT || action == ChatGestureAction.NONE
                || rawMsgObj == null) {
            return;
        }
        try {
            Object targetMsgObj = action == ChatGestureAction.TRANSLATE
                    ? MessageBubblePipeline.resolveAlbumPrimaryTextMessage(cell, rawMsgObj)
                    : rawMsgObj;
            MessageFacts facts = buildMessageFacts(targetMsgObj, chatFrag);
            if (facts == null) return;
            Activity act = Utils.getCurrentActivity();

            if (!isActionEligible(action, facts)) {
                if (action == ChatGestureAction.EDIT) {
                    AndroidHelpers.showToast(act, Translator.get(Keys.ChatGestureEditUnavailable));
                } else if (action == ChatGestureAction.SAVE) {
                    AndroidHelpers.showToast(act, Translator.get(Keys.MsgMenuNoCachedFile));
                } else if (action == ChatGestureAction.AI_ACTIONS
                        && AiConfig.isConfigured()
                        && PrivacyContext.isAiEntryBlocked(facts.account, facts.dialogId)) {
                    AndroidHelpers.showToast(act, Translator.get(Keys.AiCatchupPrivacyBlocked));
                }
                return;
            }

            switch (action) {
                case REPLY:
                    executeNativeOrFailToast(chatFrag, targetMsgObj, NATIVE_OPT_REPLY, act);
                    break;
                case TRANSLATE:
                    if (TranslatorConfig.isBubbleFeatureActive()) {
                        TranslatorHooks.toggleInlineMessageTranslation(cell, targetMsgObj);
                    } else if (AiConfig.isConfigured()) {
                        TranslatorHooks.openDeepTranslateSheet(cell, targetMsgObj);
                    } else {
                        executeNativeOrFailToast(chatFrag, targetMsgObj, NATIVE_OPT_TRANSLATE, act);
                    }
                    break;
                case FORWARD:
                    executeNativeOrFailToast(chatFrag, targetMsgObj, NATIVE_OPT_FORWARD, act);
                    break;
                case FORWARD_NO_QUOTE:
                    MessageMenuHooks.executePackOption(
                            MessageMenuHooks.OPTION_FORWARD_NO_QUOTE,
                            chatFrag, targetMsgObj, facts.account, facts.dialogId);
                    break;
                case COPY:
                    if (chatFrag != null) {
                        MessageMenuHubHooks.executeNativeOption(chatFrag, targetMsgObj, NATIVE_OPT_COPY);
                    } else if (act != null) {
                        String text = MessageObject.extractText(targetMsgObj);
                        if (!TextUtils.isEmpty(text)) {
                            AndroidHelpers.copyToClipboard(act, text);
                            AndroidHelpers.showToast(act, Translator.get(Keys.MsgMenuCopiedToast));
                        }
                    }
                    break;
                case SAVE:
                    executeNativeOrFailToast(
                            chatFrag, targetMsgObj, resolveSaveOptionId(facts.isPhotoOrVideo), act);
                    break;
                case BOOKMARK:
                    MessageMenuHooks.executePackOption(
                            MessageMenuHooks.OPTION_BOOKMARK_MESSAGE,
                            chatFrag, targetMsgObj, facts.account, facts.dialogId);
                    break;
                case DETAILS:
                    MessageMenuHooks.executePackOption(
                            MessageMenuHooks.OPTION_MESSAGE_DETAILS,
                            chatFrag, targetMsgObj, facts.account, facts.dialogId);
                    break;
                case EDIT:
                    executeNativeOrFailToast(chatFrag, targetMsgObj, NATIVE_OPT_EDIT, act);
                    break;
                case DELETE:
                    executeNativeOrFailToast(chatFrag, targetMsgObj, NATIVE_OPT_DELETE, act);
                    break;
                case AI_ACTIONS:
                    AiMessageMenuHooks.openAiActionsForMessage(
                            chatFrag, targetMsgObj, facts.account, facts.dialogId);
                    break;
                case MULTI_ACTION_PICKER:
                    if (act != null && !act.isFinishing()) {
                        showMultiActionPicker(act, chatFrag, cell, targetMsgObj, facts);
                    }
                    break;
                default:
                    break;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void executeNativeOrFailToast(Object chatFrag, Object rawMsgObj, int optionId, Activity act) {
        if (chatFrag == null) {
            AndroidHelpers.showToast(act, Translator.get(Keys.MsgMenuActionFailed));
            return;
        }
        MessageMenuHubHooks.executeNativeOption(chatFrag, rawMsgObj, optionId);
    }

    private static void showMultiActionPicker(
            Activity activity,
            Object chatFrag,
            View cell,
            Object rawMsgObj,
            MessageFacts facts) {
        List<ChatGestureAction> actions = collectPickerActions(facts);
        if (actions.isEmpty()) return;

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        boolean rtl = Translator.isRtl();

        String text = MessageObject.extractText(rawMsgObj);
        String subtitle = null;
        if (!TextUtils.isEmpty(text)) {
            String single = text.replace('\n', ' ').trim();
            subtitle = single.length() > 48 ? single.substring(0, 48) + "\u2026" : single;
        } else if (facts.msgId > 0) {
            subtitle = "#" + facts.msgId;
        }

        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf,
                Translator.get(Keys.ChatGesturePickerTitle),
                subtitle,
                0.76f, 560);
        LinearLayout card = UiSheetComponents.createCard(activity, p);

        final WeakReference<Object> chatRef = new WeakReference<>(chatFrag);
        final WeakReference<View> cellRef = new WeakReference<>(cell);
        final WeakReference<Object> msgRef = new WeakReference<>(rawMsgObj);

        for (int i = 0; i < actions.size(); i++) {
            final ChatGestureAction action = actions.get(i);
            if (i > 0) {
                card.addView(UiSheetComponents.createDivider(activity, p));
            }
            String label = action == ChatGestureAction.BOOKMARK && facts.isBookmarked
                    ? Translator.get(Keys.MsgMenuRemoveBookmark)
                    : Translator.get(action.labelKey);
            boolean danger = action == ChatGestureAction.DELETE;
            LinearLayout row = buildPickerRow(activity, p, mediumTf, rtl, action, label, danger);
            row.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.dismiss();
                Object cf = chatRef.get();
                Object mo = msgRef.get();
                if (mo != null) {
                    dispatch(action, cf, cellRef.get(), mo);
                }
            });
            card.addView(row, UiSheetComponents.matchWrap());
        }

        sheet.content.addView(card, UiSheetComponents.matchWrap());
        sheet.present(p.light);
    }

    private static LinearLayout buildPickerRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            ChatGestureAction action,
            String label,
            boolean danger) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 50));
        row.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 9),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 9));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        int accent = resolveAccentColor(action);
        int badgeSize = UiSheetComponents.dp(activity, 32);
        int badgePad = UiSheetComponents.dp(activity, 7);
        ImageView icon = new ImageView(activity);
        icon.setPadding(badgePad, badgePad, badgePad, badgePad);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(UiSheetComponents.dp(activity, 10f));
        badgeBg.setColor(ContrastGuard.withAlpha(accent, p.light ? 26 : 42));
        icon.setBackground(badgeBg);
        int iconId = TelegramDrawableResolver.resolveDrawableId(activity, resolveIconNames(action));
        if (iconId != 0) {
            Drawable d = activity.getDrawable(iconId);
            if (d != null) {
                Drawable mut = d.mutate();
                mut.setColorFilter(accent, PorterDuff.Mode.SRC_IN);
                icon.setImageDrawable(mut);
            } else {
                icon.setImageDrawable(UiVectorIcons.iconDrawable(resolveVectorIcon(action), accent));
            }
        } else {
            icon.setImageDrawable(UiVectorIcons.iconDrawable(resolveVectorIcon(action), accent));
        }
        row.addView(icon, new LinearLayout.LayoutParams(badgeSize, badgeSize));

        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextColor(danger ? 0xFFE53935 : p.textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tv.setTypeface(mediumTf);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tvLp.setMarginStart(UiSheetComponents.dp(activity, 12));
        row.addView(tv, tvLp);
        return row;
    }

    public static void drawSideButtonIcon(
            Context ctx,
            ChatGestureAction action,
            Canvas canvas,
            float cx,
            float cy,
            float sizePx,
            BubbleSideButton.ButtonState state) {
        int alpha = (state != null && state.loading) ? 115 : 255;
        Drawable d = resolveCachedIcon(ctx, action);
        if (d != null) {
            int half = Math.round(sizePx * 0.5f);
            int l = Math.round(cx) - half;
            int t = Math.round(cy) - half;
            d.setAlpha(alpha);
            d.setBounds(l, t, l + half * 2, t + half * 2);
            d.draw(canvas);
            return;
        }
        FallbackDraw fd = fallbackDraw;
        if (fd == null) {
            fd = new FallbackDraw();
            fallbackDraw = fd;
        }
        float s = sizePx / 24f;
        float ox = cx - sizePx * 0.5f;
        float oy = cy - sizePx * 0.5f;
        fd.paint.setStrokeWidth(Math.max(1.5f, MessageBubblePipeline.dpf(ctx, 1.7f)));
        fd.paint.setAlpha(alpha);
        fd.path.rewind();
        fd.path.moveTo(ox + 6f * s, oy + 7f * s);
        fd.path.lineTo(ox + 18f * s, oy + 7f * s);
        fd.path.moveTo(ox + 6f * s, oy + 12f * s);
        fd.path.lineTo(ox + 18f * s, oy + 12f * s);
        fd.path.moveTo(ox + 6f * s, oy + 17f * s);
        fd.path.lineTo(ox + 14f * s, oy + 17f * s);
        canvas.drawPath(fd.path, fd.paint);
    }

    private static Drawable resolveCachedIcon(Context ctx, ChatGestureAction action) {
        if (ctx == null || action == null) return null;
        if (Boolean.TRUE.equals(ICON_SCANNED.get(action))) {
            return ICON_CACHE.get(action);
        }
        ICON_SCANNED.put(action, Boolean.TRUE);
        try {
            int id = TelegramDrawableResolver.resolveDrawableId(ctx, resolveIconNames(action));
            if (id != 0) {
                Drawable raw = ctx.getDrawable(id);
                if (raw != null) {
                    Drawable mut = raw.mutate();
                    mut.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
                    ICON_CACHE.put(action, mut);
                    return mut;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
