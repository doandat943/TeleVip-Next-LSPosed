package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.messages.DeletedMessagesConfig;
import com.magiii.televipnext.features.messages.ShowDeletedMessages;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.vault.VaultDatabase;
import com.magiii.televipnext.vault.VaultModels;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.ui.ChatActivity;

import java.lang.reflect.Constructor;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Centralized 3-tab Vault bottom sheet for all archived sensitive/private data:
 * <ul>
 *     <li><b>Deleted</b>: archived deleted messages, inline thumbnails, search, per-chat chips, restore to chat DB</li>
 *     <li><b>Edited</b>: archived edit histories, search, per-chat chips, 1-tap full timeline &amp; word/line diff</li>
 *     <li><b>Manage</b>: delegated to {@link VaultManageTabPage}</li>
 * </ul>
 */
public final class VaultSheet {

    private static final int PAGE_SIZE = 40;

    private VaultSheet() {}

    public static void show(Context ctx, UiDesign.Palette palette, Runnable onChanged) {
        showInternal(ctx, palette, 0L, null, null, onChanged);
    }

    /**
     * Opens the Vault pre-filtered to {@code dialogId}, invoked from {@code ChatActivity}'s
     * 3-dot overflow menu. Users can freely switch between Deleted, Edited, and Manage tabs.
     */
    public static void showForChat(Context ctx, long dialogId, String chatTitle, Object activeChatActivity) {
        showInternal(ctx, null, dialogId, chatTitle, activeChatActivity, null);
    }

    private static void showInternal(
            Context ctx,
            UiDesign.Palette palette,
            final long initialDialogId,
            final String initialChatTitle,
            final Object activeChatActivity,
            final Runnable onChanged) {
        final Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            final UiDesign.Palette p = palette != null ? palette : UiDesign.Palette.of(Theme.isLight());
            final Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            final boolean rtl = Translator.isRtl();
            final int account = UserConfig.getSelectedAccount();
            final Handler mainHandler = new Handler(Looper.getMainLooper());
            final Runnable[] hideToastHolder = new Runnable[1];
            final Runnable[] pendingDeletedSearch = new Runnable[1];
            final Runnable[] pendingEditedSearch = new Runnable[1];
            final AtomicBoolean dismissed = new AtomicBoolean(false);

            final int initialTab = (!ShowDeletedMessages.isAnyScopeEnabled()
                    && ConfigManager.saveEditsHistory != null
                    && ConfigManager.saveEditsHistory.isEnable()) ? 1 : 0;

            final String headerSub = (initialDialogId != 0L && initialChatTitle != null && !initialChatTitle.isEmpty())
                    ? initialChatTitle : Translator.get(Keys.VaultSubtitle);

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.VaultTitle), headerSub, 0.92f, 780);
            sheet.enableKeyboardInsets();
            final TextView toastView = sheet.attachToastOverlay();

            final UiBottomSheet.TabController tabs = sheet.setupTabs(
                    new String[]{
                            Translator.get(Keys.VaultTabDeleted),
                            Translator.get(Keys.VaultTabEdited),
                            Translator.get(Keys.VaultTabManage)
                    },
                    initialTab);

            final LinearLayout deletedContainer = tabs.pages[0];
            final LinearLayout editedContainer = tabs.pages[1];
            final LinearLayout manageContainer = tabs.pages[2];

            final Runnable[] reloadDeleted = new Runnable[1];
            final Runnable[] reloadEdited = new Runnable[1];
            final Runnable[] reloadManage = new Runnable[1];

            final Runnable notifyAllChanged = () -> {
                if (reloadDeleted[0] != null) reloadDeleted[0].run();
                if (reloadEdited[0] != null) reloadEdited[0].run();
                if (reloadManage[0] != null) reloadManage[0].run();
                if (onChanged != null) onChanged.run();
            };

            buildDeletedTab(
                    activity, sheet, p, mediumTf, rtl, account, mainHandler, dismissed,
                    toastView, hideToastHolder, pendingDeletedSearch,
                    initialDialogId, initialChatTitle, activeChatActivity,
                    deletedContainer, reloadDeleted, () -> {
                        if (reloadManage[0] != null) reloadManage[0].run();
                        if (onChanged != null) onChanged.run();
                    });

            buildEditedTab(
                    activity, sheet, p, mediumTf, rtl, account, mainHandler, dismissed,
                    toastView, hideToastHolder, pendingEditedSearch,
                    initialDialogId, initialChatTitle, activeChatActivity,
                    editedContainer, reloadEdited, () -> {
                        if (reloadManage[0] != null) reloadManage[0].run();
                        if (onChanged != null) onChanged.run();
                    });

            VaultManageTabPage.build(
                    activity, p, mediumTf, rtl, account, mainHandler, dismissed,
                    toastView, hideToastHolder,
                    manageContainer, reloadManage, notifyAllChanged);

            tabs.setOnTabChangedListener(index -> {
                if (index == 0 && reloadDeleted[0] != null) reloadDeleted[0].run();
                else if (index == 1 && reloadEdited[0] != null) reloadEdited[0].run();
                else if (index == 2 && reloadManage[0] != null) reloadManage[0].run();
            });

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                UiFilePicker.clearPendingCallback();
                if (pendingDeletedSearch[0] != null) {
                    mainHandler.removeCallbacks(pendingDeletedSearch[0]);
                    pendingDeletedSearch[0] = null;
                }
                if (pendingEditedSearch[0] != null) {
                    mainHandler.removeCallbacks(pendingEditedSearch[0]);
                    pendingEditedSearch[0] = null;
                }
                if (hideToastHolder[0] != null) {
                    mainHandler.removeCallbacks(hideToastHolder[0]);
                    hideToastHolder[0] = null;
                }
            });

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Jumps directly to {@code msgId} inside {@code dialogId}: scrolls immediately when already inside
     * the target {@code ChatActivity}, or opens a new {@code ChatActivity(Bundle)} fragment otherwise.
     */
    public static boolean jumpToMessage(Activity activity, Object activeChatActivity, long dialogId, int msgId) {
        if (activity == null || activity.isFinishing() || dialogId == 0L || msgId <= 0) return false;
        try {
            if (activeChatActivity != null
                    && ShowDeletedMessages.extractChatActivityDialogId(activeChatActivity) == dialogId) {
                new ChatActivity(activeChatActivity).scrollToMessageId(msgId, 0, true, 0, true, 0);
                return true;
            }
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) return false;
            Constructor<?> ctor = chatCls.getDeclaredConstructor(Bundle.class);
            ctor.setAccessible(true);
            Bundle args = new Bundle();
            if (dialogId > 0L) {
                if ((dialogId & 0x4000000000000000L) != 0L) {
                    args.putInt("enc_id", (int) (dialogId & 0xFFFFFFFFL));
                } else {
                    args.putLong("user_id", dialogId);
                }
            } else {
                args.putLong("chat_id", -dialogId);
            }
            args.putInt("message_id", msgId);
            Object fragment = ctor.newInstance(args);
            return NativeFeatureNavigator.presentFragment(activity, fragment, false, false);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    // =========================================================================
    // TAB 0: DELETED MESSAGES
    // =========================================================================

    private static void buildDeletedTab(
            final Activity activity,
            final UiBottomSheet sheet,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final int account,
            final Handler mainHandler,
            final AtomicBoolean dismissed,
            final TextView toastView,
            final Runnable[] hideToastHolder,
            final Runnable[] pendingSearch,
            final long initialDialogId,
            final String initialChatTitle,
            final Object activeChatActivity,
            final LinearLayout parent,
            final Runnable[] reloadHolder,
            final Runnable onDataChanged) {

        final long[] selectedDialogId = {initialDialogId};
        final String[] searchQuery = {""};
        final int[] currentLimit = {PAGE_SIZE};
        final AtomicInteger reloadGen = new AtomicInteger(0);

        // Compact header summary + Restore to Chat DB action
        LinearLayout headerCard = UiSheetComponents.createCard(activity, p);
        headerCard.setOrientation(LinearLayout.HORIZONTAL);
        headerCard.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        headerCard.setGravity(Gravity.CENTER_VERTICAL);
        headerCard.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 10));

        final TextView statsTv = new TextView(activity);
        statsTv.setTextColor(p.textSecondary);
        statsTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        statsTv.setTypeface(mediumTf);
        statsTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        statsTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        statsTv.setText(String.format(Locale.getDefault(), Translator.get(Keys.DeletedStatsFormat), 0, 0, "0 KB"));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        stLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        headerCard.addView(statsTv, stLp);

        final TextView restoreBtn = createMiniActionPill(activity, p, mediumTf,
                Translator.get(Keys.DeletedRestoreChat), p.textMuted, p.nativeMutedPillBg);
        styleRestoreButton(activity, p, restoreBtn, false);
        headerCard.addView(restoreBtn, UiSheetComponents.wrapWrap());
        parent.addView(headerCard, UiSheetComponents.matchWrap());

        // Search box
        EditText searchEt = UiDialog.createEditText(
                activity, Translator.get(Keys.DeletedSearchHint), InputType.TYPE_CLASS_TEXT);
        parent.addView(searchEt, UiSheetComponents.topMarginLp(activity, 10));

        // Dialog filter chips
        HorizontalScrollView chipsScroll = new HorizontalScrollView(activity);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        chipsScroll.setFillViewport(true);
        chipsScroll.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        final LinearLayout chipsRow = new LinearLayout(activity);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        chipsRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        chipsScroll.addView(chipsRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(chipsScroll, UiSheetComponents.topMarginLp(activity, 10));

        // Contextual "Clear This Chat" row
        final LinearLayout chatClearBar = new LinearLayout(activity);
        chatClearBar.setOrientation(LinearLayout.HORIZONTAL);
        chatClearBar.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        chatClearBar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        chatClearBar.setVisibility(View.GONE);
        int dangerBg = ContrastGuard.withAlpha(p.tokens.dangerRed, p.light ? 26 : 38);
        int dangerFg = ContrastGuard.ensureContrast(
                p.tokens.dangerRed, ContrastGuard.compositeOver(dangerBg, p.baseBg), ContrastGuard.MIN_TEXT_CONTRAST);
        TextView clearChatBtn = createMiniActionPill(activity, p, mediumTf,
                Translator.get(Keys.DeletedClearThisChat), dangerFg, dangerBg);
        chatClearBar.addView(clearChatBtn, UiSheetComponents.wrapWrap());
        parent.addView(chatClearBar, UiSheetComponents.topMarginLp(activity, 8));

        // Entries list
        final LinearLayout listContainer = new LinearLayout(activity);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        parent.addView(listContainer, UiSheetComponents.topMarginLp(activity, 10));

        final Runnable reload = () -> {
            final int myGen = reloadGen.incrementAndGet();
            MessageStorage.getStorage().post(() -> {
                if (myGen != reloadGen.get()) return;
                VaultDatabase db = VaultDatabase.getInstance();
                final Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(account);
                if (selectedDialogId[0] != 0L && concealed.contains(selectedDialogId[0])) {
                    selectedDialogId[0] = 0L;
                }
                final VaultModels.VaultStats stats = db != null
                        ? db.getStats(account, concealed)
                        : new VaultModels.VaultStats(0, 0, 0, 0, 0, 0L, 0L);
                final List<VaultModels.DialogSummary> dialogs = db != null
                        ? db.listDeletedDialogs(account, concealed) : new ArrayList<>();
                final List<VaultModels.DeletedEntry> entries = db != null
                        ? db.listDeletedEntries(account, selectedDialogId[0], searchQuery[0], currentLimit[0], 0, concealed)
                        : new ArrayList<>();

                mainHandler.post(() -> {
                    if (dismissed.get() || activity.isFinishing() || myGen != reloadGen.get()) return;
                    statsTv.setText(String.format(Locale.getDefault(),
                            Translator.get(Keys.DeletedStatsFormat),
                            stats.deletedCount,
                            stats.deletedDialogs,
                            formatSize(stats.totalBytes())));

                    chipsRow.removeAllViews();
                    addFilterChip(activity, p, mediumTf, chipsRow,
                            Translator.get(Keys.DeletedFilterAll) + " (" + stats.deletedCount + ")",
                            selectedDialogId[0] == 0L,
                            () -> {
                                selectedDialogId[0] = 0L;
                                currentLimit[0] = PAGE_SIZE;
                                if (reloadHolder[0] != null) reloadHolder[0].run();
                            });

                    boolean selectedStillPresent = (selectedDialogId[0] == 0L);
                    int activeScopeCount = stats.deletedCount;
                    if (selectedDialogId[0] != 0L) activeScopeCount = 0;
                    for (VaultModels.DialogSummary ds : dialogs) {
                        if (ds.dialogId == selectedDialogId[0]) {
                            selectedStillPresent = true;
                            activeScopeCount = ds.count;
                        }
                        String label = trimChipTitle(ds.dialogTitle, ds.dialogId);
                        final long did = ds.dialogId;
                        addFilterChip(activity, p, mediumTf, chipsRow,
                                label + " (" + ds.count + ")",
                                selectedDialogId[0] == did,
                                () -> {
                                    selectedDialogId[0] = did;
                                    currentLimit[0] = PAGE_SIZE;
                                    if (reloadHolder[0] != null) reloadHolder[0].run();
                                });
                    }
                    if (!selectedStillPresent && selectedDialogId[0] != 0L) {
                        if (selectedDialogId[0] == initialDialogId) {
                            addFilterChip(activity, p, mediumTf, chipsRow,
                                    trimChipTitle(initialChatTitle, initialDialogId) + " (0)", true, () -> {});
                        } else {
                            selectedDialogId[0] = 0L;
                            if (reloadHolder[0] != null) {
                                reloadHolder[0].run();
                                return;
                            }
                        }
                    }
                    styleRestoreButton(activity, p, restoreBtn, activeScopeCount > 0);
                    chatClearBar.setVisibility(
                            selectedDialogId[0] != 0L && selectedStillPresent ? View.VISIBLE : View.GONE);

                    listContainer.removeAllViews();
                    if (entries.isEmpty()) {
                        listContainer.addView(buildEmptyCard(
                                activity, p, mediumTf,
                                Translator.get(Keys.DeletedArchiveEmpty),
                                Translator.get(Keys.DeletedArchiveEmptyHint)), UiSheetComponents.matchWrap());
                    } else {
                        SimpleDateFormat timeFmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                        int rawBadgeColor = DeletedMessagesConfig.resolveActiveBadgeColor();
                        for (int i = 0; i < entries.size(); i++) {
                            View card = VaultTimelineEntryCardBuilder.buildDeletedEntryCard(
                                    activity, sheet, p, mediumTf, rtl, entries.get(i), timeFmt, rawBadgeColor,
                                    activeChatActivity, mainHandler, dismissed, reloadGen, myGen,
                                    toastView, hideToastHolder, () -> {
                                        if (reloadHolder[0] != null) reloadHolder[0].run();
                                        onDataChanged.run();
                                    });
                            LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
                            if (i > 0) lp.topMargin = UiSheetComponents.dp(activity, 8);
                            listContainer.addView(card, lp);
                        }
                        if (entries.size() >= currentLimit[0]) {
                            int moreFg = ContrastGuard.ensureContrast(
                                    p.tokens.accentText,
                                    ContrastGuard.compositeOver(p.accentSoft, p.baseBg),
                                    ContrastGuard.MIN_TEXT_CONTRAST);
                            TextView moreBtn = createMiniActionPill(activity, p, mediumTf,
                                    Translator.get(Keys.DeletedLoadMore), moreFg, p.accentSoft);
                            moreBtn.setMinimumHeight(UiSheetComponents.dp(activity, 42));
                            moreBtn.setOnClickListener(v -> {
                                currentLimit[0] += PAGE_SIZE;
                                if (reloadHolder[0] != null) reloadHolder[0].run();
                            });
                            listContainer.addView(moreBtn, UiSheetComponents.topMarginLp(activity, 10));
                        }
                    }
                });
            });
        };
        reloadHolder[0] = reload;

        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                searchQuery[0] = s != null ? s.toString().trim() : "";
                currentLimit[0] = PAGE_SIZE;
                if (pendingSearch[0] != null) mainHandler.removeCallbacks(pendingSearch[0]);
                pendingSearch[0] = reload;
                mainHandler.postDelayed(reload, 180L);
            }
        });

        clearChatBtn.setOnClickListener(v -> {
            final long targetDialog = selectedDialogId[0];
            if (targetDialog == 0L) return;
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.DeletedClearThisChat))
                    .setMessage(Translator.get(Keys.ClearDeletedConfirm))
                    .setPositiveButton(Translator.get(Keys.ClearAction), () ->
                            MessageStorage.clearDialogDeletedMessages(
                                    MessagesStorage.getInstance(account), targetDialog, count -> {
                                        if (dismissed.get()) return;
                                        selectedDialogId[0] = 0L;
                                        String msg = count > 0
                                                ? String.format(Locale.getDefault(),
                                                Translator.get(Keys.ClearedDeletedCount), count)
                                                : Translator.get(Keys.NoDeletedMessages);
                                        UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, msg);
                                        reload.run();
                                        onDataChanged.run();
                                    }))
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show();
        });

        restoreBtn.setOnClickListener(v -> {
            if (!restoreBtn.isEnabled()) return;
            MessageStorage.restoreArchivedMessagesToStorage(
                    MessagesStorage.getInstance(account),
                    selectedDialogId[0],
                    count -> {
                        if (dismissed.get()) return;
                        String msg = count > 0
                                ? String.format(Locale.getDefault(), Translator.get(Keys.DeletedRestoredCount), count)
                                : Translator.get(Keys.DeletedNothingToRestore);
                        UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, msg);
                    });
        });

        reload.run();
    }

    private static void styleRestoreButton(
            Activity activity, UiDesign.Palette p, TextView restoreBtn, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(UiSheetComponents.dp(activity, 12));
        if (active) {
            int effBg = ContrastGuard.compositeOver(p.nativeChipOnBg, p.cardFillTop);
            int fg = ContrastGuard.ensureContrast(
                    p.tokens.successGreen, effBg, ContrastGuard.MIN_TEXT_CONTRAST);
            bg.setColor(p.nativeChipOnBg);
            restoreBtn.setTextColor(fg);
            restoreBtn.setAlpha(1f);
            restoreBtn.setEnabled(true);
            restoreBtn.setClickable(true);
        } else {
            bg.setColor(p.nativeMutedPillBg);
            restoreBtn.setTextColor(p.textMuted);
            restoreBtn.setAlpha(0.45f);
            restoreBtn.setEnabled(false);
            restoreBtn.setClickable(false);
        }
        restoreBtn.setBackground(bg);
    }

    // =========================================================================
    // TAB 1: EDITED MESSAGES
    // =========================================================================

    private static void buildEditedTab(
            final Activity activity,
            final UiBottomSheet sheet,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final int account,
            final Handler mainHandler,
            final AtomicBoolean dismissed,
            final TextView toastView,
            final Runnable[] hideToastHolder,
            final Runnable[] pendingSearch,
            final long initialDialogId,
            final String initialChatTitle,
            final Object activeChatActivity,
            final LinearLayout parent,
            final Runnable[] reloadHolder,
            final Runnable onDataChanged) {

        final long[] selectedDialogId = {initialDialogId};
        final String[] searchQuery = {""};
        final int[] currentLimit = {PAGE_SIZE};
        final AtomicInteger reloadGen = new AtomicInteger(0);

        // Compact header summary card
        LinearLayout headerCard = UiSheetComponents.createCard(activity, p);
        headerCard.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 11));
        final TextView statsTv = new TextView(activity);
        statsTv.setTextColor(p.textSecondary);
        statsTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        statsTv.setTypeface(mediumTf);
        statsTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        statsTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        statsTv.setText(String.format(Locale.getDefault(), Translator.get(Keys.VaultEditedStatsFormat), 0, 0, 0));
        headerCard.addView(statsTv, UiSheetComponents.matchWrap());
        parent.addView(headerCard, UiSheetComponents.matchWrap());

        // Search box
        EditText searchEt = UiDialog.createEditText(
                activity, Translator.get(Keys.VaultEditedSearchHint), InputType.TYPE_CLASS_TEXT);
        parent.addView(searchEt, UiSheetComponents.topMarginLp(activity, 10));

        // Dialog filter chips
        HorizontalScrollView chipsScroll = new HorizontalScrollView(activity);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        chipsScroll.setFillViewport(true);
        chipsScroll.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        final LinearLayout chipsRow = new LinearLayout(activity);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        chipsRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        chipsScroll.addView(chipsRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(chipsScroll, UiSheetComponents.topMarginLp(activity, 10));

        // Contextual "Clear This Chat" row
        final LinearLayout chatClearBar = new LinearLayout(activity);
        chatClearBar.setOrientation(LinearLayout.HORIZONTAL);
        chatClearBar.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        chatClearBar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        chatClearBar.setVisibility(View.GONE);
        int dangerBg = ContrastGuard.withAlpha(p.tokens.dangerRed, p.light ? 26 : 38);
        int dangerFg = ContrastGuard.ensureContrast(
                p.tokens.dangerRed, ContrastGuard.compositeOver(dangerBg, p.baseBg), ContrastGuard.MIN_TEXT_CONTRAST);
        TextView clearChatBtn = createMiniActionPill(activity, p, mediumTf,
                Translator.get(Keys.DeletedClearThisChat), dangerFg, dangerBg);
        chatClearBar.addView(clearChatBtn, UiSheetComponents.wrapWrap());
        parent.addView(chatClearBar, UiSheetComponents.topMarginLp(activity, 8));

        // Edited list
        final LinearLayout listContainer = new LinearLayout(activity);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        parent.addView(listContainer, UiSheetComponents.topMarginLp(activity, 10));

        final Runnable reload = () -> {
            final int myGen = reloadGen.incrementAndGet();
            MessageStorage.getStorage().post(() -> {
                if (myGen != reloadGen.get()) return;
                VaultDatabase db = VaultDatabase.getInstance();
                final Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(account);
                if (selectedDialogId[0] != 0L && concealed.contains(selectedDialogId[0])) {
                    selectedDialogId[0] = 0L;
                }
                final VaultModels.VaultStats stats = db != null
                        ? db.getStats(account, concealed)
                        : new VaultModels.VaultStats(0, 0, 0, 0, 0, 0L, 0L);
                final List<VaultModels.DialogSummary> dialogs = db != null
                        ? db.listEditedDialogs(account, concealed) : new ArrayList<>();
                final List<VaultModels.EditedMessageSummary> items = db != null
                        ? db.listEditedMessages(account, selectedDialogId[0], searchQuery[0], currentLimit[0], 0, concealed)
                        : new ArrayList<>();

                mainHandler.post(() -> {
                    if (dismissed.get() || activity.isFinishing() || myGen != reloadGen.get()) return;
                    statsTv.setText(String.format(Locale.getDefault(),
                            Translator.get(Keys.VaultEditedStatsFormat),
                            stats.editedMessageCount,
                            stats.editedVersionCount,
                            stats.editedDialogs));

                    chipsRow.removeAllViews();
                    addFilterChip(activity, p, mediumTf, chipsRow,
                            Translator.get(Keys.DeletedFilterAll) + " (" + stats.editedMessageCount + ")",
                            selectedDialogId[0] == 0L,
                            () -> {
                                selectedDialogId[0] = 0L;
                                currentLimit[0] = PAGE_SIZE;
                                if (reloadHolder[0] != null) reloadHolder[0].run();
                            });

                    boolean selectedStillPresent = (selectedDialogId[0] == 0L);
                    for (VaultModels.DialogSummary ds : dialogs) {
                        if (ds.dialogId == selectedDialogId[0]) selectedStillPresent = true;
                        String label = trimChipTitle(ds.dialogTitle, ds.dialogId);
                        final long did = ds.dialogId;
                        addFilterChip(activity, p, mediumTf, chipsRow,
                                label + " (" + ds.count + ")",
                                selectedDialogId[0] == did,
                                () -> {
                                    selectedDialogId[0] = did;
                                    currentLimit[0] = PAGE_SIZE;
                                    if (reloadHolder[0] != null) reloadHolder[0].run();
                                });
                    }
                    if (!selectedStillPresent && selectedDialogId[0] != 0L) {
                        if (selectedDialogId[0] == initialDialogId) {
                            addFilterChip(activity, p, mediumTf, chipsRow,
                                    trimChipTitle(initialChatTitle, initialDialogId) + " (0)", true, () -> {});
                        } else {
                            selectedDialogId[0] = 0L;
                            if (reloadHolder[0] != null) {
                                reloadHolder[0].run();
                                return;
                            }
                        }
                    }
                    chatClearBar.setVisibility(
                            selectedDialogId[0] != 0L && selectedStillPresent ? View.VISIBLE : View.GONE);

                    listContainer.removeAllViews();
                    if (items.isEmpty()) {
                        listContainer.addView(buildEmptyCard(
                                activity, p, mediumTf,
                                Translator.get(Keys.VaultEditedEmpty),
                                Translator.get(Keys.VaultEditedEmptyHint)), UiSheetComponents.matchWrap());
                    } else {
                        SimpleDateFormat timeFmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                        for (int i = 0; i < items.size(); i++) {
                            View card = VaultTimelineEntryCardBuilder.buildEditedEntryCard(
                                    activity, sheet, p, mediumTf, rtl, items.get(i), timeFmt,
                                    activeChatActivity, mainHandler, dismissed, toastView, hideToastHolder, () -> {
                                        if (reloadHolder[0] != null) reloadHolder[0].run();
                                        onDataChanged.run();
                                    });
                            LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
                            if (i > 0) lp.topMargin = UiSheetComponents.dp(activity, 8);
                            listContainer.addView(card, lp);
                        }
                        if (items.size() >= currentLimit[0]) {
                            int moreFg = ContrastGuard.ensureContrast(
                                    p.tokens.accentText,
                                    ContrastGuard.compositeOver(p.accentSoft, p.baseBg),
                                    ContrastGuard.MIN_TEXT_CONTRAST);
                            TextView moreBtn = createMiniActionPill(activity, p, mediumTf,
                                    Translator.get(Keys.DeletedLoadMore), moreFg, p.accentSoft);
                            moreBtn.setMinimumHeight(UiSheetComponents.dp(activity, 42));
                            moreBtn.setOnClickListener(v -> {
                                currentLimit[0] += PAGE_SIZE;
                                if (reloadHolder[0] != null) reloadHolder[0].run();
                            });
                            listContainer.addView(moreBtn, UiSheetComponents.topMarginLp(activity, 10));
                        }
                    }
                });
            });
        };
        reloadHolder[0] = reload;

        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                searchQuery[0] = s != null ? s.toString().trim() : "";
                currentLimit[0] = PAGE_SIZE;
                if (pendingSearch[0] != null) mainHandler.removeCallbacks(pendingSearch[0]);
                pendingSearch[0] = reload;
                mainHandler.postDelayed(reload, 180L);
            }
        });

        clearChatBtn.setOnClickListener(v -> {
            final long targetDialog = selectedDialogId[0];
            if (targetDialog == 0L) return;
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.DeletedClearThisChat))
                    .setMessage(Translator.get(Keys.VaultClearEditedConfirm))
                    .setPositiveButton(Translator.get(Keys.ClearAction), () ->
                            MessageStorage.getStorage().post(() -> {
                                VaultDatabase db = VaultDatabase.getInstance();
                                int removed = db != null ? db.deleteEditedDialogEntries(account, targetDialog) : 0;
                                mainHandler.post(() -> {
                                    if (dismissed.get()) return;
                                    selectedDialogId[0] = 0L;
                                    UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                            String.format(Locale.getDefault(),
                                                    Translator.get(Keys.VaultClearedCount), removed));
                                    reload.run();
                                    onDataChanged.run();
                                });
                            }))
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show();
        });

        reload.run();
    }

    // =========================================================================
    // SHARED PACKAGE-PRIVATE HELPERS
    // =========================================================================

    static View buildEmptyCard(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, String titleText, String hintText) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(
                UiSheetComponents.dp(activity, 20),
                UiSheetComponents.dp(activity, 28),
                UiSheetComponents.dp(activity, 20),
                UiSheetComponents.dp(activity, 28));

        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextColor(p.textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        title.setTypeface(mediumTf);
        title.setGravity(Gravity.CENTER);
        card.addView(title, UiSheetComponents.matchWrap());

        TextView hint = new TextView(activity);
        hint.setText(hintText);
        hint.setTextColor(p.textSecondary);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(UiSheetComponents.dp(activity, 2f), 1f);
        LinearLayout.LayoutParams hLp = UiSheetComponents.matchWrap();
        hLp.topMargin = UiSheetComponents.dp(activity, 6);
        card.addView(hint, hLp);
        return card;
    }

    private static void addFilterChip(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            LinearLayout row,
            String text,
            boolean selected,
            Runnable onClick) {
        TextView chip = createSelectableChip(activity, p, mediumTf, text, selected);
        chip.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });
        LinearLayout.LayoutParams lp = UiSheetComponents.wrapWrap();
        lp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        row.addView(chip, lp);
    }

    static TextView createSelectableChip(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String text,
            boolean selected) {
        TextView chip = new TextView(activity);
        chip.setText(text);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        chip.setTypeface(mediumTf);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMinimumHeight(UiSheetComponents.dp(activity, 40));
        chip.setPadding(
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 8));
        float radius = UiSheetComponents.dp(activity, 14);
        if (selected) {
            chip.setBackground(UiDesign.createPrimaryButtonDrawable(p, radius));
            chip.setTextColor(p.tokens.onAccentText);
        } else {
            chip.setBackground(UiDesign.createPillDrawable(p, radius));
            chip.setTextColor(p.textPrimary);
        }
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        UiDesign.attachPressScale(chip);
        return chip;
    }

    static TextView createMiniActionPill(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String text,
            int textColor,
            int bgColor) {
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(UiSheetComponents.dp(activity, 40));
        btn.setPadding(
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(UiSheetComponents.dp(activity, 12));
        btn.setBackground(bg);
        btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 12)));
        UiDesign.attachPressScale(btn);
        return btn;
    }

    static TextView createSectionCaption(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(mediumTf);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return tv;
    }

    private static String trimChipTitle(String title, long dialogId) {
        String label = (title != null && !title.isEmpty()) ? title : ("ID " + dialogId);
        return label.length() > 20 ? (label.substring(0, 19) + "\u2026") : label;
    }

    static void copyToClipboard(Context ctx, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Vault", text));
            }
        } catch (Throwable ignored) {}
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }
}
