package com.magiii.televipnext.features.chats;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.ActionMode;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.features.ghost.GhostActions;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitHooks;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingHooks;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.ActiveChatTracker;
import com.magiii.televipnext.xposed.pipelines.SendMessagePipeline;
import com.magiii.televipnext.xposed.pipelines.UpdateArrayPipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.androidx.LongSparseArray;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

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
    private static final int TAG_CHAR_COUNTER_ATTACHED = 0x54564343;
    private static final int TAG_MENTION_SEP_WATCHER = 0x54564D53;
    private static final int MAX_AUTO_MERGE_BYPASS = 64;
    private static final int EDIT_TEXT_EMOJI_STYLE_STORY = 2;
    private static final int EDIT_TEXT_EMOJI_STYLE_PHOTOVIEWER = 3;
    private static final int EDIT_TEXT_EMOJI_STYLE_CALL = 4;
    private static final long CROP_FAILURE_GUARD_TTL_MS = 15_000L;
    private static final long SERVER_UNSAVE_FALLBACK_DELAY_MS = 1_800L;
    private static final String EXTRA_UPDATE_MEDIA_PATHS_INC = "televip_upd_media_paths_inc";

    private static final ForwardedGifTracker FORWARDED_GIF_TRACKER = new ForwardedGifTracker();
    private static final AutoMergePolicy AUTO_MERGE = new AutoMergePolicy();
    private static final Map<Object, Boolean> AUTO_MERGE_BYPASS =
            Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Deque<Object> AUTO_MERGE_BYPASS_ORDER = new ArrayDeque<>(MAX_AUTO_MERGE_BYPASS);
    private static final Map<TextView, Runnable> LIVE_CHAR_COUNTERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile boolean replaceWithTextHookInstalled = false;
    private static final ThreadLocal<int[]> IN_UPDATE_MEDIA_PATHS = ThreadLocal.withInitial(() -> new int[]{0});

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

    private ChatComposerHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookMentionById();
            hookDropScreenshotCaption();
            hookAutoMerge();
            hookMentionSeparator();
            hookCharCounter();
            hookNormalPaste();
            hookHideKeyboardOnScroll();
            hookComposerTextDirectionMenu();
            hookPhotoCropAndCaptionGuard();
            hookForwardedGifGuard();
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
        ActiveChatTracker.registerCreateViewAnyListener((chatFrag, account, dialogId) -> {
            if (chatFrag == null) return;
            try {
                attachHideKeyboardOnScroll(chatFrag);
            } catch (Throwable t) {
                Logger.e(t);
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

    private static void hookForwardedGifGuard() {
        Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (smhCls != null) {
            Set<Method> hookedForwardMethods = new HashSet<>();
            String fwdName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageForward");
            if (fwdName == null || fwdName.isEmpty() || "sendMessageForward".equals(fwdName)) {
                fwdName = "sendMessage";
            }
            for (Method m : ReflectHelper.getDeclaredMethodsSafe(smhCls)) {
                if (Modifier.isStatic(m.getModifiers()) || !fwdName.equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length >= 6 && pt[0] == ArrayList.class && pt[1] == long.class
                        && pt[2] == boolean.class && pt[3] == boolean.class) {
                    if (hookedForwardMethods.add(m)) {
                        hookForwardEntryMethod(m);
                    }
                }
            }

            String fwdMyName = Obfuscate.getMethodName("SendMessagesHelper", "processForwardFromMyName");
            hookProcessForwardFromMyNameCandidates(smhCls, msgObjCls, fwdMyName, hookedForwardMethods);
            if (!"processForwardFromMyName".equals(fwdMyName)) {
                hookProcessForwardFromMyNameCandidates(smhCls, msgObjCls, "processForwardFromMyName", hookedForwardMethods);
            }

            String updName = Obfuscate.getMethodName("SendMessagesHelper", "updateMediaPaths");
            boolean hookedUpd = hookUpdateMediaPathsCandidates(smhCls, updName);
            if (!hookedUpd && !"updateMediaPaths".equals(updName)) {
                hookUpdateMediaPathsCandidates(smhCls, "updateMediaPaths");
            }
        }

        Class<?> mdcCls = ClassLoad.getClass(ClassNames.MEDIA_DATA_CONTROLLER, Utils.classLoader, false);
        Class<?> docCls = ClassLoad.getClass(ClassNames.TLRPC_DOCUMENT, Utils.classLoader, false);
        if (mdcCls != null && docCls != null) {
            Set<Method> hookedAddGif = new HashSet<>();
            String addGifName = Obfuscate.getMethodName("MediaDataController", "addRecentGif");
            hookAddRecentGifCandidates(mdcCls, docCls, addGifName, hookedAddGif);
            if (hookedAddGif.isEmpty() && !"addRecentGif".equals(addGifName)) {
                hookAddRecentGifCandidates(mdcCls, docCls, "addRecentGif", hookedAddGif);
            }
        }
    }

    private static void hookProcessForwardFromMyNameCandidates(
            Class<?> smhCls, Class<?> msgObjCls, String methodName, Set<Method> hookedForwardMethods) {
        if (methodName == null || methodName.isEmpty()) return;
        for (Method m : ReflectHelper.getDeclaredMethodsSafe(smhCls)) {
            if (Modifier.isStatic(m.getModifiers()) || !methodName.equals(m.getName())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length < 2) continue;
            if (pt[0] == ArrayList.class || (msgObjCls != null && pt[0] == msgObjCls)) {
                if (hookedForwardMethods.add(m)) {
                    hookForwardEntryMethod(m);
                }
            }
        }
    }

    private static void hookForwardEntryMethod(Method method) {
        HMethod.hookMethod(method, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                ChatComposerConfig.State cfg = ChatComposerConfig.load();
                if (!cfg.enabled || !cfg.skipForwardedGifSave) return;
                if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
                recordForwardedGifsFromArg(param.thisObject, param.args[0]);
            }
        });
    }

    private static boolean hookUpdateMediaPathsCandidates(Class<?> smhCls, String methodName) {
        if (methodName == null || methodName.isEmpty()) return false;
        boolean hooked = false;
        for (Method m : ReflectHelper.getDeclaredMethodsSafe(smhCls)) {
            if (Modifier.isStatic(m.getModifiers()) || !methodName.equals(m.getName())) continue;
            if (m.getParameterTypes().length < 4) continue;
            hooked = true;
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ChatComposerConfig.State cfg = ChatComposerConfig.load();
                    if (!cfg.enabled || !cfg.skipForwardedGifSave) return;
                    IN_UPDATE_MEDIA_PATHS.get()[0]++;
                    param.setObjectExtra(EXTRA_UPDATE_MEDIA_PATHS_INC, Boolean.TRUE);
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!Boolean.TRUE.equals(param.getObjectExtra(EXTRA_UPDATE_MEDIA_PATHS_INC))) {
                        return;
                    }
                    int[] depth = IN_UPDATE_MEDIA_PATHS.get();
                    if (depth[0] > 0) depth[0]--;
                }
            });
        }
        return hooked;
    }

    private static void hookAddRecentGifCandidates(
            Class<?> mdcCls, Class<?> docCls, String methodName, Set<Method> hookedMethods) {
        if (methodName == null || methodName.isEmpty()) return;
        for (Method m : ReflectHelper.getDeclaredMethodsSafe(mdcCls)) {
            if (Modifier.isStatic(m.getModifiers()) || !methodName.equals(m.getName())) continue;
            if (m.getReturnType() != void.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            boolean match3 = pt.length == 3 && pt[0] == docCls && pt[1] == int.class && pt[2] == boolean.class;
            boolean match2 = pt.length == 2 && pt[0] == docCls && pt[1] == int.class;
            if (!match3 && !match2) continue;
            if (!hookedMethods.add(m)) continue;
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (IN_UPDATE_MEDIA_PATHS.get()[0] <= 0) return;
                    ChatComposerConfig.State cfg = ChatComposerConfig.load();
                    if (!cfg.enabled || !cfg.skipForwardedGifSave) return;
                    if (param.args == null || param.args.length < 1 || param.args[0] == null) return;
                    Object doc = param.args[0];
                    long docId = MappedReflect.getLong(doc, "TLRPC$Document", "id", 0L);
                    if (docId == 0L) return;
                    int account = resolveControllerAccount(param.thisObject);
                    if (FORWARDED_GIF_TRACKER.shouldBlockAutoAdd(
                            account, docId, true, SystemClock.elapsedRealtime())) {
                        param.setResult(null);
                        maybeSendServerUnsaveGif(account, doc);
                    }
                }
            });
        }
    }

    private static void recordForwardedGifsFromArg(Object sendMessagesHelper, Object arg) {
        int account = resolveControllerAccount(sendMessagesHelper);
        if (arg instanceof List<?>) {
            List<?> list = (List<?>) arg;
            for (int i = 0; i < list.size(); i++) {
                handleForwardedMessageObject(account, list.get(i));
            }
        } else {
            handleForwardedMessageObject(account, arg);
        }
    }

    private static void handleForwardedMessageObject(int account, Object msgObj) {
        Object doc = extractGifDocument(msgObj);
        if (doc == null) return;
        long docId = MappedReflect.getLong(doc, "TLRPC$Document", "id", 0L);
        if (docId == 0L) return;

        boolean alreadySaved = isDocumentInRecentGifs(account, docId);
        FORWARDED_GIF_TRACKER.recordForward(account, docId, alreadySaved, SystemClock.elapsedRealtime());
        if (!alreadySaved) {
            final int accFinal = account;
            final Object docFinal = doc;
            MainThread.postDelayed(() -> {
                ChatComposerConfig.State curCfg = ChatComposerConfig.load();
                if (!curCfg.enabled || !curCfg.skipForwardedGifSave) return;
                maybeSendServerUnsaveGif(accFinal, docFinal);
            }, SERVER_UNSAVE_FALLBACK_DELAY_MS);
        }
    }

    private static Object extractGifDocument(Object msgObj) {
        if (msgObj == null) return null;
        Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
        if (owner == null) return null;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return null;
        Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (doc == null) return null;
        return isGifDocument(doc) ? doc : null;
    }

    private static boolean isGifDocument(Object doc) {
        String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
        if ("application/x-tgsticker".equals(mime)) return false;
        boolean hasAnimated = false;
        Object attrsObj = MappedReflect.getObject(doc, "TLRPC$Document", "attributes");
        if (attrsObj instanceof List<?>) {
            for (Object attr : (List<?>) attrsObj) {
                if (attr == null) continue;
                if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_STICKER, "AttributeSticker")
                        || ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_CUSTOM_EMOJI, "AttributeCustomEmoji")) {
                    return false;
                }
                if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, "AttributeVideo")
                        && MappedReflect.getBoolean(attr, "TLRPC$DocumentAttribute", "round_message", false)) {
                    return false;
                }
                if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_ANIMATED, "AttributeAnimated")) {
                    hasAnimated = true;
                }
            }
        }
        return hasAnimated || "image/gif".equalsIgnoreCase(mime);
    }

    private static boolean isDocumentInRecentGifs(int account, long docId) {
        try {
            Class<?> mdcCls = ClassLoad.getClass(ClassNames.MEDIA_DATA_CONTROLLER, Utils.classLoader, false);
            if (mdcCls == null) return true;
            Method getInst = MappedReflect.resolveStaticMethod(mdcCls, "MediaDataController", "getInstance", int.class);
            if (getInst == null) return true;
            getInst.setAccessible(true);
            Object mdc = getInst.invoke(null, account);
            if (mdc == null) return true;
            Object rawList = MappedReflect.getObject(mdc, "MediaDataController", "recentGifs");
            if (!(rawList instanceof List<?>)) return true;
            List<?> recentGifs = (List<?>) rawList;
            for (int i = 0; i < recentGifs.size(); i++) {
                Object item = recentGifs.get(i);
                if (item != null && MappedReflect.getLong(item, "TLRPC$Document", "id", 0L) == docId) {
                    return true;
                }
            }
            return false;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static void maybeSendServerUnsaveGif(int account, Object doc) {
        if (doc == null) return;
        long docId = MappedReflect.getLong(doc, "TLRPC$Document", "id", 0L);
        if (docId == 0L) return;
        if (!FORWARDED_GIF_TRACKER.consumeServerUnsave(account, docId, SystemClock.elapsedRealtime())) {
            return;
        }
        try {
            Object inputDoc = ClassLoad.newTlInstance(ClassNames.TL_INPUT_DOCUMENT);
            if (inputDoc == null) return;
            long accessHash = MappedReflect.getLong(doc, "TLRPC$Document", "access_hash", 0L);
            Object rawRef = MappedReflect.getObject(doc, "TLRPC$Document", "file_reference");
            byte[] fileRef = rawRef instanceof byte[] ? (byte[]) rawRef : new byte[0];
            if (!MappedReflect.setLong(inputDoc, "TLRPC$TL_inputDocument", "id", docId)) return;
            if (!MappedReflect.setLong(inputDoc, "TLRPC$TL_inputDocument", "access_hash", accessHash)) return;
            if (!MappedReflect.setObject(inputDoc, "TLRPC$TL_inputDocument", "file_reference", fileRef)) return;

            Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_SAVE_GIF);
            if (req == null) return;
            if (!MappedReflect.setObject(req, "TLRPC$TL_messages_saveGif", "id", inputDoc)) return;
            if (!MappedReflect.setBoolean(req, "TLRPC$TL_messages_saveGif", "unsave", true)) return;

            Object noopDelegate = RequestDelegate.run((res, err) -> {});
            ConnectionsManager.getInstance(account).sendRequest(req, noopDelegate);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static int resolveControllerAccount(Object controller) {
        if (controller != null) {
            String mdcMapped = Obfuscate.getFieldName("MediaDataController", "currentAccount");
            String bcMapped = Obfuscate.getFieldName("BaseController", "currentAccount");
            for (Class<?> c = controller.getClass().getSuperclass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (String name : new String[]{mdcMapped, bcMapped, "currentAccount"}) {
                    Integer v = readNonNegativeIntField(c, controller, name);
                    if (v != null) return v;
                }
            }
            int resolved = MessagesStorage.resolveAccountFromController(controller);
            if (resolved >= 0) return resolved;
        }
        return UserConfig.getSelectedAccount();
    }

    private static Integer readNonNegativeIntField(Class<?> owner, Object instance, String fieldName) {
        if (owner == null || instance == null || fieldName == null || fieldName.isEmpty()) return null;
        try {
            Field f = owner.getDeclaredField(fieldName);
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                f.setAccessible(true);
                int val = f.getInt(instance);
                if (val >= 0) return val;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    // -------------------------------------------------------------------------
    // Drop Screenshot Caption (SendMessagePipeline PRIORITY_SCREENSHOT_CAPTION)
    // -------------------------------------------------------------------------

    private static void hookDropScreenshotCaption() {
        SendMessagePipeline.register(
                "chat_ux_drop_screenshot_caption",
                SendMessagePipeline.PRIORITY_SCREENSHOT_CAPTION,
                ctx -> {
                    ChatComposerConfig.State cfg = ChatComposerConfig.load();
                    if (!cfg.enabled || !cfg.dropScreenshotCaption) return;
                    try {
                        String caption = MappedReflect.getString(ctx.sendParams, "SendMessageParams", "caption");
                        if (caption == null || caption.isEmpty()) return;
                        String path = MappedReflect.getString(ctx.sendParams, "SendMessageParams", "path");
                        if (ScreenshotCaptionFilter.shouldDropCaption(caption, path)) {
                            MappedReflect.setObject(ctx.sendParams, "SendMessageParams", "caption", null);
                            MappedReflect.setObject(ctx.sendParams, "SendMessageParams", "entities", null);
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                });
    }

    // -------------------------------------------------------------------------
    // Auto-Merge Consecutive Outgoing Messages (TL_messages_editMessage 25/25)
    // -------------------------------------------------------------------------

    private static void hookAutoMerge() {
        UpdateArrayPipeline.registerAfter(
                "chat_composer_auto_merge",
                UpdateArrayPipeline.PRIORITY_AUTO_MERGE,
                ctx -> {
                    ChatComposerConfig.State cfg = ChatComposerConfig.load();
                    if (!cfg.enabled || !cfg.autoMergeMessages) return;
                    List<?> updates = ctx.getUpdatesAsList();
                    if (updates == null || updates.isEmpty()) return;
                    int acc = ctx.getAccount();
                    long nowMs = System.currentTimeMillis();
                    long windowMs = ChatComposerConfig.normalizeAutoMergeWindowSec(cfg.autoMergeWindowSec) * 1000L;
                    for (int i = 0; i < updates.size(); i++) {
                        Object upd = updates.get(i);
                        if (upd == null) continue;
                        try {
                            handleAutoMergeUpdate(acc, upd, nowMs, windowMs);
                        } catch (Throwable ignored) {}
                    }
                });

        SendMessagePipeline.register(
                "chat_ux_auto_merge",
                SendMessagePipeline.PRIORITY_AUTO_MERGE,
                ctx -> {
                    ChatComposerConfig.State cfg = ChatComposerConfig.load();
                    if (!cfg.enabled || !cfg.autoMergeMessages) return;
                    if (consumeAutoMergeBypass(ctx.sendParams)) return;
                    try {
                        if (tryAutoMergeOutgoing(ctx, cfg)) {
                            ctx.cancel();
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                });
    }

    private static void handleAutoMergeUpdate(int account, Object upd, long nowMs, long windowMs) {
        if (ClassLoad.isTlInstance(upd, ClassNames.TL_UPDATE_NEW_MESSAGE, "TL_updateNewMessage")
                || ClassLoad.isTlInstance(upd, ClassNames.TL_UPDATE_NEW_CHANNEL_MESSAGE, "TL_updateNewChannelMessage")) {
            Object msg = extractMessageFromUpdate(upd);
            if (msg == null) return;
            long dialogId = resolveDialogIdFromMessage(msg);
            if (dialogId == 0L) return;
            boolean out = MappedReflect.getBoolean(msg, "TLRPC$Message", "out", false);
            if (!out) {
                AUTO_MERGE.invalidate(account, dialogId, nowMs);
                return;
            }
            int msgId = MappedReflect.getInt(msg, "TLRPC$Message", "id", 0);
            int dateSec = MappedReflect.getInt(msg, "TLRPC$Message", "date", 0);
            long sentAtMs = AutoMergePolicy.serverDateSecToSentAtMs(dateSec, nowMs);
            if (msgId <= 0 || !isPureTextTlMessage(msg)) {
                AUTO_MERGE.invalidate(account, dialogId, nowMs);
                return;
            }
            if (nowMs - sentAtMs > windowMs) {
                // Ignore historical replays synced from server.
                return;
            }
            String text = MappedReflect.getString(msg, "TLRPC$Message", "message");
            int[] thread = extractReplyHeaderIds(msg);
            List<AutoMergePolicy.EntityItem> ents = extractEntities(
                    MappedReflect.getObject(msg, "TLRPC$Message", "entities"));
            AUTO_MERGE.recordOutgoing(new AutoMergePolicy.Slot(
                    account, dialogId, thread[0], msgId, thread[1], text, ents, sentAtMs, true, true));
            return;
        }

        if (ClassLoad.isTlInstance(upd, ClassNames.TL_UPDATE_EDIT_MESSAGE, "TL_updateEditMessage")
                || ClassLoad.isTlInstance(upd, ClassNames.TL_UPDATE_EDIT_CHANNEL_MESSAGE, "TL_updateEditChannelMessage")) {
            Object msg = extractMessageFromUpdate(upd);
            if (msg == null) return;
            long dialogId = resolveDialogIdFromMessage(msg);
            int msgId = MappedReflect.getInt(msg, "TLRPC$Message", "id", 0);
            String editedText = MappedReflect.getString(msg, "TLRPC$Message", "message");
            AUTO_MERGE.invalidateIfExternalEdit(account, dialogId, msgId, editedText, nowMs);
            return;
        }

        if (ClassLoad.isTlInstance(upd, ClassNames.TL_UPDATE_DELETE_MESSAGES, "TL_updateDeleteMessages")
                || ClassLoad.isTlInstance(upd, ClassNames.TL_UPDATE_DELETE_CHANNEL_MESSAGES, "TL_updateDeleteChannelMessages")) {
            List<Integer> ids = extractDeletedMessageIds(upd);
            AUTO_MERGE.invalidateIfAnyMessageDeleted(account, ids, nowMs);
        }
    }

    public static void invalidateAutoMergeSlot(int account, long dialogId) {
        if (dialogId == 0L) return;
        AUTO_MERGE.invalidate(account, dialogId, System.currentTimeMillis());
    }

    private static boolean tryAutoMergeOutgoing(SendMessagePipeline.SendContext ctx, ChatComposerConfig.State cfg) {
        Object paramsObj = ctx.sendParams;
        long peer = MappedReflect.getLong(paramsObj, "SendMessageParams", "peer", 0L);
        if (peer == 0L || AutoMergePolicy.isEncryptedDialog(peer)) return false;
        int acc = ctx.account;
        long nowMs = System.currentTimeMillis();
        int windowSec = ChatComposerConfig.normalizeAutoMergeWindowSec(cfg.autoMergeWindowSec);

        boolean pureText = isPureTextSendParams(paramsObj);
        String text = MappedReflect.getString(paramsObj, "SendMessageParams", "message");
        int scheduleDate = MappedReflect.getInt(paramsObj, "SendMessageParams", "scheduleDate", 0);
        if (!pureText || scheduleDate > 0 || text == null || text.isEmpty() || AutoMergePolicy.isBotCommand(text)) {
            AUTO_MERGE.invalidate(acc, peer, nowMs);
            return false;
        }

        MessagesController mc = MessagesController.getInstance(acc);
        if (mc == null || mc.getMessagesControllerObject() == null) return false;

        AutoMergePolicy.Slot prev = resolveVerifiedLatestSlot(mc, acc, peer, nowMs, windowSec);
        if (prev == null) {
            AUTO_MERGE.invalidate(acc, peer, nowMs);
            return false;
        }

        int[] nextThread = extractSendParamsThreadIds(paramsObj);
        List<AutoMergePolicy.EntityItem> nextEnts = extractEntities(
                MappedReflect.getObject(paramsObj, "SendMessageParams", "entities"));
        boolean hasWebPage = MappedReflect.getObject(paramsObj, "SendMessageParams", "webPage") != null
                || MappedReflect.getObject(paramsObj, "SendMessageParams", "mediaWebPage") != null;
        boolean hasRich = MappedReflect.getObject(paramsObj, "SendMessageParams", "richMessage") != null;
        boolean hasRetry = MappedReflect.getObject(paramsObj, "SendMessageParams", "retryMessageObject") != null;
        boolean hasEffect = MappedReflect.getLong(paramsObj, "SendMessageParams", "effect_id", 0L) != 0L;
        long payStars = MappedReflect.getLong(paramsObj, "SendMessageParams", "payStars", 0L);

        AutoMergePolicy.Candidate candidate = new AutoMergePolicy.Candidate(
                acc, peer, nextThread[0], nextThread[1], text, nextEnts,
                true, false, false, payStars, hasWebPage, hasRich, hasRetry, hasEffect);

        AutoMergePolicy.MergeResult result = AutoMergePolicy.evaluate(prev, candidate, nowMs, windowSec);
        if (!result.eligible) {
            AUTO_MERGE.invalidate(acc, peer, nowMs);
            return false;
        }

        if (!AUTO_MERGE.tryMarkInFlight(acc, peer, prev.messageId)) {
            AUTO_MERGE.invalidate(acc, peer, nowMs);
            return false;
        }

        Object req = buildMergeEditRequest(mc, peer, prev.messageId, result.mergedText, result.mergedEntities);
        if (req == null) {
            AUTO_MERGE.clearInFlight(acc, peer, prev.messageId);
            return false;
        }

        final int mergedMsgId = prev.messageId;
        final String mergedText = result.mergedText;
        final List<AutoMergePolicy.EntityItem> mergedEnts = result.mergedEntities;
        final Object helperRef = ctx.helper;
        final Object origParams = ctx.sendParams;
        final Method sendMethod = ctx.targetMethod;

        try {
            Object delegate = RequestDelegate.run((rpcRes, err) -> {
                if (err == null && rpcRes != null) {
                    AUTO_MERGE.commitMerged(acc, peer, mergedMsgId, mergedText, mergedEnts);
                    MainThread.post(() -> mc.processUpdates(rpcRes, false));
                } else {
                    AUTO_MERGE.invalidate(acc, peer, System.currentTimeMillis());
                    MainThread.post(() -> resendFallbackParams(helperRef, origParams, sendMethod));
                }
            });
            ConnectionsManager.getInstance(acc).sendRequest(req, delegate);
            return true;
        } catch (Throwable t) {
            AUTO_MERGE.clearInFlight(acc, peer, mergedMsgId);
            Logger.e(t);
            return false;
        }
    }

    private static AutoMergePolicy.Slot resolveVerifiedLatestSlot(
            MessagesController mc, int account, long dialogId, long nowMs, int windowSec) {
        LongSparseArray dialogMessages = mc.getDialogMessage();
        if (dialogMessages == null) return null;
        Object latestMsgObj = dialogMessages.get(dialogId);
        if (latestMsgObj == null) return null;
        Object owner = MappedReflect.getObject(latestMsgObj, "MessageObject", "messageOwner");
        if (owner == null) return null;

        int latestId = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
        boolean latestOut = MappedReflect.getBoolean(owner, "TLRPC$Message", "out", false);
        if (latestId <= 0 || !latestOut) {
            return null;
        }

        AutoMergePolicy.Slot cached = AUTO_MERGE.getSlot(account, dialogId);
        if (cached != null && cached.messageId == latestId) {
            return cached.inFlight ? null : cached;
        }

        int dateSec = MappedReflect.getInt(owner, "TLRPC$Message", "date", 0);
        long sentAtMs = AutoMergePolicy.serverDateSecToSentAtMs(dateSec, nowMs);
        if (AUTO_MERGE.isInvalidatedAfter(account, dialogId, sentAtMs)) {
            return null;
        }
        if ((nowMs - sentAtMs) > windowSec * 1000L || !isPureTextTlMessage(owner)) {
            return null;
        }

        String text = MappedReflect.getString(owner, "TLRPC$Message", "message");
        int[] thread = extractReplyHeaderIds(owner);
        List<AutoMergePolicy.EntityItem> ents = extractEntities(
                MappedReflect.getObject(owner, "TLRPC$Message", "entities"));
        AutoMergePolicy.Slot slot = new AutoMergePolicy.Slot(
                account, dialogId, thread[0], latestId, thread[1], text, ents, sentAtMs, true, true);
        AUTO_MERGE.recordOutgoing(slot);
        return slot;
    }

    private static Object buildMergeEditRequest(
            MessagesController mc,
            long dialogId,
            int msgId,
            String mergedText,
            List<AutoMergePolicy.EntityItem> mergedEntities) {
        Object inputPeer = mc.getInputPeer(dialogId);
        if (inputPeer == null) return null;
        Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_EDIT_MESSAGE);
        if (req == null) return null;

        boolean ok = MappedReflect.setObject(req, "TLRPC$TL_messages_editMessage", "peer", inputPeer)
                && MappedReflect.setInt(req, "TLRPC$TL_messages_editMessage", "id", msgId)
                && MappedReflect.setObject(req, "TLRPC$TL_messages_editMessage", "message", mergedText);
        if (!ok) return null;

        ArrayList<Object> tlEntities = materializeMergedEntities(mergedEntities);
        boolean entsSet = tlEntities != null && !tlEntities.isEmpty()
                && MappedReflect.setObject(req, "TLRPC$TL_messages_editMessage", "entities", tlEntities);
        int flags = AutoMergePolicy.computeEditFlags(entsSet);
        if (!MappedReflect.setInt(req, "TLRPC$TL_messages_editMessage", "flags", flags)) {
            return null;
        }
        return req;
    }

    private static ArrayList<Object> materializeMergedEntities(List<AutoMergePolicy.EntityItem> items) {
        if (items == null || items.isEmpty()) return null;
        ArrayList<Object> out = new ArrayList<>(items.size());
        for (AutoMergePolicy.EntityItem item : items) {
            if (item == null || item.nativeEntity == null) continue;
            Object copy = AutoSplitHooks.allocateAndShallowCopy(item.nativeEntity);
            if (copy == null) continue;
            MappedReflect.setInt(copy, "TLRPC$MessageEntity", "offset", item.offset);
            MappedReflect.setInt(copy, "TLRPC$MessageEntity", "length", item.length);
            out.add(copy);
        }
        return out.isEmpty() ? null : out;
    }

    private static void resendFallbackParams(Object helper, Object paramsObj, Method targetMethod) {
        if (helper == null || paramsObj == null) return;
        Method m = targetMethod != null ? targetMethod : SendMessagePipeline.getTargetMethod();
        if (m == null) return;
        markAutoMergeBypass(paramsObj);
        ConfirmSendingHooks.markBypass(paramsObj);
        try {
            m.setAccessible(true);
            m.invoke(helper, paramsObj);
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            consumeAutoMergeBypass(paramsObj);
        }
    }

    private static boolean isPureTextSendParams(Object paramsObj) {
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "caption") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "document") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "photo") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "location") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "user") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "richMessage") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "retryMessageObject") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "replyToStoryItem") != null) return false;
        if (MappedReflect.getObjectOptional(paramsObj, "SendMessageParams", "sendingStory") != null) return false;
        String quickShortcut = MappedReflect.getString(paramsObj, "SendMessageParams", "quick_reply_shortcut");
        if (quickShortcut != null && !quickShortcut.isEmpty()) return false;
        if (MappedReflect.getInt(paramsObj, "SendMessageParams", "quick_reply_shortcut_id", 0) > 0) return false;
        String path = MappedReflect.getString(paramsObj, "SendMessageParams", "path");
        return path == null || path.isEmpty();
    }

    private static boolean isPureTextTlMessage(Object msg) {
        if (msg == null) return false;
        String text = MappedReflect.getString(msg, "TLRPC$Message", "message");
        if (text == null || text.isEmpty() || AutoMergePolicy.isBotCommand(text)) return false;
        Object media = MappedReflect.getObject(msg, "TLRPC$Message", "media");
        if (media != null && !ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_EMPTY, "TL_messageMediaEmpty")) {
            return false;
        }
        if (MappedReflect.getObject(msg, "TLRPC$Message", "fwd_from") != null) return false;
        if (MappedReflect.getLong(msg, "TLRPC$Message", "via_bot_id", 0L) != 0L) return false;
        if (MappedReflect.getBoolean(msg, "TLRPC$Message", "post", false)) return false;
        return true;
    }

    private static Object extractMessageFromUpdate(Object upd) {
        Object msg = MappedReflect.getObjectOptional(upd, "TLRPC$TL_updateNewMessage", "message");
        if (msg != null) return msg;
        msg = MappedReflect.getObjectOptional(upd, "TLRPC$TL_updateNewChannelMessage", "message");
        if (msg != null) return msg;
        Class<?> msgBaseCls = ClassLoad.getClass(ClassNames.MESSAGE, Utils.classLoader, false);
        if (msgBaseCls != null) {
            for (Field f : upd.getClass().getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && msgBaseCls.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(upd);
                        if (v != null) return v;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static List<Integer> extractDeletedMessageIds(Object upd) {
        Object list = MappedReflect.getObjectOptional(upd, "TLRPC$TL_updateDeleteMessages", "messages");
        if (!(list instanceof List<?>)) {
            list = MappedReflect.getObjectOptional(upd, "TLRPC$TL_updateDeleteChannelMessages", "messages");
        }
        if (!(list instanceof List<?>)) {
            for (Field f : upd.getClass().getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && ArrayList.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(upd);
                        if (v instanceof List<?>) {
                            list = v;
                            break;
                        }
                    } catch (Throwable ignored) {}
                }
            }
        }
        if (!(list instanceof List<?>)) return Collections.emptyList();
        List<?> raw = (List<?>) list;
        List<Integer> out = new ArrayList<>(raw.size());
        for (int i = 0; i < raw.size(); i++) {
            Object item = raw.get(i);
            if (item instanceof Integer) {
                out.add((Integer) item);
            }
        }
        return out;
    }

    private static long resolveDialogIdFromMessage(Object msg) {
        long did = MappedReflect.getLong(msg, "TLRPC$Message", "dialog_id", 0L);
        if (did != 0L) return did;
        Object peer = MappedReflect.getObject(msg, "TLRPC$Message", "peer_id");
        if (peer == null) return 0L;
        long channelId = MappedReflect.getLong(peer, "TLRPC$Peer", "channel_id", 0L);
        if (channelId > 0L) return -1000000000000L - channelId;
        long chatId = MappedReflect.getLong(peer, "TLRPC$Peer", "chat_id", 0L);
        if (chatId > 0L) return -chatId;
        return MappedReflect.getLong(peer, "TLRPC$Peer", "user_id", 0L);
    }

    private static int[] extractReplyHeaderIds(Object msg) {
        Object rh = MappedReflect.getObject(msg, "TLRPC$Message", "reply_to");
        if (rh == null) return new int[]{0, 0};
        int topId = MappedReflect.getInt(rh, "TLRPC$MessageReplyHeader", "reply_to_top_id", 0);
        int msgId = MappedReflect.getInt(rh, "TLRPC$MessageReplyHeader", "reply_to_msg_id", 0);
        boolean isForum = MappedReflect.getBoolean(rh, "TLRPC$MessageReplyHeader", "forum_topic", false);
        return AutoMergePolicy.normalizeThreadIds(topId, msgId, isForum);
    }

    private static int[] extractSendParamsThreadIds(Object paramsObj) {
        int topId = extractMessageObjectId(MappedReflect.getObject(paramsObj, "SendMessageParams", "replyToTopMsg"));
        int replyId = extractMessageObjectId(MappedReflect.getObject(paramsObj, "SendMessageParams", "replyToMsg"));
        return AutoMergePolicy.normalizeThreadIds(topId, replyId, false);
    }

    private static int extractMessageObjectId(Object msgObj) {
        if (msgObj == null) return 0;
        Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
        if (owner == null) return 0;
        return MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
    }

    private static List<AutoMergePolicy.EntityItem> extractEntities(Object rawEntities) {
        if (!(rawEntities instanceof List<?>)) return Collections.emptyList();
        List<?> list = (List<?>) rawEntities;
        if (list.isEmpty()) return Collections.emptyList();
        List<AutoMergePolicy.EntityItem> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            Object ent = list.get(i);
            if (ent == null) continue;
            int off = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "offset", -1);
            int len = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "length", 0);
            if (off >= 0 && len > 0) {
                out.add(new AutoMergePolicy.EntityItem(off, len, ent));
            }
        }
        return out;
    }

    public static void markAutoMergeBypass(Object obj) {
        if (obj == null) return;
        synchronized (AUTO_MERGE_BYPASS) {
            if (!AUTO_MERGE_BYPASS.containsKey(obj)) {
                while (AUTO_MERGE_BYPASS.size() >= MAX_AUTO_MERGE_BYPASS && !AUTO_MERGE_BYPASS_ORDER.isEmpty()) {
                    Object oldest = AUTO_MERGE_BYPASS_ORDER.pollFirst();
                    if (oldest != null) AUTO_MERGE_BYPASS.remove(oldest);
                }
                AUTO_MERGE_BYPASS.put(obj, Boolean.TRUE);
                AUTO_MERGE_BYPASS_ORDER.addLast(obj);
            }
        }
    }

    public static boolean consumeAutoMergeBypass(Object obj) {
        if (obj == null) return false;
        synchronized (AUTO_MERGE_BYPASS) {
            boolean removed = AUTO_MERGE_BYPASS.remove(obj) != null;
            if (removed) {
                Iterator<Object> it = AUTO_MERGE_BYPASS_ORDER.iterator();
                while (it.hasNext()) {
                    if (it.next() == obj) {
                        it.remove();
                        break;
                    }
                }
            }
            return removed;
        }
    }

    // -------------------------------------------------------------------------
    // Auto Separator After @mention (ChatActivityEnterView#replaceWithText 25/25)
    // -------------------------------------------------------------------------

    private static void hookMentionSeparator() {
        Class<?> caevCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW, Utils.classLoader, false);
        if (caevCls == null) return;
        String mappedName = Obfuscate.getMethodName("ChatActivityEnterView", "replaceWithText");
        Method target = null;
        for (Method m : ReflectHelper.getDeclaredMethodsSafe(caevCls)) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            String name = m.getName();
            if (!name.equals(mappedName) && !"replaceWithText".equals(name)) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length != 4 || pt[3] != boolean.class) continue;
            boolean standard = pt[0] == int.class && pt[1] == int.class && pt[2] == CharSequence.class;
            boolean reordered = pt[0] == CharSequence.class && pt[1] == int.class && pt[2] == int.class;
            if (standard || reordered) {
                target = m;
                break;
            }
        }
        if (target == null) return;
        replaceWithTextHookInstalled = true;
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                ChatComposerConfig.State cfg = ChatComposerConfig.load();
                int mode = ChatComposerConfig.normalizeMentionSeparatorMode(cfg.mentionSeparatorMode);
                if (!cfg.enabled || mode == MentionSeparatorHelper.MODE_OFF) return;
                if (param.args == null || param.args.length < 4) return;
                int startIdx;
                int lenIdx;
                int textIdx;
                if (param.args[0] instanceof Integer && param.args[1] instanceof Integer
                        && param.args[2] instanceof CharSequence) {
                    startIdx = 0;
                    lenIdx = 1;
                    textIdx = 2;
                } else if (param.args[0] instanceof CharSequence && param.args[1] instanceof Integer
                        && param.args[2] instanceof Integer) {
                    textIdx = 0;
                    startIdx = 1;
                    lenIdx = 2;
                } else {
                    return;
                }
                CharSequence inserted = (CharSequence) param.args[textIdx];
                int start = (Integer) param.args[startIdx];
                int len = (Integer) param.args[lenIdx];
                EditText et = resolveComposerEditText(param.thisObject);
                CharSequence existing = et != null ? et.getText() : null;
                int end = Math.max(0, start + Math.max(0, len));
                String updated = MentionSeparatorHelper.buildReplacement(existing, start, end, inserted, mode);
                if (updated == null) return;
                if (inserted instanceof Spanned) {
                    SpannableStringBuilder ssb = new SpannableStringBuilder(inserted);
                    int trimTail = MentionSeparatorHelper.trailingSpaceLength(inserted);
                    if (trimTail > 0 && ssb.length() >= trimTail) {
                        ssb.delete(ssb.length() - trimTail, ssb.length());
                    }
                    ssb.append(MentionSeparatorHelper.separatorForMode(mode));
                    param.args[textIdx] = ssb;
                } else {
                    param.args[textIdx] = updated;
                }
            }
        });
    }

    private static EditText resolveComposerEditText(Object enterView) {
        if (enterView == null) return null;
        Object mapped = MappedReflect.getObjectOptional(enterView, "ChatActivityEnterView", "messageEditText");
        if (mapped instanceof EditText) return (EditText) mapped;
        Field f = ReflectHelper.findFieldIfExists(enterView.getClass(), "messageEditText");
        if (f != null && EditText.class.isAssignableFrom(f.getType())) {
            try {
                f.setAccessible(true);
                Object v = f.get(enterView);
                if (v instanceof EditText) return (EditText) v;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Live Composer Character Counter (EditTextEmoji#editText 25/25)
    // -------------------------------------------------------------------------

    private static void hookCharCounter() {
        ActiveChatTracker.registerCreateViewAnyListener((chatFrag, account, dialogId) -> {
            if (chatFrag == null) return;
            Object enterView = MappedReflect.getObject(chatFrag, "ChatActivity", "chatActivityEnterView");
            if (enterView instanceof View) {
                final int acc = account;
                ((View) enterView).post(() -> maybeAttachChatEnterViewCharCounter((View) enterView, acc));
            }
        });

        Class<?> eteCls = ClassLoad.getClass(ClassNames.EDIT_TEXT_EMOJI, Utils.classLoader, false);
        if (eteCls == null) return;
        Method onAttach = ReflectHelper.findMethodInHierarchy(eteCls, "onAttachedToWindow");
        if (onAttach == null) return;
        HMethod.hookMethod(onAttach, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof View)) return;
                View ete = (View) param.thisObject;
                ete.post(() -> maybeAttachCharCounter(ete));
            }
        });
    }

    public static void refreshCharCounters() {
        MainThread.post(() -> {
            List<Runnable> tasks;
            synchronized (LIVE_CHAR_COUNTERS) {
                tasks = new ArrayList<>(LIVE_CHAR_COUNTERS.values());
            }
            for (Runnable r : tasks) {
                try {
                    r.run();
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void maybeAttachChatEnterViewCharCounter(View enterView, int account) {
        if (enterView == null) return;
        EditText et = resolveComposerEditText(enterView);
        if (et == null) return;
        FrameLayout host = et.getParent() instanceof FrameLayout
                ? (FrameLayout) et.getParent()
                : (enterView instanceof FrameLayout ? (FrameLayout) enterView : null);
        if (host == null) return;
        attachCharCounterToEditText(host, et, enterView, false, account);
    }

    private static void maybeAttachCharCounter(View eteView) {
        if (!(eteView instanceof FrameLayout)) return;
        int style = MappedReflect.getInt(eteView, "EditTextEmoji", "currentStyle", -1);
        if (style == EDIT_TEXT_EMOJI_STYLE_CALL || style == EDIT_TEXT_EMOJI_STYLE_STORY) {
            return;
        }
        Object mappedEt = MappedReflect.getObject(eteView, "EditTextEmoji", "editText");
        if (!(mappedEt instanceof EditText)) return;
        EditText et = (EditText) mappedEt;
        boolean isCaption = isCaptionContainerContext(eteView, style);
        attachCharCounterToEditText((FrameLayout) eteView, et, eteView, isCaption, -1);
    }

    private static void attachCharCounterToEditText(
            FrameLayout host, EditText et, View ownerView, boolean isCaption, int explicitAccount) {
        if (!replaceWithTextHookInstalled && !Boolean.TRUE.equals(et.getTag(TAG_MENTION_SEP_WATCHER))) {
            et.setTag(TAG_MENTION_SEP_WATCHER, Boolean.TRUE);
            attachMentionSeparatorFallbackWatcher(et);
        }

        if (Boolean.TRUE.equals(et.getTag(TAG_CHAR_COUNTER_ATTACHED))) return;
        et.setTag(TAG_CHAR_COUNTER_ATTACHED, Boolean.TRUE);

        Context ctx = host.getContext();
        TextView badge = new TextView(ctx);
        badge.setSingleLine(true);
        badge.setClickable(false);
        badge.setFocusable(false);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        badge.setIncludeFontPadding(false);
        int padH = AndroidHelpers.dp(ctx, 5);
        int padV = AndroidHelpers.dp(ctx, 1.5f);
        badge.setPadding(padH, padV, padH, padV);
        badge.setVisibility(View.GONE);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidHelpers.dp(ctx, 7));
        badge.setBackground(bg);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        lp.topMargin = AndroidHelpers.dp(ctx, 2);
        lp.setMarginEnd(AndroidHelpers.dp(ctx, 8));
        host.addView(badge, lp);

        final WeakReference<EditText> etRef = new WeakReference<>(et);
        final WeakReference<TextView> badgeRef = new WeakReference<>(badge);
        final WeakReference<View> ownerRef = new WeakReference<>(ownerView);

        final Runnable updater = () -> updateCharCounterBadge(
                etRef.get(), badgeRef.get(), ownerRef.get(), isCaption, explicitAccount);
        LIVE_CHAR_COUNTERS.put(badge, updater);

        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                updater.run();
            }
        });
        updater.run();
    }

    private static void updateCharCounterBadge(
            EditText et, TextView badge, View ownerView, boolean isCaption, int explicitAccount) {
        if (et == null || badge == null) return;
        ChatComposerConfig.State cfg = ChatComposerConfig.load();
        if (!cfg.enabled || !cfg.showCharCounter) {
            badge.setVisibility(View.GONE);
            return;
        }
        int account = explicitAccount >= 0 ? explicitAccount : resolveAccountForEditTextEmoji(ownerView);
        boolean isRealPremium = isCaption && TelePremium.isRealServerPremium(account);
        int limit = ComposerCharCounterHelper.resolveLimit(isCaption, isRealPremium);
        ComposerCharCounterHelper.BadgeState state = ComposerCharCounterHelper.format(et.getText(), limit);
        if (!state.visible) {
            badge.setVisibility(View.GONE);
            return;
        }
        badge.setText(state.text);
        boolean light = Theme.isLight();
        int fg;
        int bgColor;
        if (state.severity == ComposerCharCounterHelper.SEVERITY_OVER) {
            fg = Color.WHITE;
            bgColor = 0xD9EF4444;
        } else if (state.severity == ComposerCharCounterHelper.SEVERITY_WARN) {
            fg = Color.WHITE;
            bgColor = 0xD9F59E0B;
        } else {
            fg = light ? 0xFF475569 : 0xFFE2E8F0;
            bgColor = light ? 0x1F0F172A : 0x2EFFFFFF;
        }
        badge.setTextColor(fg);
        if (badge.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) badge.getBackground()).setColor(bgColor);
        }
        badge.setVisibility(View.VISIBLE);
    }

    private static boolean isCaptionContainerContext(View eteView, int style) {
        if (style == EDIT_TEXT_EMOJI_STYLE_PHOTOVIEWER) return true;
        Class<?> ccvCls = ClassLoad.getClass(ClassNames.CAPTION_CONTAINER_VIEW, Utils.classLoader, false);
        if (ccvCls == null || eteView == null) return false;
        android.view.ViewParent cur = eteView.getParent();
        for (int hop = 0; hop < 6 && cur != null; hop++) {
            if (ccvCls.isInstance(cur)) return true;
            cur = cur.getParent();
        }
        return false;
    }

    private static int resolveAccountForEditTextEmoji(View eteView) {
        if (eteView != null) {
            Object frag = MappedReflect.getObject(eteView, "EditTextEmoji", "parentFragment");
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (frag != null && chatCls != null && chatCls.isInstance(frag)) {
                try {
                    int acc = new ChatActivity(frag).getCurrentAccount();
                    if (acc >= 0) return acc;
                } catch (Throwable ignored) {}
            }
        }
        int active = ActiveChatTracker.getActiveAccount();
        return active >= 0 ? active : UserConfig.getSelectedAccount();
    }

    private static void attachMentionSeparatorFallbackWatcher(EditText et) {
        final WeakReference<EditText> etRef = new WeakReference<>(et);
        final boolean[] applying = {false};
        final int[] lastChange = {0, 0};
        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                lastChange[0] = start;
                lastChange[1] = count;
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (applying[0] || s == null) return;
                ChatComposerConfig.State cfg = ChatComposerConfig.load();
                int mode = ChatComposerConfig.normalizeMentionSeparatorMode(cfg.mentionSeparatorMode);
                if (!cfg.enabled || mode == MentionSeparatorHelper.MODE_OFF) return;
                int start = lastChange[0];
                int count = lastChange[1];
                String replacement = MentionSeparatorHelper.detectAutocompleteInsertion(s, start, count, mode);
                if (replacement == null) return;
                applying[0] = true;
                try {
                    int end = start + count;
                    int trimTail = MentionSeparatorHelper.trailingSpaceLength(s.subSequence(start, end));
                    s.replace(end - trimTail, end, MentionSeparatorHelper.separatorForMode(mode));
                    EditText target = etRef.get();
                    if (target != null) {
                        int sel = Math.min(s.length(), start + replacement.length());
                        target.setSelection(sel);
                    }
                } finally {
                    applying[0] = false;
                }
            }
        });
    }
}
