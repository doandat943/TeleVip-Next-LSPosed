package com.magiii.televipnext.features.ui.remarks;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.StyleSpan;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ghost.GhostQuickToggle;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.menus.ChatMenuHubHooks;
import com.magiii.televipnext.features.menus.PopupMenuStyler;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.telegram.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.xposed.pipelines.ActiveChatTracker;
import com.magiii.televipnext.xposed.pipelines.ActiveDialogsTracker;
import com.magiii.televipnext.xposed.pipelines.FragmentLifecyclePipeline;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.LongPredicate;
import java.util.function.ToLongFunction;

/**
 * UI-boundary hooks applying Local Chat Remarks without mutating persistent {@code TLRPC} models:
 * <ul>
 *     <li>{@code DialogCell#buildLayout} — scoped UI-thread swap-and-restore preserving native
 *         layout width, icons, ellipsize, and ScreenPrivacy draw-time precedence.</li>
 *     <li>{@code SimpleTextView#setTextForce} — intercepts {@code ChatActivity} headers,
 *         {@code ProfileActivity} headers, and {@code UserCell} rows in one hook.</li>
 *     <li>{@code DialogsSearchAdapter} — renames search results and injects remark-matched chats
 *         when searching by remark.</li>
 *     <li>{@code DialogsActivity} ActionMode — single-select "Set Remark" overflow action ({@code -101}).</li>
 * </ul>
 */
public final class ChatRemarksHooks {

    // Signed-byte ID distinct from ChatMenuHub (-128..-102), Dialogs ActionMode (-122..-120), MainHub (-90..-81).
    static final int ID_DIALOGS_SET_REMARK = -101;
    private static final int TAG_DIALOG_CELL_REGISTERED = 0x5456_5201;
    private static final int TAG_ACTION_MODE_REMARK_INJECTED = 0x5456_5202;
    private static final int TAG_DIALOG_CELL_GEN = 0x5456_5203;
    private static final String EXTRA_DIALOG_SWAP_BACKUP = "tv_chat_remark_swap_backup";

    private static final int TYPE_CHAT_HEADER = 1;
    private static final int TYPE_PROFILE_HEADER = 2;
    private static final int TYPE_USER_CELL = 3;

    private static volatile boolean initialized = false;
    private static volatile boolean renderHooksInstalled = false;
    private static final AtomicInteger REMARKS_GEN = new AtomicInteger(1);

    private static final ThreadLocal<Boolean> IN_REMARK_APPLY =
            ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final Map<View, Boolean> LIVE_DIALOG_CELLS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, TitleBinding> TRACKED_TITLE_VIEWS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, WeakReference<Object>> DIALOGS_LISTENER_MAP =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Class<?>> HOOKED_DIALOGS_CLICK_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Object, SearchState> SEARCH_STATES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> LIVE_SEARCH_ADAPTERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Integer> FRAGMENT_REFRESH_GEN =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ConcurrentHashMap<String, Object> STORAGE_ENTITY_CACHE =
            new ConcurrentHashMap<>();
    private static final Set<String> STORAGE_LOOKUP_IN_FLIGHT =
            Collections.synchronizedSet(new HashSet<>());
    private static final ExecutorService STORAGE_LOOKUP_EXEC =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "tv-remark-lookup");
                t.setDaemon(true);
                return t;
            });

    private static volatile Class<?> simpleTextViewClass;
    private static volatile Class<?> userCellClass;
    private static volatile Class<?> dialogCellClass;
    private static volatile Class<?> dialogsActivityClass;
    private static volatile Class<?> chatActivityClass;
    private static volatile Class<?> profileActivityClass;
    private static volatile Class<?> tlUserClass;
    private static volatile Class<?> tlChatClass;

    private static volatile Method stvGetTextMethod;
    private static volatile Method stvSetTextForceMethod;
    private static volatile Method stvGetTextPaintMethod;
    private static volatile Field stvTextPaintField;

    private static volatile Method dialogCellBuildLayoutMethod;
    private static volatile Field dialogCellChatField;
    private static volatile Field dialogCellUserField;
    private static volatile Field dialogCellAccountField;
    private static volatile Field dialogCellUpdateHelperField;
    private static volatile Field updateHelperLastDialogIdField;
    private static volatile boolean updateHelperLastDialogIdScanned;

    private static volatile Field userCellCurrentObjectField;
    private static volatile boolean userCellObjectScanned;
    private static volatile Field searchResultField;
    private static volatile Field searchResultNamesField;
    private static volatile Field searchLastQueryField;
    private static volatile Field searchAccountField;
    private static volatile Method searchNotifyMethod;
    private static volatile Field listModCountField;
    private static volatile boolean listModCountChecked;
    private static volatile Method storageGetChatSyncMethod;
    private static volatile Method storageGetUserSyncMethod;
    private static volatile boolean storageSyncScanned;
    private static volatile String activeSearchQueryForProfileCell = "";

    private ChatRemarksHooks() {}

    private static final class TitleBinding {
        int account;
        long dialogId;
        final int type;
        final WeakReference<Object> ownerRef;
        CharSequence lastRealText;

        TitleBinding(int account, long dialogId, int type, Object owner) {
            this.account = account;
            this.dialogId = dialogId;
            this.type = type;
            this.ownerRef = owner != null ? new WeakReference<>(owner) : null;
        }

        boolean matches(int targetAccount, long targetDialogId) {
            if (targetDialogId == 0L) return true;
            return account == targetAccount && dialogId == targetDialogId;
        }
    }

    private static final class DialogTitleBackup {
        final Object target;
        final Field f1;
        final Object orig1;
        final Field f2;
        final Object orig2;
        final Field boolField;
        final boolean origBool;

        DialogTitleBackup(
                Object target, Field f1, Object orig1, Field f2, Object orig2,
                Field boolField, boolean origBool) {
            this.target = target;
            this.f1 = f1;
            this.orig1 = orig1;
            this.f2 = f2;
            this.orig2 = orig2;
            this.boolField = boolField;
            this.origBool = origBool;
        }

        void restore() {
            try {
                if (f1 != null) f1.set(target, orig1);
            } catch (Throwable ignored) {}
            try {
                if (f2 != null) f2.set(target, orig2);
            } catch (Throwable ignored) {}
            try {
                if (boolField != null) boolField.setBoolean(target, origBool);
            } catch (Throwable ignored) {}
        }
    }

    static final class SearchState {
        String lastQuery = "";
        String lastAppliedNormQuery = "";
        int lastGen = -1;
        int lastConfigVer = -1;
        Object lastSrRef;
        int lastSrModToken = Integer.MIN_VALUE;
        final Set<Long> injectedIds = new LinkedHashSet<>();
    }

    public static void init() {
        if (!initialized) {
            synchronized (ChatRemarksHooks.class) {
                if (!initialized) {
                    initialized = true;
                    try {
                        hookDialogsActionMode();
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            }
        }
        if (ChatRemarksConfig.countAll() > 0) {
            ensureRenderHooksInstalled();
        }
    }

    public static void ensureRenderHooksInstalled() {
        if (renderHooksInstalled) return;
        synchronized (ChatRemarksHooks.class) {
            if (renderHooksInstalled) return;
            renderHooksInstalled = true;
        }
        try {
            tlUserClass = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
            tlChatClass = ClassLoad.getClass(ClassNames.TLRPC_CHAT, Utils.classLoader, false);
            simpleTextViewClass = ClassLoad.getClass(ClassNames.SIMPLE_TEXT_VIEW, Utils.classLoader, false);
            userCellClass = ClassLoad.getClass(ClassNames.USER_CELL, Utils.classLoader, false);
            dialogsActivityClass = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
            chatActivityClass = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            profileActivityClass = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);

            resolveSimpleTextViewAccessors();
            hookDialogCell();
            hookSimpleTextView();
            hookChatHeaderTracking();
            hookProfileActivity();
            hookProfileSearchCell();
            hookDialogsSearchAdapter();
            hookFragmentResumeRefresh();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void resolveSimpleTextViewAccessors() {
        if (simpleTextViewClass == null) return;
        String getTextName = Obfuscate.getMethodName("SimpleTextView", "getText");
        stvGetTextMethod = ReflectHelper.findMethodInHierarchy(simpleTextViewClass, getTextName);
        if (stvGetTextMethod == null && !"getText".equals(getTextName)) {
            stvGetTextMethod = ReflectHelper.findMethodInHierarchy(simpleTextViewClass, "getText");
        }
        String setForceName = Obfuscate.getMethodName("SimpleTextView", "setTextForce");
        stvSetTextForceMethod = ReflectHelper.findMethodInHierarchy(
                simpleTextViewClass, setForceName, CharSequence.class, boolean.class);
        if (stvSetTextForceMethod == null && !"setText".equals(setForceName)) {
            stvSetTextForceMethod = ReflectHelper.findMethodInHierarchy(
                    simpleTextViewClass, "setText", CharSequence.class, boolean.class);
        }
        String getPaintName = Obfuscate.getMethodName("SimpleTextView", "getTextPaint");
        stvGetTextPaintMethod = ReflectHelper.findMethodInHierarchy(simpleTextViewClass, getPaintName);
        if (stvGetTextPaintMethod == null && !"getTextPaint".equals(getPaintName)) {
            stvGetTextPaintMethod = ReflectHelper.findMethodInHierarchy(simpleTextViewClass, "getTextPaint");
        }
        stvTextPaintField = MappedReflect.resolveField(simpleTextViewClass, "SimpleTextView", "textPaint");
    }

    // =========================================================================
    // 1. DialogCell#buildLayout — Scoped UI-Thread Swap & Restore
    // =========================================================================

    private static void hookDialogCell() {
        Class<?> dlgCls = ClassLoad.getClass(ClassNames.DIALOG_CELL, Utils.classLoader, false);
        if (dlgCls == null) return;
        dialogCellClass = dlgCls;

        String buildName = Obfuscate.getMethodName("DialogCell", "buildLayout");
        Method buildM = ReflectHelper.findMethodExactIfExists(dlgCls, buildName);
        if (buildM == null) {
            buildM = ReflectHelper.findMethodExactIfExists(dlgCls, buildName, boolean.class);
        }
        if (buildM == null && !"buildLayout".equals(buildName)) {
            buildM = ReflectHelper.findMethodExactIfExists(dlgCls, "buildLayout");
        }
        if (buildM == null) return;
        buildM.setAccessible(true);
        dialogCellBuildLayoutMethod = buildM;

        resolveDialogCellFields(dlgCls);

        HMethod.hookMethod(buildM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    if (!(param.thisObject instanceof View)) return;
                    View cell = (View) param.thisObject;
                    if (!Boolean.TRUE.equals(cell.getTag(TAG_DIALOG_CELL_REGISTERED))) {
                        cell.setTag(TAG_DIALOG_CELL_REGISTERED, Boolean.TRUE);
                        LIVE_DIALOG_CELLS.put(cell, Boolean.TRUE);
                    }
                    cell.setTag(TAG_DIALOG_CELL_GEN, REMARKS_GEN.get());
                    if (!ChatRemarksConfig.isActive()) return;

                    int account = resolveDialogCellAccount(cell);
                    Object chatObj = dialogCellChatField != null ? dialogCellChatField.get(cell) : null;
                    if (chatObj != null) {
                        long chatId = MappedReflect.getLong(chatObj, "TLRPC$Chat", "id", 0L);
                        if (chatId != 0L) {
                            long did = -Math.abs(chatId);
                            Field titleFld = MappedReflect.resolveField(chatObj.getClass(), "TLRPC$Chat", "title");
                            if (titleFld != null && !Modifier.isFinal(titleFld.getModifiers())) {
                                Object origObj = titleFld.get(chatObj);
                                String orig = origObj instanceof String ? (String) origObj : "";
                                String display = ChatRemarksConfig.formatDisplayName(account, did, orig);
                                if (display != null && !display.equals(orig)) {
                                    param.setObjectExtra(EXTRA_DIALOG_SWAP_BACKUP,
                                            new DialogTitleBackup(chatObj, titleFld, origObj, null, null, null, false));
                                    titleFld.set(chatObj, display);
                                }
                            }
                        }
                        return;
                    }

                    Object userObj = dialogCellUserField != null ? dialogCellUserField.get(cell) : null;
                    if (userObj != null) {
                        if (MappedReflect.getBoolean(userObj, "TLRPC$User", "self", false)) {
                            return;
                        }
                        long uid = MappedReflect.getLong(userObj, "TLRPC$User", "id", 0L);
                        if (uid > 0L) {
                            Field firstFld = MappedReflect.resolveField(userObj.getClass(), "TLRPC$User", "first_name");
                            Field lastFld = MappedReflect.resolveField(userObj.getClass(), "TLRPC$User", "last_name");
                            Field delFld = MappedReflect.resolveField(userObj.getClass(), "TLRPC$User", "deleted");
                            if (firstFld != null && !Modifier.isFinal(firstFld.getModifiers())) {
                                Object origFirstObj = firstFld.get(userObj);
                                Object origLastObj = lastFld != null ? lastFld.get(userObj) : null;
                                boolean origDel = delFld != null && delFld.getType() == boolean.class && delFld.getBoolean(userObj);
                                String origName = joinUserName(
                                        origFirstObj instanceof String ? (String) origFirstObj : "",
                                        origLastObj instanceof String ? (String) origLastObj : "");
                                String display = ChatRemarksConfig.formatDisplayName(account, uid, origName);
                                if (display != null) {
                                    param.setObjectExtra(EXTRA_DIALOG_SWAP_BACKUP,
                                            new DialogTitleBackup(userObj, firstFld, origFirstObj,
                                                    (lastFld != null && !Modifier.isFinal(lastFld.getModifiers())) ? lastFld : null,
                                                    origLastObj,
                                                    (delFld != null && delFld.getType() == boolean.class
                                                            && !Modifier.isFinal(delFld.getModifiers()) && origDel) ? delFld : null,
                                                    origDel));
                                    firstFld.set(userObj, display);
                                    if (lastFld != null && !Modifier.isFinal(lastFld.getModifiers())) {
                                        lastFld.set(userObj, "");
                                    }
                                    if (delFld != null && delFld.getType() == boolean.class
                                            && !Modifier.isFinal(delFld.getModifiers()) && origDel) {
                                        delFld.setBoolean(userObj, false);
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                Object extra = param.getObjectExtra(EXTRA_DIALOG_SWAP_BACKUP);
                if (extra instanceof DialogTitleBackup) {
                    param.setObjectExtra(EXTRA_DIALOG_SWAP_BACKUP, null);
                    ((DialogTitleBackup) extra).restore();
                }
            }
        });
    }

    private static void resolveDialogCellFields(Class<?> dlgCls) {
        Field foundChat = null;
        Field foundUser = null;
        Field foundAcc = null;
        for (Class<?> c = dlgCls; c != null && c != View.class && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> ft = f.getType();
                if (foundChat == null && tlChatClass != null && ft == tlChatClass) {
                    f.setAccessible(true);
                    foundChat = f;
                } else if (foundUser == null && tlUserClass != null && ft == tlUserClass) {
                    f.setAccessible(true);
                    foundUser = f;
                } else if (foundAcc == null && ft == int.class && "currentAccount".equals(f.getName())) {
                    f.setAccessible(true);
                    foundAcc = f;
                }
            }
        }
        dialogCellChatField = foundChat;
        dialogCellUserField = foundUser;
        dialogCellAccountField = foundAcc;
        dialogCellUpdateHelperField = MappedReflect.resolveField(dlgCls, "DialogCell", "updateHelper");
    }

    private static int resolveDialogCellAccount(View cell) {
        if (dialogCellAccountField != null) {
            try {
                int acc = dialogCellAccountField.getInt(cell);
                if (acc >= 0) return acc;
            } catch (Throwable ignored) {}
        }
        return UserConfig.getSelectedAccount();
    }

    // =========================================================================
    // 2. SimpleTextView#setTextForce — Chat Header, Profile Header & UserCell
    // =========================================================================

    private static void hookSimpleTextView() {
        if (stvSetTextForceMethod == null) return;
        HMethod.hookMethod(stvSetTextForceMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(IN_REMARK_APPLY.get()) || !ChatRemarksConfig.isActive()) return;
                if (!(param.thisObject instanceof View) || param.args == null || param.args.length < 1) {
                    return;
                }
                View stv = (View) param.thisObject;
                TitleBinding binding = TRACKED_TITLE_VIEWS.get(stv);
                if (binding == null) {
                    binding = tryBindUserCellTitle(stv);
                    if (binding == null) return;
                } else if (binding.type == TYPE_USER_CELL) {
                    // UserCell views are recycled inside RecyclerViews; re-read bound entity each bind
                    updateUserCellBinding(stv, binding);
                }

                CharSequence incoming = param.args[0] instanceof CharSequence ? (CharSequence) param.args[0] : null;
                if (incoming != null && incoming.length() > 0) {
                    binding.lastRealText = incoming;
                }
                if (binding.dialogId == 0L) return;

                String display = ChatRemarksConfig.formatDisplayName(
                        binding.account, binding.dialogId, binding.lastRealText);
                if (display != null) {
                    param.args[0] = display;
                }
            }
        });
    }

    private static TitleBinding tryBindUserCellTitle(View stv) {
        if (userCellClass == null) return null;
        if (!(stv.getParent() instanceof ViewGroup)) return null;
        ViewGroup parent = (ViewGroup) stv.getParent();
        if (!userCellClass.isInstance(parent)) return null;
        if (!isPrimarySimpleTextViewChild(parent, stv)) return null;

        long did = extractUserCellDialogId(parent);
        if (did == 0L) return null;
        int acc = resolveAccountFromObj(parent);
        TitleBinding b = new TitleBinding(acc, did, TYPE_USER_CELL, parent);
        TRACKED_TITLE_VIEWS.put(stv, b);
        return b;
    }

    private static void updateUserCellBinding(View stv, TitleBinding binding) {
        if (userCellClass == null || !(stv.getParent() instanceof ViewGroup)) {
            binding.dialogId = 0L;
            return;
        }
        ViewGroup parent = (ViewGroup) stv.getParent();
        if (!userCellClass.isInstance(parent)) {
            binding.dialogId = 0L;
            return;
        }
        binding.account = resolveAccountFromObj(parent);
        binding.dialogId = extractUserCellDialogId(parent);
    }

    private static boolean isPrimarySimpleTextViewChild(ViewGroup parent, View candidate) {
        if (simpleTextViewClass == null || parent == null || candidate == null) return false;
        View best = null;
        float bestSize = -1f;
        int count = parent.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = parent.getChildAt(i);
            if (child == null || !simpleTextViewClass.isInstance(child)) continue;
            float sz = readSimpleTextViewTextSize(child);
            if (best == null || sz > bestSize) {
                best = child;
                bestSize = sz;
            }
        }
        return best == candidate;
    }

    private static long extractUserCellDialogId(View userCell) {
        if (userCell == null) return 0L;
        if (!userCellObjectScanned) {
            userCellObjectScanned = true;
            for (Class<?> c = userCell.getClass(); c != null && c != ViewGroup.class && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && f.getType() == Object.class) {
                        f.setAccessible(true);
                        userCellCurrentObjectField = f;
                        break;
                    }
                }
                if (userCellCurrentObjectField != null) break;
            }
        }
        if (userCellCurrentObjectField == null) return 0L;
        try {
            Object cur = userCellCurrentObjectField.get(userCell);
            return extractEntityDialogId(cur);
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    // =========================================================================
    // 3. ChatActivity Header Binding
    // =========================================================================

    private static void hookChatHeaderTracking() {
        ActiveChatTracker.registerCreateViewListener((chatFrag, account, dialogId) -> {
            if (!ChatRemarksConfig.isActive() || chatFrag == null || dialogId == 0L) return;
            try {
                if (new ChatActivity(chatFrag).getTopicId() != 0L) return;
                bindChatHeader(chatFrag, account, dialogId, true);
            } catch (Throwable ignored) {}
        });
    }

    private static void bindChatHeader(Object chatFrag, int account, long dialogId, boolean applyIfActive) {
        if (chatFrag == null || dialogId == 0L) return;
        Object actionBarObj = MappedReflect.getObject(chatFrag, "BaseFragment", "actionBar");
        if (!(actionBarObj instanceof ViewGroup)) return;
        ViewGroup actionBar = (ViewGroup) actionBarObj;
        View avatarContainer = findChatAvatarContainer(actionBar);
        if (avatarContainer == null) return;
        View titleView = findTitleTextView(avatarContainer);
        if (titleView == null) return;

        TitleBinding existing = TRACKED_TITLE_VIEWS.get(titleView);
        TitleBinding binding;
        if (existing != null && existing.type == TYPE_CHAT_HEADER
                && existing.account == account && existing.dialogId == dialogId) {
            binding = existing;
        } else {
            binding = new TitleBinding(account, dialogId, TYPE_CHAT_HEADER, chatFrag);
            CharSequence cur = readSimpleTextViewText(titleView);
            if (cur != null && cur.length() > 0) {
                binding.lastRealText = cur;
            }
            TRACKED_TITLE_VIEWS.put(titleView, binding);
        }

        if (applyIfActive && ChatRemarksConfig.isActive()) {
            String display = ChatRemarksConfig.formatDisplayName(account, dialogId, binding.lastRealText);
            if (display != null) {
                applyTextToSimpleTextView(titleView, display);
            }
        }
    }

    private static View findChatAvatarContainer(ViewGroup actionBar) {
        if (actionBar == null) return null;
        try {
            Class<?> avatarCls = null;
            for (Method m : actionBar.getClass().getMethods()) {
                if (("setChatAvatarContainer".equals(m.getName()) || "setChatAvatarContainer2".equals(m.getName()))
                        && m.getParameterTypes().length == 1) {
                    avatarCls = m.getParameterTypes()[0];
                    break;
                }
            }
            if (avatarCls != null) {
                for (Class<?> c = actionBar.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (!Modifier.isStatic(f.getModifiers()) && f.getType() == avatarCls) {
                            f.setAccessible(true);
                            Object val = f.get(actionBar);
                            if (val instanceof View && ((View) val).getParent() == actionBar) {
                                return (View) val;
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        for (int i = 0; i < actionBar.getChildCount(); i++) {
            View child = actionBar.getChildAt(i);
            if (!(child instanceof FrameLayout)) continue;
            Class<?> cls = child.getClass();
            if (ReflectHelper.findMethodInHierarchy(cls, "getTitleTextView") != null
                    || ReflectHelper.findMethodInHierarchy(cls, "getAvatarImageView") != null) {
                return child;
            }
        }

        int minLeft = actionBar.getContext() != null ? AndroidHelpers.dp(actionBar.getContext(), 36) : 72;
        for (int i = 0; i < actionBar.getChildCount(); i++) {
            View child = actionBar.getChildAt(i);
            if (!(child instanceof FrameLayout)) continue;
            if (((ViewGroup) child).getChildCount() < 2) continue;
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            if (lp instanceof FrameLayout.LayoutParams && ((FrameLayout.LayoutParams) lp).leftMargin >= minLeft) {
                return child;
            }
        }
        return null;
    }

    private static View findTitleTextView(View avatarContainer) {
        if (avatarContainer == null) return null;
        try {
            Method m = ReflectHelper.findMethodInHierarchy(avatarContainer.getClass(), "getTitleTextView");
            if (m != null && m.getParameterTypes().length == 0) {
                m.setAccessible(true);
                Object res = m.invoke(avatarContainer);
                if (res instanceof View && (simpleTextViewClass == null || simpleTextViewClass.isInstance(res))) {
                    return (View) res;
                }
            }
        } catch (Throwable ignored) {}

        if (avatarContainer instanceof ViewGroup && simpleTextViewClass != null) {
            ViewGroup vg = (ViewGroup) avatarContainer;
            View best = null;
            float bestSize = -1f;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child == null || !simpleTextViewClass.isInstance(child)) continue;
                float sz = readSimpleTextViewTextSize(child);
                if (best == null || sz > bestSize) {
                    best = child;
                    bestSize = sz;
                }
            }
            return best;
        }
        return null;
    }

    // =========================================================================
    // 4. ProfileActivity Header Binding (safe against mid-createView NPEs)
    // =========================================================================

    private static void hookProfileActivity() {
        Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
        if (profileCls == null) return;

        String updDataName = Obfuscate.getMethodName("ProfileActivity", "updateProfileData");
        Method updDataM = ReflectHelper.findMethodExactIfExists(profileCls, updDataName, boolean.class);
        if (updDataM == null && !"updateProfileData".equals(updDataName)) {
            updDataM = ReflectHelper.findMethodExactIfExists(profileCls, "updateProfileData", boolean.class);
        }
        if (updDataM != null) {
            HMethod.hookMethod(updDataM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!ChatRemarksConfig.isActive()) return;
                    bindProfileHeader(param.thisObject, false);
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!ChatRemarksConfig.isActive()) return;
                    bindProfileHeader(param.thisObject, true);
                }
            });
        }

        String createViewName = Obfuscate.getMethodName("ProfileActivity", "createView");
        Method createViewM = ReflectHelper.findMethodExactIfExists(profileCls, createViewName, android.content.Context.class);
        if (createViewM != null) {
            HMethod.hookMethod(createViewM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!ChatRemarksConfig.isActive()) return;
                    bindProfileHeader(param.thisObject, false);
                }
            });
        }
    }

    private static void bindProfileHeader(Object profileObj, boolean applyNow) {
        if (profileObj == null || simpleTextViewClass == null) return;
        try {
            ProfileActivity pa = new ProfileActivity(profileObj);
            long uid = pa.getUserId();
            long cid = pa.getChatId();
            long dialogId = uid > 0L ? uid : (cid != 0L ? -Math.abs(cid) : 0L);
            if (dialogId == 0L) return;
            int account = pa.getCurrentAccount();

            Object[] views = pa.getNameTextView();
            if (views == null) return;
            for (Object raw : views) {
                if (!(raw instanceof View) || !simpleTextViewClass.isInstance(raw)) continue;
                View v = (View) raw;
                TitleBinding existing = TRACKED_TITLE_VIEWS.get(v);
                TitleBinding binding;
                if (existing != null && existing.type == TYPE_PROFILE_HEADER
                        && existing.account == account && existing.dialogId == dialogId) {
                    binding = existing;
                } else {
                    binding = new TitleBinding(account, dialogId, TYPE_PROFILE_HEADER, profileObj);
                    CharSequence cur = readSimpleTextViewText(v);
                    if (cur != null && cur.length() > 0) {
                        binding.lastRealText = cur;
                    }
                    TRACKED_TITLE_VIEWS.put(v, binding);
                }
                if (applyNow && ChatRemarksConfig.isActive()) {
                    String display = ChatRemarksConfig.formatDisplayName(account, dialogId, binding.lastRealText);
                    if (display != null) {
                        CharSequence cur = readSimpleTextViewText(v);
                        if (cur == null || !display.equals(cur.toString())) {
                            applyTextToSimpleTextView(v, display);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    // =========================================================================
    // 5. ProfileSearchCell & DialogsSearchAdapter — Rename + Search by Remark
    // =========================================================================

    private static void hookProfileSearchCell() {
        Class<?> pscCls = ClassLoad.getClass(ClassNames.PROFILE_SEARCH_CELL, Utils.classLoader, false);
        if (pscCls == null) return;

        String mappedSetData = Obfuscate.getMethodName("ProfileSearchCell", "setData");
        Method setDataM = findProfileSearchSetDataMethod(pscCls, mappedSetData);
        if (setDataM == null) return;

        HMethod.hookMethod(setDataM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    if (!ChatRemarksConfig.isActive() || param.args == null || param.args.length < 4) return;
                    Object entity = param.args[0];
                    long did = extractEntityDialogId(entity);
                    if (did == 0L) return;
                    if (did > 0L && MappedReflect.getBoolean(entity, "TLRPC$User", "self", false)) {
                        return;
                    }
                    int account = resolveAccountFromObj(param.thisObject);
                    String origTitle = resolveEntityOriginalTitle(entity);
                    String display = ChatRemarksConfig.formatDisplayName(account, did, origTitle);
                    if (display == null) return;

                    CharSequence existing = param.args[2] instanceof CharSequence ? (CharSequence) param.args[2] : null;
                    if (existing != null && display.equals(existing.toString())) {
                        return;
                    }
                    param.args[2] = buildHighlightedRemark(display, activeSearchQueryForProfileCell);
                } catch (Throwable ignored) {}
            }
        });
    }

    private static Method findProfileSearchSetDataMethod(Class<?> pscCls, String mappedName) {
        if (pscCls == null) return null;
        Method fallback = null;
        for (Method m : pscCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 6
                    && pt[0] == Object.class
                    && pt[2] == CharSequence.class
                    && pt[3] == CharSequence.class
                    && pt[4] == boolean.class
                    && pt[5] == boolean.class) {
                if ((mappedName != null && mappedName.equals(m.getName())) || "setData".equals(m.getName())) {
                    return m;
                }
                if (fallback == null) fallback = m;
            }
        }
        return fallback;
    }

    private static void hookDialogsSearchAdapter() {
        Class<?> searchCls = ClassLoad.getClass(ClassNames.DIALOGS_SEARCH_ADAPTER, Utils.classLoader, false);
        if (searchCls == null) return;

        searchResultField = MappedReflect.resolveField(searchCls, "DialogsSearchAdapter", "searchResult");
        searchResultNamesField = MappedReflect.resolveField(searchCls, "DialogsSearchAdapter", "searchResultNames");
        searchLastQueryField = MappedReflect.resolveField(searchCls, "DialogsSearchAdapter", "lastSearchText");
        searchAccountField = findIntFieldNamed(searchCls, "currentAccount");
        searchNotifyMethod = resolveNotifyDataSetChangedMethod(searchCls);

        Method searchM = findSearchDialogsMethod(searchCls);
        if (searchM != null) {
            final int strIdx = findStringParamIndex(searchM);
            HMethod.hookMethod(searchM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.thisObject == null || param.args == null || strIdx < 0 || strIdx >= param.args.length) {
                        return;
                    }
                    String q = param.args[strIdx] instanceof String ? ((String) param.args[strIdx]).trim() : "";
                    activeSearchQueryForProfileCell = q;
                    LIVE_SEARCH_ADAPTERS.put(param.thisObject, Boolean.TRUE);
                    if (!ChatRemarksConfig.isActive()) return;
                    SearchState st = SEARCH_STATES.computeIfAbsent(param.thisObject, k -> new SearchState());
                    st.lastQuery = q;
                    st.lastGen = -1;
                }
            });
        }

        String getCountName = Obfuscate.getMethodName("DialogsSearchAdapter", "getItemCount");
        Method getCountM = ReflectHelper.findMethodExactIfExists(searchCls, getCountName);
        if (getCountM == null && !"getItemCount".equals(getCountName)) {
            getCountM = ReflectHelper.findMethodExactIfExists(searchCls, "getItemCount");
        }
        if (getCountM != null && searchResultField != null && searchResultNamesField != null) {
            HMethod.hookMethod(getCountM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    LIVE_SEARCH_ADAPTERS.put(param.thisObject, Boolean.TRUE);
                    if (!ChatRemarksConfig.isActive()) return;
                    applyRemarksToSearchAdapter(param.thisObject);
                }
            });
        }
    }

    @SuppressWarnings("unchecked")
    private static void applyRemarksToSearchAdapter(Object adapterObj) {
        try {
            Object rawSr = searchResultField.get(adapterObj);
            Object rawSrn = searchResultNamesField.get(adapterObj);
            if (!(rawSr instanceof List) || !(rawSrn instanceof List)) return;
            List<Object> srList = (List<Object>) rawSr;
            List<Object> srnList = (List<Object>) rawSrn;

            SearchState st = SEARCH_STATES.computeIfAbsent(adapterObj, k -> new SearchState());
            String liveQuery = readSearchAdapterLiveQuery(adapterObj);
            String query = liveQuery != null ? liveQuery : (st.lastQuery != null ? st.lastQuery : "");
            st.lastQuery = query;
            activeSearchQueryForProfileCell = query;

            final int account = resolveSearchAdapterAccount(adapterObj);
            final MessagesController mc = MessagesController.getInstance(account);
            final WeakReference<Object> adapterRef = new WeakReference<>(adapterObj);

            applyRemarksToSearchLists(
                    account,
                    query,
                    REMARKS_GEN.get(),
                    ChatRemarksConfig.getVersion(),
                    srList,
                    srnList,
                    st,
                    ChatRemarksHooks::extractEntityDialogId,
                    ChatRemarksHooks::resolveEntityOriginalTitle,
                    did -> resolveSearchEntityWithStorageFallback(mc, account, did, adapterRef),
                    did -> HiddenChatsConfig.isHidden(account, did),
                    ChatRemarksHooks::buildHighlightedRemark);
        } catch (Throwable ignored) {}
    }

    static boolean applyRemarksToSearchLists(
            int account,
            String rawQuery,
            int curGen,
            int curConfigVer,
            List<Object> srList,
            List<Object> srnList,
            SearchState st,
            ToLongFunction<Object> idExtractor,
            Function<Object, String> titleExtractor,
            LongFunction<Object> entityResolver,
            LongPredicate hiddenChecker,
            BiFunction<String, String, CharSequence> highlighter) {
        if (srList == null || srnList == null || st == null) return false;

        String query = rawQuery != null ? rawQuery.trim() : "";
        String normQuery = ChatRemarksConfig.normalizeForSearch(query);
        int srModToken = readListModToken(srList);
        if (st.lastGen == curGen
                && st.lastConfigVer == curConfigVer
                && st.lastSrRef == srList
                && st.lastSrModToken == srModToken
                && normQuery.equals(st.lastAppliedNormQuery)) {
            return false;
        }

        boolean mutated = false;

        // 1. Prune stale injected items if query cleared/changed or remark removed
        if (!st.injectedIds.isEmpty()) {
            if (srList.isEmpty()) {
                st.injectedIds.clear();
            } else {
                for (int i = srList.size() - 1; i >= 0; i--) {
                    long did = idExtractor.applyAsLong(srList.get(i));
                    if (did == 0L || !st.injectedIds.contains(did)) continue;
                    String rem = ChatRemarksConfig.getRemark(account, did);
                    boolean stillMatches = rem != null && !normQuery.isEmpty()
                            && ChatRemarksConfig.normalizeForSearch(rem).contains(normQuery)
                            && !hiddenChecker.test(did);
                    if (!stillMatches) {
                        srList.remove(i);
                        if (i < srnList.size()) srnList.remove(i);
                        st.injectedIds.remove(did);
                        mutated = true;
                    }
                }
            }
        }

        // Keep srnList index-aligned with srList before modifying/appending
        while (srnList.size() < srList.size()) {
            srnList.add(null);
        }

        // 2. Rename existing search matches with active remarks
        Set<Long> presentIds = new HashSet<>();
        for (int i = 0; i < srList.size(); i++) {
            Object ent = srList.get(i);
            long did = idExtractor.applyAsLong(ent);
            if (did == 0L) continue;
            presentIds.add(did);
            String origTitle = titleExtractor.apply(ent);
            String display = ChatRemarksConfig.formatDisplayName(account, did, origTitle);
            if (display != null) {
                CharSequence formatted = highlighter.apply(display, query);
                Object prev = srnList.get(i);
                if (prev == null || !formatted.toString().equals(prev.toString())) {
                    srnList.set(i, formatted);
                    mutated = true;
                }
            }
        }

        // 3. Inject local dialogs whose remark matches the active search query
        if (!normQuery.isEmpty()) {
            List<Long> matchedIds = ChatRemarksConfig.findMatchingDialogIds(account, query);
            for (Long didObj : matchedIds) {
                if (didObj == null) continue;
                long did = didObj;
                if (did == 0L || presentIds.contains(did) || hiddenChecker.test(did)) {
                    continue;
                }
                Object entity = entityResolver.apply(did);
                if (entity == null) continue;
                String origTitle = titleExtractor.apply(entity);
                String display = ChatRemarksConfig.formatDisplayName(account, did, origTitle);
                if (display == null) continue;
                srList.add(entity);
                srnList.add(highlighter.apply(display, query));
                presentIds.add(did);
                st.injectedIds.add(did);
                mutated = true;
            }
        }

        st.lastGen = curGen;
        st.lastConfigVer = curConfigVer;
        st.lastAppliedNormQuery = normQuery;
        st.lastSrRef = srList;
        st.lastSrModToken = readListModToken(srList);
        return mutated;
    }

    private static Object resolveSearchEntityWithStorageFallback(
            MessagesController mc, int account, long did, WeakReference<Object> adapterRef) {
        if (did == 0L) return null;
        if (mc != null) {
            Object cached = did > 0L ? mc.getUser(did) : mc.getChat(-did);
            if (cached != null) return cached;
        }
        String cacheKey = account + ":" + did;
        Object fromStorageCache = STORAGE_ENTITY_CACHE.get(cacheKey);
        if (fromStorageCache != null) {
            return fromStorageCache;
        }
        if (STORAGE_LOOKUP_IN_FLIGHT.add(cacheKey)) {
            STORAGE_LOOKUP_EXEC.execute(() -> {
                try {
                    Object loaded = loadEntityFromMessagesStorage(mc, did);
                    if (loaded != null) {
                        if (STORAGE_ENTITY_CACHE.size() > 256) {
                            STORAGE_ENTITY_CACHE.clear();
                        }
                        STORAGE_ENTITY_CACHE.put(cacheKey, loaded);
                        REMARKS_GEN.incrementAndGet();
                        MainThread.post(() -> {
                            Object adapter = adapterRef != null ? adapterRef.get() : null;
                            if (adapter != null) {
                                notifySearchAdapterChanged(adapter);
                            }
                        });
                    }
                } catch (Throwable ignored) {
                } finally {
                    STORAGE_LOOKUP_IN_FLIGHT.remove(cacheKey);
                }
            });
        }
        return null;
    }

    private static Object loadEntityFromMessagesStorage(MessagesController mc, long did) {
        if (mc == null || did == 0L) return null;
        MessagesStorage ms = mc.getMessagesStorage();
        Object msObj = ms != null ? ms.getMessagesStorageObject() : null;
        if (msObj == null) return null;
        ensureStorageSyncMethods(msObj.getClass());
        Method m = did > 0L ? storageGetUserSyncMethod : storageGetChatSyncMethod;
        if (m == null) return null;
        try {
            return m.invoke(msObj, did > 0L ? did : -did);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void ensureStorageSyncMethods(Class<?> msCls) {
        if (storageSyncScanned || msCls == null) return;
        storageSyncScanned = true;
        Method namedChat = ReflectHelper.findMethodExactIfExists(msCls, "getChatSync", long.class);
        Method namedUser = ReflectHelper.findMethodExactIfExists(msCls, "getUserSync", long.class);
        if (namedChat != null && tlChatClass != null && tlChatClass.isAssignableFrom(namedChat.getReturnType())) {
            namedChat.setAccessible(true);
            storageGetChatSyncMethod = namedChat;
        }
        if (namedUser != null && tlUserClass != null && tlUserClass.isAssignableFrom(namedUser.getReturnType())) {
            namedUser.setAccessible(true);
            storageGetUserSyncMethod = namedUser;
        }
        if (storageGetChatSyncMethod == null && tlChatClass != null) {
            Method unique = null;
            int count = 0;
            for (Method m : msCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == tlChatClass
                        && m.getParameterCount() == 1 && m.getParameterTypes()[0] == long.class) {
                    unique = m;
                    count++;
                }
            }
            if (count == 1 && unique != null) {
                unique.setAccessible(true);
                storageGetChatSyncMethod = unique;
            }
        }
        if (storageGetUserSyncMethod == null && tlUserClass != null) {
            Method unique = null;
            int count = 0;
            for (Method m : msCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == tlUserClass
                        && m.getParameterCount() == 1 && m.getParameterTypes()[0] == long.class) {
                    unique = m;
                    count++;
                }
            }
            if (count == 1 && unique != null) {
                unique.setAccessible(true);
                storageGetUserSyncMethod = unique;
            }
        }
    }

    private static String readSearchAdapterLiveQuery(Object adapterObj) {
        Field f = searchLastQueryField;
        if (f == null || adapterObj == null) return null;
        try {
            Object val = f.get(adapterObj);
            return val instanceof String ? ((String) val).trim() : "";
        } catch (Throwable ignored) {
            return null;
        }
    }

    static int readListModToken(List<?> list) {
        if (list == null) return 0;
        if (!listModCountChecked) {
            listModCountChecked = true;
            try {
                Field f = AbstractList.class.getDeclaredField("modCount");
                f.setAccessible(true);
                listModCountField = f;
            } catch (Throwable ignored) {}
        }
        Field f = listModCountField;
        if (f != null && list instanceof AbstractList<?>) {
            try {
                return f.getInt(list) ^ (list.size() << 16);
            } catch (Throwable ignored) {}
        }
        return list.size();
    }

    static CharSequence buildHighlightedRemark(String displayText, String rawQuery) {
        if (displayText == null) return "";
        if (rawQuery == null || rawQuery.trim().isEmpty()) return displayText;
        String q = rawQuery.trim();
        int idx = displayText.toLowerCase(Locale.ROOT).indexOf(q.toLowerCase(Locale.ROOT));
        if (idx < 0) return displayText;
        SpannableStringBuilder ssb = new SpannableStringBuilder(displayText);
        ssb.setSpan(new StyleSpan(Typeface.BOLD), idx, Math.min(displayText.length(), idx + q.length()),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ssb;
    }

    private static Method findSearchDialogsMethod(Class<?> searchCls) {
        String mapped = Obfuscate.getMethodName("DialogsSearchAdapter", "searchDialogs");
        if (mapped != null && !mapped.isEmpty()) {
            Method mappedMatch = findSearchDialogsMethodByName(searchCls, mapped);
            if (mappedMatch != null) return mappedMatch;
        }
        Method exact = findSearchDialogsMethodByName(searchCls, "searchDialogs");
        if (exact != null) return exact;
        Method best = null;
        int bestScore = -1;
        for (Method m : searchCls.getDeclaredMethods()) {
            if (!isSearchDialogsSignature(m)) continue;
            int score = m.getParameterCount() == 3 ? 10 : 5;
            if (score > bestScore) {
                bestScore = score;
                best = m;
            }
        }
        return best;
    }

    private static Method findSearchDialogsMethodByName(Class<?> searchCls, String name) {
        Method best = null;
        for (Class<?> c = searchCls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!name.equals(m.getName()) || !isSearchDialogsSignature(m)) continue;
                if (best == null || m.getParameterCount() > best.getParameterCount()) {
                    best = m;
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    private static boolean isSearchDialogsSignature(Method m) {
        if (m == null || Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) {
            return false;
        }
        Class<?>[] pt = m.getParameterTypes();
        if (pt.length < 2 || pt.length > 3) return false;
        boolean hasStr = false;
        boolean hasInt = false;
        for (Class<?> p : pt) {
            if (p == String.class) {
                if (hasStr) return false;
                hasStr = true;
            } else if (p == int.class) {
                if (hasInt) return false;
                hasInt = true;
            } else if (p != boolean.class) {
                return false;
            }
        }
        return hasStr && hasInt;
    }

    private static Method resolveNotifyDataSetChangedMethod(Class<?> adapterCls) {
        if (adapterCls == null) return null;
        String mapped = Obfuscate.getMethodName("RecyclerView$Adapter", "notifyDataSetChanged");
        Method m = mapped != null && !mapped.isEmpty()
                ? ReflectHelper.findMethodInHierarchy(adapterCls, mapped)
                : null;
        if (m == null && !"notifyDataSetChanged".equals(mapped)) {
            m = ReflectHelper.findMethodInHierarchy(adapterCls, "notifyDataSetChanged");
        }
        if (m != null && m.getParameterCount() == 0 && m.getReturnType() == void.class) {
            m.setAccessible(true);
            return m;
        }
        return null;
    }

    private static void notifySearchAdapterChanged(Object adapter) {
        Method m = searchNotifyMethod;
        if (adapter == null || m == null) return;
        try {
            m.invoke(adapter);
        } catch (Throwable ignored) {}
    }

    private static int findStringParamIndex(Method m) {
        Class<?>[] pt = m.getParameterTypes();
        for (int i = 0; i < pt.length; i++) {
            if (pt[i] == String.class) return i;
        }
        return -1;
    }

    private static int resolveSearchAdapterAccount(Object adapterObj) {
        if (searchAccountField != null) {
            try {
                int acc = searchAccountField.getInt(adapterObj);
                if (acc >= 0) return acc;
            } catch (Throwable ignored) {}
        }
        return UserConfig.getSelectedAccount();
    }

    // =========================================================================
    // 6. DialogsActivity ActionMode — Single-Chat "Set Remark" (-101)
    // =========================================================================

    private static void hookDialogsActionMode() {
        Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        if (dialogsCls == null) return;
        String createAmName = Obfuscate.getMethodName("DialogsActivity", "createActionMode");
        if (createAmName == null || createAmName.isEmpty()) return;

        XposedCompat.hookAllMethods(dialogsCls, createAmName, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                try {
                    if (!ChatRemarksConfig.isEnabled()) return;
                    Object dialogsActivity = param.thisObject;
                    if (dialogsActivity == null) return;
                    Object actionBar = MappedReflect.getObject(dialogsActivity, "BaseFragment", "actionBar");
                    if (actionBar == null) return;
                    ViewGroup actionMode = findActionModeViewGroup(actionBar);
                    if (actionMode == null) return;

                    View overflowItem = findLastActionBarMenuItem(actionMode);
                    if (overflowItem != null && !Boolean.TRUE.equals(overflowItem.getTag(TAG_ACTION_MODE_REMARK_INJECTED))) {
                        overflowItem.setTag(TAG_ACTION_MODE_REMARK_INJECTED, Boolean.TRUE);
                        int icon = TelegramDrawableResolver.resolveDrawableId("msg_edit", "msg_info");
                        new ActionBarMenuItem(overflowItem).addSubItem(
                                ID_DIALOGS_SET_REMARK, icon, Translator.get(Keys.ChatRemarkAction));
                        final WeakReference<Object> daRef = new WeakReference<>(dialogsActivity);
                        PopupMenuStyler.registerActionBarMenu(
                                overflowItem,
                                Collections.singletonList(ID_DIALOGS_SET_REMARK),
                                0,
                                () -> syncActionModeRemarkVisibility(overflowItem, daRef.get()),
                                null);
                    }

                    String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                    if (cbField != null && !cbField.isEmpty()
                            && ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) != null) {
                        Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                        if (listener != null) {
                            DIALOGS_LISTENER_MAP.put(listener, new WeakReference<>(dialogsActivity));
                            hookDialogsActionModeClick(listener.getClass());
                        }
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void syncActionModeRemarkVisibility(View overflowItem, Object dialogsActivity) {
        try {
            View subItem = PopupMenuStyler.findPopupSubItemByTag(overflowItem, ID_DIALOGS_SET_REMARK);
            if (subItem == null) return;
            if (!ChatRemarksConfig.isEnabled() || dialogsActivity == null) {
                subItem.setVisibility(View.GONE);
                return;
            }
            List<?> sel = GhostQuickToggle.findSelectedDialogsList(dialogsActivity);
            List<Long> ids = GhostQuickToggle.copySelectedDialogIds(sel);
            if (ids.size() != 1) {
                subItem.setVisibility(View.GONE);
                return;
            }
            subItem.setVisibility(View.VISIBLE);
            int acc = resolveAccountFromObj(dialogsActivity);
            boolean hasRemark = ChatRemarksConfig.getStoredRemark(acc, ids.get(0)) != null;
            String label = Translator.get(hasRemark ? Keys.ChatRemarkEditAction : Keys.ChatRemarkAction);
            PopupMenuStyler.applyTextToSubItemView(subItem, label);
        } catch (Throwable ignored) {}
    }

    private static void hookDialogsActionModeClick(Class<?> listenerCls) {
        if (listenerCls == null || !HOOKED_DIALOGS_CLICK_CLASSES.add(listenerCls)) return;
        String onItemClickName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
        Method m = ReflectHelper.findMethodInHierarchy(listenerCls, onItemClickName, int.class);
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) return;
                if (((Integer) param.args[0]) != ID_DIALOGS_SET_REMARK) return;
                param.setResult(null);
                try {
                    WeakReference<Object> daRef = DIALOGS_LISTENER_MAP.get(param.thisObject);
                    Object daObj = daRef != null ? daRef.get() : null;
                    if (daObj == null) {
                        Class<?> daCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
                        daObj = GhostQuickToggle.resolveOuterDialogsActivity(param.thisObject, daCls);
                    }
                    if (daObj == null) return;
                    List<?> sel = GhostQuickToggle.findSelectedDialogsList(daObj);
                    List<Long> ids = GhostQuickToggle.copySelectedDialogIds(sel);
                    if (ids.size() != 1) return;

                    final int account = resolveAccountFromObj(daObj);
                    final long dialogId = ids.get(0);
                    GhostQuickToggle.exitActionModeAndClearSelection(daObj, sel);
                    MainThread.post(() -> ChatRemarkEditorSheet.show(null, account, dialogId, null));
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static ViewGroup findActionModeViewGroup(Object actionBar) {
        if (actionBar == null) return null;
        String amField = Obfuscate.getFieldName("ActionBar", "actionMode");
        if (amField != null && !amField.isEmpty()) {
            try {
                Object am = ReflectHelper.getObjectField(actionBar, amField);
                if (am instanceof ViewGroup) return (ViewGroup) am;
            } catch (Throwable ignored) {}
        }
        try {
            Object am = ReflectHelper.getObjectField(actionBar, "actionMode");
            if (am instanceof ViewGroup) return (ViewGroup) am;
        } catch (Throwable ignored) {}
        return null;
    }

    private static View findLastActionBarMenuItem(ViewGroup actionMode) {
        Class<?> menuItemCls = ClassLoad.getClass(ClassNames.ACTION_BAR_MENU_ITEM, Utils.classLoader, false);
        if (menuItemCls == null || actionMode == null) return null;
        for (int i = actionMode.getChildCount() - 1; i >= 0; i--) {
            View child = actionMode.getChildAt(i);
            if (menuItemCls.isInstance(child)) {
                return child;
            }
        }
        return null;
    }

    // =========================================================================
    // 7. Instant Live UI Refresh Across All Open Surfaces (Attached & Detached)
    // =========================================================================

    private static void hookFragmentResumeRefresh() {
        FragmentLifecyclePipeline.registerOnResumeAfter(frag -> {
            if (frag == null || !renderHooksInstalled) return;
            int gen = REMARKS_GEN.get();
            Integer seen = FRAGMENT_REFRESH_GEN.get(frag);
            if (seen != null && seen == gen) return;
            FRAGMENT_REFRESH_GEN.put(frag, gen);

            if (dialogsActivityClass != null && dialogsActivityClass.isInstance(frag)) {
                Object fv = MappedReflect.getObject(frag, "BaseFragment", "fragmentView");
                if (fv instanceof View) {
                    IdentityHashMap<View, Boolean> cells = new IdentityHashMap<>();
                    collectDialogCellsRecursive((View) fv, cells, 0);
                    for (View cell : cells.keySet()) {
                        registerDialogCell(cell);
                        Object cellGen = cell.getTag(TAG_DIALOG_CELL_GEN);
                        if (!(cellGen instanceof Integer) || ((Integer) cellGen) != gen) {
                            rebuildDialogCellIfLaidOut(cell, gen);
                        }
                    }
                }
            } else if (chatActivityClass != null && chatActivityClass.isInstance(frag)) {
                try {
                    ChatActivity ca = new ChatActivity(frag);
                    long did = ca.getDialogId();
                    if (ca.getTopicId() == 0L && did != 0L) {
                        int acc = ca.getCurrentAccount();
                        bindChatHeader(frag, acc, did, false);
                        refreshTrackedTitlesFor(acc, did);
                    }
                } catch (Throwable ignored) {}
            } else if (profileActivityClass != null && profileActivityClass.isInstance(frag)) {
                bindProfileHeader(frag, false);
                try {
                    ProfileActivity pa = new ProfileActivity(frag);
                    long uid = pa.getUserId();
                    long cid = pa.getChatId();
                    long did = uid > 0L ? uid : (cid != 0L ? -Math.abs(cid) : 0L);
                    if (did != 0L) {
                        refreshTrackedTitlesFor(pa.getCurrentAccount(), did);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    public static void refreshLiveViews() {
        refreshForDialog(UserConfig.getSelectedAccount(), 0L);
    }

    public static void refreshForDialog(int account, long dialogId) {
        final int gen = REMARKS_GEN.incrementAndGet();
        if (ChatRemarksConfig.countAll() > 0) {
            ensureRenderHooksInstalled();
        }
        if (!renderHooksInstalled) {
            return;
        }
        Runnable task = () -> {
            // 1. Discover & rebuild ALL DialogCells (tracked, cold first-remark, detached under Chat/Settings, off-screen folder tabs)
            IdentityHashMap<View, Boolean> allDialogCells = new IdentityHashMap<>();
            synchronized (LIVE_DIALOG_CELLS) {
                for (View cell : LIVE_DIALOG_CELLS.keySet()) {
                    if (cell != null) allDialogCells.put(cell, Boolean.TRUE);
                }
            }
            for (Map.Entry<Object, ViewGroup> entry : ActiveDialogsTracker.getLiveDialogsWithViews()) {
                ViewGroup root = entry.getValue();
                if (root == null && entry.getKey() != null) {
                    Object fv = MappedReflect.getObject(entry.getKey(), "BaseFragment", "fragmentView");
                    if (fv instanceof ViewGroup) root = (ViewGroup) fv;
                }
                if (root != null) {
                    collectDialogCellsRecursive(root, allDialogCells, 0);
                }
            }
            Activity act = Utils.getCurrentActivity();
            if (act != null && !act.isFinishing() && !act.isDestroyed()) {
                Window win = act.getWindow();
                if (win != null && win.getDecorView() != null) {
                    collectDialogCellsRecursive(win.getDecorView(), allDialogCells, 0);
                }
            }
            for (View cell : allDialogCells.keySet()) {
                registerDialogCell(cell);
                if (dialogId != 0L) {
                    long cellDid = extractDialogCellDialogId(cell);
                    if (cellDid != 0L && cellDid != dialogId) {
                        cell.setTag(TAG_DIALOG_CELL_GEN, gen);
                        continue;
                    }
                }
                rebuildDialogCellIfLaidOut(cell, gen);
            }
            try {
                NotificationCenter.postDialogsNeedReload(account);
            } catch (Throwable ignored) {}

            // 2. Refresh any live search adapters so search results reflect edits immediately
            List<Object> adapters;
            synchronized (LIVE_SEARCH_ADAPTERS) {
                adapters = new ArrayList<>(LIVE_SEARCH_ADAPTERS.keySet());
            }
            for (Object adapter : adapters) {
                if (adapter != null) {
                    notifySearchAdapterChanged(adapter);
                }
            }

            // 3. Ensure active ChatActivity headers are bound even if opened before first remark
            if (dialogId != 0L) {
                Object activeChat = ActiveChatTracker.getChatFragment(account, dialogId);
                if (activeChat != null) {
                    try {
                        if (new ChatActivity(activeChat).getTopicId() == 0L) {
                            bindChatHeader(activeChat, account, dialogId, false);
                        }
                    } catch (Throwable ignored) {}
                    ChatMenuHubHooks.refreshLiveMenuForChat(activeChat);
                }
            }
            for (Object chatObj : ActiveDialogsTracker.getLiveChats()) {
                if (chatObj == null) continue;
                try {
                    ChatActivity ca = new ChatActivity(chatObj);
                    long cDid = ca.getDialogId();
                    if (ca.getTopicId() == 0L && cDid != 0L
                            && (dialogId == 0L || (cDid == dialogId && ca.getCurrentAccount() == account))) {
                        bindChatHeader(chatObj, ca.getCurrentAccount(), cDid, false);
                    }
                } catch (Throwable ignored) {}
                ChatMenuHubHooks.refreshLiveMenuForChat(chatObj);
            }

            // 4. Ensure live ProfileActivity headers are bound
            for (Object profObj : ActiveDialogsTracker.getLiveProfiles()) {
                if (profObj != null) {
                    bindProfileHeader(profObj, false);
                }
            }

            // 5. Re-apply text to every tracked SimpleTextView (attached OR detached under Settings/Profile)
            refreshTrackedTitlesFor(account, dialogId);
        };

        if (MainThread.isMainThread()) {
            task.run();
        } else {
            MainThread.post(task);
        }
    }

    private static void refreshTrackedTitlesFor(int account, long dialogId) {
        List<Map.Entry<View, TitleBinding>> entries;
        synchronized (TRACKED_TITLE_VIEWS) {
            entries = new ArrayList<>(TRACKED_TITLE_VIEWS.entrySet());
        }
        Set<Object> profilesToRelayout = new HashSet<>();
        for (Map.Entry<View, TitleBinding> e : entries) {
            View v = e.getKey();
            TitleBinding b = e.getValue();
            if (v == null || b == null || !b.matches(account, dialogId)) {
                continue;
            }
            CharSequence orig = b.lastRealText;
            if (orig == null || orig.length() == 0) {
                String resolved = LocalDialogCatalog.resolvePeerTitle(b.account, b.dialogId);
                if (resolved != null && !resolved.isEmpty()) {
                    orig = resolved;
                    b.lastRealText = resolved;
                }
            }
            String display = ChatRemarksConfig.formatDisplayName(b.account, b.dialogId, orig);
            CharSequence targetText = display != null ? display : orig;
            if (targetText != null && targetText.length() > 0) {
                applyTextToSimpleTextView(v, targetText);
                if (v.getParent() instanceof View) {
                    ((View) v.getParent()).requestLayout();
                    ((View) v.getParent()).invalidate();
                }
            }
            if (b.type == TYPE_PROFILE_HEADER && b.ownerRef != null) {
                Object prof = b.ownerRef.get();
                if (prof != null) profilesToRelayout.add(prof);
            }
        }

        for (Object prof : profilesToRelayout) {
            try {
                new ProfileActivity(prof).needLayout(false);
            } catch (Throwable ignored) {}
        }
    }

    private static void registerDialogCell(View cell) {
        if (cell == null) return;
        if (!Boolean.TRUE.equals(cell.getTag(TAG_DIALOG_CELL_REGISTERED))) {
            cell.setTag(TAG_DIALOG_CELL_REGISTERED, Boolean.TRUE);
            LIVE_DIALOG_CELLS.put(cell, Boolean.TRUE);
        }
    }

    private static void collectDialogCellsRecursive(View view, IdentityHashMap<View, Boolean> out, int depth) {
        if (view == null || depth > 20 || dialogCellClass == null) return;
        if (dialogCellClass.isInstance(view)) {
            out.put(view, Boolean.TRUE);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            int count = vg.getChildCount();
            for (int i = 0; i < count; i++) {
                collectDialogCellsRecursive(vg.getChildAt(i), out, depth + 1);
            }
        }
    }

    private static long extractDialogCellDialogId(View cell) {
        if (cell == null) return 0L;
        try {
            if (dialogCellChatField != null) {
                Object chatObj = dialogCellChatField.get(cell);
                if (chatObj != null) {
                    long chatId = MappedReflect.getLong(chatObj, "TLRPC$Chat", "id", 0L);
                    if (chatId != 0L) return -Math.abs(chatId);
                }
            }
            if (dialogCellUserField != null) {
                Object userObj = dialogCellUserField.get(cell);
                if (userObj != null) {
                    long uid = MappedReflect.getLong(userObj, "TLRPC$User", "id", 0L);
                    if (uid > 0L) return uid;
                }
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static void invalidateDialogUpdateHelper(View cell) {
        Field helperFld = dialogCellUpdateHelperField;
        if (cell == null || helperFld == null) return;
        try {
            Object helper = helperFld.get(cell);
            if (helper == null) return;
            if (!updateHelperLastDialogIdScanned) {
                updateHelperLastDialogIdScanned = true;
                Field f = MappedReflect.resolveField(helper.getClass(), "DialogUpdateHelper", "lastDrawnDialogId");
                if (f != null && !Modifier.isStatic(f.getModifiers()) && f.getType() == long.class) {
                    f.setAccessible(true);
                    updateHelperLastDialogIdField = f;
                }
            }
            Field didFld = updateHelperLastDialogIdField;
            if (didFld != null) {
                didFld.setLong(helper, 0L);
            }
        } catch (Throwable ignored) {}
    }

    private static void rebuildDialogCellIfLaidOut(View cell, int gen) {
        if (cell == null || dialogCellBuildLayoutMethod == null) return;
        if (cell.getWidth() <= 0 && cell.getMeasuredWidth() <= 0) return;
        try {
            invalidateDialogUpdateHelper(cell);
            if (dialogCellBuildLayoutMethod.getParameterTypes().length == 0) {
                dialogCellBuildLayoutMethod.invoke(cell);
            } else {
                dialogCellBuildLayoutMethod.invoke(cell, Boolean.FALSE);
            }
            cell.setTag(TAG_DIALOG_CELL_GEN, gen);
            cell.invalidate();
        } catch (Throwable ignored) {}
    }

    // =========================================================================
    // Shared Reflection Helpers
    // =========================================================================

    private static void applyTextToSimpleTextView(View stv, CharSequence text) {
        if (stv == null || stvSetTextForceMethod == null || text == null) return;
        IN_REMARK_APPLY.set(Boolean.TRUE);
        try {
            stvSetTextForceMethod.invoke(stv, text, Boolean.TRUE);
            stv.requestLayout();
            stv.invalidate();
        } catch (Throwable ignored) {
        } finally {
            IN_REMARK_APPLY.set(Boolean.FALSE);
        }
    }

    private static CharSequence readSimpleTextViewText(View stv) {
        if (stv == null || stvGetTextMethod == null) return null;
        try {
            Object res = stvGetTextMethod.invoke(stv);
            return res instanceof CharSequence ? (CharSequence) res : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static float readSimpleTextViewTextSize(View stv) {
        try {
            if (stvGetTextPaintMethod != null) {
                Object tp = stvGetTextPaintMethod.invoke(stv);
                if (tp instanceof TextPaint) return ((TextPaint) tp).getTextSize();
            }
            if (stvTextPaintField != null) {
                Object tp = stvTextPaintField.get(stv);
                if (tp instanceof TextPaint) return ((TextPaint) tp).getTextSize();
            }
        } catch (Throwable ignored) {}
        return 0f;
    }

    private static long extractEntityDialogId(Object obj) {
        if (obj == null) return 0L;
        if (tlUserClass != null && tlUserClass.isInstance(obj)) {
            long uid = MappedReflect.getLong(obj, "TLRPC$User", "id", 0L);
            return uid > 0L ? uid : 0L;
        }
        if (tlChatClass != null && tlChatClass.isInstance(obj)) {
            long cid = MappedReflect.getLong(obj, "TLRPC$Chat", "id", 0L);
            return cid != 0L ? -Math.abs(cid) : 0L;
        }
        return 0L;
    }

    private static String resolveEntityOriginalTitle(Object obj) {
        if (obj == null) return "";
        if (tlChatClass != null && tlChatClass.isInstance(obj)) {
            String t = MappedReflect.getString(obj, "TLRPC$Chat", "title");
            return t != null ? t : "";
        }
        if (tlUserClass != null && tlUserClass.isInstance(obj)) {
            String fn = MappedReflect.getString(obj, "TLRPC$User", "first_name");
            String ln = MappedReflect.getString(obj, "TLRPC$User", "last_name");
            return joinUserName(fn != null ? fn : "", ln != null ? ln : "");
        }
        return "";
    }

    private static String joinUserName(String first, String last) {
        String f = first != null ? first.trim() : "";
        String l = last != null ? last.trim() : "";
        if (f.isEmpty()) return l;
        if (l.isEmpty()) return f;
        return f + " " + l;
    }

    private static int resolveAccountFromObj(Object obj) {
        if (obj != null) {
            int acc = MappedReflect.getInt(obj, "BaseFragment", "currentAccount", -1);
            if (acc >= 0) return acc;
            Field f = findIntFieldNamed(obj.getClass(), "currentAccount");
            if (f != null) {
                try {
                    int val = f.getInt(obj);
                    if (val >= 0) return val;
                } catch (Throwable ignored) {}
            }
        }
        return UserConfig.getSelectedAccount();
    }

    private static Field findIntFieldNamed(Class<?> cls, String name) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                    f.setAccessible(true);
                    return f;
                }
            } catch (NoSuchFieldException ignored) {}
        }
        return null;
    }
}
