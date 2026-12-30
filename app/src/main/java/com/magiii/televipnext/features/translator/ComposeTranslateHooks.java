package com.magiii.televipnext.features.translator;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.ui.AiLanguagePickerPage;
import com.magiii.televipnext.features.ai.ui.AiModelPickerPage;
import com.magiii.televipnext.features.ai.ui.AiSettingsSheet;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;
import com.magiii.televipnext.features.translator.TranslatorEngine.TranslationResponse;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.ActiveChatTracker;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import com.magiii.televipnext.core.utils.ModuleStorage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Manual composer draft translation ({@code 文·XX} badge in the compose bar + per-chat translation
 * control sheet for incoming/outgoing language and engine overrides).
 */
public final class ComposeTranslateHooks {

    private static final ExecutorService EXECUTOR =
            ModuleStorage.newTimeoutDaemonPool(1, 45L, "tv-compose-tr-");

    private static volatile boolean initialized = false;

    static final int EDIT_TEXT_EMOJI_STYLE_FRAGMENT = 0;
    static final int EDIT_TEXT_EMOJI_STYLE_DIALOG = 1;
    static final int EDIT_TEXT_EMOJI_STYLE_STORY = 2;
    static final int EDIT_TEXT_EMOJI_STYLE_PHOTOVIEWER = 3;
    static final int EDIT_TEXT_EMOJI_STYLE_CALL = 4;

    static final class DraftUndoEntry {
        final String original;
        final String translated;
        final String targetLang;
        final int account;
        final long dialogId;

        DraftUndoEntry(String original, String translated, String targetLang) {
            this(original, translated, targetLang, -1, 0L);
        }

        DraftUndoEntry(String original, String translated, String targetLang, int account, long dialogId) {
            this.original = original;
            this.translated = translated;
            this.targetLang = targetLang;
            this.account = account;
            this.dialogId = dialogId;
        }
    }

    static final class ResolvedComposeContext {
        final Object chatFrag;
        final int account;
        final long dialogId;

        ResolvedComposeContext(Object chatFrag, int account, long dialogId) {
            this.chatFrag = chatFrag;
            this.account = account;
            this.dialogId = dialogId;
        }
    }

    /** Per-editor 1-tap undo buffer keyed weakly by editor instance so caption editors never collide with chat drafts. */
    private static final Map<Object, DraftUndoEntry> LAST_DRAFT_UNDO =
            Collections.synchronizedMap(new WeakHashMap<>());

    static void putDraftUndo(Object editor, DraftUndoEntry entry) {
        if (editor == null || entry == null) return;
        LAST_DRAFT_UNDO.put(editor, entry);
    }

    static DraftUndoEntry getDraftUndo(Object editor) {
        return editor != null ? LAST_DRAFT_UNDO.get(editor) : null;
    }

    static void removeDraftUndo(Object editor) {
        if (editor != null) {
            LAST_DRAFT_UNDO.remove(editor);
        }
    }

    static void clearDraftUndoForTests() {
        LAST_DRAFT_UNDO.clear();
    }

    static boolean isEligibleCaptionEditTextEmoji(
            boolean hasCaptionContainerAncestor,
            boolean isRegisteredChatAttachComment,
            int currentStyle) {
        if (currentStyle == EDIT_TEXT_EMOJI_STYLE_FRAGMENT
                || currentStyle == EDIT_TEXT_EMOJI_STYLE_CALL) {
            return false;
        }
        if (isRegisteredChatAttachComment) {
            return true;
        }
        return hasCaptionContainerAncestor
                && (currentStyle == EDIT_TEXT_EMOJI_STYLE_PHOTOVIEWER || currentStyle < 0);
    }

    static ResolvedComposeContext resolveCaptionContext(
            int containerAccount,
            long containerDialogId,
            Object parentChatFrag,
            int parentFragAccount,
            long parentFragDialogId,
            Object activeChatFrag,
            int activeAccount,
            long activeDialogId,
            int fallbackAccount) {
        if (containerDialogId != 0L) {
            int acc = containerAccount >= 0
                    ? containerAccount
                    : (parentFragAccount >= 0
                            ? parentFragAccount
                            : (activeAccount >= 0 ? activeAccount : fallbackAccount));
            Object frag = parentChatFrag != null
                    ? parentChatFrag
                    : (activeDialogId == containerDialogId ? activeChatFrag : null);
            return new ResolvedComposeContext(frag, acc, containerDialogId);
        }
        if (parentFragDialogId != 0L) {
            int acc = parentFragAccount >= 0
                    ? parentFragAccount
                    : (containerAccount >= 0
                            ? containerAccount
                            : (activeAccount >= 0 ? activeAccount : fallbackAccount));
            return new ResolvedComposeContext(parentChatFrag, acc, parentFragDialogId);
        }
        int acc = activeAccount >= 0
                ? activeAccount
                : (containerAccount >= 0
                        ? containerAccount
                        : (parentFragAccount >= 0 ? parentFragAccount : fallbackAccount));
        return new ResolvedComposeContext(activeChatFrag, acc, activeDialogId);
    }

    static String formatComposeBadgeLabel(String targetLang, boolean undoAvailable) {
        if (undoAvailable) {
            return "\u21A9";
        }
        String normalized = targetLang != null ? targetLang.trim().toUpperCase(Locale.US) : "";
        if (normalized.isEmpty()) {
            normalized = "EN";
        }
        return "\u6587\u00B7" + normalized;
    }

    static boolean isUndoMatchingDraft(DraftUndoEntry entry, String currentText) {
        return entry != null
                && entry.original != null
                && entry.translated != null
                && currentText != null
                && currentText.equals(entry.translated);
    }

    static boolean isUndoMatchingDraft(DraftUndoEntry entry, String currentText, int account, long dialogId) {
        if (!isUndoMatchingDraft(entry, currentText)) return false;
        if (entry.dialogId != 0L && dialogId != 0L && entry.dialogId != dialogId) return false;
        if (entry.account >= 0 && account >= 0 && entry.account != account) return false;
        return true;
    }

    static boolean shouldApplyAsyncDraft(String expectedOriginal, String currentDraft) {
        if (expectedOriginal == null) return false;
        String cur = currentDraft != null ? currentDraft : "";
        return !cur.isEmpty() && cur.equals(expectedOriginal);
    }

    private ComposeTranslateHooks() {}

    public static void invalidateCache() {
        ChatTranslatePrefs.invalidateCache();
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookChatActivityMenu();
            hookCaptionComposeInputs();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String resolveEffectiveOutgoingLang(int account, long dialogId) {
        return ChatTranslatePrefs.resolveOutgoingLang(account, dialogId, TranslatorConfig.getState());
    }

    public static boolean isTranslateDraftAvailable(int account, long dialogId) {
        if (dialogId == 0L) return false;
        State st = TranslatorConfig.getState();
        if (!st.isEngineActive()) return false;
        return TranslatorHooks.preparePrivacySafeState(account, dialogId, st) != null;
    }

    public static void openOutgoingTranslateForChat(Object chatFrag, int account, long dialogId) {
        if (!isTranslateDraftAvailable(account, dialogId)) return;
        ActiveChatTracker.record(chatFrag, account, dialogId);
        MainThread.post(() -> showOutgoingTranslateSheet(chatFrag, account, dialogId));
    }

    // -------------------------------------------------------------------------
    // 1. Compose Translate Button (文A) & active fragment tracking
    // -------------------------------------------------------------------------

    private static void hookChatActivityMenu() {
        ActiveChatTracker.registerCreateViewListener((chatFragRef, account, dialogId) -> {
            State st = TranslatorConfig.getState();
            if (!st.showComposeTranslateButton) {
                return;
            }
            if (TranslatorHooks.preparePrivacySafeState(account, dialogId, st) == null) {
                return;
            }
            Object enterView = MappedReflect.getObject(chatFragRef, "ChatActivity", "chatActivityEnterView");
            if (enterView instanceof View) {
                ((View) enterView).post(() ->
                        attachComposeTranslateButton((View) enterView, null, chatFragRef, account, dialogId, null, false));
            }
        });
    }

    private static final Set<View> CHAT_ATTACH_COMMENT_VIEWS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static void hookCaptionComposeInputs() {
        hookChatAttachAlertConstructors();
        hookEditTextEmojiAttach();
    }

    private static void hookChatAttachAlertConstructors() {
        Class<?> caaCls = ClassLoad.getClass(ClassNames.CHAT_ATTACH_ALERT, Utils.classLoader, false);
        if (caaCls == null) return;
        Constructor<?>[] ctors = caaCls.getDeclaredConstructors();
        if (ctors == null || ctors.length == 0) return;
        BaseMethodHook hook = new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                Object alert = param.thisObject;
                if (alert == null) return;
                registerChatAttachCommentView(
                        MappedReflect.getObject(alert, "ChatAttachAlert", "commentTextView"));
                registerChatAttachCommentView(
                        MappedReflect.getObjectOptional(alert, "ChatAttachAlert", "topCommentTextView"));
            }
        };
        for (Constructor<?> ctor : ctors) {
            HMethod.hookConstructor(ctor, hook);
        }
    }

    private static void registerChatAttachCommentView(Object rawView) {
        if (!(rawView instanceof View)) return;
        View v = (View) rawView;
        CHAT_ATTACH_COMMENT_VIEWS.add(v);
        if (v.isAttachedToWindow()) {
            v.post(() -> maybeAttachCaptionComposeButton(v));
        }
    }

    private static void hookEditTextEmojiAttach() {
        Class<?> eteCls = ClassLoad.getClass(ClassNames.EDIT_TEXT_EMOJI, Utils.classLoader, false);
        if (eteCls == null) return;
        Method onAttach = ReflectHelper.findMethodInHierarchy(eteCls, "onAttachedToWindow");
        if (onAttach == null) return;
        HMethod.hookMethod(onAttach, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof View)) return;
                View eteView = (View) param.thisObject;
                eteView.post(() -> maybeAttachCaptionComposeButton(eteView));
            }
        });
    }

    private static void maybeAttachCaptionComposeButton(View eteView) {
        if (eteView == null) return;
        State st = TranslatorConfig.getState();
        if (st == null || !st.showComposeTranslateButton) return;

        View captionContainer = findCaptionContainerAncestor(eteView);
        boolean isChatAttachComment = CHAT_ATTACH_COMMENT_VIEWS.contains(eteView);
        int currentStyle = MappedReflect.getInt(eteView, "EditTextEmoji", "currentStyle", -1);
        if (!isEligibleCaptionEditTextEmoji(captionContainer != null, isChatAttachComment, currentStyle)) {
            return;
        }

        EditText et = findEditTextForEmojiContainer(eteView);
        if (et == null) return;

        final WeakReference<View> ccvRef = captionContainer != null ? new WeakReference<>(captionContainer) : null;
        final WeakReference<View> eteRef = new WeakReference<>(eteView);
        Supplier<ResolvedComposeContext> contextResolver = () -> resolveLiveCaptionContext(
                ccvRef != null ? ccvRef.get() : null,
                eteRef.get());
        ResolvedComposeContext ctx = contextResolver.get();
        boolean forceDarkBadge = captionContainer != null;
        attachComposeTranslateButton(
                eteView, et, ctx.chatFrag, ctx.account, ctx.dialogId, contextResolver, forceDarkBadge);
    }

    private static View findCaptionContainerAncestor(View view) {
        if (view == null) return null;
        Class<?> ccvCls = ClassLoad.getClass(ClassNames.CAPTION_CONTAINER_VIEW, Utils.classLoader, false);
        if (ccvCls == null) return null;
        ViewParent cur = view.getParent();
        for (int hop = 0; hop < 6 && cur != null; hop++) {
            if (ccvCls.isInstance(cur) && cur instanceof View) {
                return (View) cur;
            }
            cur = cur.getParent();
        }
        return null;
    }

    private static EditText findEditTextForEmojiContainer(View eteView) {
        if (eteView == null) return null;
        Object mappedEt = MappedReflect.getObject(eteView, "EditTextEmoji", "editText");
        if (mappedEt instanceof EditText) {
            return (EditText) mappedEt;
        }
        if (eteView instanceof ViewGroup) {
            return findPrimaryEditText((ViewGroup) eteView);
        }
        return null;
    }

    private static ResolvedComposeContext resolveLiveCaptionContext(View captionContainer, View eteView) {
        int containerAcc = -1;
        long containerDid = 0L;
        if (captionContainer != null) {
            containerAcc = MappedReflect.getInt(captionContainer, "CaptionContainerView", "currentAccount", -1);
            containerDid = MappedReflect.getLong(captionContainer, "CaptionContainerView", "dialogId", 0L);
        }

        Object parentChatFrag = null;
        int parentFragAcc = -1;
        long parentFragDid = 0L;
        if (eteView != null) {
            Object rawFrag = MappedReflect.getObject(eteView, "EditTextEmoji", "parentFragment");
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (rawFrag != null && chatCls != null && chatCls.isInstance(rawFrag)) {
                parentChatFrag = rawFrag;
                try {
                    ChatActivity chat = new ChatActivity(rawFrag);
                    parentFragAcc = chat.getCurrentAccount();
                    parentFragDid = chat.getDialogId();
                } catch (Throwable ignored) {}
            }
        }

        Object activeChatFrag = ActiveChatTracker.getActiveChatFragment();
        int activeAcc = ActiveChatTracker.getActiveAccount();
        long activeDid = ActiveChatTracker.getActiveDialogId();
        int selectedAcc = UserConfig.getSelectedAccount();

        ResolvedComposeContext resolved = resolveCaptionContext(
                containerAcc, containerDid,
                parentChatFrag, parentFragAcc, parentFragDid,
                activeChatFrag, activeAcc, activeDid,
                selectedAcc);
        if (resolved.chatFrag == null && resolved.dialogId != 0L) {
            Object lookedUp = ActiveChatTracker.getChatFragment(resolved.account, resolved.dialogId);
            if (lookedUp != null) {
                return new ResolvedComposeContext(lookedUp, resolved.account, resolved.dialogId);
            }
        }
        return resolved;
    }

    // -------------------------------------------------------------------------
    // 2. In-Chat Translation Control Sheet (Engine + AI Model + Incoming/Outgoing)
    // -------------------------------------------------------------------------

    private static void showOutgoingTranslateSheet(Object chatFrag, int account, long dialogId) {
        showOutgoingTranslateSheet(chatFrag, account, dialogId, null);
    }

    private static void showOutgoingTranslateSheet(
            Object chatFrag, int account, long dialogId, EditText targetEditText) {
        Activity activity = AndroidHelpers.resolveActivityOrCurrent(null);
        if (activity == null) return;
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            String chatTitle = LocalDialogCatalog.resolvePeerTitle(account, dialogId);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.TranslatorChatSheetTitle),
                    chatTitle != null && !chatTitle.isEmpty() ? chatTitle : null,
                    0.86f, 700);

            final ChatTranslatePrefs.Entry draft = ChatTranslatePrefs.get(account, dialogId);
            final boolean localOnly = PrivacyContext.isLocalOnlyRequired(account, dialogId, true);
            int padH = AndroidHelpers.dp(activity, 16);
            final WeakReference<EditText> targetEtRef =
                    targetEditText != null ? new WeakReference<>(targetEditText) : null;

            final Runnable[] syncAllRef = new Runnable[1];
            Runnable persistDraft = () -> {
                ChatTranslatePrefs.save(account, dialogId, draft);
                TranslatorHooks.refreshVisibleBubbleCells();
                refreshComposerBadgeForDialog(account, dialogId);
                if (targetEtRef != null) {
                    refreshComposerBadgeForEditText(targetEtRef.get(), account, dialogId);
                }
                if (syncAllRef[0] != null) syncAllRef[0].run();
            };

            // Card 1: Per-Chat Translation Engine & AI Model
            LinearLayout engineCard = UiSheetComponents.createCard(activity, p);
            engineCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorSectionProvider),
                    Color.rgb(59, 130, 246), UiVectorIcons.ICON_SPARKLES));

            String[] provIds = new String[TranslatorConfig.ALL_PROVIDERS.length + 1];
            provIds[0] = "";
            System.arraycopy(TranslatorConfig.ALL_PROVIDERS, 0, provIds, 1, TranslatorConfig.ALL_PROVIDERS.length);

            UiWrapFlowLayout provGroup = new UiWrapFlowLayout(activity, 7f, 7f, rtl);
            List<TextView> provChips = new ArrayList<>(provIds.length);
            for (String provId : provIds) {
                TextView chip = UiSheetComponents.createSelectChip(activity, p, mediumTf, "", false);
                provChips.add(chip);
                chip.setOnClickListener(v -> {
                    draft.provider = provId;
                    persistDraft.run();
                });
                provGroup.addView(chip);
            }
            LinearLayout.LayoutParams pgLp = UiSheetComponents.matchWrap();
            pgLp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 12));
            engineCard.addView(provGroup, pgLp);

            LinearLayout aiModelWrap = new LinearLayout(activity);
            aiModelWrap.setOrientation(LinearLayout.VERTICAL);
            TextView aiModelVal = UiSheetComponents.addValueRow(
                    activity, p, mediumTf, rtl, aiModelWrap,
                    Translator.get(Keys.AiPickModelTitle),
                    Translator.get(Keys.AiSlotTranslateDesc),
                    "",
                    () -> {
                        if (!AiConfig.isConfigured()) {
                            AiSettingsSheet.show(activity, p, () -> {
                                if (syncAllRef[0] != null) syncAllRef[0].run();
                            });
                            return;
                        }
                        AiModelPickerPage.push(
                                activity, sheet, p, mediumTf, rtl,
                                Translator.get(Keys.AiPickModelTitle),
                                draft.getAiModelRef(),
                                Translator.get(Keys.AiInheritDefault),
                                true, localOnly,
                                picked -> {
                                    draft.setAiModelRef(picked);
                                    persistDraft.run();
                                });
                    },
                    true);
            engineCard.addView(aiModelWrap, UiSheetComponents.matchWrap());
            sheet.content.addView(engineCard, UiSheetComponents.matchWrap());

            // Card 2: Incoming Reading Language (Quick Bubble 文A, Chat Translate, Deep AI Translate)
            LinearLayout inLangCard = UiSheetComponents.createCard(activity, p);
            inLangCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorChatIncomingLang),
                    Color.rgb(16, 185, 129), UiVectorIcons.ICON_LANGUAGE));

            UiWrapFlowLayout inLangGroup = new UiWrapFlowLayout(activity, 7f, 7f, rtl);
            LinearLayout.LayoutParams ilp = UiSheetComponents.matchWrap();
            ilp.setMargins(padH, AndroidHelpers.dp(activity, 4), padH, AndroidHelpers.dp(activity, 14));
            inLangCard.addView(inLangGroup, ilp);
            sheet.content.addView(inLangCard, UiSheetComponents.topMarginLp(activity, 10));

            // Card 3: Outgoing Draft Translate & Language
            LinearLayout draftCard = UiSheetComponents.createCard(activity, p);
            draftCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.TranslatorBeforeSend),
                    Color.rgb(120, 92, 246), UiVectorIcons.ICON_MESSAGES));

            EditText initialEt = targetEditText != null
                    ? targetEditText
                    : findComposerEditTextForFragment(chatFrag);
            if (initialEt == null) initialEt = findComposerEditText(account, dialogId);
            Editable initialEditable = initialEt != null ? initialEt.getText() : null;
            String initialDraft = initialEditable != null ? initialEditable.toString() : "";
            final int[] capturedRange = initialEt != null
                    ? normalizeSelectionRange(initialDraft, initialEt.getSelectionStart(), initialEt.getSelectionEnd())
                    : null;
            final String draftActionKey = capturedRange != null
                    ? Keys.TranslatorBeforeSendSelection
                    : Keys.TranslatorBeforeSendDraft;

            TextView draftRow = UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, draftCard,
                    "", p.tokens.accentText, true, () -> {
                        EditText et = targetEtRef != null ? targetEtRef.get() : null;
                        if (et == null) et = findComposerEditTextForFragment(chatFrag);
                        if (et == null) et = findComposerEditText(account, dialogId);
                        Editable editable = et != null ? et.getText() : null;
                        String currentText = editable != null ? editable.toString() : "";
                        if (currentText.trim().isEmpty()) {
                            showShortToast(Translator.get(Keys.TranslatorBeforeSendEmpty));
                            return;
                        }
                        String targetOut = ChatTranslatePrefs.resolveOutgoingLang(
                                account, dialogId, TranslatorConfig.getState());
                        translateDraftInPlace(et, account, dialogId, targetOut,
                                capturedRange, sheet::dismiss, null);
                    });

            DraftUndoEntry sheetUndo = getDraftUndo(initialEt);
            if (initialEt != null && isUndoMatchingDraft(sheetUndo, initialDraft, account, dialogId)) {
                final EditText undoEt = initialEt;
                UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, draftCard,
                        Translator.get(Keys.TranslatorBeforeSendUndo),
                        p.tokens.accentText, true, () -> {
                            removeDraftUndo(undoEt);
                            setComposerTextClamped(undoEt, sheetUndo.original);
                            refreshComposerBadgeForEditText(undoEt, account, dialogId);
                            showShortToast(Translator.get(Keys.TranslatorBeforeSendRestored));
                            sheet.dismiss();
                        });
            }

            draftCard.addView(UiSheetComponents.createDivider(activity, p));
            UiWrapFlowLayout outLangGroup = new UiWrapFlowLayout(activity, 7f, 7f, rtl);
            LinearLayout.LayoutParams olp = UiSheetComponents.matchWrap();
            olp.setMargins(padH, AndroidHelpers.dp(activity, 10), padH, AndroidHelpers.dp(activity, 14));
            draftCard.addView(outLangGroup, olp);
            sheet.content.addView(draftCard, UiSheetComponents.topMarginLp(activity, 10));

            // Bottom quick action bar: Reset this chat / Promote to all chats
            LinearLayout footerRow = new LinearLayout(activity);
            footerRow.setOrientation(LinearLayout.HORIZONTAL);
            footerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

            TextView resetBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.TranslatorChatResetDefault),
                    UiSheetComponents.BUTTON_SECONDARY);
            resetBtn.setOnClickListener(v -> {
                draft.lang = "";
                draft.inLang = "";
                draft.provider = "";
                draft.setAiModelRef(null);
                persistDraft.run();
                sheet.showToast(Translator.get(Keys.TranslatorChatResetToast), false);
            });

            TextView saveGlobalBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.TranslatorChatSaveDefault),
                    UiSheetComponents.BUTTON_ACCENT_SOFT);
            saveGlobalBtn.setOnClickListener(v -> {
                State nextGlobal = TranslatorConfig.getMutableCopy();
                if (!draft.provider.isEmpty()) {
                    nextGlobal.provider = draft.provider;
                }
                if (!draft.inLang.isEmpty()) {
                    nextGlobal.targetLangOverride = draft.inLang;
                }
                if (!draft.lang.isEmpty()) {
                    nextGlobal.outgoingTargetLang = draft.lang;
                }
                TranslatorConfig.saveState(nextGlobal);
                AiModelRef ref = draft.getAiModelRef();
                if (ref != null) {
                    AiConfig.update(st -> st.taskRoutes.put(AiTaskSlot.FAST_TRANSLATE.id, ref));
                }
                draft.provider = "";
                draft.inLang = "";
                draft.lang = "";
                draft.setAiModelRef(null);
                persistDraft.run();
                sheet.showToast(Translator.get(Keys.TranslatorChatSavedDefaultToast), false);
            });

            LinearLayout.LayoutParams f1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            f1.rightMargin = AndroidHelpers.dp(activity, 8);
            LinearLayout.LayoutParams f2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                footerRow.addView(saveGlobalBtn, f1);
                footerRow.addView(resetBtn, f2);
            } else {
                footerRow.addView(resetBtn, f1);
                footerRow.addView(saveGlobalBtn, f2);
            }
            sheet.content.addView(footerRow, UiSheetComponents.topMarginLp(activity, 12));

            syncAllRef[0] = () -> {
                State globalSt = TranslatorConfig.getState();
                String globalProvShort = TranslatorConfig.getProviderShortName(globalSt.provider);
                for (int i = 0; i < provIds.length; i++) {
                    String pid = provIds[i];
                    String label = pid.isEmpty()
                            ? (Translator.get(Keys.AiInheritDefault) + " (" + globalProvShort + ")")
                            : TranslatorConfig.getProviderShortName(pid);
                    TextView ch = provChips.get(i);
                    ch.setText(label);
                    UiSheetComponents.styleSelectChip(activity, p, mediumTf, ch, pid.equals(draft.provider));
                }

                String effectiveProv = draft.provider.isEmpty() ? globalSt.provider : draft.provider;
                boolean showAiModel = TranslatorConfig.PROVIDER_AI.equals(effectiveProv);
                aiModelWrap.setVisibility(showAiModel ? View.VISIBLE : View.GONE);
                AiModelRef ref = draft.getAiModelRef();
                AiResolvedModel explicit = ref != null ? AiConfig.getState().resolveRef(ref) : null;
                if (explicit != null && explicit.isReady()) {
                    aiModelVal.setText(explicit.getModelDisplayName());
                } else {
                    AiResolvedModel slotDef = AiConfig.resolveModel(AiTaskSlot.FAST_TRANSLATE);
                    aiModelVal.setText(slotDef != null && slotDef.isReady()
                            ? Translator.get(Keys.AiInheritDefault) + " (" + slotDef.getModelDisplayName() + ")"
                            : Translator.get(Keys.AiStatusUnconfigured));
                }

                String uiLangCode = Translator.getCurrentLangCode();
                String deviceLangCode = Locale.getDefault().getLanguage();

                String globalInLbl = TranslatorConfig.getTargetLangLabel(
                        globalSt.targetLangOverride, Translator.get(Keys.TranslatorTargetLangAuto));
                inLangGroup.removeAllViews();
                TextView inDefaultChip = UiSheetComponents.createSelectChip(
                        activity, p, mediumTf,
                        Translator.get(Keys.AiInheritDefault) + " (" + globalInLbl + ")",
                        draft.inLang.isEmpty());
                inDefaultChip.setOnClickListener(v -> {
                    draft.inLang = "";
                    persistDraft.run();
                });
                inLangGroup.addView(inDefaultChip);

                List<String> inQuickCodes = TargetLanguageCatalog.resolveQuickLangCodes(
                        globalSt.recentTargetLangs, uiLangCode, deviceLangCode,
                        globalSt.targetLangOverride, draft.inLang,
                        TargetLanguageCatalog.DEFAULT_MAX_QUICK_CHIPS);
                String canonicalIn = TargetLanguageCatalog.canonicalizeCode(draft.inLang);
                for (String code : inQuickCodes) {
                    boolean sel = !canonicalIn.isEmpty() && code.equalsIgnoreCase(canonicalIn);
                    TextView ch = UiSheetComponents.createSelectChip(
                            activity, p, mediumTf, TranslatorConfig.getTargetLangLabel(code, code), sel);
                    ch.setOnClickListener(v -> {
                        draft.inLang = code;
                        TranslatorConfig.recordRecentTargetLang(code);
                        persistDraft.run();
                    });
                    inLangGroup.addView(ch);
                }
                TextView inMoreChip = UiSheetComponents.createSelectChip(
                        activity, p, mediumTf, Translator.get(Keys.AiContextCustomCount) + " \u25BE", false);
                inMoreChip.setOnClickListener(v -> AiLanguagePickerPage.push(
                        activity, sheet, p, mediumTf, rtl,
                        Translator.get(Keys.TranslatorChatIncomingLang),
                        draft.inLang,
                        Translator.get(Keys.TranslatorTargetLangAuto),
                        picked -> {
                            draft.inLang = picked != null ? picked : "";
                            persistDraft.run();
                        }));
                inLangGroup.addView(inMoreChip);

                String globalOutCode = TranslatorConfig.resolveDefaultOutgoingLang(globalSt);
                String globalOutLbl = TranslatorConfig.getTargetLangLabel(globalOutCode, globalOutCode);
                String effOut = ChatTranslatePrefs.resolveOutgoingLang(account, dialogId, globalSt);
                draftRow.setText(Translator.get(Keys.CommonLabelParen,
                        Translator.get(draftActionKey), effOut.toUpperCase(Locale.US)));
                outLangGroup.removeAllViews();
                TextView outDefaultChip = UiSheetComponents.createSelectChip(
                        activity, p, mediumTf,
                        Translator.get(Keys.AiInheritDefault) + " (" + globalOutLbl + ")",
                        draft.lang.isEmpty());
                outDefaultChip.setOnClickListener(v -> {
                    draft.lang = "";
                    persistDraft.run();
                });
                outLangGroup.addView(outDefaultChip);
                List<String> outQuickCodes = TargetLanguageCatalog.resolveQuickLangCodes(
                        globalSt.recentTargetLangs, uiLangCode, deviceLangCode,
                        globalOutCode, effOut,
                        TargetLanguageCatalog.DEFAULT_MAX_QUICK_CHIPS);
                String canonicalOut = TargetLanguageCatalog.canonicalizeCode(draft.lang);
                for (String code : outQuickCodes) {
                    boolean sel = !draft.lang.isEmpty() && !canonicalOut.isEmpty() && code.equalsIgnoreCase(canonicalOut);
                    TextView ch = UiSheetComponents.createSelectChip(
                            activity, p, mediumTf, TranslatorConfig.getTargetLangLabel(code, code), sel);
                    ch.setOnClickListener(v -> {
                        draft.lang = code;
                        TranslatorConfig.recordRecentTargetLang(code);
                        persistDraft.run();
                    });
                    outLangGroup.addView(ch);
                }
                TextView outMoreChip = UiSheetComponents.createSelectChip(
                        activity, p, mediumTf, Translator.get(Keys.AiContextCustomCount) + " \u25BE", false);
                outMoreChip.setOnClickListener(v -> AiLanguagePickerPage.push(
                        activity, sheet, p, mediumTf, rtl,
                        Translator.get(Keys.TranslatorBeforeSendLang),
                        draft.lang,
                        Translator.get(Keys.AiInheritDefault),
                        picked -> {
                            draft.lang = picked != null ? picked : "";
                            persistDraft.run();
                        }));
                outLangGroup.addView(outMoreChip);

                boolean hasAnyOverride = !draft.isEmpty();
                resetBtn.setEnabled(hasAnyOverride);
                resetBtn.setAlpha(hasAnyOverride ? 1f : 0.45f);
                boolean canPromote = !draft.isEmpty();
                saveGlobalBtn.setEnabled(canPromote);
                saveGlobalBtn.setAlpha(canPromote ? 1f : 0.45f);
            };
            syncAllRef[0].run();

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // Composer EditText lookup (R8-proof DFS over ChatActivity#chatActivityEnterView)
    // -------------------------------------------------------------------------

    private static void setComposerTextClamped(EditText editText, String text) {
        if (editText == null || text == null) return;
        setComposerTextWithCaret(editText, text, text.length());
    }

    private static void setComposerTextWithCaret(EditText editText, String text, int caretPos) {
        if (editText == null || text == null) return;
        editText.setText(text);
        Editable cur = editText.getText();
        int actualLen = cur != null ? cur.length() : 0;
        int safeCaret = Math.max(0, Math.min(Math.min(caretPos, text.length()), actualLen));
        editText.setSelection(safeCaret);
    }

    public static EditText findComposerEditText(long dialogId) {
        return findComposerEditText(UserConfig.getSelectedAccount(), dialogId);
    }

    public static EditText findComposerEditText(int account, long dialogId) {
        Object chatFrag = ActiveChatTracker.getChatFragment(account, dialogId);
        return findComposerEditTextForFragment(chatFrag);
    }

    /**
     * Merges dictated or appended text onto an existing draft while preserving prior content.
     */
    public static String mergeDraftForAppend(String existing, String appended) {
        String cleanAppend = appended != null ? appended.trim() : "";
        if (cleanAppend.isEmpty()) return existing != null ? existing : "";
        if (existing == null || existing.isEmpty()) return cleanAppend;
        char last = existing.charAt(existing.length() - 1);
        if (Character.isWhitespace(last)) {
            return existing + cleanAppend;
        }
        return existing + " " + cleanAppend;
    }

    /**
     * Appends {@code text} to the live Telegram composer for {@code chatFrag} / {@code dialogId},
     * preserving existing draft content and moving the caret to the end.
     */
    public static void appendIntoComposer(Object chatFrag, long dialogId, String text) {
        if (text == null || text.trim().isEmpty()) return;
        MainThread.post(() -> {
            try {
                EditText et = chatFrag != null ? findComposerEditTextForFragment(chatFrag) : null;
                if (et == null && dialogId != 0L) {
                    et = findComposerEditText(dialogId);
                }
                if (et == null) {
                    Object lastChat = ActiveChatTracker.getChatFragmentForDialog(dialogId);
                    if (lastChat != null) {
                        et = findComposerEditTextForFragment(lastChat);
                    }
                }
                if (et != null) {
                    Editable cur = et.getText();
                    String merged = mergeDraftForAppend(cur != null ? cur.toString() : "", text);
                    setComposerTextClamped(et, merged);
                    et.requestFocus();
                } else {
                    Context ctx = Utils.getCurrentActivity();
                    if (ctx != null) {
                        AndroidHelpers.copyToClipboard(ctx, "TeleVip Next AI", text.trim());
                        AndroidHelpers.showToast(ctx, Translator.get(Keys.AiCopied));
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    /**
     * Inserts {@code text} into the live Telegram composer for {@code chatFrag} / {@code dialogId},
     * falling back to copying the text to clipboard with a confirmation toast when no composer is active.
     */
    public static void insertIntoComposer(Object chatFrag, long dialogId, String text) {
        if (text == null || text.isEmpty()) return;
        MainThread.post(() -> {
            try {
                EditText et = chatFrag != null ? findComposerEditTextForFragment(chatFrag) : null;
                if (et == null && dialogId != 0L) {
                    et = findComposerEditText(dialogId);
                }
                if (et == null) {
                    Object lastChat = ActiveChatTracker.getChatFragmentForDialog(dialogId);
                    if (lastChat != null) {
                        et = findComposerEditTextForFragment(lastChat);
                    }
                }
                if (et != null) {
                    setComposerTextClamped(et, text);
                    et.requestFocus();
                } else {
                    Context ctx = Utils.getCurrentActivity();
                    if (ctx != null) {
                        AndroidHelpers.copyToClipboard(ctx, "TeleVip Next AI", text);
                        AndroidHelpers.showToast(ctx, Translator.get(Keys.AiCopied));
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static final String TAG_COMPOSE_TR_BTN = "tv_compose_translate_btn";
    private static final Set<EditText> WATCHED_EDIT_TEXTS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Map<EditText, Integer> BASE_EDIT_TEXT_PAD_END =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EditText, Integer> LAST_APPLIED_PAD_END =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<View> WATCHED_LAYOUT_VIEWS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Map<ViewGroup, ComposerBinding> COMPOSER_BINDINGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EditText, WeakReference<ViewGroup>> EDIT_TO_PARENT =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final class ComposerBinding {
        volatile int account;
        volatile long dialogId;
        volatile WeakReference<Object> chatFragRef;
        volatile Supplier<ResolvedComposeContext> contextResolver;
        volatile boolean forceDarkBadge;
        volatile boolean translating;
        final WeakReference<TextView> btnRef;
        final WeakReference<EditText> etRef;
        final WeakReference<ViewGroup> parentRef;
        final AtomicBoolean pendingSync = new AtomicBoolean(false);
        final int btnMinW;
        final int btnH;
        final int fallbackBottomMargin;
        final int maxRowHeightPx;
        final int textGapPx;
        final int idleGapPx;
        final Runnable syncLayout;
        private final ViewTreeObserver.OnPreDrawListener preDrawListener = this::onParentPreDraw;
        private final View.OnAttachStateChangeListener attachStateListener;
        private WeakReference<ViewTreeObserver> registeredVtoRef;
        private boolean preDrawRegistered;
        private boolean attachListenerRegistered;
        private boolean lastUndoStyle;
        private boolean lastLightTheme = Theme.isLight();
        private boolean styledInitialized;

        ComposerBinding(
                Object chatFrag,
                int account,
                long dialogId,
                Supplier<ResolvedComposeContext> contextResolver,
                boolean forceDarkBadge,
                TextView btn,
                EditText et,
                ViewGroup parent,
                int btnMinW,
                int btnH,
                int fallbackBottomMargin,
                int maxRowHeightPx,
                int textGapPx,
                int idleGapPx) {
            this.chatFragRef = new WeakReference<>(chatFrag);
            this.account = account;
            this.dialogId = dialogId;
            this.contextResolver = contextResolver;
            this.forceDarkBadge = forceDarkBadge;
            this.btnRef = new WeakReference<>(btn);
            this.etRef = new WeakReference<>(et);
            this.parentRef = new WeakReference<>(parent);
            this.btnMinW = btnMinW;
            this.btnH = btnH;
            this.fallbackBottomMargin = fallbackBottomMargin;
            this.maxRowHeightPx = maxRowHeightPx;
            this.textGapPx = textGapPx;
            this.idleGapPx = idleGapPx;
            this.syncLayout = this::performSyncLayout;
            this.attachStateListener = new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    requestSync();
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    detachPreDrawListener();
                }
            };
        }

        void refreshDynamicContext() {
            Supplier<ResolvedComposeContext> resolver = contextResolver;
            if (resolver == null) return;
            try {
                ResolvedComposeContext resolved = resolver.get();
                if (resolved != null) {
                    this.account = resolved.account;
                    this.dialogId = resolved.dialogId;
                    this.chatFragRef = new WeakReference<>(resolved.chatFrag);
                }
            } catch (Throwable ignored) {}
        }

        void ensureAttachListenerAttached(ViewGroup parent) {
            if (!attachListenerRegistered && parent instanceof FrameLayout) {
                parent.addOnAttachStateChangeListener(attachStateListener);
                attachListenerRegistered = true;
            }
        }

        private void ensurePreDrawListenerAttached(ViewGroup parent) {
            ViewTreeObserver currentVto = parent.getViewTreeObserver();
            if (currentVto == null || !currentVto.isAlive()) {
                return;
            }
            if (preDrawRegistered && registeredVtoRef != null && registeredVtoRef.get() == currentVto) {
                return;
            }
            if (preDrawRegistered) {
                detachPreDrawListener();
            }
            currentVto.addOnPreDrawListener(preDrawListener);
            registeredVtoRef = new WeakReference<>(currentVto);
            preDrawRegistered = true;
        }

        private void detachPreDrawListener() {
            if (!preDrawRegistered) {
                registeredVtoRef = null;
                return;
            }
            ViewTreeObserver storedVto = registeredVtoRef != null ? registeredVtoRef.get() : null;
            if (storedVto != null && storedVto.isAlive()) {
                storedVto.removeOnPreDrawListener(preDrawListener);
            }
            ViewGroup p = parent();
            if (p != null) {
                ViewTreeObserver currentVto = p.getViewTreeObserver();
                if (currentVto != null && currentVto.isAlive() && currentVto != storedVto) {
                    currentVto.removeOnPreDrawListener(preDrawListener);
                }
            }
            registeredVtoRef = null;
            preDrawRegistered = false;
        }

        void detachAllListeners() {
            detachPreDrawListener();
            if (attachListenerRegistered) {
                ViewGroup p = parent();
                if (p != null) {
                    p.removeOnAttachStateChangeListener(attachStateListener);
                }
                attachListenerRegistered = false;
            }
        }

        private boolean onParentPreDraw() {
            TextView btn = btn();
            EditText et = et();
            ViewGroup parent = parent();
            if (btn == null
                    || et == null
                    || parent == null
                    || btn.getVisibility() != View.VISIBLE
                    || !(parent instanceof FrameLayout)
                    || !(btn.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
                detachPreDrawListener();
                return true;
            }
            FrameLayout.LayoutParams btnLp = (FrameLayout.LayoutParams) btn.getLayoutParams();
            int etEdgeGapPx = measureEditTextEdgeGapPx(parent, et);
            int desiredMarginEnd = computeComposeButtonMarginEnd(
                    measureTrailingSiblingsExtentPx(parent, et, btn), etEdgeGapPx, idleGapPx);
            int desiredBottomMargin = computeComposeButtonBottomMargin(
                    measureComposerRowHeightPx(parent, et, btn, maxRowHeightPx), btnH, fallbackBottomMargin);
            if (needsMarginSync(btnLp.getMarginEnd(), btnLp.bottomMargin, desiredMarginEnd, desiredBottomMargin)) {
                requestSync();
            }
            return true;
        }

        TextView btn() {
            return btnRef.get();
        }

        EditText et() {
            return etRef.get();
        }

        ViewGroup parent() {
            return parentRef.get();
        }

        private int measureOrGetButtonWidth(TextView btn, boolean labelChanged) {
            if (!labelChanged) {
                int w = btn.getWidth();
                if (w > 0) return w;
            }
            btn.measure(
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(btnH, View.MeasureSpec.EXACTLY));
            return Math.max(btnMinW, btn.getMeasuredWidth());
        }

        private void applyBadgeVisuals(TextView btn, boolean undoAvail, String targetLang) {
            boolean labelChanged = false;
            if (!translating) {
                String wantLabel = formatComposeBadgeLabel(targetLang, undoAvail);
                CharSequence curLabel = btn.getText();
                if (curLabel == null || !wantLabel.contentEquals(curLabel)) {
                    btn.setText(wantLabel);
                    labelChanged = true;
                }
            }
            boolean isLight = !forceDarkBadge && Theme.isLight();
            if (!styledInitialized || lastUndoStyle != undoAvail || lastLightTheme != isLight) {
                styledInitialized = true;
                lastUndoStyle = undoAvail;
                lastLightTheme = isLight;
                styleComposeBadgeButton(btn, isLight, undoAvail);
            }
            if (labelChanged) {
                btn.requestLayout();
            }
        }

        private void performSyncLayout() {
            pendingSync.set(false);
            TextView btn = btn();
            EditText et = et();
            ViewGroup parent = parent();
            if (btn == null || et == null || parent == null) return;

            refreshDynamicContext();
            State curState = TranslatorConfig.getState();
            boolean allowed = curState.showComposeTranslateButton
                    && TranslatorHooks.preparePrivacySafeState(account, dialogId, curState) != null;
            Editable editable = et.getText();
            String currentText = editable != null ? editable.toString() : "";
            boolean show = allowed && !currentText.trim().isEmpty();

            boolean undoAvail = false;
            boolean labelChanged = false;
            if (show && !translating) {
                DraftUndoEntry undoEntry = getDraftUndo(et);
                undoAvail = isUndoMatchingDraft(undoEntry, currentText, account, dialogId);
                CharSequence beforeLabel = btn.getText();
                applyBadgeVisuals(btn, undoAvail, resolveEffectiveOutgoingLang(account, dialogId));
                CharSequence afterLabel = btn.getText();
                labelChanged = beforeLabel == null || !beforeLabel.equals(afterLabel);
            } else if (show) {
                applyBadgeVisuals(btn, false, resolveEffectiveOutgoingLang(account, dialogId));
            }

            int targetVis = show ? View.VISIBLE : View.GONE;
            if (btn.getVisibility() != targetVis) {
                btn.setVisibility(targetVis);
            }
            if (parent instanceof FrameLayout && btn.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams btnLp = (FrameLayout.LayoutParams) btn.getLayoutParams();
                int etEdgeGapPx = measureEditTextEdgeGapPx(parent, et);
                int desiredMarginEnd = computeComposeButtonMarginEnd(
                        measureTrailingSiblingsExtentPx(parent, et, btn), etEdgeGapPx, idleGapPx);
                int desiredBottomMargin = computeComposeButtonBottomMargin(
                        measureComposerRowHeightPx(parent, et, btn, maxRowHeightPx), btnH, fallbackBottomMargin);
                if (needsMarginSync(btnLp.getMarginEnd(), btnLp.bottomMargin, desiredMarginEnd, desiredBottomMargin)) {
                    btnLp.setMarginEnd(desiredMarginEnd);
                    btnLp.bottomMargin = desiredBottomMargin;
                    btn.setLayoutParams(btnLp);
                }

                int currentPadEnd = et.getPaddingEnd();
                Integer lastApplied = LAST_APPLIED_PAD_END.get(et);
                if (lastApplied == null || lastApplied != currentPadEnd) {
                    BASE_EDIT_TEXT_PAD_END.put(et, currentPadEnd);
                }
                Integer savedPad = BASE_EDIT_TEXT_PAD_END.get(et);
                int basePadEnd = savedPad != null ? savedPad : currentPadEnd;

                int liveBtnW = show ? measureOrGetButtonWidth(btn, labelChanged) : btnMinW;
                int desiredPadEnd = computeEditTextPaddingEnd(
                        basePadEnd, etEdgeGapPx, desiredMarginEnd, liveBtnW, textGapPx, show);
                if (show) {
                    if (currentPadEnd != desiredPadEnd) {
                        et.setPaddingRelative(
                                et.getPaddingStart(), et.getPaddingTop(), desiredPadEnd, et.getPaddingBottom());
                    }
                    LAST_APPLIED_PAD_END.put(et, desiredPadEnd);
                } else {
                    if (lastApplied != null && currentPadEnd == lastApplied && currentPadEnd != basePadEnd) {
                        et.setPaddingRelative(
                                et.getPaddingStart(), et.getPaddingTop(), basePadEnd, et.getPaddingBottom());
                    }
                    LAST_APPLIED_PAD_END.remove(et);
                }

                if (show && parent.isAttachedToWindow()) {
                    ensurePreDrawListenerAttached(parent);
                } else {
                    detachPreDrawListener();
                }
            }
        }

        void requestSync() {
            ViewGroup p = parent();
            if (p != null && pendingSync.compareAndSet(false, true)) {
                p.post(syncLayout);
            }
        }
    }

    private static final View.OnLayoutChangeListener SHARED_LAYOUT_LISTENER =
            (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (left == oldLeft && top == oldTop && right == oldRight && bottom == oldBottom) {
                    return;
                }
                ComposerBinding b = COMPOSER_BINDINGS.get(v);
                if (b == null && v.getParent() instanceof ViewGroup) {
                    b = COMPOSER_BINDINGS.get(v.getParent());
                }
                if (b != null) {
                    b.requestSync();
                }
            };

    private static int measureEditTextEdgeGapPx(ViewGroup parent, EditText et) {
        boolean rtl = parent.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        if (et.getWidth() > 0 && parent.getWidth() > 0) {
            return !rtl
                    ? Math.max(0, parent.getWidth() - et.getRight())
                    : Math.max(0, et.getLeft());
        }
        ViewGroup.LayoutParams rawEtLp = et.getLayoutParams();
        if (rawEtLp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) rawEtLp;
            return Math.max(0, mlp.isMarginRelative()
                    ? mlp.getMarginEnd()
                    : (rtl ? mlp.leftMargin : mlp.rightMargin));
        }
        return 0;
    }

    static int computeComposeButtonMarginEnd(int maxTrailingOccupiedPx, int idleGapPx) {
        return computeComposeButtonMarginEnd(maxTrailingOccupiedPx, 0, idleGapPx);
    }

    static int computeComposeButtonMarginEnd(int maxTrailingOccupiedPx, int etEdgeGapPx, int idleGapPx) {
        int trailing = Math.max(0, maxTrailingOccupiedPx);
        int edgeGap = Math.max(0, etEdgeGapPx);
        int idle = Math.max(0, idleGapPx);
        int base = trailing > 0 ? trailing : idle;
        if (edgeGap > base) {
            return edgeGap + idle;
        }
        return base;
    }

    static int computeComposeButtonBottomMargin(int referenceRowHeightPx, int btnHeightPx, int fallbackMarginPx) {
        if (referenceRowHeightPx <= btnHeightPx || referenceRowHeightPx <= 0) {
            return Math.max(0, fallbackMarginPx);
        }
        return Math.max(0, (referenceRowHeightPx - btnHeightPx) / 2);
    }

    static int computeEditTextPaddingEnd(
            int basePadEndPx,
            int etMarginEndPx,
            int btnMarginEndPx,
            int btnWidthPx,
            int textGapPx,
            boolean btnVisible) {
        if (!btnVisible) {
            return Math.max(0, basePadEndPx);
        }
        int requiredFromParentEnd = Math.max(0, btnMarginEndPx) + Math.max(0, btnWidthPx) + Math.max(0, textGapPx);
        int neededPadding = requiredFromParentEnd - Math.max(0, etMarginEndPx);
        return Math.max(Math.max(0, basePadEndPx), neededPadding);
    }

    private static int measureComposerRowHeightPx(ViewGroup parent, EditText et, View btn, int maxRowHeightPx) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View sibling = parent.getChildAt(i);
            if (sibling == et || sibling == btn) continue;
            if (sibling.getVisibility() == View.VISIBLE) {
                int h = sibling.getHeight();
                if (h > 0 && h <= maxRowHeightPx) {
                    return h;
                }
            }
        }
        int parentH = parent.getHeight();
        return parentH > 0 ? Math.min(parentH, maxRowHeightPx) : 0;
    }

    static boolean needsMarginSync(
            int currentMarginEnd,
            int currentBottomMargin,
            int desiredMarginEnd,
            int desiredBottomMargin) {
        return currentMarginEnd != desiredMarginEnd || currentBottomMargin != desiredBottomMargin;
    }

    static int computeSiblingTrailingExtentPx(
            int parentWidth,
            boolean rtl,
            int siblingLeft,
            int siblingRight,
            int siblingWidth,
            float translationX,
            float scaleX,
            float scaleY,
            float pivotX,
            float alpha) {
        if (parentWidth <= 0 || siblingWidth <= 0 || alpha <= 0.05f || scaleX <= 0.05f || scaleY <= 0.05f) {
            return 0;
        }
        int fullThreshold = (parentWidth * 2) / 3;
        if (siblingWidth >= fullThreshold) {
            return 0;
        }
        int halfParent = parentWidth / 2;
        float clampedScaleX = Math.min(1f, scaleX);
        float clampedPivotX = Math.max(0f, Math.min(siblingWidth, pivotX));
        int extent;
        if (!rtl) {
            if (siblingLeft < halfParent) {
                return 0;
            }
            float visualLeft = siblingLeft + translationX + clampedPivotX * (1f - clampedScaleX);
            extent = parentWidth - Math.round(visualLeft);
        } else {
            if (siblingRight > halfParent) {
                return 0;
            }
            float visualRight = siblingLeft + translationX + clampedPivotX + (siblingWidth - clampedPivotX) * clampedScaleX;
            extent = Math.round(visualRight);
        }
        if (extent < 0) return 0;
        return Math.min(extent, halfParent);
    }

    private static boolean hasVisibleDescendant(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE
                    || child.getAlpha() <= 0.05f
                    || child.getScaleX() <= 0.05f
                    || child.getScaleY() <= 0.05f
                    || child.getWidth() <= 0
                    || child.getHeight() <= 0) {
                continue;
            }
            if (child instanceof ViewGroup) {
                if (hasVisibleDescendant((ViewGroup) child)) {
                    return true;
                }
            } else {
                return true;
            }
        }
        return false;
    }

    private static int measureTrailingSiblingsExtentPx(ViewGroup parent, EditText et, View btn) {
        int parentWidth = parent.getWidth();
        if (parentWidth <= 0) return 0;
        boolean rtl = parent.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int maxExtent = 0;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View sibling = parent.getChildAt(i);
            if (sibling == et || sibling == btn) continue;
            if (sibling.getVisibility() != View.VISIBLE || sibling.getHeight() <= 0) {
                continue;
            }
            if (sibling instanceof ViewGroup && !hasVisibleDescendant((ViewGroup) sibling)) continue;

            int extent = computeSiblingTrailingExtentPx(
                    parentWidth,
                    rtl,
                    sibling.getLeft(),
                    sibling.getRight(),
                    sibling.getWidth(),
                    sibling.getTranslationX(),
                    sibling.getScaleX(),
                    sibling.getScaleY(),
                    sibling.getPivotX(),
                    sibling.getAlpha());
            if (extent > maxExtent) maxExtent = extent;
        }
        return maxExtent;
    }

    static int[] normalizeSelectionRange(String fullText, int selStart, int selEnd) {
        if (fullText == null || fullText.isEmpty() || selStart < 0 || selEnd < 0 || selStart == selEnd) {
            return null;
        }
        int len = fullText.length();
        int start = Math.max(0, Math.min(Math.min(selStart, selEnd), len));
        int end = Math.max(0, Math.min(Math.max(selStart, selEnd), len));
        if (end <= start || (start == 0 && end == len)) {
            return null;
        }
        if (fullText.substring(start, end).trim().isEmpty()) {
            return null;
        }
        return new int[]{start, end};
    }

    static String spliceTranslatedSelection(String fullText, int start, int end, String translatedSlice) {
        if (fullText == null) return translatedSlice != null ? translatedSlice : "";
        int len = fullText.length();
        int s = Math.max(0, Math.min(start, len));
        int e = Math.max(s, Math.min(end, len));
        String rep = translatedSlice != null ? translatedSlice : "";
        return fullText.substring(0, s) + rep + fullText.substring(e);
    }

    private static boolean translateDraftInPlace(
            EditText et,
            int account,
            long dialogId,
            String targetLang,
            int[] explicitSelection,
            Runnable onBeforeStart,
            Runnable onFinishUi) {
        Editable editable = et != null ? et.getText() : null;
        String draft = editable != null ? editable.toString() : "";
        if (draft.trim().isEmpty()) {
            showShortToast(Translator.get(Keys.TranslatorBeforeSendEmpty));
            return false;
        }
        final int[] range;
        if (explicitSelection != null && explicitSelection.length >= 2) {
            range = normalizeSelectionRange(draft, explicitSelection[0], explicitSelection[1]);
        } else if (et != null) {
            range = normalizeSelectionRange(draft, et.getSelectionStart(), et.getSelectionEnd());
        } else {
            range = null;
        }
        final boolean partial = range != null;
        final String sourceText = partial ? draft.substring(range[0], range[1]) : draft;

        State rawSt = ChatTranslatePrefs.applyToState(
                account, dialogId, TranslatorConfig.getMutableCopy());
        rawSt.targetLangOverride = targetLang;
        final State safeSt = TranslatorHooks.preparePrivacySafeState(account, dialogId, rawSt);
        if (safeSt == null) {
            showShortToast(Translator.get(Keys.AiCatchupPrivacyBlocked));
            return false;
        }
        if (onBeforeStart != null) onBeforeStart.run();
        EXECUTOR.execute(() -> {
            try {
                TranslationResponse res = TranslatorEngine.translateSingle(safeSt, sourceText, targetLang);
                String translated = res.texts != null && !res.texts.isEmpty() ? res.texts.get(0) : "";
                if (translated != null && !translated.trim().isEmpty()) {
                    MainThread.post(() -> {
                        if (et == null || !et.isAttachedToWindow()) return;
                        WeakReference<ViewGroup> pRef = EDIT_TO_PARENT.get(et);
                        ViewGroup ownerParent = pRef != null ? pRef.get() : null;
                        ComposerBinding currentBinding = ownerParent != null ? COMPOSER_BINDINGS.get(ownerParent) : null;
                        if (currentBinding != null) {
                            currentBinding.refreshDynamicContext();
                            if (currentBinding.account != account || currentBinding.dialogId != dialogId) {
                                return;
                            }
                        }
                        Editable curEd = et.getText();
                        String curDraft = curEd != null ? curEd.toString() : "";
                        if (!shouldApplyAsyncDraft(draft, curDraft)) {
                            return;
                        }
                        String updatedFull = partial
                                ? spliceTranslatedSelection(draft, range[0], range[1], translated)
                                : translated;
                        int caretPos = partial
                                ? range[0] + translated.length()
                                : updatedFull.length();
                        setComposerTextWithCaret(et, updatedFull, caretPos);
                        Editable appliedEd = et.getText();
                        String storedDraft = (appliedEd != null && !appliedEd.toString().isEmpty())
                                ? appliedEd.toString()
                                : updatedFull;
                        putDraftUndo(et, new DraftUndoEntry(draft, storedDraft, targetLang, account, dialogId));
                        refreshComposerBadgeForEditText(et, account, dialogId);
                        String toastKey = partial
                                ? Keys.TranslatorBeforeSendSelectionToast
                                : Keys.TranslatorBeforeSendToast;
                        showShortToast(Translator.get(toastKey,
                                targetLang.toUpperCase(Locale.US)));
                    });
                }
            } catch (Throwable err) {
                Logger.e(err);
                showShortToast(err.getMessage() != null ? err.getMessage() : Translator.get(Keys.ComposeTranslateFailedToast));
            } finally {
                if (onFinishUi != null) {
                    MainThread.post(onFinishUi);
                }
            }
        });
        return true;
    }

    private static void attachComposeTranslateButton(
            View enterView,
            EditText explicitEt,
            Object chatFrag,
            int account,
            long dialogId,
            Supplier<ResolvedComposeContext> contextResolver,
            boolean forceDarkBadge) {
        if (!(enterView instanceof ViewGroup)) return;
        EditText et = explicitEt != null ? explicitEt : findPrimaryEditText((ViewGroup) enterView);
        if (et == null) return;
        ViewGroup parent = et.getParent() instanceof ViewGroup ? (ViewGroup) et.getParent() : null;
        if (parent == null) return;

        Context ctx = parent.getContext();
        final int btnMinW = UiSheetComponents.dp(ctx, 42);
        final int btnH = UiSheetComponents.dp(ctx, 26);
        final int fallbackBottomMargin = UiSheetComponents.dp(ctx, 11);
        final int maxRowHeightPx = UiSheetComponents.dp(ctx, 56);
        final int textGapPx = UiSheetComponents.dp(ctx, 6);
        final int idleGapPx = UiSheetComponents.dp(ctx, 6);

        TextView existing = parent.findViewWithTag(TAG_COMPOSE_TR_BTN);
        TextView btn = existing != null ? existing : createComposeTranslateBadgeButton(ctx, btnMinW);
        if (existing == null) {
            if (parent instanceof LinearLayout) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, btnH);
                lp.gravity = Gravity.BOTTOM;
                lp.bottomMargin = fallbackBottomMargin;
                lp.setMarginStart(UiSheetComponents.dp(ctx, 4));
                lp.setMarginEnd(UiSheetComponents.dp(ctx, 4));
                int etIdx = parent.indexOfChild(et);
                parent.addView(btn, etIdx >= 0 ? etIdx + 1 : parent.getChildCount(), lp);
            } else if (parent instanceof FrameLayout) {
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, btnH, Gravity.END | Gravity.BOTTOM);
                lp.bottomMargin = fallbackBottomMargin;
                lp.setMarginEnd(idleGapPx);
                parent.addView(btn, lp);
            } else {
                return;
            }
        }

        ComposerBinding existingBinding = COMPOSER_BINDINGS.get(parent);
        final ComposerBinding binding;
        if (existingBinding != null && existingBinding.btn() == btn && existingBinding.et() == et) {
            existingBinding.chatFragRef = new WeakReference<>(chatFrag);
            existingBinding.account = account;
            existingBinding.dialogId = dialogId;
            existingBinding.contextResolver = contextResolver;
            existingBinding.forceDarkBadge = forceDarkBadge;
            binding = existingBinding;
        } else {
            if (existingBinding != null) {
                existingBinding.detachAllListeners();
            }
            binding = new ComposerBinding(
                    chatFrag, account, dialogId, contextResolver, forceDarkBadge, btn, et, parent,
                    btnMinW, btnH, fallbackBottomMargin, maxRowHeightPx, textGapPx, idleGapPx);
            COMPOSER_BINDINGS.put(parent, binding);
        }
        EDIT_TO_PARENT.put(et, new WeakReference<>(parent));

        if (parent instanceof FrameLayout) {
            binding.ensureAttachListenerAttached(parent);
        }
        binding.syncLayout.run();

        if (parent instanceof FrameLayout) {
            if (WATCHED_LAYOUT_VIEWS.add(parent)) {
                parent.addOnLayoutChangeListener(SHARED_LAYOUT_LISTENER);
            }
            if (WATCHED_LAYOUT_VIEWS.add(et)) {
                et.addOnLayoutChangeListener(SHARED_LAYOUT_LISTENER);
            }
            for (int i = 0; i < parent.getChildCount(); i++) {
                View sibling = parent.getChildAt(i);
                if (sibling != et && sibling != btn && WATCHED_LAYOUT_VIEWS.add(sibling)) {
                    sibling.addOnLayoutChangeListener(SHARED_LAYOUT_LISTENER);
                }
            }
        }

        btn.setOnClickListener(v -> {
            binding.refreshDynamicContext();
            int activeAcc = binding.account;
            long activeDid = binding.dialogId;
            DraftUndoEntry undo = getDraftUndo(et);
            Editable curEditable = et.getText();
            String curText = curEditable != null ? curEditable.toString() : "";
            if (isUndoMatchingDraft(undo, curText, activeAcc, activeDid)) {
                removeDraftUndo(et);
                setComposerTextClamped(et, undo.original);
                showShortToast(Translator.get(Keys.TranslatorBeforeSendRestored));
                binding.requestSync();
                return;
            }

            binding.translating = true;
            btn.setEnabled(false);
            btn.setText("\u2026");
            String targetLang = resolveEffectiveOutgoingLang(activeAcc, activeDid);
            boolean started = translateDraftInPlace(et, activeAcc, activeDid, targetLang, null, null, () -> {
                binding.translating = false;
                btn.setEnabled(true);
                binding.requestSync();
            });
            if (!started) {
                binding.translating = false;
                btn.setEnabled(true);
                binding.requestSync();
            }
        });
        btn.setOnLongClickListener(v -> {
            binding.refreshDynamicContext();
            showOutgoingTranslateSheet(binding.chatFragRef.get(), binding.account, binding.dialogId, et);
            return true;
        });

        if (WATCHED_EDIT_TEXTS.add(et)) {
            final WeakReference<EditText> etRef = new WeakReference<>(et);
            et.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override
                public void afterTextChanged(Editable s) {
                    EditText edit = etRef.get();
                    WeakReference<ViewGroup> pRef = edit != null ? EDIT_TO_PARENT.get(edit) : null;
                    ViewGroup ownerParent = pRef != null ? pRef.get() : null;
                    ComposerBinding b = ownerParent != null ? COMPOSER_BINDINGS.get(ownerParent) : null;
                    if (b != null) {
                        b.refreshDynamicContext();
                        DraftUndoEntry undo = getDraftUndo(edit);
                        String text = s != null ? s.toString() : "";
                        if (undo != null && !isUndoMatchingDraft(undo, text, b.account, b.dialogId)) {
                            removeDraftUndo(edit);
                        }
                        b.requestSync();
                    }
                }
            });
        }
    }

    public static void refreshAllComposerBadges() {
        java.util.List<ComposerBinding> all;
        synchronized (COMPOSER_BINDINGS) {
            all = new java.util.ArrayList<>(COMPOSER_BINDINGS.values());
        }
        for (ComposerBinding b : all) {
            if (b != null) {
                b.requestSync();
            }
        }
    }

    private static void refreshComposerBadgeForDialog(int account, long dialogId) {
        java.util.List<ComposerBinding> matches = new java.util.ArrayList<>(2);
        synchronized (COMPOSER_BINDINGS) {
            for (ComposerBinding b : COMPOSER_BINDINGS.values()) {
                if (b == null) continue;
                if (b.contextResolver != null) {
                    b.refreshDynamicContext();
                }
                if (b.account == account && b.dialogId == dialogId) {
                    matches.add(b);
                }
            }
        }
        for (ComposerBinding b : matches) {
            b.requestSync();
        }
    }

    private static void refreshComposerBadgeForEditText(EditText et, int account, long dialogId) {
        if (et != null) {
            WeakReference<ViewGroup> pRef = EDIT_TO_PARENT.get(et);
            ViewGroup ownerParent = pRef != null ? pRef.get() : null;
            ComposerBinding b = ownerParent != null ? COMPOSER_BINDINGS.get(ownerParent) : null;
            if (b != null) {
                b.requestSync();
                return;
            }
        }
        refreshComposerBadgeForDialog(account, dialogId);
    }

    private static void styleComposeBadgeButton(TextView btn, boolean isLight, boolean undoAvail) {
        UiDesign.Palette p = UiDesign.Palette.of(isLight);
        btn.setTextColor(p.accentBlue);
        btn.setContentDescription(Translator.get(
                undoAvail ? Keys.TranslatorBeforeSendUndo : Keys.TranslatorBeforeSendDraft));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(undoAvail ? p.accentSoft : p.nativeChipBg);
        bg.setCornerRadius(UiSheetComponents.dp(btn.getContext(), 13));
        bg.setStroke(Math.max(1, UiSheetComponents.dp(btn.getContext(), 1)),
                undoAvail ? p.accentBlue : p.nativeChipBorder);
        btn.setBackground(bg);
    }

    private static TextView createComposeTranslateBadgeButton(Context ctx, int minWidthPx) {
        TextView btn = new TextView(ctx);
        btn.setTag(TAG_COMPOSE_TR_BTN);
        btn.setMinWidth(minWidthPx);
        int hPad = UiSheetComponents.dp(ctx, 7);
        btn.setPadding(hPad, 0, hPad, 0);
        btn.setSingleLine(true);
        btn.setText(formatComposeBadgeLabel(TranslatorConfig.getState().targetLangOverride, false));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        btn.setTypeface(AndroidHelpers.mediumTypeface());
        btn.setGravity(Gravity.CENTER);
        styleComposeBadgeButton(btn, Theme.isLight(), false);
        UiDesign.attachPressScale(btn);
        return btn;
    }

    public static EditText findComposerEditTextForFragment(Object chatFrag) {
        if (chatFrag == null) return null;
        try {
            Object enterView = MappedReflect.getObject(chatFrag, "ChatActivity", "chatActivityEnterView");
            if (enterView instanceof ViewGroup) {
                return findPrimaryEditText((ViewGroup) enterView);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static EditText findPrimaryEditText(ViewGroup root) {
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof EditText && child.getVisibility() == View.VISIBLE) {
                return (EditText) child;
            }
            if (child instanceof ViewGroup) {
                EditText found = findPrimaryEditText((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void showShortToast(String msg) {
        if (msg == null || msg.trim().isEmpty()) return;
        MainThread.post(() -> {
            try {
                Context ctx = Utils.getCurrentActivity();
                if (ctx != null) {
                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable ignored) {}
        });
    }

    // -------------------------------------------------------------------------
    // Reflection helpers
    // -------------------------------------------------------------------------

}
