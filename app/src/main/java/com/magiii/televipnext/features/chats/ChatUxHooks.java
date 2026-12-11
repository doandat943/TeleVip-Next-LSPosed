package com.magiii.televipnext.features.chats;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ghost.GhostActions;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.ArgsResolver;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Runtime hooks for Chat &amp; Composer UX enhancements:
 * <ul>
 *     <li>Mention by User ID ({@code @123456789} / {@code tg://user?id=...})</li>
 *     <li>Plain-Text Paste ({@code android.R.id.pasteAsPlainText})</li>
 *     <li>Hide Keyboard on Scroll</li>
 *     <li>Hide Channel Share Button &amp; Hide Reactions Under Messages</li>
 *     <li>Chat Overflow: My Messages ({@code -109}) &amp; Fake Typing ({@code -106})</li>
 * </ul>
 */
public final class ChatUxHooks {

    /** Signed-byte menu IDs (-128..-2) for R8 ActionBarMenuItem narrowing compatibility. */
    public static final int ID_CHAT_MENU_MY_MESSAGES = -109;
    public static final int ID_CHAT_MENU_FAKE_TYPING = -106;
    public static final int ID_PROFILE_TRACK_USER = -105;

    private static final int ID_TEXT_DIR_RTL = 0x5456_7001;
    private static final int ID_TEXT_DIR_LTR = 0x5456_7002;
    private static final int ID_TEXT_DIR_CTL = 0x5456_7003;

    private static final int TAG_HIDE_KB_ATTACHED = 0x54564B42;
    private static final int TAG_TEXT_DIR_ATTACHED = 0x54564452;
    private static final int TAG_STICKER_SCALE_STATE = 0x54565353;
    private static final long CROP_FAILURE_GUARD_TTL_MS = 15_000L;

    private static volatile boolean initialized = false;
    private static volatile long lastCropFailureAtMs = 0L;
    private static final Set<Class<?>> HOOKED_CLICK_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Set<Class<?>> HOOKED_SCROLL_VIEW_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Set<Class<?>> HOOKED_DOUBLE_TAP_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Object, WeakReference<Object>> LISTENER_TO_CHAT =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Integer, CharSequence> SAVED_PHOTO_CAPTIONS =
            Collections.synchronizedMap(new java.util.LinkedHashMap<Integer, CharSequence>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Integer, CharSequence> eldest) {
                    return size() > 64;
                }
            });

    static final class StickerScaleState {
        WeakReference<Object> lastMsgRef;
        float baseW;
        float baseH;
        float lastAppliedW;
        float lastAppliedH;
    }

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    private ChatUxHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookMentionById();
            hookNormalPaste();
            hookChatCellDeclutter();
            hookChatActivityUx();
            hookReactionGuards();
            hookTranslateBarAndDeclutter();
            hookStickerTimeScaleAndCache();
            hookDefaultHideSenderForward();
            hookComposerTextDirectionMenu();
            hookPhotoCropAndCaptionGuard();
            hookSpecialContactsTracker();
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    private static void hookMentionById() {
        Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (smhCls == null || paramsCls == null) return;

        String methodName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageParams");
        Method target = ReflectHelper.findMethodExactIfExists(smhCls, methodName, paramsCls);
        if (target == null && !"sendMessage".equals(methodName)) {
            target = ReflectHelper.findMethodExactIfExists(smhCls, "sendMessage", paramsCls);
        }
        if (target == null) return;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            @SuppressWarnings("unchecked")
            protected void beforeMethod(MethodHookParam param) {
                ChatUxConfig.State cfg = ChatUxConfig.load();
                if (!cfg.enabled || !cfg.mentionById) return;
                if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
                try {
                    Object paramsObj = param.args[0];
                    String msg = MappedReflect.getString(paramsObj, "SendMessageParams", "message");
                    if (msg == null || msg.isEmpty()) return;
                    List<ChatUxConfig.MentionToken> tokens = ChatUxConfig.findMentionByIdTokens(msg);
                    if (tokens.isEmpty()) return;

                    int account = MappedReflect.getInt(param.thisObject, "BaseController", "currentAccount",
                            UserConfig.getSelectedAccount());
                    MessagesController mc = MessagesController.getInstance(account);
                    if (mc == null) return;

                    Object rawEnts = MappedReflect.getObject(paramsObj, "SendMessageParams", "entities");
                    ArrayList<Object> ents = rawEnts instanceof ArrayList
                            ? (ArrayList<Object>) rawEnts : new ArrayList<>();

                    StringBuilder sb = new StringBuilder(msg.length());
                    int cursor = 0;
                    List<int[]> replacements = new ArrayList<>();
                    List<Object> newMentionEntities = new ArrayList<>();

                    for (ChatUxConfig.MentionToken tok : tokens) {
                        Object user = mc.getUser(tok.userId);
                        if (user == null) continue;
                        Object inputUser = buildInputUser(mc, user);
                        if (inputUser == null) continue;
                        Object mentionEntity = ClassLoad.newTlInstance(ClassNames.TLRPC_TL_INPUT_MESSAGE_ENTITY_MENTION_NAME);
                        if (mentionEntity == null) continue;

                        String displayName = formatDisplayName(user, tok.userId);
                        sb.append(msg, cursor, tok.start);
                        int newOffset = sb.length();
                        sb.append(displayName);
                        cursor = tok.end;

                        replacements.add(new int[]{tok.start, tok.end, displayName.length()});

                        MappedReflect.setInt(mentionEntity, "TLRPC$MessageEntity", "offset", newOffset);
                        MappedReflect.setInt(mentionEntity, "TLRPC$MessageEntity", "length", displayName.length());
                        MappedReflect.setObject(mentionEntity, "TLRPC$TL_inputMessageEntityMentionName", "user_id", inputUser);
                        newMentionEntities.add(mentionEntity);
                    }

                    if (!newMentionEntities.isEmpty()) {
                        // Shift all pre-existing MessageEntity offsets/lengths to stay aligned after replacements
                        if (!ents.isEmpty()) {
                            int n = ents.size();
                            int[] offsets = new int[n];
                            int[] lengths = new int[n];
                            for (int i = 0; i < n; i++) {
                                Object ent = ents.get(i);
                                if (ent != null) {
                                    offsets[i] = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "offset", 0);
                                    lengths[i] = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "length", 0);
                                }
                            }
                            remapEntityRangesForReplacements(offsets, lengths, replacements);
                            for (int i = 0; i < n; i++) {
                                Object ent = ents.get(i);
                                if (ent != null) {
                                    MappedReflect.setInt(ent, "TLRPC$MessageEntity", "offset", offsets[i]);
                                    MappedReflect.setInt(ent, "TLRPC$MessageEntity", "length", lengths[i]);
                                }
                            }
                        }
                        ents.addAll(newMentionEntities);
                        sb.append(msg, cursor, msg.length());
                        MappedReflect.setObject(paramsObj, "SendMessageParams", "message", sb.toString());
                        MappedReflect.setObject(paramsObj, "SendMessageParams", "entities", ents);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    /**
     * Shifts pre-existing entity {@code (offset, length)} ranges to stay accurately aligned after
     * sorted, non-overlapping text replacements {@code [origStart, origEnd, newLen]}.
     */
    static void remapEntityRangesForReplacements(int[] offsets, int[] lengths, List<int[]> replacements) {
        if (offsets == null || lengths == null || replacements == null || replacements.isEmpty()) return;
        int count = Math.min(offsets.length, lengths.length);
        for (int i = 0; i < count; i++) {
            int eStart = offsets[i];
            int eEnd = eStart + Math.max(0, lengths[i]);
            int newStart = mapBoundaryThroughReplacements(eStart, replacements, false);
            int newEnd = mapBoundaryThroughReplacements(eEnd, replacements, true);
            offsets[i] = Math.max(0, newStart);
            lengths[i] = Math.max(0, newEnd - offsets[i]);
        }
    }

    private static int mapBoundaryThroughReplacements(int pos, List<int[]> replacements, boolean isEnd) {
        int shift = 0;
        for (int[] r : replacements) {
            int rStart = r[0];
            int rEnd = r[1];
            int rNewLen = r[2];
            int delta = rNewLen - (rEnd - rStart);
            if (rEnd <= pos) {
                shift += delta;
            } else if (rStart < pos) {
                // Boundary fell strictly inside a replaced token
                return isEnd ? (rStart + shift + rNewLen) : (rStart + shift);
            } else {
                break;
            }
        }
        return pos + shift;
    }

    private static Object buildInputUser(MessagesController mc, Object user) {
        try {
            Object rawMc = mc.getMessagesController();
            if (rawMc == null) return null;
            String mapped = Obfuscate.getMethodName("MessagesController", "getInputUser");
            for (String name : new String[]{mapped, "getInputUser"}) {
                if (name == null || name.isEmpty()) continue;
                for (Method m : rawMc.getClass().getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers()) && name.equals(m.getName())
                            && m.getParameterCount() == 1
                            && m.getParameterTypes()[0].isInstance(user)) {
                        m.setAccessible(true);
                        return m.invoke(rawMc, user);
                    }
                }
            }
            // R8 fallback: unique 1-arg (TLRPC$User) -> TLRPC$InputUser method on MessagesController
            Class<?> inputUserCls = ClassLoad.getClass(ClassNames.TLRPC_INPUT_USER, Utils.classLoader, false);
            if (inputUserCls != null) {
                for (Method m : rawMc.getClass().getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers())
                            && m.getParameterCount() == 1
                            && m.getParameterTypes()[0].isInstance(user)
                            && inputUserCls.isAssignableFrom(m.getReturnType())) {
                        m.setAccessible(true);
                        return m.invoke(rawMc, user);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static String formatDisplayName(Object user, long fallbackId) {
        String first = MappedReflect.getString(user, "TLRPC$User", "first_name");
        String last = MappedReflect.getString(user, "TLRPC$User", "last_name");
        StringBuilder sb = new StringBuilder();
        if (first != null && !first.trim().isEmpty()) sb.append(first.trim());
        if (last != null && !last.trim().isEmpty()) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(last.trim());
        }
        return sb.length() > 0 ? sb.toString() : ("User " + fallbackId);
    }

    private static void hookNormalPaste() {
        try {
            Method m = ReflectHelper.findMethodExactIfExists(TextView.class, "onTextContextMenuItem", int.class);
            if (m == null) return;
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) return;
                    if ((Integer) param.args[0] != android.R.id.paste) return;
                    if (!(param.thisObject instanceof EditText)) return;
                    ChatUxConfig.State cfg = ChatUxConfig.load();
                    if (!cfg.enabled || !cfg.useNormalPaste) return;
                    // Route standard Paste through Android's built-in Paste as Plain Text
                    param.args[0] = android.R.id.pasteAsPlainText;
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookChatCellDeclutter() {
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;

        String shareM = Obfuscate.getMethodName("ChatMessageCell", "checkNeedDrawShareButton");
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (msgObjCls != null && shareM != null) {
            Method target = ReflectHelper.findMethodExactIfExists(cellCls, shareM, msgObjCls);
            if (target == null && !"checkNeedDrawShareButton".equals(shareM)) {
                target = ReflectHelper.findMethodExactIfExists(cellCls, "checkNeedDrawShareButton", msgObjCls);
            }
            if (target != null && target.getReturnType() == boolean.class) {
                HMethod.hookMethod(target, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (cfg.enabled && cfg.hideChannelShareButton) {
                            param.setResult(Boolean.FALSE);
                        }
                    }
                });
            }
        }

        String reactM = Obfuscate.getMethodName("ChatMessageCell", "hasReactionsToDraw");
        if (reactM != null) {
            Method target = ReflectHelper.findMethodExactIfExists(cellCls, reactM);
            if (target == null && !"hasReactionsToDraw".equals(reactM)) {
                target = ReflectHelper.findMethodExactIfExists(cellCls, "hasReactionsToDraw");
            }
            if (target != null && target.getReturnType() == boolean.class) {
                HMethod.hookMethod(target, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (cfg.enabled && cfg.hideReactionsUnderMessages) {
                            param.setResult(Boolean.FALSE);
                        }
                    }
                });
            }
        }

        String drawReactM = Obfuscate.getMethodName("ChatMessageCell", "drawReactionsLayout");
        if (drawReactM != null) {
            Method drawTarget = ReflectHelper.findMethodExactIfExists(
                    cellCls, drawReactM, android.graphics.Canvas.class, float.class, Integer.class);
            if (drawTarget == null && !"drawReactionsLayout".equals(drawReactM)) {
                drawTarget = ReflectHelper.findMethodExactIfExists(
                        cellCls, "drawReactionsLayout", android.graphics.Canvas.class, float.class, Integer.class);
            }
            if (drawTarget != null) {
                HMethod.hookMethod(drawTarget, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (cfg.enabled && cfg.hideReactionsUnderMessages) {
                            param.setResult(null);
                        }
                    }
                });
            }
        }
    }

    private static void hookChatActivityUx() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
        Method createViewM = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
        if (createViewM == null && !"createView".equals(createViewName)) {
            createViewM = ReflectHelper.findMethodInHierarchy(chatCls, "createView", Context.class);
        }
        if (createViewM == null) return;

        HMethod.hookMethod(createViewM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (param.thisObject == null) return;
                ChatUxConfig.State cfg = ChatUxConfig.load();
                if (!cfg.enabled) return;
                try {
                    ChatActivity chat = new ChatActivity(param.thisObject);
                    long dialogId = chat.getDialogId();
                    int account = chat.getCurrentAccount();

                    // 1. Hide Keyboard on Scroll (tag unconditionally so live toggle works; zero OnTouchListener clobber)
                    attachHideKeyboardOnScroll(param.thisObject);

                    // 1b. Hook concrete chatListView item click listener for Disable Double-Tap Reaction
                    attachConcreteDoubleTapGuard(param.thisObject);

                    // 2. Chat Overflow Menu entries: My Messages (-109) & Fake Typing (-106)
                    ActionBarMenuItem headerItem = chat.getHeaderItem();
                    boolean addedAny = false;
                    if (headerItem.getActionBarMenuItem() != null) {
                        if (cfg.showMyMessagesMenu && dialogId < 0L) {
                            int icon = SettingsIconResolver.resolveDrawableId("msg_search", "ic_ab_search");
                            headerItem.lazilyAddSubItem(ID_CHAT_MENU_MY_MESSAGES, icon,
                                    Translator.get(Keys.ChatUxMyMessages));
                            addedAny = true;
                        }
                        if (cfg.enableFakeTypingMenu && dialogId != 0L) {
                            int icon = SettingsIconResolver.resolveDrawableId("msg_edit", "msg_input_attach");
                            boolean active = GhostActions.isFakeTypingActive(account, dialogId);
                            headerItem.lazilyAddSubItem(ID_CHAT_MENU_FAKE_TYPING, icon,
                                    Translator.get(active ? Keys.ChatUxStopFakeTyping : Keys.ChatUxStartFakeTyping));
                            addedAny = true;
                        }
                    }

                    if (addedAny) {
                        Object actionBar = chat.getActionBar();
                        if (actionBar != null) {
                            String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                            if (ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) != null) {
                                Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                                if (listener != null) {
                                    LISTENER_TO_CHAT.put(listener, new WeakReference<>(param.thisObject));
                                    hookOverflowClick(listener.getClass());
                                }
                            }
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void attachHideKeyboardOnScroll(Object chatActivity) {
        try {
            Object lvObj = MappedReflect.getObject(chatActivity, "ChatActivity", "chatListView");
            if (!(lvObj instanceof View)) return;
            View lv = (View) lvObj;
            if (Boolean.TRUE.equals(lv.getTag(TAG_HIDE_KB_ATTACHED))) return;
            lv.setTag(TAG_HIDE_KB_ATTACHED, Boolean.TRUE);

            Class<?> lvCls = lv.getClass();
            if (!HOOKED_SCROLL_VIEW_CLASSES.add(lvCls)) return;
            // RecyclerView#onScrollStateChanged(int) fires ONCE on SCROLL_STATE_DRAGGING (1) —
            // never clobbers OnTouchListener and eliminates per-ACTION_MOVE IMM IPC spam.
            Method scrollStateM = ReflectHelper.findMethodInHierarchy(lvCls, "onScrollStateChanged", int.class);
            if (scrollStateM != null) {
                HMethod.hookMethod(scrollStateM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) return;
                        if ((Integer) param.args[0] != 1) return; // RecyclerView.SCROLL_STATE_DRAGGING
                        if (!(param.thisObject instanceof View)) return;
                        View v = (View) param.thisObject;
                        if (!Boolean.TRUE.equals(v.getTag(TAG_HIDE_KB_ATTACHED))) return;
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (!cfg.enabled || !cfg.hideKeyboardOnScroll) return;
                        try {
                            InputMethodManager imm = (InputMethodManager) v.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (imm != null && imm.isAcceptingText()) {
                                imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Hooks concrete {@code RecyclerListView$OnItemClickListenerExtended} implementations attached
     * to {@code chatListView} (never abstract interface methods), matching {@code hasDoubleTap(View, int)Z}
     * and {@code onDoubleTap(View, int, float, float)V} across both unobfuscated and R8 builds.
     */
    private static void attachConcreteDoubleTapGuard(Object chatActivity) {
        try {
            Object lvObj = MappedReflect.getObject(chatActivity, "ChatActivity", "chatListView");
            if (lvObj == null) return;
            for (Class<?> c = lvObj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    f.setAccessible(true);
                    Object candidate = f.get(lvObj);
                    if (candidate == null || candidate instanceof View) continue;
                    hookConcreteDoubleTapListenerClass(candidate.getClass());
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void hookConcreteDoubleTapListenerClass(Class<?> listenerCls) {
        if (listenerCls == null || listenerCls.isInterface() || Modifier.isAbstract(listenerCls.getModifiers())) {
            return;
        }
        Method hasDoubleTap = null;
        Method onDoubleTap = null;
        for (Method m : listenerCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || Modifier.isAbstract(m.getModifiers())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (m.getReturnType() == boolean.class && pt.length == 2
                    && pt[0] == View.class && pt[1] == int.class) {
                hasDoubleTap = m;
            } else if (m.getReturnType() == void.class && pt.length == 4
                    && pt[0] == View.class && pt[1] == int.class
                    && pt[2] == float.class && pt[3] == float.class) {
                onDoubleTap = m;
            }
        }
        if (hasDoubleTap == null && onDoubleTap == null) return;
        if (!HOOKED_DOUBLE_TAP_CLASSES.add(listenerCls)) return;

        if (hasDoubleTap != null) {
            HMethod.hookMethod(hasDoubleTap, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ChatUxConfig.State cfg = ChatUxConfig.load();
                    if (cfg.enabled && cfg.disableDoubleTapReaction) {
                        param.setResult(Boolean.FALSE);
                    }
                }
            });
        }
        if (onDoubleTap != null) {
            HMethod.hookMethod(onDoubleTap, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ChatUxConfig.State cfg = ChatUxConfig.load();
                    if (cfg.enabled && cfg.disableDoubleTapReaction) {
                        param.setResult(null);
                    }
                }
            });
        }
    }

    private static void hookOverflowClick(Class<?> listenerCls) {
        if (!HOOKED_CLICK_CLASSES.add(listenerCls)) return;
        String clickName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
        Method m = ReflectHelper.findMethodInHierarchy(listenerCls, clickName, int.class);
        if (m == null && !"onItemClick".equals(clickName)) {
            m = ReflectHelper.findMethodInHierarchy(listenerCls, "onItemClick", int.class);
        }
        if (m == null) return;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) return;
                int id = (Integer) param.args[0];
                if (id != ID_CHAT_MENU_MY_MESSAGES && id != ID_CHAT_MENU_FAKE_TYPING) return;
                param.setResult(null);

                Object chatFrag = resolveOuterChatActivity(param.thisObject);
                if (chatFrag == null) {
                    WeakReference<Object> ref = LISTENER_TO_CHAT.get(param.thisObject);
                    chatFrag = ref != null ? ref.get() : null;
                }
                if (chatFrag == null) return;

                ChatActivity chat = new ChatActivity(chatFrag);
                int account = chat.getCurrentAccount();
                long dialogId = chat.getDialogId();

                if (id == ID_CHAT_MENU_MY_MESSAGES) {
                    final Object fChat = chatFrag;
                    MainHandlerHolder.INSTANCE.post(() -> triggerMyMessagesSearch(fChat, account));
                } else if (id == ID_CHAT_MENU_FAKE_TYPING) {
                    boolean nowActive = GhostActions.toggleFakeTyping(account, dialogId);
                    MainHandlerHolder.INSTANCE.post(() -> {
                        Context ctx = Utils.getCurrentActivity();
                        if (ctx != null) {
                            Toast.makeText(ctx,
                                    Translator.get(nowActive ? Keys.ChatUxFakeTypingOn : Keys.ChatUxFakeTypingOff),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        });
    }

    private static void triggerMyMessagesSearch(Object chatFrag, int account) {
        try {
            long selfId = UserConfig.getInstance(account).getClientUserId();
            if (selfId <= 0L) return;
            Object selfUser = MessagesController.getInstance(account).getUser(selfId);
            if (selfUser == null) return;

            // Try ChatActivity#openSearchWithText(String) or searchUser field + searchItem click
            Class<?> cls = chatFrag.getClass();
            for (Method m : cls.getDeclaredMethods()) {
                if ("openSearchWithText".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getParameterTypes()[0] == String.class) {
                    m.setAccessible(true);
                    m.invoke(chatFrag, "");
                    break;
                }
            }
            for (Method m : cls.getDeclaredMethods()) {
                if ("searchMessagesInChat".equals(m.getName()) && m.getParameterCount() >= 4) {
                    Class<?>[] pt = m.getParameterTypes();
                    if (pt[0] == String.class && pt[1] == long.class) {
                        // Look for setSearchUser(TLObject)
                        break;
                    }
                }
            }
            for (Method m : cls.getDeclaredMethods()) {
                if ("setSearchUser".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isInstance(selfUser)) {
                    m.setAccessible(true);
                    m.invoke(chatFrag, selfUser);
                    return;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Object resolveOuterChatActivity(Object listener) {
        if (listener == null) return null;
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return null;
        for (java.lang.reflect.Field f : listener.getClass().getDeclaredFields()) {
            if (chatCls.isAssignableFrom(f.getType())) {
                try {
                    f.setAccessible(true);
                    return f.get(listener);
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static void hookReactionGuards() {
        // 1. Turn off full-screen emoji burst/fly-in while keeping reaction pills on messages
        Class<?> reoCls = ClassLoad.getClass(ClassNames.REACTIONS_EFFECT_OVERLAY, Utils.classLoader, false);
        if (reoCls != null) {
            String showName = Obfuscate.getMethodName("ReactionsEffectOverlay", "show");
            for (Method m : reoCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())) continue;
                if (("show".equals(m.getName()) || (showName != null && showName.equals(m.getName())))
                        && m.getParameterCount() >= 8) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            ChatUxConfig.State cfg = ChatUxConfig.load();
                            if (cfg.enabled && cfg.turnOffReactionEffects) {
                                param.setResult(null);
                            }
                        }
                    });
                }
            }
        }
        // Double-tap reaction suppression is hooked on concrete RecyclerListView$OnItemClickListenerExtended
        // implementations in attachConcreteDoubleTapGuard (never on abstract interface methods).
    }

    private static void hookTranslateBarAndDeclutter() {
        // 1. Hide persistent top translate bar (manual translate stays available in menus)
        Class<?> tcCls = ClassLoad.getClass(ClassNames.TRANSLATE_CONTROLLER, Utils.classLoader, false);
        if (tcCls != null) {
            String hidName = Obfuscate.getMethodName("TranslateController", "isTranslateDialogHidden");
            Method m = ReflectHelper.findMethodExactIfExists(tcCls, hidName, long.class);
            if (m == null && !"isTranslateDialogHidden".equals(hidName)) {
                m = ReflectHelper.findMethodExactIfExists(tcCls, "isTranslateDialogHidden", long.class);
            }
            if (m != null && m.getReturnType() == boolean.class) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (cfg.enabled && cfg.hideTranslateBar) {
                            param.setResult(Boolean.TRUE);
                        }
                    }
                });
            }
        }

        // 2. Hide Send-As channel identity button beside composer
        Class<?> enterCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW, Utils.classLoader, false);
        if (enterCls != null) {
            String sendAsName = Obfuscate.getMethodName("ChatActivityEnterView", "updateSendAsButton");
            Method m = ReflectHelper.findMethodExactIfExists(enterCls, sendAsName, boolean.class, boolean.class);
            if (m == null && !"updateSendAsButton".equals(sendAsName)) {
                m = ReflectHelper.findMethodExactIfExists(enterCls, "updateSendAsButton", boolean.class, boolean.class);
            }
            if (m != null) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (!cfg.enabled || !cfg.hideSendAsButton || param.thisObject == null) return;
                        try {
                            Object btn = ReflectHelper.getObjectField(param.thisObject, "sendAsButton");
                            if (btn instanceof View) {
                                ((View) btn).setVisibility(View.GONE);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        }

        // 3. Hide greeting sticker view & channel bottom bar clutter buttons (Search / DM / Info)
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls != null) {
            Method greetM = ReflectHelper.findMethodExactIfExists(chatCls, "updateGreetingLock");
            if (greetM != null) {
                HMethod.hookMethod(greetM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (!cfg.enabled || !cfg.hideGreetingStickers || param.thisObject == null) return;
                        try {
                            Object greet = ReflectHelper.getObjectField(param.thisObject, "greetingsViewContainer");
                            if (greet instanceof View) {
                                ((View) greet).setVisibility(View.GONE);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }

            Method bottomOverlayM = ReflectHelper.findMethodExactIfExists(chatCls, "updateBottomOverlay", boolean.class);
            if (bottomOverlayM != null) {
                HMethod.hookMethod(bottomOverlayM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (!cfg.enabled || !cfg.hideChannelBarButtons || param.thisObject == null) return;
                        String[] clutterFields = new String[]{
                                "channelSearchButton", "channelDirectMessagesButton",
                                "channelInfoButton", "bottomOverlayGiftButton"
                        };
                        for (String fn : clutterFields) {
                            try {
                                Object btn = ReflectHelper.getObjectField(param.thisObject, fn);
                                if (btn instanceof View) {
                                    ((View) btn).setVisibility(View.GONE);
                                }
                            } catch (Throwable ignored) {}
                        }
                    }
                });
            }
        }
    }

    private static void hookStickerTimeScaleAndCache() {
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls != null) {
            // 1. Hide time & read checks on stickers & big animated emoji (drawTime + R8-inlined drawTimeInternal)
            BaseMethodHook hideStickerTimeHook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ChatUxConfig.State cfg = ChatUxConfig.load();
                    if (!cfg.enabled || !cfg.hideTimeOnStickers || param.thisObject == null) return;
                    if (isStickerOrAnimatedEmojiCell(param.thisObject)) {
                        param.setResult(null);
                    }
                }
            };
            String drawTimeName = Obfuscate.getMethodName("ChatMessageCell", "drawTime");
            Method drawTimeM = ReflectHelper.findMethodExactIfExists(
                    cellCls, drawTimeName, Canvas.class, float.class, boolean.class);
            if (drawTimeM == null && !"drawTime".equals(drawTimeName)) {
                drawTimeM = ReflectHelper.findMethodExactIfExists(
                        cellCls, "drawTime", Canvas.class, float.class, boolean.class);
            }
            if (drawTimeM != null) {
                HMethod.hookMethod(drawTimeM, hideStickerTimeHook);
            }
            String drawTimeIntName = Obfuscate.getMethodName("ChatMessageCell", "drawTimeInternal");
            Method drawTimeIntM = ReflectHelper.findMethodExactIfExists(
                    cellCls, drawTimeIntName,
                    Canvas.class, float.class, boolean.class, float.class,
                    android.text.StaticLayout.class, float.class, boolean.class);
            if (drawTimeIntM == null && !"drawTimeInternal".equals(drawTimeIntName)) {
                drawTimeIntM = ReflectHelper.findMethodExactIfExists(
                        cellCls, "drawTimeInternal",
                        Canvas.class, float.class, boolean.class, float.class,
                        android.text.StaticLayout.class, float.class, boolean.class);
            }
            if (drawTimeIntM != null) {
                HMethod.hookMethod(drawTimeIntM, hideStickerTimeHook);
            }

            // 2. Scale sticker display dimensions in chat without exponential compounding across onMeasure passes
            Method onMeasureM = ReflectHelper.findMethodExactIfExists(cellCls, "onMeasure", int.class, int.class);
            if (onMeasureM != null) {
                HMethod.hookMethod(onMeasureM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!(param.thisObject instanceof View)) return;
                        View cell = (View) param.thisObject;
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        float scale = (cfg.enabled && cfg.stickerScalePercent != 100)
                                ? ChatUxConfig.normalizeStickerScale(cfg.stickerScalePercent) / 100f
                                : 1.0f;
                        StickerScaleState existing = cell.getTag(TAG_STICKER_SCALE_STATE) instanceof StickerScaleState
                                ? (StickerScaleState) cell.getTag(TAG_STICKER_SCALE_STATE) : null;
                        if (scale == 1.0f && existing == null) return;
                        Object msgObj = readCellMessageObject(cell);
                        if (msgObj == null || !isPureStickerMessage(msgObj)) return;
                        try {
                            Object img = MappedReflect.getObject(cell, "ChatMessageCell", "photoImage");
                            if (img == null) return;
                            float[] xywh = readImageReceiverBounds(img);
                            if (xywh == null || xywh[2] <= 40f || xywh[3] <= 40f) return;
                            if (existing == null) {
                                existing = new StickerScaleState();
                                cell.setTag(TAG_STICKER_SCALE_STATE, existing);
                            }
                            float[] targetWh = computeScaledStickerSize(existing, msgObj, xywh[2], xywh[3], scale);
                            if (targetWh != null) {
                                writeImageReceiverBounds(img, xywh[0], xywh[1], targetWh[0], targetWh[1]);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        }

        // 3. Keep downloaded stickers out of Telegram automatic cache eviction
        try {
            Method deleteM = ReflectHelper.findMethodExactIfExists(File.class, "delete");
            if (deleteM != null) {
                HMethod.hookMethod(deleteM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (!cfg.enabled || !cfg.keepDownloadedStickers || !(param.thisObject instanceof File)) return;
                        String path = ((File) param.thisObject).getPath();
                        String tName = Thread.currentThread().getName();
                        if (shouldProtectStickerFileDelete(path, tName)) {
                            param.setResult(Boolean.FALSE);
                        }
                    }
                });
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Pure-Java sticker scaling guard that records each bound message's unscaled baseline
     * dimensions so repeated {@code onMeasure} passes never compound {@code w * scale^N}.
     */
    static float[] computeScaledStickerSize(
            StickerScaleState state, Object msgObj, float currentW, float currentH, float scale) {
        if (state == null || currentW <= 0f || currentH <= 0f || scale <= 0f) return null;
        Object prevMsg = state.lastMsgRef != null ? state.lastMsgRef.get() : null;
        boolean freshMeasure = prevMsg != msgObj
                || state.baseW <= 0f
                || state.baseH <= 0f
                || Math.abs(currentW - state.lastAppliedW) > 1.5f
                || Math.abs(currentH - state.lastAppliedH) > 1.5f;
        if (freshMeasure) {
            state.lastMsgRef = new WeakReference<>(msgObj);
            state.baseW = currentW;
            state.baseH = currentH;
        }
        float targetW = state.baseW * scale;
        float targetH = state.baseH * scale;
        state.lastAppliedW = targetW;
        state.lastAppliedH = targetH;
        if (Math.abs(currentW - targetW) <= 0.5f && Math.abs(currentH - targetH) <= 0.5f) {
            return null;
        }
        return new float[]{targetW, targetH};
    }

    /**
     * Protects cached Telegram stickers from automatic background cache eviction threads
     * ({@code globalQueue}, {@code stageQueue}, cache sweepers) while allowing explicit UI/TeleVip deletes.
     */
    static boolean shouldProtectStickerFileDelete(String path, String threadName) {
        if (path == null || path.isEmpty() || threadName == null || threadName.isEmpty()) return false;
        String lowerPath = path.toLowerCase(Locale.US);
        if (lowerPath.endsWith(".tmp") || lowerPath.contains("televipnext")) return false;
        boolean isStickerFile = lowerPath.endsWith(".tgs")
                || lowerPath.contains("/stickers/")
                || (lowerPath.endsWith(".webp") && (lowerPath.contains("sticker") || lowerPath.contains("/cache/")));
        if (!isStickerFile) return false;
        String lowerThread = threadName.toLowerCase(Locale.US);
        return lowerThread.contains("globalqueue")
                || lowerThread.contains("stagequeue")
                || lowerThread.contains("cache")
                || lowerThread.contains("clean");
    }

    private static float[] readImageReceiverBounds(Object img) {
        try {
            Method getX = ReflectHelper.findMethodExactIfExists(img.getClass(), "getImageX");
            Method getY = ReflectHelper.findMethodExactIfExists(img.getClass(), "getImageY");
            Method getW = ReflectHelper.findMethodExactIfExists(img.getClass(), "getImageWidth");
            Method getH = ReflectHelper.findMethodExactIfExists(img.getClass(), "getImageHeight");
            if (getX != null && getY != null && getW != null && getH != null) {
                return new float[]{
                        (float) getX.invoke(img),
                        (float) getY.invoke(img),
                        (float) getW.invoke(img),
                        (float) getH.invoke(img)
                };
            }
            Field fx = MappedReflect.resolveField(img.getClass(), "ImageReceiver", "imageX");
            Field fy = MappedReflect.resolveField(img.getClass(), "ImageReceiver", "imageY");
            Field fw = MappedReflect.resolveField(img.getClass(), "ImageReceiver", "imageW");
            Field fh = MappedReflect.resolveField(img.getClass(), "ImageReceiver", "imageH");
            if (fx != null && fy != null && fw != null && fh != null
                    && fx.getType() == float.class && fw.getType() == float.class) {
                return new float[]{fx.getFloat(img), fy.getFloat(img), fw.getFloat(img), fh.getFloat(img)};
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void writeImageReceiverBounds(Object img, float x, float y, float w, float h) {
        try {
            Method setCoords = ReflectHelper.findMethodExactIfExists(
                    img.getClass(), "setImageCoords", float.class, float.class, float.class, float.class);
            if (setCoords != null) {
                setCoords.invoke(img, x, y, w, h);
                return;
            }
            Field fx = MappedReflect.resolveField(img.getClass(), "ImageReceiver", "imageX");
            Field fy = MappedReflect.resolveField(img.getClass(), "ImageReceiver", "imageY");
            Field fw = MappedReflect.resolveField(img.getClass(), "ImageReceiver", "imageW");
            Field fh = MappedReflect.resolveField(img.getClass(), "ImageReceiver", "imageH");
            if (fx != null && fy != null && fw != null && fh != null
                    && fx.getType() == float.class && fw.getType() == float.class) {
                fx.setFloat(img, x);
                fy.setFloat(img, y);
                fw.setFloat(img, w);
                fh.setFloat(img, h);
            }
        } catch (Throwable ignored) {}
    }

    private static Object readCellMessageObject(Object cell) {
        if (cell == null) return null;
        Object msgObj = MappedReflect.getObject(cell, "ChatMessageCell", "currentMessageObject");
        if (msgObj != null) return msgObj;
        try {
            String mapped = Obfuscate.getMethodName("ChatMessageCell", "getMessageObject");
            for (String n : new String[]{mapped, "getMessageObject"}) {
                if (n == null || n.isEmpty()) continue;
                Method m = ReflectHelper.findMethodExactIfExists(cell.getClass(), n);
                if (m != null && !Modifier.isStatic(m.getModifiers())) {
                    Object res = m.invoke(cell);
                    if (res != null) return res;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean isStickerOrAnimatedEmojiCell(Object cell) {
        Object msgObj = readCellMessageObject(cell);
        if (msgObj == null) return false;
        try {
            for (String name : new String[]{"isSticker", "isAnimatedSticker", "isAnimatedEmoji"}) {
                String mapped = Obfuscate.getMethodName("MessageObject", name);
                Method m = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), mapped);
                if (m == null && !name.equals(mapped)) {
                    m = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), name);
                }
                if (m != null && m.getReturnType() == boolean.class && Boolean.TRUE.equals(m.invoke(msgObj))) {
                    return true;
                }
            }
            return isDocumentStickerFallback(msgObj);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isPureStickerMessage(Object msgObj) {
        if (msgObj == null) return false;
        try {
            for (String exclude : new String[]{"isAnimatedEmoji", "isDice"}) {
                String mapped = Obfuscate.getMethodName("MessageObject", exclude);
                Method m = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), mapped);
                if (m == null && !exclude.equals(mapped)) {
                    m = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), exclude);
                }
                if (m != null && m.getReturnType() == boolean.class && Boolean.TRUE.equals(m.invoke(msgObj))) {
                    return false;
                }
            }
            for (String include : new String[]{"isSticker", "isAnimatedSticker"}) {
                String mapped = Obfuscate.getMethodName("MessageObject", include);
                Method m = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), mapped);
                if (m == null && !include.equals(mapped)) {
                    m = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), include);
                }
                if (m != null && m.getReturnType() == boolean.class && Boolean.TRUE.equals(m.invoke(msgObj))) {
                    return true;
                }
            }
            return isDocumentStickerFallback(msgObj);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isDocumentStickerFallback(Object msgObj) {
        Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
        if (owner == null) return false;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return false;
        Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (doc == null) return false;
        String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
        if ("image/webp".equals(mime) || "application/x-tgsticker".equals(mime) || "video/webm".equals(mime)) {
            Object attrs = MappedReflect.getObject(doc, "TLRPC$Document", "attributes");
            if (attrs instanceof List<?>) {
                for (Object a : (List<?>) attrs) {
                    if (a != null && a.getClass().getSimpleName().contains("Sticker")) {
                        return true;
                    }
                }
            }
            return "image/webp".equals(mime) || "application/x-tgsticker".equals(mime);
        }
        return false;
    }

    private static void hookDefaultHideSenderForward() {
        Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
        if (cmCls == null) return;
        Class<?>[] expectedTypes = new Class[]{
                ClassLoad.getClass(ClassNames.TL_OBJECT),
                ClassLoad.getClass(ClassNames.REQUEST_DELEGATE),
                ClassLoad.getClass(ClassNames.REQUEST_DELEGATE_TIMESTAMP),
                ClassLoad.getClass(ClassNames.QUICK_ACK_DELEGATE),
                ClassLoad.getClass(ClassNames.WRITE_TO_SOCKET_DELEGATE),
                int.class, int.class, int.class, boolean.class, int.class
        };
        HMethod.hookMethod(
                cmCls,
                Obfuscate.getMethodName("ConnectionsManager", "sendRequestInternal"),
                ArgsResolver.merge("sendRequestInternal", expectedTypes, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (!cfg.enabled || !cfg.defaultHideSenderForward) return;
                        if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
                        Object req = param.args[0];
                        String fwdClsName = Obfuscate.getClassName(ClassNames.TL_MESSAGES_FORWARD_MESSAGES);
                        String rn = req.getClass().getName();
                        if (!rn.equals(fwdClsName) && !rn.contains("TL_messages_forwardMessages")) return;
                        try {
                            // Keep sender name when forwarding to Saved Messages (InputPeerSelf)
                            Object toPeer = ReflectHelper.getObjectField(req, "to_peer");
                            if (toPeer != null && toPeer.getClass().getSimpleName().contains("Self")) {
                                return;
                            }
                            ReflectHelper.setBooleanField(req, "drop_author", true);
                        } catch (Throwable ignored) {}
                    }
                }));
    }

    private static void hookComposerTextDirectionMenu() {
        try {
            Method setFocus = ReflectHelper.findMethodExactIfExists(TextView.class, "onFocusChanged",
                    boolean.class, int.class, Rect.class);
            if (setFocus == null) return;
            HMethod.hookMethod(setFocus, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    ChatUxConfig.State cfg = ChatUxConfig.load();
                    if (!cfg.enabled || !cfg.composerTextDirectionMenu) return;
                    if (!(param.thisObject instanceof EditText)) return;
                    if (param.args == null || param.args.length == 0 || !Boolean.TRUE.equals(param.args[0])) return;
                    EditText et = (EditText) param.thisObject;
                    if (Boolean.TRUE.equals(et.getTag(TAG_TEXT_DIR_ATTACHED))) return;
                    et.setTag(TAG_TEXT_DIR_ATTACHED, Boolean.TRUE);
                    final ActionMode.Callback prev = et.getCustomSelectionActionModeCallback();
                    if (Build.VERSION.SDK_INT >= 23) {
                        et.setCustomSelectionActionModeCallback(new DirectionActionModeCallback2(et, prev));
                    } else {
                        et.setCustomSelectionActionModeCallback(createLegacyDirectionCallback(et, prev));
                    }
                }
            });
        } catch (Throwable ignored) {}
    }

    private static ActionMode.Callback createLegacyDirectionCallback(EditText et, ActionMode.Callback prev) {
        return new ActionMode.Callback() {
            @Override
            public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                return handleCreateDirectionMenu(prev, mode, menu);
            }

            @Override
            public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                return handlePrepareDirectionMenu(prev, mode, menu);
            }

            @Override
            public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                return handleDirectionMenuClick(et, prev, mode, item);
            }

            @Override
            public void onDestroyActionMode(ActionMode mode) {
                if (prev != null) prev.onDestroyActionMode(mode);
            }
        };
    }

    @android.annotation.TargetApi(23)
    private static final class DirectionActionModeCallback2 extends ActionMode.Callback2 {
        private final WeakReference<EditText> editRef;
        private final ActionMode.Callback prev;

        DirectionActionModeCallback2(EditText et, ActionMode.Callback prev) {
            this.editRef = new WeakReference<>(et);
            this.prev = prev;
        }

        @Override
        public boolean onCreateActionMode(ActionMode mode, Menu menu) {
            return handleCreateDirectionMenu(prev, mode, menu);
        }

        @Override
        public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
            return handlePrepareDirectionMenu(prev, mode, menu);
        }

        @Override
        public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
            EditText et = editRef.get();
            return et != null && handleDirectionMenuClick(et, prev, mode, item);
        }

        @Override
        public void onDestroyActionMode(ActionMode mode) {
            if (prev != null) prev.onDestroyActionMode(mode);
        }

        @Override
        public void onGetContentRect(ActionMode mode, View view, Rect outRect) {
            if (prev instanceof ActionMode.Callback2) {
                ((ActionMode.Callback2) prev).onGetContentRect(mode, view, outRect);
            } else {
                super.onGetContentRect(mode, view, outRect);
            }
        }
    }

    private static boolean handleCreateDirectionMenu(ActionMode.Callback prev, ActionMode mode, Menu menu) {
        boolean ok = prev == null || prev.onCreateActionMode(mode, menu);
        syncDirectionMenuItems(menu);
        return ok;
    }

    private static boolean handlePrepareDirectionMenu(ActionMode.Callback prev, ActionMode mode, Menu menu) {
        boolean handled = prev != null && prev.onPrepareActionMode(mode, menu);
        syncDirectionMenuItems(menu);
        return handled;
    }

    private static void syncDirectionMenuItems(Menu menu) {
        ChatUxConfig.State cfg = ChatUxConfig.load();
        boolean want = cfg.enabled && cfg.composerTextDirectionMenu;
        if (want) {
            if (menu.findItem(ID_TEXT_DIR_RTL) == null) {
                menu.add(Menu.NONE, ID_TEXT_DIR_RTL, Menu.NONE, Translator.get(Keys.ChatUxTextDirRtl));
                menu.add(Menu.NONE, ID_TEXT_DIR_LTR, Menu.NONE, Translator.get(Keys.ChatUxTextDirLtr));
                menu.add(Menu.NONE, ID_TEXT_DIR_CTL, Menu.NONE, Translator.get(Keys.ChatUxTextDirControl));
            }
        } else {
            menu.removeItem(ID_TEXT_DIR_RTL);
            menu.removeItem(ID_TEXT_DIR_LTR);
            menu.removeItem(ID_TEXT_DIR_CTL);
        }
    }

    private static boolean handleDirectionMenuClick(
            EditText et, ActionMode.Callback prev, ActionMode mode, MenuItem item) {
        int id = item.getItemId();
        String mark = null;
        if (id == ID_TEXT_DIR_RTL) mark = ChatUxConfig.MARK_RLM;
        else if (id == ID_TEXT_DIR_LTR) mark = ChatUxConfig.MARK_LRM;
        else if (id == ID_TEXT_DIR_CTL) mark = ChatUxConfig.MARK_ZWNJ;
        if (mark != null) {
            ChatUxConfig.State cfg = ChatUxConfig.load();
            if (!cfg.enabled || !cfg.composerTextDirectionMenu) {
                mode.finish();
                return true;
            }
            Editable ed = et.getText();
            int cursor = Math.max(0, et.getSelectionStart());
            if (ed != null) {
                // Insert directly into Editable to preserve rich bold/italic/spoiler/custom-emoji spans!
                int insertAt = ChatUxConfig.computeDirectionMarkerInsertOffset(ed, cursor, mark);
                ed.insert(insertAt, mark);
                int nextCursor = Math.min(ed.length(), cursor + mark.length());
                et.setSelection(nextCursor);
            } else {
                String updated = ChatUxConfig.insertDirectionMarker("", cursor, mark);
                et.setText(updated);
                et.setSelection(Math.min(updated.length(), mark.length()));
            }
            mode.finish();
            return true;
        }
        return prev != null && prev.onActionItemClicked(mode, item);
    }

    /**
     * Wires {@link ChatUxConfig.State#guardPhotoCropAndCaptions}:
     * guards against silently sending uncropped originals after a failed crop in PhotoViewer,
     * and caches per-photo captions when switching/reordering selected photos.
     */
    private static void hookPhotoCropAndCaptionGuard() {
        Class<?> pvCls = ClassLoad.getClass(ClassNames.PHOTO_VIEWER, Utils.classLoader, false);
        if (pvCls != null) {
            for (Method m : pvCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())) continue;
                Class<?>[] pt = m.getParameterTypes();
                // PhotoViewer#createCroppedBitmap(Bitmap, MediaController$CropState, int[], boolean) -> Bitmap
                if (m.getReturnType() == Bitmap.class && pt.length == 4
                        && pt[0] == Bitmap.class && pt[2] == int[].class && pt[3] == boolean.class) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            ChatUxConfig.State cfg = ChatUxConfig.load();
                            if (!cfg.enabled || !cfg.guardPhotoCropAndCaptions) return;
                            if (param.args == null || param.args.length < 2 || param.args[1] == null) return;
                            if (param.getResult() == null || param.getThrowable() != null) {
                                lastCropFailureAtMs = System.currentTimeMillis();
                                MainHandlerHolder.INSTANCE.post(() -> {
                                    Context ctx = Utils.getCurrentActivity();
                                    if (ctx != null) {
                                        Toast.makeText(ctx,
                                                Translator.get(Keys.ChatUxCropCaptionGuard),
                                                Toast.LENGTH_SHORT).show();
                                    }
                                });
                            } else {
                                lastCropFailureAtMs = 0L;
                            }
                        }
                    });
                } else if ("updateCaptionTextForCurrentPhoto".equals(m.getName()) && pt.length == 1) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            ChatUxConfig.State cfg = ChatUxConfig.load();
                            if (!cfg.enabled || !cfg.guardPhotoCropAndCaptions) return;
                            if (param.args == null || param.args.length < 1 || param.args[0] == null) return;
                            Object entry = param.args[0];
                            int id = readPhotoEntryKey(entry);
                            if (id == 0) return;
                            Object cap = readPhotoEntryCaption(entry);
                            if (cap instanceof CharSequence && ((CharSequence) cap).length() > 0) {
                                SAVED_PHOTO_CAPTIONS.put(id, (CharSequence) cap);
                            } else {
                                CharSequence saved = SAVED_PHOTO_CAPTIONS.get(id);
                                if (saved != null && saved.length() > 0) {
                                    writePhotoEntryCaption(entry, saved);
                                }
                            }
                        }
                    });
                }
            }
        }

        // Prevent SendMessagesHelper#sendMessage(SendMessageParams) from sending uncropped photo right after crop failure
        Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (smhCls != null && paramsCls != null) {
            String sendName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageParams");
            Method sendM = ReflectHelper.findMethodExactIfExists(smhCls, sendName, paramsCls);
            if (sendM == null && !"sendMessage".equals(sendName)) {
                sendM = ReflectHelper.findMethodExactIfExists(smhCls, "sendMessage", paramsCls);
            }
            if (sendM != null) {
                HMethod.hookMethod(sendM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (!cfg.enabled || !cfg.guardPhotoCropAndCaptions) return;
                        if (!isRecentCropFailureActive(lastCropFailureAtMs, System.currentTimeMillis())) return;
                        if (param.args == null || param.args.length < 1 || param.args[0] == null) return;
                        Object photo = MappedReflect.getObject(param.args[0], "SendMessageParams", "photo");
                        String path = MappedReflect.getString(param.args[0], "SendMessageParams", "path");
                        if (photo != null || (path != null && !path.isEmpty())) {
                            lastCropFailureAtMs = 0L;
                            param.setResult(null);
                        }
                    }
                });
            }
        }
    }

    static boolean isRecentCropFailureActive(long failedAtMs, long nowMs) {
        return failedAtMs > 0L && nowMs >= failedAtMs && (nowMs - failedAtMs) <= CROP_FAILURE_GUARD_TTL_MS;
    }

    private static int readPhotoEntryKey(Object entry) {
        try {
            Field f = ReflectHelper.findFieldIfExists(entry.getClass(), "imageId");
            if (f != null && f.getType() == int.class) {
                f.setAccessible(true);
                int id = f.getInt(entry);
                if (id != 0) return id;
            }
            Field pf = ReflectHelper.findFieldIfExists(entry.getClass(), "path");
            if (pf != null && pf.getType() == String.class) {
                pf.setAccessible(true);
                Object p = pf.get(entry);
                if (p instanceof String && !((String) p).isEmpty()) return p.hashCode();
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private static Object readPhotoEntryCaption(Object entry) {
        try {
            Field f = ReflectHelper.findFieldIfExists(entry.getClass(), "caption");
            if (f != null) {
                f.setAccessible(true);
                return f.get(entry);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void writePhotoEntryCaption(Object entry, CharSequence caption) {
        try {
            Field f = ReflectHelper.findFieldIfExists(entry.getClass(), "caption");
            if (f != null && f.getType().isAssignableFrom(CharSequence.class)) {
                f.setAccessible(true);
                f.set(entry, caption);
            }
        } catch (Throwable ignored) {}
    }

    private static void hookSpecialContactsTracker() {
        // Observe user updates on MessagesController#putUser(TLRPC$User, boolean) for tracked users
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
        if (mcCls != null && userCls != null) {
            String putUserName = Obfuscate.getMethodName("MessagesController", "putUser");
            Method putUserM = ReflectHelper.findMethodExactIfExists(mcCls, putUserName, userCls, boolean.class);
            if (putUserM == null && !"putUser".equals(putUserName)) {
                putUserM = ReflectHelper.findMethodExactIfExists(mcCls, "putUser", userCls, boolean.class);
            }
            if (putUserM != null) {
                HMethod.hookMethod(putUserM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
                        if (SpecialContactsStore.getTrackedCount() == 0) return;
                        Object user = param.args[0];
                        long uid = MappedReflect.getLong(user, "TLRPC$User", "id", 0L);
                        if (uid <= 0L || !SpecialContactsStore.isTracked(uid)) return;
                        String first = MappedReflect.getString(user, "TLRPC$User", "first_name");
                        if (first == null) first = "";
                        String last = MappedReflect.getString(user, "TLRPC$User", "last_name");
                        if (last == null) last = "";
                        String name = (first + (last.isEmpty() ? "" : (" " + last))).trim();
                        String username = MappedReflect.getString(user, "TLRPC$User", "username");
                        if (username == null) username = "";
                        Object statusObj = MappedReflect.getObject(user, "TLRPC$User", "status");
                        String statusLabel = statusObj != null ? statusObj.getClass().getSimpleName() : "";
                        SpecialContactsStore.recordSnapshotIfChanged(
                                uid, name, username, statusLabel, System.currentTimeMillis());
                    }
                });
            }
        }
    }
}
