package com.magiii.televipnext.features.chats;

import android.content.Context;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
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
import com.magiii.televipnext.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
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
    public static final int ID_PROFILE_TRACK_USER = -105;

    private static final int ID_TEXT_DIR_RTL = 0x5456_7001;
    private static final int ID_TEXT_DIR_LTR = 0x5456_7002;
    private static final int ID_TEXT_DIR_CTL = 0x5456_7003;

    private static final int TAG_HIDE_KB_ATTACHED = 0x54564B42;
    private static final int TAG_TEXT_DIR_ATTACHED = 0x54564452;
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
            hookReactionGuards();
            hookTranslateBarAndDeclutter();
            hookStickerTimeScaleAndCache();
            hookDefaultHideSenderForward();
            hookComposerTextDirectionMenu();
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

        // 2. Disable accidental double-tap reactions on chat message cells
        Class<?> delegateCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL_DELEGATE, Utils.classLoader, false);
        if (delegateCls != null) {
            for (Method m : delegateCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())) continue;
                String mn = m.getName();
                if ("didPressReaction".equals(mn) || "needOpenDoubleTapReaction".equals(mn)
                        || "onDoubleTap".equals(mn) || "didDoubleTapCell".equals(mn)) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            ChatUxConfig.State cfg = ChatUxConfig.load();
                            if (cfg.enabled && cfg.disableDoubleTapReaction) {
                                if (m.getReturnType() == boolean.class) {
                                    param.setResult(Boolean.FALSE);
                                } else {
                                    param.setResult(null);
                                }
                            }
                        }
                    });
                }
            }
        }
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

            // 2. Scale sticker display dimensions in chat (leaving animated emoji/dice untouched)
            Method onMeasureM = ReflectHelper.findMethodExactIfExists(cellCls, "onMeasure", int.class, int.class);
            if (onMeasureM != null) {
                HMethod.hookMethod(onMeasureM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        ChatUxConfig.State cfg = ChatUxConfig.load();
                        if (!cfg.enabled || cfg.stickerScalePercent == 100 || !(param.thisObject instanceof View)) return;
                        if (!isPureStickerCell(param.thisObject)) return;
                        float scale = ChatUxConfig.normalizeStickerScale(cfg.stickerScalePercent) / 100f;
                        try {
                            Object img = MappedReflect.getObject(param.thisObject, "ChatMessageCell", "photoImage");
                            if (img != null) {
                                Method getW = ReflectHelper.findMethodExactIfExists(img.getClass(), "getImageWidth");
                                Method getH = ReflectHelper.findMethodExactIfExists(img.getClass(), "getImageHeight");
                                Method setCoords = ReflectHelper.findMethodExactIfExists(
                                        img.getClass(), "setImageCoords", float.class, float.class, float.class, float.class);
                                Method getX = ReflectHelper.findMethodExactIfExists(img.getClass(), "getImageX");
                                Method getY = ReflectHelper.findMethodExactIfExists(img.getClass(), "getImageY");
                                if (getW != null && getH != null && setCoords != null && getX != null && getY != null) {
                                    float w = (float) getW.invoke(img);
                                    float h = (float) getH.invoke(img);
                                    float x = (float) getX.invoke(img);
                                    float y = (float) getY.invoke(img);
                                    if (w > 40f && h > 40f) {
                                        setCoords.invoke(img, x, y, w * scale, h * scale);
                                    }
                                }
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
                        if (path != null && (path.endsWith(".tgs") || path.endsWith(".webp") || path.contains("/stickers/"))) {
                            // Allow explicit user clears from TeleVip; block background cache sweep threads
                            String tName = Thread.currentThread().getName();
                            if (tName != null && (tName.contains("cache") || tName.contains("Cache") || tName.contains("clean"))) {
                                param.setResult(Boolean.FALSE);
                            }
                        }
                    }
                });
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isStickerOrAnimatedEmojiCell(Object cell) {
        try {
            Method getMsg = ReflectHelper.findMethodExactIfExists(cell.getClass(), "getMessageObject");
            if (getMsg == null) return false;
            Object msgObj = getMsg.invoke(cell);
            if (msgObj == null) return false;
            Method isSticker = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), "isSticker");
            if (isSticker != null && Boolean.TRUE.equals(isSticker.invoke(msgObj))) return true;
            Method isAnimSticker = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), "isAnimatedSticker");
            if (isAnimSticker != null && Boolean.TRUE.equals(isAnimSticker.invoke(msgObj))) return true;
            Method isAnimEmoji = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), "isAnimatedEmoji");
            return isAnimEmoji != null && Boolean.TRUE.equals(isAnimEmoji.invoke(msgObj));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isPureStickerCell(Object cell) {
        try {
            Method getMsg = ReflectHelper.findMethodExactIfExists(cell.getClass(), "getMessageObject");
            if (getMsg == null) return false;
            Object msgObj = getMsg.invoke(cell);
            if (msgObj == null) return false;
            Method isAnimEmoji = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), "isAnimatedEmoji");
            if (isAnimEmoji != null && Boolean.TRUE.equals(isAnimEmoji.invoke(msgObj))) return false;
            Method isDice = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), "isDice");
            if (isDice != null && Boolean.TRUE.equals(isDice.invoke(msgObj))) return false;
            Method isSticker = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), "isSticker");
            if (isSticker != null && Boolean.TRUE.equals(isSticker.invoke(msgObj))) return true;
            Method isAnimSticker = ReflectHelper.findMethodExactIfExists(msgObj.getClass(), "isAnimatedSticker");
            return isAnimSticker != null && Boolean.TRUE.equals(isAnimSticker.invoke(msgObj));
        } catch (Throwable ignored) {
            return false;
        }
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
                    boolean.class, int.class, android.graphics.Rect.class);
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
                    et.setCustomSelectionActionModeCallback(new ActionMode.Callback() {
                        @Override
                        public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                            boolean ok = prev == null || prev.onCreateActionMode(mode, menu);
                            if (menu.findItem(ID_TEXT_DIR_RTL) == null) {
                                menu.add(Menu.NONE, ID_TEXT_DIR_RTL, Menu.NONE, Translator.get(Keys.ChatUxTextDirRtl));
                                menu.add(Menu.NONE, ID_TEXT_DIR_LTR, Menu.NONE, Translator.get(Keys.ChatUxTextDirLtr));
                                menu.add(Menu.NONE, ID_TEXT_DIR_CTL, Menu.NONE, Translator.get(Keys.ChatUxTextDirControl));
                            }
                            return ok;
                        }

                        @Override
                        public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                            return prev != null && prev.onPrepareActionMode(mode, menu);
                        }

                        @Override
                        public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                            int id = item.getItemId();
                            String mark = null;
                            if (id == ID_TEXT_DIR_RTL) mark = ChatUxConfig.MARK_RLM;
                            else if (id == ID_TEXT_DIR_LTR) mark = ChatUxConfig.MARK_LRM;
                            else if (id == ID_TEXT_DIR_CTL) mark = ChatUxConfig.MARK_ZWNJ;
                            if (mark != null) {
                                Editable ed = et.getText();
                                int cursor = Math.max(0, et.getSelectionStart());
                                String updated = ChatUxConfig.insertDirectionMarker(
                                        ed != null ? ed.toString() : "", cursor, mark);
                                et.setText(updated);
                                et.setSelection(Math.min(updated.length(), cursor + 1));
                                mode.finish();
                                return true;
                            }
                            return prev != null && prev.onActionItemClicked(mode, item);
                        }

                        @Override
                        public void onDestroyActionMode(ActionMode mode) {
                            if (prev != null) prev.onDestroyActionMode(mode);
                        }
                    });
                }
            });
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
