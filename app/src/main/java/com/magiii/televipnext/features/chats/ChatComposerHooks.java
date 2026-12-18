package com.magiii.televipnext.features.chats;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.text.Editable;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ghost.GhostActions;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;
import com.magiii.televipnext.xposed.pipelines.SendMessagePipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Runtime hooks for Composer &amp; Sending UX enhancements:
 * <ul>
 *     <li>Mention by User ID ({@code @123456789} / {@code tg://user?id=...})</li>
 *     <li>Plain-Text Paste ({@code android.R.id.pasteAsPlainText})</li>
 *     <li>Composer RTL/LTR Text Direction menu</li>
 *     <li>Default Hide Sender on Forward &amp; Photo Crop/Caption Guard</li>
 *     <li>Hide Keyboard on Scroll</li>
 * </ul>
 */
public final class ChatComposerHooks {

    private static final int ID_TEXT_DIR_RTL = 0x5456_7001;
    private static final int ID_TEXT_DIR_LTR = 0x5456_7002;
    private static final int ID_TEXT_DIR_CTL = 0x5456_7003;

    private static final int TAG_HIDE_KB_ATTACHED = 0x54564B42;
    private static final int TAG_TEXT_DIR_ATTACHED = 0x54564452;
    private static final long CROP_FAILURE_GUARD_TTL_MS = 15_000L;
    private static final int MAX_PRESERVE_SENDER_FORWARDS = 64;
    private static final long PRESERVE_SENDER_TTL_MS = 10_000L;

    private static volatile boolean initialized = false;
    private static volatile long lastCropFailureAtMs = 0L;
    private static volatile String lastFailedCropPath = null;
    private static volatile String activePhotoEntryPath = null;
    private static volatile int lastCaptionPhotoKey = 0;
    private static volatile boolean lastCaptionWasNonEmpty = false;
    private static final Set<Class<?>> HOOKED_SCROLL_VIEW_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Integer, CharSequence> SAVED_PHOTO_CAPTIONS =
            Collections.synchronizedMap(new LinkedHashMap<Integer, CharSequence>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Integer, CharSequence> eldest) {
                    return size() > 64;
                }
            });
    private static final Map<String, Long> PRESERVE_SENDER_FORWARDS =
            Collections.synchronizedMap(new LinkedHashMap<String, Long>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > MAX_PRESERVE_SENDER_FORWARDS;
                }
            });

    private ChatComposerHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookMentionById();
            hookNormalPaste();
            hookHideKeyboardOnScroll();
            hookDefaultHideSenderForward();
            hookComposerTextDirectionMenu();
            hookPhotoCropAndCaptionGuard();
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    private static void hookMentionById() {
        SendMessagePipeline.register("chat_ux_mention_by_id", SendMessagePipeline.PRIORITY_MENTION_BY_ID, ctx -> {
            ChatComposerConfig.State cfg = ChatComposerConfig.load();
            if (!cfg.enabled || !cfg.mentionById) return;
            try {
                Object paramsObj = ctx.sendParams;
                String msg = MappedReflect.getString(paramsObj, "SendMessageParams", "message");
                if (msg == null || msg.isEmpty()) return;
                List<ChatComposerConfig.MentionToken> tokens = ChatComposerConfig.findMentionByIdTokens(msg);
                if (tokens.isEmpty()) return;

                MessagesController mc = MessagesController.getInstance(ctx.account);
                if (mc == null) return;

                Object rawEnts = MappedReflect.getObject(paramsObj, "SendMessageParams", "entities");
                @SuppressWarnings("unchecked")
                ArrayList<Object> ents = rawEnts instanceof ArrayList
                        ? (ArrayList<Object>) rawEnts : new ArrayList<>();

                StringBuilder sb = new StringBuilder(msg.length());
                int cursor = 0;
                List<int[]> replacements = new ArrayList<>();
                List<Object> newMentionEntities = new ArrayList<>();

                for (ChatComposerConfig.MentionToken tok : tokens) {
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
                    ChatComposerConfig.State cfg = ChatComposerConfig.load();
                    if (!cfg.enabled || !cfg.useNormalPaste) return;
                    // Route standard Paste through Android's built-in Paste as Plain Text
                    param.args[0] = android.R.id.pasteAsPlainText;
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookHideKeyboardOnScroll() {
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
                try {
                    attachHideKeyboardOnScroll(param.thisObject);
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
                        ChatComposerConfig.State cfg = ChatComposerConfig.load();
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

    public static void toggleFakeTypingForChat(int account, long dialogId) {
        if (dialogId == 0L) return;
        boolean nowActive = GhostActions.toggleFakeTyping(account, dialogId);
        MainThread.post(() -> {
            Context ctx = Utils.getCurrentActivity();
            if (ctx != null) {
                Toast.makeText(ctx,
                        Translator.get(nowActive ? Keys.ChatComposerFakeTypingOn : Keys.ChatComposerFakeTypingOff),
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    public static void triggerMyMessagesSearch(Object chatFrag, int account) {
        if (chatFrag == null) return;
        long selfId = UserConfig.getInstance(account).getClientUserId();
        if (selfId <= 0L) return;
        ChatSenderSearchHelper.triggerSearchBySender(chatFrag, account, selfId);
    }

    /** Exempts the next outgoing native auto-forward to {@code targetDialogId} from default sender-stripping. */
    public static void markPreserveSenderForward(int account, long targetDialogId) {
        if (targetDialogId == 0L) return;
        PRESERVE_SENDER_FORWARDS.put(account + ":" + targetDialogId, System.currentTimeMillis());
    }

    private static boolean consumePreserveSenderForward(int account, long targetDialogId) {
        if (targetDialogId == 0L || PRESERVE_SENDER_FORWARDS.isEmpty()) return false;
        long now = System.currentTimeMillis();
        synchronized (PRESERVE_SENDER_FORWARDS) {
            Iterator<Map.Entry<String, Long>> it = PRESERVE_SENDER_FORWARDS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, Long> e = it.next();
                if (e.getValue() == null || (now - e.getValue()) > PRESERVE_SENDER_TTL_MS) {
                    it.remove();
                }
            }
            return PRESERVE_SENDER_FORWARDS.remove(account + ":" + targetDialogId) != null;
        }
    }

    private static long resolveInputPeerDialogId(int account, Object toPeer) {
        if (toPeer == null) return 0L;
        long uid = MappedReflect.getLong(toPeer, "TLRPC$InputPeer", "user_id", 0L);
        if (uid > 0L) return uid;
        long cid = MappedReflect.getLong(toPeer, "TLRPC$InputPeer", "channel_id", 0L);
        if (cid > 0L) return -cid;
        long gid = MappedReflect.getLong(toPeer, "TLRPC$InputPeer", "chat_id", 0L);
        if (gid > 0L) return -gid;
        if (!ClientManager.isTgnetObfuscated() && toPeer.getClass().getSimpleName().contains("Self")) {
            return UserConfig.getInstance(account).getClientUserId();
        }
        return 0L;
    }

    private static void hookDefaultHideSenderForward() {
        OutgoingRpcPipeline.register("chat_ux_hide_fwd_sender", OutgoingRpcPipeline.PRIORITY_CHAT_UX, ctx -> {
            ChatComposerConfig.State cfg = ChatComposerConfig.load();
            if (!cfg.enabled || !cfg.defaultHideSenderForward) return;
            Object req = ctx.request;
            if (!ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_FORWARD_MESSAGES, "TL_messages_forwardMessages")) {
                return;
            }
            try {
                // Keep sender name when forwarding to Saved Messages or when Auto-Forward explicitly preserves sender
                Object toPeer = MappedReflect.getObject(req, "TLRPC$TL_messages_forwardMessages", "to_peer");
                if (toPeer != null && ((!ClientManager.isTgnetObfuscated() && toPeer.getClass().getSimpleName().contains("Self"))
                        || isSelfInputPeer(ctx.account, toPeer))) {
                    return;
                }
                long targetDid = resolveInputPeerDialogId(ctx.account, toPeer);
                if (targetDid != 0L && consumePreserveSenderForward(ctx.account, targetDid)) {
                    return;
                }
                MappedReflect.setBoolean(req, "TLRPC$TL_messages_forwardMessages", "drop_author", true);
            } catch (Throwable ignored) {}
        });
    }

    private static boolean isSelfInputPeer(int account, Object toPeer) {
        try {
            long selfId = com.magiii.televipnext.telegram.virtuals.messenger.UserConfig.getInstance(account).getClientUserId();
            if (selfId <= 0L) return false;
            return MappedReflect.getLong(toPeer, "TLRPC$InputPeer", "user_id", 0L) == selfId;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void hookComposerTextDirectionMenu() {
        try {
            Method setFocus = ReflectHelper.findMethodExactIfExists(TextView.class, "onFocusChanged",
                    boolean.class, int.class, Rect.class);
            if (setFocus == null) return;
            HMethod.hookMethod(setFocus, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    ChatComposerConfig.State cfg = ChatComposerConfig.load();
                    if (!cfg.enabled || !cfg.composerTextDirectionMenu) return;
                    if (!(param.thisObject instanceof EditText)) return;
                    if (param.args == null || param.args.length == 0 || !Boolean.TRUE.equals(param.args[0])) return;
                    EditText et = (EditText) param.thisObject;
                    if (Boolean.TRUE.equals(et.getTag(TAG_TEXT_DIR_ATTACHED))) return;
                    et.setTag(TAG_TEXT_DIR_ATTACHED, Boolean.TRUE);
                    final ActionMode.Callback prev = et.getCustomSelectionActionModeCallback();
                    et.setCustomSelectionActionModeCallback(new DirectionActionModeCallback2(et, prev));
                }
            });
        } catch (Throwable ignored) {}
    }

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
        ChatComposerConfig.State cfg = ChatComposerConfig.load();
        boolean want = cfg.enabled && cfg.composerTextDirectionMenu;
        if (want) {
            if (menu.findItem(ID_TEXT_DIR_RTL) == null) {
                menu.add(Menu.NONE, ID_TEXT_DIR_RTL, Menu.NONE, Translator.get(Keys.ChatComposerTextDirRtl));
                menu.add(Menu.NONE, ID_TEXT_DIR_LTR, Menu.NONE, Translator.get(Keys.ChatComposerTextDirLtr));
                menu.add(Menu.NONE, ID_TEXT_DIR_CTL, Menu.NONE, Translator.get(Keys.ChatComposerTextDirControl));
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
        if (id == ID_TEXT_DIR_RTL) mark = ChatComposerConfig.MARK_RLM;
        else if (id == ID_TEXT_DIR_LTR) mark = ChatComposerConfig.MARK_LRM;
        else if (id == ID_TEXT_DIR_CTL) mark = ChatComposerConfig.MARK_ZWNJ;
        if (mark != null) {
            ChatComposerConfig.State cfg = ChatComposerConfig.load();
            if (!cfg.enabled || !cfg.composerTextDirectionMenu) {
                mode.finish();
                return true;
            }
            Editable ed = et.getText();
            int cursor = Math.max(0, et.getSelectionStart());
            if (ed != null) {
                // Insert directly into Editable to preserve rich bold/italic/spoiler/custom-emoji spans!
                int insertAt = ChatComposerConfig.computeDirectionMarkerInsertOffset(ed, cursor, mark);
                ed.insert(insertAt, mark);
                int nextCursor = Math.min(ed.length(), cursor + mark.length());
                et.setSelection(nextCursor);
            } else {
                String updated = ChatComposerConfig.insertDirectionMarker("", cursor, mark);
                et.setText(updated);
                et.setSelection(Math.min(updated.length(), mark.length()));
            }
            mode.finish();
            return true;
        }
        return prev != null && prev.onActionItemClicked(mode, item);
    }

    /**
     * Wires {@link ChatComposerConfig.State#guardPhotoCropAndCaptions}:
     * guards against silently sending uncropped originals after a failed crop in PhotoViewer,
     * and caches per-photo captions when switching/reordering selected photos.
     */
    private static void hookPhotoCropAndCaptionGuard() {
        Class<?> pvCls = ClassLoad.getClass(ClassNames.PHOTO_VIEWER, Utils.classLoader, false);
        if (pvCls != null) {
            for (Method m : ReflectHelper.getDeclaredMethodsSafe(pvCls)) {
                if (Modifier.isStatic(m.getModifiers())) continue;
                Class<?>[] pt = m.getParameterTypes();
                // PhotoViewer#createCroppedBitmap(Bitmap, MediaController$CropState, int[], boolean) -> Bitmap
                if (m.getReturnType() == Bitmap.class && pt.length == 4
                        && pt[0] == Bitmap.class && pt[2] == int[].class && pt[3] == boolean.class) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            ChatComposerConfig.State cfg = ChatComposerConfig.load();
                            if (!cfg.enabled || !cfg.guardPhotoCropAndCaptions) return;
                            if (param.args == null || param.args.length < 2 || param.args[1] == null) return;
                            if (param.getResult() == null || param.getThrowable() != null) {
                                lastCropFailureAtMs = System.currentTimeMillis();
                                lastFailedCropPath = activePhotoEntryPath;
                                MainThread.post(() -> {
                                    Context ctx = Utils.getCurrentActivity();
                                    if (ctx != null) {
                                        Toast.makeText(ctx,
                                                Translator.get(Keys.ChatComposerCropFailedToast),
                                                Toast.LENGTH_SHORT).show();
                                    }
                                });
                            } else {
                                lastCropFailureAtMs = 0L;
                                lastFailedCropPath = null;
                            }
                        }
                    });
                } else if ("updateCaptionTextForCurrentPhoto".equals(m.getName()) && pt.length == 1) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            ChatComposerConfig.State cfg = ChatComposerConfig.load();
                            if (!cfg.enabled || !cfg.guardPhotoCropAndCaptions) return;
                            if (param.args == null || param.args.length < 1 || param.args[0] == null) return;
                            Object entry = param.args[0];
                            activePhotoEntryPath = readPhotoEntryPath(entry);
                            int id = readPhotoEntryKey(entry);
                            if (id == 0) return;
                            Object cap = readPhotoEntryCaption(entry);
                            if (cap instanceof CharSequence && ((CharSequence) cap).length() > 0) {
                                SAVED_PHOTO_CAPTIONS.put(id, (CharSequence) cap);
                                lastCaptionPhotoKey = id;
                                lastCaptionWasNonEmpty = true;
                            } else {
                                // Only restore on entry switch; clearing caption on the active photo removes the backup
                                if (id == lastCaptionPhotoKey && lastCaptionWasNonEmpty) {
                                    SAVED_PHOTO_CAPTIONS.remove(id);
                                    lastCaptionWasNonEmpty = false;
                                } else {
                                    CharSequence saved = SAVED_PHOTO_CAPTIONS.get(id);
                                    if (saved != null && saved.length() > 0) {
                                        writePhotoEntryCaption(entry, saved);
                                        lastCaptionWasNonEmpty = true;
                                    } else {
                                        lastCaptionWasNonEmpty = false;
                                    }
                                    lastCaptionPhotoKey = id;
                                }
                            }
                        }
                    });
                }
            }
        }

        // Prevent SendMessagesHelper#sendMessage(SendMessageParams) from sending uncropped photo right after crop failure
        SendMessagePipeline.register("chat_ux_crop_guard", SendMessagePipeline.PRIORITY_PHOTO_CROP_GUARD, ctx -> {
            ChatComposerConfig.State cfg = ChatComposerConfig.load();
            if (!cfg.enabled || !cfg.guardPhotoCropAndCaptions) return;
            String path = MappedReflect.getString(ctx.sendParams, "SendMessageParams", "path");
            if (path != null && !path.isEmpty()) {
                SAVED_PHOTO_CAPTIONS.remove(path.hashCode());
            }
            if (!isRecentCropFailureActive(lastCropFailureAtMs, System.currentTimeMillis())) return;
            Object photo = MappedReflect.getObject(ctx.sendParams, "SendMessageParams", "photo");
            if (shouldBlockCropFailedSend(lastFailedCropPath, photo, path)) {
                lastCropFailureAtMs = 0L;
                lastFailedCropPath = null;
                ctx.cancel();
            }
        });
    }

    static boolean shouldBlockCropFailedSend(String failedPath, Object photo, String sendPath) {
        if (failedPath != null && !failedPath.isEmpty()) {
            return sendPath != null && failedPath.equals(sendPath);
        }
        return photo != null || isImageFilePath(sendPath);
    }

    private static boolean isImageFilePath(String path) {
        if (path == null || path.isEmpty()) return false;
        String lower = path.toLowerCase(Locale.US);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".png") || lower.endsWith(".webp")
                || lower.endsWith(".heic") || lower.endsWith(".heif");
    }

    static boolean isRecentCropFailureActive(long failedAtMs, long nowMs) {
        return failedAtMs > 0L && nowMs >= failedAtMs && (nowMs - failedAtMs) <= CROP_FAILURE_GUARD_TTL_MS;
    }

    private static String readPhotoEntryPath(Object entry) {
        try {
            Field pf = ReflectHelper.findFieldIfExists(entry.getClass(), "path");
            if (pf != null && pf.getType() == String.class) {
                pf.setAccessible(true);
                Object p = pf.get(entry);
                if (p instanceof String && !((String) p).isEmpty()) return (String) p;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static int readPhotoEntryKey(Object entry) {
        try {
            Field f = ReflectHelper.findFieldIfExists(entry.getClass(), "imageId");
            if (f != null && f.getType() == int.class) {
                f.setAccessible(true);
                int id = f.getInt(entry);
                if (id != 0) return id;
            }
            String p = readPhotoEntryPath(entry);
            if (p != null) return p.hashCode();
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
            if (f != null) {
                Class<?> t = f.getType();
                if (t.isAssignableFrom(CharSequence.class)) {
                    f.setAccessible(true);
                    f.set(entry, caption);
                } else if (t == String.class) {
                    f.setAccessible(true);
                    f.set(entry, caption != null ? caption.toString() : null);
                }
            }
        } catch (Throwable ignored) {}
    }
}
