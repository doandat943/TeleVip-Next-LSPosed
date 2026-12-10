package com.magiii.televipnext.features.chats;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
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
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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

    private static final int TAG_HIDE_KB_ATTACHED = 0x54564B42;
    private static volatile boolean initialized = false;
    private static final Set<Class<?>> HOOKED_CLICK_CLASSES =
            Collections.synchronizedSet(new HashSet<>());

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
                    int delta = 0;
                    boolean modified = false;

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

                        int oldLen = tok.end - tok.start;
                        delta += (displayName.length() - oldLen);

                        MappedReflect.setInt(mentionEntity, "TLRPC$MessageEntity", "offset", newOffset);
                        MappedReflect.setInt(mentionEntity, "TLRPC$MessageEntity", "length", displayName.length());
                        MappedReflect.setObject(mentionEntity, "TLRPC$TL_inputMessageEntityMentionName", "user_id", inputUser);
                        ents.add(mentionEntity);
                        modified = true;
                    }

                    if (modified) {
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

    private static Object buildInputUser(MessagesController mc, Object user) {
        try {
            Object rawMc = mc.getMessagesController();
            if (rawMc == null) return null;
            for (Method m : rawMc.getClass().getDeclaredMethods()) {
                if ("getInputUser".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isInstance(user)) {
                    m.setAccessible(true);
                    return m.invoke(rawMc, user);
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

                    // 1. Hide Keyboard on Scroll
                    if (cfg.hideKeyboardOnScroll) {
                        attachHideKeyboardOnScroll(param.thisObject);
                    }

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
                                    hookOverflowClick(listener.getClass(), param.thisObject);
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

            lv.setOnTouchListener((v, ev) -> {
                ChatUxConfig.State cfg = ChatUxConfig.load();
                if (cfg.enabled && cfg.hideKeyboardOnScroll && ev.getAction() == android.view.MotionEvent.ACTION_MOVE) {
                    try {
                        InputMethodManager imm = (InputMethodManager) v.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                        if (imm != null && imm.isAcceptingText()) {
                            imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                        }
                    } catch (Throwable ignored) {}
                }
                return false;
            });
        } catch (Throwable ignored) {}
    }

    private static void hookOverflowClick(Class<?> listenerCls, Object chatFragHint) {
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
                if (chatFrag == null) chatFrag = chatFragHint;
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
}
