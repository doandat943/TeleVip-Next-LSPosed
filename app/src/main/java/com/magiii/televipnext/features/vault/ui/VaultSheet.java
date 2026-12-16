package com.magiii.televipnext.features.vault.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.VaultAccountStateBridge;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.messages.deleted.DeletedMessagesConfig;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.settings.SettingsSheetNavigationHost;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultLockConfig;
import com.magiii.televipnext.features.vault.VaultLockSession;
import com.magiii.televipnext.features.vault.VaultModels;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;

import java.lang.reflect.Constructor;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.features.messages.deleted.DeletedMessageStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
/**
 * Centralized 4-tab Vault bottom sheet for all archived sensitive/private data:
 * <ul>
 *     <li><b>Deleted</b>: archived deleted messages, media-type filters, inline thumbnails, search, per-chat chips, restore to chat DB</li>
 *     <li><b>Edited</b>: archived edit histories, search, per-chat chips, 1-tap full timeline &amp; word/line diff</li>
 *     <li><b>Secret</b>: auto-archived secret &amp; view-once media, thumbnails, open, share, jump, clear</li>
 *     <li><b>Manage</b>: delegated to {@link VaultManageTabPage}</li>
 * </ul>
 */
public final class VaultSheet {

    private static final UiOptionSpec OPT_RESTORE_CHAT =
            UiOptionSpec.of("RestoreChat", Keys.DeletedRestoreChat);
    private static final UiOptionSpec OPT_INCLUDE_DELETED =
            UiOptionSpec.of("IncludeDeleted", Keys.VaultIncludeDeleted);
    private static final UiOptionSpec OPT_INCLUDE_EDITED =
            UiOptionSpec.of("IncludeEdited", Keys.VaultIncludeEdited);
    private static final UiOptionSpec OPT_INCLUDE_SECRET =
            UiOptionSpec.of("IncludeSecret", Keys.VaultIncludeSecret);
    private static final UiOptionSpec OPT_INCLUDE_MEDIA =
            UiOptionSpec.of("IncludeMedia", Keys.VaultIncludeMedia, Keys.VaultIncludeMediaDesc);
    private static final UiOptionSpec OPT_INCLUDE_ACCOUNT_STATE =
            UiOptionSpec.of("IncludeAccountState", Keys.VaultIncludeAccountState, Keys.VaultIncludeAccountStateDesc);
    private static final UiOptionSpec OPT_ENCRYPT_BACKUP =
            UiOptionSpec.of("EncryptBackup", Keys.VaultEncryptBackup, Keys.VaultEncryptBackupDesc);
    private static final UiOptionSpec OPT_EXPORT =
            UiOptionSpec.of("Export", Keys.VaultExport);
    private static final UiOptionSpec OPT_IMPORT =
            UiOptionSpec.of("Import", Keys.VaultImport);
    private static final UiOptionSpec OPT_LOCK_TOGGLE =
            UiOptionSpec.of("LockToggle", Keys.VaultLockToggle, Keys.VaultLockToggleDesc);
    private static final UiOptionSpec OPT_LOCK_BIOMETRIC =
            UiOptionSpec.of("LockBiometric", Keys.VaultLockBiometric);
    private static final UiOptionSpec OPT_LOCK_FLAG_SECURE =
            UiOptionSpec.of("LockFlagSecure", Keys.VaultLockFlagSecure);
    private static final UiOptionSpec OPT_LOCK_AUTO_LOCK =
            UiOptionSpec.of("LockAutoLock", Keys.VaultLockAutoLock);
    private static final UiOptionSpec OPT_LOCK_CHANGE_PIN =
            UiOptionSpec.of("LockChangePin", Keys.VaultLockChangePin);
    private static final UiOptionSpec OPT_AUTO_CLEANUP =
            UiOptionSpec.of("AutoCleanup", Keys.DeletedAutoCleanup);
    private static final UiOptionSpec OPT_CLEAR_ALL =
            UiOptionSpec.of("ClearAll", Keys.VaultClearAll);

    public static final UiSheetSpec SPEC = UiSheetSpec.card(
                    Keys.Vault, UiSheetSpec.TAB_TOOLS, Keys.Vault)
            .keywords("vault archive backup export import zip json deleted edited secret media restore pin biometric kho ket")
            .options(
                    OPT_RESTORE_CHAT,
                    OPT_INCLUDE_DELETED,
                    OPT_INCLUDE_EDITED,
                    OPT_INCLUDE_SECRET,
                    OPT_INCLUDE_MEDIA,
                    OPT_INCLUDE_ACCOUNT_STATE,
                    OPT_ENCRYPT_BACKUP,
                    OPT_EXPORT,
                    OPT_IMPORT,
                    OPT_LOCK_TOGGLE,
                    OPT_LOCK_BIOMETRIC,
                    OPT_LOCK_FLAG_SECURE,
                    OPT_LOCK_AUTO_LOCK,
                    OPT_LOCK_CHANGE_PIN,
                    OPT_AUTO_CLEANUP,
                    OPT_CLEAR_ALL)
            .build();

    private static final int PAGE_SIZE = 40;

    private VaultSheet() {}

    public static void show(Context ctx, UiDesign.Palette palette, Runnable onChanged) {
        final String pendingOption = SettingsSheetNavigationHost.consumePendingOption(Keys.Vault);
        showInternal(ctx, palette, 0L, null, null, onChanged, true, pendingOption);
    }

    /**
     * Opens the Vault pre-filtered to {@code dialogId}, invoked from {@code ChatActivity}'s
     * 3-dot overflow menu. Users can freely switch between Deleted, Edited, and Manage tabs.
     */
    public static void showForChat(Context ctx, long dialogId, String chatTitle, Object activeChatActivity) {
        showInternal(ctx, null, dialogId, chatTitle, activeChatActivity, null, false, null);
    }

    private static void showInternal(
            Context ctx,
            final UiDesign.Palette palette,
            final long initialDialogId,
            final String initialChatTitle,
            final Object activeChatActivity,
            final Runnable onChanged,
            final boolean runInSettingsScope,
            final String pendingOption) {
        final Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        Runnable openBody = () -> openSheetUnlocked(
                activity, palette, initialDialogId, initialChatTitle, activeChatActivity, onChanged);
        Runnable openSheet = runInSettingsScope
                ? () -> SettingsSheetNavigationHost.runInSheetScope(Keys.Vault, pendingOption, openBody)
                : openBody;

        VaultLockConfig.State lockSt = VaultLockConfig.load(activity);
        if (lockSt.enabled && lockSt.hasPinConfigured()
                && !VaultLockSession.isUnlocked(lockSt, System.currentTimeMillis())) {
            VaultLockAuth.promptUnlock(activity, openSheet);
            return;
        }
        openSheet.run();
    }

    private static void openSheetUnlocked(
            final Activity activity,
            UiDesign.Palette palette,
            final long initialDialogId,
            final String initialChatTitle,
            final Object activeChatActivity,
            final Runnable onChanged) {
        if (activity == null || activity.isFinishing()) return;

        try {
            final UiDesign.Palette p = palette != null ? palette : UiDesign.Palette.of(Theme.isLight());
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
            final boolean rtl = Translator.isRtl();
            final int[] activeAccount = {UserConfig.getSelectedAccount()};
            final Runnable[] pendingDeletedSearch = new Runnable[1];
            final Runnable[] pendingEditedSearch = new Runnable[1];
            final Runnable[] pendingSecretSearch = new Runnable[1];
            final AtomicBoolean dismissed = new AtomicBoolean(false);

            final int initialTab;
            if (ShowDeletedMessages.isAnyScopeEnabled()) {
                initialTab = 0;
            } else if (ConfigManager.editHistory != null && ConfigManager.editHistory.isEnable()) {
                initialTab = 1;
            } else if (ConfigManager.secretMediaSave != null && ConfigManager.secretMediaSave.isEnable()) {
                initialTab = 2;
            } else {
                initialTab = 0;
            }

            final String headerSub = (initialDialogId != 0L && initialChatTitle != null && !initialChatTitle.isEmpty())
                    ? initialChatTitle : Translator.get(Keys.VaultSubtitle);

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.Vault), headerSub, 0.92f, 780);
            final UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();
            VaultLockSession.onVaultOpened();
            VaultLockConfig.State initLock = VaultLockConfig.load(activity);
            if (initLock.enabled && initLock.hasPinConfigured() && initLock.flagSecureEnabled
                    && sheet.dialog != null && sheet.dialog.getWindow() != null) {
                sheet.dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }

            final Runnable[] reloadDeleted = new Runnable[1];
            final Runnable[] reloadEdited = new Runnable[1];
            final Runnable[] reloadSecret = new Runnable[1];
            final Runnable[] reloadManage = new Runnable[1];
            final Runnable[] resetDeletedFilters = new Runnable[1];
            final Runnable[] resetEditedFilters = new Runnable[1];
            final Runnable[] resetSecretFilters = new Runnable[1];

            final Runnable notifyAllChanged = () -> {
                if (reloadDeleted[0] != null) reloadDeleted[0].run();
                if (reloadEdited[0] != null) reloadEdited[0].run();
                if (reloadSecret[0] != null) reloadSecret[0].run();
                if (reloadManage[0] != null) reloadManage[0].run();
                if (onChanged != null) onChanged.run();
            };

            if (initialDialogId == 0L) {
                final List<VaultAccountStateBridge.AccountOption> loggedInAccounts =
                        VaultAccountStateBridge.listLoggedInAccounts();
                if (loggedInAccounts.size() > 1) {
                    HorizontalScrollView accountScroll = new HorizontalScrollView(activity);
                    accountScroll.setHorizontalScrollBarEnabled(false);
                    accountScroll.setFillViewport(true);
                    accountScroll.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                    accountScroll.setPadding(
                            UiSheetComponents.dp(activity, 14), 0,
                            UiSheetComponents.dp(activity, 14), 0);
                    accountScroll.setClipToPadding(false);

                    final LinearLayout accountRow = new LinearLayout(activity);
                    accountRow.setOrientation(LinearLayout.HORIZONTAL);
                    accountRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                    accountRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    accountScroll.addView(accountRow, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                    final Runnable[] renderAccounts = new Runnable[1];
                    renderAccounts[0] = () -> {
                        accountRow.removeAllViews();
                        for (final VaultAccountStateBridge.AccountOption opt : loggedInAccounts) {
                            addFilterChip(activity, p, mediumTf, accountRow,
                                    opt.chipLabel(), opt.account == activeAccount[0], () -> {
                                        if (opt.account == activeAccount[0]) return;
                                        activeAccount[0] = opt.account;
                                        if (resetDeletedFilters[0] != null) resetDeletedFilters[0].run();
                                        if (resetEditedFilters[0] != null) resetEditedFilters[0].run();
                                        if (resetSecretFilters[0] != null) resetSecretFilters[0].run();
                                        renderAccounts[0].run();
                                        notifyAllChanged.run();
                                    });
                        }
                    };
                    renderAccounts[0].run();

                    LinearLayout.LayoutParams accLp = UiSheetComponents.matchWrap();
                    accLp.bottomMargin = UiSheetComponents.dp(activity, 8);
                    sheet.addPinnedHeader(accountScroll, accLp);
                }
            }

            final UiBottomSheet.TabController tabs = ui.tabs(
                    initialTab,
                    Keys.VaultTabDeleted,
                    Keys.VaultTabEdited,
                    Keys.VaultTabSecret,
                    Keys.VaultTabManage);

            final LinearLayout deletedContainer = tabs.pages[0];
            final LinearLayout editedContainer = tabs.pages[1];
            final LinearLayout secretContainer = tabs.pages[2];
            final LinearLayout manageContainer = tabs.pages[3];

            buildDeletedTab(
                    activity, sheet, p, mediumTf, rtl, activeAccount, dismissed,
                    pendingDeletedSearch,
                    initialDialogId, initialChatTitle, activeChatActivity,
                    deletedContainer, reloadDeleted, resetDeletedFilters, () -> {
                        if (reloadManage[0] != null) reloadManage[0].run();
                        if (onChanged != null) onChanged.run();
                    }, ui);

            buildEditedTab(
                    activity, sheet, p, mediumTf, rtl, activeAccount, dismissed,
                    pendingEditedSearch,
                    initialDialogId, initialChatTitle, activeChatActivity,
                    editedContainer, reloadEdited, resetEditedFilters, () -> {
                        if (reloadManage[0] != null) reloadManage[0].run();
                        if (onChanged != null) onChanged.run();
                    });

            buildSecretTab(
                    activity, sheet, p, mediumTf, rtl, activeAccount, dismissed,
                    pendingSecretSearch,
                    initialDialogId, initialChatTitle, activeChatActivity,
                    secretContainer, reloadSecret, resetSecretFilters, () -> {
                        if (reloadManage[0] != null) reloadManage[0].run();
                        if (onChanged != null) onChanged.run();
                    });

            VaultManageTabPage.build(
                    activity, sheet, p, mediumTf, rtl, activeAccount, dismissed,
                    manageContainer, reloadManage, notifyAllChanged);
            bindManageTabOptions(manageContainer, ui);

            tabs.setOnTabChangedListener(index -> {
                if (index == 0 && reloadDeleted[0] != null) reloadDeleted[0].run();
                else if (index == 1 && reloadEdited[0] != null) reloadEdited[0].run();
                else if (index == 2 && reloadSecret[0] != null) reloadSecret[0].run();
                else if (index == 3 && reloadManage[0] != null) reloadManage[0].run();
            });

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                UiFilePicker.clearPendingCallback();
                if (pendingDeletedSearch[0] != null) {
                    MainThread.removeCallbacks(pendingDeletedSearch[0]);
                    pendingDeletedSearch[0] = null;
                }
                if (pendingEditedSearch[0] != null) {
                    MainThread.removeCallbacks(pendingEditedSearch[0]);
                    pendingEditedSearch[0] = null;
                }
                if (pendingSecretSearch[0] != null) {
                    MainThread.removeCallbacks(pendingSecretSearch[0]);
                    pendingSecretSearch[0] = null;
                }
                VaultLockSession.onVaultClosed(activity, System.currentTimeMillis());
            });

            sheet.present(p.light);
        } catch (Throwable t) {
            VaultLockSession.onVaultClosed(activity, System.currentTimeMillis());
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
            final int[] activeAccount,
            final AtomicBoolean dismissed,
            final Runnable[] pendingSearch,
            final long initialDialogId,
            final String initialChatTitle,
            final Object activeChatActivity,
            final LinearLayout parent,
            final Runnable[] reloadHolder,
            final Runnable[] resetHolder,
            final Runnable onDataChanged,
            final UiSheetScope ui) {

        final long[] selectedDialogId = {initialDialogId};
        final int[] selectedMediaFilter = {VaultDatabase.MEDIA_FILTER_ALL};
        final String[] searchQuery = {""};
        final int[] currentLimit = {PAGE_SIZE};
        final AtomicInteger reloadGen = new AtomicInteger(0);
        resetHolder[0] = () -> {
            selectedDialogId[0] = 0L;
            selectedMediaFilter[0] = VaultDatabase.MEDIA_FILTER_ALL;
            currentLimit[0] = PAGE_SIZE;
        };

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
        statsTv.setText(Translator.get(Keys.DeletedStatsFormat, 0, 0, "0 KB"));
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

        // Media-type filter chips
        HorizontalScrollView mediaChipsScroll = new HorizontalScrollView(activity);
        mediaChipsScroll.setHorizontalScrollBarEnabled(false);
        mediaChipsScroll.setFillViewport(true);
        mediaChipsScroll.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        final LinearLayout mediaChipsRow = new LinearLayout(activity);
        mediaChipsRow.setOrientation(LinearLayout.HORIZONTAL);
        mediaChipsRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        mediaChipsRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        mediaChipsScroll.addView(mediaChipsRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(mediaChipsScroll, UiSheetComponents.topMarginLp(activity, 10));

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
        parent.addView(chipsScroll, UiSheetComponents.topMarginLp(activity, 8));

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
            final int acc = activeAccount[0];
            final int mediaFilter = selectedMediaFilter[0];
            ModuleStorage.getStorage().post(() -> {
                if (myGen != reloadGen.get()) return;
                VaultDatabase db = VaultDatabase.getInstance();
                final Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(acc);
                if (selectedDialogId[0] != 0L && concealed.contains(selectedDialogId[0])) {
                    selectedDialogId[0] = 0L;
                }
                final VaultModels.VaultStats stats = db != null
                        ? db.getStats(acc, concealed)
                        : new VaultModels.VaultStats(0, 0, 0, 0, 0, 0L, 0L);
                final List<VaultModels.DialogSummary> dialogs = db != null
                        ? db.listDeletedDialogs(acc, concealed) : new ArrayList<>();
                final List<VaultModels.DeletedEntry> entries = db != null
                        ? db.listDeletedEntries(acc, selectedDialogId[0], searchQuery[0], mediaFilter,
                                currentLimit[0], 0, concealed)
                        : new ArrayList<>();

                MainThread.post(() -> {
                    if (dismissed.get() || activity.isFinishing() || myGen != reloadGen.get()) return;
                    statsTv.setText(Translator.get(
                            Keys.DeletedStatsFormat,
                            stats.deletedCount,
                            stats.deletedDialogs,
                            formatSize(stats.totalBytes())));

                    renderDeletedMediaFilterChips(activity, p, mediumTf, mediaChipsRow, selectedMediaFilter,
                            currentLimit, reloadHolder);

                    chipsRow.removeAllViews();
                    addFilterChip(activity, p, mediumTf, chipsRow,
                            Translator.get(Keys.CommonCountBadge, Translator.get(Keys.DeletedFilterAll), stats.deletedCount),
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
                                Translator.get(Keys.CommonCountBadge, label, ds.count),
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
                        SimpleDateFormat timeFmt = new SimpleDateFormat("MM-dd HH:mm", Translator.getCurrentLocale());
                        int rawBadgeColor = DeletedMessagesConfig.resolveActiveBadgeColor();
                        for (int i = 0; i < entries.size(); i++) {
                            View card = VaultTimelineEntryCardBuilder.buildDeletedEntryCard(
                                    activity, sheet, p, mediumTf, rtl, entries.get(i), timeFmt, rawBadgeColor,
                                    activeChatActivity, dismissed, reloadGen, myGen, () -> {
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
                if (pendingSearch[0] != null) MainThread.removeCallbacks(pendingSearch[0]);
                pendingSearch[0] = reload;
                MainThread.postDelayed(reload, 180L);
            }
        });

        clearChatBtn.setOnClickListener(v -> {
            final long targetDialog = selectedDialogId[0];
            if (targetDialog == 0L) return;
            final int acc = activeAccount[0];
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.DeletedClearThisChat))
                    .setMessage(Translator.get(Keys.ClearDeletedConfirm))
                    .setPositiveButton(Translator.get(Keys.ClearAction), () ->
                            DeletedMessageStorage.clearDialogDeletedMessages(
                                    MessagesStorage.getInstance(acc), targetDialog, count -> {
                                        if (dismissed.get()) return;
                                        selectedDialogId[0] = 0L;
                                        String msg = count > 0
                                                ? Translator.get(Keys.ClearedDeletedCount, count)
                                                : Translator.get(Keys.NoDeletedMessages);
                                        sheet.showToast(msg);
                                        reload.run();
                                        onDataChanged.run();
                                    }))
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show();
        });

        restoreBtn.setOnClickListener(v -> {
            if (!restoreBtn.isEnabled()) return;
            DeletedMessageStorage.restoreArchivedMessagesToStorage(
                    MessagesStorage.getInstance(activeAccount[0]),
                    selectedDialogId[0],
                    count -> {
                        if (dismissed.get()) return;
                        String msg = count > 0
                                ? Translator.get(Keys.DeletedRestoredCount, count)
                                : Translator.get(Keys.DeletedNothingToRestore);
                        sheet.showToast(msg);
                    });
        });
        ui.bind(restoreBtn, OPT_RESTORE_CHAT);

        reload.run();
    }

    private static void renderDeletedMediaFilterChips(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            LinearLayout row,
            final int[] selectedMediaFilter,
            final int[] currentLimit,
            final Runnable[] reloadHolder) {
        row.removeAllViews();
        final int[] ids = {
                VaultDatabase.MEDIA_FILTER_ALL,
                VaultDatabase.MEDIA_FILTER_TEXT,
                VaultDatabase.MEDIA_FILTER_PHOTO,
                VaultDatabase.MEDIA_FILTER_VIDEO,
                VaultDatabase.MEDIA_FILTER_VOICE,
                VaultDatabase.MEDIA_FILTER_FILE
        };
        final String[] labels = {
                Translator.get(Keys.DeletedFilterAll),
                Translator.get(Keys.VaultFilterText),
                Translator.get(Keys.VaultFilterPhoto),
                Translator.get(Keys.VaultFilterVideo),
                Translator.get(Keys.VaultFilterVoice),
                Translator.get(Keys.VaultFilterFile)
        };
        for (int i = 0; i < ids.length; i++) {
            final int filterId = ids[i];
            addFilterChip(activity, p, mediumTf, row, labels[i], selectedMediaFilter[0] == filterId, () -> {
                if (selectedMediaFilter[0] == filterId) return;
                selectedMediaFilter[0] = filterId;
                currentLimit[0] = PAGE_SIZE;
                if (reloadHolder[0] != null) reloadHolder[0].run();
            });
        }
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
            final int[] activeAccount,
            final AtomicBoolean dismissed,
            final Runnable[] pendingSearch,
            final long initialDialogId,
            final String initialChatTitle,
            final Object activeChatActivity,
            final LinearLayout parent,
            final Runnable[] reloadHolder,
            final Runnable[] resetHolder,
            final Runnable onDataChanged) {

        final long[] selectedDialogId = {initialDialogId};
        final String[] searchQuery = {""};
        final int[] currentLimit = {PAGE_SIZE};
        final AtomicInteger reloadGen = new AtomicInteger(0);
        resetHolder[0] = () -> {
            selectedDialogId[0] = 0L;
            currentLimit[0] = PAGE_SIZE;
        };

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
        statsTv.setText(Translator.get(Keys.VaultEditedStatsFormat, 0, 0, 0));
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
            final int acc = activeAccount[0];
            ModuleStorage.getStorage().post(() -> {
                if (myGen != reloadGen.get()) return;
                VaultDatabase db = VaultDatabase.getInstance();
                final Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(acc);
                if (selectedDialogId[0] != 0L && concealed.contains(selectedDialogId[0])) {
                    selectedDialogId[0] = 0L;
                }
                final VaultModels.VaultStats stats = db != null
                        ? db.getStats(acc, concealed)
                        : new VaultModels.VaultStats(0, 0, 0, 0, 0, 0L, 0L);
                final List<VaultModels.DialogSummary> dialogs = db != null
                        ? db.listEditedDialogs(acc, concealed) : new ArrayList<>();
                final List<VaultModels.EditedMessageSummary> items = db != null
                        ? db.listEditedMessages(acc, selectedDialogId[0], searchQuery[0], currentLimit[0], 0, concealed)
                        : new ArrayList<>();

                MainThread.post(() -> {
                    if (dismissed.get() || activity.isFinishing() || myGen != reloadGen.get()) return;
                    statsTv.setText(Translator.get(
                            Keys.VaultEditedStatsFormat,
                            stats.editedMessageCount,
                            stats.editedVersionCount,
                            stats.editedDialogs));

                    chipsRow.removeAllViews();
                    addFilterChip(activity, p, mediumTf, chipsRow,
                            Translator.get(Keys.CommonCountBadge, Translator.get(Keys.DeletedFilterAll), stats.editedMessageCount),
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
                                Translator.get(Keys.CommonCountBadge, label, ds.count),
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
                        SimpleDateFormat timeFmt = new SimpleDateFormat("MM-dd HH:mm", Translator.getCurrentLocale());
                        for (int i = 0; i < items.size(); i++) {
                            View card = VaultTimelineEntryCardBuilder.buildEditedEntryCard(
                                    activity, sheet, p, mediumTf, rtl, items.get(i), timeFmt,
                                    activeChatActivity, dismissed, () -> {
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
                if (pendingSearch[0] != null) MainThread.removeCallbacks(pendingSearch[0]);
                pendingSearch[0] = reload;
                MainThread.postDelayed(reload, 180L);
            }
        });

        clearChatBtn.setOnClickListener(v -> {
            final long targetDialog = selectedDialogId[0];
            if (targetDialog == 0L) return;
            final int acc = activeAccount[0];
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.DeletedClearThisChat))
                    .setMessage(Translator.get(Keys.VaultClearEditedConfirm))
                    .setPositiveButton(Translator.get(Keys.ClearAction), () ->
                            ModuleStorage.getStorage().post(() -> {
                                VaultDatabase db = VaultDatabase.getInstance();
                                int removed = db != null ? db.deleteEditedDialogEntries(acc, targetDialog) : 0;
                                MainThread.post(() -> {
                                    if (dismissed.get()) return;
                                    selectedDialogId[0] = 0L;
                                    sheet.showToast(Translator.get(Keys.VaultClearedCount, removed));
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
    // TAB 2: SECRET / VIEW-ONCE MEDIA
    // =========================================================================

    private static void buildSecretTab(
            final Activity activity,
            final UiBottomSheet sheet,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final int[] activeAccount,
            final AtomicBoolean dismissed,
            final Runnable[] pendingSearch,
            final long initialDialogId,
            final String initialChatTitle,
            final Object activeChatActivity,
            final LinearLayout parent,
            final Runnable[] reloadHolder,
            final Runnable[] resetHolder,
            final Runnable onDataChanged) {

        final long[] selectedDialogId = {initialDialogId};
        final String[] searchQuery = {""};
        final int[] currentLimit = {PAGE_SIZE};
        final AtomicInteger reloadGen = new AtomicInteger(0);
        resetHolder[0] = () -> {
            selectedDialogId[0] = 0L;
            currentLimit[0] = PAGE_SIZE;
        };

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
        statsTv.setText(Translator.get(Keys.VaultSecretStatsFormat, 0, 0));
        headerCard.addView(statsTv, UiSheetComponents.matchWrap());
        parent.addView(headerCard, UiSheetComponents.matchWrap());

        EditText searchEt = UiDialog.createEditText(
                activity, Translator.get(Keys.DeletedSearchHint), InputType.TYPE_CLASS_TEXT);
        parent.addView(searchEt, UiSheetComponents.topMarginLp(activity, 10));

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

        final LinearLayout listContainer = new LinearLayout(activity);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        parent.addView(listContainer, UiSheetComponents.topMarginLp(activity, 10));

        final Runnable reload = () -> {
            final int myGen = reloadGen.incrementAndGet();
            final int acc = activeAccount[0];
            ModuleStorage.getStorage().post(() -> {
                if (myGen != reloadGen.get()) return;
                VaultDatabase db = VaultDatabase.getInstance();
                final Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(acc);
                if (selectedDialogId[0] != 0L && concealed.contains(selectedDialogId[0])) {
                    selectedDialogId[0] = 0L;
                }
                final VaultModels.VaultStats stats = db != null
                        ? db.getStats(acc, concealed)
                        : new VaultModels.VaultStats(0, 0, 0, 0, 0, 0L, 0L);
                final List<VaultModels.DialogSummary> dialogs = db != null
                        ? db.listSecretMediaDialogs(acc, concealed) : new ArrayList<>();
                final List<VaultModels.SecretMediaEntry> items = db != null
                        ? db.listSecretMedia(acc, selectedDialogId[0], searchQuery[0], currentLimit[0], 0, concealed)
                        : new ArrayList<>();

                MainThread.post(() -> {
                    if (dismissed.get() || activity.isFinishing() || myGen != reloadGen.get()) return;
                    statsTv.setText(Translator.get(
                            Keys.VaultSecretStatsFormat,
                            stats.secretMediaCount,
                            stats.secretMediaDialogs));

                    chipsRow.removeAllViews();
                    addFilterChip(activity, p, mediumTf, chipsRow,
                            Translator.get(Keys.CommonCountBadge, Translator.get(Keys.DeletedFilterAll), stats.secretMediaCount),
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
                                Translator.get(Keys.CommonCountBadge, label, ds.count),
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
                                Translator.get(Keys.VaultSecretEmpty),
                                Translator.get(Keys.VaultSecretEmptyHint)), UiSheetComponents.matchWrap());
                    } else {
                        SimpleDateFormat timeFmt = new SimpleDateFormat("MM-dd HH:mm", Translator.getCurrentLocale());
                        for (int i = 0; i < items.size(); i++) {
                            View card = VaultTimelineEntryCardBuilder.buildSecretMediaCard(
                                    activity, sheet, p, mediumTf, rtl, items.get(i), timeFmt,
                                    activeChatActivity, dismissed, reloadGen, myGen, () -> {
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
                if (pendingSearch[0] != null) MainThread.removeCallbacks(pendingSearch[0]);
                pendingSearch[0] = reload;
                MainThread.postDelayed(reload, 180L);
            }
        });

        clearChatBtn.setOnClickListener(v -> {
            final long targetDialog = selectedDialogId[0];
            if (targetDialog == 0L) return;
            final int acc = activeAccount[0];
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.DeletedClearThisChat))
                    .setMessage(Translator.get(Keys.VaultClearSecretConfirm))
                    .setPositiveButton(Translator.get(Keys.ClearAction), () ->
                            ModuleStorage.getStorage().post(() -> {
                                VaultDatabase db = VaultDatabase.getInstance();
                                int removed = db != null ? db.deleteSecretMediaDialogEntries(acc, targetDialog) : 0;
                                MainThread.post(() -> {
                                    if (dismissed.get()) return;
                                    selectedDialogId[0] = 0L;
                                    sheet.showToast(Translator.get(Keys.VaultClearedCount, removed));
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

    private static void bindManageTabOptions(LinearLayout parent, UiSheetScope ui) {
        if (parent == null || ui == null) return;

        LinearLayout storageCard = findDirectLinearCard(parent, Translator.get(Keys.VaultSectionStorage));
        if (storageCard != null) {
            ui.bind(storageCard, Keys.VaultSectionStorage);
        }

        LinearLayout backupCard = findDirectLinearCard(parent, Translator.get(Keys.VaultSectionBackup));
        if (backupCard != null) {
            ui.bind(findChildContainingText(backupCard, Translator.get(Keys.VaultSectionBackup)),
                    Keys.VaultSectionBackup);
            ui.bind(findChildContainingText(backupCard, Translator.get(OPT_INCLUDE_DELETED.titleKey)),
                    OPT_INCLUDE_DELETED);
            ui.bind(findChildContainingText(backupCard, Translator.get(OPT_INCLUDE_EDITED.titleKey)),
                    OPT_INCLUDE_EDITED);
            ui.bind(findChildContainingText(backupCard, Translator.get(OPT_INCLUDE_SECRET.titleKey)),
                    OPT_INCLUDE_SECRET);
            ui.bind(findChildContainingText(backupCard, Translator.get(OPT_INCLUDE_MEDIA.titleKey)),
                    OPT_INCLUDE_MEDIA);
            ui.bind(findChildContainingText(backupCard, Translator.get(OPT_INCLUDE_ACCOUNT_STATE.titleKey)),
                    OPT_INCLUDE_ACCOUNT_STATE);
            ui.bind(findChildContainingText(backupCard, Translator.get(OPT_ENCRYPT_BACKUP.titleKey)),
                    OPT_ENCRYPT_BACKUP);
            ui.bind(findDescendantByText(backupCard, Translator.get(OPT_EXPORT.titleKey)),
                    OPT_EXPORT);
            ui.bind(findDescendantByText(backupCard, Translator.get(OPT_IMPORT.titleKey)),
                    OPT_IMPORT);
        }

        LinearLayout securityCard = findDirectLinearCard(parent, Translator.get(Keys.VaultSectionSecurity));
        if (securityCard != null) {
            ui.bind(findChildContainingText(securityCard, Translator.get(Keys.VaultSectionSecurity)),
                    Keys.VaultSectionSecurity);
            ui.bind(findChildContainingText(securityCard, Translator.get(OPT_LOCK_TOGGLE.titleKey)),
                    OPT_LOCK_TOGGLE);
            View detailsWrap = findChildContainingText(securityCard, Translator.get(OPT_LOCK_BIOMETRIC.titleKey));
            if (detailsWrap instanceof ViewGroup) {
                ViewGroup lockDetails = (ViewGroup) detailsWrap;
                ui.bind(findChildContainingText(lockDetails, Translator.get(OPT_LOCK_BIOMETRIC.titleKey)),
                        OPT_LOCK_BIOMETRIC);
                ui.bind(findChildContainingText(lockDetails, Translator.get(OPT_LOCK_FLAG_SECURE.titleKey)),
                        OPT_LOCK_FLAG_SECURE);
                ui.bind(findChildContainingText(lockDetails, Translator.get(OPT_LOCK_AUTO_LOCK.titleKey)),
                        OPT_LOCK_AUTO_LOCK);
                ui.bind(findChildContainingText(lockDetails, Translator.get(OPT_LOCK_CHANGE_PIN.titleKey)),
                        OPT_LOCK_CHANGE_PIN);
            }
        }

        LinearLayout ttlCard = findDirectLinearCard(parent, Translator.get(OPT_AUTO_CLEANUP.titleKey));
        if (ttlCard != null) {
            ui.bind(ttlCard, OPT_AUTO_CLEANUP);
        }

        LinearLayout dangerCard = findDirectLinearCard(parent, Translator.get(OPT_CLEAR_ALL.titleKey));
        if (dangerCard != null) {
            ui.bind(findChildContainingText(dangerCard, Translator.get(Keys.ClearDeletedMessages)),
                    Keys.ClearDeletedMessages);
            ui.bind(findChildContainingText(dangerCard, Translator.get(Keys.VaultClearEdited)),
                    Keys.VaultClearEdited);
            ui.bind(findChildContainingText(dangerCard, Translator.get(Keys.VaultClearSecret)),
                    Keys.VaultClearSecret);
            ui.bind(findChildContainingText(dangerCard, Translator.get(OPT_CLEAR_ALL.titleKey)),
                    OPT_CLEAR_ALL);
        }
    }

    private static LinearLayout findDirectLinearCard(LinearLayout container, String targetText) {
        if (container == null || TextUtils.isEmpty(targetText)) return null;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (child instanceof LinearLayout && containsExactText(child, targetText)) {
                return (LinearLayout) child;
            }
        }
        return null;
    }

    private static View findChildContainingText(ViewGroup container, String targetText) {
        if (container == null || TextUtils.isEmpty(targetText)) return null;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (containsExactText(child, targetText)) {
                return child;
            }
        }
        return null;
    }

    private static View findDescendantByText(View root, String targetText) {
        if (root == null || TextUtils.isEmpty(targetText)) return null;
        if (root instanceof TextView) {
            CharSequence cs = ((TextView) root).getText();
            return cs != null && targetText.equals(cs.toString()) ? root : null;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View match = findDescendantByText(vg.getChildAt(i), targetText);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static boolean containsExactText(View view, String targetText) {
        return findDescendantByText(view, targetText) != null;
    }

    private static String trimChipTitle(String title, long dialogId) {
        String label = (title != null && !title.isEmpty()) ? title : ("ID " + dialogId);
        return label.length() > 20 ? (label.substring(0, 19) + "\u2026") : label;
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }
}
